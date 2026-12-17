package dev.forgex.app.config;

import dev.forgex.core.platform.RuntimeMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.nio.file.Path;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Platform configuration. Secrets belong in environment variables, not this object. */
@Validated
@ConfigurationProperties(prefix = "forgex")
public class ForgeXProperties {

    @Valid
    private RuntimeSettings runtime = new RuntimeSettings();

    @Valid
    private StorageSettings storage = new StorageSettings();

    @Valid
    private PlatformSettings platform = new PlatformSettings();

    @Valid
    private ArtifactSettings artifacts = new ArtifactSettings();

    @Valid
    private PackageSettings packages = new PackageSettings();

    @Valid
    private BuildSettings build = new BuildSettings();

    @Valid
    private GitSettings git = new GitSettings();

    @Valid
    private RateLimitSettings rateLimit = new RateLimitSettings();

    @Valid
    private List<PublisherSettings> publishers = List.of();

    public RuntimeSettings getRuntime() {
        return runtime;
    }

    public void setRuntime(RuntimeSettings runtime) {
        this.runtime = runtime;
    }

    public StorageSettings getStorage() {
        return storage;
    }

    public void setStorage(StorageSettings storage) {
        this.storage = storage;
    }

    public PlatformSettings getPlatform() {
        return platform;
    }

    public void setPlatform(PlatformSettings platform) {
        this.platform = platform;
    }

    public ArtifactSettings getArtifacts() {
        return artifacts;
    }

    public void setArtifacts(ArtifactSettings artifacts) {
        this.artifacts = artifacts;
    }

    public PackageSettings getPackages() {
        return packages;
    }

    public void setPackages(PackageSettings packages) {
        this.packages = packages;
    }

    public BuildSettings getBuild() {
        return build;
    }

    public void setBuild(BuildSettings build) {
        this.build = build;
    }

    public GitSettings getGit() {
        return git;
    }

    public void setGit(GitSettings git) {
        this.git = git;
    }

    public RateLimitSettings getRateLimit() {
        return rateLimit;
    }

    public void setRateLimit(RateLimitSettings rateLimit) {
        this.rateLimit = rateLimit;
    }

    public List<PublisherSettings> getPublishers() {
        return publishers;
    }

    public void setPublishers(List<PublisherSettings> publishers) {
        this.publishers = publishers;
    }

    /** Registered package publisher with a Base64 X.509 SubjectPublicKeyInfo (V1.1 groundwork). */
    public static class PublisherSettings {
        @NotBlank
        private String id;

        @NotBlank
        private String publicKey;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getPublicKey() {
            return publicKey;
        }

        public void setPublicKey(String publicKey) {
            this.publicKey = publicKey;
        }
    }

    /** Burst protection for the expensive write endpoints (SECURITY.md §3). */
    public static class RateLimitSettings {
        private boolean enabled = true;

        @Min(1)
        private int importsPerHour = 30;

        @Min(1)
        private int generationsPerHour = 60;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getImportsPerHour() {
            return importsPerHour;
        }

        public void setImportsPerHour(int importsPerHour) {
            this.importsPerHour = importsPerHour;
        }

        public int getGenerationsPerHour() {
            return generationsPerHour;
        }

        public void setGenerationsPerHour(int generationsPerHour) {
            this.generationsPerHour = generationsPerHour;
        }
    }

    public static class RuntimeSettings {
        @NotNull
        private RuntimeMode mode = RuntimeMode.LOCAL;

        public RuntimeMode getMode() {
            return mode;
        }

        public void setMode(RuntimeMode mode) {
            this.mode = mode;
        }
    }

    public static class StorageSettings {
        @NotNull
        private Path root = Path.of("./data");

        public Path getRoot() {
            return root;
        }

        public void setRoot(Path root) {
            this.root = root;
        }
    }

    public static class PlatformSettings {
        @NotBlank
        private String version = "0.1.0-SNAPSHOT";

        @NotBlank
        private String manifestSchemaVersion = "1";

        @NotBlank
        private String catalogVersion = "2026.12.1";

        @NotBlank
        private String generatorVersion = "0.1.0-SNAPSHOT";

        public String getVersion() {
            return version;
        }

        public void setVersion(String version) {
            this.version = version;
        }

        public String getManifestSchemaVersion() {
            return manifestSchemaVersion;
        }

        public void setManifestSchemaVersion(String manifestSchemaVersion) {
            this.manifestSchemaVersion = manifestSchemaVersion;
        }

        public String getCatalogVersion() {
            return catalogVersion;
        }

        public void setCatalogVersion(String catalogVersion) {
            this.catalogVersion = catalogVersion;
        }

        public String getGeneratorVersion() {
            return generatorVersion;
        }

        public void setGeneratorVersion(String generatorVersion) {
            this.generatorVersion = generatorVersion;
        }
    }

    public static class ArtifactSettings {
        @Min(1)
        private int retentionDays = 30;

        public int getRetentionDays() {
            return retentionDays;
        }

        public void setRetentionDays(int retentionDays) {
            this.retentionDays = retentionDays;
        }
    }

    public static class PackageSettings {
        @Min(1)
        private long maxArchiveBytes = 20L * 1024 * 1024;

        @Min(1)
        private int maxEntries = 5_000;

        public long getMaxArchiveBytes() {
            return maxArchiveBytes;
        }

        public void setMaxArchiveBytes(long maxArchiveBytes) {
            this.maxArchiveBytes = maxArchiveBytes;
        }

        public int getMaxEntries() {
            return maxEntries;
        }

        public void setMaxEntries(int maxEntries) {
            this.maxEntries = maxEntries;
        }
    }

    /** Git package import (ADR-015). file:// sources are only accepted in local runtime mode. */
    public static class GitSettings {
        private boolean enabled = true;

        @Min(1)
        private int timeoutSeconds = 120;

        @NotBlank
        private String executable = "git";

        @Min(1)
        private int maxFiles = 20_000;

        @Min(1)
        private long maxTotalBytes = 256L * 1024 * 1024;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public String getExecutable() {
            return executable;
        }

        public void setExecutable(String executable) {
            this.executable = executable;
        }

        public int getMaxFiles() {
            return maxFiles;
        }

        public void setMaxFiles(int maxFiles) {
            this.maxFiles = maxFiles;
        }

        public long getMaxTotalBytes() {
            return maxTotalBytes;
        }

        public void setMaxTotalBytes(long maxTotalBytes) {
            this.maxTotalBytes = maxTotalBytes;
        }
    }

    public static class BuildSettings {
        @Valid
        private VerificationSettings verification = new VerificationSettings();

        public VerificationSettings getVerification() {
            return verification;
        }

        public void setVerification(VerificationSettings verification) {
            this.verification = verification;
        }

        public static class VerificationSettings {
            private boolean enabled = true;

            @Min(30)
            private int timeoutSeconds = 600;

            private int maxLogBytes = 1024 * 1024;

            private boolean offline = false;

            /** Spring property bound from forgex.build.verification.maven-settings. */
            private String mavenSettings;

            /** Executable path or name; resolved via MAVEN_HOME when it is a bare "mvn". */
            private String maven = "mvn";

            private List<String> command = List.of("mvn", "-B", "-ntp", "-DskipTests", "package");

            public boolean isEnabled() {
                return enabled;
            }

            public void setEnabled(boolean enabled) {
                this.enabled = enabled;
            }

            public int getTimeoutSeconds() {
                return timeoutSeconds;
            }

            public void setTimeoutSeconds(int timeoutSeconds) {
                this.timeoutSeconds = timeoutSeconds;
            }

            public int getMaxLogBytes() {
                return maxLogBytes;
            }

            public void setMaxLogBytes(int maxLogBytes) {
                this.maxLogBytes = maxLogBytes;
            }

            public boolean isOffline() {
                return offline;
            }

            public void setOffline(boolean offline) {
                this.offline = offline;
            }

            public String getMaven() {
                return maven;
            }

            public void setMaven(String maven) {
                this.maven = maven;
            }

            public String getMavenSettings() {
                return mavenSettings;
            }

            public void setMavenSettings(String mavenSettings) {
                this.mavenSettings = mavenSettings;
            }

            public List<String> getCommand() {
                return command;
            }

            public void setCommand(List<String> command) {
                this.command = command;
            }
        }
    }
}
