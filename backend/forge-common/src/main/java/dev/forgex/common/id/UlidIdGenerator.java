package dev.forgex.common.id;

import com.github.f4b6a3.ulid.UlidCreator;

/** Thread-safe ULID generator backed by ulid-creator's monotonic implementation. */
public final class UlidIdGenerator implements IdGenerator {

    @Override
    public String generate() {
        return UlidCreator.getMonotonicUlid().toString();
    }
}
