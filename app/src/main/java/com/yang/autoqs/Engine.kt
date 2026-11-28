package com.yang.autoqs

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

/**
 * 任务执行器：按配置的步骤序列，去找界面上的文字并点击。
 *
 * 设计取舍：
 * 1. 只按文字/描述定位，不用绝对坐标，换机型、换分辨率都不受影响。
 * 2. 每一步都有超时，超时即失败，不会在界面上乱点。
 * 3. 点击优先走无障碍的 ACTION_CLICK，点不动才退回手势点击坐标。
 */
class Engine(
    private val app: Context,
    private val svc: AccessibilityService
) {

    companion object {
        @Volatile
        var running = false

        @Volatile
        private var stopped = false

        fun stop() {
            stopped = true
        }
    }

    fun runAll(only: String) {
        if (running) {
            Log.d(app, "已有任务在执行")
            return
        }
        running = true
        stopped = false
        try {
            val cfg = ConfigStore.load(app)
            val all = Tasks.fromConfig(cfg)
            val todo = if (only.isNotEmpty()) all.filter { it.name == only } else all.filter { it.enabled }

            Log.d(app, "===== 开始，共 ${todo.size} 个任务 =====")
            if (todo.isEmpty()) {
                Log.d(app, "没有可执行的任务")
                return
            }

            wakeScreen()

            var okCount = 0
            val fails = ArrayList<String>()
            for (t in todo) {
                if (stopped) {
                    Log.d(app, "已手动停止")
                    break
                }
                if (runTask(t)) okCount++ else fails.add(t.name)
                Thread.sleep(1500)
            }

            val tail = if (fails.isEmpty()) "" else "，失败: " + fails.joinToString("、")
            Log.d(app, "===== 结束，成功 $okCount 个$tail =====")
        } catch (e: Exception) {
            Log.d(app, "执行异常: $e")
        } finally {
            running = false
        }
    }

    private fun runTask(task: Task): Boolean {
        Log.d(app, "---- [${task.name}] 开始 ----")
        val t0 = System.currentTimeMillis()
        for (s in task.steps) {
            if (stopped) return false
            val passed = try {
                runStep(task, s)
            } catch (e: Exception) {
                Log.d(app, "步骤异常(${s.a}): $e")
                false
            }
            if (!passed) {
                if (!s.required) {
                    Log.d(app, "跳过非必需步骤(${s.a} ${s.texts})")
                    continue
                }
                Log.d(app, "失败于步骤(${s.a} ${s.texts})")
                Log.d(app, "---- [${task.name}] 失败，用时 ${(System.currentTimeMillis() - t0) / 1000}s ----")
                safeHome()
                return false
            }
        }
        Log.d(app, "---- [${task.name}] 完成，用时 ${(System.currentTimeMillis() - t0) / 1000}s ----")
        return true
    }

    private fun runStep(task: Task, s: Step): Boolean {
        return when (s.a) {
            "launch" -> launch(task.pkg)
            "wait" -> {
                Thread.sleep(if (s.ms > 0) s.ms else 1000)
                true
            }
            "back" -> {
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                Thread.sleep(if (s.after > 0) s.after else 1200)
                true
            }
            "home" -> {
                safeHome()
                true
            }
            "dismiss" -> {
                dismiss(s.texts)
                true
            }
            "tap" -> tapAny(s.texts, s.timeout, s.after)
            "assert" -> assertAny(s.texts, s.timeout)
            else -> {
                Log.d(app, "未知动作: ${s.a}")
                false
            }
        }
    }

    private fun wakeScreen() {
        try {
            val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            @Suppress("DEPRECATION")
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "AutoSign:wake"
            )
            wl.acquire(20_000)
        } catch (e: Exception) {
            Log.d(app, "唤醒屏幕失败: $e")
        }
    }

    private fun safeHome() {
        try {
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            Thread.sleep(800)
        } catch (e: Exception) {
            // 忽略
        }
    }

    private fun launch(pkg: String): Boolean {
        if (pkg.isEmpty()) {
            Log.d(app, "任务缺少包名")
            return false
        }
        val intent = app.packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            Log.d(app, "未安装或无法启动: $pkg")
            return false
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            app.startActivity(intent)
        } catch (e: Exception) {
            Log.d(app, "启动失败: $e")
            return false
        }

        val deadline = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < deadline) {
            if (currentPkg() == pkg) {
                Thread.sleep(2500)
                return true
            }
            Thread.sleep(500)
        }
        Log.d(app, "等待进入前台超时: $pkg")
        return false
    }

    private fun currentPkg(): String? = try {
        svc.rootInActiveWindow?.packageName?.toString()
    } catch (e: Exception) {
        null
    }

    /**
     * 在超时时间内轮询一组文字，返回命中的节点与命中的文字
     */
    private fun findAny(texts: List<String>, timeout: Long): Pair<AccessibilityNodeInfo, String>? {
        if (texts.isEmpty()) return null
        val deadline = System.currentTimeMillis() + timeout
        while (System.currentTimeMillis() < deadline) {
            val root = try {
                svc.rootInActiveWindow
            } catch (e: Exception) {
                null
            }
            if (root != null) {
                val nodes = collect(root)
                for (t in texts) {
                    nodes.firstOrNull { labelOf(it) == t }?.let { return it to t }
                }
                for (t in texts) {
                    nodes.firstOrNull { labelOf(it).contains(t) }?.let { return it to t }
                }
            }
            Thread.sleep(250)
        }
        return null
    }

    private fun labelOf(n: AccessibilityNodeInfo): String {
        val text = n.text?.toString() ?: ""
        if (text.isNotEmpty()) return text
        return n.contentDescription?.toString() ?: ""
    }

    private fun collect(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var guard = 0
        while (queue.isNotEmpty() && guard < 600) {
            guard++
            val n = queue.removeFirst()
            out.add(n)
            val count = n.childCount
            for (i in 0 until count) {
                val c = try {
                    n.getChild(i)
                } catch (e: Exception) {
                    null
                }
                if (c != null) queue.add(c)
            }
        }
        return out
    }

    private fun tapAny(texts: List<String>, timeout: Long, after: Long): Boolean {
        val hit = findAny(texts, timeout)
        if (hit == null) {
            Log.d(app, "未找到: ${texts.joinToString(" / ")}")
            return false
        }
        val ok = tapNode(hit.first)
        Log.d(app, "点击「${hit.second}」${if (ok) "成功" else "失败"}")
        Thread.sleep(if (after > 0) after else 1500)
        return ok
    }

    private fun assertAny(texts: List<String>, timeout: Long): Boolean {
        val hit = findAny(texts, timeout)
        return if (hit != null) {
            Log.d(app, "校验通过，出现「${hit.second}」")
            true
        } else {
            Log.d(app, "校验未通过: ${texts.joinToString(" / ")}")
            false
        }
    }

    private fun dismiss(texts: List<String>) {
        val list = if (texts.isEmpty()) listOf("跳过", "关闭", "我知道了") else texts
        for (t in list) {
            val root: AccessibilityNodeInfo? = try {
                svc.rootInActiveWindow
            } catch (e: Exception) {
                null
            }
            if (root == null) return
            val nodes = collect(root)
            val node = nodes.firstOrNull { labelOf(it) == t }
                ?: nodes.firstOrNull { labelOf(it).contains(t) }
            if (node != null) {
                tapNode(node)
                Log.d(app, "关闭弹层「$t」")
                Thread.sleep(800)
                return
            }
        }
    }

    private fun tapNode(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        var i = 0
        while (n != null && i < 6) {
            if (n.isClickable) {
                if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                break
            }
            n = n.parent
            i++
        }
        val r = Rect()
        node.getBoundsInScreen(r)
        if (r.width() <= 0 || r.height() <= 0) return false
        return tap(r.centerX(), r.centerY())
    }

    private fun tap(x: Int, y: Int): Boolean {
        return try {
            val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
                .build()
            svc.dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            Log.d(app, "手势点击失败: $e")
            false
        }
    }
}
