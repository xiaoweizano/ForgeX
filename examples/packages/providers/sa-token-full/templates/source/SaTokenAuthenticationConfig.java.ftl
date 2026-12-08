package ${project.packageName}.auth;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Requires a valid Sa-Token session for every {@code /api/**} route except authentication and
 * health endpoints.
 */
@Configuration
public class SaTokenAuthenticationConfig implements WebMvcConfigurer {

    private static final String[] PROTECTED = {"/api/**"};

    private static final String[] PUBLIC = {
        "/api/auth/login", "/api/auth/logout", "/api/auth/register", "/api/health/**"
    };

    @Override
    public void addInterceptors(@NonNull InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns(PROTECTED)
                .excludePathPatterns(PUBLIC);
    }
}