package ${project.packageName}.rbac;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Resolves roles and permissions for an account with a short-lived per-account cache, and provides
 * the administration operations used by the RBAC controller. Writes invalidate the affected cache.
 */
@Service
public class RbacService {

    private final RbacRepositories.AccountRoleMapper accountRoles;
    private final RbacRepositories.RolePermissionMapper rolePermissions;
    private final RbacRepositories.RoleMapper roles;
    private final RbacRepositories.PermissionMapper permissions;
    private final Duration cacheTtl;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public RbacService(
            RbacRepositories.AccountRoleMapper accountRoles,
            RbacRepositories.RolePermissionMapper rolePermissions,
            RbacRepositories.RoleMapper roles,
            RbacRepositories.PermissionMapper permissions,
            @Value("${"$"}{forgex.rbac.permission-cache-seconds:60}") long cacheSeconds) {
        this.accountRoles = accountRoles;
        this.rolePermissions = rolePermissions;
        this.roles = roles;
        this.permissions = permissions;
        this.cacheTtl = Duration.ofSeconds(Math.max(0, cacheSeconds));
    }

    public Set<String> rolesOf(String account) {
        return new LinkedHashSet<>(cached(account).roles);
    }

    public Set<String> permissionsOf(String account) {
        return new LinkedHashSet<>(cached(account).permissions);
    }

    /** Idempotent: granting an existing assignment succeeds without changing state. */
    public void grantRole(String account, String roleCode) {
        requireRole(roleCode);
        if (accountRoles.selectById(account + "|" + roleCode) != null) {
            return;
        }
        accountRoles.insert(new RbacAccountRole(account, roleCode));
        invalidate(account);
    }

    public void revokeRole(String account, String roleCode) {
        accountRoles.deleteById(account + "|" + roleCode);
        invalidate(account);
    }

    /** Idempotent: granting an existing permission mapping succeeds without changing state. */
    public void grantPermission(String roleCode, String permissionCode) {
        requireRole(roleCode);
        if (permissions.selectById(permissionCode) == null) {
            throw new IllegalArgumentException("Unknown permission: " + permissionCode);
        }
        if (rolePermissions.selectById(roleCode + "|" + permissionCode) != null) {
            return;
        }
        rolePermissions.insert(new RbacRolePermission(roleCode, permissionCode));
        invalidateAll();
    }

    public void revokePermission(String roleCode, String permissionCode) {
        rolePermissions.deleteById(roleCode + "|" + permissionCode);
        invalidateAll();
    }

    public RbacRole createRole(String code, String name) {
        if (roles.selectById(code) != null) {
            throw new IllegalArgumentException("Role already exists: " + code);
        }
        RbacRole role = new RbacRole(code, name, false);
        roles.insert(role);
        return role;
    }

    public List<RbacRole> allRoles() {
        return roles.selectList(null);
    }

    public List<RbacPermission> allPermissions() {
        return permissions.selectList(null);
    }

    private void requireRole(String roleCode) {
        if (roles.selectById(roleCode) == null) {
            throw new IllegalArgumentException("Unknown role: " + roleCode);
        }
    }

    private Resolved cached(String account) {
        CacheEntry entry = cache.get(account);
        if (entry != null && !cacheTtl.isZero() && entry.loadedAt.plus(cacheTtl).isAfter(Instant.now())) {
            return entry.resolved;
        }
        Resolved resolved = load(account);
        if (!cacheTtl.isZero()) {
            cache.put(account, new CacheEntry(resolved, Instant.now()));
        }
        return resolved;
    }

    private Resolved load(String account) {
        List<String> roleCodes = accountRoles
                .selectList(new QueryWrapper<RbacAccountRole>().eq("account", account))
                .stream()
                .map(RbacAccountRole::getRoleCode)
                .distinct()
                .toList();
        if (roleCodes.isEmpty()) {
            return new Resolved(List.of(), List.of());
        }
        List<String> permissionCodes = rolePermissions
                .selectList(new QueryWrapper<RbacRolePermission>().in("role_code", roleCodes))
                .stream()
                .map(RbacRolePermission::getPermissionCode)
                .distinct()
                .toList();
        return new Resolved(roleCodes, permissionCodes);
    }

    private void invalidate(String account) {
        cache.remove(account);
    }

    private void invalidateAll() {
        cache.clear();
    }

    private record Resolved(List<String> roles, List<String> permissions) {}

    private record CacheEntry(Resolved resolved, Instant loadedAt) {}
}