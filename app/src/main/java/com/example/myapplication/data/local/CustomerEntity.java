package com.example.myapplication.data.local;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "cached_customers")
public class CustomerEntity {
    @PrimaryKey
    public int id;
    public String name;
    public String phone;
    public String email;
    public String address;
    public double totalPurchases;
    public double outstandingBalance;
    public int loyaltyPoints;
    public int visitCount;
    public String updatedAt;
}
