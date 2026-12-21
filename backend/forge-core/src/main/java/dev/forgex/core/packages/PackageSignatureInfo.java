package dev.forgex.core.packages;

/** Signature evaluation of one imported archive (V2.1). */
public record PackageSignatureInfo(String publisherId, String keyId, Status status, boolean keyFromRegistry) {

    public enum Status {
        /** No signing block was present in the manifest. */
        NONE,
        /** Signing block present and verified against a publisher key. */
        VERIFIED
    }

    public static final PackageSignatureInfo NONE = new PackageSignatureInfo(null, null, Status.NONE, false);

    public PackageSignatureInfo {
        status = status == null ? Status.NONE : status;
    }

    public boolean verified() {
        return status == Status.VERIFIED;
    }
}
