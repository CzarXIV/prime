package dev.prime.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Strict rituals: when the morning or evening ritual is due, it takes over the screen until it's done.
 * The guard reopens it whenever anything else comes to the front (Home, Back, Recents, other apps),
 * except calls, WhatsApp, the keyboard and the system shade.
 */
object StrictRituals {
    private val p get() = Store.prefs

    var enabled: Boolean
        get() = p.getBoolean("sr_on", false)
        private set(v) {
            p.edit().putBoolean("sr_on", v).apply(); Store.bump()
        }

    /** Rituals that started before this moment are never forced (no surprise lock on switching on). */
    private val enabledAt: Long get() = p.getLong("sr_since", 0L)

    /** Returns false if the change isn't allowed right now. */
    fun setEnabled(v: Boolean): Boolean {
        if (!v && toggleLocked()) return false
        if (v && !enabled) p.edit().putLong("sr_since", System.currentTimeMillis()).apply()
        enabled = v
        return true
    }

    private fun at(d: LocalDate, hour: Int): Long =
        d.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** "morning", "evening" or null. Morning first if both are owed. */
    fun pending(): String? {
        if (!enabled) return null
        val now = LocalDateTime.now()
        val ms = System.currentTimeMillis()
        val today = now.toLocalDate()
        val h = now.hour
        val mh = Store.morningHour
        val eh = Store.eveningHour

        // Last night's review is still owed until 4am (or the morning ritual, if earlier).
        if (h < minOf(4, mh)) {
            val y = today.minusDays(1)
            if (!Store.day(y).evening && enabledAt <= at(y, eh)) return "evening"
        }
        val d = Store.day(today)
        val mStart = at(today, mh)
        if (ms >= mStart && !d.morning && enabledAt <= mStart) return "morning"
        val eStart = at(today, eh)
        if (ms >= eStart && !d.evening && enabledAt <= eStart) return "evening"
        return null
    }

    /** Minutes until the next ritual starts. */
    fun minutesToNext(): Long {
        val ms = System.currentTimeMillis()
        val today = LocalDate.now()
        val starts = listOf(
            at(today, Store.morningHour), at(today, Store.eveningHour),
            at(today.plusDays(1), Store.morningHour),
        ).filter { it > ms }
        return ((starts.minOrNull() ?: ms) - ms) / 60_000L
    }

    /** Can't switch off while a ritual is due or within 30 minutes of one starting. */
    fun toggleLocked(): Boolean = enabled && (pending() != null || minutesToNext() < 30)

    fun lockReason(): String? {
        if (!enabled) return null
        pending()?.let { return if (it == "morning") "Morning priming is due" else "Evening review is due" }
        val m = minutesToNext()
        return if (m < 30) "A ritual starts in ${m + 1} min" else null
    }

    // ---- what may stay on screen while a ritual is due
    private val ALWAYS = setOf(
        "com.android.systemui",
        "android",
        "com.whatsapp", "com.whatsapp.w4b",
        "com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer",
        "com.android.incallui", "com.samsung.android.incallui", "com.android.server.telecom",
        "com.android.phone", "com.android.emergency", "com.google.android.apps.safetyhub",
        "com.samsung.android.app.telephonyui",
    )
    private var extra: Set<String>? = null

    fun allowed(ctx: Context, pkg: String): Boolean {
        if (pkg == ctx.packageName || pkg in ALWAYS) return true
        val x = extra ?: loadExtra(ctx).also { extra = it }
        return pkg in x
    }

    /** The default phone app and every keyboard. */
    private fun loadExtra(ctx: Context): Set<String> {
        val s = HashSet<String>()
        runCatching { ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { s += it } }
        runCatching {
            ctx.getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.forEach { s += it.packageName }
        }
        runCatching {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')?.let { s += it }
        }
        return s
    }

    fun open(ctx: Context) {
        ctx.startActivity(
            Intent(ctx, RitualLockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }
}

fun wordCount(s: String) = s.trim().split(Regex("\\s+")).count { it.isNotBlank() }

/** Full-screen ritual with no way out but finishing it. */
class RitualLockActivity : ComponentActivity() {
    private val which = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        primeEdgeToEdge()
        which.value = StrictRituals.pending()
        if (which.value == null) {
            finish(); return
        }
        setContent {
            PrimeTheme {
                BackHandler { /* no skipping */ }
                when (which.value) {
                    "morning" -> MorningScreen(onDone = { next() }, locked = true)
                    "evening" -> EveningScreen(onDone = { next() }, locked = true)
                }
            }
        }
    }

    private fun next() {
        val n = StrictRituals.pending()
        if (n == null) finish() else which.value = n
    }

    override fun onResume() {
        super.onResume()
        if (StrictRituals.pending() == null) finish()
    }
}
