package dev.prime.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

/**
 * The guard. It:
 *  - shows the friction screen before apps on the distraction list (Deep Work / Learning)
 *  - shows the intention screen after the phone is unlocked
 *  - content guard: checks on-screen text for watch words, and once a minute checks a
 *    screenshot with an on-device classifier. Nothing is stored or sent anywhere.
 */
class PrimeAccessibilityService : AccessibilityService() {

    private var unlockReceiver: BroadcastReceiver? = null
    private var lastPkg: String? = null
    private var lastLaunch = 0L

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var classifier: NsfwClassifier? = null

    private var scanPending = false
    private var lastScan = 0L
    private var banner: View? = null

    private val SKIP = setOf("com.android.systemui")

    // Strict mode
    private val lastClass = HashMap<String, String>()
    /** Home-screen apps: the only places besides installers where an uninstall dialog can appear. */
    private var launchers: Set<String> = emptySet()

    private fun loadLaunchers() {
        launchers = runCatching {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
            ).map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet()) - packageName
    }

    /** Could this app show a real uninstall dialog? Chats, browsers and notes never count. */
    private fun canUninstall(pkg: String) = pkg in SettingsMap.INSTALLERS || pkg in launchers
    private var strictPending = false
    private var lastLauncherCheck = 0L
    private var lastRitualOpen = 0L
    private var lastBlock = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Store.init(this)
        val caps = serviceInfo?.capabilities ?: 0
        Train.capText = caps and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT != 0
        Train.capShot = Build.VERSION.SDK_INT >= 30 &&
            caps and AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT != 0
        Store.bump()

        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    Intent.ACTION_USER_PRESENT -> onUnlock()
                    Intent.ACTION_TIME_CHANGED -> Strict.checkClock(c)
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_TIME_CHANGED) }
        ContextCompat.registerReceiver(this, r, filter, ContextCompat.RECEIVER_EXPORTED)
        unlockReceiver = r
        Strict.checkClock(this)
        loadLaunchers()
        GuardWatch.clear(this)
        GuardWatch.schedule(this)
        main.postDelayed(imageTick, 60_000L)
        main.postDelayed(clockTick, 30_000L)
        main.postDelayed(ritualTick, 15_000L)
    }

    // ------------------------------------------------------------ unlock

    private fun onUnlock() {
        if (StrictRituals.pending() != null) {
            openRitual(); return
        }
        if (!Store.unlockEnabled) return
        val now = System.currentTimeMillis()
        if (now - Store.lastUnlockShown < Store.unlockCooldownMin * 60_000L) return
        Store.lastUnlockShown = now
        startActivity(
            Intent(this, PrimeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    // ------------------------------------------------------------ events

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        val strict = Strict.active
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val cls = event.className?.toString() ?: ""
            lastClass[pkg] = cls
            if (strict) {
                // Fast path: decide from the event itself, before the new window can be tapped.
                val evText = buildString {
                    event.text?.forEach { append(it).append(' ') }
                    event.contentDescription?.let { append(it) }
                }
                val rule = when {
                    pkg in SettingsMap.WATCHED -> SettingsMap.match(pkg, cls, evText)
                    canUninstall(pkg) -> SettingsMap.matchUninstall(pkg, cls, evText)
                    else -> null
                }
                if (rule != null) {
                    blockSettings(rule.name)
                    return
                }
            }
            if (!StrictRituals.allowed(this, pkg) && StrictRituals.pending() != null) {
                // Home, Back, Recents or another app: the ritual comes straight back.
                openRitual(); return
            }
            appFriction(pkg)
        }
        if (strict) {
            if (pkg in SettingsMap.WATCHED) {
                scheduleStrictCheck()
            } else if (canUninstall(pkg)) {
                // Home screen: new windows are checked at once (above); scrolls and redraws at most every 400 ms.
                val t = SystemClock.elapsedRealtime()
                if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || t - lastLauncherCheck > 400) {
                    lastLauncherCheck = t
                    scheduleStrictCheck()
                }
            }
        }
        if (Train.guardOn && Train.capText && pkg !in SKIP) {
            scheduleTextScan()
        }
    }

    private fun appFriction(pkg: String) {
        if (!Store.mode.friction) return
        if (pkg !in Store.blocked) return
        if (System.currentTimeMillis() < Store.passUntil(pkg)) return

        val t = SystemClock.elapsedRealtime()
        if (pkg == lastPkg && t - lastLaunch < 1500) return
        lastPkg = pkg
        lastLaunch = t

        startActivity(
            Intent(this, FrictionActivity::class.java)
                .putExtra("pkg", pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    // ------------------------------------------------------------ strict rituals

    private fun openRitual() {
        val t = SystemClock.elapsedRealtime()
        if (t - lastRitualOpen < 700) return
        lastRitualOpen = t
        StrictRituals.open(this)
    }

    /** Catches the ritual's start time while you're already inside an app. */
    private val ritualTick = object : Runnable {
        override fun run() {
            runCatching {
                if (StrictRituals.pending() != null) {
                    val pm = getSystemService(PowerManager::class.java)
                    val km = getSystemService(KeyguardManager::class.java)
                    if (pm?.isInteractive == true && km?.isKeyguardLocked != true) {
                        val fg = rootInActiveWindow?.packageName?.toString()
                        if (fg == null || !StrictRituals.allowed(this@PrimeAccessibilityService, fg)) openRitual()
                    }
                }
            }
            main.postDelayed(this, 15_000L)
        }
    }

    // ------------------------------------------------------------ strict: settings lock

    private val clockTick = object : Runnable {
        override fun run() {
            runCatching { Strict.checkClock(this@PrimeAccessibilityService) }
            main.postDelayed(this, 30_000L)
        }
    }

    private fun scheduleStrictCheck() {
        if (strictPending) return
        strictPending = true
        main.post {
            strictPending = false
            strictCheck()
        }
    }

    private fun strictCheck() {
        if (!Strict.active) return
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (pkg !in SettingsMap.WATCHED && !canUninstall(pkg)) return
        val cls = lastClass[pkg] ?: ""
        val watched = pkg in SettingsMap.WATCHED
        worker.execute {
            val text = runCatching { TextMatcher.collect(root, if (watched) 1500 else 400) }.getOrDefault("")
            val rule = (if (watched) SettingsMap.match(pkg, cls, text) else SettingsMap.matchUninstall(pkg, cls, text))
                ?: return@execute
            main.post { blockSettings(rule.name) }
        }
    }

    private fun blockSettings(name: String) {
        // Cover the screen first: the cover swallows every tap while the window underneath closes.
        showCover()
        val t = SystemClock.elapsedRealtime()
        if (t - lastBlock < 600) return
        lastBlock = t
        performGlobalAction(GLOBAL_ACTION_BACK)
        performGlobalAction(GLOBAL_ACTION_HOME)
        startActivity(
            Intent(this, StrictBlockActivity::class.java)
                .putExtra("what", name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    private var cover: View? = null

    private fun showCover() {
        if (cover != null) {
            main.removeCallbacks(removeCoverRunnable)
            main.postDelayed(removeCoverRunnable, 1500L)
            return
        }
        val wm = getSystemService(WindowManager::class.java) ?: return
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF000000.toInt())
            isClickable = true // swallow touches
            addView(TextView(this@PrimeAccessibilityService).apply {
                text = "LOCKED"
                setTextColor(ACCENT_ARGB)
                textSize = 34f
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.2f
            })
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        )
        runCatching { wm.addView(v, lp) }.onSuccess {
            cover = v
            main.postDelayed(removeCoverRunnable, 1500L)
        }
    }

    private val removeCoverRunnable = Runnable {
        val c = cover ?: return@Runnable
        cover = null
        runCatching { getSystemService(WindowManager::class.java)?.removeView(c) }
    }

    // ------------------------------------------------------------ text check

    private fun scheduleTextScan() {
        if (scanPending) return
        scanPending = true
        val wait = maxOf(600L, 1500L - (SystemClock.elapsedRealtime() - lastScan))
        main.postDelayed({
            scanPending = false
            lastScan = SystemClock.elapsedRealtime()
            textScan()
        }, wait)
    }

    private fun textScan() {
        if (!Train.guardOn || isQuiet()) return
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg == packageName || pkg in SKIP) return
        val words = Train.words
        worker.execute {
            val text = runCatching { TextMatcher.collect(root) }.getOrDefault("")
            if (Strict.active && canUninstall(pkg)) {
                SettingsMap.matchUninstall(pkg, "", text)?.let { r -> main.post { blockSettings(r.name) }; return@execute }
            }
            if (TextMatcher.matches(text, words)) main.post { catchMoment(pkg, "text") }
        }
    }

    // ------------------------------------------------------------ image check (once a minute)

    private val imageTick = object : Runnable {
        override fun run() {
            runCatching { imageCheck() }
            main.postDelayed(this, 60_000L)
        }
    }

    private fun imageCheck() {
        if (Build.VERSION.SDK_INT < 30) return
        if (!Train.guardOn || !Train.imageOn || !Train.capShot || isQuiet()) return
        val pm = getSystemService(PowerManager::class.java)
        val km = getSystemService(KeyguardManager::class.java)
        if (pm?.isInteractive != true || km?.isKeyguardLocked == true) return
        val pkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull() ?: return
        if (pkg == packageName || pkg in SKIP) return

        takeScreenshot(Display.DEFAULT_DISPLAY, worker, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val hb = result.hardwareBuffer
                val shot = runCatching {
                    Bitmap.wrapHardwareBuffer(hb, result.colorSpace)?.let { hw ->
                        val sw = hw.copy(Bitmap.Config.ARGB_8888, false)
                        hw.recycle()
                        sw
                    }
                }.getOrNull()
                hb.close()
                if (shot == null) return
                val score = runCatching {
                    val c = classifier ?: NsfwClassifier(this@PrimeAccessibilityService).also { classifier = it }
                    c.score(shot)
                }.getOrDefault(0f)
                shot.recycle()
                if (score >= Train.threshold) main.post { catchMoment(pkg, "image") }
            }

            override fun onFailure(errorCode: Int) {}
        })
    }

    // ------------------------------------------------------------ the moment

    private fun isQuiet() = System.currentTimeMillis() < Train.quietUntil

    private fun catchMoment(pkg: String, src: String) {
        if (isQuiet()) return
        if (Strict.active) {
            // No choice to make: full stop, every time. Short quiet window so a return is caught again.
            Train.quietUntil = System.currentTimeMillis() + 5_000L
            startActivity(
                Intent(this, ContentPauseActivity::class.java)
                    .putExtra("pkg", pkg)
                    .putExtra("src", src)
                    .putExtra("strict", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            return
        }
        Train.quietUntil = System.currentTimeMillis() + 90_000L
        Train.evaluate()
        when (Train.level) {
            0, 1 -> startActivity(
                Intent(this, if (Train.level == 0) ContentPauseActivity::class.java else ContentNudgeActivity::class.java)
                    .putExtra("pkg", pkg)
                    .putExtra("src", src)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            else -> showBanner(pkg, src)
        }
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    private fun showBanner(pkg: String, src: String) {
        removeBanner()
        val wm = getSystemService(WindowManager::class.java) ?: return
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF000000.toInt())
            setPadding(0, 0, dp(8f), 0)
        }
        val bar = View(this).apply { setBackgroundColor(ACCENT_ARGB) }
        row.addView(bar, LinearLayout.LayoutParams(dp(5f), dp(56f)))
        val msg = TextView(this).apply {
            text = "PRIME NOTICED. YOUR CALL."
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.1f
            setPadding(dp(14f), 0, dp(8f), 0)
        }
        row.addView(msg, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val btn = TextView(this).apply {
            text = "WALK AWAY"
            setTextColor(0xFF000000.toInt())
            setBackgroundColor(ACCENT_ARGB)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.15f
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            setOnClickListener {
                Train.record(true, pkg, src)
                removeBanner()
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }
        row.addView(btn)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            y = dp(36f)
            x = 0
        }
        runCatching { wm.addView(row, lp) }.onSuccess {
            banner = row
            main.postDelayed({ if (banner === row) removeBanner() }, 6000L)
        }
    }

    private fun removeBanner() {
        val b = banner ?: return
        banner = null
        runCatching { getSystemService(WindowManager::class.java)?.removeView(b) }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        // Switched off (by you, Play Protect, or the system): have the watcher check shortly.
        if (Strict.active) GuardWatch.checkSoon(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        removeBanner()
        removeCoverRunnable.run()
        unlockReceiver?.let { runCatching { unregisterReceiver(it) } }
        unlockReceiver = null
        worker.execute { runCatching { classifier?.close() } }
        worker.shutdown()
        super.onDestroy()
    }
}
