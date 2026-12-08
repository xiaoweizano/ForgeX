package ${project.packageName}.rbac;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** Assignment of a permission to a role. */
@TableName("rbac_role_permission")
public class RbacRolePermission {

    @TableId(type = IdType.INPUT)
    private String id;

    private String roleCode;

    private String permissionCode;

    public RbacRolePermission() {
        // for the mapper
    }

    public RbacRolePermission(String roleCode, String permissionCode) {
        this.id = roleCode + "|" + permissionCode;
        this.roleCode = roleCode;
        this.permissionCode = permissionCode;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }

    public String getPermissionCode() {
        return permissionCode;
    }

    public void setPermissionCode(String permissionCode) {
        this.permissionCode = permissionCode;
    }
}