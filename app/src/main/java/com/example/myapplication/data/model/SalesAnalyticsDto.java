package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class SalesAnalyticsDto {
    @SerializedName("period")
    public String period;

    @SerializedName("bill_count")
    public int billCount;

    @SerializedName("total_revenue")
    public double totalRevenue;

    @SerializedName("total_gst")
    public double totalGst;

    @SerializedName("total_discount")
    public double totalDiscount;

    @SerializedName("series")
    public List<SeriesPoint> series;

    @SerializedName("payment_breakdown")
    public List<PaymentSlice> paymentBreakdown;

    public static class SeriesPoint {
        @SerializedName("label")
        public String label;
        @SerializedName("revenue")
        public double revenue;
        @SerializedName("bill_count")
        public int billCount;
    }

    public static class PaymentSlice {
        @SerializedName("method")
        public String method;
        @SerializedName("amount")
        public double amount;
    }
}
