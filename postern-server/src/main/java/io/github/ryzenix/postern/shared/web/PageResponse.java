package io.github.ryzenix.postern.shared.web;

import java.util.List;
import org.springframework.data.domain.Page;

/** The list format every paged endpoint uses: { items, page, size, totalItems }. */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems) {

    public static <T> PageResponse<T> of(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements());
    }
}