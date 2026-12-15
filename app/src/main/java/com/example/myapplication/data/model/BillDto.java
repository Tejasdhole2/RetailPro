package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.io.Serializable;
import java.util.List;

public class BillDto implements Serializable {
    @SerializedName("id")
    public int id;

    @SerializedName("invoice_number")
    public String invoiceNumber;

    @SerializedName("customer_id")
    public Integer customerId;

    @SerializedName("customer_name")
    public String customerName;

    @SerializedName("customer_phone")
    public String customerPhone;

    @SerializedName("cashier_name")
    public String cashierName;

    @SerializedName("subtotal")
    public double subtotal;

    @SerializedName("discount_percent")
    public double discountPercent;

    @SerializedName("discount_amount")
    public double discountAmount;

    @SerializedName("gst_amount")
    public double gstAmount;

    @SerializedName("total_amount")
    public double totalAmount;

    @SerializedName("paid_amount")
    public double paidAmount;

    @SerializedName("outstanding_amount")
    public double outstandingAmount;

    @SerializedName("loyalty_points_earned")
    public int loyaltyPointsEarned;

    @SerializedName("payment_status")
    public String paymentStatus;

    @SerializedName("payment_method")
    public String paymentMethod;

    @SerializedName("payment_reference")
    public String paymentReference;

    @SerializedName("notes")
    public String notes;

    @SerializedName("billed_at")
    public String billedAt;

    @SerializedName("item_count")
    public int itemCount;

    @SerializedName("items")
    public List<BillItemDto> items;
}
