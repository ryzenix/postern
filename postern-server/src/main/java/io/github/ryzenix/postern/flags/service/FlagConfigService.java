package io.github.ryzenix.postern.flags.service;

import io.github.ryzenix.postern.evaluation.config.InvalidConfigException;
import io.github.ryzenix.postern.evaluation.config.RuleParser;
import io.github.ryzenix.postern.evaluation.operator.OperatorRegistry;
import io.github.ryzenix.postern.flags.domain.ConfigView;
import io.github.ryzenix.postern.flags.domain.FlagConfigRepository;
import io.github.ryzenix.postern.flags.domain.FlagRepository;
import io.github.ryzenix.postern.flags.domain.FlagView;
import io.github.ryzenix.postern.flags.domain.NewConfig;
import io.github.ryzenix.postern.flags.domain.VariationView;
import io.github.ryzenix.postern.shared.error.ConflictException;
import io.github.ryzenix.postern.shared.error.ErrorDetail;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.shared.error.ValidationFailedException;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentView;
import io.github.ryzenix.postern.tenancy.domain.ProjectAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.service.ProjectService;
import io.github.ryzenix.postern.tenancy.service.EnvironmentVersionService;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads and changes the config of a flag in one environment. Every config is checked by the M1 parser. */
@Service
public class FlagConfigService {

    // The parser keeps no state, so one shared instance serves every request.
    private static final RuleParser PARSER = new RuleParser(OperatorRegistry.standard());

    private final ProjectService projects;
    private final FlagRepository flags;
    private final FlagConfigRepository configs;
    private final EnvironmentVersionService environmentVersions;

    public FlagConfigService(
            ProjectService projects,
            FlagRepository flags,
            FlagConfigRepository configs,
            EnvironmentVersionService environmentVersions) {
        this.projects = projects;
        this.flags = flags;
        this.configs = configs;
        this.environmentVersions = environmentVersions;
    }

    private record Target(UUID projectId, FlagView flag, EnvironmentView environment) {}

    @Transactional(readOnly = true)
    public ConfigView get(UUID callerId, String orgSlug, String projectKey, String flagKey, String envKey) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.VIEWER);
        return configOf(target(access, flagKey, envKey));
    }

    /**
     * Replaces the whole config with the given JSON text, which must pass the parser, if the caller read the
     * current version ({@code ifMatch}).
     */
    @Transactional
    public ConfigView replace(
            UUID callerId,
            String orgSlug,
            String projectKey,
            String flagKey,
            String envKey,
            String ifMatch,
            String json) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.EDITOR);
        Target target = target(access, flagKey, envKey);
        ConfigView current = configOf(target);
        long expected = VersionCheck.require(ifMatch, current.version());
        NewConfig config = parse(target.flag(), json);
        if (!configs.replace(target.flag().id(), target.environment().id(), expected, config)) {
            throw lostChange(target);
        }
        environmentVersions.bump(target.environment().id());
        return configOf(target);
    }

    /**
     * Sets the switch. Asking for the state it already has changes nothing, not even the version. The
     * If-Match header is optional here: setting a state is safe to repeat, so a quick on/off switch needs no
     * read first, but if a version is sent it is enforced.
     */
    @Transactional
    public ConfigView toggle(
            UUID callerId,
            String orgSlug,
            String projectKey,
            String flagKey,
            String envKey,
            String ifMatch,
            boolean enabled) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.EDITOR);
        Target target = target(access, flagKey, envKey);
        ConfigView current = configOf(target);
        OptionalLong expected = VersionCheck.optional(ifMatch, current.version());
        Long guard = expected.isPresent() ? Long.valueOf(expected.getAsLong()) : null;
        boolean changed = configs.setEnabled(target.flag().id(), target.environment().id(), enabled, guard);
        if (changed) {
            environmentVersions.bump(target.environment().id());
        } else {
            // Either the config already had this state (fine, and nothing to bump), or the flag was
            // archived or the config was changed by someone else in between.
            FlagView now = flags.find(target.projectId(), target.flag().key()).orElseThrow(FlagService::flagNotFound);
            if (now.archivedAt() != null) {
                throw flagArchived();
            }
            if (expected.isPresent() && configOf(target).version() != expected.getAsLong()) {
                throw changedMeanwhile();
            }
        }
        return configOf(target);
    }

    private Target target(ProjectAccess access, String flagKey, String envKey) {
        UUID projectId = access.project().id();
        FlagView flag = flags.find(projectId, flagKey).orElseThrow(FlagService::flagNotFound);
        for (EnvironmentView environment : projects.environmentsOf(access)) {
            if (environment.key().equals(envKey)) {
                return new Target(projectId, flag, environment);
            }
        }
        throw new NotFoundException("Environment not found.");
    }

    private ConfigView configOf(Target target) {
        return configs.find(target.flag().id(), target.environment().id())
                .orElseThrow(() -> new NotFoundException("The flag has no config in this environment."));
    }

    private ConflictException lostChange(Target target) {
        FlagView now = flags.find(target.projectId(), target.flag().key()).orElseThrow(FlagService::flagNotFound);
        return now.archivedAt() != null ? flagArchived() : changedMeanwhile();
    }

    private static NewConfig parse(FlagView flag, String json) {
        Set<String> keys = flag.variations().stream().map(VariationView::key).collect(Collectors.toSet());
        try {
            return NewConfig.parse(PARSER, json, keys);
        } catch (InvalidConfigException e) {
            throw new ValidationFailedException(
                    "INVALID_CONFIG",
                    "The flag config is not valid.",
                    e.problems().stream().map(p -> new ErrorDetail(p.path(), p.message())).toList());
        }
    }

    private static ConflictException flagArchived() {
        return new ConflictException("FLAG_ARCHIVED", "An archived flag cannot be changed.");
    }

    private static ConflictException changedMeanwhile() {
        return new ConflictException(
                "CONFLICT", "The config was changed by someone else at the same moment. Fetch it again and retry.");
    }
}