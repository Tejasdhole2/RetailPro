package com.example.myapplication.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import com.example.myapplication.ui.auth.LoginActivity;
import com.example.myapplication.ui.auth.RegisterShopActivity;
import com.example.myapplication.ui.auth.SplashActivity;
import com.example.myapplication.util.SessionEventBus;
import com.example.myapplication.util.SessionManager;
import java.util.Locale;

public abstract class BaseActivity extends AppCompatActivity {
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!(this instanceof LoginActivity)
                && !(this instanceof SplashActivity)
                && !(this instanceof RegisterShopActivity)) {
            SessionEventBus.getSessionExpiredEvent().observe(this, message -> {
                if (message != null && !message.isEmpty() && !isFinishing()) {
                    SessionEventBus.clearEvent();
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                    Intent intent = new Intent(this, LoginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                }
            });
        }
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        SessionManager session = new SessionManager(newBase);
        Configuration config = new Configuration(newBase.getResources().getConfiguration());
        float scale = session.getFontScale();
        if (Math.abs(scale - 1.0f) > 0.01f) {
            config.fontScale = scale;
        }
        String lang = session.getLanguageCode();
        if (lang != null && !lang.isEmpty()) {
            Locale locale = new Locale(lang);
            Locale.setDefault(locale);
            config.setLocale(locale);
        }
        super.attachBaseContext(newBase.createConfigurationContext(config));
    }
}
