package com.example.myapplication.data.local;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "pending_bills")
public class PendingBillEntity {
    @PrimaryKey(autoGenerate = true)
    public int id;
    public String clientRequestId;
    public String requestJson;
    public String summaryText;
    public String customerName;
    public double totalAmount;
    public long createdAtMillis;
    public String syncStatus; // PENDING, SYNCING, FAILED
    public int retryCount;
    public String lastError;
}
