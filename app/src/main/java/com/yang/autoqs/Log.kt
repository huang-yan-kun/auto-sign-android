package com.yang.autoqs

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 极简日志：同时写内存（给界面显示）和文件（给事后排查）
 */
object Log {
    private const val MAX_LINES = 200
    private val buffer = ArrayList<String>()
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())

    @Volatile
    var listener: ((String) -> Unit)? = null

    fun d(ctx: Context?, msg: String) {
        val line = "[${timeFormat.format(Date())}] $msg"
        synchronized(buffer) {
            buffer.add(line)
            if (buffer.size > MAX_LINES) buffer.removeAt(0)
        }
        listener?.invoke(line)
        if (ctx != null) {
            try {
                File(ctx.filesDir, "log.txt").appendText(line + "\n")
            } catch (e: Exception) {
                // 写日志失败不影响主流程
            }
        }
    }

    fun tail(): List<String> = synchronized(buffer) { ArrayList(buffer) }
}
