package io.github.ryzenix.postern.shared.web;

import io.github.ryzenix.postern.shared.error.BadRequestException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

public final class Paging {

    public static final int MAX_SIZE = 100;

    private Paging() {}

    public static Pageable of(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BadRequestException(
                    "INVALID_PAGE", "page must be 0 or more and size must be between 1 and " + MAX_SIZE + ".");
        }
        return PageRequest.of(page, size);
    }
}