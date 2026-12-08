package ${project.packageName}.rbac;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** MyBatis-Plus mappers used by the RBAC provider. */
public final class RbacRepositories {

    private RbacRepositories() {}

    @Mapper
    public interface RoleMapper extends BaseMapper<RbacRole> {}

    @Mapper
    public interface PermissionMapper extends BaseMapper<RbacPermission> {}

    @Mapper
    public interface AccountRoleMapper extends BaseMapper<RbacAccountRole> {}

    @Mapper
    public interface RolePermissionMapper extends BaseMapper<RbacRolePermission> {}
}