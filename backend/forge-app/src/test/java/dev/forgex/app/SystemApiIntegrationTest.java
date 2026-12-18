package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class SystemApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "local");
    }

    @Test
    void healthIsEnvelopedAndTraceable() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/system/health"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().exists("X-Trace-Id"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.runtimeMode").value("local"))
                .andExpect(jsonPath("$.data.checks[0].name").value("database"))
                .andExpect(jsonPath("$.data.checks[0].status").value("UP"))
                .andExpect(jsonPath("$.data.checks[1].name").value("storage"))
                .andExpect(jsonPath("$.data.checks[1].status").value("UP"))
                .andReturn();

        String headerTraceId = result.getResponse().getHeader("X-Trace-Id");
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(headerTraceId).matches("^[0-9A-HJKMNP-TV-Z]{26}$");
        assertThat(body.get("traceId").asText()).isEqualTo(headerTraceId);
    }

    @Test
    void incomingTraceIdIsPropagated() throws Exception {
        mockMvc.perform(get("/api/v1/system/health").header("X-Trace-Id", "client-trace-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Trace-Id", "client-trace-123"))
                .andExpect(jsonPath("$.traceId").value("client-trace-123"));

        mockMvc.perform(get("/api/v1/system/health").header("X-Trace-Id", "bad trace id"))
                .andExpect(status().isOk())
                .andExpect(header().string(
                                "X-Trace-Id", org.hamcrest.Matchers.matchesPattern("^[0-9A-HJKMNP-TV-Z]{26}$")));
    }

    @Test
    void systemInfoReportsCatalogDatabaseAndStorageWithoutPaths() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/system/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runtimeMode").value("local"))
                .andExpect(jsonPath("$.data.manifestSchemaVersion").value("1"))
                .andExpect(jsonPath("$.data.catalogVersion").value("2026.12.2"))
                .andExpect(jsonPath("$.data.database.dialect").value("sqlite"))
                .andExpect(jsonPath("$.data.database.schemaVersion").value("003"))
                .andExpect(jsonPath("$.data.database.status").value("UP"))
                .andExpect(jsonPath("$.data.storage.kind").value("filesystem"))
                .andExpect(jsonPath("$.data.storage.writable").value(true))
                .andExpect(jsonPath("$.data.buildVerification.enabled").value(true))
                .andExpect(jsonPath("$.data.buildVerification.isolation").value("subprocess"))
                .andReturn();

        assertNoFilesystemPath(result);
    }

    @Test
    void storageDiagnosticsExposeAreasOnly() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/system/storage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available").value(true))
                .andExpect(jsonPath("$.data.writable").value(true))
                .andExpect(jsonPath("$.data.areas.length()").value(5))
                .andExpect(jsonPath("$.data.areas[0].name").value("packages"))
                .andExpect(jsonPath("$.data.areas[3].name").value("backups"))
                .andReturn();

        assertNoFilesystemPath(result);
    }

    @Test
    void settingsExposeSafeValuesOnly() throws Exception {
        mockMvc.perform(get("/api/v1/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runtimeMode").value("local"))
                .andExpect(jsonPath("$.data.artifactRetentionDays").value(30))
                .andExpect(jsonPath("$.data.maxPackageArchiveBytes").value(20_971_520))
                .andExpect(jsonPath("$.data.maxPackageEntries").value(5_000))
                .andExpect(jsonPath("$.data.buildVerificationEnabled").value(true))
                .andExpect(jsonPath("$.data.buildVerificationTimeoutSeconds").value(600))
                .andExpect(jsonPath("$.data.corsAllowedOrigins.length()").value(0));
    }

    @Test
    void unknownRouteReturnsEnvelope() throws Exception {
        mockMvc.perform(get("/api/v1/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void unsupportedMethodReturnsEnvelope() throws Exception {
        mockMvc.perform(post("/api/v1/system/health"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void openApiDocumentIsServedLocally() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.info.title").value("ForgeX API"))
                .andExpect(jsonPath("$.paths['/api/v1/system/health']").exists());
    }

    @Test
    void migrationsCreateCoreTables() {
        Integer tables = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name IN"
                        + " ('template_package', 'provider_package', 'generation_job',"
                        + " 'generation_plan_snapshot', 'generation_artifact', 'audit_event')",
                Integer.class);
        assertThat(tables).isEqualTo(6);
    }

    private void assertNoFilesystemPath(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        String absolute = TEST_ROOT.toAbsolutePath().normalize().toString();
        assertThat(body).doesNotContain(absolute);
        assertThat(body).doesNotContain(absolute.replace("\\", "/"));
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-app-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }
}
