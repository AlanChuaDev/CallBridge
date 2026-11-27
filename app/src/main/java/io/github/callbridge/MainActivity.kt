package io.github.callbridge

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import java.net.Inet4Address

class MainActivity : Activity() {
    private lateinit var layout: LinearLayout
    private lateinit var mode: RadioGroup
    private lateinit var host: EditText
    private lateinit var peerCode: EditText
    private lateinit var server: EditText
    private lateinit var status: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            status.text = "状态：" + prefs().getString("status", "未启动")
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!prefs().contains("myCode")) {
            prefs().edit().putString("myCode", Crypto.newCode()).apply()
        }
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(layout)
        })

        status = text("")
        text("1. 选择连接方式（两台设备要选一样的）")
        mode = RadioGroup(this)
        val lan = RadioButton(this).apply { id = 1; text = "局域网（同一 Wi-Fi、热点或 Tailscale）" }
        val remote = RadioButton(this).apply { id = 2; text = "远程（经 ntfy 服务器，内容加密）" }
        mode.addView(lan)
        mode.addView(remote)
        mode.check(if (prefs().getString("mode", MODE_LAN) == MODE_REMOTE) 2 else 1)
        layout.addView(mode)
        text("远程服务器地址（只用于远程模式，两台要一样）")
        server = input(prefs().getString("server", DEFAULT_SERVER)!!)

        text("\n平板端\n本机配对码：${prefs().getString("myCode", "")}\n本机 IP：${localIp()}")
        button("作为平板启动") { startAs(tablet = true) }

        text("\n手机端\n平板的 IP（只用于局域网模式）")
        host = input(prefs().getString("host", "")!!)
        text("平板上显示的配对码")
        peerCode = input(prefs().getString("peerCode", "")!!)
        button("作为手机启动") { startAs(tablet = false) }
        button("发送测试提醒（手机端）") { startAs(tablet = false, test = true) }

        button("停止") {
            stopAll()
            setStatus("已停止")
        }

        val wanted = mutableListOf(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(wanted.toTypedArray(), 1)
    }

    private fun startAs(tablet: Boolean, test: Boolean = false) {
        val selected = if (mode.checkedRadioButtonId == 2) MODE_REMOTE else MODE_LAN
        val url = server.text.toString().trim()
        val ip = host.text.toString().trim()
        val code = Crypto.normalize(peerCode.text.toString())
        if (selected == MODE_REMOTE && !url.startsWith("https://")) {
            setStatus("服务器地址要以 https:// 开头")
            return
        }
        if (!tablet) {
            if (code.length != 16) {
                setStatus("请输入 16 位配对码")
                return
            }
            if (selected == MODE_LAN && ip.isEmpty()) {
                setStatus("请输入平板的 IP")
                return
            }
            if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                setStatus("请先允许电话权限")
                requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 1)
                return
            }
        }
        prefs().edit().putString("mode", selected).putString("server", url)
            .putString("host", ip).putString("peerCode", code).apply()
        if (!test) stopAll()
        setStatus("正在启动…")
        val target = if (tablet) TabletService::class.java else PhoneService::class.java
        val intent = Intent(this, target)
        if (test) intent.action = "test"
        startForegroundService(intent)
    }

    private fun stopAll() {
        stopService(Intent(this, PhoneService::class.java))
        stopService(Intent(this, TabletService::class.java))
    }

    private fun localIp(): String {
        val manager = getSystemService(ConnectivityManager::class.java)
        val addresses = manager.getLinkProperties(manager.activeNetwork)?.linkAddresses
        return addresses?.map { it.address }?.firstOrNull { it is Inet4Address }?.hostAddress
            ?: "未知（请在系统 Wi-Fi 设置里查看）"
    }

    private fun text(value: String) = TextView(this).also {
        it.text = value
        it.textSize = 16f
        it.setTextIsSelectable(true)
        layout.addView(it)
    }

    private fun input(value: String) = EditText(this).also {
        it.setText(value)
        it.setSingleLine()
        layout.addView(it)
    }

    private fun button(label: String, action: () -> Unit) {
        layout.addView(Button(this).apply {
            text = label
            setOnClickListener { action() }
        })
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresh)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }
}
