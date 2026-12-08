package ${project.packageName}.datascope;

import cn.dev33.satoken.annotation.SaCheckPermission;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Demonstrates switching the current request's data scope. The effective scope is applied by the
 * MyBatis-Plus interceptor to SELECT/UPDATE/DELETE statements in the same request.
 */
@RestController
@RequestMapping("/api/data-scope")
@SaCheckPermission("user:read")
public class DataScopeController {

    public record ScopeView(String strategy, String account, String department, List<String> explicitDepartments) {}

    @GetMapping("/current")
    public ScopeView current() {
        DataScopeContext.Scope scope = DataScopeContext.current();
        if (scope == null) {
            return new ScopeView("NONE", null, null, List.of());
        }
        return new ScopeView(
                scope.strategy().name(), scope.account(), scope.department(), scope.explicitDepartments());
    }

    public record DepartmentRequest(String department) {}

    @org.springframework.web.bind.annotation.PostMapping("/current-department")
    public ScopeView currentDepartment(
            @org.springframework.web.bind.annotation.RequestBody DepartmentRequest request) {
        DataScopeContext.Scope scope = DataScopeContext.Scope.department(request.department());
        DataScopeContext.set(scope);
        return current();
    }

    public record DescendantsRequest(String department, Set<String> descendants) {}

    @org.springframework.web.bind.annotation.PostMapping("/department-tree")
    public ScopeView departmentTree(
            @org.springframework.web.bind.annotation.RequestBody DescendantsRequest request) {
        DataScopeContext.setDescendantDepartments(request.descendants());
        DataScopeContext.Scope scope = DataScopeContext.Scope.departmentAndDescendants(request.department());
        DataScopeContext.set(scope);
        return current();
    }
}