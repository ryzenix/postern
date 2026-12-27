package io.github.ryzenix.postern.flags.service;

import io.github.ryzenix.postern.flags.domain.FlagRepository;
import io.github.ryzenix.postern.flags.domain.FlagView;
import io.github.ryzenix.postern.flags.domain.NewFlag;
import io.github.ryzenix.postern.shared.error.ConflictException;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentView;
import io.github.ryzenix.postern.tenancy.domain.ProjectAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.service.ProjectService;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class FlagService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ProjectService projects;
    private final FlagRepository flags;

    public FlagService(ProjectService projects, FlagRepository flags) {
        this.projects = projects;
        this.flags = flags;
    }

    /**
     * Creates the flag, its variations and one disabled config for every environment of the project, all in
     * one transaction: either the flag exists completely or not at all.
     */
    @Transactional
    public FlagView create(UUID callerId, String orgSlug, String projectKey, NewFlag flag) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.EDITOR);
        UUID projectId = access.project().id();
        if (flags.existsByKey(projectId, flag.key())) {
            throw keyTaken();
        }
        UUID flagId = UUID.randomUUID();
        try {
            flags.insertFlag(flagId, projectId, flag);
        } catch (DuplicateKeyException e) {
            // Two creations of the same key at the same moment: the unique constraint decides.
            throw keyTaken();
        }
        Map<String, UUID> variationIds = flags.insertVariations(flagId, flag.variations());
        UUID offVariationId = variationIds.get(flag.offVariationKey());
        String fallthrough = JSON.writeValueAsString(Map.of("variation", flag.fallthroughVariationKey()));
        for (EnvironmentView environment : projects.environmentsOf(access)) {
            flags.insertConfig(UUID.randomUUID(), flagId, environment.id(), offVariationId, fallthrough);
        }
        return flags.find(projectId, flag.key()).orElseThrow();
    }

    @Transactional(readOnly = true)
    public FlagView get(UUID callerId, String orgSlug, String projectKey, String flagKey) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.VIEWER);
        return flags.find(access.project().id(), flagKey).orElseThrow(() -> new NotFoundException("Flag not found."));
    }

    @Transactional(readOnly = true)
    public Page<FlagView> list(
            UUID callerId, String orgSlug, String projectKey, boolean includeArchived, Pageable pageable) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.VIEWER);
        return flags.list(access.project().id(), includeArchived, pageable);
    }

    private static ConflictException keyTaken() {
        return new ConflictException("KEY_TAKEN", "A flag with this key already exists in the project.");
    }
}