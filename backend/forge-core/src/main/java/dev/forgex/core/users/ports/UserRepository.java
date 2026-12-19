package dev.forgex.core.users.ports;

import dev.forgex.core.users.AppUser;
import java.util.List;
import java.util.Optional;

/** Persistence port for platform accounts (ADR-026). */
public interface UserRepository {

    Optional<AppUser> findByUsername(String username);

    Optional<AppUser> findById(String id);

    List<AppUser> list();

    long count();

    void insert(AppUser user);

    void update(AppUser user);
}
