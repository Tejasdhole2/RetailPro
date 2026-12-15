package com.example.myapplication.util;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.appcompat.app.AppCompatDelegate;
import com.example.myapplication.data.model.LoginResponse;
import com.example.myapplication.data.model.UserDto;

/**
 * Manages encrypted JWT access/refresh tokens, user session metadata, and local UI preferences.
 * Contains zero user-editable backend URL or database connection configuration.
 */
public class SessionManager {
    private static final String PREF_NAME = "retailpro_prefs";
    private static final String KEY_TOKEN = "jwt_token";
    private static final String KEY_REFRESH_TOKEN = "jwt_refresh_token";
    private static final String KEY_TOKEN_EXPIRES_AT = "jwt_expires_at";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_SHOP_ID = "shop_id";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_FULL_NAME = "full_name";
    private static final String KEY_ROLE = "user_role";
    private static final String KEY_EMAIL = "user_email";
    private static final String KEY_PHONE = "user_phone";
    private static final String KEY_SHOP_NAME = "shop_name";
    private static final String KEY_LANGUAGE = "app_language";
    private static final String KEY_PRINTER_ADDR = "printer_address";
    private static final String KEY_PRINTER_NAME = "printer_name";
    private static final String KEY_PRINTER_WIDTH = "printer_width_mm";
    private static final String KEY_FONT_SCALE = "font_scale";
    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String KEY_LOW_STOCK_NOTIFY = "low_stock_notify";
    private static final String KEY_LAST_SYNC_AT = "last_sync_at_ms";
    private static final String KEY_LAST_USERNAME = "last_username";
    private static final String KEY_LEGACY_BASE_URL = "base_url";

    private final SharedPreferences prefs;

    public SessionManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        if (prefs.contains(KEY_LEGACY_BASE_URL)) {
            prefs.edit().remove(KEY_LEGACY_BASE_URL).apply();
        }
    }

    public void saveLogin(LoginResponse login) {
        if (login == null) return;
        saveLogin(login.getEffectiveAccessToken(), login.refreshToken, login.expiresIn, login.user);
    }

    private void writeTokens(SharedPreferences.Editor editor, String accessToken, String refreshToken, long expiresInSec) {
        String encAccess = SecureTokenStore.encrypt(accessToken);
        if (encAccess != null) {
            editor.putString(KEY_TOKEN, encAccess);
        } else {
            editor.remove(KEY_TOKEN);
        }
        if (refreshToken != null && !refreshToken.trim().isEmpty()) {
            String encRefresh = SecureTokenStore.encrypt(refreshToken);
            if (encRefresh != null) {
                editor.putString(KEY_REFRESH_TOKEN, encRefresh);
            } else {
                editor.remove(KEY_REFRESH_TOKEN);
            }
        }
        long expiresAt = expiresInSec > 0
                ? System.currentTimeMillis() + (expiresInSec * 1000L)
                : System.currentTimeMillis() + (60L * 60L * 1000L);
        editor.putLong(KEY_TOKEN_EXPIRES_AT, expiresAt);
    }

    public void saveLogin(String accessToken, String refreshToken, long expiresInSec, UserDto user) {
        SharedPreferences.Editor editor = prefs.edit();
        writeTokens(editor, accessToken, refreshToken, expiresInSec);

        if (user != null) {
            editor.putInt(KEY_USER_ID, user.id)
                    .putInt(KEY_SHOP_ID, user.shopId > 0 ? user.shopId : 1)
                    .putString(KEY_USERNAME, user.username)
                    .putString(KEY_FULL_NAME, user.fullName)
                    .putString(KEY_ROLE, user.role != null ? user.role : "staff")
                    .putString(KEY_EMAIL, user.email)
                    .putString(KEY_PHONE, user.phone)
                    .putString(KEY_SHOP_NAME, user.shopName != null ? user.shopName : "RetailPro Electricals");
        }
        editor.apply();
    }

    public void updateTokens(String accessToken, String refreshToken, long expiresInSec) {
        SharedPreferences.Editor editor = prefs.edit();
        writeTokens(editor, accessToken, refreshToken, expiresInSec);
        editor.apply();
    }

    public void updateProfileCache(UserDto user) {
        if (user == null) return;
        prefs.edit()
                .putString(KEY_FULL_NAME, user.fullName)
                .putString(KEY_EMAIL, user.email)
                .putString(KEY_PHONE, user.phone)
                .apply();
    }

    public void clearSession() {
        prefs.edit()
                .remove(KEY_TOKEN)
                .remove(KEY_REFRESH_TOKEN)
                .remove(KEY_TOKEN_EXPIRES_AT)
                .remove(KEY_USER_ID)
                .remove(KEY_SHOP_ID)
                .remove(KEY_USERNAME)
                .remove(KEY_FULL_NAME)
                .remove(KEY_ROLE)
                .remove(KEY_EMAIL)
                .remove(KEY_PHONE)
                .remove(KEY_SHOP_NAME)
                .remove(KEY_LAST_SYNC_AT)
                .remove(KEY_LEGACY_BASE_URL)
                .apply();
    }

    public int getShopId() {
        return prefs.getInt(KEY_SHOP_ID, -1);
    }

    public boolean isLoggedIn() {
        String access = getToken();
        String refresh = getRefreshToken();
        return (access != null && !access.trim().isEmpty())
                || (refresh != null && !refresh.trim().isEmpty());
    }

    public boolean isAccessTokenNearExpiry() {
        long expiresAt = prefs.getLong(KEY_TOKEN_EXPIRES_AT, 0L);
        return expiresAt > 0L && System.currentTimeMillis() >= (expiresAt - 60_000L);
    }

    public String getToken() {
        return SecureTokenStore.decrypt(prefs.getString(KEY_TOKEN, null));
    }

    public String getRefreshToken() {
        return SecureTokenStore.decrypt(prefs.getString(KEY_REFRESH_TOKEN, null));
    }

    public String getUsername() {
        return prefs.getString(KEY_USERNAME, "");
    }

    public String getFullName() {
        return prefs.getString(KEY_FULL_NAME, "User");
    }

    public String getRole() {
        return prefs.getString(KEY_ROLE, "staff");
    }

    public boolean isAdmin() {
        return "admin".equalsIgnoreCase(getRole());
    }

    public String getEmail() {
        return prefs.getString(KEY_EMAIL, "");
    }

    public String getPhone() {
        return prefs.getString(KEY_PHONE, "");
    }

    public String getShopName() {
        return prefs.getString(KEY_SHOP_NAME, "RetailPro Electricals");
    }

    public void setShopName(String name) {
        if (name != null && !name.trim().isEmpty()) {
            prefs.edit().putString(KEY_SHOP_NAME, name.trim()).apply();
        }
    }

    public String getLanguageCode() {
        return prefs.getString(KEY_LANGUAGE, "en");
    }

    public void setLanguageCode(String code) {
        prefs.edit().putString(KEY_LANGUAGE, code != null ? code : "en").apply();
    }

    public String getPrinterAddress() {
        return prefs.getString(KEY_PRINTER_ADDR, "");
    }

    public String getPrinterName() {
        return prefs.getString(KEY_PRINTER_NAME, "");
    }

    public void setPrinter(String name, String address) {
        prefs.edit().putString(KEY_PRINTER_NAME, name).putString(KEY_PRINTER_ADDR, address).apply();
    }

    public int getPrinterWidthMm() {
        return prefs.getInt(KEY_PRINTER_WIDTH, 58);
    }

    public void setPrinterWidthMm(int widthMm) {
        prefs.edit().putInt(KEY_PRINTER_WIDTH, widthMm == 80 ? 80 : 58).apply();
    }

    public float getFontScale() {
        return prefs.getFloat(KEY_FONT_SCALE, 1.0f);
    }

    public void setFontScale(float scale) {
        prefs.edit().putFloat(KEY_FONT_SCALE, scale).apply();
    }

    public int getThemeMode() {
        return prefs.getInt(KEY_THEME_MODE, AppCompatDelegate.MODE_NIGHT_NO);
    }

    public void setThemeMode(int mode) {
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply();
        AppCompatDelegate.setDefaultNightMode(mode);
    }

    public boolean isLowStockNotifyEnabled() {
        return prefs.getBoolean(KEY_LOW_STOCK_NOTIFY, true);
    }

    public void setLowStockNotifyEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_LOW_STOCK_NOTIFY, enabled).apply();
    }

    public long getLastSyncAtMillis() {
        return prefs.getLong(KEY_LAST_SYNC_AT, 0L);
    }

    public void setLastSyncAtMillis(long millis) {
        prefs.edit().putLong(KEY_LAST_SYNC_AT, millis).apply();
    }

    public String getLastUsername() {
        return prefs.getString(KEY_LAST_USERNAME, "");
    }

    public void setLastUsername(String username) {
        if (username != null && !username.trim().isEmpty()) {
            prefs.edit().putString(KEY_LAST_USERNAME, username.trim()).apply();
        }
    }
}
