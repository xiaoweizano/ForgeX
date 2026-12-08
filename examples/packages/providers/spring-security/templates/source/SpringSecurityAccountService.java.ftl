package ${project.packageName}.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies credentials with the configured {@link PasswordEncoder}, enforces the configured
 * password policy and applies a simple failed-attempt lockout. The controller stores the
 * authenticated session after a successful verification.
 */
@Service
public class SpringSecurityAccountService {

    private static final Pattern PASSWORD_POLICY =
            Pattern.compile("^(?=.*[A-Za-z])(?=.*[0-9]).{8,128}$");

    private final SpringSecurityAccountRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final int maxLoginAttempts;
    private final int lockSeconds;
    private final int minPasswordLength;

    public SpringSecurityAccountService(
            SpringSecurityAccountRepository repository,
            PasswordEncoder passwordEncoder,
            @Value("${"$"}{forgex.auth.max-login-attempts:5}") int maxLoginAttempts,
            @Value("${"$"}{forgex.auth.lock-seconds:900}") int lockSeconds,
            @Value("${"$"}{forgex.auth.min-password-length:10}") int minPasswordLength) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.maxLoginAttempts = maxLoginAttempts;
        this.lockSeconds = lockSeconds;
        this.minPasswordLength = minPasswordLength;
    }

    /** Returns the account when the credentials are valid; otherwise empty without leaking why. */
    @Transactional
    public Optional<SpringSecurityAccount> authenticate(String username, String rawPassword) {
        SpringSecurityAccount account = repository.findById(username).orElse(null);
        long now = Instant.now().getEpochSecond();
        if (account == null) {
            // Constant-ish work for unknown users to avoid trivial user enumeration by timing.
            passwordEncoder.matches(rawPassword, "$2a$10$7EqJtq98hPqEX7fNZaFWoOhi5B1n0Q0y8Z4sB4yBkY1VbM9e9K7gG");
            return Optional.empty();
        }
        if (account.isLocked(now)) {
            return Optional.empty();
        }
        if (!passwordEncoder.matches(rawPassword, account.getPasswordHash())) {
            account.recordFailedAttempt(now, maxLoginAttempts, lockSeconds);
            repository.save(account);
            return Optional.empty();
        }
        account.resetFailures();
        repository.save(account);
        return Optional.of(account);
    }

    @Transactional
    public SpringSecurityAccount register(String username, String rawPassword, String displayName) {
        if (repository.existsById(username)) {
            throw new IllegalArgumentException("Account already exists");
        }
        validatePassword(rawPassword);
        return repository.save(new SpringSecurityAccount(
                username, passwordEncoder.encode(rawPassword), displayName));
    }

    @Transactional
    public void changePassword(String username, String rawPassword) {
        validatePassword(rawPassword);
        repository
                .findById(username)
                .orElseThrow(() -> new IllegalArgumentException("Account not found"))
                .changePassword(passwordEncoder.encode(rawPassword));
    }

    private void validatePassword(String rawPassword) {
        if (rawPassword == null
                || rawPassword.length() < minPasswordLength
                || !PASSWORD_POLICY.matcher(rawPassword).matches()) {
            throw new IllegalArgumentException(
                    "Password must be at least " + minPasswordLength + " characters and contain letters and digits");
        }
    }
}
