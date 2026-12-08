package ${project.packageName}.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Login account with a BCrypt password hash and simple lockout bookkeeping. */
@Entity
@Table(name = "auth_account")
public class SaTokenAccount {

    @Id
    @Column(name = "username", length = 64, nullable = false)
    private String username;

    @Column(name = "password_hash", length = 100, nullable = false)
    private String passwordHash;

    @Column(name = "display_name", length = 120)
    private String displayName;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "locked_until_epoch_second", nullable = false)
    private long lockedUntilEpochSecond;

    protected SaTokenAccount() {
        // for JPA
    }

    public SaTokenAccount(String username, String passwordHash, String displayName) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.failedAttempts = 0;
        this.lockedUntilEpochSecond = 0L;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public long getLockedUntilEpochSecond() {
        return lockedUntilEpochSecond;
    }

    public boolean isLocked(long nowEpochSecond) {
        return lockedUntilEpochSecond > nowEpochSecond;
    }

    public void recordFailedAttempt(long nowEpochSecond, int maxAttempts, int lockSeconds) {
        failedAttempts = failedAttempts + 1;
        if (failedAttempts >= maxAttempts) {
            failedAttempts = 0;
            lockedUntilEpochSecond = nowEpochSecond + lockSeconds;
        }
    }

    public void resetFailures() {
        failedAttempts = 0;
        lockedUntilEpochSecond = 0L;
    }

    public void changePassword(String newPasswordHash) {
        this.passwordHash = newPasswordHash;
        resetFailures();
    }
}