package ${project.packageName}.audit;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** JPA repository for audit records with the auditor-facing query filters. */
public interface AuditRecordRepository extends JpaRepository<AuditRecord, UUID> {

    @Query(
            "select r from AuditRecord r"
                    + " where (:actor is null or r.actor = :actor)"
                    + " and (:action is null or lower(r.action) like lower(concat('%', :action, '%')))"
                    + " and (:outcome is null or r.outcome = :outcome)")
    Page<AuditRecord> search(
            @Param("actor") String actor,
            @Param("action") String action,
            @Param("outcome") String outcome,
            Pageable pageable);
}
