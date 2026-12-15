package com.example.myapplication.data.repository;

import android.content.Context;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.CustomerEntity;
import com.example.myapplication.data.local.PendingBillEntity;
import com.example.myapplication.data.local.PendingSyncEntity;
import com.example.myapplication.data.local.ProductEntity;
import com.example.myapplication.data.local.ShopSettingsEntity;
import com.example.myapplication.data.local.SupplierEntity;
import com.example.myapplication.data.model.ApiResponse;
import com.example.myapplication.data.model.AuditLogDto;
import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.model.CategoryDto;
import com.example.myapplication.data.model.CreateBillRequest;
import com.example.myapplication.data.model.CustomerDto;
import com.example.myapplication.data.model.DashboardDto;
import com.example.myapplication.data.model.ExpenseDto;
import com.example.myapplication.data.model.InventorySummaryDto;
import com.example.myapplication.data.model.InventoryTransactionDto;
import com.example.myapplication.data.model.InvoiceResponse;
import com.example.myapplication.data.model.LoginRequest;
import com.example.myapplication.data.model.LoginResponse;
import com.example.myapplication.data.model.ProductAnalyticsDto;
import com.example.myapplication.data.model.ProductDto;
import com.example.myapplication.data.model.ProfitAnalyticsDto;
import com.example.myapplication.data.model.SalesAnalyticsDto;
import com.example.myapplication.data.model.SalesReturnDto;
import com.example.myapplication.data.model.ShopSettingsDto;
import com.example.myapplication.data.model.SupplierDto;
import com.example.myapplication.data.model.UserDto;
import com.example.myapplication.data.model.WarrantyDto;
import com.example.myapplication.data.remote.ApiConfig;
import com.example.myapplication.data.remote.ApiErrorClassifier;
import com.example.myapplication.data.remote.ApiService;
import com.example.myapplication.data.remote.RetrofitClient;
import com.example.myapplication.data.sync.ConnectionStatusManager;
import com.example.myapplication.data.sync.SyncManager;
import com.example.myapplication.util.NetworkUtils;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;
import com.google.gson.Gson;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Response;

public class RetailRepository {
    private final Context appContext;
    private final AppDatabase db;
    private final SessionManager session;
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
    private final Gson gson = new Gson();

    public RetailRepository(Context context) {
        this.appContext = context.getApplicationContext();
        this.db = AppDatabase.getInstance(appContext);
        this.session = new SessionManager(appContext);
    }

    private ApiService api() {
        return RetrofitClient.getApi(appContext);
    }

    private String parseError(Response<?> response) {
        if (ApiErrorClassifier.isServerUnavailableCode(response.code())) {
            return ApiErrorClassifier.CONNECTION_UNAVAILABLE_PREFIX
                    + ApiErrorClassifier.TITLE_CONNECTION_UNAVAILABLE
                    + "\n" + ApiErrorClassifier.BODY_DATA_SAFE;
        }
        try {
            if (response.errorBody() != null) {
                String json = response.errorBody().string();
                ApiResponse<?> err = gson.fromJson(json, ApiResponse.class);
                if (err != null && err.message != null && !err.message.isEmpty()) {
                    return err.message;
                }
            }
        } catch (Exception ignored) {}
        if (response.code() == 401) {
            return "Session expired. Please sign in again.";
        }
        return "Request could not be completed (HTTP " + response.code() + ")";
    }

    private String friendlyNetworkError(Throwable t) {
        return ApiErrorClassifier.toFriendlyMessage(appContext, t);
    }

    private <T> void executeApiCall(Call<ApiResponse<T>> call, MutableLiveData<Resource<T>> liveData) {
        liveData.postValue(Resource.loading(null));
        executor.execute(() -> {
            if (!NetworkUtils.isOnline(appContext)) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, new IOException("Offline"));
                liveData.postValue(Resource.error(ApiErrorClassifier.toFriendlyMessage(appContext, new IOException("Offline")), null));
                return;
            }
            boolean isGet = "GET".equalsIgnoreCase(call.request().method());
            int attempts = isGet ? 2 : 1;
            for (int i = 0; i < attempts; i++) {
                try {
                    Call<ApiResponse<T>> attemptCall = (i == 0) ? call : call.clone();
                    Response<ApiResponse<T>> res = attemptCall.execute();
                    if (res.isSuccessful() && res.body() != null && res.body().success) {
                        ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                        liveData.postValue(Resource.success(res.body().data));
                        return;
                    }
                    if (ApiErrorClassifier.isServerUnavailableCode(res.code())) {
                        ConnectionStatusManager.getInstance().reportApiFailure(appContext, new IOException("Server unavailable"));
                        if (i + 1 < attempts) {
                            Thread.sleep(1000L);
                            continue;
                        }
                    }
                    liveData.postValue(Resource.error(parseError(res), null));
                    return;
                } catch (Exception e) {
                    if (isGet && (e instanceof java.net.SocketTimeoutException) && NetworkUtils.isOnline(appContext) && i + 1 < attempts) {
                        try { Thread.sleep(1000L); } catch (InterruptedException ignored) {}
                        continue;
                    }
                    ConnectionStatusManager.getInstance().reportApiFailure(appContext, e);
                    liveData.postValue(Resource.error(friendlyNetworkError(e), null));
                    return;
                }
            }
        });
    }

    public LiveData<Resource<Map<String, Boolean>>> getSetupStatus() {
        MutableLiveData<Resource<Map<String, Boolean>>> result = new MutableLiveData<>();
        executeApiCall(api().setupStatus(), result);
        return result;
    }

    private void handleAuthenticatedSession(LoginResponse lr) {
        if (lr == null) return;
        int prevShopId = session.getShopId();
        int nextShopId = (lr.user != null && lr.user.shopId > 0) ? lr.user.shopId : prevShopId;
        if (prevShopId > 0 && nextShopId > 0 && prevShopId != nextShopId) {
            db.clearAllShopData();
        }
        session.saveLogin(lr);
        com.example.myapplication.util.FirebaseHelper.syncUserContext(appContext, session);
    }

    public LiveData<Resource<LoginResponse>> setupAdmin(Map<String, Object> body) {
        MutableLiveData<Resource<LoginResponse>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                ApiConfig.warmUp();
                Response<ApiResponse<LoginResponse>> res = api().setupAdmin(body).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    handleAuthenticatedSession(res.body().data);
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    SyncManager.getInstance().syncAsync(appContext, false);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<LoginResponse>> login(String username, String password) {
        MutableLiveData<Resource<LoginResponse>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            ApiConfig.warmUp();
            if (!NetworkUtils.isOnline(appContext)) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, new IOException("Offline"));
                result.postValue(Resource.error(ApiErrorClassifier.toFriendlyMessage(appContext, new IOException("Offline")), null));
                return;
            }
            ConnectionStatusManager.getInstance().resetBackoff();
            try {
                Response<ApiResponse<LoginResponse>> res =
                        api().login(new LoginRequest(username, password)).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    handleAuthenticatedSession(res.body().data);
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    SyncManager.getInstance().syncAsync(appContext, false);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    if (ApiErrorClassifier.isServerUnavailableCode(res.code())) {
                        ConnectionStatusManager.getInstance().reportApiFailure(appContext, new IOException("Server error"));
                    }
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (Exception e) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, e);
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<Object>> changePassword(Map<String, String> body) {
        MutableLiveData<Resource<Object>> result = new MutableLiveData<>();
        executeApiCall(api().changePassword(body), result);
        return result;
    }

    public LiveData<Resource<LoginResponse>> registerShop(Map<String, Object> body) {
        MutableLiveData<Resource<LoginResponse>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                ApiConfig.warmUp();
                Response<ApiResponse<LoginResponse>> res = api().registerShop(body).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    handleAuthenticatedSession(res.body().data);
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    SyncManager.getInstance().syncAsync(appContext, false);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<Object>> forgotPassword(Map<String, Object> body) {
        MutableLiveData<Resource<Object>> result = new MutableLiveData<>();
        executeApiCall(api().forgotPassword(body), result);
        return result;
    }

    public LiveData<Resource<UserDto>> getProfile() {
        MutableLiveData<Resource<UserDto>> result = new MutableLiveData<>();
        executeApiCall(api().getProfile(), result);
        return result;
    }

    public LiveData<Resource<UserDto>> updateProfile(Map<String, Object> body) {
        MutableLiveData<Resource<UserDto>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                Response<ApiResponse<UserDto>> res = api().updateProfile(body).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    session.updateProfileCache(res.body().data);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<UserDto>> registerUser(Map<String, Object> body) {
        MutableLiveData<Resource<UserDto>> result = new MutableLiveData<>();
        executeApiCall(api().register(body), result);
        return result;
    }

    public LiveData<Resource<List<UserDto>>> getUsers() {
        MutableLiveData<Resource<List<UserDto>>> result = new MutableLiveData<>();
        executeApiCall(api().getUsers(), result);
        return result;
    }

    public LiveData<Resource<UserDto>> updateUser(int id, Map<String, Object> body) {
        MutableLiveData<Resource<UserDto>> result = new MutableLiveData<>();
        executeApiCall(api().updateUser(id, body), result);
        return result;
    }

    public void notifyLogoutAsync() {
        final String refreshToken = session.getRefreshToken();
        executor.execute(() -> {
            try {
                Map<String, String> body = refreshToken != null && !refreshToken.isEmpty()
                        ? Collections.singletonMap("refresh_token", refreshToken)
                        : Collections.emptyMap();
                api().logout(body).execute();
            } catch (Exception ignored) {}
        });
    }

    public void clearMasterCachesAsync() {
        int prevShop = session.getShopId();
        com.example.myapplication.util.FirebaseHelper.clearUserContext(appContext, prevShop);
        executor.execute(() -> db.clearCachedMasterData());
    }

    public LiveData<Resource<Map<String, Object>>> getReportSummary(String startDate, String endDate) {
        MutableLiveData<Resource<Map<String, Object>>> result = new MutableLiveData<>();
        executeApiCall(api().getReportSummary(startDate, endDate), result);
        return result;
    }

    public LiveData<Resource<DashboardDto>> getDashboard() {
        MutableLiveData<Resource<DashboardDto>> result = new MutableLiveData<>();
        executeApiCall(api().getDashboard(), result);
        return result;
    }

    public LiveData<Resource<List<CategoryDto>>> getCategories() {
        MutableLiveData<Resource<List<CategoryDto>>> result = new MutableLiveData<>();
        executeApiCall(api().getCategories(), result);
        return result;
    }

    public LiveData<Resource<List<ProductDto>>> getProducts(int page, int perPage, String search, Integer categoryId, Boolean lowStock) {
        return getProducts(page, perPage, search, categoryId, lowStock, "name_asc", null);
    }

    public LiveData<Resource<List<ProductDto>>> getProducts(
            int page, int perPage, String search, Integer categoryId,
            Boolean lowStock, String sortBy, String stockStatus) {
        MutableLiveData<Resource<List<ProductDto>>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                Response<ApiResponse<List<ProductDto>>> res =
                        api().getProducts(page, perPage, search, categoryId, lowStock, sortBy, stockStatus).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success) {
                    List<ProductDto> items = res.body().data != null ? res.body().data : new ArrayList<>();
                    cacheProducts(items);
                    result.postValue(Resource.success(items));
                } else {
                    List<ProductDto> cached = readCachedProducts(search);
                    result.postValue(Resource.error(parseError(res), cached));
                }
            } catch (Exception e) {
                List<ProductDto> cached = readCachedProducts(search);
                String msg = cached.isEmpty()
                        ? friendlyNetworkError(e)
                        : "Offline mode: showing cached products (" + cached.size() + ")";
                result.postValue(Resource.error(msg, cached));
            }
        });
        return result;
    }

    public LiveData<Resource<ProductDto>> getProductByBarcode(String barcode) {
        MutableLiveData<Resource<ProductDto>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                Response<ApiResponse<ProductDto>> res = api().getProductByBarcode(barcode).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    ProductDto p = res.body().data;
                    db.productDao().upsert(toEntity(p));
                    result.postValue(Resource.success(p));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (Exception e) {
                ProductEntity cached = db.productDao().findByBarcode(barcode);
                if (cached != null) {
                    result.postValue(Resource.success(fromEntity(cached)));
                } else {
                    result.postValue(Resource.error(friendlyNetworkError(e), null));
                }
            }
        });
        return result;
    }

    public LiveData<Resource<ProductDto>> createProduct(Map<String, Object> body) {
        MutableLiveData<Resource<ProductDto>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            String reqId = UUID.randomUUID().toString();
            body.put("client_request_id", reqId);
            String summary = "Add product: " + String.valueOf(body.get("name"));
            if (!NetworkUtils.isOnline(appContext)) {
                queueSyncOp(reqId, "PRODUCT", "CREATE", 0, null, body, summary, "Device offline");
                result.postValue(Resource.error("OFFLINE_QUEUED: Product queued locally for cloud sync.", null));
                return;
            }
            try {
                Response<ApiResponse<ProductDto>> res = api().createProduct(body).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    db.productDao().upsert(toEntity(res.body().data));
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (IOException ioEx) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, ioEx);
                queueSyncOp(reqId, "PRODUCT", "CREATE", 0, null, body, summary, "Cloud unreachable");
                result.postValue(Resource.error("OFFLINE_QUEUED: Cloud unreachable. Product queued for sync.", null));
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<String>> uploadProductImage(android.graphics.Bitmap bitmap) {
        MutableLiveData<Resource<String>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                int maxDim = 720;
                int w = bitmap.getWidth();
                int h = bitmap.getHeight();
                android.graphics.Bitmap scaled = bitmap;
                if (w > maxDim || h > maxDim) {
                    float ratio = Math.min((float) maxDim / w, (float) maxDim / h);
                    scaled = android.graphics.Bitmap.createScaledBitmap(
                            bitmap, Math.round(w * ratio), Math.round(h * ratio), true);
                }
                java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, baos);
                String b64 = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP);

                java.util.Map<String, String> payload = new java.util.HashMap<>();
                payload.put("image_base64", b64);
                Response<ApiResponse<Map<String, String>>> res = api().uploadProductImage(payload).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    result.postValue(Resource.success(res.body().data.get("image_url")));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<ProductDto>> updateProduct(int id, Map<String, Object> body) {
        MutableLiveData<Resource<ProductDto>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            String expectedUpdatedAt = null;
            for (ProductEntity pe : db.productDao().getAll()) {
                if (pe.id == id) {
                    expectedUpdatedAt = pe.updatedAt;
                    break;
                }
            }
            if (expectedUpdatedAt != null && !body.containsKey("expected_updated_at")) {
                body.put("expected_updated_at", expectedUpdatedAt);
            }
            String reqId = UUID.randomUUID().toString();
            String summary = "Update product #" + id + (body.get("name") != null ? " (" + body.get("name") + ")" : "");
            if (!NetworkUtils.isOnline(appContext)) {
                queueSyncOp(reqId, "PRODUCT", "UPDATE", id, expectedUpdatedAt, body, summary, "Device offline");
                result.postValue(Resource.error("OFFLINE_QUEUED: Product update queued for cloud sync.", null));
                return;
            }
            try {
                Response<ApiResponse<ProductDto>> res = api().updateProduct(id, body).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    db.productDao().upsert(toEntity(res.body().data));
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (IOException ioEx) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, ioEx);
                queueSyncOp(reqId, "PRODUCT", "UPDATE", id, expectedUpdatedAt, body, summary, "Cloud unreachable");
                result.postValue(Resource.error("OFFLINE_QUEUED: Cloud unreachable. Product update queued for sync.", null));
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<Object>> deleteProduct(int id) {
        MutableLiveData<Resource<Object>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                Response<ApiResponse<Object>> res = api().deleteProduct(id).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success) {
                    db.productDao().deleteById(id);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<BillDto>> createBillOrQueueOffline(
            CreateBillRequest req, String summaryText, String customerName, double estimatedTotal) {
        MutableLiveData<Resource<BillDto>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            if (!NetworkUtils.isOnline(appContext)) {
                savePendingBill(req, summaryText, customerName, estimatedTotal, "Device offline");
                result.postValue(Resource.error(
                        "OFFLINE_QUEUED: Saved locally in Pending Sync Queue (not yet uploaded to cloud).", null));
                return;
            }
            try {
                Response<ApiResponse<BillDto>> res = api().createBill(req).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    SyncManager.getInstance().syncAsync(appContext, false);
                    result.postValue(Resource.success(res.body().data));
                } else if (ApiErrorClassifier.isServerUnavailableCode(res.code())) {
                    ConnectionStatusManager.getInstance().reportApiFailure(appContext, new IOException("Service unavailable"));
                    savePendingBill(req, summaryText, customerName, estimatedTotal, "Connection temporarily unavailable");
                    result.postValue(Resource.error(
                            "OFFLINE_QUEUED: Saved locally in Pending Sync Queue (not yet uploaded to cloud).", null));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (IOException ioEx) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, ioEx);
                savePendingBill(req, summaryText, customerName, estimatedTotal, "Connection temporarily unavailable");
                result.postValue(Resource.error(
                        "OFFLINE_QUEUED: Saved locally in Pending Sync Queue for automatic upload when connected.", null));
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    private void savePendingBill(CreateBillRequest req, String summaryText, String customerName, double total, String err) {
        if (req.clientRequestId != null && db.pendingBillDao().findByClientRequestId(req.clientRequestId) != null) {
            return;
        }
        PendingBillEntity p = new PendingBillEntity();
        p.clientRequestId = req.clientRequestId;
        p.requestJson = gson.toJson(req);
        p.summaryText = summaryText;
        p.customerName = customerName;
        p.totalAmount = total;
        p.createdAtMillis = System.currentTimeMillis();
        p.syncStatus = "PENDING";
        p.retryCount = 0;
        p.lastError = err;
        db.pendingBillDao().insert(p);
        if (req.items != null) {
            for (CreateBillRequest.ItemEntry item : req.items) {
                db.productDao().adjustLocalQuantity(item.productId, -item.quantity);
            }
        }
        ConnectionStatusManager.getInstance().refreshPendingCountAsync(appContext);
        SyncManager.getInstance().scheduleBackgroundSync(appContext);
    }

    private void queueSyncOp(String clientRequestId, String entityType, String operationType,
                             int targetEntityId, String expectedUpdatedAt,
                             Map<String, Object> body, String summary, String err) {
        PendingSyncEntity op = new PendingSyncEntity();
        op.clientRequestId = clientRequestId;
        op.entityType = entityType;
        op.operationType = operationType;
        op.targetEntityId = targetEntityId;
        op.expectedUpdatedAt = expectedUpdatedAt;
        op.payloadJson = gson.toJson(body);
        op.summaryText = summary;
        op.syncStatus = "PENDING";
        op.retryCount = 0;
        op.lastError = err;
        long now = System.currentTimeMillis();
        op.createdAtMillis = now;
        op.updatedAtMillis = now;
        db.pendingSyncDao().insert(op);
        ConnectionStatusManager.getInstance().refreshPendingCountAsync(appContext);
        SyncManager.getInstance().scheduleBackgroundSync(appContext);
    }

    public LiveData<Integer> getPendingBillsCount() {
        MutableLiveData<Integer> live = new MutableLiveData<>(0);
        executor.execute(() -> live.postValue(db.pendingBillDao().countAll() + db.pendingSyncDao().countAll()));
        return live;
    }

    public LiveData<List<PendingBillEntity>> getPendingBills() {
        MutableLiveData<List<PendingBillEntity>> live = new MutableLiveData<>(new ArrayList<>());
        executor.execute(() -> live.postValue(db.pendingBillDao().getAll()));
        return live;
    }

    public LiveData<List<PendingSyncEntity>> getPendingSyncOps() {
        MutableLiveData<List<PendingSyncEntity>> live = new MutableLiveData<>(new ArrayList<>());
        executor.execute(() -> live.postValue(db.pendingSyncDao().getAll()));
        return live;
    }

    public LiveData<Resource<String>> syncPendingBills() {
        MutableLiveData<Resource<String>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            SyncManager.SyncSummary summary = SyncManager.getInstance().syncBlocking(appContext, true);
            if (!summary.reachedServer) {
                result.postValue(Resource.error(summary.message, summary.message));
            } else {
                result.postValue(Resource.success(summary.message));
            }
        });
        return result;
    }

    public LiveData<Resource<List<BillDto>>> getBills(int page, String search) {
        MutableLiveData<Resource<List<BillDto>>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            List<BillDto> pendingConverted = (page == 1) ? readPendingBillsAsDto(search) : new ArrayList<>();
            if (!NetworkUtils.isOnline(appContext)) {
                result.postValue(Resource.error(
                        pendingConverted.isEmpty() ? ApiErrorClassifier.toFriendlyMessage(appContext, new IOException("Offline"))
                                : "Offline mode: showing pending bills (" + pendingConverted.size() + ")",
                        pendingConverted));
                return;
            }
            try {
                Response<ApiResponse<List<BillDto>>> res = api().getBills(page, 30, search, null, null).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success) {
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    List<BillDto> merged = new ArrayList<>(pendingConverted);
                    if (res.body().data != null) {
                        merged.addAll(res.body().data);
                    }
                    result.postValue(Resource.success(merged));
                } else {
                    if (ApiErrorClassifier.isServerUnavailableCode(res.code())) {
                        ConnectionStatusManager.getInstance().reportApiFailure(appContext, new IOException("Server unavailable"));
                    }
                    result.postValue(Resource.error(parseError(res), pendingConverted));
                }
            } catch (Exception e) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, e);
                result.postValue(Resource.error(friendlyNetworkError(e), pendingConverted));
            }
        });
        return result;
    }

    private List<BillDto> readPendingBillsAsDto(String search) {
        List<BillDto> out = new ArrayList<>();
        String q = search != null ? search.trim().toLowerCase(java.util.Locale.ROOT) : "";
        for (PendingBillEntity row : db.pendingBillDao().getAll()) {
            String cname = row.customerName != null ? row.customerName : "Walk-in Customer";
            if (!q.isEmpty() && !cname.toLowerCase(java.util.Locale.ROOT).contains(q)
                    && !"pending sync".contains(q)) {
                continue;
            }
            BillDto dto = new BillDto();
            dto.id = -row.id; // Negative ID marks local Pending Sync bill
            dto.invoiceNumber = "PENDING SYNC";
            dto.customerName = cname;
            dto.totalAmount = row.totalAmount;
            dto.paymentMethod = "PENDING SYNC (" + row.syncStatus + ")";
            dto.paymentStatus = row.syncStatus;
            dto.billedAt = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                    .format(new java.util.Date(row.createdAtMillis));
            out.add(dto);
        }
        return out;
    }

    public LiveData<Resource<InvoiceResponse>> getInvoice(int billId) {
        MutableLiveData<Resource<InvoiceResponse>> result = new MutableLiveData<>();
        executeApiCall(api().getInvoice(billId), result);
        return result;
    }

    public LiveData<Resource<Object>> deleteBill(int billId) {
        MutableLiveData<Resource<Object>> result = new MutableLiveData<>();
        executeApiCall(api().deleteBill(billId), result);
        return result;
    }

    public LiveData<Resource<String>> uploadPaymentQr(android.graphics.Bitmap bitmap) {
        MutableLiveData<Resource<String>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                int maxDim = 800;
                int w = bitmap.getWidth();
                int h = bitmap.getHeight();
                android.graphics.Bitmap scaled = bitmap;
                if (w > maxDim || h > maxDim) {
                    float ratio = Math.min((float) maxDim / w, (float) maxDim / h);
                    scaled = android.graphics.Bitmap.createScaledBitmap(
                            bitmap, Math.round(w * ratio), Math.round(h * ratio), true);
                }
                java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, baos);
                String b64 = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP);
                java.util.Map<String, String> payload = new java.util.HashMap<>();
                payload.put("image_base64", b64);
                Response<ApiResponse<Map<String, String>>> res = api().uploadPaymentQr(payload).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    result.postValue(Resource.success(res.body().data.get("payment_qr_url")));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<InventorySummaryDto>> getInventory(String search, String status) {
        MutableLiveData<Resource<InventorySummaryDto>> result = new MutableLiveData<>();
        executeApiCall(api().getInventory(1, 50, search, status), result);
        return result;
    }

    public LiveData<Resource<List<InventoryTransactionDto>>> getInventoryTransactions() {
        MutableLiveData<Resource<List<InventoryTransactionDto>>> result = new MutableLiveData<>();
        executeApiCall(api().getInventoryTransactions(1, 50), result);
        return result;
    }

    public LiveData<Resource<Object>> stockIn(Map<String, Object> body) {
        MutableLiveData<Resource<Object>> result = new MutableLiveData<>();
        executeApiCall(api().stockIn(body), result);
        return result;
    }

    public LiveData<Resource<Object>> adjustStock(Map<String, Object> body) {
        MutableLiveData<Resource<Object>> result = new MutableLiveData<>();
        executeApiCall(api().adjustStock(body), result);
        return result;
    }

    public LiveData<Resource<List<CustomerDto>>> getCustomers(String search) {
        MutableLiveData<Resource<List<CustomerDto>>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                Response<ApiResponse<List<CustomerDto>>> res = api().getCustomers(1, 50, search).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success) {
                    List<CustomerDto> list = res.body().data != null ? res.body().data : new ArrayList<>();
                    cacheCustomers(list);
                    result.postValue(Resource.success(list));
                } else {
                    result.postValue(Resource.error(parseError(res), readCachedCustomers()));
                }
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), readCachedCustomers()));
            }
        });
        return result;
    }

    public LiveData<Resource<CustomerDto>> getCustomerDetail(int id) {
        MutableLiveData<Resource<CustomerDto>> result = new MutableLiveData<>();
        executeApiCall(api().getCustomer(id), result);
        return result;
    }

    public LiveData<Resource<CustomerDto>> createCustomer(Map<String, Object> body) {
        MutableLiveData<Resource<CustomerDto>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            String reqId = UUID.randomUUID().toString();
            body.put("client_request_id", reqId);
            String summary = "Add customer: " + String.valueOf(body.get("name"));
            if (!NetworkUtils.isOnline(appContext)) {
                queueSyncOp(reqId, "CUSTOMER", "CREATE", 0, null, body, summary, "Device offline");
                result.postValue(Resource.error("OFFLINE_QUEUED: Customer queued locally for cloud sync.", null));
                return;
            }
            try {
                Response<ApiResponse<CustomerDto>> res = api().createCustomer(body).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (IOException ioEx) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, ioEx);
                queueSyncOp(reqId, "CUSTOMER", "CREATE", 0, null, body, summary, "Cloud unreachable");
                result.postValue(Resource.error("OFFLINE_QUEUED: Cloud unreachable. Customer queued for sync.", null));
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<CustomerDto>> updateCustomer(int id, Map<String, Object> body) {
        MutableLiveData<Resource<CustomerDto>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            String expectedUpdatedAt = null;
            for (CustomerEntity ce : db.customerDao().getAll()) {
                if (ce.id == id) {
                    expectedUpdatedAt = ce.updatedAt;
                    break;
                }
            }
            if (expectedUpdatedAt != null && !body.containsKey("expected_updated_at")) {
                body.put("expected_updated_at", expectedUpdatedAt);
            }
            String reqId = UUID.randomUUID().toString();
            String summary = "Update customer #" + id;
            if (!NetworkUtils.isOnline(appContext)) {
                queueSyncOp(reqId, "CUSTOMER", "UPDATE", id, expectedUpdatedAt, body, summary, "Device offline");
                result.postValue(Resource.error("OFFLINE_QUEUED: Customer update queued for sync.", null));
                return;
            }
            try {
                Response<ApiResponse<CustomerDto>> res = api().updateCustomer(id, body).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (IOException ioEx) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, ioEx);
                queueSyncOp(reqId, "CUSTOMER", "UPDATE", id, expectedUpdatedAt, body, summary, "Cloud unreachable");
                result.postValue(Resource.error("OFFLINE_QUEUED: Cloud unreachable. Customer update queued for sync.", null));
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<Object>> deleteCustomer(int id) {
        MutableLiveData<Resource<Object>> result = new MutableLiveData<>();
        executeApiCall(api().deleteCustomer(id), result);
        return result;
    }

    public LiveData<Resource<List<SupplierDto>>> getSuppliers(String search) {
        MutableLiveData<Resource<List<SupplierDto>>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                Response<ApiResponse<List<SupplierDto>>> res = api().getSuppliers(search).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success) {
                    List<SupplierDto> list = res.body().data != null ? res.body().data : new ArrayList<>();
                    if (search == null || search.trim().isEmpty()) {
                        cacheSuppliers(list);
                    }
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    result.postValue(Resource.success(list));
                } else {
                    result.postValue(Resource.error(parseError(res), readCachedSuppliers(search)));
                }
            } catch (Exception e) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, e);
                List<SupplierDto> cached = readCachedSuppliers(search);
                String msg = cached.isEmpty()
                        ? friendlyNetworkError(e)
                        : "Offline mode: showing cached suppliers (" + cached.size() + ")";
                result.postValue(Resource.error(msg, cached));
            }
        });
        return result;
    }

    public LiveData<Resource<SupplierDto>> getSupplierDetail(int id) {
        MutableLiveData<Resource<SupplierDto>> result = new MutableLiveData<>();
        executeApiCall(api().getSupplier(id), result);
        return result;
    }

    public LiveData<Resource<SupplierDto>> createSupplier(Map<String, Object> body) {
        MutableLiveData<Resource<SupplierDto>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            String reqId = UUID.randomUUID().toString();
            body.put("client_request_id", reqId);
            String summary = "Add supplier: " + String.valueOf(body.get("name"));
            if (!NetworkUtils.isOnline(appContext)) {
                queueSyncOp(reqId, "SUPPLIER", "CREATE", 0, null, body, summary, "Device offline");
                result.postValue(Resource.error("OFFLINE_QUEUED: Supplier queued locally for cloud sync.", null));
                return;
            }
            try {
                Response<ApiResponse<SupplierDto>> res = api().createSupplier(body).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (IOException ioEx) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, ioEx);
                queueSyncOp(reqId, "SUPPLIER", "CREATE", 0, null, body, summary, "Cloud unreachable");
                result.postValue(Resource.error("OFFLINE_QUEUED: Cloud unreachable. Supplier queued for sync.", null));
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<SupplierDto>> updateSupplier(int id, Map<String, Object> body) {
        MutableLiveData<Resource<SupplierDto>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            String expectedUpdatedAt = null;
            for (SupplierEntity se : db.supplierDao().getAll()) {
                if (se.id == id) {
                    expectedUpdatedAt = se.updatedAt;
                    break;
                }
            }
            if (expectedUpdatedAt != null && !body.containsKey("expected_updated_at")) {
                body.put("expected_updated_at", expectedUpdatedAt);
            }
            String reqId = UUID.randomUUID().toString();
            String summary = "Update supplier #" + id;
            if (!NetworkUtils.isOnline(appContext)) {
                queueSyncOp(reqId, "SUPPLIER", "UPDATE", id, expectedUpdatedAt, body, summary, "Device offline");
                result.postValue(Resource.error("OFFLINE_QUEUED: Supplier update queued for sync.", null));
                return;
            }
            try {
                Response<ApiResponse<SupplierDto>> res = api().updateSupplier(id, body).execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    ConnectionStatusManager.getInstance().reportApiSuccess(appContext);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), null));
                }
            } catch (IOException ioEx) {
                ConnectionStatusManager.getInstance().reportApiFailure(appContext, ioEx);
                queueSyncOp(reqId, "SUPPLIER", "UPDATE", id, expectedUpdatedAt, body, summary, "Cloud unreachable");
                result.postValue(Resource.error("OFFLINE_QUEUED: Cloud unreachable. Supplier update queued for sync.", null));
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<Object>> deleteSupplier(int id) {
        MutableLiveData<Resource<Object>> result = new MutableLiveData<>();
        executeApiCall(api().deleteSupplier(id), result);
        return result;
    }

    public LiveData<Resource<SalesAnalyticsDto>> getSalesAnalytics(String period, String startDate, String endDate) {
        MutableLiveData<Resource<SalesAnalyticsDto>> result = new MutableLiveData<>();
        executeApiCall(api().getSalesAnalytics(period, startDate, endDate), result);
        return result;
    }

    public LiveData<Resource<ProductAnalyticsDto>> getProductAnalytics(String startDate, String endDate) {
        MutableLiveData<Resource<ProductAnalyticsDto>> result = new MutableLiveData<>();
        executeApiCall(api().getProductAnalytics(startDate, endDate), result);
        return result;
    }

    public LiveData<Resource<ProfitAnalyticsDto>> getProfitAnalytics(String startDate, String endDate) {
        MutableLiveData<Resource<ProfitAnalyticsDto>> result = new MutableLiveData<>();
        executeApiCall(api().getProfitAnalytics(startDate, endDate), result);
        return result;
    }

    public LiveData<Resource<byte[]>> exportReport(String format, String startDate, String endDate) {
        MutableLiveData<Resource<byte[]>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                Response<ResponseBody> res = api().exportReport(format, startDate, endDate).execute();
                if (res.isSuccessful() && res.body() != null) {
                    result.postValue(Resource.success(res.body().bytes()));
                } else {
                    result.postValue(Resource.error("Export failed (HTTP " + res.code() + ")", null));
                }
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), null));
            }
        });
        return result;
    }

    public LiveData<Resource<ShopSettingsDto>> getSettings() {
        MutableLiveData<Resource<ShopSettingsDto>> result = new MutableLiveData<>();
        result.setValue(Resource.loading(null));
        executor.execute(() -> {
            try {
                Response<ApiResponse<ShopSettingsDto>> res = api().getSettings().execute();
                if (res.isSuccessful() && res.body() != null && res.body().success && res.body().data != null) {
                    cacheSettings(res.body().data);
                    result.postValue(Resource.success(res.body().data));
                } else {
                    result.postValue(Resource.error(parseError(res), readCachedSettings()));
                }
            } catch (Exception e) {
                result.postValue(Resource.error(friendlyNetworkError(e), readCachedSettings()));
            }
        });
        return result;
    }

    public LiveData<Resource<ShopSettingsDto>> updateSettings(Map<String, Object> body) {
        MutableLiveData<Resource<ShopSettingsDto>> result = new MutableLiveData<>();
        executeApiCall(api().updateSettings(body), result);
        return result;
    }

    public LiveData<Resource<Map<String, Object>>> backupData() {
        MutableLiveData<Resource<Map<String, Object>>> result = new MutableLiveData<>();
        executeApiCall(api().backupData(), result);
        return result;
    }

    public LiveData<Resource<Map<String, Object>>> restoreData(Map<String, Object> payload) {
        MutableLiveData<Resource<Map<String, Object>>> result = new MutableLiveData<>();
        executeApiCall(api().restoreData(payload), result);
        return result;
    }

    public LiveData<Resource<CustomerDto>> settleCustomer(int id, double amount) {
        MutableLiveData<Resource<CustomerDto>> result = new MutableLiveData<>();
        java.util.Map<String, Object> body = new java.util.HashMap<>();
        body.put("amount", amount);
        executeApiCall(api().settleCustomer(id, body), result);
        return result;
    }

    public LiveData<Resource<SupplierDto>> settleSupplier(int id, double amount) {
        MutableLiveData<Resource<SupplierDto>> result = new MutableLiveData<>();
        java.util.Map<String, Object> body = new java.util.HashMap<>();
        body.put("amount", amount);
        executeApiCall(api().settleSupplier(id, body), result);
        return result;
    }

    public LiveData<Resource<List<WarrantyDto>>> getWarranties(String search, String status) {
        MutableLiveData<Resource<List<WarrantyDto>>> result = new MutableLiveData<>();
        executeApiCall(api().getWarranties(search, status), result);
        return result;
    }

    public LiveData<Resource<WarrantyDto>> updateWarranty(int id, Map<String, Object> body) {
        MutableLiveData<Resource<WarrantyDto>> result = new MutableLiveData<>();
        executeApiCall(api().updateWarranty(id, body), result);
        return result;
    }

    public LiveData<Resource<Map<String, Object>>> getExpenses(String startDate, String endDate) {
        MutableLiveData<Resource<Map<String, Object>>> result = new MutableLiveData<>();
        executeApiCall(api().getExpenses(startDate, endDate), result);
        return result;
    }

    public LiveData<Resource<ExpenseDto>> createExpense(Map<String, Object> body) {
        MutableLiveData<Resource<ExpenseDto>> result = new MutableLiveData<>();
        executeApiCall(api().createExpense(body), result);
        return result;
    }

    public LiveData<Resource<Object>> deleteExpense(int id) {
        MutableLiveData<Resource<Object>> result = new MutableLiveData<>();
        executeApiCall(api().deleteExpense(id), result);
        return result;
    }

    public LiveData<Resource<List<SalesReturnDto>>> getReturns() {
        MutableLiveData<Resource<List<SalesReturnDto>>> result = new MutableLiveData<>();
        executeApiCall(api().getReturns(), result);
        return result;
    }

    public LiveData<Resource<SalesReturnDto>> createReturn(Map<String, Object> body) {
        MutableLiveData<Resource<SalesReturnDto>> result = new MutableLiveData<>();
        executeApiCall(api().createReturn(body), result);
        return result;
    }

    public LiveData<Resource<List<AuditLogDto>>> getAuditLogs() {
        MutableLiveData<Resource<List<AuditLogDto>>> result = new MutableLiveData<>();
        executeApiCall(api().getAuditLogs(), result);
        return result;
    }

    private void cacheProducts(List<ProductDto> list) {
        List<ProductEntity> entities = new ArrayList<>();
        for (ProductDto dto : list) entities.add(toEntity(dto));
        db.productDao().upsertAll(entities);
    }

    private List<ProductDto> readCachedProducts(String search) {
        List<ProductEntity> entities = (search != null && !search.trim().isEmpty())
                ? db.productDao().search("%" + search.trim() + "%")
                : db.productDao().getAll();
        List<ProductDto> out = new ArrayList<>();
        for (ProductEntity e : entities) out.add(fromEntity(e));
        return out;
    }

    private ProductEntity toEntity(ProductDto p) {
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
        return e;
    }

    private ProductDto fromEntity(ProductEntity e) {
        ProductDto p = new ProductDto();
        p.id = e.id;
        p.sku = e.sku;
        p.barcode = e.barcode;
        p.name = e.name;
        p.brand = e.brand;
        p.modelNumber = e.modelNumber;
        p.productType = e.productType;
        p.description = e.description;
        p.voltage = e.voltage;
        p.wattage = e.wattage;
        p.warrantyMonths = e.warrantyMonths;
        p.serialNumber = e.serialNumber;
        p.categoryId = e.categoryId;
        p.categoryName = e.categoryName;
        p.supplierId = e.supplierId;
        p.supplierName = e.supplierName;
        p.purchasePrice = e.purchasePrice;
        p.sellingPrice = e.sellingPrice;
        p.gstPercent = e.gstPercent;
        p.quantity = e.quantity;
        p.lowStockThreshold = e.lowStockThreshold;
        p.unit = e.unit;
        p.imageUrl = e.imageUrl;
        p.stockStatus = e.stockStatus;
        p.updatedAt = e.updatedAt;
        return p;
    }

    private void cacheCustomers(List<CustomerDto> list) {
        List<CustomerEntity> entities = new ArrayList<>();
        for (CustomerDto c : list) {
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
        db.customerDao().upsertAll(entities);
    }

    private List<CustomerDto> readCachedCustomers() {
        List<CustomerEntity> entities = db.customerDao().getAll();
        List<CustomerDto> out = new ArrayList<>();
        for (CustomerEntity e : entities) {
            CustomerDto c = new CustomerDto();
            c.id = e.id;
            c.name = e.name;
            c.phone = e.phone;
            c.email = e.email;
            c.address = e.address;
            c.totalPurchases = e.totalPurchases;
            c.outstandingBalance = e.outstandingBalance;
            c.loyaltyPoints = e.loyaltyPoints;
            c.visitCount = e.visitCount;
            c.updatedAt = e.updatedAt;
            out.add(c);
        }
        return out;
    }

    private void cacheSuppliers(List<SupplierDto> list) {
        List<SupplierEntity> entities = new ArrayList<>();
        for (SupplierDto s : list) {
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
        db.supplierDao().upsertAll(entities);
    }

    private List<SupplierDto> readCachedSuppliers(String search) {
        List<SupplierEntity> entities = (search != null && !search.trim().isEmpty())
                ? db.supplierDao().search("%" + search.trim() + "%")
                : db.supplierDao().getAll();
        List<SupplierDto> out = new ArrayList<>();
        for (SupplierEntity e : entities) {
            SupplierDto s = new SupplierDto();
            s.id = e.id;
            s.name = e.name;
            s.contactPerson = e.contactPerson;
            s.phone = e.phone;
            s.email = e.email;
            s.address = e.address;
            s.gstin = e.gstin;
            s.productCount = e.productCount;
            s.purchaseCount = e.purchaseCount;
            s.totalSuppliedAmount = e.totalSuppliedAmount;
            s.outstandingBalance = e.outstandingBalance;
            s.updatedAt = e.updatedAt;
            out.add(s);
        }
        return out;
    }

    private void cacheSettings(ShopSettingsDto s) {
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
    }

    private ShopSettingsDto readCachedSettings() {
        ShopSettingsEntity e = db.shopSettingsDao().get();
        if (e == null) return null;
        ShopSettingsDto s = new ShopSettingsDto();
        s.id = e.id;
        s.shopName = e.shopName;
        s.tagline = e.tagline;
        s.address = e.address;
        s.phone = e.phone;
        s.email = e.email;
        s.gstin = e.gstin;
        s.defaultGstPercent = e.defaultGstPercent;
        s.invoicePrefix = e.invoicePrefix;
        s.currencySymbol = e.currencySymbol;
        s.currencyCode = e.currencyCode;
        s.receiptFooter = e.receiptFooter;
        s.upiId = e.upiId;
        s.paymentQrUrl = e.paymentQrUrl;
        s.printerWidthMm = e.printerWidthMm > 0 ? e.printerWidthMm : 58;
        s.printerName = e.printerName;
        s.lowStockAlertsEnabled = e.lowStockAlertsEnabled;
        return s;
    }
}
