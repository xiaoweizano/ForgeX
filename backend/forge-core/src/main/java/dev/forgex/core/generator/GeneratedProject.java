package dev.forgex.core.generator;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;

/** Result of rendering one generation plan. */
public record GeneratedProject(
        String planHash, Map<String, byte[]> files, byte[] zip, String zipSha256, JsonNode report) {

    public GeneratedProject {
        files = Map.copyOf(files);
        zip = zip.clone();
    }

    public byte[] zipCopy() {
        return zip.clone();
    }
}
