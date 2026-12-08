package ${project.packageName}.auth;

import org.springframework.data.jpa.repository.JpaRepository;

/** JPA repository for the login accounts. */
public interface SpringSecurityAccountRepository extends JpaRepository<SpringSecurityAccount, String> {}
