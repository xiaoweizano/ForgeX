package ${project.packageName}.datascope;

import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Establishes the data scope for the current request from the authenticated account. A default
 * scope (own records) is applied so scoped queries fail closed unless the application explicitly
 * sets a broader scope; endpoints annotated {@link DataScopeIgnore} mark the request as bypassed,
 * which lets the interceptor run their queries without scope rewriting. Unauthenticated requests
 * run without scope rewriting as well.
 */
public class DataScopeFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(DataScopeFilter.class);

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        try {
            DataScopeContext.Scope scope = resolveScope(request);
            if (scope != null) {
                DataScopeContext.set(scope);
            }
            filterChain.doFilter(request, response);
        } finally {
            DataScopeContext.clearAll();
        }
    }

    private DataScopeContext.Scope resolveScope(HttpServletRequest request) {
        Object handler = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
        if (handler instanceof HandlerMethod method
                && (method.hasMethodAnnotation(DataScopeIgnore.class)
                        || method.getBeanType().isAnnotationPresent(DataScopeIgnore.class))) {
            // Endpoint exclusion: business queries in this request run unscoped.
            DataScopeContext.setBypass(true);
            return null;
        }
        if (!StpUtil.isLogin()) {
            // Unauthenticated requests are rejected by authentication before reaching data queries.
            return null;
        }
        Object loginId = StpUtil.getLoginIdDefaultNull();
        if (loginId == null) {
            return null;
        }
        // The application may set a broader scope (department, explicit departments) before the
        // filter runs; the default is the safe own-records scope.
        return DataScopeContext.Scope.ownRecords(String.valueOf(loginId));
    }
}