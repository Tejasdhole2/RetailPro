package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.io.Serializable;
import java.util.List;

public class CustomerDto implements Serializable {
    @SerializedName("id")
    public int id;

    @SerializedName("name")
    public String name;

    @SerializedName("phone")
    public String phone;

    @SerializedName("email")
    public String email;

    @SerializedName("address")
    public String address;

    @SerializedName("total_purchases")
    public double totalPurchases;

    @SerializedName("outstanding_balance")
    public double outstandingBalance;

    @SerializedName("loyalty_points")
    public int loyaltyPoints;

    @SerializedName("visit_count")
    public int visitCount;

    @SerializedName("updated_at")
    public String updatedAt;

    @SerializedName("invoices")
    public List<BillDto> invoices;

    @SerializedName("warranties")
    public List<WarrantyDto> warranties;

    @Override
    public String toString() {
        return name + (phone != null ? " (" + phone + ")" : "");
    }
}
