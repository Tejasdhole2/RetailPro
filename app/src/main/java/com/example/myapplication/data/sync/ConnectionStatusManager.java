package com.example.myapplication.data.sync;

import android.content.Context;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.model.ApiResponse;
import com.example.myapplication.data.remote.ApiConfig;
import com.example.myapplication.data.remote.RetrofitClient;
import com.example.myapplication.util.NetworkUtils;
import com.example.myapplication.util.SessionManager;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import retrofit2.Response;

/**
 * Separates device connectivity checks from backend health verification,
 * with exponential backoff to avoid hammering an unavailable cloud server.
 */
public final class ConnectionStatusManager {
    private static final ConnectionStatusManager INSTANCE = new ConnectionStatusManager();
    private static final long[] BACKOFF_MS = {2000L, 4000L, 8000L, 16000L, 30000L};

    private final MutableLiveData<ConnectionStatus> statusLiveData = new MutableLiveData<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean isChecking = new AtomicBoolean(false);
    private volatile ConnectionStatus currentStatus;
    private volatile int consecutiveFailures = 0;
    private volatile long nextAllowedCheckMs = 0L;

    private ConnectionStatusManager() {
        currentStatus = new ConnectionStatus(ConnectionStatus.State.OFFLINE, 0, 0L, null, false);
        statusLiveData.setValue(currentStatus);
    }

    public static ConnectionStatusManager getInstance() {
        return INSTANCE;
    }

    public LiveData<ConnectionStatus> getStatus() {
        return statusLiveData;
    }

    public void checkHealthAsync(Context context) {
        checkHealthAsync(context, false);
    }

    public void checkHealthAsync(Context context, boolean force) {
        Context appCtx = context.getApplicationContext();
        executor.execute(() -> checkHealthBlocking(appCtx, force));
    }

    public boolean checkHealthBlocking(Context context) {
        return checkHealthBlocking(context, false);
    }

    public boolean checkHealthBlocking(Context context, boolean force) {
        Context appCtx = context.getApplicationContext();
        int pending = readPendingCount(appCtx);
        long lastSync = new SessionManager(appCtx).getLastSyncAtMillis();

        if (!NetworkUtils.isOnline(appCtx)) {
            consecutiveFailures = 0;
            nextAllowedCheckMs = 0L;
            publish(ConnectionStatus.State.OFFLINE, pending, lastSync, "Offline mode active", false);
            return false;
        }
        if (ApiConfig.isProductionBuild() && !ApiConfig.isProductionConfigured()) {
            publish(ConnectionStatus.State.CONNECTION_ERROR, pending, lastSync, "Cloud service unavailable", false);
            return false;
        }
        long now = System.currentTimeMillis();
        if (!force && now < nextAllowedCheckMs && currentStatus.state == ConnectionStatus.State.CONNECTION_ERROR) {
            return false;
        }
        if (!isChecking.compareAndSet(false, true)) {
            return currentStatus.state == ConnectionStatus.State.CONNECTED;
        }

        publish(currentStatus.state, pending, lastSync, currentStatus.detailMessage, true);
        try {
            ApiConfig.warmUp();
            Response<ApiResponse<Map<String, String>>> res = RetrofitClient.getApi(appCtx).health().execute();
            if (res.isSuccessful() && res.body() != null && res.body().success) {
                consecutiveFailures = 0;
                nextAllowedCheckMs = 0L;
                publish(ConnectionStatus.State.CONNECTED, pending, lastSync, null, false);
                return true;
            }
            recordFailure(appCtx, pending, lastSync, "Connection temporarily unavailable");
            return false;
        } catch (IOException e) {
            if (!NetworkUtils.isOnline(appCtx)) {
                consecutiveFailures = 0;
                nextAllowedCheckMs = 0L;
                publish(ConnectionStatus.State.OFFLINE, pending, lastSync, "Offline mode active", false);
            } else {
                recordFailure(appCtx, pending, lastSync, "Connection temporarily unavailable");
            }
            return false;
        } catch (Exception e) {
            recordFailure(appCtx, pending, lastSync, "Connection temporarily unavailable");
            return false;
        } finally {
            isChecking.set(false);
        }
    }

    private void recordFailure(Context appCtx, int pending, long lastSync, String msg) {
        int idx = Math.min(consecutiveFailures, BACKOFF_MS.length - 1);
        nextAllowedCheckMs = System.currentTimeMillis() + BACKOFF_MS[idx];
        consecutiveFailures = Math.min(consecutiveFailures + 1, BACKOFF_MS.length);
        publish(ConnectionStatus.State.CONNECTION_ERROR, pending, lastSync, msg, false);
    }

    public void resetBackoff() {
        consecutiveFailures = 0;
        nextAllowedCheckMs = 0L;
    }

    public void reportSynchronizing(Context context) {
        Context appCtx = context.getApplicationContext();
        int pending = readPendingCount(appCtx);
        long lastSync = new SessionManager(appCtx).getLastSyncAtMillis();
        publish(ConnectionStatus.State.SYNCHRONIZING, pending, lastSync, null, false);
    }

    public void reportApiSuccess(Context context) {
        Context appCtx = context.getApplicationContext();
        consecutiveFailures = 0;
        nextAllowedCheckMs = 0L;
        int pending = readPendingCount(appCtx);
        long lastSync = new SessionManager(appCtx).getLastSyncAtMillis();
        if (currentStatus.state != ConnectionStatus.State.SYNCHRONIZING) {
            publish(ConnectionStatus.State.CONNECTED, pending, lastSync, null, false);
        }
    }

    public void reportApiFailure(Context context, Throwable t) {
        Context appCtx = context.getApplicationContext();
        int pending = readPendingCount(appCtx);
        long lastSync = new SessionManager(appCtx).getLastSyncAtMillis();
        if (!NetworkUtils.isOnline(appCtx)) {
            consecutiveFailures = 0;
            nextAllowedCheckMs = 0L;
            publish(ConnectionStatus.State.OFFLINE, pending, lastSync, "Offline mode active", false);
        } else if (t instanceof IOException) {
            recordFailure(appCtx, pending, lastSync, "Connection temporarily unavailable");
        }
    }

    public void refreshPendingCountAsync(Context context) {
        Context appCtx = context.getApplicationContext();
        executor.execute(() -> {
            int pending = readPendingCount(appCtx);
            long lastSync = new SessionManager(appCtx).getLastSyncAtMillis();
            ConnectionStatus.State st = !NetworkUtils.isOnline(appCtx)
                    ? ConnectionStatus.State.OFFLINE
                    : currentStatus.state;
            publish(st, pending, lastSync, currentStatus.detailMessage, false);
        });
    }

    public void publish(ConnectionStatus.State state, int pendingCount, long lastSyncMillis, String detail) {
        publish(state, pendingCount, lastSyncMillis, detail, false);
    }

    public void publish(ConnectionStatus.State state, int pendingCount, long lastSyncMillis, String detail, boolean checking) {
        ConnectionStatus next = new ConnectionStatus(state, pendingCount, lastSyncMillis, detail, checking);
        currentStatus = next;
        statusLiveData.postValue(next);
    }

    private int readPendingCount(Context appCtx) {
        try {
            AppDatabase db = AppDatabase.getInstance(appCtx);
            return db.pendingBillDao().countAll() + db.pendingSyncDao().countAll();
        } catch (Exception ignored) {
            return 0;
        }
    }
}
