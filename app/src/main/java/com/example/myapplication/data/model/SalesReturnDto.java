package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;

public class SalesReturnDto {
    @SerializedName("id")
    public int id;

    @SerializedName("return_number")
    public String returnNumber;

    @SerializedName("bill_id")
    public int billId;

    @SerializedName("invoice_number")
    public String invoiceNumber;

    @SerializedName("customer_name")
    public String customerName;

    @SerializedName("product_id")
    public int productId;

    @SerializedName("product_name")
    public String productName;

    @SerializedName("user_name")
    public String userName;

    @SerializedName("quantity")
    public int quantity;

    @SerializedName("refund_amount")
    public double refundAmount;

    @SerializedName("return_type")
    public String returnType;

    @SerializedName("reason")
    public String reason;

    @SerializedName("returned_at")
    public String returnedAt;
}
