package com.example.myapplication.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

@Dao
public interface ShopSettingsDao {
    @Query("SELECT * FROM cached_shop_settings LIMIT 1")
    ShopSettingsEntity get();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(ShopSettingsEntity entity);

    @Query("DELETE FROM cached_shop_settings")
    void clearAll();
}
