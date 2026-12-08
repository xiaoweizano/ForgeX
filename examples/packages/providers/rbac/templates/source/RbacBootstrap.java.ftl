package ${project.packageName}.rbac;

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

    private final RbacRepositories.RoleRepository roles;
    private final RbacRepositories.PermissionRepository permissions;
    private final RbacRepositories.RolePermissionRepository rolePermissions;
    private final RbacRepositories.AccountRoleRepository accountRoles;
    private final String adminPermission;

    public RbacBootstrap(
            RbacRepositories.RoleRepository roles,
            RbacRepositories.PermissionRepository permissions,
            RbacRepositories.RolePermissionRepository rolePermissions,
            RbacRepositories.AccountRoleRepository accountRoles,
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
        if (accountRoles.findByAccount("admin").isEmpty()) {
            accountRoles.save(new RbacAccountRole("admin", "ADMIN"));
            log.info("Granted built-in ADMIN role to the 'admin' account.");
        }
    }

    private void seedRole(String code, String name, boolean builtIn) {
        if (roles.existsById(code)) {
            return;
        }
        roles.save(new RbacRole(code, name, builtIn));
    }

    private void seedPermission(String code, String description) {
        if (permissions.existsById(code)) {
            return;
        }
        permissions.save(new RbacPermission(code, description));
    }

    private void assignPermission(String roleCode, String permissionCode) {
        if (!roles.existsById(roleCode) || !permissions.existsById(permissionCode)) {
            return;
        }
        if (rolePermissions.findById(roleCode + "|" + permissionCode).isPresent()) {
            return;
        }
        rolePermissions.save(new RbacRolePermission(roleCode, permissionCode));
    }
}