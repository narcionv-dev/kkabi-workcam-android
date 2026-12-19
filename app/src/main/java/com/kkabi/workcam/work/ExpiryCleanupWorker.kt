package com.kkabi.workcam.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.kkabi.workcam.AppGraph

/**
 * WorkManager 일일 정리 작업.
 * 기기 꺼짐·배터리 최적화로 지연될 수 있으므로, 실제 보장은 앱 실행·보관함 진입 시 스캔이 맡는다.
 */
class ExpiryCleanupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val graph = AppGraph.get(applicationContext)
            graph.repository.scanAndPurgeExpired()
            graph.photoStore.purgeRawCache()
            Result.success()
        } catch (t: Throwable) {
            Result.retry()
        }
    }
}
