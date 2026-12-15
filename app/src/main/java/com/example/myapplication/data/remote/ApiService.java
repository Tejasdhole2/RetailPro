package com.example.myapplication.data.remote;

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
import java.util.List;
import java.util.Map;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface ApiService {
    @GET("health")
    Call<ApiResponse<Map<String, String>>> health();

    // Auth
    @GET("auth/setup-status")
    Call<ApiResponse<Map<String, Boolean>>> setupStatus();

    @POST("auth/setup-admin")
    Call<ApiResponse<LoginResponse>> setupAdmin(@Body Map<String, Object> body);

    @POST("auth/register-shop")
    Call<ApiResponse<LoginResponse>> registerShop(@Body Map<String, Object> body);

    @POST("auth/forgot-password")
    Call<ApiResponse<Object>> forgotPassword(@Body Map<String, Object> body);

    @POST("auth/login")
    Call<ApiResponse<LoginResponse>> login(@Body LoginRequest request);

    @POST("auth/refresh")
    Call<ApiResponse<LoginResponse>> refreshToken(@Body Map<String, String> body);

    @POST("auth/register")
    Call<ApiResponse<UserDto>> register(@Body Map<String, Object> body);

    @POST("auth/change-password")
    Call<ApiResponse<Object>> changePassword(@Body Map<String, String> body);

    @POST("auth/logout")
    Call<ApiResponse<Object>> logout(@Body Map<String, String> body);

    @GET("auth/me")
    Call<ApiResponse<UserDto>> getProfile();

    @PUT("auth/me")
    Call<ApiResponse<UserDto>> updateProfile(@Body Map<String, Object> body);

    @GET("users")
    Call<ApiResponse<List<UserDto>>> getUsers();

    @PUT("users/{id}")
    Call<ApiResponse<UserDto>> updateUser(@Path("id") int id, @Body Map<String, Object> body);

    // Categories & Products
    @GET("categories")
    Call<ApiResponse<List<CategoryDto>>> getCategories();

    @GET("products")
    Call<ApiResponse<List<ProductDto>>> getProducts(
            @Query("page") int page,
            @Query("per_page") int perPage,
            @Query("search") String search,
            @Query("category_id") Integer categoryId,
            @Query("low_stock") Boolean lowStock,
            @Query("sort_by") String sortBy,
            @Query("stock_status") String stockStatus
    );

    @POST("products")
    Call<ApiResponse<ProductDto>> createProduct(@Body Map<String, Object> body);

    @POST("products/upload-image")
    Call<ApiResponse<Map<String, String>>> uploadProductImage(@Body Map<String, String> body);

    @PUT("products/{id}")
    Call<ApiResponse<ProductDto>> updateProduct(@Path("id") int id, @Body Map<String, Object> body);

    @DELETE("products/{id}")
    Call<ApiResponse<Object>> deleteProduct(@Path("id") int id);

    @GET("products/barcode/{barcode}")
    Call<ApiResponse<ProductDto>> getProductByBarcode(@Path("barcode") String barcode);

    // Billing
    @POST("bills")
    Call<ApiResponse<BillDto>> createBill(@Body CreateBillRequest request);

    @GET("bills")
    Call<ApiResponse<List<BillDto>>> getBills(
            @Query("page") int page,
            @Query("per_page") int perPage,
            @Query("search") String search,
            @Query("start_date") String startDate,
            @Query("end_date") String endDate
    );

    @GET("bills/{id}/invoice")
    Call<ApiResponse<InvoiceResponse>> getInvoice(@Path("id") int id);

    @DELETE("bills/{id}")
    Call<ApiResponse<Object>> deleteBill(@Path("id") int id);

    // Inventory
    @GET("inventory")
    Call<ApiResponse<InventorySummaryDto>> getInventory(
            @Query("page") int page,
            @Query("per_page") int perPage,
            @Query("search") String search,
            @Query("status") String status
    );

    @GET("inventory/transactions")
    Call<ApiResponse<List<InventoryTransactionDto>>> getInventoryTransactions(
            @Query("page") int page,
            @Query("per_page") int perPage
    );

    @POST("inventory/stock-in")
    Call<ApiResponse<Object>> stockIn(@Body Map<String, Object> body);

    @POST("inventory/adjustment")
    Call<ApiResponse<Object>> adjustStock(@Body Map<String, Object> body);

    // Customers
    @GET("customers")
    Call<ApiResponse<List<CustomerDto>>> getCustomers(
            @Query("page") int page,
            @Query("per_page") int perPage,
            @Query("search") String search
    );

    @GET("customers/{id}")
    Call<ApiResponse<CustomerDto>> getCustomer(@Path("id") int id);

    @POST("customers")
    Call<ApiResponse<CustomerDto>> createCustomer(@Body Map<String, Object> body);

    @PUT("customers/{id}")
    Call<ApiResponse<CustomerDto>> updateCustomer(@Path("id") int id, @Body Map<String, Object> body);

    @DELETE("customers/{id}")
    Call<ApiResponse<Object>> deleteCustomer(@Path("id") int id);

    @POST("customers/{id}/settle")
    Call<ApiResponse<CustomerDto>> settleCustomer(@Path("id") int id, @Body Map<String, Object> body);

    // Suppliers
    @GET("suppliers")
    Call<ApiResponse<List<SupplierDto>>> getSuppliers(@Query("search") String search);

    @GET("suppliers/{id}")
    Call<ApiResponse<SupplierDto>> getSupplier(@Path("id") int id);

    @POST("suppliers")
    Call<ApiResponse<SupplierDto>> createSupplier(@Body Map<String, Object> body);

    @PUT("suppliers/{id}")
    Call<ApiResponse<SupplierDto>> updateSupplier(@Path("id") int id, @Body Map<String, Object> body);

    @DELETE("suppliers/{id}")
    Call<ApiResponse<Object>> deleteSupplier(@Path("id") int id);

    @POST("suppliers/{id}/settle")
    Call<ApiResponse<SupplierDto>> settleSupplier(@Path("id") int id, @Body Map<String, Object> body);

    // Analytics & Reports
    @GET("analytics/dashboard")
    Call<ApiResponse<DashboardDto>> getDashboard();

    @GET("analytics/sales")
    Call<ApiResponse<SalesAnalyticsDto>> getSalesAnalytics(
            @Query("period") String period,
            @Query("start_date") String startDate,
            @Query("end_date") String endDate
    );

    @GET("analytics/products")
    Call<ApiResponse<ProductAnalyticsDto>> getProductAnalytics(
            @Query("start_date") String startDate,
            @Query("end_date") String endDate
    );

    @GET("analytics/profit")
    Call<ApiResponse<ProfitAnalyticsDto>> getProfitAnalytics(
            @Query("start_date") String startDate,
            @Query("end_date") String endDate
    );

    @GET("reports/summary")
    Call<ApiResponse<Map<String, Object>>> getReportSummary(
            @Query("start_date") String startDate,
            @Query("end_date") String endDate
    );

    @GET("analytics/export")
    Call<ResponseBody> exportReport(
            @Query("format") String format,
            @Query("start_date") String startDate,
            @Query("end_date") String endDate
    );

    // Settings
    @GET("settings")
    Call<ApiResponse<ShopSettingsDto>> getSettings();

    @PUT("settings")
    Call<ApiResponse<ShopSettingsDto>> updateSettings(@Body Map<String, Object> body);

    @POST("settings/upload-qr")
    Call<ApiResponse<Map<String, String>>> uploadPaymentQr(@Body Map<String, String> body);

    @GET("settings/backup")
    Call<ApiResponse<Map<String, Object>>> backupData();

    @POST("settings/restore")
    Call<ApiResponse<Map<String, Object>>> restoreData(@Body Map<String, Object> payload);

    @GET("settings/audit-logs")
    Call<ApiResponse<List<AuditLogDto>>> getAuditLogs();

    // Warranties
    @GET("warranties")
    Call<ApiResponse<List<WarrantyDto>>> getWarranties(
            @Query("search") String search,
            @Query("status") String status
    );

    @PUT("warranties/{id}")
    Call<ApiResponse<WarrantyDto>> updateWarranty(@Path("id") int id, @Body Map<String, Object> body);

    // Expenses
    @GET("expenses")
    Call<ApiResponse<Map<String, Object>>> getExpenses(
            @Query("start_date") String startDate,
            @Query("end_date") String endDate
    );

    @POST("expenses")
    Call<ApiResponse<ExpenseDto>> createExpense(@Body Map<String, Object> body);

    @DELETE("expenses/{id}")
    Call<ApiResponse<Object>> deleteExpense(@Path("id") int id);

    // Sales Returns & Replacements
    @GET("returns")
    Call<ApiResponse<List<SalesReturnDto>>> getReturns();

    @POST("returns")
    Call<ApiResponse<SalesReturnDto>> createReturn(@Body Map<String, Object> body);
}
