package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class DashboardDto {
    @SerializedName("shop_name")
    public String shopName;

    @SerializedName("today_sales")
    public double todaySales;

    @SerializedName("today_profit")
    public double todayProfit;

    @SerializedName("today_expenses")
    public double todayExpenses;

    @SerializedName("today_bills_count")
    public int todayBillsCount;

    @SerializedName("total_revenue")
    public double totalRevenue;

    @SerializedName("total_profit")
    public double totalProfit;

    @SerializedName("total_bills_count")
    public int totalBillsCount;

    @SerializedName("outstanding_payments")
    public double outstandingPayments;

    @SerializedName("expiring_warranties_count")
    public int expiringWarrantiesCount;

    @SerializedName("total_products")
    public int totalProducts;

    @SerializedName("available_stock")
    public int availableStock;

    @SerializedName("low_stock_count")
    public int lowStockCount;

    @SerializedName("out_of_stock_count")
    public int outOfStockCount;

    @SerializedName("low_stock_alerts")
    public List<ProductDto> lowStockAlerts;

    @SerializedName("best_selling_products")
    public List<BestSeller> bestSellingProducts;

    @SerializedName("recent_transactions")
    public List<BillDto> recentTransactions;

    @SerializedName("weekly_series")
    public List<SalesAnalyticsDto.SeriesPoint> weeklySeries;

    @SerializedName("monthly_series")
    public List<SalesAnalyticsDto.SeriesPoint> monthlySeries;

    public static class BestSeller {
        @SerializedName("product_id")
        public int productId;
        @SerializedName("product_name")
        public String productName;
        @SerializedName("units_sold")
        public int unitsSold;
        @SerializedName("revenue")
        public double revenue;
    }
}
