package dev.forgex.core.resolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ForgeXException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** V2.1 custom organization templates: validation, path safety and settings round-trip. */
class OrganizationTemplateTest {

    @Test
    void validatesSortsAndRoundTripsFiles() {
        OrganizationTemplate template = OrganizationTemplate.validate(List.of(
                new OrganizationTemplate.FileTemplate("docs/CODEOWNERS", "* @acme/team\n"),
                new OrganizationTemplate.FileTemplate("LICENSE.acme", "Proprietary ${project.groupId}\n")));

        assertThat(template.enabled()).isTrue();
        assertThat(template.files())
                .extracting(OrganizationTemplate.FileTemplate::path)
                .containsExactly("LICENSE.acme", "docs/CODEOWNERS");

        // Round-trip through the stored platform setting value.
        String stored = template.toSettingValue();
        OrganizationTemplate restored = OrganizationTemplate.parse(Map.of(OrganizationTemplate.SETTING_KEY, stored));
        assertThat(restored.files()).isEqualTo(template.files());
    }

    @Test
    void rejectsUnsafePathsAndInvalidContent() {
        assertThatThrownBy(() -> OrganizationTemplate.validate(
                        List.of(new OrganizationTemplate.FileTemplate("../escape.txt", "x"))))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("Invalid organization template path");
        assertThatThrownBy(() ->
                        OrganizationTemplate.validate(List.of(new OrganizationTemplate.FileTemplate("/abs.txt", "x"))))
                .isInstanceOf(ForgeXException.class);
        assertThatThrownBy(() ->
                        OrganizationTemplate.validate(List.of(new OrganizationTemplate.FileTemplate("a\\b.txt", "x"))))
                .isInstanceOf(ForgeXException.class);
        assertThatThrownBy(() -> OrganizationTemplate.validate(List.of(
                        new OrganizationTemplate.FileTemplate("a.txt", "x"),
                        new OrganizationTemplate.FileTemplate("a.txt", "y"))))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("Duplicate");
        assertThatThrownBy(() -> OrganizationTemplate.validate(
                        List.of(new OrganizationTemplate.FileTemplate("empty.txt", "   "))))
                .isInstanceOf(ForgeXException.class);
        assertThatThrownBy(() -> OrganizationTemplate.validate(
                        List.of(new OrganizationTemplate.FileTemplate("big.txt", "x".repeat(32_769)))))
                .isInstanceOf(ForgeXException.class);
    }

    @Test
    void pathRulesMatchSafeSegments() {
        assertThat(OrganizationTemplate.pathValid("CODEOWNERS")).isTrue();
        assertThat(OrganizationTemplate.pathValid("docs/ARCHITECTURE.md")).isTrue();
        assertThat(OrganizationTemplate.pathValid(".github/workflows/org.yml")).isTrue();
        assertThat(OrganizationTemplate.pathValid("")).isFalse();
        assertThat(OrganizationTemplate.pathValid("a//b")).isFalse();
        assertThat(OrganizationTemplate.pathValid("a/./b")).isFalse();
        assertThat(OrganizationTemplate.pathValid("a/../b")).isFalse();
        assertThat(OrganizationTemplate.pathValid("dir/")).isFalse();
        assertThat(OrganizationTemplate.pathValid("bad name.txt")).isFalse();
    }

    @Test
    void malformedStoredSettingIsTreatedAsDisabled() {
        assertThat(OrganizationTemplate.parse(Map.of(OrganizationTemplate.SETTING_KEY, "{not json"))
                        .enabled())
                .isFalse();
        assertThat(OrganizationTemplate.parse(Map.of()).enabled()).isFalse();
        assertThat(OrganizationTemplate.disabled().files()).isEmpty();
    }

    @Test
    void capsTheNumberOfFiles() {
        List<OrganizationTemplate.FileTemplate> many = new java.util.ArrayList<>();
        for (int i = 0; i < OrganizationTemplate.MAX_FILES + 1; i++) {
            many.add(new OrganizationTemplate.FileTemplate("f" + i + ".txt", "content"));
        }
        assertThatThrownBy(() -> OrganizationTemplate.validate(many))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("At most");
    }
}
