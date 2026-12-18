package ${project.packageName}.rbac;

import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to {@link RbacPermission} rows. */
public interface PermissionRepository extends JpaRepository<RbacPermission, String> {}
