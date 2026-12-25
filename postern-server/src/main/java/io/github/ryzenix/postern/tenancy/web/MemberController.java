package io.github.ryzenix.postern.tenancy.web;

import io.github.ryzenix.postern.shared.security.CurrentUser;
import io.github.ryzenix.postern.tenancy.domain.MemberView;
import io.github.ryzenix.postern.tenancy.service.MemberService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/orgs/{org}/members")
public class MemberController {

    private final MemberService members;

    public MemberController(MemberService members) {
        this.members = members;
    }

    @GetMapping
    public List<MemberResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable("org") String org) {
        return members.list(CurrentUser.id(jwt), org).stream()
                .map(MemberResponse::from)
                .toList();
    }

    @PostMapping
    public ResponseEntity<MemberResponse> add(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @Valid @RequestBody AddMemberRequest request) {
        MemberView added = members.add(CurrentUser.id(jwt), org, request.email(), request.role());
        return ResponseEntity.created(URI.create("/v1/orgs/" + org + "/members/" + added.userId()))
                .body(MemberResponse.from(added));
    }

    @PatchMapping("/{userId}")
    public MemberResponse changeRole(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("org") String org,
            @PathVariable("userId") UUID userId,
            @Valid @RequestBody ChangeRoleRequest request) {
        return MemberResponse.from(members.changeRole(CurrentUser.id(jwt), org, userId, request.role()));
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(
            @AuthenticationPrincipal Jwt jwt, @PathVariable("org") String org, @PathVariable("userId") UUID userId) {
        members.remove(CurrentUser.id(jwt), org, userId);
    }
}