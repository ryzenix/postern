package io.github.ryzenix.postern.tenancy.domain;

/** A project as one caller may reach it: the organization (with the caller's role) plus the project itself. */
public record ProjectAccess(OrganizationAccess organization, ProjectView project) {}