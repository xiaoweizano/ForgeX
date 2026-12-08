package ${project.packageName}.datascope;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.DataPermissionInterceptor;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.schema.Table;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Installs the MyBatis-Plus data permission interceptor. The per-table handler applies scope
 * predicates to business tables only: identity infrastructure tables (authentication, RBAC) are
 * exempt so the application's own queries always work, endpoints that set the bypass flag run
 * unscoped, and every other business query fails closed when no scope is resolved.
 */
@Configuration
public class MybatisPlusDataScopeConfig {

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<DataScopeFilter> dataScopeFilter() {
        org.springframework.boot.web.servlet.FilterRegistrationBean<DataScopeFilter> registration =
                new org.springframework.boot.web.servlet.FilterRegistrationBean<>(new DataScopeFilter());
        registration.addUrlPatterns("/api/*");
        registration.setOrder(org.springframework.core.Ordered.LOWEST_PRECEDENCE - 100);
        return registration;
    }

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor(
            @Value("${"$"}{forgex.data-scope.enabled:true}") boolean enabled,
            @Value("${"$"}{forgex.data-scope.table-alias:t}") String tableAlias,
            @Value("${"$"}{forgex.data-scope.department-column:dept_id}") String departmentColumn,
            @Value("${"$"}{forgex.data-scope.owner-column:create_by}") String ownerColumn,
            @Value("${"$"}{forgex.data-scope.exempt-tables:}") String exemptTables) {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        if (!enabled) {
            return interceptor;
        }
        DataScopeConditionBuilder builder =
                new DataScopeConditionBuilder(tableAlias, departmentColumn, ownerColumn);
        Set<String> exempt = Arrays.stream(exemptTables.split(","))
                .map(String::strip)
                .filter(name -> !name.isEmpty())
                .map(name -> name.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
        MultiDataPermissionHandler handler = (Table table, Expression where, String mappedStatementId) -> {
            String tableName = table.getName() == null ? "" : table.getName().toLowerCase(Locale.ROOT);
            if (exempt.contains(tableName) || DataScopeContext.bypass()) {
                // Identity infrastructure and explicitly excluded endpoints run unscoped.
                return null;
            }
            DataScopeContext.Scope scope = DataScopeContext.current();
            return scope == null ? builder.failClosed() : builder.build(table, scope);
        };
        interceptor.addInnerInterceptor(new DataPermissionInterceptor(handler));
        return interceptor;
    }
}
