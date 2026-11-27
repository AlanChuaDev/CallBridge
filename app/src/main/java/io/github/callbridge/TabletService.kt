package io.github.callbridge

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import kotlin.concurrent.thread
import kotlin.math.abs

/** 平板端：等待手机的消息，收到来电就响铃。 */
class TabletService : Service() {
    @Volatile private var running = false
    private var serverSocket: ServerSocket? = null
    @Volatile private var stream: HttpURLConnection? = null
    private var worker: Thread? = null
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val stopRing = Runnable { stopRinging() }
    private val seen = HashSet<String>()
    private var lastTime = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(2, notification("running", "CallBridge 正在等待来电提醒"))
        if (running) return START_STICKY
        running = true
        // 保持待机接收，会多耗一些电
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callbridge:wait")
            .apply { acquire() }
        @Suppress("DEPRECATION")
        wifiLock = applicationContext.getSystemService(WifiManager::class.java)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "callbridge:wifi")
            .apply { acquire() }
        val code = prefs().getString("myCode", "")!!
        val server = prefs().getString("server", DEFAULT_SERVER)!!
        val remote = prefs().getString("mode", MODE_LAN) == MODE_REMOTE
        worker = thread { if (remote) listenRemote(server, code) else listenLan(code) }
        return START_STICKY
    }

    private fun listenLan(code: String) {
        try {
            val socketServer = ServerSocket(PORT)
            serverSocket = socketServer
            if (!running) socketServer.close()
            setStatus("局域网模式：等待手机连接")
            while (running) {
                val client = socketServer.accept()
                try {
                    client.use {
                        it.soTimeout = 4000
                        val nonce = Crypto.randomId()
                        val output = it.getOutputStream()
                        output.write("$nonce\n".toByteArray())
                        output.flush()
                        val data = it.getInputStream().readShortLine() ?: return@use
                        val parts = Crypto.decrypt(code, data)?.split("|") ?: return@use
                        if (parts.size == 4 && parts[3] == nonce && accept(parts)) {
                            output.write("OK\n".toByteArray())
                            output.flush()
                        }
                    }
                } catch (e: Exception) {
                    if (running) setStatus("连接出错：${e.message}")
                }
            }
        } catch (e: Exception) {
            if (running) setStatus("无法开始接收：${e.message}")
        }
    }

    private fun listenRemote(server: String, code: String) {
        val url = URL("${server.trimEnd('/')}/${Crypto.topic(code)}/json?since=60s")
        while (running) {
            try {
                val connection = url.openConnection() as HttpURLConnection
                stream = connection
                connection.connectTimeout = 10_000
                connection.readTimeout = 100_000
                if (connection.responseCode != 200) error("服务器返回 ${connection.responseCode}")
                setStatus("远程模式：已连接服务器，等待手机消息")
                connection.inputStream.bufferedReader().use { reader ->
                    while (running) {
                        val line = reader.readLine() ?: break
                        val json = JSONObject(line)
                        if (json.optString("event") != "message") continue
                        val parts = Crypto.decrypt(code, json.optString("message"))?.split("|")
                        if (parts != null && parts.size == 3) accept(parts)
                    }
                }
            } catch (e: Exception) {
                if (running) setStatus("远程连接中断，正在重试：${e.message}")
            } finally {
                stream?.disconnect()
            }
            try {
                if (running) Thread.sleep(5000)
            } catch (e: InterruptedException) {
                return
            }
        }
    }

    /** parts = 状态, 时间, 编号。丢弃过期、重复和顺序倒退的消息。 */
    private fun accept(parts: List<String>): Boolean {
        val state = parts[0]
        val time = parts[1].toLongOrNull() ?: return false
        if (abs(System.currentTimeMillis() - time) > MAX_AGE_MS) return false
        if (time < lastTime || !seen.add(parts[2])) return false
        lastTime = time
        handler.post {
            if (!running) return@post
            setStatus("收到：$state")
            when (state) {
                "RINGING" -> startRinging("手机来电了", 60_000)
                "TEST" -> startRinging("测试提醒", 5_000)
                else -> stopRinging()
            }
        }
        return true
    }

    private fun startRinging(title: String, maxMs: Long) {
        stopRinging()
        getSystemService(NotificationManager::class.java)
            .notify(3, notification("call", title, high = true))
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .build()
                )
                setDataSource(this@TabletService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            setStatus("无法播放铃声：${e.message}")
        }
        handler.postDelayed(stopRing, maxMs)
    }

    private fun stopRinging() {
        handler.removeCallbacks(stopRing)
        player?.release()
        player = null
        getSystemService(NotificationManager::class.java).cancel(3)
    }

    override fun onDestroy() {
        running = false
        serverSocket?.close()
        worker?.interrupt()
        val old = stream
        thread { old?.disconnect() }
        stopRinging()
        wakeLock?.release()
        wifiLock?.release()
        super.onDestroy()
    }
}
