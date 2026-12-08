package ${project.packageName}.audit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Registers the HTTP audit interceptor over the API surface. */
@Configuration
public class AuditConfiguration implements WebMvcConfigurer {

    private final AuditService auditService;
    private final String loginPath;

    public AuditConfiguration(
            AuditService auditService,
            @Value("${"$"}{forgex.audit.login-path:/api/auth/login}") String loginPath) {
        this.auditService = auditService;
        this.loginPath = loginPath;
    }

    @Override
    public void addInterceptors(@NonNull InterceptorRegistry registry) {
        registry.addInterceptor(new HttpAuditInterceptor(auditService, loginPath))
                .addPathPatterns("/api/**");
    }
}
