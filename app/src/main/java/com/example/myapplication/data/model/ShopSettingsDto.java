package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;

public class ShopSettingsDto {
    @SerializedName("id")
    public int id;

    @SerializedName("shop_name")
    public String shopName;

    @SerializedName("tagline")
    public String tagline;

    @SerializedName("address")
    public String address;

    @SerializedName("phone")
    public String phone;

    @SerializedName("email")
    public String email;

    @SerializedName("gstin")
    public String gstin;

    @SerializedName("default_gst_percent")
    public double defaultGstPercent;

    @SerializedName("invoice_prefix")
    public String invoicePrefix;

    @SerializedName("currency_symbol")
    public String currencySymbol;

    @SerializedName("currency_code")
    public String currencyCode;

    @SerializedName("receipt_footer")
    public String receiptFooter;

    @SerializedName("upi_id")
    public String upiId;

    @SerializedName("payment_qr_url")
    public String paymentQrUrl;

    @SerializedName("logo_base64")
    public String logoBase64;

    @SerializedName("printer_width_mm")
    public int printerWidthMm = 58;

    @SerializedName("printer_name")
    public String printerName;

    @SerializedName("low_stock_alerts_enabled")
    public boolean lowStockAlertsEnabled;
}
