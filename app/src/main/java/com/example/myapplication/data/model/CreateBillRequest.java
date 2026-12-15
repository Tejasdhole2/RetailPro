package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class CreateBillRequest {
    @SerializedName("client_request_id")
    public String clientRequestId;

    @SerializedName("customer_id")
    public Integer customerId;

    @SerializedName("items")
    public List<ItemEntry> items;

    @SerializedName("discount_percent")
    public double discountPercent;

    @SerializedName("discount_amount")
    public double discountAmount;

    @SerializedName("payment_method")
    public String paymentMethod;

    @SerializedName("paid_amount")
    public Double paidAmount;

    @SerializedName("payment_reference")
    public String paymentReference;

    @SerializedName("notes")
    public String notes;

    public static class ItemEntry {
        @SerializedName("product_id")
        public int productId;

        @SerializedName("quantity")
        public int quantity;

        @SerializedName("serial_number")
        public String serialNumber;

        public ItemEntry(int productId, int quantity) {
            this.productId = productId;
            this.quantity = quantity;
        }
    }
}
