package com.indianmealplanner.recipe.dto;

import java.util.List;

/**
 * Explicit paginated response wrapper for collection endpoints.
 */
public record PagedResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}

