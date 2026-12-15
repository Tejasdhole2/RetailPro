package com.example.myapplication.data.sync;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import com.example.myapplication.util.SessionManager;

/**
 * WorkManager background worker ensuring pending offline bills and catalog mutations
 * synchronize reliably with exponential backoff even if the app process was stopped offline.
 */
public final class SyncWorker extends Worker {
    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context appCtx = getApplicationContext();
        SessionManager session = new SessionManager(appCtx);
        if (!session.isLoggedIn()) {
            return Result.success();
        }
        SyncManager.SyncSummary summary = SyncManager.getInstance().syncBlocking(appCtx, true);
        if (!summary.reachedServer && summary.remainingPending > 0) {
            return Result.retry();
        }
        if (summary.failedCount > 0 && summary.remainingPending > 0) {
            return Result.retry();
        }
        return Result.success();
    }
}
