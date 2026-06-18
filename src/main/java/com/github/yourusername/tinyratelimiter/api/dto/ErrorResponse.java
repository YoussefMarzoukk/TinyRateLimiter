package com.github.yourusername.tinyratelimiter.api.dto;

public record ErrorResponse(
        int status,
        String error,
        String message
) {
}
