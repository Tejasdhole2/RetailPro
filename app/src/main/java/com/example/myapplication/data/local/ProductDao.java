package com.example.myapplication.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface ProductDao {
    @Query("SELECT * FROM cached_products ORDER BY name ASC")
    List<ProductEntity> getAll();

    @Query("SELECT * FROM cached_products WHERE barcode = :barcode LIMIT 1")
    ProductEntity findByBarcode(String barcode);

    @Query("SELECT * FROM cached_products WHERE name LIKE :q OR barcode LIKE :q ORDER BY name ASC")
    List<ProductEntity> search(String q);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertAll(List<ProductEntity> products);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(ProductEntity product);

    @Query("UPDATE cached_products SET quantity = MAX(0, quantity + :delta) WHERE id = :id")
    void adjustLocalQuantity(int id, int delta);

    @Query("DELETE FROM cached_products WHERE id = :id")
    void deleteById(int id);

    @Query("DELETE FROM cached_products")
    void clearAll();
}
