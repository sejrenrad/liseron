package app.liseron.security

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** DEVICE delegates to the phone's own lock (fingerprint, face, PIN/pattern) through BiometricPrompt. */
enum class LockType { NONE, PASSWORD, PATTERN, DEVICE }

/**
 * Protects the hidden library with a password/PIN or an unlock pattern.
 * Only a salted PBKDF2 hash is stored. Too many failures trigger an increasing delay.
 */
class LockManager(context: Context) {

    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)

    private val _type = MutableStateFlow(runCatching { LockType.valueOf(prefs.getString("type", "NONE")!!) }.getOrDefault(LockType.NONE))
    val type: StateFlow<LockType> = _type.asStateFlow()

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    val isConfigured get() = _type.value != LockType.NONE

    private var backgroundSince = 0L

    /** Remaining lockout in ms after repeated failures (0 when input is allowed). */
    fun lockoutRemaining(): Long {
        val until = prefs.getLong("lockoutUntil", 0)
        val now = System.currentTimeMillis()
        return if (until > now) until - now else 0
    }

    fun verify(secret: String): Boolean {
        if (!isConfigured || lockoutRemaining() > 0) return false
        val salt = prefs.getString("salt", null)?.let(::fromHex) ?: return false
        val expected = prefs.getString("hash", null)?.let(::fromHex) ?: return false
        val ok = MessageDigest.isEqual(hash(secret, salt), expected)
        if (ok) {
            prefs.edit().putInt("failures", 0).putLong("lockoutUntil", 0).apply()
            _unlocked.value = true
        } else {
            val failures = prefs.getInt("failures", 0) + 1
            val edit = prefs.edit().putInt("failures", failures)
            if (failures >= 5) edit.putLong("lockoutUntil", System.currentTimeMillis() + 30_000L * (failures - 4))
            edit.apply()
        }
        return ok
    }

    fun set(type: LockType, secret: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString("type", type.name)
            .putString("salt", toHex(salt))
            .putString("hash", toHex(hash(secret, salt)))
            .putInt("failures", 0)
            .putLong("lockoutUntil", 0)
            .apply()
        _type.value = type
        _unlocked.value = true
    }

    fun clear() {
        prefs.edit().clear().apply()
        _type.value = LockType.NONE
        _unlocked.value = false
    }

    /** Uses the phone's screen lock instead of an app secret. */
    fun useDeviceLock() {
        prefs.edit().clear().putString("type", LockType.DEVICE.name).apply()
        _type.value = LockType.DEVICE
        _unlocked.value = true
    }

    /** Called after a successful BiometricPrompt authentication. */
    fun onDeviceAuthenticated() {
        if (_type.value == LockType.DEVICE) _unlocked.value = true
    }

    fun lock() {
        _unlocked.value = false
    }

    fun onBackground() {
        backgroundSince = SystemClock.elapsedRealtime()
    }

    /** Relocks when the app comes back after more than [graceMs] in the background. */
    fun onForeground(graceMs: Long = 10_000) {
        if (backgroundSince != 0L && SystemClock.elapsedRealtime() - backgroundSince > graceMs) lock()
        backgroundSince = 0L
    }

    private fun hash(secret: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, 20_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun toHex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun fromHex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
