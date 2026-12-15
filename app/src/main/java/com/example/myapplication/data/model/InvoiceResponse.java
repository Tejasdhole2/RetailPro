package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;

public class InvoiceResponse {
    @SerializedName("bill")
    public BillDto bill;

    @SerializedName("shop")
    public ShopSettingsDto shop;
}
