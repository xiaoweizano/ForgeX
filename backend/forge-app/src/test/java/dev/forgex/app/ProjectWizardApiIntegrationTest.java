package dev.forgex.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Sprint 7 wizard support APIs: saved project profiles (spec-validated, unique names) and the
 * package schema endpoints that drive wizard configuration forms from bundled package schemas.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ProjectWizardApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();

    @Autowired
    MockMvc mockMvc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add(
                "spring.datasource.url",
                () -> "jdbc:sqlite:"
                        + TEST_ROOT
                                .resolve("data/forgex.db")
                                .toAbsolutePath()
                                .toString()
                                .replace('\\', '/')
                        + "?busy_timeout=5000&foreign_keys=true");
        registry.add("forgex.runtime.mode", () -> "local");
    }

    @Test
    void profileLifecycleCreateListGetUpdateDelete() throws Exception {
        // The integration tests share one SQLite database; unique names keep list assertions local.
        String unique = Long.toHexString(System.nanoTime());
        String name = "wizard-draft-" + unique;
        String artifactId = "wizard" + unique;
        MvcResult created = mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(name, spec(artifactId))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.name").value(name))
                .andExpect(jsonPath("$.data.spec.project.artifactId").value(artifactId))
                .andReturn();
        String id = objectMapper(created).get("data").get("id").asText();

        mockMvc.perform(get("/api/v1/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].name").value(name))
                .andExpect(jsonPath("$.data.items[0].templateId").value("org.forgex.template.spring-boot-web"))
                .andExpect(jsonPath("$.data.items[0].artifactId").value(artifactId));

        mockMvc.perform(get("/api/v1/projects/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.spec.schemaVersion").value("1"));

        MvcResult updated = mockMvc.perform(put("/api/v1/projects/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(name + "-v2", spec(artifactId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(name + "-v2"))
                .andReturn();
        org.assertj.core.api.Assertions.assertThat(updated.getResponse().getContentAsString())
                .contains(name + "-v2");

        mockMvc.perform(delete("/api/v1/projects/" + id)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/projects/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void duplicateProfileNameConflictsAndUnknownIdsReturn404() throws Exception {
        String unique = Long.toHexString(System.nanoTime());
        String name = "conflict-check-" + unique;
        mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(name, spec("conflict" + unique))))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(name, spec("conflict" + unique))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        mockMvc.perform(get("/api/v1/projects/01AAAAAAAAAAAAAAAAAAAAAAAA")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/projects/not-a-ulid")).andExpect(status().isNotFound());
    }

    @Test
    void invalidSpecsAreRejectedOnCreateAndUpdate() throws Exception {
        mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("bad-spec-" + Long.toHexString(System.nanoTime()), "{\"schemaVersion\":\"1\"}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        String unique = Long.toHexString(System.nanoTime());
        String name = "good-then-bad-" + unique;
        MvcResult created = mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(name, spec("goodthenbad" + unique))))
                .andExpect(status().isCreated())
                .andReturn();
        String id = objectMapper(created).get("data").get("id").asText();
        mockMvc.perform(put("/api/v1/projects/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(name, "{\"schemaVersion\":\"1\"}")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void providerAndTemplateSchemaEndpointsServeBuiltinPackages() throws Exception {
        mockMvc.perform(get("/api/v1/providers/org.forgex.auth.sa-token/configuration-schema"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.packageId").value("org.forgex.auth.sa-token"))
                .andExpect(jsonPath("$.data.manifestField").value("configurationSchema"))
                .andExpect(jsonPath("$.data.schema.type").value("object"))
                .andExpect(
                        jsonPath("$.data.schema.properties.tokenName.default").value("forge-token"));

        mockMvc.perform(get("/api/v1/templates/org.forgex.template.spring-boot-web/parameters-schema"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.packageId").value("org.forgex.template.spring-boot-web"))
                .andExpect(jsonPath("$.data.manifestField").value("parametersSchema"))
                .andExpect(jsonPath("$.data.schema.type").value("object"));

        mockMvc.perform(get("/api/v1/providers/org.unknown.provider/configuration-schema"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/providers/NotAValidId/configuration-schema"))
                .andExpect(status().isNotFound());
    }

    @Test
    void profileExportImportRoundTripCreatesIndependentProfile() throws Exception {
        String unique = Long.toHexString(System.nanoTime());
        String name = "export-roundtrip-" + unique;

        MvcResult created = mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(name, spec("export" + unique))))
                .andExpect(status().isCreated())
                .andReturn();
        String id = objectMapper(created).get("data").get("id").asText();

        // The export is a bare versioned document, not the API envelope.
        MvcResult export = mockMvc.perform(get("/api/v1/projects/" + id + "/export"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.format").value("forgex.profile"))
                .andExpect(jsonPath("$.formatVersion").value(1))
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.spec.schemaVersion").value("1"))
                .andExpect(jsonPath("$.spec.project.artifactId").value("export" + unique))
                .andReturn();
        org.assertj.core.api.Assertions.assertThat(export.getResponse().getHeader("Content-Disposition"))
                .contains("forgex-profile-" + id + ".json");

        // Re-importing with the same name conflicts; the optional name part overrides it.
        byte[] document = export.getResponse().getContentAsByteArray();
        mockMvc.perform(multipart("/api/v1/projects/import").file(profileFile(document)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        MvcResult imported = mockMvc.perform(multipart("/api/v1/projects/import")
                        .file(profileFile(document))
                        .param("name", name + "-imported"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value(name + "-imported"))
                .andExpect(jsonPath("$.data.spec.project.artifactId").value("export" + unique))
                .andReturn();
        String importedId = objectMapper(imported).get("data").get("id").asText();
        org.assertj.core.api.Assertions.assertThat(importedId).isNotEqualTo(id);

        mockMvc.perform(delete("/api/v1/projects/" + importedId)).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/projects/" + id)).andExpect(status().isNoContent());
    }

    @Test
    void invalidProfileImportsAreRejected() throws Exception {
        String unique = Long.toHexString(System.nanoTime());

        mockMvc.perform(multipart("/api/v1/projects/import")
                        .file(new org.springframework.mock.web.MockMultipartFile(
                                "file", "empty.json", "application/json", new byte[0])))
                .andExpect(status().isBadRequest());

        mockMvc.perform(multipart("/api/v1/projects/import")
                        .file(new org.springframework.mock.web.MockMultipartFile(
                                "file", "text.json", "application/json", "not json".getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(multipart("/api/v1/projects/import")
                        .file(new org.springframework.mock.web.MockMultipartFile(
                                "file",
                                "wrong.json",
                                "application/json",
                                "{\"format\":\"other.tool\",\"formatVersion\":1,\"name\":\"x\",\"spec\":{}}"
                                        .getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The file is missing the forgex.profile format marker."));

        mockMvc.perform(multipart("/api/v1/projects/import")
                        .file(new org.springframework.mock.web.MockMultipartFile(
                                "file",
                                "future.json",
                                "application/json",
                                "{\"format\":\"forgex.profile\",\"formatVersion\":99,\"name\":\"x\",\"spec\":{}}"
                                        .getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Unknown export format version; this instance supports version 1."));

        mockMvc.perform(multipart("/api/v1/projects/import")
                        .file(new org.springframework.mock.web.MockMultipartFile(
                                "file",
                                "badspec.json",
                                "application/json",
                                ("{\"format\":\"forgex.profile\",\"formatVersion\":1,\"name\":\"bad-"
                                                + unique
                                                + "\",\"spec\":{\"schemaVersion\":\"1\"}}")
                                        .getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private static org.springframework.mock.web.MockMultipartFile profileFile(byte[] document) {
        return new org.springframework.mock.web.MockMultipartFile(
                "file", "forgex-profile.json", "application/json", document);
    }

    private static String body(String name, String spec) {
        return "{\"name\":\"" + name + "\",\"spec\":" + spec + "}";
    }

    private static String spec(String artifactId) {
        return "{\"schemaVersion\":\"1\","
                + "\"template\":{\"id\":\"org.forgex.template.spring-boot-web\",\"versionRange\":\"1.0.0\"},"
                + "\"project\":{\"groupId\":\"com.acme\",\"artifactId\":\"" + artifactId
                + "\",\"name\":\"Wizard Draft\",\"packageName\":\"com.acme.wizard\",\"version\":\"0.1.0\","
                + "\"javaVersion\":\"21\"},"
                + "\"build\":{\"system\":\"maven\"},"
                + "\"capabilities\":[]}";
    }

    private com.fasterxml.jackson.databind.JsonNode objectMapper(MvcResult result) throws IOException {
        return new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(result.getResponse().getContentAsString());
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-wizard-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
