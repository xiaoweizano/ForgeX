package ${project.packageName}.auth;

import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for login accounts. Replace with the project's own user store if one exists. */
public interface SaTokenAccountRepository extends JpaRepository<SaTokenAccount, String> {}