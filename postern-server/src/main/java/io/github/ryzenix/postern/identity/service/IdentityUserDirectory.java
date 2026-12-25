package io.github.ryzenix.postern.identity.service;

import io.github.ryzenix.postern.identity.domain.User;
import io.github.ryzenix.postern.identity.domain.UserRepository;
import io.github.ryzenix.postern.tenancy.domain.UserDirectory;
import io.github.ryzenix.postern.tenancy.domain.UserSummary;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Lets the tenancy package look people up without importing the identity package. */
@Component
public class IdentityUserDirectory implements UserDirectory {

    private final UserRepository users;

    public IdentityUserDirectory(UserRepository users) {
        this.users = users;
    }

    @Override
    public Optional<UserSummary> findByEmail(String email) {
        return users.findByEmailIgnoreCase(email).map(IdentityUserDirectory::summary);
    }

    @Override
    public Map<UUID, UserSummary> findAllById(Collection<UUID> ids) {
        return users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, IdentityUserDirectory::summary));
    }

    private static UserSummary summary(User user) {
        return new UserSummary(user.getId(), user.getEmail(), user.getDisplayName());
    }
}