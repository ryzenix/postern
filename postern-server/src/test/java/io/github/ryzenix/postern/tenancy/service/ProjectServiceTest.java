package io.github.ryzenix.postern.tenancy.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.ryzenix.postern.shared.error.ConflictException;
import io.github.ryzenix.postern.shared.error.ForbiddenException;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.tenancy.domain.Environment;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentRepository;
import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.ProjectRepository;
import io.github.ryzenix.postern.tenancy.domain.ProjectView;
import io.github.ryzenix.postern.tenancy.domain.Role;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ProjectServiceTest {

    private final AccessPolicy accessPolicy = mock(AccessPolicy.class);
    private final ProjectRepository projects = mock(ProjectRepository.class);
    private final EnvironmentRepository environments = mock(EnvironmentRepository.class);
    private final ProjectService service = new ProjectService(accessPolicy, projects, environments);

    private final UUID caller = UUID.randomUUID();
    private final UUID orgId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(accessPolicy.requireRole(caller, "acme", Role.EDITOR))
                .thenReturn(new OrganizationAccess(orgId, "acme", "Acme", Instant.now(), Role.EDITOR));
    }

    @Test
    void creatingAProjectCreatesDevStagingAndProdInThatOrder() {
        ProjectView view = service.create(caller, "acme", "web-store", " Web Store ");

        ArgumentCaptor<Environment> captor = ArgumentCaptor.forClass(Environment.class);
        verify(environments, times(3)).save(captor.capture());
        List<Environment> created = captor.getAllValues();
        assertThat(created).extracting(Environment::getEnvironmentKey).containsExactly("dev", "staging", "prod");
        assertThat(created).extracting(Environment::getConfigVersion).containsOnly(0L);
        assertThat(created).extracting(Environment::getProjectId).containsOnly(view.id());
        assertThat(created.get(0).getCreatedAt()).isBefore(created.get(1).getCreatedAt());
        assertThat(created.get(1).getCreatedAt()).isBefore(created.get(2).getCreatedAt());
        assertThat(view.name()).isEqualTo("Web Store");
    }

    @Test
    void aTakenKeyIsRejectedAndNothingIsCreated() {
        when(projects.existsByOrganizationIdAndProjectKey(orgId, "web-store")).thenReturn(true);

        assertThatThrownBy(() -> service.create(caller, "acme", "web-store", "Web Store"))
                .isInstanceOfSatisfying(ConflictException.class, e -> assertThat(e.code()).isEqualTo("KEY_TAKEN"));
        verify(projects, never()).saveAndFlush(any());
        verifyNoInteractions(environments);
    }

    @Test
    void aCallerBelowEditorIsStoppedBeforeAnythingIsRead() {
        when(accessPolicy.requireRole(caller, "acme", Role.EDITOR)).thenThrow(new ForbiddenException("no"));

        assertThatThrownBy(() -> service.create(caller, "acme", "web-store", "Web Store"))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(projects, environments);
    }

    @Test
    void anUnknownProjectIsNotFound() {
        when(accessPolicy.requireRole(caller, "acme", Role.VIEWER))
                .thenReturn(new OrganizationAccess(orgId, "acme", "Acme", Instant.now(), Role.VIEWER));
        when(projects.findByOrganizationIdAndProjectKey(orgId, "ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireProject(caller, "acme", "ghost", Role.VIEWER))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Project not found.");
    }
}