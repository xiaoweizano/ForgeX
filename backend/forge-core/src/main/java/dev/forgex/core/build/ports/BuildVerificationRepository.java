package dev.forgex.core.build.ports;

import dev.forgex.core.build.BuildVerificationRecord;
import java.util.Optional;

/** Persistence port for build verification attempts. */
public interface BuildVerificationRepository {

    void insert(BuildVerificationRecord record);

    void update(BuildVerificationRecord record);

    Optional<BuildVerificationRecord> findLatestByJob(String jobId);
}
