package io.github.ryzenix.postern.shared.web;

import java.util.List;

/** The list format of keyset-paged endpoints: { items, nextCursor }. nextCursor is null on the last page. */
public record CursorResponse<T>(List<T> items, String nextCursor) {}