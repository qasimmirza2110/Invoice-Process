package com.actify.invoice.config;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.Ordered;
import org.springframework.core.PriorityOrdered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Checks the database target before Spring opens a connection. Only the isolated test profile may
 * let Hibernate change the schema.
 */
@Component
public class SchemaSafetyGuard implements BeanFactoryPostProcessor, EnvironmentAware, PriorityOrdered {

    public static final String TEST_DATABASE = "Actify-Internship-Invoice-Process_test_db";
    public static final String TEST_PROFILE = "pgtest";
    static final String TEST_ENDPOINT = "localhost:5432/" + TEST_DATABASE;
    /** The real (live) database. The local demo refuses it by name, whatever else is configured. */
    public static final String LIVE_DATABASE = "Actify-Internship-Invoice-Process_db";
    public static final String LOCAL_DEMO_PROFILE = "localdemo";
    public static final String LOCAL_DEMO_DATABASE = "invoice_process_local_demo_db";
    static final String LOCAL_DEMO_ENDPOINT = "localhost:5432/" + LOCAL_DEMO_DATABASE;
    public static final String APPROVAL_PROPERTY = "invoice.live-start-approved";
    public static final String APPROVED_DATABASE_PROPERTY = "invoice.approved-database";
    static final String OFFICIAL_GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta";
    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        check(environment);
    }

    public static void check(Environment env) {
        if (isIsolatedTestRun(env)) {
            return; // rule 1 (PgTestDatabaseGuard then checks the REAL connection with current_database())
        }
        // Every rule below approves spring.datasource.url - so nothing may replace that URL behind its back.
        requireNoDataSourceRedirect(env);
        if (!env.getProperty("gemini.api-key", "").trim().isEmpty()) {
            if (!OFFICIAL_GEMINI_BASE_URL.equals(env.getProperty("gemini.base-url", OFFICIAL_GEMINI_BASE_URL))) {
                throw refuse("Gemini requires the official endpoint. Remove the GEMINI_BASE_URL override");
            }
            if (env.getProperty("gemini.api-key").trim().equals(env.getProperty("invoice.cloud.google.api-key", "").trim())) {
                throw refuse("use a separate restricted Google Picker key for INVOICE_GOOGLE_API_KEY");
            }
            if (!env.getProperty("gemini.model", "gemini-3.5-flash-lite").matches("[a-zA-Z0-9._-]+")) {
                throw refuse("GEMINI_MODEL must be a model ID");
            }
        }
        if (Arrays.asList(effectiveProfiles(env)).contains(LOCAL_DEMO_PROFILE)) {
            checkLocalDemo(env); // rule 1b
            return;
        }
        if (!"true".equalsIgnoreCase(env.getProperty(APPROVAL_PROPERTY, "false").trim())) {
            throw refuse("starting against a non-test database is not approved. For local work start WITHOUT a profile "
                    + "(the local demo is the default) or use the 'Invoice Process - localdemo' launch configuration. "
                    + "A real database first needs a fresh, restore-tested backup and the reviewed schema script; then "
                    + "the approved launch configuration sets INVOICE_LIVE_START_APPROVED=true and "
                    + "INVOICE_APPROVED_DATABASE=host:port/database");
        }
        requireNonMutatingSchemaSettings(env);
        requireApprovedEndpoint(env);
    }

    /**
     * Local demo: a separate, disposable database on this computer, never the live or the test database.
     * Fail-closed on every point; nothing here needs (or accepts) the live-start approval variables.
     * Messages never contain secret values - only property names and host:port/database.
     */
    static void checkLocalDemo(Environment env) {
        if (!Arrays.equals(effectiveProfiles(env), new String[]{LOCAL_DEMO_PROFILE})) {
            throw refuse("the local demo needs exactly one active profile, [" + LOCAL_DEMO_PROFILE + "], not "
                    + Arrays.toString(effectiveProfiles(env)));
        }
        if ("true".equalsIgnoreCase(env.getProperty(APPROVAL_PROPERTY, "false").trim())
                || !env.getProperty(APPROVED_DATABASE_PROPERTY, "").trim().isEmpty()) {
            throw refuse("the local demo must not set INVOICE_LIVE_START_APPROVED or INVOICE_APPROVED_DATABASE; "
                    + "remove them from the launch configuration (an approved non-demo start also needs an explicit "
                    + "profile, e.g. -Dspring.profiles.active=live, because the local demo is the default profile)");
        }
        String actual = endpointOf(env.getProperty("spring.datasource.url", ""));
        if (actual == null) {
            throw refuse("spring.datasource.url is not a single-host jdbc:postgresql://host[:port]/database URL");
        }
        String database = actual.substring(actual.indexOf('/') + 1);
        if (database.equalsIgnoreCase(LIVE_DATABASE) || database.equalsIgnoreCase(TEST_DATABASE)) {
            throw refuse("the local demo may never use " + database + "; remove INVOICE_DB_URL / SPRING_DATASOURCE_URL "
                    + "overrides from the launch configuration");
        }
        if (!actual.equals(LOCAL_DEMO_ENDPOINT)) {
            throw refuse("the local demo datasource points at " + actual + " but only " + LOCAL_DEMO_ENDPOINT
                    + " is allowed");
        }
        requireNonMutatingSchemaSettings(env);
    }

    /**
     * Spring Boot binds spring.datasource.hikari.* onto the pool AFTER spring.datasource.url, so a Hikari jdbc-url
     * (e.g. the environment variable SPRING_DATASOURCE_HIKARI_JDBCURL) silently replaces the URL approved below; a
     * data-source class/JNDI name or a JNDI/other pool type bypasses the URL entirely. None of these is used by this
     * application, so each is refused. Looked up through Spring's relaxed Binder - the same rules Spring Boot uses to
     * configure the pool - so every environment-variable spelling is caught. Values are never echoed.
     * Proven by DataSourceRedirectGuardTest.
     */
    static void requireNoDataSourceRedirect(Environment env) {
        if (!(env instanceof ConfigurableEnvironment)) {
            return; // only possible in hand-made test environments; Spring always passes a ConfigurableEnvironment
        }
        Binder binder = Binder.get(env);
        for (String key : DATA_SOURCE_REDIRECT_KEYS) {
            if (binder.bind(key, Bindable.of(String.class)).isBound()) {
                throw refuse(key + " is set. It would redirect the database connection away from the approved "
                        + "spring.datasource.url (INVOICE_DB_URL); remove it and put connection options into the URL");
            }
        }
        if (binder.bind("spring.datasource.hikari.data-source-properties",
                Bindable.mapOf(String.class, String.class)).isBound()) {
            throw refuse("spring.datasource.hikari.data-source-properties is set. It could redirect the database "
                    + "connection away from the approved spring.datasource.url; put connection options into the URL");
        }
    }

    private static final String[] DATA_SOURCE_REDIRECT_KEYS = {
            "spring.datasource.hikari.jdbc-url",
            "spring.datasource.hikari.data-source-class-name",
            "spring.datasource.hikari.data-source-j-n-d-i",
            "spring.datasource.jndi-name",
            "spring.datasource.type",
    };

    static void requireNonMutatingSchemaSettings(Environment env) {
        requireOneOf(env, "spring.jpa.hibernate.ddl-auto", "validate", "none");
        requireOneOf(env, "spring.jpa.properties.hibernate.hbm2ddl.auto", "validate", "none");
        requireOneOf(env, "spring.jpa.properties.javax.persistence.schema-generation.database.action", "none");
        requireOneOf(env, "spring.jpa.properties.jakarta.persistence.schema-generation.database.action", "none");
        // Hibernate also reads these keys directly from JVM system properties (-D...), outside spring.jpa.*.
        // The Spring Environment contains system properties and environment variables, so this covers them too.
        requireOneOf(env, "hibernate.hbm2ddl.auto", "validate", "none");
        requireOneOf(env, "javax.persistence.schema-generation.database.action", "none");
        requireOneOf(env, "jakarta.persistence.schema-generation.database.action", "none");
        requireOneOf(env, "spring.jpa.generate-ddl", "false");
        requireOneOf(env, "spring.sql.init.mode", "never", "embedded");
        requireOneOf(env, "spring.datasource.initialization-mode", "never", "embedded"); // deprecated alias
    }

    /**
     * The approval flag alone would allow ANY database. So a non-test start must also name the one database it is
     * approved for (INVOICE_APPROVED_DATABASE = host:port/database), and that must equal the endpoint written in the
     * JDBC URL - e.g. a restored scratch copy during the rehearsal, the live database only after its own approval.
     *
     * Limits (honest): this compares CONFIGURATION text, without connecting. It proves the URL points at the approved
     * name, not which physical server answers there; "localhost" and "127.0.0.1" count as different spellings.
     * Only the parsed host:port/database is ever shown in a message - never the full URL (it may hold credentials).
     */
    static void requireApprovedEndpoint(Environment env) {
        String approved = env.getProperty(APPROVED_DATABASE_PROPERTY, "").trim();
        if (approved.isEmpty()) {
            throw refuse(APPROVED_DATABASE_PROPERTY + " (INVOICE_APPROVED_DATABASE) is not set: name the exact approved "
                    + "database as host:port/database");
        }
        String expected = normalizeEndpoint(approved);
        if (expected == null) {
            throw refuse(APPROVED_DATABASE_PROPERTY + " must look like host:port/database");
        }
        String actual = endpointOf(env.getProperty("spring.datasource.url", ""));
        if (actual == null) {
            throw refuse("spring.datasource.url is not a single-host jdbc:postgresql://host[:port]/database URL");
        }
        if (!actual.equals(expected)) {
            throw refuse("the datasource points at " + actual + " but only " + expected + " is approved");
        }
    }

    /** "jdbc:postgresql://Host:5432/db?x=y" -> "host:5432/db". null when it is not a simple single-host URL. */
    static String endpointOf(String jdbcUrl) {
        String prefix = "jdbc:postgresql://";
        if (jdbcUrl == null || !jdbcUrl.toLowerCase(Locale.ROOT).startsWith(prefix)) {
            return null;
        }
        String rest = jdbcUrl.substring(prefix.length());
        int query = rest.indexOf('?');
        return normalizeEndpoint(query >= 0 ? rest.substring(0, query) : rest);
    }

    /** "host[:port]/database" -> "host:port/database" (lower-case host, default port 5432), or null. */
    static String normalizeEndpoint(String hostPortDatabase) {
        int slash = hostPortDatabase.indexOf('/');
        if (slash <= 0) {
            return null;
        }
        String hostPort = hostPortDatabase.substring(0, slash);
        String database = hostPortDatabase.substring(slash + 1);
        // Multi-host failover URLs, user@host and nested paths are refused rather than guessed.
        if (database.isEmpty() || database.contains("/") || hostPort.contains(",") || hostPort.contains("@")
                || hostPort.contains("[")) {
            return null;
        }
        int colon = hostPort.lastIndexOf(':');
        String host = colon < 0 ? hostPort : hostPort.substring(0, colon);
        String port = colon < 0 ? "5432" : hostPort.substring(colon + 1);
        if (host.isEmpty() || !port.matches("\\d{1,5}")) {
            return null;
        }
        return host.toLowerCase(Locale.ROOT) + ":" + Integer.parseInt(port) + "/" + database;
    }

    /** The profiles Spring really uses: the active ones or, when none is active, the default ones. */
    static String[] effectiveProfiles(Environment env) {
        String[] active = env.getActiveProfiles();
        return active.length > 0 ? active : env.getDefaultProfiles();
    }

    static boolean isIsolatedTestRun(Environment env) {
        if (!Arrays.equals(env.getActiveProfiles(), new String[]{TEST_PROFILE})) {
            return false;
        }
        // Host and port are pinned too, not only the database name.
        return TEST_ENDPOINT.equals(endpointOf(env.getProperty("spring.datasource.url", "")));
    }

    /**
     * Unset is fine (Spring Boot's default for a non-embedded database is to change nothing). EVERY value is checked,
     * not just the one that wins: the resolved value (also covers JVM -D properties and SPRING_... environment
     * variables) plus each entry, in every property source, whose name is another spelling of the key - ddlAuto,
     * ddl_auto, DDL-AUTO or [bracket] map keys - so two spellings in one file cannot hide each other.
     */
    private static void requireOneOf(Environment env, String key, String... allowed) {
        List<String> values = new ArrayList<>();
        values.add(env.getProperty(key));
        if (env instanceof ConfigurableEnvironment) {
            String wanted = relaxed(key);
            for (PropertySource<?> source : ((ConfigurableEnvironment) env).getPropertySources()) {
                if (!(source instanceof EnumerablePropertySource)) {
                    continue;
                }
                for (String name : ((EnumerablePropertySource<?>) source).getPropertyNames()) {
                    Object raw = source.getProperty(name);
                    if (raw != null && relaxed(name).equals(wanted)) {
                        values.add(env.resolvePlaceholders(String.valueOf(raw)));
                    }
                }
            }
        }
        for (String value : values) {
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            String normalized = value.trim().toLowerCase(Locale.ROOT);
            if (!Arrays.asList(allowed).contains(normalized)) {
                throw refuse(key + "=" + normalized + " could change the database schema; allowed: "
                        + String.join(", ", allowed));
            }
        }
    }

    /** "spring.jpa.hibernate.ddlAuto" / "...ddl_auto" / "...[ddl-auto]" -> "spring.jpa.hibernate.ddlauto". */
    static String relaxed(String name) {
        return name.toLowerCase(Locale.ROOT).replace("[", ".").replace("]", "").replace("-", "").replace("_", "");
    }

    private static IllegalStateException refuse(String reason) {
        return new IllegalStateException("SchemaSafetyGuard: REFUSING to start - " + reason + ".");
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
