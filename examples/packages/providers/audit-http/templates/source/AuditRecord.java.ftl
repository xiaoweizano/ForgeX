package ${project.packageName}.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One audit trail entry: who did what to which resource, from where, with which outcome. */
@Entity
@Table(name = "audit_record")
public class AuditRecord {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "actor", length = 64)
    private String actor;

    @Column(name = "action", length = 160, nullable = false)
    private String action;

    @Column(name = "resource", length = 200)
    private String resource;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "outcome", length = 16, nullable = false)
    private String outcome;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditRecord() {
        // for JPA
    }

    public AuditRecord(String actor, String action, String resource, String ipAddress, String outcome) {
        this.id = UUID.randomUUID();
        this.actor = actor;
        this.action = action;
        this.resource = resource;
        this.ipAddress = ipAddress;
        this.outcome = outcome;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getActor() {
        return actor;
    }

    public String getAction() {
        return action;
    }

    public String getResource() {
        return resource;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public String getOutcome() {
        return outcome;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
