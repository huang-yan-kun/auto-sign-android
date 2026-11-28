package com.yang.autoqs

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * 无障碍服务本体。它常驻后台，真正的执行逻辑在 Engine 里。
 * 之所以要把执行逻辑放在这里，是因为只有无障碍服务能拿到界面节点并派发点击手势。
 */
class SignService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: SignService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(this, "无障碍服务已连接")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 本应用不需要监听事件，只作为执行器使用
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        Log.d(this, "无障碍服务已断开")
        return super.onUnbind(intent)
    }
}
