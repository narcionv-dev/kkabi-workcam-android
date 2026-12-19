package com.kkabi.workcam

import android.app.Application
import com.kkabi.workcam.work.ExpiryWorkScheduler

class WorkCamApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.get(this)
        ExpiryWorkScheduler.schedule(this)
    }
}
