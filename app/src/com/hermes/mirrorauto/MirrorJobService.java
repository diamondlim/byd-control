package com.hermes.mirrorauto;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Watchdog: a periodic job that re-arms the foreground service if Android (or the car's own
 * app-start manager) has killed it. Periodic jobs survive process death and reboots.
 */
public class MirrorJobService extends JobService {
    static final int JOB_ID = 4711;

    static void schedule(Context ctx) {
        JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(ctx, MirrorJobService.class))
            .setPeriodic(15 * 60 * 1000L)
            .setPersisted(true)
            .build();
        js.schedule(job);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        try {
            Intent svc = new Intent(this, MirrorService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc);
            } else {
                startService(svc);
            }
            MirrorApi.file(this, "watchdog re-armed service");
        } catch (Throwable t) {
            MirrorApi.file(this, "watchdog failed: " + MirrorApi.root(t));
        }
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
