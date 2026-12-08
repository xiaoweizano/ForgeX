package ${project.packageName}.audit;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records and queries audit entries. Sensitive values are masked before persistence so
 * credentials, tokens and secrets never land in the trail, even when callers pass raw details.
 */
@Service
public class AuditService {

    private final AuditRecordRepository repository;
    private final List<String> maskedParameters;

    public AuditService(
            AuditRecordRepository repository,
            @Value("${"$"}{forgex.audit.masked-parameters:password,passwordHash,token,secret}") String maskedParameters) {
        this.repository = repository;
        this.maskedParameters = List.of(maskedParameters.split(","))
                .stream()
                .map(String::strip)
                .filter(name -> !name.isEmpty())
                .toList();
    }

    /** Records one audit entry; unknown actors are stored as anonymous. */
    @Transactional
    public void record(String actor, String action, String resource, String ipAddress, String outcome) {
        repository.save(new AuditRecord(
                actor == null || actor.isBlank() ? "anonymous" : actor,
                mask(action),
                mask(resource),
                ipAddress,
                outcome));
    }

    /** Query API for auditors: filtered, newest first, with sensitive values already masked. */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<AuditRecord> search(
            String actor, String action, String outcome, int page, int size) {
        return repository.search(
                (actor == null || actor.isBlank()) ? null : actor,
                (action == null || action.isBlank()) ? null : action,
                (outcome == null || outcome.isBlank()) ? null : outcome,
                org.springframework.data.domain.PageRequest.of(Math.max(0, page), Math.min(200, Math.max(1, size))));
    }

    /** Masks anything that looks like a credential assignment inside free-form text. */
    private String mask(String value) {
        if (value == null) {
            return null;
        }
        String masked = value;
        for (String parameter : maskedParameters) {
            masked = masked.replaceAll(
                    "(?i)(" + java.util.regex.Pattern.quote(parameter) + "\\s*[=:]\\s*)[^\\s&\"',]+",
                    "$1***");
        }
        return masked;
    }
}
