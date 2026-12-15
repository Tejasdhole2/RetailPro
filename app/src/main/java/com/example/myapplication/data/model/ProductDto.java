package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.io.Serializable;

public class ProductDto implements Serializable {
    @SerializedName("id")
    public int id;

    @SerializedName("sku")
    public String sku;

    @SerializedName("barcode")
    public String barcode;

    @SerializedName("name")
    public String name;

    @SerializedName("brand")
    public String brand;

    @SerializedName("model_number")
    public String modelNumber;

    @SerializedName("product_type")
    public String productType;

    @SerializedName("description")
    public String description;

    @SerializedName("voltage")
    public String voltage;

    @SerializedName("wattage")
    public String wattage;

    @SerializedName("warranty_months")
    public int warrantyMonths;

    @SerializedName("serial_number")
    public String serialNumber;

    @SerializedName("category_id")
    public Integer categoryId;

    @SerializedName("category_name")
    public String categoryName;

    @SerializedName("supplier_id")
    public Integer supplierId;

    @SerializedName("supplier_name")
    public String supplierName;

    @SerializedName("purchase_price")
    public double purchasePrice;

    @SerializedName("selling_price")
    public double sellingPrice;

    @SerializedName("gst_percent")
    public double gstPercent;

    @SerializedName("quantity")
    public int quantity;

    @SerializedName("low_stock_threshold")
    public int lowStockThreshold;

    @SerializedName("unit")
    public String unit;

    @SerializedName("image_url")
    public String imageUrl;

    @SerializedName("stock_status")
    public String stockStatus;

    @SerializedName("updated_at")
    public String updatedAt;
}
