package com.yang.autoqs

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 手机重启后 AlarmManager 里的定时会被清空，这里重新排一次。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val time = ConfigStore.load(ctx).optString("time", "07:40")
        Scheduler.schedule(ctx, time)
        Log.d(ctx, "开机后已恢复定时: $time")
    }
}
