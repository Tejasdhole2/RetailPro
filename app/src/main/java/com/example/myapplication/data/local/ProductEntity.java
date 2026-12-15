package com.example.myapplication.data.local;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "cached_products")
public class ProductEntity {
    @PrimaryKey
    public int id;
    public String sku;
    public String barcode;
    public String name;
    public String brand;
    public String modelNumber;
    public String productType;
    public String description;
    public String voltage;
    public String wattage;
    public int warrantyMonths;
    public String serialNumber;
    public Integer categoryId;
    public String categoryName;
    public Integer supplierId;
    public String supplierName;
    public double purchasePrice;
    public double sellingPrice;
    public double gstPercent;
    public int quantity;
    public int lowStockThreshold;
    public String unit;
    public String imageUrl;
    public String stockStatus;
    public String updatedAt;
}
