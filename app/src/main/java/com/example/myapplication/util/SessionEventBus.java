package com.example.myapplication.util;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

/**
 * Process-wide event bus for session expiration notifications.
 */
public final class SessionEventBus {
    private static final MutableLiveData<String> SESSION_EXPIRED_EVENT = new MutableLiveData<>();

    private SessionEventBus() {}

    public static LiveData<String> getSessionExpiredEvent() {
        return SESSION_EXPIRED_EVENT;
    }

    public static void notifySessionExpired(String message) {
        SESSION_EXPIRED_EVENT.postValue(message != null ? message : "Session expired. Please sign in again.");
    }

    public static void clearEvent() {
        SESSION_EXPIRED_EVENT.postValue(null);
    }
}
