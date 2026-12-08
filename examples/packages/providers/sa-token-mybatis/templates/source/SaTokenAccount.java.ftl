package ${project.packageName}.auth;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** Login account with a BCrypt password hash and simple lockout bookkeeping. */
@TableName("auth_account")
public class SaTokenAccount {

    @TableId(type = IdType.INPUT)
    private String username;

    private String passwordHash;

    private String displayName;

    private int failedAttempts;

    private long lockedUntilEpochSecond;

    public SaTokenAccount() {
        // for the mapper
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

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public void setFailedAttempts(int failedAttempts) {
        this.failedAttempts = failedAttempts;
    }

    public long getLockedUntilEpochSecond() {
        return lockedUntilEpochSecond;
    }

    public void setLockedUntilEpochSecond(long lockedUntilEpochSecond) {
        this.lockedUntilEpochSecond = lockedUntilEpochSecond;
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