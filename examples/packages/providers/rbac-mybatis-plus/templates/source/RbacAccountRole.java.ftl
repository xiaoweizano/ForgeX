package ${project.packageName}.rbac;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** Assignment of an account to a role. {@code account} matches the authentication provider's username. */
@TableName("rbac_account_role")
public class RbacAccountRole {

    @TableId(type = IdType.INPUT)
    private String id;

    private String account;

    private String roleCode;

    public RbacAccountRole() {
        // for the mapper
    }

    public RbacAccountRole(String account, String roleCode) {
        this.id = account + "|" + roleCode;
        this.account = account;
        this.roleCode = roleCode;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getAccount() {
        return account;
    }

    public void setAccount(String account) {
        this.account = account;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }
}