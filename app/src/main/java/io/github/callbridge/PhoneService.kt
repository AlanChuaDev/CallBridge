package io.github.callbridge

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.Executors

/** 手机端：监听来电状态，发给平板。不读取号码、联系人或短信。 */
class PhoneService : Service() {
    private val sender = Executors.newSingleThreadExecutor()
    private var listening = false

    private val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            send(
                when (state) {
                    TelephonyManager.CALL_STATE_RINGING -> "RINGING"
                    TelephonyManager.CALL_STATE_OFFHOOK -> "OFFHOOK"
                    else -> "IDLE"
                }
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification("running", "CallBridge 正在监听来电"))
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            setStatus("没有电话权限，请在系统设置里允许")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!listening) {
            getSystemService(TelephonyManager::class.java)
                .registerTelephonyCallback(mainExecutor, callback)
            listening = true
        }
        if (intent?.action == "test") send("TEST")
        return START_STICKY
    }

    private fun send(state: String) {
        val mode = prefs().getString("mode", MODE_LAN)
        val code = prefs().getString("peerCode", "")!!
        val host = prefs().getString("host", "")!!
        val server = prefs().getString("server", DEFAULT_SERVER)!!
        val created = System.currentTimeMillis()
        val id = Crypto.randomId()
        sender.execute {
            var error = ""
            for (attempt in 1..3) {
                if (System.currentTimeMillis() - created > 20_000) break
                try {
                    val message = "$state|$created|$id"
                    if (mode == MODE_REMOTE) sendRemote(server, code, message)
                    else sendLan(host, code, message)
                    setStatus("已发送：$state")
                    return@execute
                } catch (e: Exception) {
                    error = e.message ?: e.javaClass.simpleName
                    Thread.sleep(1000)
                }
            }
            setStatus("发送 $state 失败：$error")
        }
    }

    private fun sendLan(host: String, code: String, message: String) {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, PORT), 4000)
            socket.soTimeout = 4000
            val input = socket.getInputStream()
            val nonce = input.readShortLine() ?: error("平板没有回应")
            val output = socket.getOutputStream()
            output.write((Crypto.encrypt(code, "$message|$nonce") + "\n").toByteArray())
            output.flush()
            if (input.readShortLine() != "OK") error("平板拒绝了消息，请检查配对码和时间")
        }
    }

    private fun sendRemote(server: String, code: String, message: String) {
        val url = URL("${server.trimEnd('/')}/${Crypto.topic(code)}")
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.doOutput = true
            connection.outputStream.use { it.write(Crypto.encrypt(code, message).toByteArray()) }
            if (connection.responseCode !in 200..299) error("服务器返回 ${connection.responseCode}")
        } finally {
            connection.disconnect()
        }
    }

    override fun onDestroy() {
        if (listening) {
            getSystemService(TelephonyManager::class.java).unregisterTelephonyCallback(callback)
        }
        sender.shutdownNow()
        super.onDestroy()
    }
}
