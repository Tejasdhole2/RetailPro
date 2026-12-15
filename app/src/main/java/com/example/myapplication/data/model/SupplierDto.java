package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.io.Serializable;
import java.util.List;

public class SupplierDto implements Serializable {
    @SerializedName("id")
    public int id;

    @SerializedName("name")
    public String name;

    @SerializedName("contact_person")
    public String contactPerson;

    @SerializedName("phone")
    public String phone;

    @SerializedName("email")
    public String email;

    @SerializedName("address")
    public String address;

    @SerializedName("gstin")
    public String gstin;

    @SerializedName("outstanding_balance")
    public double outstandingBalance;

    @SerializedName("purchase_count")
    public int purchaseCount;

    @SerializedName("total_supplied_amount")
    public double totalSuppliedAmount;

    @SerializedName("product_count")
    public int productCount;

    @SerializedName("updated_at")
    public String updatedAt;

    @SerializedName("purchases")
    public List<PurchaseSummary> purchases;

    @SerializedName("products")
    public List<ProductDto> products;

    public static class PurchaseSummary implements Serializable {
        @SerializedName("id")
        public int id;
        @SerializedName("purchase_number")
        public String purchaseNumber;
        @SerializedName("total_amount")
        public double totalAmount;
        @SerializedName("notes")
        public String notes;
        @SerializedName("purchase_date")
        public String purchaseDate;
    }

    @Override
    public String toString() {
        return name != null ? name : "";
    }
}
