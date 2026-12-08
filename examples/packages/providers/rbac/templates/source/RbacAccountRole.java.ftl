package ${project.packageName}.rbac;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Assignment of an account to a role. {@code account} matches the authentication provider's username. */
@Entity
@Table(name = "rbac_account_role")
public class RbacAccountRole {

    @Id
    @Column(name = "id", length = 200, nullable = false)
    private String id;

    @Column(name = "account", length = 64, nullable = false)
    private String account;

    @Column(name = "role_code", length = 64, nullable = false)
    private String roleCode;

    protected RbacAccountRole() {
        // for JPA
    }

    public RbacAccountRole(String account, String roleCode) {
        this.id = account + "|" + roleCode;
        this.account = account;
        this.roleCode = roleCode;
    }

    public String getId() {
        return id;
    }

    public String getAccount() {
        return account;
    }

    public String getRoleCode() {
        return roleCode;
    }
}