package com.example.myapplication.util;

import android.content.Context;
import com.google.firebase.FirebaseApp;
import com.google.firebase.analytics.FirebaseAnalytics;
import com.google.firebase.crashlytics.FirebaseCrashlytics;
import com.google.firebase.messaging.FirebaseMessaging;

/**
 * Safely bridges optional Firebase Analytics, Crashlytics, and FCM topics without crashing
 * local builds that do not yet include app/google-services.json.
 */
public final class FirebaseHelper {
    private FirebaseHelper() {}

    public static boolean isAvailable(Context context) {
        try {
            if (!FirebaseApp.getApps(context.getApplicationContext()).isEmpty()) {
                return true;
            }
            return FirebaseApp.initializeApp(context.getApplicationContext()) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void syncUserContext(Context context, SessionManager session) {
        if (!isAvailable(context) || session == null || !session.isLoggedIn()) {
            return;
        }
        try {
            Context appCtx = context.getApplicationContext();
            int shopId = session.getShopId();
            FirebaseCrashlytics crashlytics = FirebaseCrashlytics.getInstance();
            crashlytics.setUserId(session.getUsername());
            crashlytics.setCustomKey("shop_id", shopId);
            crashlytics.setCustomKey("role", session.getRole());

            FirebaseAnalytics analytics = FirebaseAnalytics.getInstance(appCtx);
            analytics.setUserId(session.getUsername());
            analytics.setUserProperty("shop_id", String.valueOf(shopId));

            if (shopId > 0) {
                FirebaseMessaging.getInstance().subscribeToTopic("shop_" + shopId);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void clearUserContext(Context context, int previousShopId) {
        if (!isAvailable(context)) {
            return;
        }
        try {
            FirebaseCrashlytics.getInstance().setUserId("");
            if (previousShopId > 0) {
                FirebaseMessaging.getInstance().unsubscribeFromTopic("shop_" + previousShopId);
            }
        } catch (Throwable ignored) {
        }
    }
}
