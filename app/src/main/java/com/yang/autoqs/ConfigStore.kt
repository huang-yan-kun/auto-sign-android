package com.yang.autoqs

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * 配置读写。首次启动把 assets 里的默认配置拷到私有目录，之后以私有目录为准，
 * 这样用户可以在 App 内直接改 JSON，不用重新打包。
 */
object ConfigStore {
    private fun file(ctx: Context): File = File(ctx.filesDir, "config.json")

    fun load(ctx: Context): JSONObject {
        val f = file(ctx)
        if (!f.exists()) {
            try {
                ctx.assets.open("config.json").use { input ->
                    f.outputStream().use { out -> input.copyTo(out) }
                }
            } catch (e: Exception) {
                Log.d(ctx, "拷贝默认配置失败: $e")
            }
        }
        return try {
            JSONObject(f.readText())
        } catch (e: Exception) {
            Log.d(ctx, "配置文件解析失败，使用空配置: $e")
            JSONObject().put("time", "07:40").put("only", "").put("tasks", org.json.JSONArray())
        }
    }

    fun save(ctx: Context, obj: JSONObject) {
        try {
            file(ctx).writeText(obj.toString(2))
        } catch (e: Exception) {
            Log.d(ctx, "保存配置失败: $e")
        }
    }

    fun saveRaw(ctx: Context, text: String): Boolean {
        return try {
            JSONObject(text) // 先校验是不是合法 JSON
            file(ctx).writeText(text)
            true
        } catch (e: Exception) {
            Log.d(ctx, "配置不是合法 JSON: $e")
            false
        }
    }

    fun raw(ctx: Context): String = file(ctx).let {
        if (it.exists()) it.readText() else load(ctx).toString(2)
    }
}
