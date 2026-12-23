package io.github.ryzenix.postern.sdk.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SdkKeyRepository extends JpaRepository<SdkKey, UUID> {

    List<SdkKey> findByEnvironmentIdOrderByCreatedAtDesc(UUID environmentId);

    /** Always scoped by environment: a key id from another environment finds nothing. */
    Optional<SdkKey> findByIdAndEnvironmentId(UUID id, UUID environmentId);
}