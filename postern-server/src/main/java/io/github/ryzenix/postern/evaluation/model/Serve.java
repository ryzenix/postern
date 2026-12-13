package io.github.ryzenix.postern.evaluation.model;

/** What to serve when a rule matches: one fixed variation, or a percentage rollout. */
public sealed interface Serve permits FixedServe, RolloutServe {}