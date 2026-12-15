package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;

public class ProfitAnalyticsDto {
    @SerializedName("bill_count")
    public int billCount;

    @SerializedName("net_sales_excluding_gst")
    public double netSalesExcludingGst;

    @SerializedName("total_cogs")
    public double totalCogs;

    @SerializedName("total_profit")
    public double totalProfit;

    @SerializedName("total_expenses")
    public double totalExpenses;

    @SerializedName("total_returns_refund")
    public double totalReturnsRefund;

    @SerializedName("net_profit_after_expenses")
    public double netProfitAfterExpenses;

    @SerializedName("profit_margin_percent")
    public double profitMarginPercent;
}
