package com.example.myapplication.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import com.example.myapplication.MainActivity;
import com.example.myapplication.data.sync.ConnectionStatusManager;
import com.example.myapplication.data.sync.SyncManager;
import com.example.myapplication.databinding.ActivitySplashBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.SessionManager;

public class SplashActivity extends BaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivitySplashBinding binding = ActivitySplashBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        SessionManager session = new SessionManager(this);
        ConnectionStatusManager.getInstance().checkHealthAsync(this);
        if (session.isLoggedIn()) {
            SyncManager.getInstance().syncAsync(this, false);
        }

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Class<?> target = session.isLoggedIn() ? MainActivity.class : LoginActivity.class;
            startActivity(new Intent(this, target));
            finish();
        }, 350);
    }
}
