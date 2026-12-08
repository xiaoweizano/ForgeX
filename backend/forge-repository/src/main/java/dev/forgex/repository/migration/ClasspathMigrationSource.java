package dev.forgex.repository.migration;

import dev.forgex.core.platform.DatabaseDialect;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/** Loads {@code db/migration/<dialect>/V###__description.sql} resources from the classpath. */
public final class ClasspathMigrationSource implements MigrationSource {

    private static final Pattern FILE_PATTERN = Pattern.compile("^V([0-9]{3,})__([a-z0-9_]+)\\.sql$");

    private final PathMatchingResourcePatternResolver resolver;

    public ClasspathMigrationSource() {
        this(new PathMatchingResourcePatternResolver());
    }

    ClasspathMigrationSource(PathMatchingResourcePatternResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public List<Migration> load(DatabaseDialect dialect) {
        String location = "classpath*:db/migration/" + dialect.apiName() + "/V*.sql";
        try {
            Resource[] resources = resolver.getResources(location);
            List<Migration> migrations = new ArrayList<>(resources.length);
            Set<Integer> versions = new HashSet<>();
            for (Resource resource : resources) {
                String filename = resource.getFilename();
                if (filename == null) {
                    throw new MigrationException("Migration resource has no filename");
                }
                Matcher matcher = FILE_PATTERN.matcher(filename);
                if (!matcher.matches()) {
                    throw new MigrationException("Invalid migration filename: " + filename);
                }
                int version = Integer.parseInt(matcher.group(1));
                if (!versions.add(version)) {
                    throw new MigrationException("Duplicate migration version V" + matcher.group(1));
                }
                String description = matcher.group(2).replace('_', ' ');
                byte[] bytes = readAllBytes(resource);
                migrations.add(new Migration(
                        version,
                        matcher.group(1),
                        description,
                        filename,
                        new String(bytes, StandardCharsets.UTF_8),
                        sha256(bytes)));
            }
            migrations.sort(Comparator.comparingInt(Migration::version));
            if (migrations.isEmpty()) {
                throw new MigrationException(
                        "No migrations found for dialect " + dialect.apiName() + " at " + location);
            }
            return List.copyOf(migrations);
        } catch (IOException e) {
            throw new MigrationException("Failed to load migrations for " + dialect.apiName(), e);
        }
    }

    private static byte[] readAllBytes(Resource resource) throws IOException {
        try (InputStream inputStream = resource.getInputStream()) {
            return inputStream.readAllBytes();
        }
    }

    static String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
