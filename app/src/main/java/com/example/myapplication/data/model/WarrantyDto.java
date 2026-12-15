package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;

public class WarrantyDto {
    @SerializedName("id")
    public int id;

    @SerializedName("bill_id")
    public Integer billId;

    @SerializedName("invoice_number")
    public String invoiceNumber;

    @SerializedName("product_id")
    public int productId;

    @SerializedName("product_name")
    public String productName;

    @SerializedName("customer_id")
    public Integer customerId;

    @SerializedName("customer_name")
    public String customerName;

    @SerializedName("customer_phone")
    public String customerPhone;

    @SerializedName("serial_number")
    public String serialNumber;

    @SerializedName("warranty_months")
    public int warrantyMonths;

    @SerializedName("purchase_date")
    public String purchaseDate;

    @SerializedName("expiry_date")
    public String expiryDate;

    @SerializedName("days_remaining")
    public int daysRemaining;

    @SerializedName("expiring_soon")
    public boolean expiringSoon;

    @SerializedName("status")
    public String status;

    @SerializedName("notes")
    public String notes;
}
