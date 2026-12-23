package io.github.ryzenix.postern.sdk.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.ryzenix.postern.sdk.domain.CreatedSdkKey;
import io.github.ryzenix.postern.sdk.domain.SdkKey;
import io.github.ryzenix.postern.sdk.domain.SdkKeyRepository;
import io.github.ryzenix.postern.sdk.domain.SdkKeyType;
import io.github.ryzenix.postern.shared.error.ForbiddenException;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentAccess;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentView;
import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.ProjectAccess;
import io.github.ryzenix.postern.tenancy.domain.ProjectView;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.service.ProjectService;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SdkKeyServiceTest {

    private final ProjectService projects = mock(ProjectService.class);
    private final SdkKeyRepository keys = mock(SdkKeyRepository.class);
    private final SdkKeyService service = new SdkKeyService(projects, keys, new SdkKeyGenerator());

    private final UUID caller = UUID.randomUUID();
    private final UUID envId = UUID.randomUUID();
    private final UUID keyId = UUID.randomUUID();

    private EnvironmentAccess access(Role role) {
        OrganizationAccess org = new OrganizationAccess(UUID.randomUUID(), "acme", "Acme", Instant.now(), role);
        ProjectView project = new ProjectView(UUID.randomUUID(), "web-store", "Web Store", Instant.now());
        EnvironmentView env = new EnvironmentView(envId, "prod", "Production", 0, Instant.now());
        return new EnvironmentAccess(new ProjectAccess(org, project), env);
    }

    @BeforeEach
    void setUp() {
        when(projects.requireEnvironment(caller, "acme", "web-store", "prod", Role.EDITOR))
                .thenReturn(access(Role.EDITOR));
    }

    @Test
    void creatingAKeyStoresOnlyTheHashAndThePrefixAndReturnsTheFullKeyOnce() {
        CreatedSdkKey created = service.create(caller, "acme", "web-store", "prod", " checkout ", SdkKeyType.SERVER);

        ArgumentCaptor<SdkKey> captor = ArgumentCaptor.forClass(SdkKey.class);
        verify(keys).saveAndFlush(captor.capture());
        SdkKey saved = captor.getValue();
        assertThat(created.secret()).startsWith("pst_srv_");
        assertThat(saved.getKeyHash())
                .isEqualTo(SdkKeyGenerator.sha256Hex(created.secret()))
                .isNotEqualTo(created.secret());
        assertThat(saved.getKeyPrefix()).isEqualTo(created.secret().substring(0, 12));
        assertThat(saved.getEnvironmentId()).isEqualTo(envId);
        assertThat(saved.getName()).isEqualTo("checkout");
        assertThat(created.key().prefix()).isEqualTo(saved.getKeyPrefix());
    }

    @Test
    void aCallerBelowEditorIsStoppedBeforeAnythingIsStored() {
        when(projects.requireEnvironment(caller, "acme", "web-store", "prod", Role.EDITOR))
                .thenThrow(new ForbiddenException("no"));

        assertThatThrownBy(() -> service.create(caller, "acme", "web-store", "prod", "checkout", SdkKeyType.SERVER))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(keys);
    }

    @Test
    void revokingAnUnknownKeyIsNotFound() {
        when(keys.findByIdAndEnvironmentId(keyId, envId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.revoke(caller, "acme", "web-store", "prod", keyId))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("SDK key not found.");
    }

    @Test
    void revokingSetsTheTimeOnceAndRepeatingItChangesNothing() {
        SdkKey key = new SdkKey(keyId, envId, SdkKeyType.SERVER, "k", "pst_srv_abcd", "hash", Instant.now());
        when(keys.findByIdAndEnvironmentId(keyId, envId)).thenReturn(Optional.of(key));

        service.revoke(caller, "acme", "web-store", "prod", keyId);
        Instant first = key.getRevokedAt();
        service.revoke(caller, "acme", "web-store", "prod", keyId);

        assertThat(first).isNotNull();
        assertThat(key.getRevokedAt()).isEqualTo(first);
    }
}