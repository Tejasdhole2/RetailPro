package com.example.myapplication.data.remote;

import com.example.myapplication.BuildConfig;

/**
 * Central, internal API endpoint configuration.
 * Users never view or edit backend URLs. Production builds enforce HTTPS only
 * and contain zero localhost or development host references.
 */
public final class ApiConfig {
    private ApiConfig() {}

    public static String getBaseUrl() {
        return ApiEndpointProvider.resolveBaseUrl();
    }

    public static void warmUp() {
        ApiEndpointProvider.probeBestEndpoint();
    }

    public static boolean isProductionConfigured() {
        return BuildConfig.IS_PRODUCTION_URL_CONFIGURED;
    }

    public static boolean isProductionBuild() {
        return !BuildConfig.DEBUG;
    }
}
