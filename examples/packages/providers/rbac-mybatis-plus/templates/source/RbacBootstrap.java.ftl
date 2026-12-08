package ${project.packageName}.rbac;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Seeds built-in roles and permissions on startup (idempotent). The {@code ADMIN} role receives the
 * configured administration permission and is granted to the bootstrap administrator account.
 */
@Component
public class RbacBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RbacBootstrap.class);

    private final RbacRepositories.RoleMapper roles;
    private final RbacRepositories.PermissionMapper permissions;
    private final RbacRepositories.RolePermissionMapper rolePermissions;
    private final RbacRepositories.AccountRoleMapper accountRoles;
    private final String adminPermission;

    public RbacBootstrap(
            RbacRepositories.RoleMapper roles,
            RbacRepositories.PermissionMapper permissions,
            RbacRepositories.RolePermissionMapper rolePermissions,
            RbacRepositories.AccountRoleMapper accountRoles,
            @Value("${"$"}{forgex.rbac.admin-permission:rbac:admin}") String adminPermission) {
        this.roles = roles;
        this.permissions = permissions;
        this.rolePermissions = rolePermissions;
        this.accountRoles = accountRoles;
        this.adminPermission = adminPermission;
    }

    @Override
    public void run(ApplicationArguments args) {
        seedRole("ADMIN", "Administrator", true);
        seedRole("USER", "Standard user", true);
        seedPermission(adminPermission, "Administration access");
        seedPermission("user:read", "Read own profile");
        seedPermission("user:update", "Update own profile");
        assignPermission("ADMIN", adminPermission);
        if (accountRoles.selectList(new QueryWrapper<RbacAccountRole>().eq("account", "admin")).isEmpty()) {
            accountRoles.insert(new RbacAccountRole("admin", "ADMIN"));
            log.info("Granted built-in ADMIN role to the 'admin' account.");
        }
    }

    private void seedRole(String code, String name, boolean builtIn) {
        if (roles.selectById(code) == null) {
            roles.insert(new RbacRole(code, name, builtIn));
        }
    }

    private void seedPermission(String code, String description) {
        if (permissions.selectById(code) == null) {
            permissions.insert(new RbacPermission(code, description));
        }
    }

    private void assignPermission(String roleCode, String permissionCode) {
        if (roles.selectById(roleCode) == null || permissions.selectById(permissionCode) == null) {
            return;
        }
        if (rolePermissions.selectById(roleCode + "|" + permissionCode) == null) {
            rolePermissions.insert(new RbacRolePermission(roleCode, permissionCode));
        }
    }
}