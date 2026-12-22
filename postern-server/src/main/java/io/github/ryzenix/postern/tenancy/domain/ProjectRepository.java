package io.github.ryzenix.postern.tenancy.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    boolean existsByOrganizationIdAndProjectKey(UUID organizationId, String projectKey);

    Optional<Project> findByOrganizationIdAndProjectKey(UUID organizationId, String projectKey);

    Page<Project> findByOrganizationIdOrderByProjectKey(UUID organizationId, Pageable pageable);
}