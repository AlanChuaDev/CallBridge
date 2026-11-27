package io.github.callbridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.util.Base64
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

const val PORT = 8765
const val MODE_LAN = "lan"
const val MODE_REMOTE = "remote"
const val DEFAULT_SERVER = "https://ntfy.sh"
/** 超过这个时间的消息会被丢弃，两台设备的时间要准确。 */
const val MAX_AGE_MS = 60_000L

fun Context.prefs() = getSharedPreferences("callbridge", Context.MODE_PRIVATE)

fun Context.setStatus(text: String) =
    prefs().edit().putString("status", text).apply()

object Crypto {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    /** 16 位随机配对码（约 80 bit）。 */
    fun newCode() = (1..16).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

    fun normalize(code: String) = code.uppercase().filter { it in ALPHABET }

    fun randomId(): String = ByteArray(16).also { random.nextBytes(it) }
        .joinToString("") { "%02x".format(it) }

    private fun sha256(text: String) =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray())

    fun topic(code: String) =
        "cb_" + sha256("topic:$code").take(16).joinToString("") { "%02x".format(it) }

    private fun key(code: String) = SecretKeySpec(sha256("key:$code"), "AES")

    fun encrypt(code: String, text: String): String {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(code), GCMParameterSpec(128, iv))
        return Base64.encodeToString(iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    /** 配对码不对或内容被改过时返回 null。 */
    fun decrypt(code: String, data: String): String? = try {
        val bytes = Base64.decode(data, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(code), GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12))
    } catch (e: Exception) {
        null
    }
}

/** 读取一行，限制长度，避免收到超大数据。 */
fun InputStream.readShortLine(max: Int = 1024): String? {
    val out = StringBuilder()
    while (out.length <= max) {
        val c = read()
        if (c == -1) return null
        if (c == '\n'.code) return out.toString()
        out.append(c.toChar())
    }
    return null
}

fun Service.notification(channel: String, title: String, high: Boolean = false): Notification {
    val importance =
        if (high) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_LOW
    val ch = NotificationChannel(channel, channel, importance)
    if (high) ch.setSound(null, null) // 铃声由 App 自己播放
    getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    return Notification.Builder(this, channel)
        .setSmallIcon(android.R.drawable.sym_call_incoming)
        .setContentTitle(title)
        .build()
}
