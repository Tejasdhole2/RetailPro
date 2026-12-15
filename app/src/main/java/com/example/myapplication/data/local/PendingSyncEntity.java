package com.example.myapplication.data.local;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "pending_sync_queue")
public class PendingSyncEntity {
    @PrimaryKey(autoGenerate = true)
    public int id;
    public String clientRequestId;
    public String entityType; // PRODUCT, CUSTOMER, SUPPLIER
    public String operationType; // CREATE, UPDATE
    public int targetEntityId; // >0 for UPDATE
    public String expectedUpdatedAt; // Optimistic concurrency timestamp for conflict detection
    public String payloadJson;
    public String summaryText;
    public String syncStatus; // PENDING, SYNCING, FAILED, CONFLICT
    public int retryCount;
    public String lastError;
    public long createdAtMillis;
    public long updatedAtMillis;
}
