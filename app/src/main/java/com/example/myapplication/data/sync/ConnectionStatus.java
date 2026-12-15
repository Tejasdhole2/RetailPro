package com.example.myapplication.data.sync;

public class ConnectionStatus {
    public enum State {
        CONNECTED,
        SYNCHRONIZING,
        OFFLINE,
        CONNECTION_ERROR
    }

    public final State state;
    public final int pendingCount;
    public final long lastSyncMillis;
    public final String detailMessage;
    public final boolean isChecking;

    public ConnectionStatus(State state, int pendingCount, long lastSyncMillis, String detailMessage) {
        this(state, pendingCount, lastSyncMillis, detailMessage, false);
    }

    public ConnectionStatus(State state, int pendingCount, long lastSyncMillis, String detailMessage, boolean isChecking) {
        this.state = state;
        this.pendingCount = Math.max(0, pendingCount);
        this.lastSyncMillis = lastSyncMillis;
        this.detailMessage = detailMessage;
        this.isChecking = isChecking;
    }

    public String getHeadline() {
        if (isChecking) {
            return "Checking connection...";
        }
        switch (state) {
            case CONNECTED:
                return pendingCount > 0
                        ? "Connected • " + pendingCount + " pending record(s)"
                        : "Connected";
            case SYNCHRONIZING:
                return "Synchronizing...";
            case OFFLINE:
                return pendingCount > 0
                        ? "Offline • " + pendingCount + " queued locally"
                        : "Offline";
            case CONNECTION_ERROR:
            default:
                return detailMessage != null && !detailMessage.isEmpty()
                        ? "Connection Error • " + detailMessage
                        : "Connection Error";
        }
    }
}
