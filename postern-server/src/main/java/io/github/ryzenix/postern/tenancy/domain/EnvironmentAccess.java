package io.github.ryzenix.postern.tenancy.domain;

/** An environment as one caller may reach it: the project (with the organization and role) plus the environment. */
public record EnvironmentAccess(ProjectAccess project, EnvironmentView environment) {}