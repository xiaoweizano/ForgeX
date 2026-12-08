package dev.forgex.common.id;

/** Port for generating platform identifiers. Production uses ULIDs; tests may use deterministic IDs. */
@FunctionalInterface
public interface IdGenerator {

    String generate();
}
