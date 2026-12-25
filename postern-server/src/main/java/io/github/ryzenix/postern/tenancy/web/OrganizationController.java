package io.github.ryzenix.postern.tenancy.web;

import io.github.ryzenix.postern.shared.security.CurrentUser;
import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.service.AccessPolicy;
import io.github.ryzenix.postern.tenancy.service.OrganizationService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/orgs")
public class OrganizationController {

    private final OrganizationService organizations;
    private final AccessPolicy accessPolicy;

    public OrganizationController(OrganizationService organizations, AccessPolicy accessPolicy) {
        this.organizations = organizations;
        this.accessPolicy = accessPolicy;
    }

    @PostMapping
    public ResponseEntity<OrganizationResponse> create(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateOrganizationRequest request) {
        OrganizationAccess created = organizations.create(CurrentUser.id(jwt), request.slug(), request.name());
        return ResponseEntity.created(URI.create("/v1/orgs/" + created.slug()))
                .body(OrganizationResponse.from(created));
    }

    @GetMapping
    public List<OrganizationResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return organizations.listFor(CurrentUser.id(jwt)).stream()
                .map(OrganizationResponse::from)
                .toList();
    }

    @GetMapping("/{org}")
    public OrganizationResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable("org") String org) {
        return OrganizationResponse.from(accessPolicy.requireRole(CurrentUser.id(jwt), org, Role.VIEWER));
    }
}