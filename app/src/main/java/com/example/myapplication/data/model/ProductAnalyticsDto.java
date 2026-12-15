package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class ProductAnalyticsDto {
    @SerializedName("best_selling")
    public List<ProductStat> bestSelling;

    @SerializedName("slow_moving")
    public List<ProductStat> slowMoving;

    @SerializedName("inventory_valuation")
    public InventoryValuation inventoryValuation;

    public static class ProductStat {
        @SerializedName("product_id")
        public int productId;
        @SerializedName("name")
        public String name;
        @SerializedName("barcode")
        public String barcode;
        @SerializedName("stock")
        public int stock;
        @SerializedName("units_sold")
        public int unitsSold;
        @SerializedName("revenue")
        public double revenue;
    }

    public static class InventoryValuation {
        @SerializedName("total_products")
        public int totalProducts;
        @SerializedName("total_units")
        public int totalUnits;
        @SerializedName("total_cost_value")
        public double totalCostValue;
        @SerializedName("total_retail_value")
        public double totalRetailValue;
        @SerializedName("potential_profit")
        public double potentialProfit;
    }
}
