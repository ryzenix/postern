package io.github.ryzenix.postern.tenancy.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EnvironmentRepository extends JpaRepository<Environment, UUID> {

    List<Environment> findByProjectIdOrderByCreatedAtAscEnvironmentKeyAsc(UUID projectId);

    Optional<Environment> findByProjectIdAndEnvironmentKey(UUID projectId, String environmentKey);
}