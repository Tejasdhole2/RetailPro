package com.example.myapplication.data.remote;

import okhttp3.OkHttpClient;

final class HttpLoggingHelper {
    private HttpLoggingHelper() {}

    static void attach(OkHttpClient.Builder builder) {
        // Intentional no-op in release builds; logging-interceptor is debugImplementation only.
    }
}
