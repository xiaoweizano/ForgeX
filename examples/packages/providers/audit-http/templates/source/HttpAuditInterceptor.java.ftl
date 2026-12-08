package ${project.packageName}.audit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Records every mutating API call and the login outcome into the audit trail. GET requests and
 * the audit query endpoint itself are not recorded to keep the trail about state changes and to
 * avoid self-referential noise. Actor attribution uses the standard servlet remote user, which
 * Spring Security populates from the authenticated session.
 */
public class HttpAuditInterceptor implements HandlerInterceptor {

    private final AuditService auditService;
    private final String loginPath;

    public HttpAuditInterceptor(AuditService auditService, String loginPath) {
        this.auditService = auditService;
        this.loginPath = loginPath;
    }

    @Override
    public void afterCompletion(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull Object handler,
            Exception exception) {
        if ("GET".equalsIgnoreCase(request.getMethod())) {
            return;
        }
        if (request.getRequestURI().startsWith("/api/audit/")) {
            // Do not audit the audit query endpoint itself.
            return;
        }
        boolean login = loginPath.equals(request.getRequestURI());
        String action = login ? "login" : request.getMethod().toLowerCase() + " " + request.getRequestURI();
        auditService.record(
                request.getRemoteUser(),
                action,
                request.getRequestURI(),
                request.getRemoteAddr(),
                exception != null || response.getStatus() >= 400 ? "failure" : "success");
    }
}
