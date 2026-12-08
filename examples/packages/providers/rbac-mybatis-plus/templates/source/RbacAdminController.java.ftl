package ${project.packageName}.rbac;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Administration API for roles and role assignments, guarded by the configured admin permission. */
@RestController
@RequestMapping("/api/admin/rbac")
// Annotation values are compile-time constants: the permission code must stay in sync with the
// bootstrap's seeded admin permission (default rbac:admin), so it is written literally here.
@SaCheckPermission("rbac:admin")
public class RbacAdminController {

    private final RbacService rbac;

    public RbacAdminController(RbacService rbac) {
        this.rbac = rbac;
    }

    public record RoleView(String code, String name, boolean builtIn) {}

    public record PermissionView(String code, String description) {}

    public record CreateRoleRequest(
            @NotBlank @Size(max = 64) @Pattern(regexp = "^[a-z][a-z0-9_-]{1,63}$") String code,
            @NotBlank @Size(max = 120) String name) {}

    public record RoleAssignmentRequest(
            @NotBlank @Size(max = 64) String account,
            @NotBlank @Size(max = 64) String roleCode) {}

    public record PermissionAssignmentRequest(
            @NotBlank @Size(max = 64) String roleCode,
            @NotBlank @Size(max = 100) String permissionCode) {}

    @GetMapping("/roles")
    public List<RoleView> roles() {
        return rbac.allRoles().stream()
                .map(role -> new RoleView(role.getCode(), role.getName(), role.isBuiltIn()))
                .toList();
    }

    @GetMapping("/permissions")
    public List<PermissionView> permissions() {
        return rbac.allPermissions().stream()
                .map(permission -> new PermissionView(permission.getCode(), permission.getDescription()))
                .toList();
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    public RoleView createRole(@Valid @RequestBody CreateRoleRequest request) {
        try {
            RbacRole role = rbac.createRole(request.code(), request.name());
            return new RoleView(role.getCode(), role.getName(), role.isBuiltIn());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @PostMapping("/assignments")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assignRole(@Valid @RequestBody RoleAssignmentRequest request) {
        try {
            rbac.grantRole(request.account(), request.roleCode());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @PostMapping("/assignments/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeRole(@Valid @RequestBody RoleAssignmentRequest request) {
        rbac.revokeRole(request.account(), request.roleCode());
    }

    @PostMapping("/permissions/grant")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void grantPermission(@Valid @RequestBody PermissionAssignmentRequest request) {
        try {
            rbac.grantPermission(request.roleCode(), request.permissionCode());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @PostMapping("/permissions/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokePermission(@Valid @RequestBody PermissionAssignmentRequest request) {
        rbac.revokePermission(request.roleCode(), request.permissionCode());
    }
}