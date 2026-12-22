package dev.forgex.core.assistant;

import java.util.List;
import java.util.Objects;

/**
 * One AI-proposed project design (V3.1, ADR-045): a family plus capability/provider picks with
 * reasons. This is advice only — turning it into a plan goes through the ordinary
 * {@code ProjectSpec} → {@code Resolver} path, and every selection stays user-editable.
 */
public record AiSuggestion(String familyId, List<Pick> capabilities, String notes) {

    public AiSuggestion {
        Objects.requireNonNull(familyId, "familyId");
        capabilities = List.copyOf(capabilities == null ? List.of() : capabilities);
        notes = notes == null ? "" : notes;
    }

    /** One proposed capability implementation; providerId may be null for template-provided ones. */
    public record Pick(String capabilityId, String providerId, String versionRange, String reason) {}
}
