package io.github.ryzenix.postern.tenancy.web;

import io.github.ryzenix.postern.shared.security.CurrentUser;
import io.github.ryzenix.postern.tenancy.service.ProjectService;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/orgs/{org}/projects/{project}/environments")
public class EnvironmentController {

    private final ProjectService projects;

    public EnvironmentController(ProjectService projects) {
        this.projects = projects;
    }

    @GetMapping
    public List<EnvironmentResponse> list(
            @AuthenticationPrincipal Jwt jwt, @PathVariable("org") String org, @PathVariable("project") String project) {
        return projects.listEnvironments(CurrentUser.id(jwt), org, project).stream()
                .map(EnvironmentResponse::from)
                .toList();
    }
}