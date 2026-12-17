package com.cinereserve.common;

import java.time.Instant;
import java.util.List;

/** The one JSON shape every error response uses. The frontend switches on "code". */
public record ApiError(Instant timestamp, int status, String code, String message, List<String> details) {

    public static ApiError of(int status, String code, String message, List<String> details) {
        return new ApiError(Instant.now(), status, code, message, details);
    }
}
