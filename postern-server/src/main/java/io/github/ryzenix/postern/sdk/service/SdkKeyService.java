package io.github.ryzenix.postern.sdk.service;

import io.github.ryzenix.postern.sdk.domain.CreatedSdkKey;
import io.github.ryzenix.postern.sdk.domain.SdkKey;
import io.github.ryzenix.postern.sdk.domain.SdkKeyRepository;
import io.github.ryzenix.postern.sdk.domain.SdkKeyType;
import io.github.ryzenix.postern.sdk.domain.SdkKeyView;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.service.ProjectService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SdkKeyService {

    private final ProjectService projects;
    private final SdkKeyRepository keys;
    private final SdkKeyGenerator generator;

    public SdkKeyService(ProjectService projects, SdkKeyRepository keys, SdkKeyGenerator generator) {
        this.projects = projects;
        this.keys = keys;
        this.generator = generator;
    }

    @Transactional
    public CreatedSdkKey create(
            UUID callerId,
            String orgSlug,
            String projectKey,
            String environmentKey,
            String name,
            SdkKeyType type) {
        EnvironmentAccess access =
                projects.requireEnvironment(callerId, orgSlug, projectKey, environmentKey, Role.EDITOR);
        SdkKeyGenerator.GeneratedKey generated = generator.generate(type);
        SdkKey key = new SdkKey(
                UUID.randomUUID(),
                access.environment().id(),
                type,
                name.trim(),
                generated.prefix(),
                generated.hash(),
                Instant.now());
        keys.saveAndFlush(key);
        return new CreatedSdkKey(view(key), generated.fullKey());
    }

    @Transactional(readOnly = true)
    public List<SdkKeyView> list(UUID callerId, String orgSlug, String projectKey, String environmentKey) {
        EnvironmentAccess access =
                projects.requireEnvironment(callerId, orgSlug, projectKey, environmentKey, Role.VIEWER);
        return keys.findByEnvironmentIdOrderByCreatedAtDesc(access.environment().id()).stream()
                .map(SdkKeyService::view)
                .toList();
    }

    /** Revoking keeps the row, so later code can tell "revoked" from "never existed". Repeating it is harmless. */
    @Transactional
    public void revoke(UUID callerId, String orgSlug, String projectKey, String environmentKey, UUID keyId) {
        EnvironmentAccess access =
                projects.requireEnvironment(callerId, orgSlug, projectKey, environmentKey, Role.EDITOR);
        SdkKey key = keys.findByIdAndEnvironmentId(keyId, access.environment().id())
                .orElseThrow(() -> new NotFoundException("SDK key not found."));
        key.revoke(Instant.now());
        keys.saveAndFlush(key);
    }

    private static SdkKeyView view(SdkKey key) {
        return new SdkKeyView(
                key.getId(), key.getName(), key.getType(), key.getKeyPrefix(), key.getCreatedAt(), key.getRevokedAt());
    }
}