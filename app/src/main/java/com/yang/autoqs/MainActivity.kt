package com.yang.autoqs

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var taskBox: LinearLayout
    private lateinit var tvLog: TextView
    private lateinit var etTime: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        taskBox = findViewById(R.id.taskBox)
        tvLog = findViewById(R.id.tvLog)
        etTime = findViewById(R.id.etTime)

        findViewById<Button>(R.id.btnAccess).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            if (Settings.canDrawOverlays(this)) {
                toast("已允许后台弹出界面")
            } else {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        findViewById<Button>(R.id.btnRun).setOnClickListener { startRun() }

        findViewById<Button>(R.id.btnStop).setOnClickListener {
            Engine.stop()
            toast("已发出停止指令")
        }

        findViewById<Button>(R.id.btnSaveTime).setOnClickListener { saveTime() }

        findViewById<Button>(R.id.btnEditConfig).setOnClickListener { editConfig() }

        Log.listener = { line -> runOnUiThread { appendLog(line) } }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        loadTasks()
        tvLog.text = Log.tail().takeLast(60).joinToString("\n")
    }

    private fun refreshStatus() {
        val acc = isAccessibilityEnabled()
        val overlay = Settings.canDrawOverlays(this)
        tvStatus.text = "无障碍服务: " + (if (acc) "已开启" else "未开启") +
            "\n后台弹出界面: " + (if (overlay) "已允许" else "未允许") +
            "\n说明: 先开这两个权限，再点「立即执行」"
    }

    private fun isAccessibilityEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val list = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        for (info in list) {
            if (info.resolveInfo.serviceInfo.packageName == packageName) return true
        }
        return SignService.instance != null
    }

    private fun loadTasks() {
        taskBox.removeAllViews()
        val cfg = ConfigStore.load(this)
        etTime.setText(cfg.optString("time", "07:40"))
        for (t in Tasks.fromConfig(cfg)) {
            val cb = CheckBox(this)
            cb.text = t.name
            cb.isChecked = t.enabled
            cb.setOnCheckedChangeListener { _, checked -> setTaskEnabled(t.name, checked) }
            taskBox.addView(cb)
        }
    }

    private fun setTaskEnabled(name: String, enabled: Boolean) {
        val cfg = ConfigStore.load(this)
        val arr = cfg.optJSONArray("tasks") ?: return
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("name") == name) o.put("enabled", enabled)
        }
        ConfigStore.save(this, cfg)
    }

    private fun startRun() {
        val svc = SignService.instance
        if (svc == null) {
            toast("请先开启无障碍服务")
            return
        }
        if (Engine.running) {
            toast("正在执行中")
            return
        }
        val only = ConfigStore.load(this).optString("only", "")
        Thread {
            Engine(applicationContext, svc).runAll(only)
        }.start()
        toast("开始执行")
    }

    private fun saveTime() {
        val v = etTime.text.toString().trim()
        if (!Regex("^([01]?\\d|2[0-3]):[0-5]\\d$").matches(v)) {
            toast("时间格式应为 07:40")
            return
        }
        val cfg = ConfigStore.load(this)
        cfg.put("time", v)
        ConfigStore.save(this, cfg)
        Scheduler.schedule(this, v)
        toast("已设定每天 $v 执行")
    }

    private fun editConfig() {
        val edit = EditText(this)
        edit.setText(ConfigStore.raw(this))
        edit.setTextSize(11f)
        edit.typeface = Typeface.MONOSPACE
        edit.minLines = 12

        AlertDialog.Builder(this)
            .setTitle("编辑配置 JSON")
            .setView(edit)
            .setPositiveButton("保存") { _, _ ->
                if (ConfigStore.saveRaw(this, edit.text.toString())) {
                    toast("已保存")
                    loadTasks()
                } else {
                    toast("JSON 格式有误，未保存")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun appendLog(line: String) {
        val merged = if (tvLog.text.isNullOrEmpty()) line else tvLog.text.toString() + "\n" + line
        val lines = merged.split("\n")
        tvLog.text = if (lines.size > 60) lines.takeLast(60).joinToString("\n") else merged
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
