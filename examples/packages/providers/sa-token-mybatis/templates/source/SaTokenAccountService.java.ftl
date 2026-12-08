package ${project.packageName}.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Verifies credentials with BCrypt, enforces the configured password policy and applies a simple
 * failed-attempt lockout. Tokens are issued by the controller through Sa-Token after a successful
 * verification.
 */
@Service
public class SaTokenAccountService {

    private static final Pattern PASSWORD_POLICY =
            Pattern.compile("^(?=.*[A-Za-z])(?=.*[0-9]).{8,128}$");

    private final SaTokenAccountRepository repository;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final int maxLoginAttempts;
    private final int lockSeconds;
    private final int minPasswordLength;

    public SaTokenAccountService(
            SaTokenAccountRepository repository,
            @Value("${"$"}{forgex.auth.max-login-attempts:5}") int maxLoginAttempts,
            @Value("${"$"}{forgex.auth.lock-seconds:900}") int lockSeconds,
            @Value("${"$"}{forgex.auth.min-password-length:10}") int minPasswordLength) {
        this.repository = repository;
        this.maxLoginAttempts = maxLoginAttempts;
        this.lockSeconds = lockSeconds;
        this.minPasswordLength = minPasswordLength;
    }

    /** Returns the account when the credentials are valid; otherwise empty without leaking why. */
    public Optional<SaTokenAccount> authenticate(String username, String rawPassword) {
        SaTokenAccount account = repository.selectById(username);
        long now = Instant.now().getEpochSecond();
        if (account == null) {
            // Constant-ish work for unknown users to reduce trivial user enumeration by timing.
            passwordEncoder.matches(rawPassword, "$2a$10$7EqJtq98hPqEX7fNZaFWoOhi5B1n0Q0y8Z4sB4yBkY1VbM9e9K7gG");
            return Optional.empty();
        }
        if (account.isLocked(now)) {
            return Optional.empty();
        }
        if (!passwordEncoder.matches(rawPassword, account.getPasswordHash())) {
            account.recordFailedAttempt(now, maxLoginAttempts, lockSeconds);
            repository.updateById(account);
            return Optional.empty();
        }
        account.resetFailures();
        repository.updateById(account);
        return Optional.of(account);
    }

    public SaTokenAccount register(String username, String rawPassword, String displayName) {
        if (repository.selectById(username) != null) {
            throw new IllegalArgumentException("Account already exists");
        }
        validatePassword(rawPassword);
        SaTokenAccount account = new SaTokenAccount(username, passwordEncoder.encode(rawPassword), displayName);
        repository.insert(account);
        return account;
    }

    public void changePassword(String username, String rawPassword) {
        validatePassword(rawPassword);
        SaTokenAccount account = repository.selectById(username);
        if (account == null) {
            throw new IllegalArgumentException("Account not found");
        }
        account.changePassword(passwordEncoder.encode(rawPassword));
        repository.updateById(account);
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