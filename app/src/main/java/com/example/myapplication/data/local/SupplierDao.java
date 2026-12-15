package com.example.myapplication.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface SupplierDao {
    @Query("SELECT * FROM cached_suppliers ORDER BY name ASC")
    List<SupplierEntity> getAll();

    @Query("SELECT * FROM cached_suppliers WHERE name LIKE :q OR phone LIKE :q ORDER BY name ASC")
    List<SupplierEntity> search(String q);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertAll(List<SupplierEntity> suppliers);

    @Query("DELETE FROM cached_suppliers")
    void clearAll();
}
