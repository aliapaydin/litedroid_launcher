package dev.litedroid.launcher.ui

import dev.litedroid.launcher.data.UpdateMode
import dev.litedroid.launcher.data.Profiles
import dev.litedroid.launcher.data.UpdateState
import dev.litedroid.launcher.data.Updater
import dev.litedroid.launcher.data.VoiceListener
import dev.litedroid.launcher.data.GeminiModel
import dev.litedroid.launcher.data.GeminiVoice
import dev.litedroid.launcher.data.WifiSecurity
import dev.litedroid.launcher.data.InputKeyAction
import dev.litedroid.launcher.data.CanvasCities
import dev.litedroid.launcher.data.CanvasStyle
import dev.litedroid.launcher.data.VoiceEngine
import dev.litedroid.launcher.data.AiProvider
import androidx.compose.runtime.collectAsState
import dev.litedroid.launcher.overlay.SleepTimer
import dev.litedroid.launcher.data.Changelog
import androidx.compose.material.icons.filled.List
import dev.litedroid.launcher.overlay.RemoteKeyService
import dev.litedroid.launcher.data.ClaudeModel
import dev.litedroid.launcher.data.League
import dev.litedroid.launcher.overlay.ScoreOverlay
import dev.litedroid.launcher.games.GameScreen
import dev.litedroid.launcher.games.BuiltInGame
import dev.litedroid.launcher.LocalLanguage
import dev.litedroid.launcher.AppLanguage
import android.content.Intent
import dev.litedroid.launcher.tx
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.litedroid.launcher.LauncherViewModel
import dev.litedroid.launcher.data.AnimSpeed
import dev.litedroid.launcher.data.ContentAccess
import dev.litedroid.launcher.data.LauncherApp
import dev.litedroid.launcher.data.LauncherSettings
import dev.litedroid.launcher.data.SaverScene
import dev.litedroid.launcher.data.TextSize
import dev.litedroid.launcher.data.SoundLevel
import dev.litedroid.launcher.data.StoreCatalog
import dev.litedroid.launcher.data.UiLayout
import dev.litedroid.launcher.media.NotificationsHub
import dev.litedroid.launcher.media.Resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class MenuTarget(val app: LauncherApp, val fromDock: Boolean)

private enum class TextTarget { NAME, CITY, CLAUDE_KEY, GEMINI_KEY, CLAUDE_QUESTION, WIFI_SSID, WIFI_PASS, LOCK_PIN, LOCK_VERIFY }

/** PIN doğrulandıktan (ya da belirlendikten) sonra yapılacak kilit işlemi. */
private sealed interface LockAction {
    data class Lock(val pkg: String) : LockAction
    data class Unlock(val pkg: String) : LockAction
    data object ChangePin : LockAction
    data object ClearAll : LockAction
}

private const val CMD_MEDIA =
    "adb shell cmd notification allow_listener dev.litedroid.launcher/dev.litedroid.launcher.media.MediaListenerService"
private const val CMD_KEY = "adb shell am start -n dev.litedroid.launcher/.MainActivity --es claude_key ANAHTAR"
private const val CMD_GEMINI_KEY = "adb shell am start -n dev.litedroid.launcher/.MainActivity --es gemini_key ANAHTAR"
private const val CMD_OVERLAY = "adb shell appops set dev.litedroid.launcher SYSTEM_ALERT_WINDOW allow"
private const val CMD_USAGE = "adb shell appops set dev.litedroid.launcher GET_USAGE_STATS allow"
private const val CMD_SAVER =
    "adb shell pm grant dev.litedroid.launcher android.permission.WRITE_SECURE_SETTINGS\n" +
        "adb shell appops set dev.litedroid.launcher WRITE_SETTINGS allow"

@Composable
fun HomeScreen(vm: LauncherViewModel) {
    val settings = vm.settings
    val motion = remember(settings.animSpeed) { motionFor(settings.animSpeed) }
    val sounds = LocalSounds.current
    LaunchedEffect(settings.soundsEnabled, settings.soundLevel, sounds) {
        sounds?.enabled = settings.soundsEnabled
        sounds?.volume = settings.soundLevel.volume
    }
    // Dil değişince tüm ağaç yeniden çizilsin diye dil de bir CompositionLocal
    CompositionLocalProvider(LocalMotion provides motion, LocalLanguage provides settings.language) {
        HomeContent(vm)
    }
}

@Composable
private fun HomeContent(vm: LauncherViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val motion = LocalMotion.current
    val sounds = LocalSounds.current
    val settings = vm.settings
    val columns = settings.columns
    val modern = settings.layout == UiLayout.MODERN

    val visibleApps = vm.apps
    val hiddenApps = vm.hiddenApps
    val showHidden = vm.showHidden
    val gridApps = remember(visibleApps, hiddenApps, showHidden) {
        if (showHidden) visibleApps + hiddenApps else visibleApps
    }
    val hiddenSet = remember(hiddenApps) { hiddenApps.mapTo(HashSet()) { it.packageName } }

    val requesters = remember { HashMap<String, FocusRequester>() }
    fun requesterFor(pkg: String) = requesters.getOrPut(pkg) { FocusRequester() }

    var focusedPkg by remember { mutableStateOf<String?>(null) }
    var barFocus by remember { mutableStateOf<String?>(null) }
    var dockApp by remember { mutableStateOf<LauncherApp?>(null) }
    var stripFocusedKey by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<MenuTarget?>(null) }
    var movingPkg by remember { mutableStateOf<String?>(null) }
    var panelOpen by remember { mutableStateOf(false) }
    var notifOpen by remember { mutableStateOf(false) }
    var storeOpen by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }
    var changelogOpen by remember { mutableStateOf(false) }
    var usageOpen by remember { mutableStateOf(false) }
    // Profiller: yönetim sayfası ve yetişkin doğrulaması
    var profilesOpen by remember { mutableStateOf(false) }
    var profileGate by remember { mutableStateOf(false) }
    // Ebeveyn denetimi: sayfa ve açık yetişkin profilinin PIN'i
    var parentalOpen by remember { mutableStateOf(false) }
    var parentalGate by remember { mutableStateOf(false) }
    val activeProfileId by Profiles.active.collectAsState()
    val profileList by Profiles.list.collectAsState()
    val activeProfile = profileList.firstOrNull { it.id == activeProfileId }
    val childActive = activeProfile?.isChild == true
    // Çocuk profilinde ayarlar yetişkin PIN'i ister
    var settingsAuthorized by remember { mutableStateOf(false) }
    // Ayarlarda seçili kategori: alt sayfadan (Profiller, Hakkında…) Geri ile dönünce aynı yer
    val settingsTab = remember { mutableIntStateOf(0) }
    var profilesFromSettings by remember { mutableStateOf(false) }
    var aboutFromSettings by remember { mutableStateOf(false) }
    var storeFromSettings by remember { mutableStateOf(false) }
    // Wrapped: arşiv sayfası ve açık gösteri
    var wrappedArchiveOpen by remember { mutableStateOf(false) }
    var wrappedShow by remember { mutableStateOf<dev.litedroid.launcher.wrapped.WeekData?>(null) }
    val wrappedUnseen by dev.litedroid.launcher.wrapped.WrappedEngine.unseen.collectAsState()
    var teamsOpen by remember { mutableStateOf(false) }
    var sleepDialogOpen by remember { mutableStateOf(false) }
    var updateOpen by remember { mutableStateOf(false) }
    var wifiOpen by remember { mutableStateOf(false) }
    var phoneOpen by remember { mutableStateOf(false) }
    var lockAction by remember { mutableStateOf<LockAction?>(null) }
    var weatherAlert by remember { mutableStateOf<String?>(null) }
    val updateState by Updater.state.collectAsState()
    val updateReady = updateState is UpdateState.Available || updateState is UpdateState.NeedsConfirm ||
        updateState is UpdateState.Downloading || updateState is UpdateState.Installing
    val sleepEnd by SleepTimer.endAt.collectAsState()
    var settingsRefocus by remember { mutableIntStateOf(0) }
    var settingsOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var gameOpen by remember { mutableStateOf<BuiltInGame?>(null) }
    var askOpen by remember { mutableStateOf(false) }
    // Kapanış animasyonu sırasında son oyun çizilmeye devam etsin diye ayrı tutulur
    var lastGame by remember { mutableStateOf(BuiltInGame.SNAKE) }
    var gamePickerOpen by remember { mutableStateOf(false) }
    var textTarget by remember { mutableStateOf<TextTarget?>(null) }
    var restoreSignal by remember { mutableIntStateOf(0) }
    /** Wi-Fi, telefon ya da Hakkında hızlı panelden mi açıldı: Geri panele döner. */
    var fromPanel by remember { mutableStateOf(false) }
    /** Ana ekranda odaklı bir öğe var mı (uygulamadan dönünce odak kaybolduysa geri vermek için). */
    val homeHasFocus = remember { mutableStateOf(false) }

    // Tam ekran sayfalar açıkken ana ekran odak alamaz
    // Yazı penceresi de sayfa sayılır: açıkken ana ekran odağı geri almaya çalışmaz
    val pageOpen = vm.pickerOpen || profilesOpen || profileGate || parentalOpen || parentalGate || textTarget != null || storeOpen || aboutOpen || changelogOpen || usageOpen || wrappedArchiveOpen || wrappedShow != null || teamsOpen || sleepDialogOpen || updateOpen || wifiOpen || phoneOpen || vm.updatePrompt != null || vm.updatedTo != null ||
        (vm.updateFullScreen && updateState.inProgress) || settingsOpen || searchOpen || gameOpen != null || askOpen || panelOpen
    val overlayOpen = menuFor != null || panelOpen || notifOpen || gamePickerOpen || pageOpen
    val motionPaused = rememberUpdatedState(overlayOpen || vm.screensaverActive || !settings.wallpaperMotion)

    val focusedIndex = gridApps.indexOfFirst { it.packageName == focusedPkg }
    val focusedApp = gridApps.getOrNull(focusedIndex)
    val heroExpanded = barFocus != null || stripFocusedKey != null || focusedIndex < columns

    // Hızlı gezinirken vitrin her karoda değişmesin diye kısa gecikme
    var shelfApp by remember { mutableStateOf<LauncherApp?>(null) }
    LaunchedEffect(focusedApp) {
        if (focusedApp != null) {
            delay(motion.shelfDelayMs)
            shelfApp = focusedApp
        }
    }

    val strip = remember(shelfApp, vm.played, vm.content, vm.recent, vm.installed) {
        buildStrip(shelfApp, vm.played, vm.content, vm.recent, vm.installed)
    }
    val stripFocusedItem = strip?.items?.firstOrNull { it.key == stripFocusedKey }
    val barApp = if (barFocus?.startsWith("fav_") == true) dockApp else null
    val shelfFocus = remember(stripFocusedItem, barApp, shelfApp) {
        stripFocusedItem?.let { shelfFocusFor(it) }
            ?: barApp?.let { shelfFocusFor(it) }
            ?: shelfApp?.let { shelfFocusFor(it) }
    }

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    fun focusTile(pkg: String?) {
        val target = gridApps.firstOrNull { it.packageName == pkg } ?: gridApps.firstOrNull() ?: return
        runCatching { requesterFor(target.packageName).requestFocus() }
    }

    fun startSafely(intent: Intent, failMessage: String = tx("Bu işlem bu cihazda desteklenmiyor", "This is not supported on this device")): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        toast(failMessage)
        false
    }

    /** Sırayla dener: ilk açılabilen intent başlatılır. */
    fun startFirstWorking(intents: List<Intent>, failMessage: String?): Boolean {
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: Exception) {
            }
        }
        failMessage?.let { toast(it) }
        return false
    }

    fun launchApp(app: LauncherApp) {
        // Açılış sürerken aynı karoya tekrar basmak uygulamayı ikinci kez başlatmaz
        if (!vm.beginLaunch(app)) return
        vm.recordLaunch(app.packageName)
        if (!startSafely(app.launchIntent, tx("${app.label} açılamadı", "Couldn't open ${app.label}"))) vm.endLaunch()
    }

    fun launchStripItem(item: StripItem) {
        when (item) {
            is StripItem.Recent -> launchApp(item.app)
            is StripItem.Played -> {
                // Önce içeriğin kendisini aç (oynatıcıya dön / derin bağlantı), olmazsa uygulamayı
                if (Resume.resume(context, item.item)) vm.recordLaunch(item.item.packageName)
                else item.app?.let { app ->
                    // Uygulamayı sıfırdan aç: arkada kalmış bir oynatıcıya (başka bir videoya) dönmesin
                    vm.recordLaunch(app.packageName)
                    startSafely(
                        Intent(app.launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                        tx("${app.label} açılamadı", "Couldn't open ${app.label}"),
                    )
                }
            }
            is StripItem.Content -> {
                val intent = item.item.intentUri?.let {
                    runCatching { Intent.parseUri(it, Intent.URI_INTENT_SCHEME) }.getOrNull()
                }
                if (intent != null) {
                    vm.recordLaunch(item.item.packageName)
                    startSafely(intent, tx("İçerik açılamadı", "Couldn't open content"))
                } else {
                    item.app?.let { launchApp(it) }
                }
            }
        }
    }

    fun openPlayStore() {
        val intent = StoreCatalog.playStoreIntent(context.packageManager)
        if (intent != null) startSafely(intent, tx("Google Play açılamadı", "Couldn't open Google Play")) else toast(tx("Google Play bu cihazda yok", "Google Play is not on this device"))
    }

    fun findGames() {
        startFirstWorking(
            listOf(
                Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=oyun&c=apps")).setPackage(StoreCatalog.PLAY_PACKAGE),
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=oyun&c=apps")),
            ),
            tx("Google Play açılamadı", "Couldn't open Google Play"),
        )
    }

    // İlk açılışta (Casual) ilk karoya odaklan
    LaunchedEffect(gridApps.isEmpty(), modern) {
        if (!modern && gridApps.isNotEmpty() && focusedPkg == null) {
            delay(80)
            focusTile(null)
        }
    }

    // Katman açılınca "vuuş", kapanınca odağı son kalınan yere geri ver
    var overlayWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(overlayOpen) {
        if (overlayOpen && !overlayWasOpen) sounds?.play(Sfx.OPEN)
        if (!overlayOpen && overlayWasOpen) {
            delay(40)
            if (modern) restoreSignal++ else focusTile(focusedPkg)
        }
        overlayWasOpen = overlayOpen
    }

    // İpucu: uygulamaya uzun basınca açılan menüyü (taşı, gizle, kilitle) çoğu kişi bilmiyor.
    // Uzun basma menüsü hiç açılmadıysa ana ekran açılışlarında en fazla 3 kez, 8 sn gösterilir.
    val tipPrefs = remember { context.getSharedPreferences("litedroid_tips", android.content.Context.MODE_PRIVATE) }
    var showLongPressTip by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val shown = tipPrefs.getInt("longpress_shown", 0)
        if (tipPrefs.getBoolean("longpress_used", false) || shown >= 3) return@LaunchedEffect
        // Çocuk profilinde uygulama menüsü kısıtlı (gizle/kilitle yok): ipucu gösterilmez
        if (dev.litedroid.launcher.data.Profiles.activeProfile?.isChild == true) return@LaunchedEffect
        delay(4_000)
        if (vm.screensaverActive) return@LaunchedEffect
        tipPrefs.edit().putInt("longpress_shown", shown + 1).apply()
        showLongPressTip = true
        delay(8_000)
        showLongPressTip = false
    }
    LaunchedEffect(menuFor != null) {
        if (menuFor != null) {
            showLongPressTip = false
            tipPrefs.edit().putBoolean("longpress_used", true).apply()
        }
    }

    // Bir uygulamadan dönünce odak hiçbir yerde değilse (uygulama listesi değişti, karo yeniden
    // oluştu...) en son kalınan karoya döner; iki düzende de
    LaunchedEffect(vm.resumeCount) {
        if (vm.resumeCount <= 1) return@LaunchedEffect
        delay(150)
        if (!homeHasFocus.value && !overlayOpen) {
            if (modern) restoreSignal++ else focusTile(focusedPkg)
        }
    }

    // Arayüz değişince odağı yeni düzene taşı
    LaunchedEffect(modern) {
        delay(120)
        if (modern) restoreSignal++ else focusTile(focusedPkg)
    }

    // Ana ekrandayken Home'a basılınca başa dön
    LaunchedEffect(vm.homeSignal) {
        if (vm.homeSignal == 0) return@LaunchedEffect
        wrappedShow = null
        wrappedArchiveOpen = false
        profilesFromSettings = false
        aboutFromSettings = false
        storeFromSettings = false
        fromPanel = false
        settingsTab.intValue = 0
        profilesOpen = false
        profileGate = false
        parentalOpen = false
        parentalGate = false
        menuFor = null
        panelOpen = false
        notifOpen = false
        storeOpen = false
        aboutOpen = false
        changelogOpen = false
        usageOpen = false
        teamsOpen = false
        settingsOpen = false
        searchOpen = false
        gameOpen = null
        gamePickerOpen = false
        if (askOpen) vm.stopClaude()
        askOpen = false
        textTarget = null
        movingPkg = null
        stripFocusedKey = null
        barFocus = null
        if (!modern) {
            focusedPkg = gridApps.firstOrNull()?.packageName
            runCatching { gridState.animateScrollToItem(0) }
            focusTile(null)
        }
    }

    // Telefondan "TV'de aç" ile bağlantı geldi: tarayıcı açılır (adres BrowserLaunch'ta bekler)
    LaunchedEffect(vm.openBrowserSignal) {
        if (vm.openBrowserSignal == 0) return@LaunchedEffect
        menuFor = null
        panelOpen = false
        notifOpen = false
        settingsOpen = false
        phoneOpen = false
        wifiOpen = false
        askOpen = false
        lastGame = BuiltInGame.BROWSER
        gameOpen = BuiltInGame.BROWSER
    }

    // Kumandadaki Input tuşu: hızlı panel açılır, açıksa kapanır
    LaunchedEffect(vm.openPanelSignal) {
        if (vm.openPanelSignal == 0) return@LaunchedEffect
        if (panelOpen) {
            panelOpen = false
            return@LaunchedEffect
        }
        menuFor = null
        notifOpen = false
        settingsOpen = false
        gameOpen = null
        askOpen = false
        textTarget = null
        panelOpen = true
    }

    // Sabah hava uyarısı: 06-12 arası, gün içinde yağış bekleniyorsa günde bir kez
    LaunchedEffect(vm.weather, settings.morningWeather) {
        val text = vm.weather?.alertText ?: return@LaunchedEffect
        if (!settings.morningWeather || !settings.weatherEnabled) return@LaunchedEffect
        val now = java.time.LocalDateTime.now()
        if (now.hour !in 6..11) return@LaunchedEffect
        val prefs = context.getSharedPreferences("litedroid_morning", android.content.Context.MODE_PRIVATE)
        val today = now.toLocalDate().toString()
        if (prefs.getString("shown", null) == today) return@LaunchedEffect
        prefs.edit().putString("shown", today).apply()
        kotlinx.coroutines.delay(2_500)
        weatherAlert = text
        kotlinx.coroutines.delay(15_000)
        weatherAlert = null
    }

    // Yüzen menüden "Claude'a sor" seçildi
    LaunchedEffect(vm.openClaudeSignal) {
        if (vm.openClaudeSignal == 0) return@LaunchedEffect
        menuFor = null
        panelOpen = false
        notifOpen = false
        storeOpen = false
        aboutOpen = false
        changelogOpen = false
        usageOpen = false
        teamsOpen = false
        settingsOpen = false
        searchOpen = false
        gameOpen = null
        askOpen = true
    }

    // Launcher'da Geri tuşu uygulamadan çıkmaz: önce katmanları kapatır, sonra başa döner
    BackHandler {
        sounds?.play(Sfx.BACK)
        when {
            textTarget != null -> {
                textTarget = null
                lockAction = null
            }
            wrappedShow != null -> wrappedShow = null
            parentalOpen -> {
                parentalOpen = false
                settingsOpen = true
            }
            wrappedArchiveOpen -> {
                wrappedArchiveOpen = false
                settingsOpen = true
            }
            // Hızlı panelden açılan ekranlar Geri ile panele döner (ana ekrana değil)
            wifiOpen -> {
                wifiOpen = false
                if (fromPanel) panelOpen = true
                fromPanel = false
            }
            phoneOpen -> {
                phoneOpen = false
                if (fromPanel) panelOpen = true
                fromPanel = false
            }
            gameOpen != null -> gameOpen = null
            askOpen && vm.voiceState != VoiceListener.State.IDLE -> vm.cancelVoice()
            askOpen -> {
                vm.stopClaude()
                askOpen = false
            }
            gamePickerOpen -> gamePickerOpen = false
            movingPkg != null -> movingPkg = null
            aboutOpen -> {
                aboutOpen = false
                if (aboutFromSettings) settingsOpen = true
                else if (fromPanel) panelOpen = true
                aboutFromSettings = false
                fromPanel = false
            }
            vm.updatedTo != null -> vm.updatedShown()
            vm.updatePrompt != null -> vm.dismissUpdatePrompt()
            vm.updateFullScreen && (updateState.inProgress || updateState is UpdateState.Failed) -> vm.updateFullScreen = false
            updateOpen -> updateOpen = false
            sleepDialogOpen -> {
                sleepDialogOpen = false
                settingsRefocus++
            }
            teamsOpen -> {
                teamsOpen = false
                settingsOpen = true
            }
            usageOpen -> {
                usageOpen = false
                settingsOpen = true
            }
            changelogOpen -> {
                changelogOpen = false
                settingsRefocus++
            }
            settingsOpen -> settingsOpen = false
            searchOpen -> searchOpen = false
            storeOpen -> {
                storeOpen = false
                if (storeFromSettings) settingsOpen = true
                storeFromSettings = false
            }
            menuFor != null -> menuFor = null
            notifOpen -> notifOpen = false
            panelOpen -> panelOpen = false
            modern -> vm.onHomePressed()
            else -> scope.launch {
                gridState.animateScrollToItem(0)
                focusTile(null)
            }
        }
    }

    // Animasyon değerleri State olarak tutulur ve çizim/yerleşim aşamasında okunur
    val dimState = animateFloatAsState(
        targetValue = when {
            usageOpen || teamsOpen || wrappedArchiveOpen || wrappedShow != null -> 0.96f
            storeOpen || settingsOpen || searchOpen -> 0.78f
            overlayOpen -> 0.55f
            else -> 0f
        },
        animationSpec = tween(motion.ms(300)),
        label = "dim",
    )
    val heroState = animateFloatAsState(
        targetValue = if (heroExpanded) 1f else 0f,
        animationSpec = tween(motion.ms(450), easing = FastOutSlowInEasing),
        label = "hero",
    )

    BoxWithConstraints(Modifier.fillMaxSize().onFocusChanged { homeHasFocus.value = it.hasFocus }) {
        val heroMax = maxHeight * 0.46f

        // ---------- Arka katman: Casual ya da Modern (menü açılınca bir kez bulanıklaşır) ----------
        Box(Modifier.fillMaxSize()) {
            if (modern) {
                ModernHome(
                    vm = vm,
                    enabled = !pageOpen,
                    paused = { motionPaused.value },
                    restoreSignal = restoreSignal,
                    onLaunchApp = { launchApp(it) },
                    onAppMenu = { menuFor = MenuTarget(it, fromDock = false) },
                    onLaunchStrip = { launchStripItem(it) },
                    onGetFromPlay = { startFirstWorking(StoreCatalog.playIntents(it), tx("Google Play açılamadı", "Couldn't open Google Play")) },
                    onOpenPlayStore = { openPlayStore() },
                    onFindGames = { findGames() },
                    onPlayGame = {
                        lastGame = it
                        gameOpen = it
                    },
                    onSearch = { searchOpen = true },
                    onAskClaude = { askOpen = true },
                    onNotifications = { notifOpen = true },
                    onQuickSettings = { panelOpen = true },
                    onProfile = { vm.openPicker(forced = false) },
                )
            } else {
                AnimatedWallpaper(
                    wallpaper = vm.wallpaper,
                    accent = shelfFocus?.app?.accent,
                    paused = { motionPaused.value },
                )
                TopShelf(
                    style = vm.shelfStyle,
                    focus = shelfFocus,
                    strip = strip,
                    heroHeight = heroMax,
                    fraction = { heroState.value },
                    paused = { motionPaused.value },
                    stripEnabled = !pageOpen,
                    userName = settings.userName,
                    onStripFocus = { item ->
                        stripFocusedKey = item.key
                        barFocus = null
                    },
                    onStripSelect = { launchStripItem(it) },
                )

                Column(Modifier.fillMaxSize()) {
                    TopBar(
                        userName = settings.userName,
                        showGreeting = settings.showGreeting,
                        favorites = vm.favorites,
                        enabled = !pageOpen,
                        onProfile = { vm.openPicker(forced = false) },
                        onSettings = { panelOpen = true },
                        onBarFocus = { key, app ->
                            barFocus = key
                            dockApp = app
                            stripFocusedKey = null
                        },
                        onFavoriteSelect = { launchApp(it) },
                        onFavoriteLongPress = { menuFor = MenuTarget(it, fromDock = true) },
                        onAskClaude = { askOpen = true },
                        onWrapped = if (wrappedUnseen != null) ({ notifOpen = true }) else null,
                    )
                    // Vitrin yüksekliği yerleşim aşamasında okunur (yeniden oluşturma yok)
                    Spacer(
                        Modifier.layout { measurable, constraints ->
                            val h = (heroMax.toPx() * heroState.value).roundToInt()
                            val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, h))
                            layout(placeable.width, h) { placeable.place(0, 0) }
                        }
                    )

                    if (gridApps.isEmpty()) {
                        Text(
                            text = if (vm.loading) tx("Uygulamalar yükleniyor…", "Loading apps…") else tx("Gösterilecek uygulama yok", "No apps to show"),
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 16.sp,
                            modifier = Modifier.padding(horizontal = 64.dp, vertical = 24.dp),
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            state = gridState,
                            contentPadding = PaddingValues(start = 64.dp, end = 64.dp, top = 28.dp, bottom = 96.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (columns >= 6) 26.dp else 34.dp),
                            verticalArrangement = Arrangement.spacedBy(26.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(gridApps, key = { _, app -> app.packageName }) { index, app ->
                                AppTile(
                                    app = app,
                                    dimmed = app.packageName in hiddenSet,
                                    moving = movingPkg == app.packageName,
                                    focusRequester = requesterFor(app.packageName),
                                    columns = columns,
                                    index = index,
                                    total = gridApps.size,
                                    onFocused = {
                                        focusedPkg = app.packageName
                                        barFocus = null
                                        stripFocusedKey = null
                                    },
                                    onSelect = { launchApp(app) },
                                    onLongPress = { menuFor = MenuTarget(app, fromDock = false) },
                                    onMove = { delta ->
                                        val newIndex = vm.move(app.packageName, delta)
                                        if (newIndex >= 0) scope.launch {
                                            val visible = gridState.layoutInfo.visibleItemsInfo
                                            if (visible.none { it.index == newIndex }) {
                                                gridState.animateScrollToItem((newIndex - columns).coerceAtLeast(0))
                                            }
                                        }
                                    },
                                    onMoveDone = { movingPkg = null },
                                    modifier = Modifier.animateItem(),
                                    enabled = !pageOpen,
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---------- Ön katman: karartma + cam menüler ----------
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = dimState.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .background(Color(0xFF05060C))
        )

        menuFor?.let { target ->
            val app = target.app
            val isHidden = app.packageName in hiddenSet
            val isFavorite = vm.isFavorite(app.packageName)
            key(app.packageName, target.fromDock) {
                GlassMenu(
                    title = app.label,
                    subtitle = if (target.fromDock) tx("Favori uygulama", "Favorite app") else (app.category ?: app.packageName),
                    header = {
                        AppArt(
                            app,
                            Modifier
                                .width(120.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    },
                    items = buildList {
                        add(MenuItem(tx("Aç", "Open"), Icons.Filled.PlayArrow) {
                            menuFor = null
                            launchApp(app)
                        })
                        if (target.fromDock) {
                            add(MenuItem(tx("Sola taşı", "Move left"), Icons.AutoMirrored.Filled.KeyboardArrowLeft) {
                                vm.moveFavorite(app.packageName, -1)
                            })
                            add(MenuItem(tx("Sağa taşı", "Move right"), Icons.AutoMirrored.Filled.KeyboardArrowRight) {
                                vm.moveFavorite(app.packageName, 1)
                            })
                            add(MenuItem(tx("Favorilerden çıkar", "Remove from favorites"), Icons.Filled.FavoriteBorder) {
                                vm.toggleFavorite(app.packageName)
                                menuFor = null
                            })
                        } else {
                            add(
                                MenuItem(
                                    if (isFavorite) tx("Favorilerden çıkar", "Remove from favorites") else tx("Favorilere ekle", "Add to favorites"),
                                    if (isFavorite) Icons.Filled.FavoriteBorder else Icons.Filled.Favorite,
                                ) {
                                    if (!vm.toggleFavorite(app.packageName)) {
                                        toast(tx("En fazla ${LauncherSettings.MAX_FAVORITES} favori eklenebilir", "You can add up to ${LauncherSettings.MAX_FAVORITES} favorites"))
                                    }
                                    menuFor = null
                                }
                            )
                            if (!isHidden) {
                                if (!modern) {
                                    add(MenuItem(tx("Taşı", "Move"), Icons.Filled.Edit) {
                                        movingPkg = app.packageName
                                        menuFor = null
                                    })
                                }
                                if (!childActive) add(MenuItem(tx("Gizle", "Hide"), Icons.Filled.Clear) {
                                    vm.setHidden(app.packageName, true)
                                    menuFor = null
                                })
                            } else if (!childActive) {
                                add(MenuItem(tx("Ana ekranda göster", "Show on home screen"), Icons.Filled.Done) {
                                    vm.setHidden(app.packageName, false)
                                    menuFor = null
                                })
                            }
                        }
                        // Çocuk profilinde kilit, uygulama bilgisi ve kaldırma yok
                        if (app.packageName != context.packageName && !childActive) {
                            val locked = app.packageName in settings.lockedApps
                            add(MenuItem(if (locked) tx("Kilidi kaldır", "Remove lock") else tx("Kilitle (PIN)", "Lock with PIN"), Icons.Filled.Lock) {
                                menuFor = null
                                when {
                                    locked -> {
                                        lockAction = LockAction.Unlock(app.packageName)
                                        textTarget = TextTarget.LOCK_VERIFY
                                    }
                                    settings.lockPin.length != 4 -> {
                                        lockAction = LockAction.Lock(app.packageName)
                                        textTarget = TextTarget.LOCK_PIN
                                    }
                                    else -> {
                                        vm.updateSettings { it.copy(lockedApps = it.lockedApps + app.packageName) }
                                        toast(tx("${app.label} kilitlendi. Açılınca PIN sorulacak.", "${app.label} is locked. The PIN will be asked when it opens."))
                                        if (!vm.remoteShortcutEnabled()) toast(tx("Kilit için kumanda kısayolu (erişilebilirlik) açık olmalı", "The lock needs the remote shortcut (accessibility) on"))
                                    }
                                }
                            })
                        }
                        if (!childActive) add(MenuItem(tx("Uygulama bilgisi", "App info"), Icons.Filled.Info) {
                            menuFor = null
                            startSafely(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                            )
                        })
                        if (!target.fromDock && !childActive) {
                            add(MenuItem(tx("Kaldır", "Uninstall"), Icons.Filled.Delete, destructive = true) {
                                menuFor = null
                                startSafely(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")))
                            })
                        }
                    },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        // Çan menüsü: şimdilik yalnızca "izlemeye devam et" (yarım kalan videolar)
        if (notifOpen) {
            LaunchedEffect(Unit) { vm.markContinueSeen() }
            val byPkg = remember(vm.installed) { vm.installed.associateBy { it.packageName } }
            val items = vm.played.take(7)
            val updateItem = updateState.releaseOrNull()?.takeIf { updateState !is UpdateState.Failed || vm.settings.updateMode == UpdateMode.AUTO }
            val wrappedItem = wrappedUnseen?.let { start ->
                MenuItem(
                    tx("LiteDroid Wrapped hazır!", "Your LiteDroid Wrapped is ready!"), Icons.Filled.Star, special = true,
                    subtitle = tx("Geçen haftanın özeti · izlemek için Tamam", "Last week's recap · press OK to watch"),
                ) {
                    notifOpen = false
                    dev.litedroid.launcher.wrapped.WrappedEngine.week(context, start)?.let { wrappedShow = it }
                }
            }
            GlassMenu(
                title = tx("İzlemeye devam et", "Continue watching"),
                subtitle = when {
                    !vm.mediaAccess -> tx("Medya geçmişi izni kapalı", "Media history access is off")
                    items.isEmpty() -> tx("Yarım kalan video yok", "Nothing to continue")
                    else -> tx("${items.size} yarım kalan video", "${items.size} unfinished videos")
                },
                items = listOfNotNull(wrappedItem) + listOfNotNull(updateItem?.let { r ->
                    val s = updateState
                    if (s.inProgress) {
                        val pct = (s as? UpdateState.Downloading)?.progress?.let { " %${(it * 100).toInt()}" } ?: ""
                        MenuItem(tx("Güncelleniyor: v${r.version}$pct · tam ekran", "Updating to v${r.version}$pct · full screen"), Icons.Filled.Refresh) {
                            notifOpen = false
                            vm.updateFullScreen = true
                        }
                    } else {
                        MenuItem(tx("Yeni sürüm: v${r.version} · yenilikleri gör", "New version: v${r.version} · see what's new"), Icons.Filled.Refresh) {
                            notifOpen = false
                            if (s is UpdateState.Available && vm.settings.updateMode == UpdateMode.AUTO) vm.showUpdatePrompt(r) else updateOpen = true
                        }
                    }
                }) + when {
                    !vm.mediaAccess -> listOf(
                        MenuItem(tx("İzni aç (Ayarlar → Medya geçmişi)", "Enable access (Settings → Media history)"), Icons.Filled.Lock) {
                            notifOpen = false
                            settingsOpen = true
                        }
                    )
                    items.isEmpty() -> listOf(MenuItem(tx("Kapat", "Close"), Icons.Filled.Done) { notifOpen = false })
                    else -> items.map { p ->
                        val app = byPkg[p.packageName]
                        val left = if (p.duration > 0 && p.position > 0) {
                            val m = ((p.duration - p.position) / 60_000).coerceAtLeast(1)
                            tx("$m dk kaldı", "$m min left")
                        } else null
                        val source = listOfNotNull(app?.label, left).joinToString(" · ")
                        val label = when {
                            p.anonymous -> "${app?.label ?: p.title}  ·  " + tx("kaldığın yerden", "where you left off")
                            source.isEmpty() -> p.title
                            else -> "${p.title}  ·  $source"
                        }
                        MenuItem(label, Icons.Filled.PlayArrow) {
                            notifOpen = false
                            launchStripItem(StripItem.Played(p, app))
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 64.dp, end = 120.dp),
            )
        }

        AnimatedVisibility(
            visible = panelOpen,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            QuickPanel(
                vm = vm,
                tiles = buildList {
                    add(QuickTile("sound", tx("Ses efektleri", "Sound effects"), if (settings.soundsEnabled) tx("Açık", "On") else tx("Kapalı", "Off"), QuickIcons.sound, active = settings.soundsEnabled) {
                        vm.updateSettings { it.copy(soundsEnabled = !it.soundsEnabled) }
                    })
                    if (!childActive) add(QuickTile(
                        "scores", tx("Yüzen skor", "Floating scores"),
                        when {
                            !settings.floatingScores -> tx("Kapalı", "Off")
                            vm.overlayAllowed() -> tx("Açık", "On")
                            else -> tx("İzin gerekli", "Permission needed")
                        },
                        QuickIcons.scores, active = settings.floatingScores,
                    ) {
                        val turnOn = !settings.floatingScores
                        vm.updateSettings { it.copy(floatingScores = turnOn) }
                        if (turnOn && !vm.overlayAllowed()) toast(tx("Önce izin ver: Ayarlar → Canlı skorlar", "Grant permission first: Settings → Live scores"))
                    })
                    add(QuickTile(
                        "sleep", tx("Uyku", "Sleep"),
                        sleepEnd?.let { SleepTimer.clock(it) } ?: tx("Kapalı", "Off"),
                        Icons.Filled.DateRange, active = sleepEnd != null,
                    ) {
                        val current = if (sleepEnd != null) (SleepTimer.totalMs / 60_000L).toInt() else null
                        val presets = listOf(30, 60, 90)
                        val next = when (val i = presets.indexOf(current)) {
                            -1 -> if (current == null) presets.first() else null
                            presets.lastIndex -> null
                            else -> presets[i + 1]
                        }
                        if (next == null) SleepTimer.cancel(context) else SleepTimer.startIn(context, next)
                    })
                    if (!childActive) add(QuickTile("weather", tx("Hava durumu", "Weather"), if (settings.weatherEnabled) tx("Açık", "On") else tx("Kapalı", "Off"), QuickIcons.weather, active = settings.weatherEnabled) {
                        vm.updateSettings { it.copy(weatherEnabled = !it.weatherEnabled) }
                    })
                    // Çocuklar gizli uygulamaları göremez
                    if (!childActive) add(QuickTile(
                        "hidden", tx("Gizli uygulamalar", "Hidden apps"),
                        if (showHidden) tx("Gösteriliyor", "Shown") else tx("${hiddenApps.size} gizli", "${hiddenApps.size} hidden"),
                        QuickIcons.hidden, active = showHidden,
                    ) { vm.toggleShowHidden() })
                    // Arayüz ve animasyon ayarları Ayarlar → Görünüm'de; Casual'da vitrin stili burada kalır
                    if (!modern) {
                        add(QuickTile("shelf", tx("Vitrin", "Showcase"), vm.shelfStyle.label, QuickIcons.showcase, active = true) { vm.cycleShelfStyle() })
                    }
                },
                actions = listOfNotNull(
                    QuickAction(if (childActive) tx("Benim ayarlarım", "My settings") else tx("Tüm ayarlar", "All settings"), QuickIcons.settings) {
                        panelOpen = false
                        settingsOpen = true
                    },
                    if (childActive) null else QuickAction(tx("Misafir Wi-Fi", "Guest Wi-Fi"), QuickIcons.weather) {
                        panelOpen = false
                        fromPanel = true
                        wifiOpen = true
                    },
                    if (childActive) null else QuickAction(tx("Telefondan gönder", "Send from phone"), QuickIcons.sound) {
                        panelOpen = false
                        fromPanel = true
                        phoneOpen = true
                    },
                    QuickAction(tx("Hakkında", "About"), QuickIcons.about) {
                        panelOpen = false
                        fromPanel = true
                        aboutOpen = true
                    },
                ),
            )
        }

        // Dahili oyun seçici (Casual'da hızlı ayarlardan açılır)
        if (gamePickerOpen) {
            GlassMenu(
                title = tx("Oyunlar ve araçlar", "Games and tools"),
                subtitle = tx("Kumandayla oynanır", "Played with the remote"),
                items = BuiltInGame.entries.map { g ->
                    val storyLocked = g == BuiltInGame.STORY && settings.geminiKey.isBlank()
                    MenuItem((if (g.isTool) "🛠 " else if (storyLocked) "🔒 " else "") + "${g.title}  ·  " + (if (storyLocked) tx("Gemini anahtarı gerekli", "Needs a Gemini key") else g.description), Icons.Filled.PlayArrow) {
                        gamePickerOpen = false
                        lastGame = g
                        gameOpen = g
                    }
                },
                modifier = Modifier
                    .padding(20.dp)
                    .fillMaxHeight(),
            )
        }

        AnimatedVisibility(
            visible = gameOpen != null,
            enter = fadeIn() + slideInVertically { it / 10 },
            exit = fadeOut(),
        ) {
            key(lastGame) { GameScreen(lastGame, onExit = { gameOpen = null }) }
        }

        AnimatedVisibility(
            visible = storeOpen,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 },
        ) {
            StoreScreen(
                installed = vm.installed,
                onLaunch = { app -> launchApp(app) },
                onGetFromPlay = { app -> startFirstWorking(StoreCatalog.playIntents(app), tx("Google Play açılamadı", "Couldn't open Google Play")) },
                onOpenPlayStore = { openPlayStore() },
            )
        }

        AnimatedVisibility(
            visible = searchOpen,
            enter = fadeIn() + slideInVertically { -it / 8 },
            exit = fadeOut() + slideOutVertically { -it / 8 },
        ) {
            SearchScreen(
                apps = vm.apps,
                enabled = searchOpen,
                onLaunchApp = {
                    searchOpen = false
                    launchApp(it)
                },
                onAppMenu = { menuFor = MenuTarget(it, fromDock = false) },
                onGetFromPlay = { startFirstWorking(StoreCatalog.playIntents(it), tx("Google Play açılamadı", "Couldn't open Google Play")) },
            )
        }

        // Çocuk profili: ayarlar, mağaza ve tarayıcı ebeveyn kurallarına bağlı
        LaunchedEffect(settingsOpen) { if (!settingsOpen) settingsAuthorized = false }
        LaunchedEffect(storeOpen, activeProfileId) {
            if (storeOpen && childActive && !dev.litedroid.launcher.data.Parental.rules(context, activeProfileId).store) {
                storeOpen = false
                toast(tx("Uygulama mağazası bu profilde kapalı", "The app store is off for this profile"))
            }
        }
        LaunchedEffect(gameOpen, activeProfileId) {
            if (gameOpen == BuiltInGame.BROWSER && childActive && !dev.litedroid.launcher.data.Parental.rules(context, activeProfileId).browser) {
                gameOpen = null
                toast(tx("Tarayıcı bu profilde kapalı", "The browser is off for this profile"))
            }
        }
        // Çocuk profilinde PIN sorulmaz: çocuğa özel renkli ayarlar açılır
        AnimatedVisibility(
            visible = settingsOpen && childActive,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 },
        ) {
            KidSettingsScreen(
                vm = vm,
                onClose = { settingsOpen = false },
                onSwitchProfile = {
                    settingsOpen = false
                    vm.openPicker(forced = false)
                },
                onAvatar = {
                    settingsOpen = false
                    lastGame = BuiltInGame.AVATAR
                    gameOpen = BuiltInGame.AVATAR
                },
                onWrapped = {
                    settingsOpen = false
                    wrappedArchiveOpen = true
                },
            )
        }
        AnimatedVisibility(
            visible = settingsOpen && !childActive,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 },
        ) {
            SettingsScreen(
                entries = settingsEntries(
                    vm = vm,
                    settings = settings,
                    sleepEnd = sleepEnd,
                    onSleepPreset = { minutes ->
                        if (minutes == null) SleepTimer.cancel(context) else SleepTimer.startIn(context, minutes)
                        if (!vm.remoteShortcutEnabled()) toast(tx("Kapanma için kumanda kısayolunu aç: komut sol panelde", "Turn on the remote shortcut for this: the command is in the left panel"))
                    },
                    onSleepAt = { sleepDialogOpen = true },
                    onEditName = { textTarget = TextTarget.NAME },
                    onEditCity = { textTarget = TextTarget.CITY },
                    onEditClaudeKey = { textTarget = TextTarget.CLAUDE_KEY },
                    onEditGeminiKey = { textTarget = TextTarget.GEMINI_KEY },
                    onOpenClaude = {
                        settingsOpen = false
                        askOpen = true
                    },
                    onRemoteShortcut = {
                        if (!startFirstWorking(listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)), null)) {
                            toast(tx("Komut sol panelde", "The command is in the left panel"))
                        }
                    },
                    onGames = {
                        settingsOpen = false
                        gamePickerOpen = true
                    },
                    onTestVoice = { vm.testVoice { toast(it) } },
                    onWifiQr = { wifiOpen = true },
                    onEditWifi = { textTarget = TextTarget.WIFI_SSID },
                    onPhoneSend = { phoneOpen = true },
                    onLockPin = {
                        if (settings.lockPin.length == 4) {
                            lockAction = LockAction.ChangePin
                            textTarget = TextTarget.LOCK_VERIFY
                        } else textTarget = TextTarget.LOCK_PIN
                    },
                    onClearLocks = {
                        if (settings.lockPin.length == 4) {
                            lockAction = LockAction.ClearAll
                            textTarget = TextTarget.LOCK_VERIFY
                        }
                    },
                    onOpenStory = {
                        settingsOpen = false
                        lastGame = BuiltInGame.STORY
                        gameOpen = BuiltInGame.STORY
                    },
                    onFloatingScores = {
                        val turnOn = !settings.floatingScores
                        vm.updateSettings { it.copy(floatingScores = turnOn) }
                        if (turnOn && !ScoreOverlay.canDraw(context)) {
                            toast(tx("Önce izin ver: komut sol panelde", "Grant the permission first: the command is in the left panel"))
                        }
                    },
                    onOpenStore = {
                        settingsOpen = false
                        storeFromSettings = true
                        storeOpen = true
                    },
                    onOpenAbout = {
                        settingsOpen = false
                        aboutFromSettings = true
                        aboutOpen = true
                    },
                    onChangelog = { changelogOpen = true },
                    onUpdates = {
                        val s = Updater.state.value
                        if (s is UpdateState.Available && settings.updateMode == UpdateMode.AUTO) vm.showUpdatePrompt(s.release) else updateOpen = true
                    },
                    onCheckUpdates = {
                        toast(tx("Güncelleme denetleniyor…", "Checking for updates…"))
                        vm.checkForUpdateNow { r ->
                            if (r != null && settings.updateMode == UpdateMode.AUTO && Updater.state.value is UpdateState.Available) vm.showUpdatePrompt(r)
                            else if (r != null) updateOpen = true
                            else if (Updater.state.value is UpdateState.UpToDate) toast(tx("LiteDroid güncel (v${Updater.currentVersion(context)})", "LiteDroid is up to date (v${Updater.currentVersion(context)})"))
                            else updateOpen = true
                        }
                    },
                    onTeams = {
                        settingsOpen = false
                        teamsOpen = true
                    },
                    onUsageReport = {
                        settingsOpen = false
                        usageOpen = true
                    },
                    onWrapped = {
                        settingsOpen = false
                        wrappedArchiveOpen = true
                    },
                    onProfiles = { profileGate = true },
                    onParental = { parentalGate = true },
                    onAndroidSettings = { startSafely(Intent(Settings.ACTION_SETTINGS)) },
                    onMediaAccess = {
                        if (vm.mediaAccess) toast(tx("Medya geçmişi izni açık", "Media history permission is on"))
                        else if (!startFirstWorking(listOf(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)), null)) {
                            toast(tx("Bu izin adb ile verilir, komut sol panelde", "This permission is granted via adb; the command is in the left panel"))
                        }
                    },
                    onUsageAccess = {
                        if (vm.usageAccess) toast(tx("Kullanım istatistikleri izni açık", "Usage stats permission is on"))
                        else if (!startFirstWorking(listOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)), null)) {
                            toast(tx("Bu izin adb ile verilir, komut sol panelde", "This permission is granted via adb; the command is in the left panel"))
                        }
                    },
                    onSystemSaver = {
                        if (!vm.systemSaverReady) toast(tx("Önce izin gerekiyor, komut sol panelde", "Permission needed first; the command is in the left panel"))
                        else if (vm.applySystemScreensaver()) toast(tx("LiteDroid sistem ekran koruyucusu yapıldı", "LiteDroid is now the system screensaver"))
                        else toast(tx("Sistem ayarı yazılamadı", "Couldn't write the system setting"))
                    },
                    onClearHistory = {
                        vm.clearHistory()
                        toast(tx("İzleme geçmişi temizlendi", "Watch history cleared"))
                    },
                ),
                // Üstte güncelleme penceresi varken arkadaki ayarlar odak alamaz (kumanda arkaya kaçmasın)
                enabled = textTarget == null && !changelogOpen && !sleepDialogOpen && !updateOpen && !wifiOpen && !phoneOpen &&
                    vm.updatePrompt == null && vm.updatedTo == null && !(vm.updateFullScreen && (updateState.inProgress || updateState is UpdateState.Failed)),
                refocusSignal = settingsRefocus,
                tabState = settingsTab,
            )
        }

        AnimatedVisibility(
            visible = teamsOpen,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 },
        ) {
            TeamPickerScreen(vm)
        }

        AnimatedVisibility(
            visible = usageOpen,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 },
        ) {
            UsageReportScreen(vm)
        }

        AnimatedVisibility(
            visible = wrappedArchiveOpen,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 },
        ) {
            dev.litedroid.launcher.wrapped.WrappedArchiveScreen(onOpen = { wrappedShow = it }, active = wrappedShow == null)
        }

        // Wrapped gösterisi her şeyin üstünde
        val shownWeek = wrappedShow
        // Kapanış animasyonu sürerken son hafta çizilmeye devam etsin
        var lastWrapped by remember { mutableStateOf<dev.litedroid.launcher.wrapped.WeekData?>(null) }
        LaunchedEffect(shownWeek) { if (shownWeek != null) lastWrapped = shownWeek }
        AnimatedVisibility(
            visible = shownWeek != null,
            enter = fadeIn(tween(500)) + androidx.compose.animation.scaleIn(tween(500), initialScale = 0.92f),
            exit = fadeOut(tween(300)),
        ) {
            val w = shownWeek ?: lastWrapped
            if (w != null) dev.litedroid.launcher.wrapped.WrappedShow(w, onClose = { wrappedShow = null })
        }

        AnimatedVisibility(
            visible = askOpen,
            enter = fadeIn() + slideInVertically { it / 10 },
            exit = fadeOut(),
        ) {
            AskClaudeScreen(
                vm = vm,
                onType = { textTarget = TextTarget.CLAUDE_QUESTION },
                onOpenSettings = {
                    askOpen = false
                    settingsOpen = true
                },
            )
        }

        textTarget?.let { target ->
            key(target) {
                TextInputDialog(
                    title = when (target) {
                        TextTarget.NAME -> tx("Kullanıcı adı", "User name")
                        TextTarget.CITY -> tx("Hava durumu konumu", "Weather location")
                        TextTarget.CLAUDE_KEY -> tx("Claude API anahtarı", "Claude API key")
                        TextTarget.GEMINI_KEY -> tx("Gemini API anahtarı", "Gemini API key")
                        TextTarget.CLAUDE_QUESTION -> if (settings.aiProvider == AiProvider.GEMINI) tx("Gemini'ye sor", "Ask Gemini") else tx("Claude'a sor", "Ask Claude")
                        TextTarget.WIFI_SSID -> tx("Wi-Fi ağ adı", "Wi-Fi network name")
                        TextTarget.WIFI_PASS -> tx("Wi-Fi şifresi", "Wi-Fi password")
                        TextTarget.LOCK_PIN -> tx("Yeni kilit PIN'i", "New lock PIN")
                        TextTarget.LOCK_VERIFY -> tx("Kilit PIN'i", "Lock PIN")
                    },
                    subtitle = when (target) {
                        TextTarget.NAME -> tx("Üst barda ve selamlamada görünür", "Shown in the top bar and greeting")
                        TextTarget.CITY -> tx("Şehir adı yaz (ör. İzmir). Boş bırakırsan konum otomatik bulunur.", "Type a city name (e.g. Izmir). Leave empty to detect it automatically.")
                        TextTarget.CLAUDE_KEY -> tx(
                            "console.anthropic.com → API Keys'ten aldığın anahtar (sk-ant-api03-…). Kumandayla yazmak zor: bilgisayardan da gönderebilirsin: $CMD_KEY",
                            "Your key from console.anthropic.com → API Keys (sk-ant-api03-…). Typing with the remote is tedious, you can send it from a computer: $CMD_KEY",
                        )
                        TextTarget.GEMINI_KEY -> tx(
                            "aistudio.google.com → Get API key'den aldığın anahtar (AQ.… ya da AIza… ile başlar). Bilgisayardan da gönderebilirsin: $CMD_GEMINI_KEY",
                            "Your key from aistudio.google.com → Get API key (starts with AQ.… or AIza…). You can also send it from a computer: $CMD_GEMINI_KEY",
                        )
                        TextTarget.CLAUDE_QUESTION -> tx("Sorunu yaz, ${settings.aiProvider.label} cevaplasın", "Type your question for ${settings.aiProvider.label}")
                        TextTarget.WIFI_SSID -> tx("Misafirlerin bağlanacağı ağın adı (büyük/küçük harf önemli). Telefondan da gönderebilirsin: hızlı panel → Telefondan gönder.", "The network guests should join (case-sensitive). You can also send it from your phone: quick panel → Send from phone.")
                        TextTarget.WIFI_PASS -> tx("Ağın şifresi. Yalnızca bu TV'de saklanır ve QR'da kullanılır.", "The network password. Stored only on this TV and used in the QR.")
                        TextTarget.LOCK_PIN -> tx("4 rakam yaz. Kilitli uygulamalar açılınca bu PIN sorulur.", "Type 4 digits. Locked apps will ask for this PIN.")
                        TextTarget.LOCK_VERIFY -> tx("Devam etmek için 4 haneli PIN'i gir.", "Enter the 4-digit PIN to continue.")
                    },
                    initial = when (target) {
                        TextTarget.NAME -> settings.userName
                        TextTarget.CITY -> settings.weatherCity
                        TextTarget.CLAUDE_KEY -> settings.claudeKey
                        TextTarget.GEMINI_KEY -> settings.geminiKey
                        TextTarget.CLAUDE_QUESTION -> ""
                        TextTarget.WIFI_SSID -> settings.wifiSsid
                        TextTarget.WIFI_PASS -> settings.wifiPassword
                        TextTarget.LOCK_PIN, TextTarget.LOCK_VERIFY -> ""
                    },
                    allowEmpty = target == TextTarget.CITY || target == TextTarget.CLAUDE_KEY || target == TextTarget.GEMINI_KEY ||
                        target == TextTarget.WIFI_SSID || target == TextTarget.WIFI_PASS || target == TextTarget.LOCK_PIN || target == TextTarget.LOCK_VERIFY,
                    maxLength = when (target) {
                        TextTarget.NAME -> 20
                        TextTarget.CITY -> 40
                        TextTarget.CLAUDE_KEY -> 400
                        TextTarget.GEMINI_KEY -> 400
                        TextTarget.CLAUDE_QUESTION -> 500
                        TextTarget.WIFI_SSID -> 32
                        TextTarget.WIFI_PASS -> 63
                        TextTarget.LOCK_PIN, TextTarget.LOCK_VERIFY -> 4
                    },
                    onSave = { value ->
                        when (target) {
                            TextTarget.NAME -> vm.updateSettings { it.copy(userName = value) }
                            TextTarget.CITY -> vm.updateSettings { it.copy(weatherCity = value) }
                            TextTarget.CLAUDE_KEY -> vm.updateSettings { it.copy(claudeKey = value.trim()) }
                            TextTarget.GEMINI_KEY -> vm.updateSettings { it.copy(geminiKey = value.trim()) }
                            TextTarget.CLAUDE_QUESTION -> vm.askClaude(value)
                            TextTarget.WIFI_SSID, TextTarget.WIFI_PASS, TextTarget.LOCK_PIN, TextTarget.LOCK_VERIFY -> Unit
                        }
                        textTarget = null
                        when (target) {
                            TextTarget.WIFI_SSID -> {
                                vm.updateSettings { it.copy(wifiSsid = value) }
                                // Ağ adından sonra şifre sorulur, sonra QR gösterilir
                                if (value.isNotBlank() && settings.wifiSecurity != WifiSecurity.OPEN) textTarget = TextTarget.WIFI_PASS
                                else if (value.isNotBlank()) wifiOpen = true
                            }
                            TextTarget.WIFI_PASS -> {
                                vm.updateSettings { it.copy(wifiPassword = value) }
                                wifiOpen = true
                            }
                            TextTarget.LOCK_PIN -> {
                                if (value.length != 4 || !value.all { it.isDigit() }) {
                                    toast(tx("PIN 4 rakam olmalı", "The PIN must be 4 digits"))
                                    lockAction = null
                                } else {
                                    val pending = lockAction
                                    vm.updateSettings { s -> s.copy(lockPin = value, lockedApps = if (pending is LockAction.Lock) s.lockedApps + pending.pkg else s.lockedApps) }
                                    toast(if (pending is LockAction.Lock) tx("PIN kaydedildi, uygulama kilitlendi", "PIN saved, app locked") else tx("PIN kaydedildi", "PIN saved"))
                                    if (!vm.remoteShortcutEnabled()) toast(tx("Kilit için kumanda kısayolu (erişilebilirlik) açık olmalı", "The lock needs the remote shortcut (accessibility) on"))
                                    lockAction = null
                                }
                            }
                            TextTarget.LOCK_VERIFY -> {
                                val action = lockAction
                                lockAction = null
                                if (value != settings.lockPin) {
                                    toast(tx("PIN yanlış", "Wrong PIN"))
                                } else when (action) {
                                    is LockAction.Unlock -> {
                                        vm.updateSettings { it.copy(lockedApps = it.lockedApps - action.pkg) }
                                        toast(tx("Kilit kaldırıldı", "Lock removed"))
                                    }
                                    LockAction.ChangePin -> {
                                        lockAction = LockAction.ChangePin
                                        textTarget = TextTarget.LOCK_PIN
                                    }
                                    LockAction.ClearAll -> {
                                        vm.updateSettings { it.copy(lockedApps = emptySet(), lockPin = "") }
                                        toast(tx("Tüm kilitler ve PIN kaldırıldı", "All locks and the PIN were removed"))
                                    }
                                    else -> Unit
                                }
                            }
                            else -> Unit
                        }
                    },
                    onCancel = {
                        textTarget = null
                        lockAction = null
                    },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        if (wifiOpen) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            WifiQrDialog(
                settings.wifiSsid, settings.wifiPassword, settings.wifiSecurity,
                onEdit = {
                    wifiOpen = false
                    textTarget = TextTarget.WIFI_SSID
                },
                onClose = {
                    wifiOpen = false
                    if (fromPanel) panelOpen = true
                    fromPanel = false
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (phoneOpen) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            PhoneSendDialog(
                onClose = {
                    phoneOpen = false
                    if (fromPanel) panelOpen = true
                    fromPanel = false
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }
        weatherAlert?.let { WeatherAlertCard(it, Modifier.align(Alignment.BottomEnd)) }

        if (sleepDialogOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
            )
            SleepTimeDialog(
                onPick = { h, m ->
                    SleepTimer.startAt(context, h, m)
                    sleepDialogOpen = false
                    settingsRefocus++
                    if (!vm.remoteShortcutEnabled()) toast(tx("Kapanma için kumanda kısayolunu aç: komut sol panelde", "Turn on the remote shortcut for this: the command is in the left panel"))
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }

        LaunchedEffect(updateOpen) { vm.updateDialogOpen = updateOpen }
        if (updateOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
            )
            UpdateDialog(
                vm,
                allowInstall = settings.updateMode == UpdateMode.AUTO,
                onClose = { updateOpen = false },
                onStarted = { updateOpen = false },
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // ---- Güncelleme: soru, ilerleme (tam ekran ya da köşe), köşe bildirimi, "güncellendi" ----
        vm.updatePrompt?.let { r ->
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f))
            )
            UpdatePrompt(
                release = r,
                current = vm.appVersion,
                onUpdate = { vm.startUpdate(r) },
                onSnooze = { h ->
                    vm.snoozeUpdate(h)
                    toast(tx("$h saat sonra yeniden sorulacak", "We'll ask again in $h h"))
                },
                modifier = Modifier.align(Alignment.Center),
                permissionHint = vm.installPermissionHint && !Updater.canInstall(context),
            )
        }
        val showProgress = updateState.inProgress || (updateState is UpdateState.Failed && vm.updateFullScreen)
        if (showProgress && vm.updateFullScreen) {
            UpdateProgressScreen(
                state = updateState,
                onMinimize = { vm.updateFullScreen = false },
                onConfirm = { Updater.confirmPending(context) },
                onRetry = { updateState.releaseOrNull()?.let { vm.startUpdate(it) } },
            )
        } else if (updateState.inProgress) {
            val r = updateState.releaseOrNull()
            UpdateCornerCard(
                title = tx("LiteDroid ${r?.version ?: ""} güncelleniyor", "Updating LiteDroid ${r?.version ?: ""}"),
                text = when (val s = updateState) {
                    is UpdateState.Downloading -> tx("İndiriliyor %${(s.progress * 100).toInt()} · tam ekran için çan menüsü", "Downloading ${(s.progress * 100).toInt()}% · bell menu for full screen")
                    is UpdateState.NeedsConfirm -> tx("Onay bekliyor · çan menüsünden aç", "Waiting for confirmation · open from the bell menu")
                    else -> tx("Kuruluyor, birazdan yeniden başlayacak", "Installing, restarting soon")
                },
                progress = (updateState as? UpdateState.Downloading)?.progress ?: 1f,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
        vm.updateCornerNotice?.let { r ->
            UpdateCornerCard(
                title = tx("LiteDroid ${r.version} çıktı", "LiteDroid ${r.version} is out"),
                text = r.title + tx(" · yenilikler çan menüsünde", " · see the bell menu"),
                progress = null,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
        vm.updatedTo?.let { v ->
            UpdatedScreen(
                version = v,
                onClose = { vm.updatedShown() },
                onAllNotes = {
                    vm.updatedShown()
                    changelogOpen = true
                },
            )
        }

        if (changelogOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
            )
            ChangelogDialog(modifier = Modifier.align(Alignment.Center))
        }

        if (aboutOpen) {
            val content = vm.content
            AboutDialog(
                onClose = {
                    aboutOpen = false
                    if (aboutFromSettings) settingsOpen = true
                    else if (fromPanel) panelOpen = true
                    aboutFromSettings = false
                    fromPanel = false
                },
                contentInfo = when {
                    vm.mediaAccess && vm.usageAccess -> tx("Medya + kullanım açık", "Media + usage on")
                    vm.mediaAccess -> tx("Medya geçmişi açık", "Media history on")
                    vm.usageAccess -> tx("Kullanım istatistikleri açık", "Usage stats on")
                    content.access == ContentAccess.GRANTED && content.total > 0 -> tx("TV içerikleri açık", "TV content on")
                    else -> tx("Sadece LiteDroid geçmişi", "LiteDroid history only")
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }

        AnimatedVisibility(
            visible = movingPkg != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = tx("Yön tuşlarıyla taşı  ·  Bitirmek için seç", "Move with the arrow keys  ·  Select to finish"),
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier
                    .glass(RoundedCornerShape(50))
                    .padding(horizontal = 22.dp, vertical = 10.dp),
            )
        }

        // ---------- Kim İzliyor? ve profil yönetimi ----------
        AnimatedVisibility(
            visible = vm.pickerOpen,
            enter = fadeIn(tween(400)),
            exit = fadeOut(tween(300)),
        ) {
            WhoIsWatchingScreen(
                forced = vm.pickerForced,
                onPick = { vm.enterProfile(it) },
                onManage = { profilesOpen = true },
                onClose = { vm.closePicker() },
            )
        }
        AnimatedVisibility(
            visible = profilesOpen,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 },
        ) {
            ProfileManagerScreen(onClose = {
                profilesOpen = false
                vm.reloadSettings()
                // Ayarlardan girildiyse ayarlara (aynı kategoriye) dönülür
                if (profilesFromSettings) settingsOpen = true
                profilesFromSettings = false
            })
        }
        AnimatedVisibility(
            visible = parentalOpen,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 },
        ) {
            ParentalScreen(
                apps = vm.installed,
                onClose = {
                    parentalOpen = false
                    settingsOpen = true
                },
                onAddChild = {
                    parentalOpen = false
                    profilesOpen = true
                },
            )
        }
        if (parentalGate) {
            val me = activeProfile
            if (me == null || !me.hasPin) {
                LaunchedEffect(Unit) {
                    parentalGate = false
                    settingsOpen = false
                    parentalOpen = true
                }
            } else {
                PinDialog(
                    title = if (me.pinKind == dev.litedroid.launcher.data.PinKind.ARROWS) tx("${me.name}, yön kodunu tuşla", "${me.name}, press your arrow code")
                        else tx("${me.name}, PIN'ini gir", "${me.name}, enter your PIN"),
                    subtitle = tx("Ebeveyn denetimi için · ", "For parental controls · ") + pinHint(me.pinKind),
                    face = me,
                    kind = me.pinKind,
                    guardKey = me.id,
                    check = { Profiles.checkPin(me, it) },
                    onSuccess = {
                        parentalGate = false
                        settingsOpen = false
                        parentalOpen = true
                    },
                    onCancel = { parentalGate = false },
                )
            }
        }
        if (profileGate) {
            AdultGate(
                onOk = {
                    profileGate = false
                    profilesFromSettings = settingsOpen
                    settingsOpen = false
                    profilesOpen = true
                },
                onCancel = { profileGate = false },
            )
        }
        WelcomeToast(vm.welcome)
        LaunchingPill(vm.launching)
        LongPressTip(visible = showLongPressTip && !overlayOpen && vm.launching == null)

        // ---------- Ekran koruyucu (en üstte) ----------
        AnimatedVisibility(
            visible = vm.screensaverActive,
            enter = fadeIn(tween(900)),
            exit = fadeOut(tween(350)),
        ) {
            ScreensaverContent(
                settings.saverScene,
                settings.userName,
                showNowPlaying = settings.saverNowPlaying,
                showScores = settings.saverScores,
                leagues = settings.scoreLeagues,
            )
        }
    }
}

private fun <T> List<T>.next(current: T): T = this[(indexOf(current) + 1).mod(size)]

/** Ayarlar sayfasının satırları. Değerli satırlar seçildikçe bir sonraki seçeneğe geçer. */
private fun settingsEntries(
    vm: LauncherViewModel,
    settings: LauncherSettings,
    sleepEnd: Long?,
    onSleepPreset: (Int?) -> Unit,
    onSleepAt: () -> Unit,
    onEditName: () -> Unit,
    onEditCity: () -> Unit,
    onOpenStore: () -> Unit,
    onOpenAbout: () -> Unit,
    onChangelog: () -> Unit,
    onUpdates: () -> Unit,
    onCheckUpdates: () -> Unit,
    onUsageReport: () -> Unit,
    onWrapped: () -> Unit,
    onProfiles: () -> Unit,
    onParental: () -> Unit,
    onTeams: () -> Unit,
    onAndroidSettings: () -> Unit,
    onMediaAccess: () -> Unit,
    onUsageAccess: () -> Unit,
    onSystemSaver: () -> Unit,
    onClearHistory: () -> Unit,
    onEditClaudeKey: () -> Unit,
    onEditGeminiKey: () -> Unit,
    onOpenClaude: () -> Unit,
    onFloatingScores: () -> Unit,
    onGames: () -> Unit,
    onRemoteShortcut: () -> Unit,
    onTestVoice: () -> Unit,
    onOpenStory: () -> Unit,
    onWifiQr: () -> Unit,
    onEditWifi: () -> Unit,
    onPhoneSend: () -> Unit,
    onLockPin: () -> Unit,
    onClearLocks: () -> Unit,
): List<SettingsEntry> = listOf(
    SettingsEntry.Header(tx("Görünüm", "Appearance")),
    SettingsEntry.Row("language", "Dil / Language", Icons.Filled.Face, settings.language.label,
        tx("Uygulamanın dili. Varsayılan Türkçe.", "The app language. Turkish is the default.")) {
        vm.updateSettings { it.copy(language = AppLanguage.entries.toList().next(it.language)) }
    },
    SettingsEntry.Row("layout", tx("Arayüz", "Layout"), Icons.Filled.ThumbUp, settings.layout.label,
        tx("Casual: cam vitrin ve büyük karolar. Modern: sekmeler, öne çıkan vitrin, geniş kart satırları, ", "Casual: glass showcase and big tiles. Modern: tabs, featured hero, wide card rows, ") +
            tx("üst barda Claude, arama ve hızlı panel.", "Claude, search and quick panel in the top bar.")) {
        vm.updateSettings { it.copy(layout = UiLayout.entries.toList().next(it.layout)) }
    },
    SettingsEntry.Row("shelf", tx("Vitrin stili (Casual)", "Showcase style (Casual)"), Icons.Filled.Home, vm.shelfStyle.label,
        tx("Sinematik: görsel tüm ekranı kaplar. Kart: solda büyük kart. Sade: büyük saat ve selamlama.", "Cinematic: art fills the screen. Card: a big card on the left. Minimal: big clock and greeting.")) {
        vm.cycleShelfStyle()
    },
    SettingsEntry.Row("wallpaper", tx("Duvar kâğıdı", "Wallpaper"), Icons.Filled.Create, vm.wallpaper.label,
        tx("Arka plan renk teması. Casual'da renkler odaktaki uygulamaya göre de kayar.", "Background color theme. In Casual, colors also follow the focused app.")) { vm.cycleTheme() },
    SettingsEntry.Row("wp_motion", tx("Duvar kâğıdı hareketi", "Wallpaper motion"), Icons.Filled.Refresh, if (settings.wallpaperMotion) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Arka plandaki renk lekelerinin ve vitrin fonunun yavaşça hareket etmesi.", "Slowly drifts the background color blobs and the showcase art.")) {
        vm.updateSettings { it.copy(wallpaperMotion = !it.wallpaperMotion) }
    },
    SettingsEntry.Row("text_size", tx("Yazı boyutu", "Text size"), Icons.Filled.Create, settings.textSize.label,
        tx("Uzaktan okumak için tüm yazıları büyütür. Çok büyük'te bazı uzun yazılar kısalabilir.", "Makes all text bigger for reading from afar. On Extra large some long texts may be shortened.")) {
        vm.updateSettings { it.copy(textSize = TextSize.entries.toList().next(it.textSize)) }
    },
    SettingsEntry.Row("columns", tx("Satırdaki uygulama sayısı (Casual)", "Apps per row (Casual)"), Icons.Filled.Menu, "${settings.columns}",
        tx("Karoların boyutunu belirler: 4 büyük, 6 küçük karo.", "Sets tile size: 4 is big, 6 is small.")) {
        vm.updateSettings { it.copy(columns = listOf(4, 5, 6).next(it.columns)) }
    },
    SettingsEntry.Row("anim", tx("Animasyon hızı", "Animation speed"), Icons.Filled.PlayArrow, settings.animSpeed.label,
        tx("Hızlı: sert ve zıplamalı. Normal: dengeli. Sakin: yumuşak ve uzun geçişler.", "Fast: snappy and bouncy. Normal: balanced. Calm: soft, longer transitions.")) {
        vm.updateSettings { it.copy(animSpeed = AnimSpeed.entries.toList().next(it.animSpeed)) }
    },

    SettingsEntry.Header(tx("Profil", "Profile")),
    SettingsEntry.Row("profiles", tx("Profiller", "Profiles"), Icons.Filled.Face, "${Profiles.list.value.size}/${Profiles.MAX}",
        tx("Kim İzliyor? ekranındaki profiller: ekle (yetişkin ya da çocuk), ad, simge, renk, PIN ve silme. Her profilin ayarları, favorileri, rekorları, masalları ve Wrapped'i ayrıdır. ",
            "The profiles on Who's watching?: add (adult or kid), name, icon, color, PIN and delete. Each profile keeps its own settings, favorites, records, stories and Wrapped. ") +
            tx("Yetişkin PIN'i sorulabilir.", "An adult PIN may be asked.")) { onProfiles() },
    *if (Profiles.activeProfile?.isChild == true) emptyArray<SettingsEntry>() else arrayOf<SettingsEntry>(
        SettingsEntry.Row("parental", tx("Ebeveyn denetimi", "Parental controls"), Icons.Filled.Lock,
            tx("${Profiles.children.size} çocuk", "${Profiles.children.size} kids"),
            tx("Çocuk profilleri için günlük süre (hafta içi / hafta sonu), ekran saatleri, uygulama izinleri ve süreleri, Claude çocuk modu. " +
                "Süre ekle, hemen kilitle, süre isteklerini onayla. Bu profilde PIN varsa sorulur.",
                "For kid profiles: daily time (weekdays / weekend), screen hours, app permissions and limits, Claude kids mode. " +
                "Add time, lock now, approve time requests. Asks this profile's PIN if it has one.")) { onParental() },
    ),
    SettingsEntry.Row("name", tx("Kullanıcı adı", "User name"), Icons.Filled.Person, settings.userName,
        tx("Üst barda ve selamlamada görünen ad.", "The name shown in the top bar and greeting.")) { onEditName() },
    SettingsEntry.Row("greeting", tx("Selamlama", "Greeting"), Icons.Filled.Face, if (settings.showGreeting) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Adının üstünde \"İyi akşamlar\" gibi saate göre selamlama.", "A time-based greeting like \"Good evening\" above your name.")) {
        vm.updateSettings { it.copy(showGreeting = !it.showGreeting) }
    },
    SettingsEntry.Row("fav_shuffle", tx("Favorileri rastgele yeniden seç", "Shuffle favorites"), Icons.Filled.Favorite, null,
        tx("Favorileri bir uygulamaya basılı tutup \"Favorilere ekle\" ile kendin de seçebilirsin.", "You can also hold an app and pick \"Add to favorites\".")) { vm.shuffleFavorites() },

    SettingsEntry.Header(tx("Hava durumu", "Weather")),
    SettingsEntry.Row("weather", tx("Hava durumu", "Weather"), Icons.Filled.Star, if (settings.weatherEnabled) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Hızlı panelde ve yüzen menüde sıcaklık ve konum. Veri Open-Meteo'dan gelir.", "Temperature and location in the quick panel and floating menu. Data from Open-Meteo.")) {
        vm.updateSettings { it.copy(weatherEnabled = !it.weatherEnabled) }
    },
    SettingsEntry.Row("city", tx("Konum", "Location"), Icons.Filled.Place, settings.weatherCity.ifBlank { tx("Otomatik", "Automatic") },
        tx("Otomatik: konum internet bağlantının IP adresinden yaklaşık olarak bulunur (ipwho.is). ", "Automatic: location is estimated from your internet IP address (ipwho.is). ") +
            tx("Daha doğru sonuç için şehir adını kendin yazabilirsin.", "For better accuracy, type your city yourself.")) { onEditCity() },
    SettingsEntry.Row("weather_refresh", tx("Hava durumunu şimdi yenile", "Refresh weather now"), Icons.Filled.Refresh,
        vm.weather?.let { "${it.temperature}°C ${it.city}" }, null) { vm.refreshWeather() },

    SettingsEntry.Header(tx("Ses", "Sound")),
    SettingsEntry.Row("sounds", tx("Ses efektleri", "Sound effects"), Icons.Filled.Notifications, if (settings.soundsEnabled) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Gezinme, seçme, geri ve kenara çarpma sesleri.", "Navigate, select, back and edge-bump sounds.")) {
        vm.updateSettings { it.copy(soundsEnabled = !it.soundsEnabled) }
    },
    SettingsEntry.Row("sound_level", tx("Ses seviyesi", "Volume"), Icons.Filled.KeyboardArrowUp, settings.soundLevel.label, null) {
        vm.updateSettings { it.copy(soundLevel = SoundLevel.entries.toList().next(it.soundLevel)) }
    },

    SettingsEntry.Header(tx("Uyku zamanlayıcısı", "Sleep timer")),
    SettingsEntry.Row("sleep_in", tx("Süreyle kapan", "Turn off after"), Icons.Filled.DateRange,
        when {
            sleepEnd == null -> tx("Kapalı", "Off")
            else -> SleepTimer.statusLabel(sleepEnd)
        },
        tx("Her basışta süre değişir: 15, 30, 45, 60, 90, 120 dakika, kapalı. Kapanmaya 45, 30, 15 ve 5 dakika kala sağ altta 5 saniyelik uyarı çıkar; " +
            "son 10 saniyede geri sayım görünür, herhangi bir tuşa basarak iptal edebilirsin. Süre dolunca çalan durdurulur ve cihaz uyku moduna geçer " +
            "(HDMI-CEC açıksa TV de kapanır). Kumanda kısayolu (erişilebilirlik) açık olmalı. Yüzen menüden de kurulabilir.",
            "Each press changes the time: 15, 30, 45, 60, 90, 120 minutes, off. A 5-second notice appears bottom-right at 45, 30, 15 and 5 minutes left; " +
            "the last 10 seconds count down and any key cancels. When time is up playback stops and the device sleeps (the TV turns off too with HDMI-CEC). " +
            "Needs the remote shortcut (accessibility) on. Also available in the floating menu.")) {
        val current = if (sleepEnd != null) (SleepTimer.totalMs / 60_000L).toInt() else null
        val presets = SleepTimer.PRESETS
        val next = when (val i = presets.indexOf(current)) {
            -1 -> if (current == null) presets.first() else null
            presets.lastIndex -> null
            else -> presets[i + 1]
        }
        onSleepPreset(next)
    },
    SettingsEntry.Row("sleep_at", tx("Belirli saatte kapan", "Turn off at a time"), Icons.Filled.Notifications,
        sleepEnd?.let { SleepTimer.clock(it) },
        tx("Saat ve dakikayı seç; o saat bugün geçtiyse yarın uygulanır.", "Pick the hour and minute; if it has passed today, it applies tomorrow.")) { onSleepAt() },
    SettingsEntry.Row("sleep_off", tx("Zamanlayıcıyı kapat", "Turn timer off"), Icons.Filled.Clear,
        if (sleepEnd == null) tx("Kapalı", "Off") else null, null) { onSleepPreset(null) },

    SettingsEntry.Header(tx("Ekran koruyucu", "Screensaver")),
    SettingsEntry.Row("saver_min", tx("Başlama süresi", "Start after"), Icons.Filled.DateRange,
        if (settings.saverMinutes == 0) tx("Kapalı", "Off") else tx("${settings.saverMinutes} dk", "${settings.saverMinutes} min"),
        tx("Ana ekranda bu süre boyunca tuşa basılmazsa ekran koruyucu açılır.", "The screensaver starts after this long without a key press on the home screen.")) {
        vm.updateSettings { it.copy(saverMinutes = LauncherSettings.SAVER_OPTIONS.next(it.saverMinutes)) }
    },
    SettingsEntry.Row("saver_scene", tx("Sahne", "Scene"), Icons.Filled.Star,
        if (settings.saverScene == SaverScene.CANVAS && settings.geminiKey.isBlank()) tx("Karışık (Canlı Tablo için anahtar yok)", "Mixed (no key for Living Painting)") else settings.saverScene.label,
        tx("Karışık: sinema salonu, maç günü, retro oyun ve kutup ışıkları sahneleri 40 saniyede bir değişir. " +
            "Canlı Tablo: yapay zekâ şehirleri o anki gerçek saatlerine ve havalarına göre resmeder (Gemini anahtarı gerekir).",
            "Mixed: cinema, match day, retro game and aurora scenes rotate every 40 seconds. " +
            "Living Painting: AI paints cities as they are right now, at their real local time and weather (needs a Gemini key).")) {
        // Anahtar yokken Canlı Tablo seçilemez
        vm.updateSettings { s -> s.copy(saverScene = SaverScene.entries.filter { it != SaverScene.CANVAS || s.geminiKey.isNotBlank() }.next(s.saverScene)) }
    },
    *if (settings.geminiKey.isBlank()) emptyArray<SettingsEntry>() else arrayOf<SettingsEntry>(
    SettingsEntry.Row("canvas_cities", tx("Canlı Tablo: şehirler", "Living Painting: cities"), Icons.Filled.Place, settings.canvasCities.label,
        tx("Benim şehrim: bulunduğun şehir, şu anki saatinde ve havasında. Dünya turu: İstanbul, Kapadokya, Kyoto, Paris, Reykjavik, Santorini ve daha fazlası; her biri kendi yerel saatinde ve gerçek havasında (Kyoto'da sabahsa sabah, Reykjavik'te kar yağıyorsa kar).",
            "My city: where you are, at its current time and weather. World tour: Istanbul, Cappadocia, Kyoto, Paris, Reykjavik, Santorini and more, each at its own local time and real weather.")) {
        vm.updateSettings { it.copy(canvasCities = CanvasCities.entries.toList().next(it.canvasCities)) }
    },
    SettingsEntry.Row("canvas_style", tx("Canlı Tablo: stil", "Living Painting: style"), Icons.Filled.Create, settings.canvasStyle.label,
        tx("Tabloların çizim stili. Her şehir, gün dilimi, hava ve stil bir kez çizilip saklanır; aynı koşullar tekrar gelince ücretsiz gösterilir.",
            "The painting style. Each city, time of day, weather and style is painted once and kept; it's shown for free when the same conditions return.")) {
        vm.updateSettings { it.copy(canvasStyle = CanvasStyle.entries.toList().next(it.canvasStyle)) }
    },
    SettingsEntry.Row("canvas_minutes", tx("Canlı Tablo: değişim", "Living Painting: change every"), Icons.Filled.Refresh, tx("${settings.canvasMinutes} dk", "${settings.canvasMinutes} min"),
        tx("Tablonun kaç dakikada bir değişeceği. Sık değişim daha çok yeni resim (ve Gemini ücreti) demek.", "How often the painting changes. More often means more new pictures (and Gemini cost).")) {
        vm.updateSettings { it.copy(canvasMinutes = listOf(5, 10, 20, 30).let { l -> l[(l.indexOf(it.canvasMinutes) + 1) % l.size] }) }
    },
    ),
    SettingsEntry.Row("saver_now", tx("Şimdi başlat", "Start now"), Icons.Filled.PlayArrow, null, null) { vm.startScreensaver() },
    SettingsEntry.Row("saver_system", tx("Sistem ekran koruyucusu yap", "Set as system screensaver"), Icons.Filled.Settings,
        if (vm.systemSaverReady) tx("Uygula", "Apply") else tx("İzin gerekli", "Permission needed"),
        tx("Başka bir uygulama açıkken de LiteDroid ekran koruyucusu çalışsın. Bir kez şu komutları çalıştır:\n\n$CMD_SAVER", "Run the LiteDroid screensaver even while another app is open. Run these commands once:\n\n$CMD_SAVER")) {
        onSystemSaver()
    },

    SettingsEntry.Row("saver_np", tx("Şimdi çalıyor kartı", "Now playing card"), Icons.Filled.PlayArrow,
        if (settings.saverNowPlaying) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Ekran koruyucuda, çalan müzik ya da videonun kapağı, adı ve ilerlemesi.", "On the screensaver: artwork, title and progress of what's playing.")) {
        vm.updateSettings { it.copy(saverNowPlaying = !it.saverNowPlaying) }
    },
    SettingsEntry.Row("saver_scores", tx("Skor kartı", "Scores card"), Icons.Filled.Star,
        if (settings.saverScores) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Ekran koruyucuda bugünün maçları, canlı skorlar ve gol bildirimi.", "On the screensaver: today's matches, live scores and goal alerts.")) {
        vm.updateSettings { it.copy(saverScores = !it.saverScores) }
    },

    SettingsEntry.Header(tx("Canlı skorlar", "Live scores")),
    SettingsEntry.Row("float_scores", tx("Yüzen skor şeridi", "Floating score strip"), Icons.Filled.Star,
        when {
            !settings.floatingScores -> tx("Kapalı", "Off")
            vm.overlayAllowed() -> tx("Açık", "On")
            else -> tx("İzin gerekli", "Permission needed")
        },
        tx("Netflix, YouTube ya da başka bir şey izlerken sağ üst köşede canlı maçların küçük skor şeridi; gol olunca kısa bildirim. " +
            "Bir kez şu komutu çalıştır:\n\n$CMD_OVERLAY",
            "While watching anything, a small live-score strip in the top-right corner, with a short goal alert. Run this command once:\n\n$CMD_OVERLAY")) {
        onFloatingScores()
    },
    SettingsEntry.Row("float_live", tx("Şeritte yalnızca canlı maçlar", "Only live matches in the strip"), Icons.Filled.Refresh,
        if (settings.floatingOnlyLive) tx("Evet", "Yes") else tx("Bugünün tümü", "All today"),
        tx("Kapalıysa henüz başlamamış bugünkü maçlar da görünür.", "When off, today's upcoming matches are shown too.")) {
        vm.updateSettings { it.copy(floatingOnlyLive = !it.floatingOnlyLive) }
    },
) + listOf(
    SettingsEntry.Row("teams", tx("Takımları seç", "Pick teams"), Icons.Filled.Favorite,
        settings.followedTeams.values.sumOf { it.size }.let { n ->
            if (settings.followedTeams.isEmpty()) tx("Tüm takımlar", "All teams") else tx("$n takım", "$n teams")
        },
        tx("Her ligden yalnızca istediğin takımların maçlarını gör: ör. Süper Lig'den Beşiktaş ve Galatasaray, LaLiga'dan Real Madrid. " +
            "Tümünü seçebilir, seçimi kaldırabilir ya da tek tek seçebilirsin.",
            "See only the teams you want in each league, e.g. Real Madrid in LaLiga. Select all, clear, or pick one by one.")) { onTeams() },
) + League.entries.map { league ->
    val follow = settings.followedTeams[league.code]
    SettingsEntry.Row("league_${league.code}", league.label, Icons.Filled.Star,
        when {
            league.code !in settings.scoreLeagues -> tx("Kapalı", "Off")
            follow == null -> tx("Takipte", "Following")
            else -> tx("Takipte · ${follow.size} takım", "Following · ${follow.size} teams")
        },
        tx("Bu ligin maçları skor kartında ve yüzen şeritte görünsün. Takımları \"Takımları seç\"ten daraltabilirsin.",
            "Show this league in the scores card and the floating strip. Narrow it to teams in \"Pick teams\".")) {
        vm.updateSettings {
            val now = if (league.code in it.scoreLeagues) it.scoreLeagues - league.code else it.scoreLeagues + league.code
            it.copy(scoreLeagues = now)
        }
    }
} + listOf(
    SettingsEntry.Header(tx("Claude'a sor", "Ask Claude")),
    SettingsEntry.Row("claude_open", tx("Claude'a sor'u aç", "Open Ask Claude"), Icons.Filled.Face, null,
        tx("Sesle ya da yazarak her şeyi sor; cevap ekranda ve sesli gelir.", "Ask anything by voice or text; the answer appears on screen and is read aloud.")) {
        onOpenClaude()
    },
    SettingsEntry.Row("ai_provider", tx("Yapay zekâ", "AI"), Icons.Filled.Star, settings.aiProvider.label,
        tx("Soruları kim cevaplasın: Claude (Anthropic) ya da Gemini (Google). İkisinin de anahtarını girip istediğin zaman geçebilirsin.",
            "Who answers: Claude (Anthropic) or Gemini (Google). Enter both keys and switch any time.")) {
        vm.updateSettings { it.copy(aiProvider = AiProvider.entries.toList().next(it.aiProvider)) }
    },
    SettingsEntry.Row("claude_key", tx("Claude API anahtarı", "Claude API key"), Icons.Filled.Lock,
        settings.claudeKey.takeIf { it.isNotBlank() }?.let { "…" + it.takeLast(4) } ?: tx("Girilmedi", "Not set"),
        tx("Claude'a sor kendi Anthropic API anahtarınla çalışır (console.anthropic.com → API Keys). Kullandıkça API ücreti senin hesabına yazılır. " +
            "Anahtar yalnızca bu cihazda saklanır, doğrudan api.anthropic.com'a gönderilir.",
            "Ask Claude uses your own Anthropic API key (console.anthropic.com → API Keys). Usage is billed to your account. " +
            "The key is stored only on this device and sent directly to api.anthropic.com.")) {
        onEditClaudeKey()
    },
    SettingsEntry.Row("claude_model", tx("Claude modeli", "Claude model"), Icons.Filled.Build, settings.claudeModel.label,
        tx("Sonnet daha kapsamlı, Haiku daha hızlı ve ucuz cevap verir.", "Sonnet is more thorough; Haiku is faster and cheaper.")) {
        vm.updateSettings { it.copy(claudeModel = ClaudeModel.entries.toList().next(it.claudeModel)) }
    },
    SettingsEntry.Row("gemini_key", tx("Gemini API anahtarı", "Gemini API key"), Icons.Filled.Lock,
        settings.geminiKey.takeIf { it.isNotBlank() }?.let { "…" + it.takeLast(4) } ?: tx("Girilmedi", "Not set"),
        tx("Gemini kendi Google AI Studio anahtarınla çalışır (aistudio.google.com → Get API key). Ücretsiz kullanım kotası vardır. " +
            "Anahtar yalnızca bu cihazda saklanır. Bilgisayardan göndermek için:\n\n$CMD_GEMINI_KEY",
            "Gemini uses your own Google AI Studio key (aistudio.google.com → Get API key). There is a free usage tier. " +
            "The key stays on this device. To send it from a computer:\n\n$CMD_GEMINI_KEY")) {
        onEditGeminiKey()
    },
    SettingsEntry.Row("gemini_model", tx("Gemini modeli", "Gemini model"), Icons.Filled.Build, settings.geminiModel.label,
        tx("Flash dengeli ve akıllı, Flash-Lite en hızlı ve en ucuzu. Google yeni sürüm çıkardıkça otomatik güncellenir.",
            "Flash is balanced, Flash-Lite is the fastest and cheapest. Updated automatically as Google ships new versions.")) {
        vm.updateSettings { it.copy(geminiModel = GeminiModel.entries.toList().next(it.geminiModel)) }
    },
    SettingsEntry.Row("claude_speak", tx("Sesli yanıt", "Spoken replies"), Icons.Filled.Notifications,
        if (settings.claudeSpeak) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Cevap ekrana gelirken ilk cümleden itibaren sesli okunur. Ses motoru aşağıda seçilir.", "Answers are read aloud as they arrive, from the first sentence. Pick the voice engine below.")) {
        vm.updateSettings { it.copy(claudeSpeak = !it.claudeSpeak) }
    },
    SettingsEntry.Row("voice_engine", tx("Ses motoru", "Voice engine"), Icons.Filled.Notifications,
        if (settings.voiceEngine == VoiceEngine.GEMINI && settings.geminiKey.isBlank()) tx("Gemini (anahtar yok → cihaz)", "Gemini (no key → device)") else settings.voiceEngine.label,
        tx("Gemini sesi: cevaplar (Claude seçiliyken de) ve masallar Gemini'nin doğal, duygulu sesleriyle okunur. Gemini API anahtarı gerekir; kullanım senin hesabından ücretlendirilir. " +
            "Gemini o an cevap vermezse o cümle cihaz sesiyle okunur. Cihaz sesi: TV'nin kendi metin okuma motoru.",
            "Gemini voice: answers (even with Claude selected) and stories are read with Gemini's natural, expressive voices. Needs a Gemini API key; usage is billed to your account. " +
            "If Gemini doesn't answer in time that sentence uses the device voice. Device voice: the TV's own text-to-speech.")) {
        vm.updateSettings { it.copy(voiceEngine = VoiceEngine.entries.toList().next(it.voiceEngine)) }
    },
    SettingsEntry.Row("voice_name", tx("Anlatıcı sesi", "Narrator voice"), Icons.Filled.Face, settings.geminiVoice.label,
        tx("Cevapları ve masalları okuyan Gemini sesi. Sulafat sıcak bir anlatıcı, Achernar yumuşak, Puck neşeli. Değiştirdikten sonra \"Sesi dene\" ile dinle.",
            "The Gemini voice for answers and stories. Sulafat is a warm narrator, Achernar soft, Puck upbeat. Use \"Try the voice\" after changing it.")) {
        vm.updateSettings { it.copy(geminiVoice = GeminiVoice.entries.toList().next(it.geminiVoice)) }
    },
    SettingsEntry.Row("voice_test", tx("Sesi dene", "Try the voice"), Icons.Filled.PlayArrow, null,
        tx("Seçili Gemini sesiyle kısa bir cümle okur. Çalışmazsa sebebi (anahtar, kota, bağlantı) ekranda yazar.",
            "Reads a short sentence with the selected Gemini voice. If it fails, the reason (key, quota, connection) is shown.")) { onTestVoice() },
    SettingsEntry.Row("story_open", tx("Masal Makinesi", "Story Machine"), Icons.Filled.Star, null,
        tx("Yapay zekânın yazıp çizdiği, Gemini sesiyle anlattığı, çocuğun seçimleriyle ilerleyen resimli masallar. Ekstra sekmesinde de var.",
            "Illustrated bedtime stories written, drawn and narrated by AI that follow the child's choices. Also in the Extras tab.")) { onOpenStory() },
    SettingsEntry.Row("claude_web", tx("Web araması", "Web search"), Icons.Filled.Search,
        if (settings.claudeWebSearch) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Güncel sorularda (maçlar, haberler, hava) Claude web'de arar ve kaynak gösterir. Arama başına küçük bir ek API ücreti vardır.",
            "For current topics Claude searches the web and cites sources. Each search adds a small API fee.")) {
        vm.updateSettings { it.copy(claudeWebSearch = !it.claudeWebSearch) }
    },

    SettingsEntry.Header(tx("İçerik ve gizlilik", "Content and privacy")),
    SettingsEntry.Row("media", tx("Medya geçmişi", "Media history"), Icons.Filled.Lock, if (vm.mediaAccess) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Netflix, YouTube, Prime gibi uygulamalarda yarım kalan videoları kapağıyla \"Kaldığın yerden devam et\" rafında ve çan menüsünde gösterir. ", "Shows unfinished videos from apps like Netflix, YouTube and Prime with artwork in the continue row and the bell menu. ") +
            tx("Bir kez şu komutu çalıştır:\n\n$CMD_MEDIA", "Run this command once:\n\n$CMD_MEDIA")) {
        onMediaAccess()
    },
    SettingsEntry.Row("usage", tx("Kullanım istatistikleri", "Usage stats"), Icons.Filled.Lock, if (vm.usageAccess) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Kumanda tuşuyla açtıkların dahil gerçek son kullanılanlar. Bir kez şu komutu çalıştır:\n\n$CMD_USAGE", "True recently used apps, including ones opened with remote buttons. Run this command once:\n\n$CMD_USAGE")) {
        onUsageAccess()
    },
    SettingsEntry.Row("usage_report", tx("Kullanım raporu", "Usage report"), Icons.Filled.DateRange, null,
        tx("Bugün, dün ve son 7 günde hangi uygulamada ne kadar vakit geçti: ekran süresi, açılışlar, saatlere ve günlere göre dağılım. ",
            "How much time went to which app today, yesterday and over the last 7 days: screen time, opens, by hour and by day. ") +
            tx("Kullanım istatistikleri izni gerekir.", "Needs usage access.")) { onUsageReport() },
    SettingsEntry.Row("clear", tx("İzleme geçmişini temizle", "Clear watch history"), Icons.Filled.Delete, null,
        tx("Kaldığın yerden devam et ve son kullanılanlar listesini sıfırlar.", "Resets the continue-watching and recently used lists.")) { onClearHistory() },

    SettingsEntry.Header(tx("Kumanda", "Remote")),
    SettingsEntry.Row("home_redirect", tx("Home tuşunu LiteDroid'e yönlendir", "Send Home to LiteDroid"), Icons.Filled.Home,
        if (settings.homeRedirect) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Bazı TV kutuları kendi ana ekranlarının kapatılmasına izin vermez ve Home tuşu hep oraya gider. Bu açıkken kumanda kısayolu servisi " +
            "Home'u yakalar ve kutunun ana ekranı öne geldiğinde LiteDroid'i açar. LiteDroid zaten varsayılan ana ekransa hiçbir şey yapmaz. " +
            "Kumanda kısayolu (erişilebilirlik) açık olmalı.",
            "Some TV boxes don't let you turn off their own home screen, so Home always goes there. With this on, the remote shortcut service " +
            "catches Home and opens LiteDroid whenever the box's home screen comes to the front. Does nothing when LiteDroid is already the default. " +
            "Needs the remote shortcut (accessibility) on.")) {
        vm.updateSettings { it.copy(homeRedirect = !it.homeRedirect) }
    },
    SettingsEntry.Row("input_key", tx("Input tuşu", "Input button"), Icons.Filled.Star, settings.inputKey.label,
        tx("Kumandadaki Input (TV girişi) tuşu ne yapsın: hızlı panel, son uygulamaya dön (ör. Netflix ↔ YouTube), yüzen menü, ekran görüntüsü ya da LiteDroid ana ekranı. " +
            "Kapalı'da tuş sistemin ya da TV'nin kendi işini yapar. Kumanda kısayolu (erişilebilirlik) açık olmalı.",
            "What the remote's Input button does: quick panel, switch to the last app, floating menu, screenshot or LiteDroid home. " +
            "Off leaves it to the system or TV. Needs the remote shortcut (accessibility).")) {
        vm.updateSettings { it.copy(inputKey = InputKeyAction.entries.toList().next(it.inputKey)) }
    },
    SettingsEntry.Row("remote_menu", tx("Kumanda kısayolu (Geri'ye iki kez bas)", "Remote shortcut (double-press Back)"), Icons.Filled.Menu,
        if (vm.remoteShortcutEnabled()) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Bir uygulama açıkken Geri'ye hızlıca iki kez basınca yüzen menü açılır: saat, tüm skorlar, çalan müzik, skor ayarları. " +
            "Tek basış normal Geri'dir (çok kısa bir gecikmeyle). Açmak için: Android Ayarları → Erişilebilirlik → LiteDroid kumanda kısayolu. " +
            "Ya da bilgisayardan (başka erişilebilirlik hizmetin yoksa):\n\n${RemoteKeyService.ADB_ENABLE}",
            "While an app is open, press Back twice quickly to open the floating menu: clock, all scores, now playing, score settings. " +
            "A single press is a normal Back (with a tiny delay). Turn it on in Android Settings → Accessibility → LiteDroid remote shortcut, " +
            "or from a computer (if you use no other accessibility service):\n\n${RemoteKeyService.ADB_ENABLE}")) {
        onRemoteShortcut()
    },

    SettingsEntry.Header(tx("Ev ve aile", "Home and family")),
    SettingsEntry.Row("wifi_qr", tx("Misafir Wi-Fi QR'ı", "Guest Wi-Fi QR"), Icons.Filled.Share,
        settings.wifiSsid.ifBlank { tx("Ayarlanmadı", "Not set") },
        tx("Misafirler telefonla QR'ı okutup Wi-Fi'ye bağlanır, şifre yazdırmaya gerek kalmaz. Hızlı panelde de var.",
            "Guests scan the QR with their phone to join your Wi-Fi, no typing. Also in the quick panel.")) { onWifiQr() },
    SettingsEntry.Row("wifi_edit", tx("Wi-Fi ağı ve şifresi", "Wi-Fi network and password"), Icons.Filled.Edit, null,
        tx("Önce ağ adı, sonra şifre sorulur. Yalnızca bu TV'de saklanır.", "Asks for the network name, then the password. Stored only on this TV.")) { onEditWifi() },
    SettingsEntry.Row("wifi_sec", tx("Wi-Fi güvenliği", "Wi-Fi security"), Icons.Filled.Lock, settings.wifiSecurity.label,
        tx("Çoğu modemde WPA'dır. Şifresiz ağlarda QR'da şifre olmaz.", "Most routers use WPA. Open networks have no password in the QR.")) {
        vm.updateSettings { it.copy(wifiSecurity = WifiSecurity.entries.toList().next(it.wifiSecurity)) }
    },
    SettingsEntry.Row("phone_send", tx("Telefondan TV'ye gönder", "Send from your phone"), Icons.Filled.Send, null,
        tx("QR'ı okutan telefon yazı ya da bağlantı gönderir: yazı TV'de seçili yazı kutusuna gider (Netflix şifresi, YouTube araması…), bağlantı LiteDroid tarayıcısında açılır. Hızlı panelde de var.",
            "A phone that scans the QR can send text or links: text goes into the selected text box on the TV, links open in LiteDroid's browser. Also in the quick panel.")) { onPhoneSend() },
    SettingsEntry.Row("morning_weather", tx("Sabah hava uyarısı", "Morning weather alert"), Icons.Filled.Place,
        if (settings.morningWeather) tx("Açık", "On") else tx("Kapalı", "Off"),
        tx("Sabah 06-12 arası, gün içinde yağmur, kar ya da fırtına bekleniyorsa ana ekranda kısa bir uyarı çıkar: \"15:00 civarı yağmur, şemsiyeni al\". Günde bir kez.",
            "Between 6 and 12 in the morning, if rain, snow or a storm is expected later, a short alert shows on the home screen. Once a day.")) {
        vm.updateSettings { it.copy(morningWeather = !it.morningWeather) }
    },
    SettingsEntry.Row("break", tx("Mola hatırlatıcısı", "Break reminder"), Icons.Filled.Notifications,
        if (settings.breakMinutes == 0) tx("Kapalı", "Off") else tx("${settings.breakMinutes} dk", "${settings.breakMinutes} min"),
        tx("Bir uygulamada bu kadar süre kesintisiz kalınca köşede nazik bir mola hatırlatması çıkar, sonra aynı aralıkla tekrarlar. Ekran koruyucu ya da ekran kapalıyken süre sayılmaz. Kumanda kısayolu (erişilebilirlik) açık olmalı.",
            "After this long in one app, a gentle break reminder shows in the corner and repeats at the same interval. Screensaver or screen-off time doesn't count. Needs the remote shortcut (accessibility).")) {
        vm.updateSettings { it.copy(breakMinutes = listOf(0, 30, 45, 60, 90, 120).let { l -> l[(l.indexOf(it.breakMinutes).coerceAtLeast(0) + 1) % l.size] }) }
    },
    SettingsEntry.Row("lock_pin", tx("Uygulama kilidi PIN'i", "App lock PIN"), Icons.Filled.Lock,
        if (settings.lockPin.length == 4) tx("Ayarlı · ${settings.lockedApps.size} uygulama kilitli", "Set · ${settings.lockedApps.size} apps locked") else tx("Ayarlanmadı", "Not set"),
        tx("Bir uygulamayı kilitlemek için ana ekranda üstüne gel, Tamam'a basılı tut → \"Kilitle (PIN)\". Kilitli uygulama açılınca 4 haneli PIN sorulur; Geri ana ekrana döner. PIN'i değiştirmek için önce eskisi sorulur. Kumanda kısayolu (erişilebilirlik) açık olmalı.",
            "To lock an app, hold OK on it on the home screen → \"Lock with PIN\". A locked app asks for the 4-digit PIN; Back returns home. Changing the PIN asks for the old one first. Needs the remote shortcut (accessibility).")) { onLockPin() },
    SettingsEntry.Row("lock_clear", tx("Tüm kilitleri kaldır", "Remove all locks"), Icons.Filled.Delete, null,
        tx("PIN sorulur; doğruysa tüm kilitler ve PIN silinir.", "Asks for the PIN; then all locks and the PIN are removed.")) { onClearLocks() },

    SettingsEntry.Header(tx("Diğer", "More")),
    SettingsEntry.Row("wrapped", "LiteDroid Wrapped", Icons.Filled.Star,
        if (dev.litedroid.launcher.wrapped.WrappedEngine.unseen.value != null) tx("Yeni!", "New!") else null,
        tx("Her pazartesi geçen haftanın görsel özeti: en çok izlenenler, saat saat ısı haritası, rekorlar, oyunlar ve masallar, maçlar; yapay zekânın bestelediği müzikle. ",
            "A visual recap of last week every Monday: top apps, an hour-by-hour heatmap, records, games and stories, matches; with music composed by AI. ") +
            tx("Geçmiş haftalar ve bu haftanın önizlemesi burada.", "Past weeks and a preview of this week are here.")) { onWrapped() },
    SettingsEntry.Row("games", tx("Dahili oyunlar", "Built-in games"), Icons.Filled.PlayArrow, null,
        tx("Bilgi Yarışması, Yılan, Kutu İtme, Mini Yarış, SOS, XOX, Sudoku ve Mayın Tarlası. Modern arayüzde Ekstra sekmesinde de var.",
            "Quiz Night, Snake, Box Push, Mini Racer, SOS, Tic-Tac-Toe, Sudoku and Minesweeper. Also in the Extras tab of the Modern layout.")) { onGames() },
    SettingsEntry.Row("hidden", if (vm.showHidden) tx("Gizli uygulamaları sakla", "Conceal hidden apps") else tx("Gizli uygulamaları göster", "Show hidden apps"),
        Icons.Filled.Search, "${vm.hiddenApps.size}", null) { vm.toggleShowHidden() },
    SettingsEntry.Row("store", tx("Uygulama mağazası", "App store"), Icons.Filled.ShoppingCart, null, null) { onOpenStore() },
    SettingsEntry.Row("android", tx("Android ayarları", "Android settings"), Icons.Filled.Build, null, null) { onAndroidSettings() },
    SettingsEntry.Row("updates_check", tx("Güncellemeleri denetle", "Check for updates"), Icons.Filled.Refresh,
        when (val s = Updater.state.value) {
            is UpdateState.Available -> tx("v${s.release.version} hazır", "v${s.release.version} ready")
            is UpdateState.NeedsConfirm -> tx("Onay bekliyor", "Waiting for confirmation")
            is UpdateState.Downloading -> tx("İndiriliyor", "Downloading")
            else -> "v" + vm.appVersion
        },
        tx("Yeni sürümler GitHub'da yayınlanır. LiteDroid yarım saatte bir kendisi de bakar; yeni sürüm varsa çan menüsünde görünür.",
            "New versions are published on GitHub. LiteDroid also checks every half hour; a new version shows up in the bell menu.")) {
        if (Updater.state.value is UpdateState.Available || Updater.state.value is UpdateState.NeedsConfirm) onUpdates() else onCheckUpdates()
    },
    SettingsEntry.Row("updates_mode", tx("Güncellemeler", "Updates"), Icons.Filled.Settings, settings.updateMode.label,
        tx("Otomatik kur: yeni sürüm çıkınca ekranda sorulur (Şimdi güncelle / 1 saat / 3 saat sonra), ilerleme tam ekranda ya da köşede görünür, bitince yeniden başlar. " +
            "İlk güncellemede Android bir kez onay ister. Sadece haber ver: yalnızca köşede bildirim. Kapalı: hiç bakılmaz. Kurabilmesi için bir kez:\n\n$CMD_INSTALL",
            "Automatic: you're asked when a new version is out (Update now / in 1 h / in 3 h), progress shows full screen or in the corner, and it restarts when done. " +
            "Android asks once on the first update. Notify only: just a corner notice. Off: never checks. To let it install, run once:\n\n$CMD_INSTALL")) {
        vm.updateSettings { it.copy(updateMode = UpdateMode.entries.toList().next(it.updateMode)) }
    },
    SettingsEntry.Row("changelog", tx("Sürüm notları", "Release notes"), Icons.Filled.List, "v" + Changelog.releases.first().version,
        tx("İlk sürümden bugüne LiteDroid'e gelen tüm yenilikler, sürüm sürüm.", "Everything new in LiteDroid since the first version, release by release.")) { onChangelog() },
    SettingsEntry.Row("about", tx("Hakkında", "About"), Icons.Filled.Info, null, null) { onOpenAbout() },
)

/**
 * "Açılıyor" göstergesi: uygulamaya basıldığı an altta belirir, LiteDroid arkaya geçince kaybolur.
 * Zayıf kutularda açılış birkaç saniye sürdüğünde boşuna ikinci kez basılmasın diye.
 */
@Composable
private fun LaunchingPill(app: LauncherApp?) {
    var shown by remember { mutableStateOf<LauncherApp?>(null) }
    if (app != null) shown = app
    AnimatedVisibility(
        visible = app != null,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(200)),
        modifier = Modifier.fillMaxSize(),
    ) {
        val a = shown ?: return@AnimatedVisibility
        Box(Modifier.fillMaxSize().padding(bottom = 56.dp), contentAlignment = Alignment.BottomCenter) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE6101018))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .padding(start = 10.dp, end = 22.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(a.icon, contentDescription = null, modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)))
                Spacer(Modifier.width(12.dp))
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White.copy(alpha = 0.85f),
                )
                Spacer(Modifier.width(10.dp))
                Text(tx("${a.label} açılıyor…", "Opening ${a.label}…"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Bir kerelik ipucu: uygulamaya uzun basınca açılan menü. */
@Composable
private fun LongPressTip(visible: Boolean) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(250)),
        exit = fadeOut(tween(250)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize().padding(bottom = 40.dp), contentAlignment = Alignment.BottomCenter) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE6101018))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("💡", fontSize = 18.sp)
                Spacer(Modifier.width(10.dp))
                Text(
                    tx("İpucu: bir uygulamada Tamam'ı basılı tut → taşı, gizle, kilitle, favorilere ekle",
                        "Tip: hold OK on an app → move, hide, lock, add to favorites"),
                    color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp,
                )
            }
        }
    }
}
