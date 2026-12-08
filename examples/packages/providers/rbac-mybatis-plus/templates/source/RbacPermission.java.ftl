package ${project.packageName}.rbac;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** A permission string such as {@code user:read} or {@code rbac:admin}. */
@TableName("rbac_permission")
public class RbacPermission {

    @TableId(type = IdType.INPUT)
    private String code;

    private String description;

    public RbacPermission() {
        // for the mapper
    }

    public RbacPermission(String code, String description) {
        this.code = code;
        this.description = description;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}