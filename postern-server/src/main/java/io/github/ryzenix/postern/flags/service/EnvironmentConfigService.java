package io.github.ryzenix.postern.flags.service;

import io.github.ryzenix.postern.flags.domain.FlagConfigRepository;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentCreated;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentRemoving;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the rule "every flag has a config in every environment" true when environments come and go. Both
 * listeners run inside the transaction of the change that caused them and refuse to run without one, so a
 * failure here undoes the environment change too.
 */
@Service
public class EnvironmentConfigService {

    private final FlagConfigRepository configs;

    public EnvironmentConfigService(FlagConfigRepository configs) {
        this.configs = configs;
    }

    /** Every flag, archived or not, gets a disabled config without rules, with the defaults of the template. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onCreated(EnvironmentCreated event) {
        configs.copyAll(event.templateEnvironmentId(), event.environment().id());
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onRemoving(EnvironmentRemoving event) {
        configs.deleteAll(event.environment().id());
    }
}