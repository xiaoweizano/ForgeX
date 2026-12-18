package ${project.packageName}.rbac;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** MyBatis-Plus access to {@link RbacRolePermission} rows. */
@Mapper
public interface RolePermissionMapper extends BaseMapper<RbacRolePermission> {}
