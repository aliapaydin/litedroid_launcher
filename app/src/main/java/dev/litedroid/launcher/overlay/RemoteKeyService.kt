package dev.litedroid.launcher.overlay

import dev.litedroid.launcher.data.UpdateMode
import dev.litedroid.launcher.data.UpdateState
import dev.litedroid.launcher.data.Updater
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import dev.litedroid.launcher.tx
import dev.litedroid.launcher.media.LiveMediaHub
import androidx.compose.runtime.collectAsState
import android.os.Build
import android.os.SystemClock
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.litedroid.launcher.I18n
import dev.litedroid.launcher.MainActivity
import dev.litedroid.launcher.data.ScoresHub
import dev.litedroid.launcher.data.SettingsRepository
import dev.litedroid.launcher.ui.theme.LiteDroidTheme

/**
 * Kumanda kısayolu (erişilebilirlik hizmeti). Başka bir uygulama açıkken Geri'ye iki kez basınca
 * LiteDroid'in yüzen menüsünü açar. Tek basış (kısa bir beklemeyle) normal Geri olarak uygulamaya iletilir.
 * LiteDroid'in kendisi ya da ekran koruyucu öndeyken Geri tuşuna karışmaz.
 *
 * Home yönlendirme: bazı TV kutuları (ör. Botech Wzone) kendi launcher'ının kapatılmasına ve başka bir
 * ana ekran seçilmesine izin vermez. Varsayılan ana ekran başka bir uygulamaysa servis Home tuşunu
 * yutup LiteDroid'i açar; o ana ekran başka bir yoldan (açılış, uygulamadan çıkış) öne gelirse de
 * hemen LiteDroid'e geçer. LiteDroid zaten varsayılan ana ekransa hiçbir şey yapmaz.
 *
 * Açmak için: Ayarlar → Erişilebilirlik → LiteDroid kumanda kısayolu, ya da
 * adb shell settings put secure enabled_accessibility_services dev.litedroid.launcher/dev.litedroid.launcher.overlay.RemoteKeyService
 * adb shell settings put secure accessibility_enabled 1
 */
class RemoteKeyService : AccessibilityService(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private val handler = Handler(Looper.getMainLooper())
    private var menuView: ComposeView? = null
    private var launcherInFront = false

    // Uygulama kilidi: kilit ekranı penceresi, kilitlenen ve PIN'le açılan uygulama
    private var lockView: ComposeView? = null
    private var lockedPkg: String? = null
    private var unlockedPkg: String? = null

    // Mola hatırlatıcısı: öndeki uygulama ve ne zamandan beri önde
    private var fgPkg: String? = null
    /** Son kullanılan uygulamalar (en yeni başta): Input tuşuyla "son uygulamaya dön" için. */
    private val recentApps = ArrayDeque<String>()
    private var fgSince = 0L
    private var breakNotified = 0
    private val breakTick = object : Runnable {
        override fun run() {
            checkBreak()
            handler.postDelayed(this, 60_000)
        }
    }

    // Ebeveyn denetimi: çocuk profilinin süresi 15 sn'de bir sayılır
    private var timeUpView: ComposeView? = null
    private var parentalLast = 0L
    private val parentalWarned = HashSet<String>()
    private val parentalTick = object : Runnable {
        override fun run() {
            runCatching { tickParental() }.onFailure { Log.w(TAG, "parental tick failed: ${it.message}") }
            handler.postDelayed(this, 15_000)
        }
    }
    private val parentalLockNow = Runnable { runCatching { tickParental() } }
    /** Son saniyeler: kilit anı (elapsedRealtime) ve her saniye ilerleyen geri sayım. */
    private var parentalLockAt = 0L
    private val parentalCountdown = object : Runnable {
        override fun run() = tickParentalCountdown()
    }
    /** Kilit ekranında "süre iste"ye basıldı mı (ekran bunu gösterir). */
    private val timeUpRequested = androidx.compose.runtime.mutableStateOf(false)
    private var timeUpChild: String? = null
    /** Kilit ekranında kimse yoksa profil ekranına dönülür. */
    private val timeUpAutoLeave = Runnable { leaveToPicker() }
    private var lastLeaveAt = 0L

    // Çift tıklama durumu
    private var backDownSeen = false
    private var pendingBack = false
    private var swallowNextUp = false
    /** Kendi gönderdiğimiz Geri olaylarını yeniden yakalamamak için. */
    private var passThroughUntil = 0L

    // Menü açılış/kapanış animasyonu
    private val menuVisible = androidx.compose.runtime.mutableStateOf(false)

    // Uyku zamanlayıcısı
    private var noticeView: ComposeView? = null
    private val notice = androidx.compose.runtime.mutableStateOf<SleepNotice?>(null)
    private val announced = HashSet<Int>()
    private var countingDown = false
    private var swallowUpAfterCancel = false
    private val hideNotice = Runnable { notice.value = null }
    private val sleepTick = object : Runnable {
        override fun run() = tickSleep()
    }

    // Home yönlendirme durumu
    private var foreignHome: String? = null
    private var foreignHomeCheckedAt = 0L
    private var lastRedirectAt = 0L

    /** İkinci basış gelmediyse ilk basış normal Geri olarak uygulamaya gider. */
    private val sendBackRunnable = Runnable {
        pendingBack = false
        sendBack()
    }

    private fun sendBack() {
        passThroughUntil = SystemClock.uptimeMillis() + 400
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    override fun onCreate() {
        dev.litedroid.launcher.tools.Diagnostics.install(this)
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        Log.i(TAG, "remote shortcut connected, default home: ${defaultHome(force = true)}")
        SleepTimer.onChange = { fromUser -> handler.post { onSleepChanged(fromUser) } }
        handler.removeCallbacks(breakTick)
        handler.postDelayed(breakTick, 60_000)
        watchUpdates()
        SleepTimer.load(this)
        onSleepChanged(fromUser = false)
        handler.removeCallbacks(parentalTick)
        handler.postDelayed(parentalTick, 5_000)
        watchParental()
        dev.litedroid.launcher.data.Profiles.load(this)
        if (dev.litedroid.launcher.data.Profiles.children.isNotEmpty()) runCatching { dev.litedroid.launcher.tools.ParentServer.start(this) }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                this, screenOnReceiver, android.content.IntentFilter(Intent.ACTION_SCREEN_ON),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    /**
     * TV uyandı: birden fazla profil varsa hangi uygulama açık kalmış olursa olsun "Kim İzliyor?" ekranı açılır,
     * akşamdan kalan profille başkası izlemeye başlamasın.
     */
    private val screenOnReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            dev.litedroid.launcher.data.Profiles.load(this@RemoteKeyService)
            if (dev.litedroid.launcher.data.Profiles.list.value.size < 2) return
            closeMenu(animated = false)
            runCatching {
                startActivity(
                    Intent(this@RemoteKeyService, dev.litedroid.launcher.MainActivity::class.java)
                        .putExtra(dev.litedroid.launcher.MainActivity.EXTRA_PICK_PROFILE, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // Güncelleme bildirimi: başka bir uygulama açıkken sağ altta
    // ------------------------------------------------------------------

    private var announcedUpdate: String? = null

    /** Yeni sürüm bulununca (LiteDroid önde değilse) köşede bir kez haber verir. */
    private fun watchUpdates() {
        lifecycleScope.launch {
            Updater.state.collect { s ->
                val r = (s as? UpdateState.Available)?.release ?: return@collect
                if (announcedUpdate == r.version || launcherInFront || ScoreOverlay.launcherVisible.value) return@collect
                val mode = runCatching { SettingsRepository(this@RemoteKeyService).load().updateMode }.getOrDefault(UpdateMode.AUTO)
                if (mode == UpdateMode.OFF) return@collect
                announcedUpdate = r.version
                showNotice(
                    SleepNotice(
                        tx("LiteDroid ${r.version} çıktı", "LiteDroid ${r.version} is out"),
                        if (mode == UpdateMode.AUTO) tx("Ana ekrana dönünce güncellemek isteyip istemediğin sorulacak.", "You'll be asked to update when you're back on the home screen.")
                        else r.title,
                        icon = "⬆",
                    )
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // Uyku zamanlayıcısı
    // ------------------------------------------------------------------

    private fun onSleepChanged(fromUser: Boolean) {
        handler.removeCallbacks(sleepTick)
        countingDown = false
        announced.clear()
        val remaining = SleepTimer.remainingMs()
        val end = SleepTimer.endAt.value
        if (remaining == null || end == null) {
            if (fromUser) showNotice(SleepNotice(tx("Uyku zamanlayıcısı kapalı", "Sleep timer off"), tx("TV açık kalacak.", "The TV will stay on.")))
            else notice.value = null
            return
        }
        // Zaten geçilmiş eşikler için uyarı gösterme
        WARN_MINUTES.forEach { if (remaining <= it * 60_000L) announced += it }
        if (fromUser) {
            showNotice(
                SleepNotice(
                    tx("Uyku zamanlayıcısı kuruldu", "Sleep timer set"),
                    tx("TV ${SleepTimer.formatRemaining(remaining)} sonra kapanacak (saat ${SleepTimer.clock(end)}).",
                        "The TV turns off in ${SleepTimer.formatRemaining(remaining)} (at ${SleepTimer.clock(end)})."),
                )
            )
        }
        handler.post(sleepTick)
    }

    private fun tickSleep() {
        val remaining = SleepTimer.remainingMs() ?: return
        val end = SleepTimer.endAt.value ?: return
        if (remaining <= 0) {
            goToSleep()
            return
        }
        if (remaining <= 10_000) {
            countingDown = true
            ensureNoticeWindow()
            val sec = ((remaining + 999) / 1000).toInt().coerceIn(1, 10)
            handler.removeCallbacks(hideNotice)
            val cur = notice.value
            if (cur?.countdown != sec) {
                notice.value = SleepNotice(
                    tx("TV kapanıyor", "The TV is turning off"),
                    tx("İptal etmek için kumandada herhangi bir tuşa bas.", "Press any key on the remote to cancel."),
                    countdown = sec,
                    id = cur?.takeIf { it.countdown != null }?.id ?: System.nanoTime(),
                )
            }
        } else {
            WARN_MINUTES.firstOrNull { it !in announced && remaining <= it * 60_000L }?.let { min ->
                announced += min
                showNotice(
                    SleepNotice(
                        tx("TV $min dakika sonra kapanacak", "The TV turns off in $min minutes"),
                        tx("Kapanış saati ${SleepTimer.clock(end)}. Menüden süreyi değiştirebilirsin.",
                            "Off at ${SleepTimer.clock(end)}. Change it from the menu."),
                    )
                )
            }
        }
        handler.postDelayed(sleepTick, if (remaining <= 11_000) 200L else 1_000L)
    }

    private fun goToSleep() {
        Log.i(TAG, "sleep timer finished, going to sleep")
        countingDown = false
        SleepTimer.finished(this)
        notice.value = null
        closeMenu(animated = false)
        // Çalan bir şey varsa önce duraklat (uyanınca kaldığı yerden devam etsin)
        runCatching { if (LiveMediaHub.current.value?.playing == true) LiveMediaHub.playPause() }
        handler.postDelayed({
            val ok = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            Log.i(TAG, "lock screen action: $ok")
        }, 400)
    }

    private fun cancelCountdown() {
        countingDown = false
        SleepTimer.cancel(this) // onChange → "kapalı" bildirimi gösterir
    }

    private fun showNotice(n: SleepNotice) {
        ensureNoticeWindow()
        handler.removeCallbacks(hideNotice)
        notice.value = n
        handler.postDelayed(hideNotice, NOTICE_MS)
    }

    /** Sağ alttaki bildirim penceresi: odak ve dokunma almaz, ilk bildirimde bir kez eklenir. */
    private fun ensureNoticeWindow() {
        if (noticeView != null) return
        val wm = getSystemService(WindowManager::class.java) ?: return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.END or Gravity.BOTTOM }
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@RemoteKeyService)
            setViewTreeSavedStateRegistryOwner(this@RemoteKeyService)
            setContent { LiteDroidTheme { SleepNoticeView(notice.value) } }
        }
        runCatching { wm.addView(view, params) }
            .onSuccess { noticeView = view }
            .onFailure { Log.w(TAG, "notice addView failed: ${it.message}") }
    }

    /**
     * LiteDroid dışında bir varsayılan ana ekran varsa onun paket adı (yönlendirme kapalıysa null).
     * Sonuç 30 sn önbelleklenir; "android" çözümlemesi seçim penceresi demektir, o da yakalanır.
     */
    private fun defaultHome(force: Boolean = false): String? {
        val now = SystemClock.uptimeMillis()
        if (force || now - foreignHomeCheckedAt > 30_000) {
            foreignHomeCheckedAt = now
            val enabled = runCatching { SettingsRepository(this).load().homeRedirect }.getOrDefault(true)
            foreignHome = if (!enabled) null else runCatching {
                val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                val pm = packageManager
                val resolved = pm.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
                // Çözümleme boş dönerse: ana ekran olabilen uygulamalardan en yüksek öncelikli olan (LiteDroid ve ayar yedeği hariç)
                resolved ?: pm.queryIntentActivities(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                    .filter { it.activityInfo.packageName != packageName && it.priority >= 0 }
                    .maxByOrNull { it.priority }?.activityInfo?.packageName
            }.getOrNull()?.takeIf { it != packageName && it != "com.android.tv.settings" }
        }
        return foreignHome
    }

    private fun runInputAction(action: dev.litedroid.launcher.data.InputKeyAction) {
        val inLauncher = launcherInFront || ScoreOverlay.launcherVisible.value
        when (action) {
            dev.litedroid.launcher.data.InputKeyAction.PANEL -> openQuickPanel()
            dev.litedroid.launcher.data.InputKeyAction.MENU ->
                if (menuView != null) closeMenu() else if (inLauncher) openQuickPanel() else openMenu()
            dev.litedroid.launcher.data.InputKeyAction.LAST_APP -> {
                // LiteDroid öndeyse en son uygulama, bir uygulamadaysan ondan önceki
                val target = if (inLauncher) recentApps.firstOrNull() else recentApps.getOrNull(1)
                if (target == null) {
                    showNotice(SleepNotice(tx("Dönülecek uygulama yok", "No app to switch to"), tx("Önce bir iki uygulama aç.", "Open an app or two first."), icon = "↩"))
                    return
                }
                closeMenu(animated = false)
                val intent = packageManager.getLeanbackLaunchIntentForPackage(target) ?: packageManager.getLaunchIntentForPackage(target)
                runCatching { startActivity(intent!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Log.w(TAG, "last app launch failed: ${it.message}") }
            }
            dev.litedroid.launcher.data.InputKeyAction.SCREENSHOT -> {
                closeMenu(animated = false)
                captureScreen(250)
            }
            dev.litedroid.launcher.data.InputKeyAction.HOME -> openLiteDroidHome()
            dev.litedroid.launcher.data.InputKeyAction.OFF -> Unit
        }
    }

    private fun openQuickPanel() {
        closeMenu(animated = false)
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_OPEN_PANEL, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { Log.w(TAG, "panel open failed: ${it.message}") }
    }

    /** LiteDroid ana ekranını açar (MainActivity bunu Home basışı sayar: başa döner). */
    private fun openLiteDroidHome() {
        val now = SystemClock.uptimeMillis()
        if (now - lastRedirectAt < 600) return
        lastRedirectAt = now
        closeMenu()
        runCatching {
            startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setPackage(packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            )
        }.onFailure { Log.w(TAG, "home redirect failed: ${it.message}") }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Kutunun kendi ana ekranı öne geldiyse (açılışta, uygulamadan çıkınca...) LiteDroid'e geç
        val home = defaultHome()
        if (home != null && pkg == home) {
            Log.i(TAG, "$pkg came to front, redirecting to LiteDroid")
            openLiteDroidHome()
            return
        }
        watchForeground(pkg, event.className?.toString())
        if (menuView != null) {
            // Menü açıkken ana ekran öne geldi (Home tuşu, uygulama kapandı…): menü de kapanır
            if (pkg == packageName && event.className?.toString()?.contains("MainActivity") == true) {
                launcherInFront = true
                handler.post { closeMenu(animated = false) }
            }
            return
        }
        if (pkg == packageName) {
            // Kendi ana ekranımız öne geldi mi? (Menü penceresi bu bilgiyi bozmasın diye sınıf adına bakılır)
            if (event.className?.toString()?.contains("MainActivity") == true) launcherInFront = true
        } else if (pkg != "com.android.systemui") {
            launcherInFront = false
        }
    }

    // ------------------------------------------------------------------
    // Uygulama kilidi ve mola hatırlatıcısı
    // ------------------------------------------------------------------

    private val imePackages by lazy {
        runCatching {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.inputMethodList?.map { it.packageName }?.toSet()
        }.getOrNull().orEmpty()
    }

    // Pencere değişimi sık gelir (bazı uygulamalar saniyede birkaç kez): ayarlar her seferinde diskten okunmaz
    private var settingsCache: dev.litedroid.launcher.data.LauncherSettings? = null
    private var settingsCacheAt = 0L

    private fun cachedSettings(): dev.litedroid.launcher.data.LauncherSettings {
        val now = SystemClock.uptimeMillis()
        val c = settingsCache
        if (c != null && now - settingsCacheAt < 5_000) return c
        return SettingsRepository(this).load().also { settingsCache = it; settingsCacheAt = now }
    }

    private fun watchForeground(pkg: String, className: String?) {
        // Klavye ve sistem arayüzü "uygulama değişti" sayılmaz
        if (pkg == "com.android.systemui" || pkg in imePackages) return
        val settings = cachedSettings()
        if (pkg == packageName) {
            if (className?.contains("MainActivity") == true) {
                fgPkg = null
                unlockedPkg = null
                hideLock()
            }
            return
        }
        if (pkg != fgPkg) {
            fgPkg = pkg
            recentApps.remove(pkg)
            recentApps.addFirst(pkg)
            while (recentApps.size > 4) recentApps.removeLast()
            fgSince = System.currentTimeMillis()
            breakNotified = 0
        }
        if (pkg != unlockedPkg) unlockedPkg = null
        // Çocuk profilinde kapalı uygulama ya da süresi dolan uygulama açıldıysa ana ekrana dön
        val child = dev.litedroid.launcher.data.Profiles.activeProfile?.takeIf { it.isChild }
        if (child != null) {
            val P = dev.litedroid.launcher.data.Parental
            if (P.isBlocked(this, child.id, pkg) || P.appTimeUp(this, child.id, pkg)) {
                handler.post { blockApp(child, pkg) }
                return
            }
        }
        if (pkg in settings.lockedApps && settings.lockPin.length == 4 && pkg != unlockedPkg) {
            if (lockedPkg != pkg || lockView == null) showLock(pkg, settings.lockPin)
        } else if (lockView != null && pkg != lockedPkg) {
            hideLock()
        }
    }

    // ------------------------------------------------------------------
    // Ebeveyn denetimi
    // ------------------------------------------------------------------

    private fun tickParental() {
        val P = dev.litedroid.launcher.data.Parental
        val now = SystemClock.elapsedRealtime()
        val dt = if (parentalLast == 0L) 0L else (now - parentalLast).coerceIn(0L, 30_000L)
        parentalLast = now
        dev.litedroid.launcher.data.Profiles.load(this)
        val child = dev.litedroid.launcher.data.Profiles.activeProfile?.takeIf { it.isChild }
        if (child == null) {
            hideTimeUp()
            stopParentalCountdown()
            return
        }
        // Kilit açıldı (ebeveyn süre ekledi ya da kilidi kaldırdı): kilit ekranı kendiliğinden kalkar
        if (timeUpView != null && P.lockReason(this, child.id) == null) {
            hideTimeUp()
            showNotice(SleepNotice(tx("Süren uzatıldı 🎉", "You got more time 🎉"), tx("İyi seyirler, ${child.name}!", "Enjoy, ${child.name}!"), icon = "⏳"))
        }
        if (P.pickerOn) return
        val interactive = getSystemService(android.os.PowerManager::class.java)?.isInteractive ?: true
        // Ekran kapalıyken, ekran koruyucuda ve kilit ekranında süre sayılmaz
        val counting = interactive && !ScoreOverlay.dreaming.value && !P.saverOn && timeUpView == null
        if (counting && dt > 0) P.addUsed(this, child.id, dt, fgPkg ?: if (launcherInFront) packageName else null)

        P.lockReason(this, child.id)?.let { reason ->
            lockChild(child, P.describe(reason, P.rules(this, child.id)))
            return
        }
        // Uygulamanın kendi süresi doldu
        fgPkg?.let { pkg -> if (P.appTimeUp(this, child.id, pkg)) blockApp(child, pkg) }

        val rem = P.remainingMs(this, child.id) ?: return
        val dayKey = "${child.id}|${P.day()}|${P.bonusMin(this, child.id)}"
        if (rem in 60_001L..5 * 60_000L && parentalWarned.add("$dayKey|5")) {
            showNotice(SleepNotice(tx("${child.name}, 5 dakikan kaldı", "${child.name}, 5 minutes left"), tx("Bitirmeye hazırlan 🙂", "Time to wrap up 🙂"), icon = "⏳"))
        }
        if (rem in 15_001L..60_000L && parentalWarned.add("$dayKey|1")) {
            showNotice(SleepNotice(tx("${child.name}, 1 dakikan kaldı", "${child.name}, 1 minute left"), tx("Ekran birazdan kapanacak", "The screen will lock soon"), icon = "⏳"))
        }
        if (rem in 1L..15_000L && counting && parentalWarned.add("$dayKey|0")) {
            // Son saniyeler: son 10 sn'de her saniye ilerleyen geri sayım, tam zamanında kilit
            parentalLockAt = now + rem
            handler.removeCallbacks(parentalCountdown)
            handler.postDelayed(parentalCountdown, (rem - 10_000L).coerceAtLeast(0L))
            handler.removeCallbacks(parentalLockNow)
            handler.postDelayed(parentalLockNow, rem + 300)
        }
    }

    private fun tickParentalCountdown() {
        val left = parentalLockAt - SystemClock.elapsedRealtime()
        if (parentalLockAt == 0L || left <= 0L || timeUpView != null) {
            if (notice.value?.countdown != null) notice.value = null
            return
        }
        val sec = ((left + 999) / 1000).toInt().coerceIn(1, 10)
        ensureNoticeWindow()
        handler.removeCallbacks(hideNotice)
        val cur = notice.value
        if (cur?.countdown != sec) {
            notice.value = SleepNotice(
                tx("Süre doluyor", "Time's almost up"),
                dev.litedroid.launcher.data.Profiles.activeProfile?.name.orEmpty(),
                countdown = sec, icon = "⏳",
                id = cur?.takeIf { it.countdown != null }?.id ?: System.nanoTime(),
            )
        }
        handler.postDelayed(parentalCountdown, ((left - 1) % 1000) + 1)
    }

    private fun stopParentalCountdown() {
        if (parentalLockAt == 0L) return
        parentalLockAt = 0L
        handler.removeCallbacks(parentalCountdown)
        handler.removeCallbacks(parentalLockNow)
        if (notice.value?.countdown != null && !countingDown) notice.value = null
    }

    /**
     * Ebeveyn telefondan ya da TV'den süre ekleyince, kilitleyince ya da açınca beklemeden uygulanır
     * (15 sn'lik sayacı beklemeden).
     */
    private fun watchParental() {
        lifecycleScope.launch {
            var last = -1
            dev.litedroid.launcher.data.Parental.version.collect { v ->
                if (last >= 0 && v != last) handler.post { onParentalChanged() }
                last = v
            }
        }
    }

    private fun onParentalChanged() {
        val P = dev.litedroid.launcher.data.Parental
        val child = dev.litedroid.launcher.data.Profiles.activeProfile?.takeIf { it.isChild } ?: return
        val reason = P.lockReason(this, child.id)
        if (reason == null) {
            if (timeUpView != null) {
                hideTimeUp()
                showNotice(SleepNotice(tx("Süren uzatıldı 🎉", "You got more time 🎉"), tx("İyi seyirler, ${child.name}!", "Enjoy, ${child.name}!"), icon = "⏳"))
            }
            // Geri sayım sürerken ek süre geldiyse geri sayım durur
            if (parentalLockAt != 0L) {
                val rem = P.remainingMs(this, child.id)
                val sinceTick = SystemClock.elapsedRealtime() - parentalLast
                if (rem == null || rem - sinceTick > 15_000L) {
                    stopParentalCountdown()
                    parentalWarned.removeAll { it.startsWith("${child.id}|") }
                }
            }
        } else if (timeUpView == null && reason == dev.litedroid.launcher.data.LockReason.MANUAL && !P.pickerOn) {
            // Ebeveyn "hemen kapat" dedi
            lockChild(child, P.describe(reason, P.rules(this, child.id)))
        }
    }

    /**
     * Çalan durdurulur, her şeyin üstüne kilit ekranı gelir. Altta "Kim İzliyor?" açılır: çalan uygulama
     * arka plana geçip görüntü çözücüyü ve belleği bırakır (eskiden video kilidin altında açık kalıyordu).
     * Kilit penceresi odak almaz; tuşları servis kendisi karşılar, böylece odak hangi pencerede olursa
     * olsun kumanda çalışır.
     */
    private fun lockChild(child: dev.litedroid.launcher.data.Profile, reason: String) {
        if (timeUpView != null) return
        stopParentalCountdown()
        closeMenu(animated = false)
        hideLock()
        pauseMedia()
        val wm = getSystemService(WindowManager::class.java) ?: return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.OPAQUE,
        )
        val P = dev.litedroid.launcher.data.Parental
        timeUpRequested.value = P.pendingRequest(this, child.id) != null
        timeUpChild = child.id
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@RemoteKeyService)
            setViewTreeSavedStateRegistryOwner(this@RemoteKeyService)
            setContent { LiteDroidTheme { TimeUpScreen(child, reason, timeUpRequested.value) } }
        }
        runCatching { wm.addView(view, params) }
            .onSuccess {
                timeUpView = view
                notice.value = null
                handler.removeCallbacks(timeUpAutoLeave)
                handler.postDelayed(timeUpAutoLeave, if (timeUpRequested.value) 20_000 else 60_000)
                openPicker()
            }
            .onFailure {
                // Kilit penceresi açılamadıysa en azından uygulamadan çıkılır
                Log.w(TAG, "time-up addView failed: ${it.message}")
                openPicker()
            }
        Log.i(TAG, "child ${child.id} locked: $reason")
    }

    /** Kilit ekranında kumanda: Tamam süre ister, Geri / Home / diğer tuşlar profil ekranına döner, ses tuşları çalışır. */
    private fun onTimeUpKey(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER -> return false
        }
        if (event.action != KeyEvent.ACTION_UP || event.isCanceled) return true
        val select = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER ||
            event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || event.keyCode == KeyEvent.KEYCODE_BUTTON_A
        val pid = timeUpChild
        if (select && pid != null && !timeUpRequested.value) {
            timeUpRequested.value = true
            dev.litedroid.launcher.data.Parental.request(this, pid)
            handler.removeCallbacks(timeUpAutoLeave)
            handler.postDelayed(timeUpAutoLeave, 20_000)
        } else if (!select) {
            handler.post { leaveToPicker() }
        }
        return true
    }

    private fun hideTimeUp() {
        handler.removeCallbacks(timeUpAutoLeave)
        val v = timeUpView ?: return
        timeUpView = null
        timeUpChild = null
        runCatching { getSystemService(WindowManager::class.java)?.removeView(v) }
    }

    /** Kilitten sonra: "Kim İzliyor?" ekranı (çocuk tekrar giremez, başka profil girebilir). */
    private fun leaveToPicker() {
        hideTimeUp()
        // Kilit ekranından iki kez çıkılmasın (tuş + zamanlayıcı aynı anda)
        val now = SystemClock.uptimeMillis()
        if (now - lastLeaveAt < 1_500) return
        lastLeaveAt = now
        openPicker()
    }

    private fun openPicker() {
        runCatching {
            startActivity(
                Intent(this, dev.litedroid.launcher.MainActivity::class.java)
                    .putExtra(dev.litedroid.launcher.MainActivity.EXTRA_PICK_PROFILE, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        }
    }

    /** Çocuk için kapalı (ya da bugünkü süresi dolmuş) uygulama: ana ekrana dönülür. */
    private fun blockApp(child: dev.litedroid.launcher.data.Profile, pkg: String) {
        val timeUp = dev.litedroid.launcher.data.Parental.appTimeUp(this, child.id, pkg)
        pauseMedia()
        openLiteDroidHome()
        showNotice(SleepNotice(
            if (timeUp) tx("${appLabel(pkg)} için bugünkü süre doldu", "Today's time for ${appLabel(pkg)} is up")
            else tx("${appLabel(pkg)} ${child.name} için kapalı", "${appLabel(pkg)} is off for ${child.name}"),
            tx("Ebeveyninle konuşabilirsin", "You can talk to your parent"),
            icon = "🔒",
        ))
    }

    private fun pauseMedia() {
        runCatching {
            val am = getSystemService(android.media.AudioManager::class.java)
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        }
    }

    private fun appLabel(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private fun showLock(pkg: String, pin: String) {
        hideLock()
        val wm = getSystemService(WindowManager::class.java) ?: return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        val label = appLabel(pkg)
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@RemoteKeyService)
            setViewTreeSavedStateRegistryOwner(this@RemoteKeyService)
            setContent {
                LiteDroidTheme {
                    AppLockScreen(label, pin) {
                        unlockedPkg = pkg
                        hideLock()
                    }
                }
            }
        }
        runCatching { wm.addView(view, params) }
            .onSuccess {
                lockView = view
                lockedPkg = pkg
                Log.i(TAG, "locked $pkg")
            }
            .onFailure { Log.w(TAG, "lock addView failed: ${it.message}") }
    }

    private fun hideLock() {
        val v = lockView ?: return
        lockView = null
        lockedPkg = null
        runCatching { getSystemService(WindowManager::class.java)?.removeView(v) }
    }

    private fun checkBreak() {
        val pkg = fgPkg ?: return
        val minutes = SettingsRepository(this).load().breakMinutes
        if (minutes <= 0) return
        val interactive = getSystemService(android.os.PowerManager::class.java)?.isInteractive ?: true
        // Ekran kapalıyken ya da ekran koruyucu açıkken süre sayılmaz
        if (!interactive || ScoreOverlay.dreaming.value || launcherInFront) {
            fgSince = System.currentTimeMillis()
            breakNotified = 0
            return
        }
        val n = ((System.currentTimeMillis() - fgSince) / (minutes * 60_000L)).toInt()
        if (n > breakNotified) {
            breakNotified = n
            val total = n * minutes
            val time = if (total >= 60) tx("${total / 60} sa ${if (total % 60 > 0) "${total % 60} dk" else ""}", "${total / 60} h ${if (total % 60 > 0) "${total % 60} min" else ""}").trim()
            else tx("$total dakika", "$total minutes")
            showNotice(SleepNotice(
                tx("${appLabel(pkg)} · $time oldu", "${appLabel(pkg)} · $time"),
                tx("Gözlerini dinlendirmek için kısa bir mola vermeye ne dersin?", "How about a short break to rest your eyes?"),
                icon = "☕",
            ))
        }
    }

    /** Telefondan gönderilen yazıyı öndeki uygulamanın odaklı yazı kutusuna yazar. */
    fun typeIntoFocused(text: String): Boolean {
        val node = runCatching { rootInActiveWindow?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull() ?: return false
        if (!node.isEditable) return false
        val args = android.os.Bundle().apply {
            putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        // Yazılanı göstermeyiz (şifre olabilir)
        if (ok) showNotice(SleepNotice(tx("Telefondan yazıldı", "Typed from your phone"), tx("${text.length} karakter", "${text.length} characters"), icon = "📲"))
        return ok
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // Çocuğun kilit ekranı: tuşlar ekrana gider; Home profil seçimine döner
        if (timeUpView != null) return onTimeUpKey(event)
        // Kilit ekranı açıkken: Geri ana ekrana döner, diğer tuşlar PIN ekranına gider
        if (lockView != null) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) {
                    hideLock()
                    performGlobalAction(GLOBAL_ACTION_HOME)
                }
                return true
            }
            if (event.keyCode != KeyEvent.KEYCODE_HOME) return false
        }
        // Son 10 saniye: herhangi bir tuş kapanmayı iptal eder (tuş uygulamaya gitmez)
        if (countingDown && event.action == KeyEvent.ACTION_DOWN) {
            cancelCountdown()
            swallowUpAfterCancel = true
            return true
        }
        if (swallowUpAfterCancel && event.action == KeyEvent.ACTION_UP) {
            swallowUpAfterCancel = false
            return true
        }
        // Kumandadaki Input (TV) tuşu: ayarlardaki işe atanır
        if (event.keyCode == KeyEvent.KEYCODE_TV || event.keyCode == KeyEvent.KEYCODE_TV_INPUT) {
            val action = SettingsRepository(this).load().inputKey
            if (action == dev.litedroid.launcher.data.InputKeyAction.OFF) return false
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) handler.post { runInputAction(action) }
            return true
        }
        // Home'a basıldı: yüzen menü açıksa kapanır (tuş yine ana ekrana gider)
        if (event.keyCode == KeyEvent.KEYCODE_HOME && menuView != null) {
            handler.post { closeMenu(animated = false) }
        }
        // Home: varsayılan ana ekran başkasıysa tuşu yut, LiteDroid'i aç
        if (event.keyCode == KeyEvent.KEYCODE_HOME && event.action == KeyEvent.ACTION_DOWN) {
            Log.i(TAG, "home key seen, default home: ${defaultHome()}")
        }
        if (event.keyCode == KeyEvent.KEYCODE_HOME && defaultHome() != null) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) openLiteDroidHome()
            return true
        }
        val isBack = event.keyCode == KeyEvent.KEYCODE_BACK

        // Menü açıkken: menüyü açan ikinci basışın bırakılması yutulur; sonraki Geri menüyü kapatır,
        // diğer tuşlar menüye gider.
        if (menuView != null) {
            if (!isBack) return false
            if (event.action == KeyEvent.ACTION_UP) {
                if (swallowNextUp) swallowNextUp = false else closeMenu()
            }
            return true
        }

        // Bekleyen tek Geri varken başka bir tuşa basıldıysa önce o Geri'yi gönder (sıra bozulmasın)
        if (!isBack) {
            if (pendingBack && event.action == KeyEvent.ACTION_DOWN) {
                handler.removeCallbacks(sendBackRunnable)
                pendingBack = false
                sendBack()
            }
            return false
        }
        if (SystemClock.uptimeMillis() < passThroughUntil) return false
        if (launcherInFront || ScoreOverlay.launcherVisible.value || ScoreOverlay.dreaming.value) return false

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount > 0) return true
                if (pendingBack) {
                    // İkinci basış: Geri gönderilmez, menü açılır
                    handler.removeCallbacks(sendBackRunnable)
                    pendingBack = false
                    swallowNextUp = true
                    openMenu()
                } else {
                    backDownSeen = true
                }
                return true
            }
            KeyEvent.ACTION_UP -> {
                if (swallowNextUp) {
                    swallowNextUp = false
                    return true
                }
                if (backDownSeen) {
                    backDownSeen = false
                    pendingBack = true
                    handler.postDelayed(sendBackRunnable, DOUBLE_TAP_MS)
                }
                return true
            }
        }
        return false
    }

    private fun openMenu() {
        if (menuView != null) return
        // Kapanma animasyonu sürüyorsa eski pencereyi hemen kaldır
        handler.removeCallbacks(removeMenuRunnable)
        removeMenuRunnable.run()
        val wm = getSystemService(WindowManager::class.java) ?: return
        val settings = SettingsRepository(this).load()
        I18n.lang = settings.language
        ScoresHub.configure(settings)
        ScoresHub.acquire(this, "menu")
        ScoreOverlay.menuOpen.value = true
        val density = resources.displayMetrics.density
        val params = WindowManager.LayoutParams(
            (370 * density).toInt(),
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.END or Gravity.TOP
            dimAmount = 0.25f
        }
        menuVisible.value = false
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@RemoteKeyService)
            setViewTreeSavedStateRegistryOwner(this@RemoteKeyService)
            setContent {
                LiteDroidTheme {
                    FloatingMenu(
                        visible = menuVisible.value,
                        sleepEnd = SleepTimer.endAt.collectAsState().value,
                        onSleep = { minutes ->
                            if (minutes == null) SleepTimer.cancel(this@RemoteKeyService)
                            else SleepTimer.startIn(this@RemoteKeyService, minutes)
                        },
                        onClose = { closeMenu() },
                        onHome = {
                            closeMenu()
                            startActivity(
                                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                                    .setPackage(packageName)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                        onScreenshot = {
                            // Menü kapanıp ekrandan çekilsin diye kısa bekleme
                            closeMenu(animated = false)
                            captureScreen(450)
                        },
                        onAskClaude = {
                            closeMenu()
                            startActivity(
                                Intent(this@RemoteKeyService, MainActivity::class.java)
                                    .putExtra(MainActivity.EXTRA_OPEN_CLAUDE, true)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                    )
                }
            }
        }
        runCatching { wm.addView(view, params) }
            .onSuccess {
                menuView = view
                // Pencere eklendikten sonra görünür yap: sağdan kayarak girsin
                handler.post { menuVisible.value = true }
            }
            .onFailure {
                Log.w(TAG, "menu addView failed: ${it.message}")
                ScoresHub.release("menu")
                ScoreOverlay.menuOpen.value = false
            }
    }

    private var closingView: ComposeView? = null
    private val removeMenuRunnable = Runnable {
        val v = closingView ?: return@Runnable
        closingView = null
        runCatching { getSystemService(WindowManager::class.java)?.removeView(v) }
    }

    /** Menü sağa kayarak çıkar, animasyon bitince pencere kaldırılır. */
    private fun closeMenu(animated: Boolean = true) {
        val v = menuView ?: return
        menuView = null
        menuVisible.value = false
        ScoresHub.release("menu")
        ScoreOverlay.menuOpen.value = false
        handler.removeCallbacks(removeMenuRunnable)
        closingView?.let { old -> runCatching { getSystemService(WindowManager::class.java)?.removeView(old) } }
        closingView = v
        if (animated) handler.postDelayed(removeMenuRunnable, MENU_EXIT_MS) else removeMenuRunnable.run()
    }

    override fun onInterrupt() {
        if (pendingBack) {
            handler.removeCallbacks(sendBackRunnable)
            pendingBack = false
            sendBack()
        }
    }

    // ------------------------------------------------------------------
    // Ekran görüntüsü (Android 11+: erişilebilirlik servisinin ekran görüntüsü yetkisi)
    // ------------------------------------------------------------------

    /** [delayMs] sonra o anki ekranın görüntüsünü alır ve Araçlar → Ekran görüntüleri'ne kaydeder. */
    fun captureScreen(delayMs: Long) {
        handler.postDelayed({ takeShot() }, delayMs)
    }

    private fun takeShot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            showNotice(SleepNotice(tx("Ekran görüntüsü alınamadı", "Couldn't capture"), tx("Android 11 ve üstü gerekir.", "Needs Android 11 or newer."), icon = "📸"))
            return
        }
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                val hb = result.hardwareBuffer
                val bmp = android.graphics.Bitmap.wrapHardwareBuffer(hb, result.colorSpace)?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                hb.close()
                if (bmp == null) {
                    showNotice(SleepNotice(tx("Ekran görüntüsü alınamadı", "Couldn't capture"), "", icon = "📸"))
                    return
                }
                lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val ok = runCatching { dev.litedroid.launcher.tools.ScreenshotStore.save(this@RemoteKeyService, bmp) }.isSuccess
                    bmp.recycle()
                    handler.post {
                        showNotice(
                            if (ok) SleepNotice(tx("Ekran görüntüsü alındı", "Screenshot saved"), tx("Ekstra → Araçlar → Ekran görüntüleri", "Extras → Tools → Screenshots"), icon = "📸")
                            else SleepNotice(tx("Ekran görüntüsü kaydedilemedi", "Couldn't save the screenshot"), "", icon = "📸")
                        )
                    }
                }
            }

            override fun onFailure(errorCode: Int) {
                Log.w(TAG, "screenshot failed: $errorCode")
                showNotice(SleepNotice(tx("Ekran görüntüsü alınamadı", "Couldn't capture"), tx("Kumanda kısayolunu kapatıp yeniden açmak gerekebilir (kod $errorCode).", "You may need to turn the remote shortcut off and on again (code $errorCode)."), icon = "📸"))
            }
        })
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        runCatching { unregisterReceiver(screenOnReceiver) }
        handler.removeCallbacks(parentalTick)
        handler.removeCallbacks(parentalLockNow)
        handler.removeCallbacks(parentalCountdown)
        hideTimeUp()
        handler.removeCallbacks(breakTick)
        hideLock()
        closeMenu(animated = false)
        handler.removeCallbacks(sleepTick)
        SleepTimer.onChange = null
        noticeView?.let { v -> runCatching { getSystemService(WindowManager::class.java)?.removeView(v) } }
        noticeView = null
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LiteDroidRemote"

        /** Çalışan servis (araçlardan ekran görüntüsü istemek için); kapalıysa null. */
        @Volatile var instance: RemoteKeyService? = null
            private set
        /** İki basış arasındaki en uzun süre. Tek Geri de bu kadar gecikmeyle uygulamaya gider. */
        private const val DOUBLE_TAP_MS = 320L
        private const val MENU_EXIT_MS = 260L
        private const val NOTICE_MS = 5_000L
        /** Kapanmaya bu kadar dakika kala sağ altta uyarı. */
        private val WARN_MINUTES = listOf(45, 30, 15, 5)

        const val ADB_ENABLE =
            "adb shell settings put secure enabled_accessibility_services dev.litedroid.launcher/dev.litedroid.launcher.overlay.RemoteKeyService\n" +
                "adb shell settings put secure accessibility_enabled 1"

        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, RemoteKeyService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            return enabled.split(':').any { it.equals(me, ignoreCase = true) }
        }
    }
}
