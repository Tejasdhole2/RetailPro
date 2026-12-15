package com.example.myapplication.data.remote;

import com.example.myapplication.BuildConfig;
import java.util.Locale;

/**
 * Production-only endpoint resolver: strictly HTTPS with zero development host references.
 */
final class ApiEndpointProvider {
    private ApiEndpointProvider() {}

    static String resolveBaseUrl() {
        String url = BuildConfig.API_BASE_URL;
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalStateException("Production API URL is not configured.");
        }
        String trimmed = url.trim();
        String normalized = trimmed.endsWith("/") ? trimmed : trimmed + "/";
        if (!normalized.toLowerCase(Locale.ROOT).startsWith("https://")) {
            throw new IllegalStateException("Production API URL must use HTTPS.");
        }
        return normalized;
    }

    static void probeBestEndpoint() {
        // Production uses a single fixed HTTPS endpoint; no probing required.
    }
}
