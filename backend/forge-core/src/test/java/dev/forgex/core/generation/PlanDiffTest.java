package dev.forgex.core.generation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.packages.Json;
import org.junit.jupiter.api.Test;

/** Structural plan comparison rules for the compare API, CLI and regeneration preview. */
class PlanDiffTest {

    private static final String LEFT = """
        {
          "planHash": "a",
          "template": {"id": "org.forgex.template.spring-boot-web", "version": "1.0.0"},
          "capabilities": [
            {"capability": "authentication", "selection": "primary", "providedBy": "provider",
             "provider": {"id": "org.forgex.auth.sa-token", "version": "1.0.0"},
             "configuration": {"tokenName": "acme-token"}},
            {"capability": "web", "selection": "primary", "providedBy": "template"}
          ],
          "dependencies": [
            {"groupId": "org.springframework.boot", "artifactId": "spring-boot-starter-web",
             "version": "3.5.16", "scope": "compile", "requestedBy": []},
            {"groupId": "cn.dev33", "artifactId": "sa-token-spring-boot3-starter",
             "version": "1.46.0", "scope": "compile", "requestedBy": []}
          ],
          "files": [
            {"path": "pom.xml", "strategy": "structured-merge", "owner": {}},
            {"path": "src/main/java/com/acme/demo/Application.java", "strategy": "create", "owner": {}}
          ]
        }
        """;

    @Test
    void identicalPlansReportNoDifferences() {
        PlanDiff diff = PlanDiff.diff(parse(LEFT), parse(LEFT));

        assertThat(diff.identical()).isTrue();
        assertThat(diff.template().kind()).isEqualTo("unchanged");
        assertThat(diff.capabilities()).isEmpty();
        assertThat(diff.dependencies()).isEmpty();
        assertThat(diff.files()).isEmpty();
    }

    @Test
    void reportsTemplateDependencyAndFileChanges() {
        JsonNode rightNode = parse(LEFT).deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode) rightNode.path("template")).put("version", "1.1.0");
        for (JsonNode dependency : rightNode.path("dependencies")) {
            if ("cn.dev33".equals(dependency.path("groupId").asText())) {
                ((com.fasterxml.jackson.databind.node.ObjectNode) dependency).put("version", "1.50.0");
            }
        }
        PlanDiff diff = PlanDiff.diff(parse(LEFT), rightNode);

        assertThat(diff.identical()).isFalse();
        assertThat(diff.template().kind()).isEqualTo("changed");
        assertThat(diff.template().leftVersion()).isEqualTo("1.0.0");
        assertThat(diff.template().rightVersion()).isEqualTo("1.1.0");
        assertThat(diff.dependencies()).hasSize(1);
        assertThat(diff.dependencies().get(0).kind()).isEqualTo("changed");
        assertThat(diff.dependencies().get(0).artifactId()).isEqualTo("sa-token-spring-boot3-starter");
        assertThat(diff.dependencies().get(0).rightVersion()).isEqualTo("1.50.0");
        assertThat(diff.files()).isEmpty();
    }

    @Test
    void reportsAddedRemovedDependenciesAndFiles() {
        JsonNode rightNode = parse(LEFT).deepCopy();
        var rightDependencies = (com.fasterxml.jackson.databind.node.ArrayNode) rightNode.path("dependencies");
        rightDependencies.remove(1);
        var newDependency = rightDependencies.addObject();
        newDependency.put("groupId", "org.springframework.boot");
        newDependency.put("artifactId", "spring-boot-starter-validation");
        newDependency.put("version", "3.5.16");
        newDependency.put("scope", "compile");
        var requestedBy = newDependency.putArray("requestedBy");
        requestedBy.addObject();

        var rightFiles = (com.fasterxml.jackson.databind.node.ArrayNode) rightNode.path("files");
        rightFiles.remove(1);
        PlanDiff diff = PlanDiff.diff(parse(LEFT), rightNode);

        assertThat(diff.dependencies())
                .extracting(PlanDiff.DependencyChange::kind)
                .containsExactlyInAnyOrder("added", "removed");
        assertThat(diff.dependencies())
                .extracting(PlanDiff.DependencyChange::artifactId)
                .containsExactlyInAnyOrder("spring-boot-starter-validation", "sa-token-spring-boot3-starter");
        assertThat(diff.files()).extracting(PlanDiff.FileChange::kind).containsExactly("removed");
        assertThat(diff.files().get(0).path()).contains("Application.java");
    }

    @Test
    void reportsConfigurationChangesAsCapabilityChanges() {
        JsonNode rightNode = parse(LEFT).deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode)
                        rightNode.path("capabilities").get(0).path("configuration"))
                .put("tokenName", "other-token");
        PlanDiff diff = PlanDiff.diff(parse(LEFT), rightNode);

        assertThat(diff.capabilities()).hasSize(1);
        assertThat(diff.capabilities().get(0).kind()).isEqualTo("changed");
        assertThat(diff.capabilities().get(0).capability()).isEqualTo("authentication");
        assertThat(diff.capabilities().get(0).leftConfiguration()).contains("acme-token");
        assertThat(diff.capabilities().get(0).rightConfiguration()).contains("other-token");
    }

    private static JsonNode parse(String json) {
        return Json.parseJson(json);
    }
}
