package ${project.packageName}.audit;

import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only audit query API for auditors; every other /api route stays authenticated. */
@RestController
@RequestMapping("/api/audit")
public class AuditQueryController {

    private final AuditService auditService;

    public AuditQueryController(AuditService auditService) {
        this.auditService = auditService;
    }

    public record AuditView(
            String actor,
            String action,
            String resource,
            String ipAddress,
            String outcome,
            String createdAt) {}

    @GetMapping("/records")
    public Page<AuditView> records(
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String outcome,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return auditService.search(actor, action, outcome, page, size).map(AuditQueryController::toView);
    }

    private static AuditView toView(AuditRecord record) {
        return new AuditView(
                record.getActor(),
                record.getAction(),
                record.getResource(),
                record.getIpAddress(),
                record.getOutcome(),
                record.getCreatedAt().toString());
    }
}
