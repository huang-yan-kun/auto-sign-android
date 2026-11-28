package com.yang.autoqs

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * 每天定时：用 AlarmManager 排下一次触发，由 AlarmReceiver 接手执行并再次排下一次。
 * 没有精确闹钟权限时自动降级为非精确模式，仍能触发，只是可能晚几分钟。
 */
object Scheduler {
    private const val REQ = 1001

    private fun pending(ctx: Context): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java)
        return PendingIntent.getBroadcast(
            ctx,
            REQ,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(ctx: Context, hhmm: String) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = nextTriggerTime(hhmm)
        val p = pending(ctx)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
                Log.d(ctx, "无精确闹钟权限，使用非精确模式，约 $hhmm 触发")
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
                Log.d(ctx, "已设定每天 $hhmm 执行")
            }
        } catch (e: Exception) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
                Log.d(ctx, "精确闹钟设置失败，已降级为非精确模式")
            } catch (e2: Exception) {
                Log.d(ctx, "定时设置失败: $e2")
            }
        }
    }

    fun cancel(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(ctx))
    }
}
