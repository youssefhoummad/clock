package com.yousser.clock

import android.app.Application
import com.yousser.clock.alarm.RingService

class ClockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RingService.createChannels(this)
        // Alarms are not re-armed here: this runs in the process that an alarm itself starts, where
        // a one-time alarm still looks enabled and would be armed again for tomorrow.
    }
}
