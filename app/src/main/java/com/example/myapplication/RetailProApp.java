package com.example.myapplication;

import android.app.Application;
import androidx.appcompat.app.AppCompatDelegate;
import com.example.myapplication.data.sync.ConnectionStatusManager;
import com.example.myapplication.data.sync.SyncManager;
import com.example.myapplication.util.SessionManager;

public class RetailProApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        SessionManager session = new SessionManager(this);
        AppCompatDelegate.setDefaultNightMode(session.getThemeMode());
        SyncManager.getInstance().startNetworkMonitoring(this);
        ConnectionStatusManager.getInstance().checkHealthAsync(this);
    }
}
