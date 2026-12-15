package com.example.myapplication.data.local;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(
        entities = {
                ProductEntity.class,
                CustomerEntity.class,
                SupplierEntity.class,
                ShopSettingsEntity.class,
                PendingBillEntity.class,
                PendingSyncEntity.class
        },
        version = 6,
        exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {
    private static volatile AppDatabase INSTANCE;

    public static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            // Preserve queued offline bills and cached tables cleanly across schema v5 -> v6.
        }
    };

    public abstract ProductDao productDao();
    public abstract CustomerDao customerDao();
    public abstract SupplierDao supplierDao();
    public abstract ShopSettingsDao shopSettingsDao();
    public abstract PendingBillDao pendingBillDao();
    public abstract PendingSyncDao pendingSyncDao();

    public void clearCachedMasterData() {
        runInTransaction(() -> {
            productDao().clearAll();
            customerDao().clearAll();
            supplierDao().clearAll();
            shopSettingsDao().clearAll();
        });
    }

    public void clearAllShopData() {
        runInTransaction(() -> {
            productDao().clearAll();
            customerDao().clearAll();
            supplierDao().clearAll();
            shopSettingsDao().clearAll();
            pendingBillDao().clearAll();
            pendingSyncDao().clearAll();
        });
    }

    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            "retailpro_cache.db"
                    )
                            .addMigrations(MIGRATION_5_6)
                            .fallbackToDestructiveMigrationOnDowngrade()
                            .build();
                }
            }
        }
        return INSTANCE;
    }
}
