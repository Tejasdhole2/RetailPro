package com.example.myapplication.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface PendingSyncDao {
    @Query("SELECT * FROM pending_sync_queue ORDER BY createdAtMillis ASC")
    List<PendingSyncEntity> getAll();

    @Query("SELECT * FROM pending_sync_queue WHERE syncStatus = 'PENDING' ORDER BY createdAtMillis ASC")
    List<PendingSyncEntity> getPendingOnly();

    @Query("SELECT COUNT(*) FROM pending_sync_queue")
    int countAll();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(PendingSyncEntity item);

    @Query("UPDATE pending_sync_queue SET syncStatus = :status, retryCount = :retryCount, lastError = :error, updatedAtMillis = :updatedAt WHERE id = :id")
    void updateStatus(int id, String status, int retryCount, String error, long updatedAt);

    @Query("DELETE FROM pending_sync_queue WHERE id = :id")
    void deleteById(int id);

    @Query("DELETE FROM pending_sync_queue")
    void clearAll();
}
