package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.io.Serializable;

public class BillItemDto implements Serializable {
    @SerializedName("id")
    public int id;

    @SerializedName("product_id")
    public int productId;

    @SerializedName("product_name")
    public String productName;

    @SerializedName("barcode")
    public String barcode;

    @SerializedName("serial_number")
    public String serialNumber;

    @SerializedName("warranty_months")
    public int warrantyMonths;

    @SerializedName("quantity")
    public int quantity;

    @SerializedName("unit_price")
    public double unitPrice;

    @SerializedName("gst_percent")
    public double gstPercent;

    @SerializedName("gst_amount")
    public double gstAmount;

    @SerializedName("discount_amount")
    public double discountAmount;

    @SerializedName("line_total")
    public double lineTotal;
}
