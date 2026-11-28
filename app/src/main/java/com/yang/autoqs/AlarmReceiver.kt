package com.yang.autoqs

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 定时到点后触发。此时无障碍服务通常已经常驻，直接交给它执行即可，
 * 不需要再从后台启动前台服务，从而避开 Android 12 的后台启动限制。
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent?) {
        Log.d(ctx, "定时任务触发")
        val svc = SignService.instance
        if (svc == null) {
            Log.d(ctx, "无障碍服务未开启，本次跳过")
        } else {
            Thread {
                Engine(ctx.applicationContext, svc).runAll("")
            }.start()
        }

        // 排下一次，形成每天循环
        val time = ConfigStore.load(ctx).optString("time", "07:40")
        Scheduler.schedule(ctx, time)
    }
}
