package dev.forgex.core.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.security.PasswordHashes;
import dev.forgex.core.users.ports.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class UserServiceTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final UserService service = new UserService(
            users,
            () -> "user-" + users.counter.incrementAndGet(),
            Clock.fixed(Instant.parse("2026-12-19T00:00:00Z"), ZoneOffset.UTC));

    @Test
    void createsAccountsWithHashedPasswords() {
        AppUser user = service.create("alice", "long-enough-pw", "Alice", UserRole.MEMBER);

        assertThat(user.username()).isEqualTo("alice");
        assertThat(user.role()).isEqualTo(UserRole.MEMBER);
        assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.passwordHash()).startsWith("pbkdf2$");
        assertThat(PasswordHashes.verify("long-enough-pw", user.passwordHash())).isTrue();
    }

    @Test
    void enforcesValidationAndUniqueUsernames() {
        assertThatThrownBy(() -> service.create("Bad Name", "long-enough-pw", null, UserRole.MEMBER))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> service.create("bob", "short", null, UserRole.MEMBER))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.VALIDATION_FAILED));
        service.create("bob", "long-enough-pw", null, UserRole.MEMBER);
        assertThatThrownBy(() -> service.create("bob", "long-enough-pw", null, UserRole.MEMBER))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.CONFLICT));
    }

    @Test
    void keepsAtLeastOneActiveAdministrator() {
        AppUser admin = service.create("root", "long-enough-pw", null, UserRole.ADMIN);

        assertThatThrownBy(() -> service.update(admin.id(), null, UserRole.MEMBER, null))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.CONFLICT));
        assertThatThrownBy(() -> service.update(admin.id(), null, null, UserStatus.DISABLED))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.CONFLICT));

        AppUser second = service.create("root2", "long-enough-pw", null, UserRole.ADMIN);
        AppUser demoted = service.update(second.id(), null, UserRole.MEMBER, null);
        assertThat(demoted.role()).isEqualTo(UserRole.MEMBER);
    }

    @Test
    void resetsPasswords() {
        AppUser user = service.create("carol", "long-enough-pw", null, UserRole.MEMBER);

        AppUser updated = service.resetPassword(user.id(), "another-long-pw");

        assertThat(PasswordHashes.verify("another-long-pw", updated.passwordHash()))
                .isTrue();
        assertThat(PasswordHashes.verify("long-enough-pw", updated.passwordHash()))
                .isFalse();
    }

    @Test
    void bootstrapsTheAdministratorOnlyOnceAndOnlyWhenEmpty() {
        assertThat(service.ensureBootstrapAdmin("ops", null)).isFalse();

        String hash = PasswordHashes.hash("bootstrap-pw");
        assertThat(service.ensureBootstrapAdmin("ops", hash)).isTrue();
        assertThat(service.ensureBootstrapAdmin("ops", hash)).isFalse();
        assertThat(users.count()).isEqualTo(1);
        assertThat(users.list().get(0).role()).isEqualTo(UserRole.ADMIN);
        assertThat(users.list().get(0).passwordHash()).isEqualTo(hash);
    }

    private static final class InMemoryUsers implements UserRepository {
        private final Map<String, AppUser> records = new LinkedHashMap<>();
        private final AtomicInteger counter = new AtomicInteger();

        @Override
        public Optional<AppUser> findByUsername(String username) {
            return records.values().stream()
                    .filter(user -> user.username().equals(username))
                    .findFirst();
        }

        @Override
        public Optional<AppUser> findById(String id) {
            return Optional.ofNullable(records.get(id));
        }

        @Override
        public List<AppUser> list() {
            return List.copyOf(records.values());
        }

        @Override
        public long count() {
            return records.size();
        }

        @Override
        public void insert(AppUser user) {
            records.put(user.id(), user);
        }

        @Override
        public void update(AppUser user) {
            records.put(user.id(), user);
        }
    }
}
