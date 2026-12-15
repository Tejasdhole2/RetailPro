package com.example.myapplication.data.local;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "cached_suppliers")
public class SupplierEntity {
    @PrimaryKey
    public int id;
    public String name;
    public String contactPerson;
    public String phone;
    public String email;
    public String address;
    public String gstin;
    public int productCount;
    public int purchaseCount;
    public double totalSuppliedAmount;
    public double outstandingBalance;
    public String updatedAt;
}
