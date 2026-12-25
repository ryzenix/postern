package io.github.ryzenix.postern.identity.service;

import io.github.ryzenix.postern.identity.domain.UnknownAccountException;
import io.github.ryzenix.postern.identity.domain.User;
import io.github.ryzenix.postern.identity.domain.UserRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final UserRepository users;

    public AccountService(UserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public User currentUser(UUID userId) {
        return users.findById(userId).orElseThrow(UnknownAccountException::new);
    }
}