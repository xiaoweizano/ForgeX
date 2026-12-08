package ${project.packageName}.rbac;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Assignment of a permission to a role. */
@Entity
@Table(name = "rbac_role_permission")
public class RbacRolePermission {

    @Id
    @Column(name = "id", length = 200, nullable = false)
    private String id;

    @Column(name = "role_code", length = 64, nullable = false)
    private String roleCode;

    @Column(name = "permission_code", length = 100, nullable = false)
    private String permissionCode;

    protected RbacRolePermission() {
        // for JPA
    }

    public RbacRolePermission(String roleCode, String permissionCode) {
        this.id = roleCode + "|" + permissionCode;
        this.roleCode = roleCode;
        this.permissionCode = permissionCode;
    }

    public String getId() {
        return id;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public String getPermissionCode() {
        return permissionCode;
    }
}