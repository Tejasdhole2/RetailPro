package com.example.myapplication.data.local;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "cached_shop_settings")
public class ShopSettingsEntity {
    @PrimaryKey
    public int id;
    public String shopName;
    public String tagline;
    public String address;
    public String phone;
    public String email;
    public String gstin;
    public double defaultGstPercent;
    public String invoicePrefix;
    public String currencySymbol;
    public String currencyCode;
    public String receiptFooter;
    public String upiId;
    public String paymentQrUrl;
    public int printerWidthMm = 58;
    public String printerName;
    public boolean lowStockAlertsEnabled;
}
