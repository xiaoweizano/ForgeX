package dev.forgex.api.generation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import dev.forgex.api.web.ErrorDetails;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Validates a project specification document against the bundled {@code project-spec.schema.json}
 * (the runtime copy of the authoring schema; drift-guarded) before typed parsing.
 */
@Component
public class ProjectSpecValidator {

    private static final ObjectMapper MAPPER = dev.forgex.core.packages.Json.mapper();
    private static final JsonSchema SCHEMA = load();

    public JsonNode validate(JsonNode spec) {
        if (spec == null || !spec.isObject()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A project specification object is required.");
        }
        Set<ValidationMessage> errors = SCHEMA.validate(spec);
        if (!errors.isEmpty()) {
            List<ErrorDetails.FieldViolation> violations = new ArrayList<>();
            errors.stream()
                    .sorted(Comparator.comparing(ValidationMessage::getInstanceLocation)
                            .thenComparing(ValidationMessage::getMessage))
                    .forEach(error -> violations.add(new ErrorDetails.FieldViolation(
                            error.getInstanceLocation().toString(), error.getMessage())));
            throw new ForgeXException(
                    ApiErrorCode.VALIDATION_FAILED,
                    ApiErrorCode.VALIDATION_FAILED.defaultMessage(),
                    new ErrorDetails(violations));
        }
        return spec;
    }

    private static JsonSchema load() {
        try (InputStream stream =
                ProjectSpecValidator.class.getResourceAsStream("/schemas/generation/project-spec.schema.json")) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled project-spec schema resource");
            }
            JsonNode node = MAPPER.readTree(stream);
            return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                    .getSchema(node);
        } catch (IOException e) {
            throw new IllegalStateException("Could not load bundled project-spec schema", e);
        }
    }
}
