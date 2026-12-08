package dev.forgex.core.generator;

/** Resource limits for one generation run. */
public record GenerationLimits(int maxFiles, long maxFileBytes, long maxTotalBytes, long maxZipBytes) {

    public GenerationLimits {
        if (maxFiles < 1 || maxFileBytes < 1 || maxTotalBytes < 1 || maxZipBytes < 1) {
            throw new IllegalArgumentException("Generation limits must be positive");
        }
    }

    public static GenerationLimits defaults() {
        return new GenerationLimits(10_000, 4L * 1024 * 1024, 64L * 1024 * 1024, 128L * 1024 * 1024);
    }
}
