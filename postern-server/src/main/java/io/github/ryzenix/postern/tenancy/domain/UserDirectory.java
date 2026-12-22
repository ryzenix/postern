package io.github.ryzenix.postern.tenancy.domain;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Implemented by the identity package, so tenancy never has to import it. */
public interface UserDirectory {

    Optional<UserSummary> findByEmail(String email);

    Map<UUID, UserSummary> findAllById(Collection<UUID> ids);
}