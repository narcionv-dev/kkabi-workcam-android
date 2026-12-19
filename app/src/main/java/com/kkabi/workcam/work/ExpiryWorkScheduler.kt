package com.kkabi.workcam.work

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** 하루 한 번 만료 정리(WorkManager). 앱 시작 시 한 번만 등록한다. */
object ExpiryWorkScheduler {
    const val WORK_NAME = "workcam_expiry_cleanup"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<ExpiryCleanupWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
