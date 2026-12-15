package com.example.myapplication.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface CustomerDao {
    @Query("SELECT * FROM cached_customers ORDER BY name ASC")
    List<CustomerEntity> getAll();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertAll(List<CustomerEntity> customers);

    @Query("DELETE FROM cached_customers")
    void clearAll();
}
