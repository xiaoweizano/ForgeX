package ${project.packageName}.rbac;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A role that grants a set of permissions. */
@Entity
@Table(name = "rbac_role")
public class RbacRole {

    @Id
    @Column(name = "code", length = 64, nullable = false)
    private String code;

    @Column(name = "name", length = 120, nullable = false)
    private String name;

    @Column(name = "built_in", nullable = false)
    private boolean builtIn;

    protected RbacRole() {
        // for JPA
    }

    public RbacRole(String code, String name, boolean builtIn) {
        this.code = code;
        this.name = name;
        this.builtIn = builtIn;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public boolean isBuiltIn() {
        return builtIn;
    }
}