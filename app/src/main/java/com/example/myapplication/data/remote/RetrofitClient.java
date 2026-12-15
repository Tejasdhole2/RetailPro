package com.example.myapplication.data.remote;

import android.content.Context;
import com.example.myapplication.BuildConfig;
import com.example.myapplication.data.model.ApiResponse;
import com.example.myapplication.data.model.LoginResponse;
import com.example.myapplication.util.SessionEventBus;
import com.example.myapplication.util.SessionManager;
import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import okhttp3.Authenticator;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Provides the centrally configured Retrofit API client with automatic JWT attachment,
 * automatic single-flight refresh token rotation on 401 responses, and HTTPS enforcement in production.
 */
public final class RetrofitClient {
    private static volatile ApiService apiService;
    private static volatile ApiService authRefreshService;
    private static volatile String activeBaseUrl;
    private static final Object REFRESH_LOCK = new Object();

    private RetrofitClient() {}

    public static synchronized ApiService getApi(Context context) {
        Context appCtx = context.getApplicationContext();
        SessionManager session = new SessionManager(appCtx);
        String baseUrl = ApiConfig.getBaseUrl();

        if (apiService == null || !baseUrl.equals(activeBaseUrl)) {
            activeBaseUrl = baseUrl;

            OkHttpClient refreshClient = new OkHttpClient.Builder()
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(45, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .addInterceptor(chain -> {
                        Request req = chain.request();
                        if (!BuildConfig.DEBUG && !"https".equalsIgnoreCase(req.url().scheme())) {
                            throw new IOException("Insecure HTTP requests are blocked in production.");
                        }
                        return chain.proceed(req);
                    })
                    .build();

            authRefreshService = new Retrofit.Builder()
                    .baseUrl(baseUrl)
                    .client(refreshClient)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build()
                    .create(ApiService.class);

            OkHttpClient.Builder clientBuilder = new OkHttpClient.Builder()
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(45, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .addInterceptor(chain -> {
                        Request original = chain.request();
                        if (!BuildConfig.DEBUG && !"https".equalsIgnoreCase(original.url().scheme())) {
                            throw new IOException("Insecure HTTP requests are blocked in production.");
                        }
                        Request.Builder builder = original.newBuilder()
                                .header("Accept", "application/json");
                        if (!isPublicAuthPath(original.url().encodedPath())) {
                            String token = session.getToken();
                            if (token != null && !token.isEmpty()) {
                                builder.header("Authorization", "Bearer " + token);
                            }
                        }
                        return chain.proceed(builder.build());
                    })
                    .authenticator(new TokenRefreshAuthenticator(session));
            HttpLoggingHelper.attach(clientBuilder);
            OkHttpClient client = clientBuilder.build();

            Retrofit retrofit = new Retrofit.Builder()
                    .baseUrl(baseUrl)
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();

            apiService = retrofit.create(ApiService.class);
        }
        return apiService;
    }

    public static synchronized void reset() {
        apiService = null;
        authRefreshService = null;
        activeBaseUrl = null;
    }

    /**
     * Executes a single-flight refresh token exchange while holding REFRESH_LOCK.
     * Returns the new access token on success, or null otherwise (clearing session only on 401/403).
     */
    private static String executeRefreshLocked(SessionManager session) throws IOException {
        String refreshToken = session.getRefreshToken();
        if (refreshToken == null || refreshToken.trim().isEmpty()) {
            session.clearSession();
            SessionEventBus.notifySessionExpired("Session expired. Please sign in again.");
            return null;
        }
        if (authRefreshService == null) {
            return null;
        }
        retrofit2.Response<ApiResponse<LoginResponse>> refreshRes =
                authRefreshService.refreshToken(Collections.singletonMap("refresh_token", refreshToken)).execute();
        if (refreshRes.isSuccessful() && refreshRes.body() != null
                && refreshRes.body().success && refreshRes.body().data != null) {
            LoginResponse lr = refreshRes.body().data;
            String newAccess = lr.getEffectiveAccessToken();
            if (newAccess != null && !newAccess.isEmpty()) {
                session.updateTokens(newAccess, lr.refreshToken, lr.expiresIn);
                if (lr.user != null) {
                    session.updateProfileCache(lr.user);
                }
                return newAccess;
            }
        } else if (refreshRes.code() == 401 || refreshRes.code() == 403) {
            session.clearSession();
            SessionEventBus.notifySessionExpired("Session expired. Please sign in again.");
        }
        return null;
    }

    /**
     * Proactively refreshes the JWT access token when online (used during reconnection sync).
     * Never clears a valid offline session on temporary network/server unavailability.
     */
    public static boolean refreshSessionBlocking(Context context) {
        Context appCtx = context.getApplicationContext();
        SessionManager session = new SessionManager(appCtx);
        getApi(appCtx);
        synchronized (REFRESH_LOCK) {
            String refreshToken = session.getRefreshToken();
            if (refreshToken == null || refreshToken.trim().isEmpty() || authRefreshService == null) {
                return false;
            }
            try {
                return executeRefreshLocked(session) != null;
            } catch (IOException ignored) {
                // Temporary network/server error; preserve session for offline support
                return false;
            }
        }
    }

    private static boolean isPublicAuthPath(String path) {
        if (path == null) return false;
        return path.endsWith("/auth/login")
                || path.endsWith("/auth/refresh")
                || path.endsWith("/auth/register-shop")
                || path.endsWith("/auth/setup-admin")
                || path.endsWith("/auth/forgot-password")
                || path.endsWith("/auth/setup-status")
                || path.endsWith("/health");
    }

    private static final class TokenRefreshAuthenticator implements Authenticator {
        private final SessionManager session;

        TokenRefreshAuthenticator(SessionManager session) {
            this.session = session;
        }

        @Override
        public Request authenticate(Route route, Response response) throws IOException {
            String path = response.request().url().encodedPath();
            if (isPublicAuthPath(path) || responseCount(response) >= 2) {
                return null;
            }

            synchronized (REFRESH_LOCK) {
                String currentToken = session.getToken();
                String reqAuth = response.request().header("Authorization");
                String sentToken = (reqAuth != null && reqAuth.startsWith("Bearer "))
                        ? reqAuth.substring(7).trim() : null;

                // Another concurrent thread already refreshed the token
                if (currentToken != null && !currentToken.isEmpty() && !currentToken.equals(sentToken)) {
                    return response.request().newBuilder()
                            .header("Authorization", "Bearer " + currentToken)
                            .build();
                }

                String newAccess = executeRefreshLocked(session);
                if (newAccess != null) {
                    return response.request().newBuilder()
                            .header("Authorization", "Bearer " + newAccess)
                            .build();
                }
                return null;
            }
        }

        private int responseCount(Response response) {
            int count = 1;
            Response prior = response.priorResponse();
            while (prior != null) {
                count++;
                prior = prior.priorResponse();
            }
            return count;
        }
    }
}
