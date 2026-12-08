package dev.forgex.core.build.ports;

import dev.forgex.core.build.BuildVerificationOutcome;
import dev.forgex.core.build.BuildVerificationPolicy;

/**
 * Runs build tooling against a generated artifact inside an isolated, disposable workspace.
 * Implementations must enforce timeouts, process-tree termination, output caps and cleanup.
 * Command profiles are reported from the policy, so implementations only run the build.
 */
@FunctionalInterface
public interface BuildVerifier {

    BuildVerificationOutcome verify(byte[] artifactZip, BuildVerificationPolicy policy);
}
