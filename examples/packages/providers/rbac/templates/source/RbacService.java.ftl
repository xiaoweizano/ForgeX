package ${project.packageName}.rbac;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves roles and permissions for an account with a short-lived per-account cache, and provides
 * the administration operations used by the RBAC controller. Writes invalidate the affected cache.
 */
@Service
public class RbacService {

    private final RbacRepositories.AccountRoleRepository accountRoles;
    private final RbacRepositories.RolePermissionRepository rolePermissions;
    private final RbacRepositories.RoleRepository roles;
    private final RbacRepositories.PermissionRepository permissions;
    private final Duration cacheTtl;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public RbacService(
            RbacRepositories.AccountRoleRepository accountRoles,
            RbacRepositories.RolePermissionRepository rolePermissions,
            RbacRepositories.RoleRepository roles,
            RbacRepositories.PermissionRepository permissions,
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

    @Transactional
    /** Idempotent: granting an existing assignment succeeds without changing state. */
    public void grantRole(String account, String roleCode) {
        requireRole(roleCode);
        if (accountRoles.existsById(account + "|" + roleCode)) {
            return;
        }
        accountRoles.save(new RbacAccountRole(account, roleCode));
        invalidate(account);
    }

    @Transactional
    public void revokeRole(String account, String roleCode) {
        accountRoles.deleteById(account + "|" + roleCode);
        invalidate(account);
    }

    @Transactional
    /** Idempotent: granting an existing permission mapping succeeds without changing state. */
    public void grantPermission(String roleCode, String permissionCode) {
        requireRole(roleCode);
        if (!permissions.existsById(permissionCode)) {
            throw new IllegalArgumentException("Unknown permission: " + permissionCode);
        }
        if (rolePermissions.existsById(roleCode + "|" + permissionCode)) {
            return;
        }
        rolePermissions.save(new RbacRolePermission(roleCode, permissionCode));
        invalidateAll();
    }

    @Transactional
    public void revokePermission(String roleCode, String permissionCode) {
        rolePermissions.deleteById(roleCode + "|" + permissionCode);
        invalidateAll();
    }

    @Transactional
    public RbacRole createRole(String code, String name) {
        if (roles.existsById(code)) {
            throw new IllegalArgumentException("Role already exists: " + code);
        }
        return roles.save(new RbacRole(code, name, false));
    }

    public List<RbacRole> allRoles() {
        return roles.findAll();
    }

    public List<RbacPermission> allPermissions() {
        return permissions.findAll();
    }

    private void requireRole(String roleCode) {
        if (!roles.existsById(roleCode)) {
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
        List<String> roleCodes = accountRoles.findByAccount(account).stream()
                .map(RbacAccountRole::getRoleCode)
                .distinct()
                .toList();
        if (roleCodes.isEmpty()) {
            return new Resolved(List.of(), List.of());
        }
        List<String> permissionCodes = rolePermissions.findByRoleCodeIn(roleCodes).stream()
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