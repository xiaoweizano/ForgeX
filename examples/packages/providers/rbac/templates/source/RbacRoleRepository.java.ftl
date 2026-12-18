package ${project.packageName}.rbac;

import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to {@link RbacRole} rows. */
public interface RoleRepository extends JpaRepository<RbacRole, String> {}
