package io.github.sprazuto.homeglance;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * The periodic fetch: every six hours while the TV is on a network, so the panel's copies stay fresh even on
 * days Home never asks for them. Between jobs nothing runs and nothing holds the CPU.
 */
public final class RefreshJob extends JobService {
    private static final int ID = 1;
    private static final long PERIOD_MS = 6 * 3_600_000L;

    public static void schedule(Context ctx) {
        JobScheduler scheduler = ctx.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        if (scheduler.getPendingJob(ID) != null) return;
        scheduler.schedule(new JobInfo.Builder(ID, new ComponentName(ctx, RefreshJob.class))
                .setPeriodic(PERIOD_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Background.refresh(this);
        jobFinished(params, false);
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
