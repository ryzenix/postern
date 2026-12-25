package io.github.ryzenix.postern.identity.web;

import io.github.ryzenix.postern.identity.service.AccountService;
import io.github.ryzenix.postern.shared.security.CurrentUser;
import io.github.ryzenix.postern.tenancy.service.OrganizationService;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/me")
public class MeController {

    private final AccountService accounts;
    private final OrganizationService organizations;

    public MeController(AccountService accounts, OrganizationService organizations) {
        this.accounts = accounts;
        this.organizations = organizations;
    }

    @GetMapping
    public MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = CurrentUser.id(jwt);
        return MeResponse.from(accounts.currentUser(userId), organizations.listFor(userId));
    }
}