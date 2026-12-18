package ${project.packageName}.rbac;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to {@link RbacRolePermission} rows. */
public interface RolePermissionRepository extends JpaRepository<RbacRolePermission, String> {

    List<RbacRolePermission> findByRoleCodeIn(List<String> roleCodes);
}
