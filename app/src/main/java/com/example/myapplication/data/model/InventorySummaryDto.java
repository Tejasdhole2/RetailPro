package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class InventorySummaryDto {
    @SerializedName("summary")
    public Summary summary;

    @SerializedName("items")
    public List<ProductDto> items;

    public static class Summary {
        @SerializedName("total_products")
        public int totalProducts;
        @SerializedName("total_units")
        public int totalUnits;
        @SerializedName("low_stock_count")
        public int lowStockCount;
        @SerializedName("out_of_stock_count")
        public int outOfStockCount;
        @SerializedName("inventory_cost_value")
        public double inventoryCostValue;
    }
}
