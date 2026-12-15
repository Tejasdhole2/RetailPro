package com.example.myapplication.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface PendingBillDao {
    @Query("SELECT * FROM pending_bills ORDER BY createdAtMillis ASC")
    List<PendingBillEntity> getAll();

    @Query("SELECT * FROM pending_bills WHERE syncStatus = 'PENDING' ORDER BY createdAtMillis ASC")
    List<PendingBillEntity> getPendingOnly();

    @Query("SELECT * FROM pending_bills WHERE clientRequestId = :reqId LIMIT 1")
    PendingBillEntity findByClientRequestId(String reqId);

    @Query("SELECT COUNT(*) FROM pending_bills")
    int countAll();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(PendingBillEntity item);

    @Query("UPDATE pending_bills SET syncStatus = :status, retryCount = :retryCount, lastError = :error WHERE id = :id")
    void updateStatus(int id, String status, int retryCount, String error);

    @Query("DELETE FROM pending_bills WHERE id = :id")
    void deleteById(int id);

    @Query("DELETE FROM pending_bills")
    void clearAll();
}
