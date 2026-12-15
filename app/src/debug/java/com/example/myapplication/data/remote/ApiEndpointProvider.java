package com.example.myapplication.data.remote;

import android.os.Build;
import android.os.Looper;
import com.example.myapplication.BuildConfig;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Debug-only endpoint resolver:
 * - Emulator: uses API_BASE_URL (http://10.0.2.2:5000/api/)
 * - Physical device: uses USB adb reverse (http://127.0.0.1:5000/api/) if reachable,
 *   or falls back automatically to the developer workstation's LAN IP (DEV_LAN_API_URL) over Wi-Fi.
 * Never performs network I/O on the Android main thread.
 */
final class ApiEndpointProvider {
    private static volatile String resolvedDeviceUrl;

    private ApiEndpointProvider() {}

    static String resolveBaseUrl() {
        String baseUrl = normalize(BuildConfig.API_BASE_URL);
        if (isEmulator() || !isLocalDevUrl(baseUrl)) {
            return baseUrl;
        }
        if (resolvedDeviceUrl != null) {
            return resolvedDeviceUrl;
        }
        String usbUrl = normalize(BuildConfig.DEV_DEVICE_API_URL);
        String lanUrl = BuildConfig.DEV_LAN_API_URL;
        if (lanUrl != null && !lanUrl.trim().isEmpty()) {
            // Safe default before background probe completes: prefer LAN on Wi-Fi if USB reverse isn't active
            if (!isMainThread()) {
                probeBestEndpoint();
                if (resolvedDeviceUrl != null) {
                    return resolvedDeviceUrl;
                }
            }
            return normalize(lanUrl);
        }
        return usbUrl;
    }

    static void probeBestEndpoint() {
        String baseUrl = normalize(BuildConfig.API_BASE_URL);
        if (isEmulator() || !isLocalDevUrl(baseUrl) || isMainThread()) {
            return;
        }
        String usbUrl = normalize(BuildConfig.DEV_DEVICE_API_URL);
        if (isReachable(usbUrl)) {
            resolvedDeviceUrl = usbUrl;
            return;
        }
        String lanUrl = BuildConfig.DEV_LAN_API_URL;
        if (lanUrl != null && !lanUrl.trim().isEmpty()) {
            String normLan = normalize(lanUrl);
            if (isReachable(normLan)) {
                resolvedDeviceUrl = normLan;
            }
        }
    }

    private static boolean isMainThread() {
        try {
            return Looper.myLooper() == Looper.getMainLooper();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isReachable(String baseUrl) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(baseUrl + "health");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(900);
            conn.setReadTimeout(900);
            conn.setRequestMethod("GET");
            return conn.getResponseCode() == 200;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static boolean isLocalDevUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains("://10.0.2.2")
                || lower.contains("://127.0.0.1")
                || lower.contains("://localhost");
    }

    private static String normalize(String url) {
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalStateException("Debug API base URL is not configured.");
        }
        String trimmed = url.trim();
        return trimmed.endsWith("/") ? trimmed : trimmed + "/";
    }

    private static boolean isEmulator() {
        String fp = Build.FINGERPRINT;
        String model = Build.MODEL;
        String product = Build.PRODUCT;
        return (fp != null && (fp.startsWith("generic") || fp.startsWith("unknown") || fp.contains("emulator")))
                || (model != null && (model.contains("google_sdk") || model.contains("Emulator") || model.contains("Android SDK")))
                || (product != null && (product.contains("sdk") || product.contains("emulator")));
    }
}
