package com.actify.invoice.pgtest;

import com.actify.invoice.dto.LlmExtractionResponse;
import com.actify.invoice.dto.TokenUsage;
import com.actify.invoice.user.Role;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Uploads a full batch over HTTP and checks the database queue in order. A test clock and mock
 * extractor keep the test independent of Gemini.
 */
class BulkExtractionPgIntegrationTest extends AbstractQueuePgTest {
    private static final String MODEL = unique("ten-rpm");

    @MockBean private Clock clock;

    @DynamicPropertySource
    static void limits(DynamicPropertyRegistry props) {
        props.add("gemini.model", () -> MODEL);
        props.add("gemini.limits.rpm", () -> "10");
        props.add("gemini.limits.even-pacing", () -> "true");
        props.add("gemini.limits.tpm", () -> "");
        props.add("gemini.limits.rpd", () -> "");
        props.add("invoice.cloud.google.client-id", () -> "123-test.apps.googleusercontent.com");
        props.add("invoice.cloud.google.app-id", () -> "123");
        props.add("invoice.cloud.google.api-key", () -> "picker-test-only");
        props.add("invoice.cloud.onedrive.account-type", () -> "PERSONAL");
        props.add("invoice.cloud.onedrive.client-id", () -> "11111111-2222-3333-4444-555555555555");
    }

    private long batch(String source) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> response = restTemplate.postForEntity("/api/batches",
                new HttpEntity<>("{\"source\":\"" + source + "\"}", headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode batch = json(response.getBody());
        assertThat(batch.path("automaticExtraction").asBoolean()).isTrue();
        assertThat(batch.path("source").asText()).isEqualTo(source);
        return batch.path("id").asLong();
    }

    @Test
    void oneHundredPdfsInOrderAtTenRpmAndBothCloudSources() throws Exception {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-05-01T12:00:00Z"));
        when(clock.instant()).thenAnswer(call -> now.get());
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.withZone(any(ZoneId.class))).thenAnswer(call -> Clock.fixed(now.get(), call.getArgument(0)));
        actAs(createUser(Role.VENDOR));
        JsonNode sources = json(restTemplate.getForObject("/api/cloud-sources", String.class));
        assertThat(sources.size()).isEqualTo(2);
        for (JsonNode source : sources) {
            assertThat(source.get("enabled").asBoolean()).isTrue();
            assertThat(source.path("browserConfig").hasNonNull("clientId")).isTrue();
        }

        long local = batch("LOCAL");
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 102; i++) {
            long batchId = i < 100 ? local : batch(i == 100 ? "GOOGLE_DRIVE" : "ONEDRIVE");
            ResponseEntity<String> upload = uploadFile(batchId, syntheticPdf("bulk-" + i), "invoice-" + i + ".pdf", null);
            assertThat(upload.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            ids.add(json(upload.getBody()).get("invoiceId").asLong());
        }
        assertThat(uploadFile(local, syntheticPdf("extra"), "extra.pdf", null).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        JsonNode detail = json(restTemplate.getForObject("/api/batches/" + local, String.class));
        assertThat(detail.at("/invoices/99/queuePosition").asInt()).isEqualTo(100);
        doAnswer(call -> new LlmExtractionResponse(validResult(unique("bulk")), new TokenUsage()))
                .when(llmInvoiceExtractor).extract(any(byte[].class));
        for (long id : ids) {
            assertThat(worker.processNextJob()).isTrue();
            assertThat(status(id)).isEqualTo("NEEDS_REVIEW");
            now.updateAndGet(i -> i.plusSeconds(5));
            assertThat(worker.processNextJob()).as("before the next six-second slot").isFalse();
            now.updateAndGet(i -> i.plusMillis(1001));
        }
        verify(llmInvoiceExtractor, times(102)).extract(any(byte[].class));
        assertThat(jdbc.queryForList("select invoice_id from gemini_call_attempts where model_id=? order by id",
                Long.class, MODEL)).isEqualTo(ids);
        assertThat(jdbc.queryForList("select count(*) from gemini_call_attempts where model_id=? "
                + "group by date_trunc('minute', started_at) order by date_trunc('minute', started_at)", Integer.class, MODEL))
                .containsExactly(10, 10, 10, 10, 10, 10, 10, 10, 10, 10, 2);
    }
}
