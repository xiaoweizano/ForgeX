package ${project.packageName}.rbac;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data repositories used by the RBAC provider. */
public final class RbacRepositories {

    private RbacRepositories() {}

    public interface RoleRepository extends JpaRepository<RbacRole, String> {}

    public interface PermissionRepository extends JpaRepository<RbacPermission, String> {}

    public interface AccountRoleRepository extends JpaRepository<RbacAccountRole, String> {

        List<RbacAccountRole> findByAccount(String account);
    }

    public interface RolePermissionRepository extends JpaRepository<RbacRolePermission, String> {

        List<RbacRolePermission> findByRoleCodeIn(List<String> roleCodes);
    }
}