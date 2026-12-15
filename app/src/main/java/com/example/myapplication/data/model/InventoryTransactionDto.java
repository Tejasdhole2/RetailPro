package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;

public class InventoryTransactionDto {
    @SerializedName("id")
    public int id;

    @SerializedName("product_id")
    public int productId;

    @SerializedName("product_name")
    public String productName;

    @SerializedName("barcode")
    public String barcode;

    @SerializedName("user_name")
    public String userName;

    @SerializedName("transaction_type")
    public String transactionType;

    @SerializedName("quantity_change")
    public int quantityChange;

    @SerializedName("previous_stock")
    public int previousStock;

    @SerializedName("new_stock")
    public int newStock;

    @SerializedName("reason")
    public String reason;

    @SerializedName("created_at")
    public String createdAt;
}
