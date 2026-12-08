package ${project.packageName}.auth;

import java.security.SecureRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Bootstraps an initial administrator account when none exists.
 *
 * <p>If {@code FORGEX_ADMIN_PASSWORD} is set (at least 12 characters) it is used; otherwise a
 * random password is generated and logged exactly once at startup so the developer can sign in.
 * The password is never written to the generated files.
 */
@Component
public class SaTokenAccountBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SaTokenAccountBootstrap.class);
    private static final String RANDOM_ALPHABET =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    private static final int RANDOM_LENGTH = 20;

    private final SaTokenAccountRepository repository;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final int minPasswordLength;

    public SaTokenAccountBootstrap(
            SaTokenAccountRepository repository,
            @Value("${"$"}{forgex.auth.min-password-length:10}") int minPasswordLength) {
        this.repository = repository;
        this.minPasswordLength = minPasswordLength;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (repository.count() > 0) {
            return;
        }
        String configured = System.getenv("FORGEX_ADMIN_PASSWORD");
        String password;
        if (configured != null && configured.length() >= 12) {
            password = configured;
            log.info("Created initial 'admin' account from FORGEX_ADMIN_PASSWORD.");
        } else {
            if (configured != null) {
                log.warn("FORGEX_ADMIN_PASSWORD is too short; generating a random administrator password.");
            }
            password = randomPassword(Math.max(RANDOM_LENGTH, minPasswordLength));
            log.warn("Created initial 'admin' account with generated password: {} (change it after first login)",
                    password);
        }
        repository.save(new SaTokenAccount("admin", encoder.encode(password), "Administrator"));
    }

    private static String randomPassword(int length) {
        SecureRandom random = new SecureRandom();
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(RANDOM_ALPHABET.charAt(random.nextInt(RANDOM_ALPHABET.length())));
        }
        return builder.toString();
    }
}