package ${project.packageName}.rbac;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to {@link RbacAccountRole} rows. */
public interface AccountRoleRepository extends JpaRepository<RbacAccountRole, String> {

    List<RbacAccountRole> findByAccount(String account);
}
