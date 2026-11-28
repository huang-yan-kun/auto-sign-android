package com.yang.autoqs

import java.util.Calendar

data class Step(
    val a: String,
    val texts: List<String> = emptyList(),
    val ms: Long = 0,
    val timeout: Long = 5000,
    val required: Boolean = true,
    val after: Long = 0
)

data class Task(
    val name: String,
    val pkg: String,
    val enabled: Boolean,
    val steps: List<Step>
)

object Tasks {
    fun fromConfig(cfg: org.json.JSONObject): List<Task> {
        val out = ArrayList<Task>()
        val arr = cfg.optJSONArray("tasks") ?: return out
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val steps = ArrayList<Step>()
            val sa = t.optJSONArray("steps")
            if (sa != null) {
                for (j in 0 until sa.length()) {
                    val s = sa.optJSONObject(j) ?: continue
                    val texts = ArrayList<String>()
                    val ta = s.optJSONArray("texts")
                    if (ta != null) {
                        for (k in 0 until ta.length()) texts.add(ta.optString(k))
                    }
                    steps.add(
                        Step(
                            a = s.optString("a"),
                            texts = texts,
                            ms = s.optLong("ms", 0),
                            timeout = s.optLong("timeout", 5000),
                            required = s.optBoolean("required", true),
                            after = s.optLong("after", 0)
                        )
                    )
                }
            }
            out.add(
                Task(
                    name = t.optString("name", "未命名"),
                    pkg = t.optString("pkg", ""),
                    enabled = t.optBoolean("enabled", true),
                    steps = steps
                )
            )
        }
        return out
    }
}

/**
 * 计算下一次触发时间，若今天的时间点已过则顺延到明天
 */
fun nextTriggerTime(hhmm: String, from: Long = System.currentTimeMillis()): Long {
    val parts = hhmm.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: 7
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 40
    val cal = Calendar.getInstance()
    cal.timeInMillis = from
    cal.set(Calendar.HOUR_OF_DAY, h)
    cal.set(Calendar.MINUTE, m)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    if (cal.timeInMillis <= from) cal.add(Calendar.DAY_OF_YEAR, 1)
    return cal.timeInMillis
}
