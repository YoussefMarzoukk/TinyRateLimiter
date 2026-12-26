package com.github.youssefmarzoukk.tinyratelimiter.api.dto;

public record ErrorResponse(
        int status,
        String error,
        String message
) {
}
