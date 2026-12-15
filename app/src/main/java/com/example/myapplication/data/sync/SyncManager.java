package com.example.myapplication.data.sync;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.CustomerEntity;
import com.example.myapplication.data.local.PendingBillEntity;
import com.example.myapplication.data.local.PendingSyncEntity;
import com.example.myapplication.data.local.ProductEntity;
import com.example.myapplication.data.local.ShopSettingsEntity;
import com.example.myapplication.data.local.SupplierEntity;
import com.example.myapplication.data.model.ApiResponse;
import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.model.CreateBillRequest;
import com.example.myapplication.data.model.CustomerDto;
import com.example.myapplication.data.model.ProductDto;
import com.example.myapplication.data.model.ShopSettingsDto;
import com.example.myapplication.data.model.SupplierDto;
import com.example.myapplication.data.remote.ApiService;
import com.example.myapplication.data.remote.RetrofitClient;
import com.example.myapplication.util.NetworkUtils;
import com.example.myapplication.util.SessionManager;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import retrofit2.Response;

/**
 * Coordinates automatic background synchronization between the Room local database
 * and the Flask cloud backend when connectivity is available.
 */
public final class SyncManager {
    private static final SyncManager INSTANCE = new SyncManager();
    private static final int MAX_TRANSIENT_RETRIES = 5;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean isSyncing = new AtomicBoolean(false);
    private final AtomicBoolean networkCallbackRegistered = new AtomicBoolean(false);
    private final Gson gson = new Gson();
    private final Type mapType = new TypeToken<Map<String, Object>>() {}.getType();

    private SyncManager() {}

    public static SyncManager getInstance() {
        return INSTANCE;
    }

    public static final class SyncSummary {
        public final boolean reachedServer;
        public final int syncedCount;
        public final int failedCount;
        public final int conflictCount;
        public final int remainingPending;
        public final String message;

        public SyncSummary(boolean reachedServer, int syncedCount, int failedCount,
                           int conflictCount, int remainingPending, String message) {
            this.reachedServer = reachedServer;
            this.syncedCount = syncedCount;
            this.failedCount = failedCount;
            this.conflictCount = conflictCount;
            this.remainingPending = remainingPending;
            this.message = message;
        }
    }

    public void startNetworkMonitoring(Context context) {
        if (!networkCallbackRegistered.compareAndSet(false, true)) {
            return;
        }
        Context appCtx = context.getApplicationContext();
        ConnectivityManager cm = (ConnectivityManager) appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;

        NetworkRequest req = new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();
        try {
            cm.registerNetworkCallback(req, new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    ConnectionStatusManager.getInstance().resetBackoff();
                    SessionManager sm = new SessionManager(appCtx);
                    if (sm.isLoggedIn()) {
                        syncAsync(appCtx, false);
                    } else {
                        ConnectionStatusManager.getInstance().checkHealthAsync(appCtx, true);
                    }
                }

                @Override
                public void onLost(Network network) {
                    if (!NetworkUtils.isOnline(appCtx)) {
                        ConnectionStatusManager.getInstance().refreshPendingCountAsync(appCtx);
                        executor.execute(() -> {
                            AppDatabase db = AppDatabase.getInstance(appCtx);
                            if (db.pendingBillDao().countAll() + db.pendingSyncDao().countAll() > 0) {
                                scheduleBackgroundSync(appCtx);
                            }
                        });
                    }
                }
            });
        } catch (Exception ignored) {
            networkCallbackRegistered.set(false);
        }
    }

    public void scheduleBackgroundSync(Context context) {
        Context appCtx = context.getApplicationContext();
        try {
            Constraints constraints = new Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build();
            OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(SyncWorker.class)
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build();
            WorkManager.getInstance(appCtx).enqueueUniqueWork(
                    "retailpro_cloud_sync",
                    ExistingWorkPolicy.KEEP,
                    req
            );
        } catch (Exception ignored) {
            // Safe guard for JVM unit tests where WorkManager is not initialized
        }
    }

    public void syncAsync(Context context, boolean includeFailed) {
        Context appCtx = context.getApplicationContext();
        executor.execute(() -> syncBlocking(appCtx, includeFailed));
    }

    public SyncSummary syncBlocking(Context context, boolean includeFailed) {
        Context appCtx = context.getApplicationContext();
        SessionManager session = new SessionManager(appCtx);
        AppDatabase db = AppDatabase.getInstance(appCtx);
        ConnectionStatusManager statusMgr = ConnectionStatusManager.getInstance();

        if (!session.isLoggedIn()) {
            statusMgr.checkHealthBlocking(appCtx);
            return new SyncSummary(false, 0, 0, 0, 0, "Not signed in.");
        }

        if (!NetworkUtils.isOnline(appCtx)) {
            int remaining = db.pendingBillDao().countAll() + db.pendingSyncDao().countAll();
            statusMgr.publish(ConnectionStatus.State.OFFLINE, remaining, session.getLastSyncAtMillis(), "No internet connection");
            return new SyncSummary(false, 0, 0, 0, remaining,
                    remaining > 0 ? "Offline (" + remaining + " pending)" : "Offline mode active");
        }

        if (!isSyncing.compareAndSet(false, true)) {
            int remaining = db.pendingBillDao().countAll() + db.pendingSyncDao().countAll();
            return new SyncSummary(true, 0, 0, 0, remaining, "Synchronization already in progress.");
        }

        int synced = 0;
        int failed = 0;
        int conflicts = 0;
        boolean reachedServer = false;

        try {
            statusMgr.reportSynchronizing(appCtx);
            if (!statusMgr.checkHealthBlocking(appCtx, includeFailed)) {
                int remaining = db.pendingBillDao().countAll() + db.pendingSyncDao().countAll();
                return new SyncSummary(false, 0, 0, 0, remaining, "Connection temporarily unavailable. Pending records kept safely.");
            }
            if (session.isAccessTokenNearExpiry()) {
                RetrofitClient.refreshSessionBlocking(appCtx);
                if (!session.isLoggedIn()) {
                    return new SyncSummary(true, 0, 0, 0, db.pendingBillDao().countAll() + db.pendingSyncDao().countAll(),
                            "Session expired. Please sign in again.");
                }
            }
            reachedServer = true;
            statusMgr.reportSynchronizing(appCtx);
            ApiService api = RetrofitClient.getApi(appCtx);

            // 1. Sync pending master-data mutations (Products, Customers, Suppliers) before bills
            List<PendingSyncEntity> ops = includeFailed
                    ? db.pendingSyncDao().getAll()
                    : db.pendingSyncDao().getPendingOnly();

            for (PendingSyncEntity op : ops) {
                if (!includeFailed && op.retryCount >= MAX_TRANSIENT_RETRIES) {
                    continue;
                }
                db.pendingSyncDao().updateStatus(op.id, "SYNCING", op.retryCount, op.lastError, System.currentTimeMillis());
                try {
                    Map<String, Object> payload = gson.fromJson(op.payloadJson, mapType);
                    if (payload != null && op.clientRequestId != null && "CREATE".equals(op.operationType)) {
                        payload.put("client_request_id", op.clientRequestId);
                    }
                    if (payload != null && op.expectedUpdatedAt != null && "UPDATE".equals(op.operationType)) {
                        payload.put("expected_updated_at", op.expectedUpdatedAt);
                    }
                    Response<? extends ApiResponse<?>> res = executePendingOp(api, op, payload);
                    if (res != null && res.isSuccessful() && res.body() != null && res.body().success) {
                        db.pendingSyncDao().deleteById(op.id);
                        synced++;
                    } else if (res != null && res.code() == 409) {
                        db.pendingSyncDao().updateStatus(
                                op.id, "CONFLICT", op.retryCount,
                                extractError(res, "Server conflict detected. Refresh data to resolve."),
                                System.currentTimeMillis());
                        conflicts++;
                    } else if (res != null && res.code() >= 400 && res.code() < 500 && res.code() != 401) {
                        db.pendingSyncDao().updateStatus(
                                op.id, "FAILED", op.retryCount,
                                extractError(res, "Rejected by server"),
                                System.currentTimeMillis());
                        failed++;
                    } else {
                        int nextRetry = op.retryCount + 1;
                        String st = nextRetry >= MAX_TRANSIENT_RETRIES ? "FAILED" : "PENDING";
                        db.pendingSyncDao().updateStatus(
                                op.id, st, nextRetry,
                                res != null ? extractError(res, "Temporary server error") : "Server error",
                                System.currentTimeMillis());
                        failed++;
                    }
                } catch (IOException ioEx) {
                    int nextRetry = op.retryCount + 1;
                    db.pendingSyncDao().updateStatus(op.id, "PENDING", nextRetry, "Network interrupted", System.currentTimeMillis());
                    reachedServer = false;
                    failed++;
                    break;
                } catch (Exception ex) {
                    db.pendingSyncDao().updateStatus(op.id, "FAILED", op.retryCount + 1, ex.getMessage(), System.currentTimeMillis());
                    failed++;
                }
            }

            // 2. Sync pending offline bills (idempotent via clientRequestId)
            List<PendingBillEntity> bills = includeFailed
                    ? db.pendingBillDao().getAll()
                    : db.pendingBillDao().getPendingOnly();

            for (PendingBillEntity row : bills) {
                if (!includeFailed && row.retryCount >= MAX_TRANSIENT_RETRIES) {
                    continue;
                }
                db.pendingBillDao().updateStatus(row.id, "SYNCING", row.retryCount, row.lastError);
                try {
                    CreateBillRequest req = gson.fromJson(row.requestJson, CreateBillRequest.class);
                    Response<ApiResponse<BillDto>> res = api.createBill(req).execute();
                    if (res.isSuccessful() && res.body() != null && res.body().success) {
                        db.pendingBillDao().deleteById(row.id);
                        synced++;
                    } else if (res.code() >= 400 && res.code() < 500 && res.code() != 401) {
                        db.pendingBillDao().updateStatus(
                                row.id, "FAILED", row.retryCount,
                                extractError(res, "Bill could not be processed"));
                        failed++;
                    } else {
                        int nextRetry = row.retryCount + 1;
                        String st = nextRetry >= MAX_TRANSIENT_RETRIES ? "FAILED" : "PENDING";
                        db.pendingBillDao().updateStatus(
                                row.id, st, nextRetry,
                                extractError(res, "Server temporarily unavailable"));
                        failed++;
                    }
                } catch (IOException ioEx) {
                    db.pendingBillDao().updateStatus(row.id, "PENDING", row.retryCount + 1, "Connection interrupted");
                    reachedServer = false;
                    failed++;
                    break;
                } catch (Exception ex) {
                    db.pendingBillDao().updateStatus(row.id, "FAILED", row.retryCount + 1, ex.getMessage());
                    failed++;
                }
            }

            // 3. Refresh local caches from cloud
            if (reachedServer) {
                refreshCachesFromCloud(api, db, session);
            }

            int remaining = db.pendingBillDao().countAll() + db.pendingSyncDao().countAll();
            long lastSync = session.getLastSyncAtMillis();
            if (!NetworkUtils.isOnline(appCtx)) {
                statusMgr.publish(ConnectionStatus.State.OFFLINE, remaining, lastSync, "No internet connection");
            } else if (!reachedServer) {
                statusMgr.publish(ConnectionStatus.State.CONNECTION_ERROR, remaining, lastSync, "Cloud service unreachable");
            } else {
                statusMgr.publish(ConnectionStatus.State.CONNECTED, remaining, lastSync, null);
            }

            String summaryMsg = buildSummaryMessage(synced, failed, conflicts, remaining);
            return new SyncSummary(reachedServer, synced, failed, conflicts, remaining, summaryMsg);
        } finally {
            isSyncing.set(false);
        }
    }

    private Response<? extends ApiResponse<?>> executePendingOp(
            ApiService api, PendingSyncEntity op, Map<String, Object> payload) throws IOException {
        if ("PRODUCT".equals(op.entityType)) {
            if ("CREATE".equals(op.operationType)) {
                return api.createProduct(payload).execute();
            } else if ("UPDATE".equals(op.operationType)) {
                return api.updateProduct(op.targetEntityId, payload).execute();
            }
        } else if ("CUSTOMER".equals(op.entityType)) {
            if ("CREATE".equals(op.operationType)) {
                return api.createCustomer(payload).execute();
            } else if ("UPDATE".equals(op.operationType)) {
                return api.updateCustomer(op.targetEntityId, payload).execute();
            }
        } else if ("SUPPLIER".equals(op.entityType)) {
            if ("CREATE".equals(op.operationType)) {
                return api.createSupplier(payload).execute();
            } else if ("UPDATE".equals(op.operationType)) {
                return api.updateSupplier(op.targetEntityId, payload).execute();
            }
        }
        return null;
    }

    private void refreshCachesFromCloud(ApiService api, AppDatabase db, SessionManager session) {
        try {
            Response<ApiResponse<List<ProductDto>>> prodRes =
                    api.getProducts(1, 100, "", null, null, "name_asc", null).execute();
            if (prodRes.isSuccessful() && prodRes.body() != null && prodRes.body().success && prodRes.body().data != null) {
                List<ProductEntity> entities = new ArrayList<>();
                for (ProductDto p : prodRes.body().data) {
                    ProductEntity e = new ProductEntity();
                    e.id = p.id;
                    e.sku = p.sku;
                    e.barcode = p.barcode;
                    e.name = p.name;
                    e.brand = p.brand;
                    e.modelNumber = p.modelNumber;
                    e.productType = p.productType;
                    e.description = p.description;
                    e.voltage = p.voltage;
                    e.wattage = p.wattage;
                    e.warrantyMonths = p.warrantyMonths;
                    e.serialNumber = p.serialNumber;
                    e.categoryId = p.categoryId;
                    e.categoryName = p.categoryName;
                    e.supplierId = p.supplierId;
                    e.supplierName = p.supplierName;
                    e.purchasePrice = p.purchasePrice;
                    e.sellingPrice = p.sellingPrice;
                    e.gstPercent = p.gstPercent;
                    e.quantity = p.quantity;
                    e.lowStockThreshold = p.lowStockThreshold;
                    e.unit = p.unit;
                    e.imageUrl = p.imageUrl;
                    e.stockStatus = p.stockStatus;
                    e.updatedAt = p.updatedAt;
                    entities.add(e);
                }
                db.productDao().clearAll();
                db.productDao().upsertAll(entities);
            }
        } catch (Exception ignored) {}

        try {
            Response<ApiResponse<List<CustomerDto>>> custRes = api.getCustomers(1, 100, "").execute();
            if (custRes.isSuccessful() && custRes.body() != null && custRes.body().success && custRes.body().data != null) {
                List<CustomerEntity> entities = new ArrayList<>();
                for (CustomerDto c : custRes.body().data) {
                    CustomerEntity e = new CustomerEntity();
                    e.id = c.id;
                    e.name = c.name;
                    e.phone = c.phone;
                    e.email = c.email;
                    e.address = c.address;
                    e.totalPurchases = c.totalPurchases;
                    e.outstandingBalance = c.outstandingBalance;
                    e.loyaltyPoints = c.loyaltyPoints;
                    e.visitCount = c.visitCount;
                    e.updatedAt = c.updatedAt;
                    entities.add(e);
                }
                db.customerDao().clearAll();
                db.customerDao().upsertAll(entities);
            }
        } catch (Exception ignored) {}

        try {
            Response<ApiResponse<List<SupplierDto>>> supRes = api.getSuppliers("").execute();
            if (supRes.isSuccessful() && supRes.body() != null && supRes.body().success && supRes.body().data != null) {
                List<SupplierEntity> entities = new ArrayList<>();
                for (SupplierDto s : supRes.body().data) {
                    SupplierEntity e = new SupplierEntity();
                    e.id = s.id;
                    e.name = s.name;
                    e.contactPerson = s.contactPerson;
                    e.phone = s.phone;
                    e.email = s.email;
                    e.address = s.address;
                    e.gstin = s.gstin;
                    e.productCount = s.productCount;
                    e.purchaseCount = s.purchaseCount;
                    e.totalSuppliedAmount = s.totalSuppliedAmount;
                    e.outstandingBalance = s.outstandingBalance;
                    e.updatedAt = s.updatedAt;
                    entities.add(e);
                }
                db.supplierDao().clearAll();
                db.supplierDao().upsertAll(entities);
            }
        } catch (Exception ignored) {}

        try {
            Response<ApiResponse<ShopSettingsDto>> setRes = api.getSettings().execute();
            if (setRes.isSuccessful() && setRes.body() != null && setRes.body().success && setRes.body().data != null) {
                ShopSettingsDto s = setRes.body().data;
                ShopSettingsEntity e = new ShopSettingsEntity();
                e.id = s.id;
                e.shopName = s.shopName;
                e.tagline = s.tagline;
                e.address = s.address;
                e.phone = s.phone;
                e.email = s.email;
                e.gstin = s.gstin;
                e.defaultGstPercent = s.defaultGstPercent;
                e.invoicePrefix = s.invoicePrefix;
                e.currencySymbol = s.currencySymbol;
                e.currencyCode = s.currencyCode;
                e.receiptFooter = s.receiptFooter;
                e.upiId = s.upiId;
                e.paymentQrUrl = s.paymentQrUrl;
                e.printerWidthMm = s.printerWidthMm > 0 ? s.printerWidthMm : 58;
                e.printerName = s.printerName;
                e.lowStockAlertsEnabled = s.lowStockAlertsEnabled;
                db.shopSettingsDao().upsert(e);
                if (s.shopName != null && !s.shopName.isEmpty()) {
                    session.setShopName(s.shopName);
                }
            }
        } catch (Exception ignored) {}

        session.setLastSyncAtMillis(System.currentTimeMillis());
    }

    private String extractError(Response<?> res, String fallback) {
        try {
            if (res.errorBody() != null) {
                String json = res.errorBody().string();
                ApiResponse<?> err = gson.fromJson(json, ApiResponse.class);
                if (err != null && err.message != null && !err.message.isEmpty()) {
                    return err.message;
                }
            }
        } catch (Exception ignored) {}
        return fallback + " (HTTP " + res.code() + ")";
    }

    private String buildSummaryMessage(int synced, int failed, int conflicts, int remaining) {
        if (synced == 0 && failed == 0 && conflicts == 0 && remaining == 0) {
            return "All records are synchronized with RetailPro Cloud.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Synchronized ").append(synced).append(" record(s)");
        if (conflicts > 0) sb.append(", ").append(conflicts).append(" conflict(s)");
        if (failed > 0) sb.append(", ").append(failed).append(" failed");
        if (remaining > 0) sb.append(" (").append(remaining).append(" remaining)");
        return sb.toString();
    }
}
