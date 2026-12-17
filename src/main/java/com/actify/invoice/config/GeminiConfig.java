package com.actify.invoice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Holds the model, endpoint and private API key. Keep this object out of logs and HTTP responses. */
@Component
public class GeminiConfig {
    private final String apiKey;
    private final String model;
    private final String baseUrl;

    public GeminiConfig(@Value("${gemini.api-key}") String apiKey,
                        @Value("${gemini.model}") String model,
                        @Value("${gemini.base-url}") String baseUrl) {
        this.apiKey = apiKey.trim();
        this.model = model.trim();
        this.baseUrl = baseUrl;
    }

    public String getApiKey() { return apiKey; }
    public String getModel() { return model; }
    public String getBaseUrl() { return baseUrl; }
}
