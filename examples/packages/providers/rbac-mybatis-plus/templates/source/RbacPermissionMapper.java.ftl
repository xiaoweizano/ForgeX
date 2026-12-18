package ${project.packageName}.rbac;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** MyBatis-Plus access to {@link RbacPermission} rows. */
@Mapper
public interface PermissionMapper extends BaseMapper<RbacPermission> {}
