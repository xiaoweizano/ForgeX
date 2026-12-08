package ${project.packageName}.rbac;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A permission string such as {@code user:read} or {@code rbac:admin}. */
@Entity
@Table(name = "rbac_permission")
public class RbacPermission {

    @Id
    @Column(name = "code", length = 100, nullable = false)
    private String code;

    @Column(name = "description", length = 200)
    private String description;

    protected RbacPermission() {
        // for JPA
    }

    public RbacPermission(String code, String description) {
        this.code = code;
        this.description = description;
    }

    public String getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }
}