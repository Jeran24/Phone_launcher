package com.eagleport.launcher;

import android.app.job.*;
import android.content.*;

/** Inexact network-constrained checks; Android chooses when background work can run. */
public final class UpdateJob extends JobService {

  private Thread task;

  static void schedule(Context c) {
    JobScheduler jobs = (JobScheduler) c.getSystemService(
      JOB_SCHEDULER_SERVICE
    );
    if (jobs == null) return;
    if (!new Prefs(c).bool("auto_updates", false)) {
      jobs.cancel(20101);
      return;
    }
    jobs.schedule(
      new JobInfo.Builder(20101, new ComponentName(c, UpdateJob.class))
        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        .setPeriodic(12 * 60 * 60 * 1000L)
        .setRequiresBatteryNotLow(true)
        .build()
    );
  }

  @Override
  public boolean onStartJob(JobParameters params) {
    task = new Thread(() -> {
      try {
        Prefs p = new Prefs(this);
        if (p.bool("auto_updates", false)) {
          String result = UpdateRepository.check(this);
          p.put("update_result", result);
          p.put("update_checked", Long.toString(System.currentTimeMillis()));
        }
      } catch (Exception ignored) {
      } finally {
        jobFinished(params, false);
      }
    }, "EaglePort-update");
    task.start();
    return true;
  }

  @Override
  public boolean onStopJob(JobParameters params) {
    if (task != null) task.interrupt();
    return true;
  }
}
