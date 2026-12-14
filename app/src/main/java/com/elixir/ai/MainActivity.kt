package com.elixir.ai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.Display
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.elixir.ai.ui.AccountStatus
import com.elixir.ai.ui.AccentPreset
import com.elixir.ai.ui.AgentStore
import com.elixir.ai.ui.DailyActivityPoint
import com.elixir.ai.ui.FeedItem
import com.elixir.ai.ui.GlassLabState
import com.elixir.ai.ui.GroupAttachment
import com.elixir.ai.ui.GroupAttachAction
import com.elixir.ai.ui.HomeTelemetry
import com.elixir.ai.ui.LocalGroup
import com.elixir.ai.ui.LocalGroupMessage
import com.elixir.ai.ui.MessageAttachment
import com.elixir.ai.ui.MuseAccount
import com.elixir.ai.ui.MuseUsageQuota
import com.elixir.ai.ui.NfdActions
import com.elixir.ai.ui.NfdAgent
import com.elixir.ai.ui.NfdGroupChat
import com.elixir.ai.ui.NfdHome
import com.elixir.ai.ui.NfdTab
import com.elixir.ai.ui.NfdTheme
import com.elixir.ai.ui.PermissionsOnboardingDialog
import com.elixir.ai.ui.WebViewWorkspaceScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private val FILE_PROVIDER_AUTHORITY = BuildConfig.APPLICATION_ID + ".fileprovider"
private const val MAX_ATTACHMENT_BYTES = 50L * 1024L * 1024L

/** v1.9.178: batas total lampiran sekali kirim (foto + file). */
private const val MAX_PENDING_ATTACHMENTS = 12

class MainActivity : ComponentActivity() {
    private lateinit var accountRepository: AccountRepository
    private lateinit var groupRepository: GroupRepository
    private lateinit var telemetryCollector: TelemetryCollector
    private val webViewManager = MuseWebViewManager.shared

    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionRefreshTick++ }

    private val imagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionRefreshTick++ }

    private val cameraStartupPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissionRefreshTick++ }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback == null) return@registerForActivityResult

        val data = result.data
        val uris = parseFileChooserResult(result.resultCode, data)
        callback.onReceiveValue(uris)
    }

    // v1.9.178: Foto bisa memilih banyak sekaligus (maks 12 total lampiran).
    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_PENDING_ATTACHMENTS)
    ) { uris -> handlePickedAttachments(uris) }

    private val videoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let { handlePickedAttachment(it) } }

    // v1.9.178: File bisa memilih banyak sekaligus.
    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> handlePickedAttachments(uris) }

    // v1.9.82: pemilih audio untuk lampiran grup (menu "Audio").
    private val audioPickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { handlePickedAttachment(it) } }

    // v1.9.82: izin baca media HP (READ_MEDIA_* / READ_EXTERNAL_STORAGE).
    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissionRefreshTick++ }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionRefreshTick++
        if (granted) launchCamera()
        else Toast.makeText(this, "Izin kamera dibutuhkan untuk foto.", Toast.LENGTH_SHORT).show()
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (ok && file != null && file.exists()) {
            addPendingAttachments(
                listOf(
                    GroupAttachment(
                        uri = FileProvider.getUriForFile(this, FILE_PROVIDER_AUTHORITY, file),
                        name = file.name.substringAfter("_", file.name),
                        mime = "image/jpeg",
                        size = file.length()
                    )
                )
            )
        }
    }

    private var accounts by mutableStateOf<List<MuseAccount>>(emptyList())
    private var groups by mutableStateOf<List<LocalGroup>>(emptyList())
    private var groupMessages by mutableStateOf<List<LocalGroupMessage>>(emptyList())
    private var selectedTab by mutableStateOf(NfdTab.CHAT)
    private var activeAccountId by mutableStateOf<String?>(null)
    private var agents by mutableStateOf<List<NfdAgent>>(emptyList())
    private var openGroup by mutableStateOf<LocalGroup?>(null)
    /** v0.1.1 "buka pesan di peringkatnya": id pesan tujuan lompat
     *  saat chat grup dibuka (notifikasi mention / ketukan kartu /
     *  pratinjau). Null = buka di pesan terakhir. */
    private var openGroupMessageId by mutableStateOf<String?>(null)
    private var syncingQuotas by mutableStateOf(false)
    private var telemetry by mutableStateOf(HomeTelemetry())
    private var dailyActivity by mutableStateOf<List<DailyActivityPoint>>(emptyList())
    private var cookieAccountIds by mutableStateOf<Set<String>>(emptySet())
    private var warmAccountIds by mutableStateOf<Set<String>>(emptySet())
    private var webViewRenderEpoch by mutableIntStateOf(0)
    private var sessionStartElapsedMs: Long = 0L

    // --- Rotasi grup (v1.9.82: loop berjalan di AutoRelayService; Activity
    // hanya menyimpan cermin status untuk UI, diperbarui lewat broadcast
    // progres service) ---
    private var relayRunningGroupId by mutableStateOf<String?>(null)
    // v0.4.18: antrean chat pribadi/Broadcast TIDAK lagi di RAM Activity
    // (hilang saat Activity mati/siaran selesai terlewat) — persisten di
    // RelayRunStore dan dilanjutkan AutoRelayService sendiri.
    private var relayStartedAtMs: Long = 0L
    private var relayStatusText by mutableStateOf("")
    private var relayStageAccountId by mutableStateOf<String?>(null)

    // --- Mode Otomatis (cermin status service, seperti rotasi) ---
    private var autoRunningGroupId by mutableStateOf<String?>(null)

    // --- Perizinan baterai (v1.9.82): ditawarkan sekali per sesi aplikasi
    // saat rotasi/otomatis dimulai. ---
    private var batteryPromptShownThisSession = false

    // --- Onboarding perizinan (v1.9.82): sekali saat fresh install. ---
    private var showPermissionsOnboarding by mutableStateOf(false)
    private var permissionRefreshTick by mutableIntStateOf(0)

    private val stopAutoReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                AutoRelayService.ACTION_STOP_AUTO -> stopAutoMode()
                AutoRelayService.ACTION_STOP_RELAY -> stopRelay()
                AutoRelayService.ACTION_STOP_ALL -> {
                    stopRelay()
                    stopAutoMode()
                }
            }
        }
    }

    // v1.9.139: muat ulang pesan dari penyimpanan dikoales (broadcast
    // beruntun = satu parse), di IO, dan instance pesan lama dipakai
    // ulang per id supaya bubble yang tidak berubah tidak recompose.
    // Sebelumnya tiap broadcast parse ulang SEMUA pesan dan mengganti
    // seluruh daftar dengan objek baru.
    private var reloadMessagesJob: Job? = null
    // v1.9.181: reload yang ditunda selama WebView akun terbuka —
    // diterapkan begitu kembali ke layar utama (lihat LaunchedEffect
    // activeAccountId). Pesan tetap tersimpan service + notifikasi
    // tetap masuk; yang ditunda hanya refresh UI-nya.
    private var pendingReloadGroupMessages = false
    private var pendingLagNotificationMs: Long? = null
    private fun scheduleReloadGroupMessages() {
        // v1.9.181: WebView akun sedang terbuka — jangan ganggu main
        // thread/render WebView dengan merge + recompose layar utama
        // yang tidak terlihat. Chat grup yang sedang dibuka berada di
        // layar utama (activeAccountId null), jadi tetap realtime.
        if (activeAccountId != null) {
            pendingReloadGroupMessages = true
            return
        }
        reloadMessagesJob?.cancel()
        reloadMessagesJob = lifecycleScope.launch {
            delay(250L)
            // Snapshot referensi state saat ini; merge di background
            // memakai snapshot ini, main thread hanya menerapkan hasil.
            val messagesSnapshot = groupMessages
            val groupsSnapshot = groups
            val accountsSnapshot = accounts
            val loaded = withContext(Dispatchers.IO) { groupRepository.loadMessages() }
            // v1.9.173: service bisa membuat ruang chat pribadi baru.
            val loadedGroups = withContext(Dispatchers.IO) { groupRepository.loadGroups() }
            // v1.9.174: foto profil dari marker Bridge ditulis service ke
            // penyimpanan akun — muat ulang supaya daftar Chat pribadi
            // langsung menampilkan foto baru tanpa restart app.
            val loadedAccounts = withContext(Dispatchers.IO) { accountRepository.loadAccounts() }
            // v1.9.181: seluruh merge + perbandingan daftar (sebelumnya
            // di main thread, ikut berebut dengan render WebView saat
            // notifikasi Bridge masuk) sekarang di Default.
            val mergeStart = SystemClock.elapsedRealtime()
            val result = withContext(Dispatchers.Default) {
                val nextGroups = if (loadedGroups != groupsSnapshot) {
                    val localOnlyGroups = groupsSnapshot.filter { local ->
                        loadedGroups.none { it.id == local.id }
                    }
                    loadedGroups + localOnlyGroups
                } else {
                    null
                }
                val existingById = messagesSnapshot.associateBy { it.id }
                val loadedIds = loaded.mapTo(HashSet()) { it.id }
                val merged = loaded.map { existingById[it.id] ?: it }
                val localOnly = messagesSnapshot.filter { it.id !in loadedIds }
                val next = if (localOnly.isEmpty()) merged else merged + localOnly
                // v0.4.65: label ikut dibandingkan + disalin, bukan
                // cuma avatarUri — marker [nama-profil:] yang
                // diterapkan service latar sebelumnya tidak pernah
                // tampil di UI yang sedang terbuka (PP berubah,
                // nama basi sampai restart app).
                val nextAccounts =
                    if (loadedAccounts.map { Triple(it.id, it.avatarUri, it.label) } !=
                        accountsSnapshot.map { Triple(it.id, it.avatarUri, it.label) }
                    ) {
                        accountsSnapshot.map { current ->
                            loadedAccounts.firstOrNull { it.id == current.id }
                                ?.let {
                                    current.copy(
                                        avatarUri = it.avatarUri,
                                        label = it.label
                                    )
                                } ?: current
                        }
                    } else {
                        null
                    }
                // v1.9.165: isi sama (instance sama per id) jangan ganti
                // daftar — penggantian memicu recompose chat (berkedip).
                Triple(
                    nextGroups,
                    nextAccounts,
                    if (next != messagesSnapshot) next else null
                )
            }
            // WebView akun dibuka di tengah proses — tunda penerapan.
            if (activeAccountId != null) {
                pendingReloadGroupMessages = true
                return@launch
            }
            // State berubah selama merge (mis. pesan lokal baru) —
            // jangan timpa dengan hasil snapshot lama; jadwalkan ulang.
            if (groupMessages !== messagesSnapshot ||
                groups !== groupsSnapshot ||
                accounts !== accountsSnapshot
            ) {
                scheduleReloadGroupMessages()
                return@launch
            }
            val mergeMs = SystemClock.elapsedRealtime() - mergeStart
            val uiStart = SystemClock.elapsedRealtime()
            result.first?.let { groups = it }
            result.second?.let { accounts = it }
            result.third?.let { groupMessages = it }
            pendingLagNotificationMs?.let { notificationMs ->
                WebViewLagLog.record(
                    notificationMs,
                    mergeMs,
                    SystemClock.elapsedRealtime() - uiStart
                )
                pendingLagNotificationMs = null
            }
        }
    }

    /** v1.9.82: cermin status lari dari service — indikator titik, teks
     *  status, akun giliran, dan muat ulang pesan grup (service juga
     *  menulis pesan ke penyimpanan yang sama). */
    private val relayProgressReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AutoRelayService.ACTION_RELAY_PROGRESS) return
            val groupId = intent.getStringExtra(AutoRelayService.EXTRA_PROGRESS_GROUP_ID) ?: return
            val running = intent.getBooleanExtra(AutoRelayService.EXTRA_PROGRESS_RUNNING, false)
            val mode = intent.getStringExtra(AutoRelayService.EXTRA_PROGRESS_MODE)
            val status = intent.getStringExtra(AutoRelayService.EXTRA_PROGRESS_STATUS) ?: ""
            val stageAccount = intent.getStringExtra(AutoRelayService.EXTRA_PROGRESS_STAGE_ACCOUNT)
            if (running) {
                if (mode == RelayRun.MODE_AUTO) {
                    autoRunningGroupId = groupId
                    relayRunningGroupId = null
                } else {
                    relayRunningGroupId = groupId
                    autoRunningGroupId = null
                }
                relayStatusText = status
                relayStageAccountId = stageAccount
            } else {
                if (relayRunningGroupId == groupId) relayRunningGroupId = null
                if (autoRunningGroupId == groupId) autoRunningGroupId = null
                relayStatusText = ""
                relayStageAccountId = null
                // v0.4.18: antrean berikutnya dilanjutkan service
                // sendiri (persisten), bukan receiver ini.
            }
            // Pesan baru dari service — muat ulang di IO (v1.9.138),
            // gabung per id agar append lokal belum tersimpan tidak hilang.
            scheduleReloadGroupMessages()
        }
    }

    /** v1.9.94: pesan Bridge dari service latar — muat ulang chat grup. */
    private val bridgeMessagesReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BridgePollingService.ACTION_BRIDGE_MESSAGES) return
            if (activeAccountId != null) {
                pendingLagNotificationMs =
                    intent.getLongExtra(BridgePollingService.EXTRA_NOTIFICATION_MS, 0L)
            }
            scheduleReloadGroupMessages()
        }
    }

    // --- Lampiran grup (foto/video/file, dua arah) ---
    private var pendingGroupAttachments by mutableStateOf<List<GroupAttachment>>(emptyList())
    private var relayPendingAttachmentUri: Uri? = null
    @Volatile
    private var relayAttachmentDelivered = false
    private var pendingCameraFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // v1.9.52: terapkan tema tersimpan sebelum UI pertama digambar.
        // v1.9.169: startup defensif — data lama rusak tidak boleh FC.
        runCatching { ProxyManager.applySaved(this) }

        enableHighRefreshRate()
        configureSystemBars(isHome = true)

        accountRepository = AccountRepository(this)
        groupRepository = GroupRepository(this)
        RelayLog.init(this)
        WebViewLagLog.init(this)
        // v1.9.174: catat crash ke log teknis sebelum proses mati, supaya
        // "app restart sendiri" bisa didiagnosis dari Log bug.
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                RelayLog.add(
                    "CRASH",
                    "${error.javaClass.simpleName}: ${error.message} " +
                        "di ${thread.name} — " +
                        error.stackTrace.take(6).joinToString(" <- ") {
                            "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"
                        }
                )
            }
            previousHandler?.uncaughtException(thread, error)
        }
        groups = runCatching { groupRepository.loadGroups() }.getOrDefault(emptyList())
        // v1.9.184: app dibuka (cold start) langsung ke grup yang
        // di-pin — GroupsPage membuka grup pin itu sendiri. Tanpa
        // grup pin perilaku lama (tab Akun). Ketukan notifikasi di
        // handleNotificationIntent tetap menimpa pilihan ini.
        if (groups.any { it.pinned && it.privateAccountId == null }) {
            selectedTab = NfdTab.GRUP
        }
        agents = runCatching { AgentStore.load(this) }.getOrDefault(emptyList())
        // v1.9.206 (P3): cold start — hanya daftar grup yang dibaca
        // sinkron (kecil, dan pilihan tab awal grup-pin v1.9.184 harus
        // diketahui sebelum frame pertama supaya tidak berkedip pindah
        // tab). Pesan (blob JSON raksasa), akun, dan aktivitas harian
        // dimuat di IO; home render dulu (kosong/skeleton) lalu terisi
        // saat muat selesai. Purge gelembung sistem lama ikut ke IO.
        // Merge menjaga pesan lokal yang sempat masuk sebelum muat
        // selesai (pola yang sama dengan scheduleReloadGroupMessages).
        lifecycleScope.launch(Dispatchers.IO) {
            val loadedMessages = runCatching { groupRepository.loadMessages() }
                .getOrDefault(emptyList())
            val loadedAccounts = runCatching { accountRepository.loadAccounts() }
                .getOrDefault(emptyList())
            val loadedDaily = runCatching { accountRepository.loadRecentDailyActivity() }
                .getOrDefault(emptyList())
            // v1.9.36: hapus gelembung info "Grup dibuat/diubah" yang
            // sudah tersimpan (Yagi: "Ini APUS") — gelembung sistem lain
            // (Rotasi dimulai/selesai, Mode Otomatis) tetap dipertahankan.
            val privateGroupIds = groups.filter { it.privateAccountId != null }
                .mapTo(HashSet()) { it.id }
            val purgedMessages = loadedMessages.filterNot {
                it.senderId == "system" &&
                    (it.text.startsWith("Grup dibuat") || it.text.startsWith("Grup diubah") ||
                        // v1.9.174: gelembung sistem rotasi lama di chat pribadi dibuang.
                        (it.groupId in privateGroupIds && it.text.startsWith("Rotasi")))
            }
            val purged = purgedMessages.size != loadedMessages.size
            withContext(Dispatchers.Main) {
                val loadedIds = purgedMessages.mapTo(HashSet()) { it.id }
                val localOnly = groupMessages.filter { it.id !in loadedIds }
                groupMessages = if (localOnly.isEmpty()) purgedMessages
                else purgedMessages + localOnly
                if (accounts.isEmpty()) accounts = loadedAccounts
                if (dailyActivity.isEmpty()) dailyActivity = loadedDaily
            }
            if (purged) {
                groupRepository.saveMessages(purgedMessages)
                groups.forEach { group ->
                    GroupTranscript.saveTranscriptFile(
                        this@MainActivity, group, purgedMessages, loadedAccounts
                    )
                }
            }
        }
        telemetryCollector = TelemetryCollector(this)
        runCatching { BridgePollingService.startIfNeeded(this) }
        runCatching { MuseNotificationHelper.ensureChannels(this) }
        requestNotificationPermissionIfNeeded()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED
        ) imagePermissionLauncher.launch(Manifest.permission.READ_MEDIA_IMAGES)
        else if (!isCameraGranted()) cameraStartupPermissionLauncher.launch(Manifest.permission.CAMERA)
        runCatching { handleNotificationIntent(intent) }
        ContextCompat.registerReceiver(
            this,
            stopAutoReceiver,
            IntentFilter().apply {
                addAction(AutoRelayService.ACTION_STOP_AUTO)
                addAction(AutoRelayService.ACTION_STOP_RELAY)
                addAction(AutoRelayService.ACTION_STOP_ALL)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ContextCompat.registerReceiver(
            this,
            relayProgressReceiver,
            IntentFilter(AutoRelayService.ACTION_RELAY_PROGRESS),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ContextCompat.registerReceiver(
            this,
            bridgeMessagesReceiver,
            IntentFilter(BridgePollingService.ACTION_BRIDGE_MESSAGES),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        // v1.9.82: bila ada lari service yang aktif (mis. Activity dibuka
        // lagi setelah di-swipe), pulihkan cermin statusnya dari penyimpanan.
        runCatching { RelayRunStore.load(this) }.getOrNull()?.let { activeRun ->
            if (activeRun.isAuto) autoRunningGroupId = activeRun.groupId
            else relayRunningGroupId = activeRun.groupId
        }
        // v0.4.18: lari tersimpan/antrean Broadcast tanpa service yang
        // berjalan dulu memblokir semua kiriman selamanya — bangunkan
        // service untuk melanjutkan (guard loop aktif di service).
        if (RelayRunStore.load(this) != null ||
            RelayRunStore.loadQueue(this).isNotEmpty()
        ) {
            AutoRelayService.processQueue(this)
        }
        showPermissionsOnboarding = !isPermissionsOnboarded()

        if (!webViewManager.isMultiProfileSupported) {
            Toast.makeText(
                this,
                "WebView perangkat tidak mendukung Multi-Profile terisolasi.",
                Toast.LENGTH_LONG
            ).show()
        }

        setContent {
            NfdTheme {
                val activeAccount = accounts.firstOrNull { it.id == activeAccountId }
                val pendingGroupId = GroupChatNavigation.pendingOpenGroupId
                LaunchedEffect(pendingGroupId, GroupChatNavigation.openRequestTick) {
                    if (pendingGroupId != null) {
                        groups.firstOrNull { it.id == pendingGroupId }?.let {
                            openGroup = it
                            selectedTab = NfdTab.GRUP
                        }
                        GroupChatNavigation.pendingOpenGroupId = null
                        // v0.1.1: bawa id pesan mention notifikasi —
                        // chat melompat ke peringkat pesan itu.
                        openGroupMessageId = GroupChatNavigation.pendingMentionMessageId
                        GroupChatNavigation.pendingMentionMessageId = null
                    }
                }
                LaunchedEffect(activeAccountId) {
                    configureSystemBars(isHome = activeAccountId == null)
                    if (activeAccountId == null) {
                        if (pendingReloadGroupMessages) {
                            pendingReloadGroupMessages = false
                            scheduleReloadGroupMessages()
                        }
                        refreshTelemetry(probeNetwork = false, checkCookies = true)
                    }
                }

                if (activeAccount == null) {
                    val currentOpenGroup = openGroup?.let { og ->
                        groups.firstOrNull { it.id == og.id }
                    }
                    if (currentOpenGroup != null) {
                        // v0.1.1: urut kronologis (epochMs) — pesan
                        // tampil sesuai peringkat waktunya, bukan acak.
                        val groupMsgs = groupMessages.filter { it.groupId == currentOpenGroup.id }
                            .sortedBy { it.epochMs }
                        NfdGroupChat(
                            group = currentOpenGroup,
                            messages = groupMsgs,
                            accounts = accounts,
                            agents = agents,
                            relayRunning = relayRunningGroupId == currentOpenGroup.id,
                            relayStatusText = relayStatusText,
                            onBack = { openGroup = null; openGroupMessageId = null },
                            onOpenAccount = { target -> openAccount(target) },
                            onSend = { text, reply -> sendGroupMessage(currentOpenGroup, text, attachments = pendingGroupAttachments, replyTo = reply) },
                            onSendMarkerText = { text -> sendTeamMarker(currentOpenGroup, text) },
                            pendingAttachments = pendingGroupAttachments,
                            onRemoveAttachment = { att -> pendingGroupAttachments = pendingGroupAttachments - att },
                            onAttachAction = { action ->
                                when (action) {
                                    GroupAttachAction.CAMERA -> {
                                        if (isCameraGranted()) launchCamera()
                                        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                    GroupAttachAction.PHOTO -> photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                    GroupAttachAction.VIDEO -> videoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                    )
                                    GroupAttachAction.AUDIO -> audioPickerLauncher.launch("audio/*")
                                    GroupAttachAction.FILE -> filePickerLauncher.launch("*/*")
                                    GroupAttachAction.POLL -> { /* dialog polling di UI */ }
                                }
                            },
                            onCreatePoll = { question, options ->
                                val marker = TeamStore.addPoll(this, currentOpenGroup.id, currentOpenGroup.name, question, options)
                                if (marker != null) {
                                    sendTeamMarker(currentOpenGroup, marker)
                                    Toast.makeText(this, "Polling dibuat", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(this, "Polling butuh pertanyaan + minimal 2 pilihan.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onDeletePoll = { pollId ->
                                val marker = TeamStore.deletePoll(this, pollId, currentOpenGroup.name)
                                if (marker != null) {
                                    sendTeamMarker(currentOpenGroup, marker)
                                    Toast.makeText(this, "Dihapus", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onToggleQa = { enabled -> setGroupQaMode(currentOpenGroup, enabled) },
                            onSetTransportMode = { mode -> setTransportMode(currentOpenGroup, mode) },
                            onSetRelayRounds = { rounds -> setGroupRelay(currentOpenGroup, currentOpenGroup.relayEnabled, rounds) },
                            onStartAutoMode = { startAutoMode(currentOpenGroup) },
                            onStopAutoMode = { stopAutoMode() },
                            onRunQa = { topic -> runQa(currentOpenGroup, topic) },
                            autoRunning = autoRunningGroupId == currentOpenGroup.id,
                            onChangeGroupPhoto = { target -> pickProfilePhoto(PhotoTarget.Group(target.id)) },
                            onChangeSenderPhoto = { name -> pickProfilePhoto(PhotoTarget.Sender(name)) },
                            onChangeAccountPhoto = { target -> pickProfilePhoto(PhotoTarget.Account(target.id)) },
                            onRenameMember = { target, newLabel -> renameAccount(target, newLabel) },
                            onSetMemberTitle = { target, gelar -> setAccountTitle(target, gelar) },
                            onEditMessage = { message, text -> editGroupMessage(currentOpenGroup, message, text) },
                            onDeleteMessage = { message -> deleteGroupMessage(currentOpenGroup, message) },
                            onStopRelay = { stopRelay() },
                            scrollToMessageId = openGroupMessageId,
                            onScrollToMessageConsumed = { openGroupMessageId = null },
                        )
                    } else {
                        val feedItems = remember(groupMessages) { parseFeedItems(groupMessages) }
                        NfdHome(
                            accounts = accounts,
                            agents = agents,
                            groups = groups,
                            groupMessages = groupMessages,
                            dailyActivity = dailyActivity,
                            feedItems = feedItems,
                            selectedTab = selectedTab,
                            onTabSelected = { selectedTab = it },
                            syncing = syncingQuotas,
                            relayRunningGroupId = relayRunningGroupId,
                            autoRunningGroupId = autoRunningGroupId,
                            relayStatusText = relayStatusText,
                            telemetry = telemetry,
                            actions = NfdActions(
                                onSyncQuotas = { syncAllQuotas() },
                                onOpenAccount = { target -> openAccount(target) },
                                onAddAccount = { label, accentId -> createAndOpenAccount(label, accentId) },
                                onRenameAccount = { target, newLabel -> renameAccount(target, newLabel) },
                                onDeleteAccount = { target -> deleteAccount(target) },
                                onResetAccount = { target -> resetAccountSession(target) },
                                onAgentsChanged = { updated ->
                                    agents = updated
                                    AgentStore.save(this@MainActivity, updated)
                                },
                                onSendGroupMessage = { target, text -> sendGroupMessage(target, text) },
                                onRunQa = { target, topic -> runQa(target, topic) },
                                onSetQaMode = { target, enabled -> setGroupQaMode(target, enabled) },
                                onCreateGroup = { name, memberIds -> createGroup(name, memberIds) },
                                onUpdateGroup = { target, name, memberIds -> updateGroup(target, name, memberIds) },
                                onDeleteGroup = { target -> deleteGroup(target) },
                                onToggleGroupPin = { target -> toggleGroupPin(target) },
                                onSetRelayRounds = { target, rounds -> setGroupRelay(target, target.relayEnabled, rounds) },
                                onSetTransportMode = { target, mode -> setTransportMode(target, mode) },
                                onStartAutoMode = { target -> startAutoMode(target) },
                                onStopAutoMode = { stopAutoMode() },
                                onEditGroupMessage = { target, message, text -> editGroupMessage(target, message, text) },
                                onExportBackup = { backupLauncher.launch("elixir-backup.json") },
                                onImportBackup = { restoreLauncher.launch(arrayOf("*/*")) },
                                onOpenGroupChat = { target, messageId ->
                                    openGroup = target
                                    openGroupMessageId = messageId
                                },
                                onChangeAccountPhoto = { target -> pickProfilePhoto(PhotoTarget.Account(target.id)) },
                                onChangeGroupPhoto = { target -> pickProfilePhoto(PhotoTarget.Group(target.id)) },
                                onChangeSenderPhoto = { name -> pickProfilePhoto(PhotoTarget.Sender(name)) },
                                onSendAgentMessage = { agent, text -> sendAgentMessage(agent, text) },
                                onRunDiscussion = { topic -> runDiscussion(topic) },
                                onClearAgentLog = { agent -> clearAgentLog(agent) },
                                onStopRelay = { stopRelay() },
                                onBroadcastPrivate = { keys, text -> broadcastPrivate(keys, text) },
                                onSetWebViewPower = { on -> setWebViewPower(on) },
                            ),
                        )
                    }
                } else {
                    WebViewWorkspaceScreen(
                        activeAccount = activeAccount,
                        allAccounts = accounts,
                        renderEpoch = webViewRenderEpoch,
                        webViewFactory = { context, account, onProgressChanged ->
                            registerAccountEventCallbacks(account)
                            webViewManager.getOrCreateWebView(
                                context = context,
                                account = account,
                                onProgressChanged = onProgressChanged,
                                onUsageCaptured = { captured, isManual ->
                                    handleUsageCaptured(account.id, captured, showToast = isManual)
                                },
                                onUsageSyncFailed = {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Pastikan akun sudah login di muse.ai untuk sync kuota.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onRendererGone = {
                                    warmAccountIds = webViewManager.warmAccountIds
                                    if (activeAccountId == account.id) {
                                        webViewRenderEpoch++
                                    }
                                },
                                onShowFileChooser = ::launchFileChooser
                            ).also {
                                warmAccountIds = webViewManager.warmAccountIds
                            }
                        },
                        onBackToAccounts = { returnToHome() },
                        onSwitchAccount = { nextAccount -> openAccount(nextAccount) },
                        onSyncUsage = { webView ->
                            webViewManager.scanUsageNow(webView)
                        },
                        onWebAction = { testId ->
                            webViewManager.triggerWebAction(activeAccount.id, testId)
                        },
                        onSetTitle = { title -> setAccountTitle(activeAccount, title) }
                    )
                }

                // Panggung rotasi permanen (v1.7.0) — hidup selama Activity,
                // di luar pergantian tab/layar, supaya giliran tidak mati
                // saat layar grup ditinggal.
                RelayStageHost(
                    stageAccountId = relayStageAccountId,
                    accounts = accounts
                )

                // v1.9.82: layar daftar perizinan saat fresh install.
                key(permissionRefreshTick) {
                    if (showPermissionsOnboarding) {
                        PermissionsOnboardingDialog(
                            notificationGranted = isNotificationGranted(),
                            onRequestNotifications = { requestNotificationPermissionIfNeeded() },
                            batteryExempt = BatteryOpt.isExempt(this@MainActivity),
                            onRequestBattery = { BatteryOpt.requestExemption(this@MainActivity) },
                            cameraGranted = isCameraGranted(),
                            onRequestCamera = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                            mediaGranted = isMediaGranted(),
                            onRequestMedia = { mediaPermissionLauncher.launch(mediaPermissions()) },
                            onContinue = {
                                markPermissionsOnboarded()
                                showPermissionsOnboarding = false
                            }
                        )
                    }
                }
            }
        }

        // v1.6.7: panaskan sesi anggota grup di latar supaya rotasi tidak
        // mulai dari nol tiap giliran (lihat warmGroupSessions).
        warmGroupSessions()
        startOutboxRetry()
    }

    override fun onResume() {
        super.onResume()
        GroupChatNavigation.appInForeground = true
        BridgePollingService.startIfNeeded(this)
        // v1.9.82: segarkan status izin (mis. kembali dari layar sistem baterai).
        permissionRefreshTick++
        val currentId = activeAccountId
        if (currentId != null) {
            if (sessionStartElapsedMs == 0L) {
                sessionStartElapsedMs = SystemClock.elapsedRealtime()
            }
            webViewManager.resumeActiveWebView(currentId)
        } else {
            refreshTelemetry(probeNetwork = false, checkCookies = true)
        }
    }

    override fun onPause() {
        GroupChatNavigation.appInForeground = false
        flushActiveSessionDuration()
        webViewManager.flushAllCookies()
        // v1.9.45: saat rotasi/otomatis berjalan, JANGAN pause WebView sama
        // sekali — Yagi: lari tidak jalan di latar belakang. v1.7.0 hanya
        // mengecualikan giliran yang sedang jalan, tapi WebView anggota
        // berikutnya ikut ter-pause; begitu gilirannya tiba halamannya beku
        // dan balasan tidak mengalir. Saat tidak ada lari, pause seperti
        // biasa (hemat baterai).
        if (relayRunningGroupId == null && autoRunningGroupId == null) {
            webViewManager.pauseAllWebViews()
        }
        super.onPause()
    }

    // v1.9.174: tekanan memori (banyak WebView hangat) — pause WebView
    // saat tidak ada lari, supaya sistem tidak membunuh proses (app
    // terasa restart sendiri).
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW &&
            relayRunningGroupId == null && autoRunningGroupId == null
        ) {
            webViewManager.pauseAllWebViews()
        }
    }

    private fun refreshTelemetry(probeNetwork: Boolean, checkCookies: Boolean = true) {
        lifecycleScope.launch {
            warmAccountIds = webViewManager.warmAccountIds
            val detectedCookies = if (checkCookies) {
                webViewManager.accountsWithCookies(accounts.map { it.id }).also {
                    cookieAccountIds = it
                }
            } else {
                cookieAccountIds
            }
            if (checkCookies) {
                dailyActivity = accountRepository.loadRecentDailyActivity()
            }

            val snapshot = withContext(Dispatchers.IO) {
                telemetryCollector.collectLocalSnapshot(
                    multiProfileSupported = webViewManager.isMultiProfileSupported,
                    warmWebViewCount = webViewManager.warmCount,
                    cookieProfileCount = detectedCookies.size,
                    previous = telemetry
                )
            }
            telemetry = if (probeNetwork) snapshot.copy(isProbing = true) else snapshot

            if (probeNetwork) {
                telemetry = telemetryCollector.probeMuseEndpoint(telemetry)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun enableHighRefreshRate() {
        runCatching {
            val currentDisplay: Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display ?: windowManager.defaultDisplay
            } else {
                windowManager.defaultDisplay
            } ?: return

            val currentMode = currentDisplay.mode ?: return
            val bestMode = currentDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
                ?: return

            if (bestMode.modeId != currentMode.modeId) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestMode.modeId
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun configureSystemBars(isHome: Boolean) {
        // Window translusen: latar window transparan supaya wallpaper HP
        // tembus samar di balik background Salt + scrim (Compose).
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        // v0.1.4: blur wallpaper di belakang jendela (API 31+) —
        // background NFD jadi blur dari wallpaper, tanpa glow warna.
        // v0.1.12: nilai awal +50% (80 -> 120 px), sejalan dengan
        // blur jendela di NfdTheme (300 px di 100%); nilai ini hanya
        // sementara sebelum komposisi pertama mengambil alih.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // v0.2.1 (verdict Bos: "Background blakang juga ngga
            // berfungsi"): blurBehindRadius TIDAK bekerja tanpa
            // FLAG_BLUR_BEHIND — radius terpasang tapi sistem tidak
            // pernah mem-blur wallpaper di belakang jendela. Flag
            // ini yang menghidupkannya; slider "Blur latar"
            // mengatur radiusnya di NfdTheme.
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            // v0.4.35: jangan blur wallpaper sebelum slider dibaca (Bos: masih pucat)
            window.attributes = window.attributes.apply { blurBehindRadius = 0 }
        }
        if (isHome) {
            // v1.9.81: bar sistem transparan + edge-to-edge — background
            // (canvas + motif) mengalir sampai tepi layar, jadi bar atas/
            // bawah tidak lagi keliatan seperti strip terpotong. Semua
            // tab home sudah pakai statusBarsPadding/navigationBarsPadding,
            // jadi konten tetap di bawah bar sistem.
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !night
                isAppearanceLightNavigationBars = !night
            }
        } else {
            // v1.9.141: layar akun juga edge-to-edge seperti home.
            // Sebelumnya decorFitsSystemWindows=true di sini sementara
            // WebViewWorkspaceScreen ikut memakai statusBarsPadding +
            // padding atas 56dp, jadi inset atas bertumpuk dan header
            // muse.ai terdorong turun dengan celah hitam besar di
            // atasnya. Sekarang inset ditangani sekali di Compose.
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val obsidian = 0xFF100E16.toInt()
            window.statusBarColor = obsidian
            window.navigationBarColor = obsidian
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    /** v1.9.173: chat pribadi memakai tampilan chat grup, TIDAK membuka
     *  WebView. Satu ruang per akun (anggota tunggal), riwayat tersimpan
     *  lokal seperti pesan grup; kirim lewat relay satu anggota. */
    private fun ensurePrivateChatGroup(account: MuseAccount): LocalGroup {
        val privateId = "private_${account.id}"
        val existing = groups.firstOrNull { it.id == privateId }
        if (existing == null) {
            val group = LocalGroup(
                id = privateId,
                name = account.label,
                memberIds = listOf(account.id),
                createdAtEpochMs = System.currentTimeMillis(),
                relayEnabled = true,
                relayRounds = 1,
                qaMode = true,
                transportMode = "webview",
                privateAccountId = account.id
            )
            groups = groups + group
            groupRepository.saveGroups(groups)
        } else if (existing.name != account.label || existing.privateAccountId != account.id ||
            existing.transportMode != "webview"
        ) {
            // v0.4.18 (Bos 15:52): chat pribadi akun lokal WAJIB jalur
            // WebView/relay ke chat utama akun itu. Jalur Bridge/
            // Cloudflare yang sempat terpilih di panel membuat pesan
            // ("oi", Broadcast) terkirim ke room realtime bernama
            // akun — tidak pernah sampai chat utama. Paksa webview.
            groups = groups.map {
                if (it.id == privateId) it.copy(
                    name = account.label,
                    memberIds = listOf(account.id),
                    relayEnabled = true,
                    qaMode = true,
                    transportMode = "webview",
                    privateAccountId = account.id
                ) else it
            }
            groupRepository.saveGroups(groups)
        }
        return groups.first { it.id == privateId }
    }

    private fun openPrivateChat(account: MuseAccount) {
        val group = ensurePrivateChatGroup(account)
        GroupChatNavigation.pendingOpenGroupId = group.id
        selectedTab = NfdTab.GRUP
    }

    /** v1.9.179: pesan masal ke chat pribadi terpilih — jalur kirim
     *  yang sama seperti chat satu-satu (Bridge [pribadi:Nama] untuk
     *  anggota Bridge, relay pribadi untuk akun lokal). Akun lokal
     *  berurutan lewat antrean pribadi supaya tidak hilang kena guard
     *  relay; antrean dilanjutkan ke grup berikutnya saat lari selesai. */
    private fun broadcastPrivate(keys: List<String>, text: String) {
        // Teks utuh apa adanya dari kolom (hanya ujung dirapikan) —
        // awalan seperti "Perintah langsung Bos:" tidak dipotong.
        val clean = text.trim()
        if (clean.isBlank() || keys.isEmpty()) return
        var sentCount = 0
        keys.distinct().forEach { key ->
            val group = when {
                key.startsWith("acc:") -> accounts
                    .firstOrNull { it.id == key.removePrefix("acc:") }
                    ?.let { ensurePrivateChatGroup(it) }
                key.startsWith("grp:") -> groups
                    .firstOrNull { it.id == key.removePrefix("grp:") }
                else -> null
            }
            if (group != null) {
                // v0.4.18: teks sama yang masih berjalan/terantre untuk
                // akun ini tidak didobel (bubble + kiriman) — Broadcast
                // ulang saat antrean belum jalan bukan kiriman baru.
                if (group.privateAccountId != null &&
                    RelayRunStore.isQueuedOrRunning(this, group.id, clean)
                ) {
                    RelayLog.add("ROTASI", "broadcast ke \"${group.name}\" sudah berjalan/terantre — tidak didobel")
                } else {
                    sendGroupMessage(group, clean)
                    sentCount++
                }
            }
        }
        RelayLog.add("ROTASI", "pesan masal dikirim ke $sentCount chat pribadi")
        // Pastikan service bangun untuk menjalankan/melanjutkan antrean.
        AutoRelayService.processQueue(this)
    }

    /** v1.9.173: tombol Message di popup profil — buka chat pribadi
     *  pengirim (akun lokal bila ada, selain itu ruang Bridge). */
    private fun openPrivateSender(senderName: String, account: MuseAccount?) {
        if (account != null) {
            openPrivateChat(account)
            return
        }
        val group = PrivateBridge.ensurePrivateGroup(this, senderName)
        val loadedGroups = groupRepository.loadGroups()
        if (loadedGroups != groups) {
            val localOnlyGroups = groups.filter { local ->
                loadedGroups.none { it.id == local.id }
            }
            groups = loadedGroups + localOnlyGroups
        }
        GroupChatNavigation.pendingOpenGroupId = group.id
        selectedTab = NfdTab.GRUP
    }

    /** v1.9.173: ganti foto profil akun gaya Telegram — salin foto
     *  pilihan ke penyimpanan app supaya tetap ada. */
    private fun setAccountPhoto(account: MuseAccount, uriString: String) {
        val savedUri = runCatching {
            val dir = java.io.File(filesDir, "avatars").apply { mkdirs() }
            val out = java.io.File(dir, "${account.id}_${System.currentTimeMillis()}.img")
            contentResolver.openInputStream(android.net.Uri.parse(uriString))?.use { input ->
                out.outputStream().use { input.copyTo(it) }
            } ?: return
            android.net.Uri.fromFile(out).toString()
        }.getOrNull() ?: return
        accounts = accounts.map {
            if (it.id == account.id) it.copy(avatarUri = savedUri) else it
        }
        accountRepository.saveAccounts(accounts)
        // v0.4.37: foto diganti dari akun langsung berubah di
        // grup (satu kunci kanonis di ProfilePhotoStore).
        ProfilePhotoStore.set(this, account.label, savedUri)
    }

    /** v1.9.173: Bos mengganti foto profil anggota Bridge dari app. */
    private fun setSenderPhoto(senderName: String, uriString: String) {
        val savedUri = runCatching {
            val dir = java.io.File(filesDir, "avatars").apply { mkdirs() }
            val out = java.io.File(
                dir,
                "bridge_${PrivateBridge.normalize(senderName)}_${System.currentTimeMillis()}.img"
            )
            contentResolver.openInputStream(android.net.Uri.parse(uriString))?.use { input ->
                out.outputStream().use { input.copyTo(it) }
            } ?: return
            android.net.Uri.fromFile(out).toString()
        }.getOrNull() ?: return
        ProfilePhotoStore.set(this, senderName, savedUri)
        // v0.4.37: foto diganti dari grup langsung berubah di
        // kartu akun orang yang sama (kanonis+alias).
        val matched = accounts.firstOrNull {
            MemberIdentity.samePerson(it.label, senderName) ||
                MemberIdentity.samePerson(it.detectedName.orEmpty(), senderName)
        }
        if (matched != null) {
            accounts = accounts.map {
                if (it.id == matched.id) it.copy(avatarUri = savedUri) else it
            }
            accountRepository.saveAccounts(accounts)
        }
        // Paksa recompose daftar/bubble supaya foto baru tampil.
        groupMessages = groupMessages.toList()
    }

    /** v1.9.186: ganti foto grup gaya Telegram — simpan di
     *  ProfilePhotoStore kunci "grup-<id>" (avatar baca dari sana). */
    private fun setGroupPhoto(group: LocalGroup, uriString: String) {
        val savedUri = runCatching {
            val dir = java.io.File(filesDir, "avatars").apply { mkdirs() }
            val out = java.io.File(dir, "group_${group.id}_${System.currentTimeMillis()}.img")
            contentResolver.openInputStream(android.net.Uri.parse(uriString))?.use { input ->
                out.outputStream().use { input.copyTo(it) }
            } ?: return
            android.net.Uri.fromFile(out).toString()
        }.getOrNull() ?: return
        ProfilePhotoStore.set(this, "grup-${group.id}", savedUri)
        Toast.makeText(this, "Foto grup diganti", Toast.LENGTH_SHORT).show()
    }

    /** Target pemilih foto profil (ketuk avatar): akun / grup / anggota. */
    private sealed interface PhotoTarget {
        data class Account(val accountId: String) : PhotoTarget
        data class Group(val groupId: String) : PhotoTarget
        data class Sender(val name: String) : PhotoTarget
    }

    private var pendingPhotoTarget by mutableStateOf<PhotoTarget?>(null)

    // Pemilih foto profil (galeri + foto cloud/internet via photo picker).
    private val profilePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val target = pendingPhotoTarget
        pendingPhotoTarget = null
        if (uri == null || target == null) return@registerForActivityResult
        when (target) {
            is PhotoTarget.Account -> accounts.firstOrNull { it.id == target.accountId }
                ?.let { setAccountPhoto(it, uri.toString()) }
            is PhotoTarget.Group -> groups.firstOrNull { it.id == target.groupId }
                ?.let { setGroupPhoto(it, uri.toString()) }
            is PhotoTarget.Sender -> setSenderPhoto(target.name, uri.toString())
        }
    }

    private fun pickProfilePhoto(target: PhotoTarget) {
        pendingPhotoTarget = target
        profilePhotoLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    // Backup & restore (PRIORITAS v0.1.0 — format sama dengan Muse Multi:
    // JSON {"app":"muse-multi","backupVersion":1,"prefs":{...}}, jadi
    // backup Muse Multi bisa dipulihkan di NFD dan sebaliknya).
    private val backupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            // v0.4.5: di IO thread — backup besar (sesi WebView)
            // dulu membekukan/membunuh app di main thread.
            lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) { BackupManager.exportTo(this@MainActivity, uri) }
                Toast.makeText(
                    this@MainActivity,
                    if (ok) "Backup tersimpan" else "Backup gagal",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private val restoreLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) { BackupManager.importFrom(this@MainActivity, uri) }
                Toast.makeText(
                    this@MainActivity,
                    if (ok) "Restore selesai — memuat ulang data…" else "Restore gagal",
                    Toast.LENGTH_LONG
                ).show()
                if (ok) {
                    val intent = packageManager.getLaunchIntentForPackage(packageName)
                    intent?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    startActivity(intent)
                    Runtime.getRuntime().exit(0)
                }
            }
        }
    }

    /** Muat ulang semua state dari SharedPreferences setelah restore,
     *  supaya akun/grup/pesan/agen/Lab Kaca langsung tampil tanpa
     *  restart app (pola lama Muse Multi memakai recreate()). */
    private fun reloadAllAfterRestore() {
        lifecycleScope.launch(Dispatchers.IO) {
            val loadedAccounts = runCatching { accountRepository.loadAccounts() }.getOrDefault(emptyList())
            val loadedGroups = runCatching { groupRepository.loadGroups() }.getOrDefault(emptyList())
            val loadedMessages = runCatching { groupRepository.loadMessages() }.getOrDefault(emptyList())
            val loadedDaily = runCatching { accountRepository.loadRecentDailyActivity() }.getOrDefault(emptyList())
            val loadedAgents = runCatching { AgentStore.load(this@MainActivity) }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                accounts = loadedAccounts
                groups = loadedGroups
                groupMessages = loadedMessages
                dailyActivity = loadedDaily
                agents = loadedAgents
                GlassLabState.load(this@MainActivity)
                ProxyManager.applySaved(this@MainActivity)
                BridgePollingService.startIfNeeded(this@MainActivity)
                refreshTelemetry(probeNetwork = false, checkCookies = true)
            }
        }
    }

    private fun createGroup(name: String, memberIds: List<String>) {
        val group = LocalGroup(
            id = groupRepository.newGroupId(),
            name = name.trim(),
            memberIds = memberIds,
            createdAtEpochMs = System.currentTimeMillis()
        )
        groups = groups + group
        groupRepository.saveGroups(groups)
        // v1.9.36: gelembung info "Grup dibuat • Anggota: ..." +
        // penjelasan rotasi dihapus (Yagi: "Ini APUS") — tidak lagi
        // dibuat saat grup baru dibuat.
    }

    /** v1.9.197: tombol Bertiga di daftar Grup — buat/buka grup SKY
     *  khusus Bos + NFD + Blackxda (room "bertiga"). */
    private fun createBertigaGroup() {
        val existing = groups.firstOrNull {
            it.privateAccountId == null && it.name.equals("Bertiga", ignoreCase = true)
        }
        val group = if (existing != null) {
            if (existing.transportMode != "realtime") {
                val updated = existing.copy(transportMode = "realtime")
                groups = groups.map { if (it.id == existing.id) updated else it }
                groupRepository.saveGroups(groups)
                updated
            } else existing
        } else {
            val wanted = setOf("nfd", "nofoundaction", "blackxda")
            val memberIds = accounts.filter { account ->
                listOf(account.label, account.detectedName.orEmpty()).any {
                    it.trim().lowercase() in wanted
                }
            }.map { it.id }
            LocalGroup(
                id = groupRepository.newGroupId(),
                name = "Bertiga",
                memberIds = memberIds,
                createdAtEpochMs = System.currentTimeMillis(),
                transportMode = "realtime"
            ).also {
                groups = groups + it
                groupRepository.saveGroups(groups)
            }
        }
        GroupChatNavigation.pendingOpenGroupId = group.id
        selectedTab = NfdTab.GRUP
        BridgePollingService.startIfNeeded(this)
    }

    private fun toggleGroupPin(group: LocalGroup) {
        groups = groups.map {
            if (it.id == group.id) it.copy(pinned = !it.pinned) else it
        }
        groupRepository.saveGroups(groups)
    }

    private fun updateGroup(group: LocalGroup, name: String, memberIds: List<String>) {
        val trimmed = name.trim()
        if (trimmed.isBlank() || memberIds.isEmpty()) return
        groups = groups.map {
            if (it.id == group.id) it.copy(name = trimmed, memberIds = memberIds) else it
        }
        groupRepository.saveGroups(groups)
        // v1.9.36: gelembung info "Grup diubah • Nama: ... • Anggota: ..."
        // dihapus (Yagi: "Ini APUS") — tidak lagi dibuat saat grup diedit.
    }

    private fun deleteGroup(group: LocalGroup) {
        if (autoRunningGroupId == group.id || relayRunningGroupId == group.id) {
            AutoRelayService.requestStop(this)
            autoRunningGroupId = null
            relayRunningGroupId = null
        }
        groups = groups.filterNot { it.id == group.id }
        groupRepository.saveGroups(groups)
        groupMessages = groupMessages.filterNot { it.groupId == group.id }
        groupRepository.saveMessages(groupMessages)
        BridgePollingService.startIfNeeded(this)
    }

    private fun sendGroupMessage(
        group: LocalGroup,
        text: String,
        attachments: List<GroupAttachment> = emptyList(),
        replyTo: LocalGroupMessage? = null
    ) {
        val clean = text.trim()
        if (clean.isBlank() && attachments.isEmpty()) return
        appendGroupMessage(
            group, "Kamu", clean, attachments = attachments,
            replyToLabel = replyTo?.senderLabel, replyToText = replyTo?.let { BridgeQuote.displayText(it.text) }
        )
        pendingGroupAttachments = emptyList()
        // v1.9.173: ruang pribadi anggota Bridge (tanpa akun lokal) —
        // balasan Bos dikirim lewat Bridge dengan marker pribadi.
        // v0.1.8: kutipan (Balas) JANGAN dibuang di jalur ini — dulu
        // encode dikirim tanpa replyTo, jadi balasan ke pesan anggota
        // di ruang pribadi kehilangan kutipannya.
        if (group.privateAccountId?.startsWith("bridge:") == true) {
            val privateText = replyTo?.let {
                BridgeQuote.encode(it.senderLabel, BridgeQuote.displayText(it.text), clean)
            } ?: clean
            sendBridgeMessage(group, PrivateBridge.encode(group.name, privateText), attachments)
            return
        }
        // v0.4.18 (Bos 15:52-15:53 "Lu liat jalur kirim"): chat
        // pribadi akun lokal (privateAccountId terisi, bukan ruang
        // Bridge) TIDAK BOLEH masuk cabang Bridge/Cloudflare walau
        // transportMode-nya sempat terpilih begitu di panel —
        // pesan akan terkirim ke room realtime bernama akun dan
        // tidak pernah sampai chat utama akun tujuan. Chat pribadi
        // selalu lanjut ke relay WebView di bawah.
        if (group.privateAccountId == null && group.transportMode == "bridge") {
            val bridgeText = replyTo?.let {
                BridgeQuote.encode(it.senderLabel, BridgeQuote.displayText(it.text), clean)
            } ?: clean
            sendBridgeMessage(group, bridgeText, attachments)
            return
        }
        // v1.9.182: backend realtime punya Bos — marker quote sama,
        // kirim POST /rest/v1/messages, terima via WebSocket service.
        if (group.privateAccountId == null && group.transportMode == "realtime") {
            val realtimeText = replyTo?.let {
                BridgeQuote.encode(it.senderLabel, BridgeQuote.displayText(it.text), clean)
            } ?: clean
            sendRealtimeMessage(group, realtimeText, attachments)
            return
        }
        // v0.2.6 (Bos: "@all buat tag semua anggota"): @all di
        // mode relay/WebView memaksa rotasi jalan walau saklar
        // relay mati — semua anggota merespons, bukan cuma teks.
        // Mode Bridge/SKY: teks @all terkirim apa adanya, anggota
        // ruangan mengenalinya sebagai tag semua (notifikasi
        // mention @all sudah ada di MuseNotificationHelper).
        val mentionsAll = Regex("(?i)(?<![A-Za-z0-9_.-])@all(?![A-Za-z0-9_.-])")
            .containsMatchIn(clean)
        if (group.relayEnabled || group.privateAccountId != null || mentionsAll) {
            val quotePrefix = replyTo?.let {
                "[membalas ${it.senderLabel}: ${BridgeQuote.displayText(it.text).take(200)}] "
            } ?: ""
            val triggerText = if (attachments.isNotEmpty()) {
                (if (clean.isEmpty()) "" else "$clean\n") +
                    attachments.joinToString("\n") { "[lampiran: ${it.name}]" }
            } else clean
            clearStaleRelayState()
            val trigger = quotePrefix + triggerText
            if (group.privateAccountId != null &&
                (relayRunningGroupId != null || autoRunningGroupId != null ||
                    RelayRunStore.load(this) != null ||
                    RelayRunStore.loadQueue(this).isNotEmpty())
            ) {
                // v0.4.18: antre PERSISTEN (bukan RAM Activity) — service
                // melanjutkan berurutan sampai habis walau Activity mati.
                val queued = RelayRunStore.enqueue(
                    this,
                    RelayRun(
                        groupId = group.id,
                        groupName = group.name,
                        mode = RelayRun.MODE_RELAY,
                        qaMode = group.qaMode,
                        triggerText = trigger,
                        triggerAttachmentUris = attachments.map { it.uri.toString() },
                        rounds = group.relayRounds.coerceIn(1, 100),
                        maxTurns = group.autoMaxTurns.coerceIn(1, 100),
                        delaySec = group.autoDelaySec.coerceIn(0, 120),
                        currentRound = 1,
                        memberIndex = 0,
                        transcript = emptyList(),
                        seenCount = emptyMap(),
                        turnsUsed = 0,
                        startMessageSent = false,
                        startedAt = System.currentTimeMillis()
                    )
                )
                RelayLog.add(
                    "ROTASI",
                    if (queued) "chat pribadi \"${group.name}\": pesan diantre persisten"
                    else "chat pribadi \"${group.name}\": pesan sama sudah terantre — tidak didobel"
                )
                AutoRelayService.processQueue(this)
            } else {
                startRelay(group, trigger, attachments.map { it.uri })
            }
        }
    }

    private fun editGroupMessage(group: LocalGroup, message: LocalGroupMessage, text: String) {
        if (message.senderId != "user") return
        val clean = text.trim()
        if (clean.isBlank() && message.attachmentUri == null) return
        groupMessages = groupMessages.map {
            if (it.id == message.id && it.groupId == group.id) it.copy(text = clean) else it
        }
        groupRepository.saveMessages(groupMessages)
        saveTranscriptFile(group)
    }

    private fun deleteGroupMessage(group: LocalGroup, message: LocalGroupMessage) {
        if (message.senderId != "user") return
        groupMessages = groupMessages.filterNot { it.id == message.id && it.groupId == group.id }
        groupRepository.saveMessages(groupMessages)
        saveTranscriptFile(group)
    }

    private fun setTransportMode(group: LocalGroup, mode: String) {
        // v0.4.18: chat pribadi akun lokal jalurnya terkunci
        // WebView/relay — pilihan Bridge/Cloudflare di panel tidak
        // boleh menjebak pesan ke room realtime (lihat sendGroupMessage).
        if (group.privateAccountId != null &&
            !group.privateAccountId.startsWith("bridge:")
        ) {
            if (group.transportMode != "webview") {
                val updated = groups.map { item ->
                    if (item.id == group.id) item.copy(transportMode = "webview") else item
                }
                groups = updated
                groupRepository.saveGroups(updated)
            }
            return
        }
        val cleanMode = when (mode) {
            "bridge" -> "bridge"
            "realtime" -> "realtime"
            else -> "webview"
        }
        val updated = groups.map { item ->
            if (item.id == group.id) item.copy(transportMode = cleanMode) else item
        }
        groups = updated
        groupRepository.saveGroups(updated)
        RelayLog.add("BRIDGE", "mode grup \"${group.name}\" = $cleanMode")
        BridgePollingService.startIfNeeded(this)
        if (cleanMode == "bridge") {
            val fresh = updated.firstOrNull { it.id == group.id } ?: return
            lifecycleScope.launch { syncBridgeGroup(fresh, null, reportError = true) }
        }
    }

    /**
     * v0.1.8: kirim marker fitur tim (pin/polling/vote) ke semua jalur
     * yang dipakai grup — Bridge (bila diatur, via TeamStore) + realtime
     * bila mode SKY (marker realtime DIIMPOR service sebagai marker,
     * bukan chat). Sebelumnya pin hanya lewat Bridge, jadi grup SKY
     * tidak pernah menerima pin Bos.
     */
    private fun sendTeamMarker(group: LocalGroup, markerText: String?) {
        if (markerText.isNullOrBlank()) return
        TeamStore.sendMarker(this, markerText)
        val fresh = groups.firstOrNull { it.id == group.id } ?: group
        val bridgeSettings = BridgeSettingsStore.load(this)
        val realtimeReady = bridgeSettings.isConfigured ||
            (RealtimeBackend.cloudflare(this) != null &&
                bridgeSettings.memberName.isNotBlank())
        if (fresh.transportMode == "realtime" && realtimeReady) {
            sendRealtimeMessage(fresh, markerText)
        }
    }

    private fun sendBridgeMessage(
        group: LocalGroup,
        text: String,
        attachments: List<GroupAttachment> = emptyList()
    ) {
        lifecycleScope.launch {
            syncBridgeGroup(group, text, reportError = true, attachments = attachments)
        }
    }

    /**
     * v1.9.182: kirim ke backend realtime. Lampiran tetap diunggah ke
     * bucket bridge-files yang sama, URL-nya disimpan di kolom
     * attachment jsonb (bukan marker teks). Pesan sendiri sudah tampil
     * lokal; barisnya yang kembali lewat WebSocket dilewati service
     * karena sender = nama anggota Bos.
     */
    private fun sendRealtimeMessage(
        group: LocalGroup,
        text: String,
        attachments: List<GroupAttachment> = emptyList(),
        fromOutbox: Boolean = false,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        val settings = BridgeSettingsStore.load(this)
        // v0.3.13: backend Cloudflare dipilih di Pengaturan cukup
        // URL Worker + nama anggota, Supabase tidak wajib lengkap.
        val cf = RealtimeBackend.cloudflare(this)
        if (cf != null) {
            if (settings.memberName.isBlank()) {
                if (fromOutbox) { onResult?.invoke(false); return }
                appendGroupMessage(
                    group, "Sistem",
                    "Cloudflare belum lengkap. Isi nama anggota di Pengaturan > Server Muse Talk > Supabase, dan URL Worker + token di tab Cloudflare."
                )
                return
            }
        } else if (!settings.isConfigured) {
            if (fromOutbox) { onResult?.invoke(false); return }
            appendGroupMessage(
                group, "Sistem",
                "Cloudflare belum diatur. Isi Supabase URL, kunci anon, nama anggota, dan token di Pengaturan global."
            )
            return
        }
        lifecycleScope.launch {
            runCatching {
                val markerRegex = Regex(
                    """\[lampiran-storage: ([^|\]]+)\|([^|\]]+)\|(\d+)\|(https?://[^\]]+)\]"""
                )
                val uploaded = attachments.map { attachment ->
                    val marker = MuseTalkBridgeClient.uploadAttachment(
                        this@MainActivity, settings, attachment
                    )
                    val match = markerRegex.find(marker)
                        ?: error("Upload lampiran gagal dibaca")
                    JSONObject()
                        .put("name", match.groupValues[1])
                        .put("mime", match.groupValues[2])
                        .put("size", match.groupValues[3].toLongOrNull() ?: 0L)
                        .put("url", match.groupValues[4])
                }
                val attachmentJson = if (uploaded.isEmpty()) {
                    null
                } else {
                    JSONObject().put(
                        "attachments",
                        JSONArray().apply { uploaded.forEach { put(it) } }
                    )
                }
                if (cf != null) {
                    CloudflareRelayClient.post(
                        cf, settings.memberName, text, attachmentJson,
                        MuseRealtimeClient.roomForGroup(group.name)
                    )
                } else {
                    MuseRealtimeClient.post(
                        settings, text, attachmentJson,
                        MuseRealtimeClient.roomForGroup(group.name)
                    )
                }
            }.onSuccess {
                RelayLog.add(
                    "REALTIME",
                    "pesan terkirim ke backend " +
                        if (cf != null) "cloudflare" else "supabase"
                )
                BridgePollingService.startIfNeeded(this@MainActivity)
                onResult?.invoke(true)
            }.onFailure { error ->
                RelayLog.add(
                    "REALTIME",
                    "gagal: ${error.message ?: error.javaClass.simpleName}"
                )
                // v0.4.67: gagal kirim diantre persisten + retry
                // otomatis diam-diam, tanpa pesan Sistem di UI.
                if (!fromOutbox) {
                    OutboxStore.enqueue(
                        this@MainActivity, "realtime", group.id, group.name,
                        text, attachments
                    )
                    startOutboxRetry()
                }
                onResult?.invoke(false)
            }
        }
    }

    private suspend fun syncBridgeGroup(
        group: LocalGroup,
        outgoingText: String?,
        reportError: Boolean,
        attachments: List<GroupAttachment> = emptyList(),
        fromOutbox: Boolean = false
    ): Boolean {
        val settings = BridgeSettingsStore.load(this)
        if (!settings.isConfigured) {
            if (reportError) {
                appendGroupMessage(
                    group, "Sistem",
                    "Bridge belum diatur. Isi Supabase URL, kunci anon, nama anggota, dan token di Pengaturan global."
                )
            }
            return false
        }
        return BridgeSyncLock.mutex.withLock {
            val cursorBefore = BridgeSettingsStore.cursor(this, group.id)
            runCatching {
                // v1.9.178: unggah semua lampiran, marker semuanya dalam
                // satu pesan Bridge (album).
                val markers = attachments.map {
                    MuseTalkBridgeClient.uploadAttachment(this, settings, it)
                }
                val combinedText = (listOfNotNull(
                    outgoingText?.takeIf { it.isNotBlank() }
                ) + markers).joinToString("\n").takeIf { it.isNotBlank() }
                MuseTalkBridgeClient.sync(
                    settings = settings,
                    cursor = cursorBefore,
                    outgoingText = combinedText
                )
            }.fold(onSuccess = { result ->
                // v1.9.127: marker fitur tim diimpor ke data lokal,
                // tidak ditampilkan sebagai chat. v1.9.139: impor di
                // IO, bukan main thread.
                val nonTeamMessages = withContext(Dispatchers.IO) {
                    result.messages.mapNotNull { message ->
                        if (TeamStore.hasTextVoteMarker(message.text)) {
                            runCatching { TeamStore.importMarker(this@MainActivity, message.text, message.from) }
                            val stripped = TeamStore.stripTextVoteMarker(message.text)
                            if (stripped.isBlank()) null else message.copy(text = stripped)
                        } else if (TeamStore.isTeamMarker(message.text) &&
                            runCatching { TeamStore.importMarker(this@MainActivity, message.text, message.from) }.getOrDefault(true)
                        ) null else message
                    }
                }
                // v1.9.173: marker [pribadi:bos] ke ruang Chat pribadi
                // pengirim; ruang pribadi tidak mengimpor obrolan ruangan.
                val privateIncoming = nonTeamMessages.mapNotNull { message ->
                    PrivateBridge.toLocalMessage(
                        this@MainActivity, message, settings.memberName
                    )
                }
                if (privateIncoming.isNotEmpty()) {
                    val loadedGroups = groupRepository.loadGroups()
                    if (loadedGroups != groups) {
                        val localOnlyGroups = groups.filter { local ->
                            loadedGroups.none { it.id == local.id }
                        }
                        groups = loadedGroups + localOnlyGroups
                    }
                    privateIncoming
                        .groupBy { it.first }
                        .forEach { (privateGroup, pairs) ->
                            val freshPrivate = pairs.map { it.second }.filter { local ->
                                groupMessages.none { it.id == local.id }
                            }
                            if (freshPrivate.isNotEmpty()) {
                                appendBridgeMessages(privateGroup, freshPrivate)
                                if (cursorBefore != 0L &&
                                    !(GroupChatNavigation.appInForeground &&
                                        GroupChatNavigation.openGroupId == privateGroup.id)
                                ) {
                                    MuseNotificationHelper.showBridgeMessages(
                                        context = applicationContext,
                                        groupId = privateGroup.id,
                                        groupName = privateGroup.name,
                                        messages = freshPrivate.map {
                                            it.senderLabel to it.text
                                        }
                                    )
                                }
                            }
                        }
                }
                withContext(Dispatchers.IO) {
                    result.profileMarkers.forEach { message ->
                        ProfilePhotoStore.applyMarker(
                            this@MainActivity, message.from, message.text,
                            message.id
                        )
                        ProfilePhotoStore.applyNameMarker(
                            this@MainActivity, message.from, message.text,
                            message.id
                        )
                    }
                }
                // v1.9.174: segarkan avatar di memori setelah marker foto.
                val reloadedAccounts = withContext(Dispatchers.IO) { accountRepository.loadAccounts() }
                if (reloadedAccounts.map { Triple(it.id, it.avatarUri, it.label) } !=
                    accounts.map { Triple(it.id, it.avatarUri, it.label) }
                ) {
                    accounts = accounts.map { current ->
                        reloadedAccounts.firstOrNull { it.id == current.id }
                            ?.let {
                                current.copy(
                                    avatarUri = it.avatarUri, label = it.label)
                            } ?: current
                    }
                }
                val visibleMessages = if (group.privateAccountId != null) {
                    emptyList()
                } else {
                    nonTeamMessages.filter {
                        PrivateBridge.parseToBos(it.text) == null &&
                            ProfilePhotoStore.parseMarkerUrl(it.text) == null &&
                            ProfilePhotoStore.parseNameMarker(it.text) == null
                    }
                }
                // v1.9.138: satu batch = satu update state + satu simpan,
                // bukan per pesan (serialize semua pesan + transkrip tiap balasan).
                val localBridgeMessages = visibleMessages.map { message ->
                    val quote = BridgeQuote.parse(message.text)
                    LocalGroupMessage(
                        id = groupRepository.newMessageId(),
                        groupId = group.id,
                        senderLabel = message.from,
                        text = quote?.text ?: message.text,
                        epochMs = System.currentTimeMillis(),
                        senderId = "bridge:${message.from}",
                        attachmentUri = message.attachmentUri,
                        attachmentName = message.attachmentName,
                        attachmentMime = message.attachmentMime,
                        attachmentSize = message.attachmentSize,
                        attachments = message.attachments,
                        replyToLabel = quote?.label,
                        replyToText = quote?.quotedText
                    )
                }
                appendBridgeMessages(group, localBridgeMessages)
                if (cursorBefore != 0L) {
                    localBridgeMessages.filter {
                        MuseNotificationHelper.mentionsBos(it.text)
                    }.forEach { local ->
                        MuseNotificationHelper.showMention(
                            context = applicationContext,
                            groupId = group.id,
                            groupName = group.name,
                            sender = local.senderLabel,
                            text = local.text,
                            localMessageId = local.id
                        )
                    }
                }
                if (
                    cursorBefore != 0L && visibleMessages.isNotEmpty() &&
                    !(GroupChatNavigation.appInForeground &&
                        GroupChatNavigation.openGroupId == group.id)
                ) {
                    MuseNotificationHelper.showBridgeMessages(
                        context = applicationContext,
                        groupId = group.id,
                        groupName = group.name,
                        messages = visibleMessages.map { it.from to it.text }
                    )
                }
                BridgeSettingsStore.saveCursor(this, group.id, result.cursor)
                if (!outgoingText.isNullOrBlank()) {
                    RelayLog.add("BRIDGE", "pesan terkirim ke ruang Muse Talk Bridge")
                }
                true
            }, onFailure = { error ->
                RelayLog.add("BRIDGE", "gagal: ${error.message ?: error.javaClass.simpleName}")
                // v0.4.67: pesan keluar gagal diantre persisten +
                // retry diam-diam, tanpa pesan Sistem di UI.
                if (!outgoingText.isNullOrBlank() && !fromOutbox) {
                    OutboxStore.enqueue(
                        this@MainActivity, "bridge", group.id, group.name,
                        outgoingText, attachments
                    )
                    startOutboxRetry()
                } else if (reportError && outgoingText.isNullOrBlank()) {
                    appendGroupMessage(
                        group, "Sistem",
                        "Bridge gagal: ${error.message ?: "tidak diketahui"}"
                    )
                }
                false
            })
        }
    }

    private fun appendGroupMessage(
        group: LocalGroup,
        senderLabel: String,
        text: String,
        senderId: String = when (senderLabel) {
            "Kamu" -> "user"
            "Sistem" -> "system"
            else -> "user"
        },
        attachments: List<GroupAttachment> = emptyList(),
        replyToLabel: String? = null,
        replyToText: String? = null
    ) {
        // v1.9.82: saat ada lari service, service juga menulis pesan —
        // muat ulang dulu supaya pesan service tidak tertimpa simpanan lokal
        // yang kedaluwarsa.
        // v0.4.14 (Bos): merge, jangan ganti total — pesan lokal yang
        // belum tersimpan (persist debounce 600ms, mis. Broadcast ke
        // banyak chat pribadi berurutan) hilang kalau diganti dari disk.
        // Sama seperti appendBridgeMessages.
        if (relayRunningGroupId != null || autoRunningGroupId != null) {
            val loaded = groupRepository.loadMessages()
            val loadedIds = loaded.mapTo(HashSet()) { it.id }
            groupMessages = loaded + groupMessages.filter { it.id !in loadedIds }
        }
        if (text.isBlank() && attachments.isEmpty()) return
        val message = LocalGroupMessage(
            id = groupRepository.newMessageId(),
            groupId = group.id,
            senderLabel = senderLabel,
            text = text,
            epochMs = System.currentTimeMillis(),
            senderId = senderId,
            attachmentUri = attachments.firstOrNull()?.uri?.toString(),
            attachmentName = attachments.firstOrNull()?.name,
            attachmentMime = attachments.firstOrNull()?.mime,
            attachmentSize = attachments.firstOrNull()?.size ?: 0L,
            attachments = attachments.map {
                MessageAttachment(it.uri.toString(), it.name, it.mime, it.size)
            },
            replyToLabel = replyToLabel,
            replyToText = replyToText
        )
        groupMessages = groupMessages + message
        if (text.contains("skill-count", ignoreCase = true)) {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { TeamStore.importEmbeddedSkillCounts(this@MainActivity, text) }
            }
        }
        schedulePersistMessages(group)
    }

    private fun appendBridgeMessages(group: LocalGroup, incoming: List<LocalGroupMessage>) {
        if (incoming.isEmpty()) return
        if (relayRunningGroupId != null || autoRunningGroupId != null) {
            val loaded = groupRepository.loadMessages()
            val loadedIds = loaded.mapTo(HashSet()) { it.id }
            groupMessages = loaded + groupMessages.filter { it.id !in loadedIds }
        }
        groupMessages = groupMessages + incoming
        val skillTexts = incoming.map { it.text }
            .filter { it.contains("skill-count", ignoreCase = true) }
        if (skillTexts.isNotEmpty()) {
            lifecycleScope.launch(Dispatchers.IO) {
                skillTexts.forEach { text ->
                    runCatching { TeamStore.importEmbeddedSkillCounts(this@MainActivity, text) }
                }
            }
        }
        schedulePersistMessages(group)
    }

    // v1.9.138: simpan pesan + transkrip didebounce 600ms di IO.
    // Sebelumnya tiap balasan masuk men-serialize SEMUA pesan dan
    // menulis ulang transkrip penuh di main thread -> lag.
    private var persistMessagesJob: Job? = null
    private fun schedulePersistMessages(group: LocalGroup) {
        persistMessagesJob?.cancel()
        persistMessagesJob = lifecycleScope.launch {
            delay(600L)
            val snapshot = groupMessages
            val accountsSnapshot = accounts
            withContext(Dispatchers.IO) {
                groupRepository.saveMessages(snapshot)
                GroupTranscript.saveTranscriptFile(
                    this@MainActivity, group, snapshot, accountsSnapshot
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // log.txt: transkrip percakapan grup yang selalu terbarui otomatis.
    // ------------------------------------------------------------------

    private fun buildTranscript(group: LocalGroup): String {
        return GroupTranscript.buildTranscript(group, groupMessages, accounts)
    }

    private fun saveTranscriptFile(group: LocalGroup) {
        GroupTranscript.saveTranscriptFile(this, group, groupMessages, accounts)
    }

    private fun transcriptFileName(group: LocalGroup): String {
        val safe = group.name.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "grup" }
        return "log-$safe.txt"
    }

    private fun saveTextToDownloads(fileName: String, text: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                ) ?: error("URI unduhan null")
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(text.toByteArray())
                } ?: error("stream unduhan null")
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                )
                File(dir, fileName).writeText(text)
            }
            true
        }.getOrDefault(false)
    }

    private fun shareText(subject: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, subject))
    }

    private fun downloadGroupTranscript(group: LocalGroup) {
        val fileName = transcriptFileName(group)
        val ok = saveTextToDownloads(fileName, buildTranscript(group))
        Toast.makeText(
            this,
            if (ok) "Log tersimpan: Unduhan/$fileName" else "Gagal menyimpan log",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun downloadTechLog() {
        val fileName = "log-teknis-rotasi.txt"
        val text = RelayLog.fullText().ifBlank { "(log rotasi masih kosong)" }
        val ok = saveTextToDownloads(fileName, text)
        Toast.makeText(
            this,
            if (ok) "Log rotasi tersimpan: Unduhan/$fileName" else "Gagal menyimpan log rotasi",
            Toast.LENGTH_LONG
        ).show()
    }

    // ------------------------------------------------------------------
    // Lampiran grup: pilih, salin ke penyimpanan aplikasi, dan buka.
    // ------------------------------------------------------------------

    private fun queryAttachmentInfo(uri: Uri): Triple<String, String?, Long> {
        var name: String? = null
        var size = 0L
        runCatching {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIdx >= 0) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        val fallback = uri.lastPathSegment?.substringAfterLast('/') ?: "lampiran"
        return Triple(
            name?.ifBlank { fallback } ?: fallback,
            contentResolver.getType(uri),
            size
        )
    }

    private fun copyAttachmentToStorage(sourceUri: Uri, displayName: String): File? {
        return runCatching {
            val dir = File(filesDir, "group_attachments").apply { mkdirs() }
            val safe = displayName.replace(Regex("[^a-zA-Z0-9._-]+"), "_").take(100)
            val dest = File(dir, UUID.randomUUID().toString().take(8) + "_$safe")
            contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    var copied = 0L
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        copied += read
                        if (copied > MAX_ATTACHMENT_BYTES) {
                            dest.delete()
                            return@runCatching null
                        }
                        output.write(buffer, 0, read)
                    }
                }
            } ?: return@runCatching null
            dest
        }.getOrNull()
    }

    private fun handlePickedAttachment(sourceUri: Uri) =
        handlePickedAttachments(listOf(sourceUri))

    /** v1.9.178: salin semua pilihan ke penyimpanan app, tambahkan ke
     *  daftar pending (maks [MAX_PENDING_ATTACHMENTS] total). Yang gagal
     *  dibaca/terlalu besar dilaporkan, tidak hilang diam-diam. */
    private fun handlePickedAttachments(sourceUris: List<Uri>) {
        if (sourceUris.isEmpty()) return
        val room = MAX_PENDING_ATTACHMENTS - pendingGroupAttachments.size
        if (room <= 0) {
            Toast.makeText(
                this,
                "Maksimal $MAX_PENDING_ATTACHMENTS lampiran sekali kirim.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val picked = mutableListOf<GroupAttachment>()
        var failed = 0
        sourceUris.take(room).forEach { sourceUri ->
            val (name, mime, _) = queryAttachmentInfo(sourceUri)
            val copied = copyAttachmentToStorage(sourceUri, name)
            if (copied == null) {
                failed++
            } else {
                picked += GroupAttachment(
                    uri = FileProvider.getUriForFile(this, FILE_PROVIDER_AUTHORITY, copied),
                    name = name,
                    mime = mime,
                    size = copied.length()
                )
            }
        }
        addPendingAttachments(picked)
        val skipped = sourceUris.size - minOf(sourceUris.size, room)
        if (failed > 0 || skipped > 0) {
            Toast.makeText(
                this,
                buildString {
                    if (failed > 0) append("$failed lampiran gagal dibaca/terlalu besar (maks 50 MB). ")
                    if (skipped > 0) append("$skipped dilewati, maksimal $MAX_PENDING_ATTACHMENTS lampiran.")
                }.trim(),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun addPendingAttachments(newOnes: List<GroupAttachment>) {
        if (newOnes.isEmpty()) return
        val merged = (pendingGroupAttachments + newOnes)
            .distinctBy { it.uri.toString() }
        if (merged.size > MAX_PENDING_ATTACHMENTS) {
            Toast.makeText(
                this,
                "Maksimal $MAX_PENDING_ATTACHMENTS lampiran sekali kirim.",
                Toast.LENGTH_LONG
            ).show()
        }
        pendingGroupAttachments = merged.take(MAX_PENDING_ATTACHMENTS)
    }

    private fun launchCamera() {
        val dir = File(filesDir, "group_attachments").apply { mkdirs() }
        val file = File(dir, UUID.randomUUID().toString().take(8) + "_foto.jpg")
        pendingCameraFile = file
        val uri = FileProvider.getUriForFile(this, FILE_PROVIDER_AUTHORITY, file)
        takePictureLauncher.launch(uri)
    }

    private fun openAttachment(uriString: String) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, contentResolver.getType(uri) ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(intent) }.onFailure {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka file ini.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun registerAccountEventCallbacks(account: MuseAccount) {
        webViewManager.setAccountEventCallbacks(
            accountId = account.id,
            onIdentityDetected = { name ->
                updateAccountField(account.id) { it.copy(detectedName = name) }
            },
            onSessionStatus = { vmState, vmName, expired ->
                updateAccountField(account.id) {
                    it.copy(
                        vmState = vmState ?: it.vmState,
                        vmName = vmName ?: it.vmName,
                        sessionExpired = expired
                    )
                }
            },
            onIncomingMessage = { preview ->
                val isForegroundAccount = activeAccountId == account.id
                if (isForegroundAccount) {
                    updateAccountField(account.id) { it.copy(lastMessagePreview = preview.trim()) }
                } else {
                    updateAccountField(account.id) { it.copy(unreadCount = it.unreadCount + 1, lastMessagePreview = preview.trim()) }
                    val label = accounts.firstOrNull { it.id == account.id }?.label ?: account.label
                    MuseNotificationHelper.showIncomingMessage(this@MainActivity, account.id, label, preview)
                }
            },
            onApprovalsUpdated = { count ->
                updateAccountField(account.id) { it.copy(pendingApprovalsCount = count) }
            },
            onScheduledTasksUpdated = { tasks ->
                updateAccountField(account.id) { it.copy(scheduledTasks = tasks) }
            }
        )
    }

    // ------------------------------------------------------------------
    // Rotasi grup: pesan diteruskan bergiliran ke sesi muse.ai tiap akun.
    // ------------------------------------------------------------------

    private fun setGroupRelay(group: LocalGroup, enabledIn: Boolean, rounds: Int) {
        // v1.9.174: chat pribadi selalu meneruskan pesan (itu jalurnya
        // membalas) dan tanpa gelembung sistem "Rotasi dimatikan/aktif".
        val enabled = if (group.privateAccountId != null) true else enabledIn
        RelayLog.add("ROTASI", "mode ${if (enabled) "AKTIF" else "MATI"} untuk grup \"${group.name}\" • $rounds putaran")
        val updated = groups.map { item ->
            if (item.id == group.id) {
                item.copy(relayEnabled = enabled, relayRounds = rounds.coerceIn(1, 100))
            } else {
                item
            }
        }
        groups = updated
        groupRepository.saveGroups(updated)
        val fresh = updated.firstOrNull { it.id == group.id } ?: return
        if (group.privateAccountId == null) {
            if (enabled) {
                appendGroupMessage(fresh, "Sistem", "Rotasi aktif • ${fresh.relayRounds} putaran.")
            } else {
                appendGroupMessage(fresh, "Sistem", "Rotasi dimatikan.")
            }
        }
    }

    /** Mode Tanya Jawab per grup (v1.8.0): disimpan, tanpa gelembung sistem
     *  — statusnya terlihat di panel pengaturan grup. */
    private fun setGroupQaMode(group: LocalGroup, enabled: Boolean) {
        RelayLog.add("ROTASI", "mode TANYA JAWAB ${if (enabled) "AKTIF" else "MATI"} untuk grup \"${group.name}\"")
        val updated = groups.map { item ->
            if (item.id == group.id) item.copy(qaMode = enabled) else item
        }
        groups = updated
        groupRepository.saveGroups(updated)
    }

    private fun stopRelay() {
        // v1.9.179: berhenti juga membuang antrean pesan masal berikutnya.
        RelayRunStore.clearQueue(this)
        if (relayRunningGroupId != null) {
            relayStatusText = ""
            relayRunningGroupId = null
            relayStageAccountId = null
            RelayRunStore.clear(this)
            AutoRelayService.requestStop(this)
        }
    }

    /** v1.9.174: cermin status bisa basi bila service mati tanpa siaran
     *  selesai — pesan berikutnya lalu tidak pernah terkirim. Bila sudah
     *  >10 dtk dan tidak ada lari tersimpan, anggap tidak berjalan. */
    private fun clearStaleRelayState() {
        if (relayRunningGroupId != null &&
            System.currentTimeMillis() - relayStartedAtMs > 10_000L &&
            RelayRunStore.load(this) == null
        ) {
            relayRunningGroupId = null
            relayStatusText = ""
            relayStageAccountId = null
        }
    }

    private fun startRelay(group: LocalGroup, triggerText: String, triggerAttachmentUris: List<Uri> = emptyList()) {
        val members = group.memberIds.mapNotNull { id -> accounts.firstOrNull { it.id == id } }
        if (members.isEmpty() || (group.privateAccountId == null && members.size < 2)) {
            appendGroupMessage(group, "Sistem", "Rotasi butuh minimal 2 akun anggota di grup ini.")
            return
        }
        if (autoRunningGroupId != null) {
            appendGroupMessage(group, "Sistem", "Rotasi tidak bisa dimulai saat Mode Otomatis sedang berjalan.")
            return
        }
        clearStaleRelayState()
        if (relayRunningGroupId != null) return
        // v1.9.82: lari diserahkan ke service (loop tidak lagi di Activity).
        // Pesan "Rotasi dimulai" ditulis service supaya tetap muncul walau
        // Activity sudah mati.
        // v1.9.174: chat pribadi langsung jalan, tanpa dialog baterai
        // yang menahan kiriman pertama.
        val launch = {
            relayRunningGroupId = group.id
            relayStartedAtMs = System.currentTimeMillis()
            relayStatusText = if (group.privateAccountId != null) "Menunggu balasan…" else "Memulai rotasi…"
            AutoRelayService.startRun(this, group, RelayRun.MODE_RELAY, triggerText, triggerAttachmentUris)
        }
        if (group.privateAccountId != null) launch() else maybeRequestBatteryExemption(launch)
    }

    /**
     * Satu lari rotasi (relayRounds putaran): tiap anggota membalas bergiliran
     * lewat sesi muse.ai-nya. Dipakai rotasi manual maupun Mode Otomatis.
     * [onMemberTurn] dipanggil setiap satu giliran anggota selesai (untuk
     * menghitung cap Mode Otomatis); [statusTextFor] boleh mengganti teks
     * status tiap giliran (progres Mode Otomatis).
     */
    // ------------------------------------------------------------------
    // Mode Otomatis: akun anggota terus saling membalas sendiri di latar
    // belakang (untuk riset). Satu lari = satu rotasi penuh; antar lari
    // ada jeda; tiap giliran anggota yang selesai dihitung ke cap.
    // Berhenti bila: cap tercapai, tombol Berhenti, atau error (kuota/auth/
    // timeout). Loop berjalan di AutoRelayService (v1.9.82) — tahan
    // di-swipe dari recents, service restart dan lanjut dari posisi tersimpan.
    // ------------------------------------------------------------------

    private fun setAutoSettings(group: LocalGroup, maxTurns: Int, delaySec: Int) {
        val updated = groups.map { item ->
            if (item.id == group.id) {
                item.copy(
                    autoMaxTurns = maxTurns.coerceIn(1, 100),
                    autoDelaySec = delaySec.coerceIn(0, 120)
                )
            } else {
                item
            }
        }
        groups = updated
        groupRepository.saveGroups(updated)
    }

    /** Entri transkrip terbaru (tanpa pesan sistem) sebagai benih lari berikutnya. */
    private fun latestTranscriptEntries(group: LocalGroup, maxEntries: Int = 8): List<Pair<String, String>> {
        return groupMessages
            .filter { it.groupId == group.id && it.senderId != "system" && it.text.isNotBlank() }
            .takeLast(maxEntries)
            .map { it.senderLabel to it.text }
    }

    private fun startAutoMode(group: LocalGroup) {
        val members = group.memberIds.mapNotNull { id -> accounts.firstOrNull { it.id == id } }
        if (members.size < 2) {
            appendGroupMessage(group, "Sistem", "Mode Otomatis butuh minimal 2 akun anggota di grup ini.")
            return
        }
        if (autoRunningGroupId != null && RelayRunStore.load(this) == null) {
            autoRunningGroupId = null
        }
        if (relayRunningGroupId != null && RelayRunStore.load(this) == null) {
            relayRunningGroupId = null
        }
        if (autoRunningGroupId != null) return
        if (relayRunningGroupId != null) {
            appendGroupMessage(group, "Sistem", "Mode Otomatis tidak bisa dimulai saat rotasi sedang berjalan.")
            return
        }
        if (latestTranscriptEntries(group).isEmpty()) {
            appendGroupMessage(
                group, "Sistem",
                "Mode Otomatis butuh setidaknya satu pesan di grup dulu. " +
                    "Kirim pesan (atau jalankan rotasi sekali), lalu mulai Mode Otomatis."
            )
            return
        }
        // v1.9.82: lari diserahkan ke service (loop tidak lagi di Activity).
        maybeRequestBatteryExemption {
            autoRunningGroupId = group.id
            relayStatusText = "Memulai Mode Otomatis…"
            AutoRelayService.startRun(this, group, RelayRun.MODE_AUTO, "Lanjutkan diskusi.", emptyList())
        }
    }

    private fun stopAutoMode() {
        if (autoRunningGroupId != null) {
            relayStatusText = ""
            autoRunningGroupId = null
            relayStageAccountId = null
            RelayRunStore.clear(this)
            AutoRelayService.requestStop(this)
        }
    }

    /** v1.9.82: sebelum lari pertama tiap sesi aplikasi, tawarkan
     *  pengecualian optimasi baterai supaya service bisa restart setelah
     *  di-swipe. Tidak memblokir lari — "Nanti" tetap lanjut seperti biasa. */
    private fun maybeRequestBatteryExemption(onContinue: () -> Unit) {
        if (batteryPromptShownThisSession || BatteryOpt.isExempt(this)) {
            onContinue()
            return
        }
        batteryPromptShownThisSession = true
        AlertDialog.Builder(this)
            .setTitle("Izinkan berjalan di latar belakang")
            .setMessage("Biar rotasi tetap jalan setelah aplikasi di-swipe dari recents, izinkan Elixir mengabaikan optimasi baterai.")
            .setPositiveButton("Izinkan") { _, _ ->
                BatteryOpt.requestExemption(this)
                onContinue()
            }
            .setNegativeButton("Nanti") { _, _ -> onContinue() }
            .setOnCancelListener { onContinue() }
            .show()
    }

    /** Status izin untuk layar onboarding perizinan (v1.9.82). */
    private fun isNotificationGranted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun isCameraGranted(): Boolean =
        ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

    private fun mediaPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    private fun isMediaGranted(): Boolean =
        mediaPermissions().all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }

    private fun isPermissionsOnboarded(): Boolean =
        getSharedPreferences("nfd_prefs", Context.MODE_PRIVATE)
            .getBoolean("permissions_onboarded", false)

    private fun markPermissionsOnboarded() {
        getSharedPreferences("nfd_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("permissions_onboarded", true).apply()
    }

    /** Pemanasan sesi saat aplikasi dibuka (v1.6.7, v1.6.9).
     *  Rotasi memakai WebView yang sama dengan tab Akun (obtainRelayWebView
     *  mengambil dari cache hangat dulu), jadi kalau sesi sudah dimuat sejak
     *  aplikasi dibuka, giliran pertama tidak perlu menunggu WebView dibuat
     *  + halaman muse.ai dimuat dari nol.
     *  Berjalan di latar, satu akun per satu, hanya untuk akun yang punya
     *  cookie (sudah login). Urutan: anggota grup dulu, lalu akun lain yang
     *  login — sampai batas 10 WebView hangat (MAX_WARM_WEBVIEWS). */
    /** v0.4.67 (Bos: "Tambahin di tols"): saklar WebView di Tools.
     *  OFF: simpan pilihan, flush cookie, pause + destroy semua
     *  WebView (sesi tetap, RAM bebas). ON: simpan + panaskan lagi. */
    private var outboxRetryJob: Job? = null

    /** v0.4.67: retry antrean pesan gagal, diam-diam di latar,
     *  urutan tetap — kepala antrean dicoba ulang tiap 20 dtk
     *  sampai berhasil, baru lanjut berikutnya. Tanpa UI. */
    private fun startOutboxRetry() {
        if (outboxRetryJob?.isActive == true) return
        outboxRetryJob = lifecycleScope.launch {
            while (true) {
                val entry = OutboxStore.peek(this@MainActivity) ?: break
                if (groups.isEmpty()) {
                    delay(2_000L)
                    continue
                }
                val group = groups.firstOrNull { it.id == entry.groupId }
                if (group == null) {
                    OutboxStore.remove(this@MainActivity, entry.id)
                    continue
                }
                val ok = if (entry.kind == "bridge") {
                    syncBridgeGroup(
                        group, entry.text, reportError = false,
                        attachments = entry.attachments, fromOutbox = true
                    )
                } else {
                    suspendCancellableCoroutine { cont ->
                        sendRealtimeMessage(
                            group, entry.text, entry.attachments,
                            fromOutbox = true
                        ) { success ->
                            if (cont.isActive) cont.resume(success)
                        }
                    }
                }
                if (ok) {
                    OutboxStore.remove(this@MainActivity, entry.id)
                    RelayLog.add("OUTBOX", "pesan antre terkirim ke \"${group.name}\"")
                } else {
                    delay(20_000L)
                }
            }
        }
    }

    private fun setWebViewPower(on: Boolean) {
        WebViewPowerStore.setEnabled(this, on)
        if (on) {
            warmGroupSessions()
        } else {
            webViewManager.flushAllCookies()
            webViewManager.pauseAllWebViews()
            webViewManager.destroyAll()
            warmAccountIds = webViewManager.warmAccountIds
            refreshTelemetry(probeNetwork = false, checkCookies = true)
        }
    }

    private fun warmGroupSessions() {
        lifecycleScope.launch {
            // v1.9.206 (P2): pemanasan LAZY — jalan setelah frame pertama
            // (bukan bersaing dengan render awal), dan hanya 3 akun.
            // Sebelumnya sampai 10 WebView muse.ai penuh dibuat di launch
            // + tiap akun di-poll checkComposer 1 dtk sampai 30 dtk:
            // CPU/network/render latar bersaing dengan WebView foreground.
            // Kini: buat WebView-nya saja dan muat URL-nya; kesiapan
            // composer tidak lagi di-poll — giliran/wake-all mengeceknya
            // sendiri saat dibutuhkan.
            delay(1_500L)
            if (!WebViewPowerStore.isEnabled(this@MainActivity)) return@launch
            if (relayRunningGroupId != null || autoRunningGroupId != null) return@launch
            // v1.9.206 (P3): akun dimuat async di IO — tunggu sebentar
            // (maks 5 dtk) supaya pemanasan tidak jalan dengan daftar kosong.
            val waitStart = System.currentTimeMillis()
            while (accounts.isEmpty() && System.currentTimeMillis() - waitStart < 5_000L) {
                delay(250L)
            }
            val memberIds = groups.flatMap { it.memberIds }.distinct()
            val orderedIds = (memberIds + accounts.map { it.id }).distinct()
            val warmable = orderedIds.mapNotNull { id -> accounts.firstOrNull { it.id == id } }
                .filter { webViewManager.peekWebView(it.id) == null }
                .take(3)
            if (warmable.isEmpty()) return@launch
            RelayLog.add("ROTASI", "pemanasan sesi saat aplikasi dibuka: ${warmable.size} akun")
            val withCookies = webViewManager.accountsWithCookies(warmable.map { it.id })
            for (account in warmable) {
                // v1.7.0: pemanasan BERHENTI begitu rotasi/otomatis mulai —
                // membuat WebView baru mem-pause WebView lain (pauseOthers),
                // jadi pemanasan yang jalan berbarengan dengan giliran bisa
                // membekukan halaman giliran itu (log 09:54: eosxda tidak
                // pernah dapat composer sementara pemanasan denzxda jalan).
                if (relayRunningGroupId != null || autoRunningGroupId != null) {
                    RelayLog.add("ROTASI", "pemanasan dihentikan — rotasi/otomatis sedang berjalan")
                    return@launch
                }
                if (account.id !in withCookies) {
                    RelayLog.add("ROTASI", "lewati ${account.label} (belum login — tanpa cookie)")
                    continue
                }
                val webView = runCatching { obtainRelayWebView(account) }.getOrNull()
                if (webView == null) {
                    RelayLog.add("ROTASI", "pemanasan ${account.label} gagal")
                    continue
                }
                // v1.9.206: obtainRelayWebView/getOrCreateWebView TIDAK
                // memuat URL — pemanasan lama mem-poll composer 30 dtk
                // di halaman about:blank yang tidak pernah siap. Muat
                // di sini; kesiapan dicek giliran/wake-all saat dipakai.
                if (webView.url.isNullOrBlank() || webView.url == "about:blank") {
                    webView.loadUrl(account.targetUrl)
                }
                RelayLog.add("ROTASI", "sesi ${account.label} dipanaskan (memuat di latar)")
                delay(1_500L)
            }
        }
    }

    /** Wadah panggung rotasi permanen (v1.7.0) — diisi composable RelayStageHost. */
    private var relayStageContainer: FrameLayout? = null

    /** Menempelkan WebView giliran ke panggung permanen, bila belum menempel
     *  di mana pun (mis. baru dibuat, atau lepas saat layar sesi ditutup).
     *  WebView yang sedang tampil di layar sesi TIDAK dicuri — giliran tetap
     *  jalan di WebView yang terlihat itu. */
    private fun attachToRelayStage(webView: WebView) {
        val container = relayStageContainer ?: return
        if (webView.parent != null) return
        container.removeAllViews()
        container.addView(
            webView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        webView.resumeTimers()
        webView.onResume()
    }

    /** v1.9.45: buat halaman mengira dirinya terlihat — saat aplikasi
     *  diminimize, Chromium menandai halaman tersembunyi
     *  (document.hidden) dan muse.ai bisa menahan/menunda balasan.
     *  Dipanggil tiap giliran setelah halaman termuat (dan setelah muat
     *  ulang) supaya lari tetap jalan di latar belakang. */
    /** v1.9.19: "bangunkan hantu" v3 — ketuk di AREA PESAN (di atas composer),
     *  bukan di tengah WebView. v1.9.15 (ghost v2) masih memunculkan keyboard
     *  sekali (video 17:54, giliran Blackxda): bila sesi sedang di halaman
     *  beranda, composer "Kirim pesan" berada di tengah layar sehingga
     *  ketukan tengah mengenainya. v3 membaca kotak composer lewat JS lalu
     *  mengetuk 40dp di ATAS tepi atas composer (area pesan, tidak pernah
     *  composer); bila kotak tidak terbaca, jatuh ke seperempat atas layar.
     *  Tetap tanpa focus() dan dengan jaring pengaman sembunyikan keyboard
     *  700ms setelah ketuk. Mengembalikan cara bangunkan, untuk log teknis. */
    /**
     * Panggung rotasi permanen (v1.7.0). WebView giliran rotasi tinggal di
     * sini — di root Activity, di luar layar grup — supaya pindah tab, tutup
     * layar grup, atau buka tab lain tidak melepas WebView dari jendela.
     * Sebelum ini panggungnya ada di dalam GroupChatView: begitu layar grup
     * ditinggal, AndroidView-nya dibuang, WebView lepas dari jendela dan
     * halamannya membeku (log 09:32 & 09:54: composer tidak pernah muncul,
     * balasan tidak mengalir).
     * v1.9.4: panggung TERLIHAT sebagai jendela kecil saat rotasi berjalan —
     * sesi muse.ai hanya aktif kalau dibuka (terlihat) dan diklik. Saat tidak
     * ada lari, panggung kembali tersembunyi (alpha 0, di luar layar).
     * v1.9.5: jendela bisa digeser (seret bilah atas) dan dikecilkan/dibesarkan
     * (ketuk ⤢/⤡) — keluhan "nutupin". Satu AndroidView yang sama dipertahankan
     * di semua keadaan supaya WebView tidak pernah lepas.
     */
    @Composable
    /** Panggung rotasi — SELALU tersembunyi (v1.9.9). WebView giliran tetap
     *  terpasang di sini (satu FrameLayout, satu AndroidView, key tetap) agar
     *  sesi tetap hidup dan bisa dibangunkan lewat ketukan composer; jendelanya
     *  sendiri tidak pernah muncul di layar (Yagi: "tab ngga perlu muncul").
     *  Bangunkan manual lewat titik indikator di gir setelan. */
    private fun RelayStageHost(stageAccountId: String?, accounts: List<MuseAccount>) {
        val containerRef = remember { mutableStateOf<FrameLayout?>(null) }
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .alpha(0f)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(0, 0) { placeable.placeRelative(3000, 0) }
                    }
                    .fillMaxWidth()
            ) {
                key("relay-stage-view") {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().height(210.dp),
                        factory = { ctx -> FrameLayout(ctx).also { relayStageContainer = it; containerRef.value = it } }
                    )
                }
            }
        }
        LaunchedEffect(stageAccountId) {
            val id = stageAccountId ?: return@LaunchedEffect
            val account = accounts.firstOrNull { it.id == id } ?: return@LaunchedEffect
            if (containerRef.value == null) return@LaunchedEffect
            val webView = obtainRelayWebView(account)
            attachToRelayStage(webView)
            if (webView.url.isNullOrBlank() || webView.url == "about:blank") {
                webView.loadUrl(account.targetUrl)
            }
        }
    }

    /** v1.9.9: bangunkan semua anggota grup secara manual — dipicu dari titik
     *  indikator di gir setelan. Tiap akun: pastikan WebView-nya terpasang di
     *  panggung dan termuat, tunggu composer siap (maks 15 detik), lalu ketuk
     *  composer tepat sasaran (wakeRelayWebView) supaya sesi aktif. Panggung
     *  tetap tersembunyi; ketukan bekerja pada WebView yang terpasang.
     *  Ditolak bila rotasi / mode otomatis grup itu sedang jalan. */
    // v1.9.41: penjaga wake-all — ketukan titik indikator berulang
    // (log 21:29: 185 entri wake-all dalam 5 detik, ~17 lari tumpang
    // tindih) membuat keyboard terus muncul-tenggelam di layar grup:
    // tiap lari memanggil requestFocus() + ketuk hantu di WebView
    // tersembunyi, dan sembunyikan-keyboard 700ms tiap anggota tidak
    // pernah menetap karena lari lain mengetuk lagi. Selama satu
    // wake-all grup masih jalan, ketukan berikutnya diabaikan.
    private var wakeAllRunningGroupId: String? = null

    private fun wakeAllMembers(group: LocalGroup) {
        if (relayRunningGroupId == group.id || autoRunningGroupId == group.id) {
            Toast.makeText(this, "Rotasi sedang jalan — tunggu selesai dulu.", Toast.LENGTH_SHORT).show()
            return
        }
        if (wakeAllRunningGroupId == group.id) {
            RelayLog.add("wake-all", "masih jalan — ketukan diabaikan")
            return
        }
        wakeAllRunningGroupId = group.id
        lifecycleScope.launch {
            try {
            val members = accounts.filter { it.id in group.memberIds }
            if (members.isEmpty()) {
                Toast.makeText(this@MainActivity, "Grup ini belum punya anggota.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            // v1.9.37: toast "Membangunkan N akun…" dihapus (Yagi:
            // "Ini juga hapus") — proses bangun jalan diam-diam,
            // hasilnya tercatat di log rotasi.
            for (member in members) {
                try {
                    val webView = obtainRelayWebView(member)
                    withContext(Dispatchers.Main) {
                        attachToRelayStage(webView)
                        if (webView.url.isNullOrBlank() || webView.url == "about:blank") {
                            webView.loadUrl(member.targetUrl)
                        }
                    }
                    var ready = GroupRelay.checkComposer(webView) == "ready"
                    if (!ready) {
                        val start = System.currentTimeMillis()
                        while (System.currentTimeMillis() - start < 15_000L) {
                            if (GroupRelay.checkComposer(webView) == "ready") { ready = true; break }
                            delay(1_000L)
                        }
                    }
                    if (!ready) {
                        RelayLog.add("wake-all", "${member.label}: composer tidak siap — dilewati")
                        continue
                    }
                    val how = wakeRelayWebView(webView)
                    RelayLog.add("wake-all", "bangunkan sesi ${member.label} (ghost: $how)")
                } catch (e: Exception) {
                    RelayLog.add("wake-all", "${member.label}: gagal — ${e.message}")
                }
            }
            // v1.9.37: toast selesai "Selesai: X dari N akun
            // dibangunkan." juga dihapus — satu paket dengan toast
            // "Membangunkan…" di atas. Peringatan (rotasi sedang
            // jalan / grup belum punya anggota) tetap dipertahankan.
            } finally {
                wakeAllRunningGroupId = null
                // v1.9.41: pastikan keyboard turun setelah seluruh
                // lari wake-all selesai (bukan hanya tiap anggota).
                withContext(Dispatchers.Main) {
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.hideSoftInputFromWindow(window.decorView.windowToken, 0)
                }
            }
        }
    }

    private suspend fun obtainRelayWebView(account: MuseAccount): WebView {
        webViewManager.peekWebView(account.id)?.let { return it }
        return withContext(Dispatchers.Main) {
            registerAccountEventCallbacks(account)
            webViewManager.getOrCreateWebView(
                context = this@MainActivity,
                account = account,
                onProgressChanged = {},
                onUsageCaptured = { captured, isManual ->
                    handleUsageCaptured(account.id, captured, showToast = isManual)
                },
                onUsageSyncFailed = {},
                onRendererGone = { warmAccountIds = webViewManager.warmAccountIds },
                onShowFileChooser = ::launchFileChooser
            ).also { warmAccountIds = webViewManager.warmAccountIds }
        }
    }

    private fun returnToHome() {
        flushActiveSessionDuration()
        webViewManager.flushAllCookies()
        webViewManager.pauseAllWebViews()
        activeAccountId = null
        refreshTelemetry(probeNetwork = true, checkCookies = true)
    }

    private fun flushActiveSessionDuration() {
        val currentId = activeAccountId ?: return
        if (sessionStartElapsedMs <= 0L) return

        val elapsedSeconds = ((SystemClock.elapsedRealtime() - sessionStartElapsedMs) / 1000L)
            .coerceAtLeast(0L)
        sessionStartElapsedMs = 0L
        if (elapsedSeconds == 0L) return

        val updated = accounts.map { item ->
            if (item.id == currentId) {
                item.copy(totalSessionSeconds = item.totalSessionSeconds + elapsedSeconds)
            } else {
                item
            }
        }
        accounts = updated
        accountRepository.saveAccounts(updated)
    }

    private fun reorderAccounts(orderedFiltered: List<MuseAccount>) {
        // v1.9.42: susun ulang kartu profil — urutan baru dari layar
        // Akun (yang terfilter) digabung kembali ke daftar penuh:
        // akun yang tidak terfilter tetap di tempatnya.
        val filteredIds = orderedFiltered.map { it.id }.toSet()
        val iterator = orderedFiltered.iterator()
        val updated = accounts.map { if (it.id in filteredIds) iterator.next() else it }
        accounts = updated
        accountRepository.saveAccounts(updated)
    }

    private fun openAccount(account: MuseAccount) {
        ProxyManager.applyForAccount(this, account.id)
        if (activeAccountId != null && activeAccountId != account.id) {
            flushActiveSessionDuration()
        }

        val nowMs = System.currentTimeMillis()
        val updated = accounts.map { item ->
            if (item.id == account.id) {
                item.copy(
                    status = AccountStatus.ACTIVE,
                    lastOpenedText = accountRepository.formatOpenedTimestamp(),
                    openCount = item.openCount + 1,
                    lastOpenedEpochMs = nowMs,
                    unreadCount = 0
                )
            } else {
                item
            }
        }
        accounts = updated
        accountRepository.saveAccounts(updated)
        accountRepository.recordDailyOpen()
        dailyActivity = accountRepository.loadRecentDailyActivity()
        sessionStartElapsedMs = SystemClock.elapsedRealtime()
        activeAccountId = account.id
    }

    private fun createAndOpenAccount(label: String, accentId: String) {
        val nowMs = System.currentTimeMillis()
        val newAccount = MuseAccount(
            id = accountRepository.newProfileId(),
            label = label,
            status = AccountStatus.ACTIVE,
            accentId = accentId,
            lastOpenedText = accountRepository.formatOpenedTimestamp(),
            openCount = 1,
            lastOpenedEpochMs = nowMs
        )
        val updated = accounts + newAccount
        accounts = updated
        accountRepository.saveAccounts(updated)
        accountRepository.recordDailyOpen()
        dailyActivity = accountRepository.loadRecentDailyActivity()
        sessionStartElapsedMs = SystemClock.elapsedRealtime()
        activeAccountId = newAccount.id
    }

    private fun setAccountTitle(account: MuseAccount, title: String) {
        val gelar = title.trim()
        val updated = accounts.map { item ->
            if (item.id == account.id) item.copy(title = gelar) else item
        }
        accounts = updated
        accountRepository.saveAccounts(updated)
        // v0.4.37: gelar satu data — titel akun = gelar chip
        // grup, kunci kanonis yang sama.
        val prefs = getSharedPreferences("elixir_titles", MODE_PRIVATE)
        val editor = prefs.edit()
        MemberIdentity.variantKeys(account.label)
            .filter { it != MemberIdentity.canonicalKey(account.label) }
            .forEach { editor.remove(it) }
        prefs.all.keys.filter {
            MemberIdentity.samePerson(it, account.label) &&
                it != MemberIdentity.canonicalKey(account.label)
        }.forEach { editor.remove(it) }
        if (gelar.isBlank()) editor.remove(MemberIdentity.canonicalKey(account.label))
        else editor.putString(MemberIdentity.canonicalKey(account.label), gelar)
        editor.apply()
    }

    private fun renameAccount(account: MuseAccount, newLabel: String) {
        val updated = accounts.map { item ->
            if (item.id == account.id) item.copy(label = newLabel) else item
        }
        accounts = updated
        accountRepository.saveAccounts(updated)
        // v0.4.42 (Bos: "Kalo kontak gw ubah di situ seharusnya
        // berubah juga"): catat alias nama lama -> id akun,
        // supaya pesan lama/baru dari nama pengirim lama tetap
        // tampil nama kontak baru di chip/header/kutipan/
        // Mention/kartu akun/daftar ganti akun — satu kontak
        // satu data, ubah di satu tempat berubah di semua.
        val aliasPrefs = getSharedPreferences("elixir_member_aliases", MODE_PRIVATE)
        val aliasEditor = aliasPrefs.edit()
        aliasEditor.putString(MemberIdentity.canonicalKey(account.label), account.id)
        account.detectedName?.takeIf { it.isNotBlank() }?.let {
            aliasEditor.putString(MemberIdentity.canonicalKey(it), account.id)
        }
        aliasEditor.apply()
        // v0.4.37: nama diganti di akun/grup, foto + gelar +
        // label agen orang yang sama ikut pindah — tidak ada
        // salinan lama yang tertinggal beda.
        ProfilePhotoStore.migrate(this, account.label, newLabel)
        val prefs = getSharedPreferences("elixir_titles", MODE_PRIVATE)
        val gelar = prefs.all.entries.firstOrNull {
            it.value is String && MemberIdentity.samePerson(it.key, account.label)
        }?.value as? String
        if (gelar != null) {
            val editor = prefs.edit()
            prefs.all.keys.filter { MemberIdentity.samePerson(it, account.label) }
                .forEach { editor.remove(it) }
            editor.putString(MemberIdentity.canonicalKey(newLabel), gelar)
            editor.apply()
        }
        if (agents.any { MemberIdentity.samePerson(it.accountLabel, account.label) }) {
            agents = agents.map {
                if (MemberIdentity.samePerson(it.accountLabel, account.label))
                    it.copy(accountLabel = newLabel) else it
            }
            AgentStore.save(this, agents)
        }
    }

    private fun resetAccountSession(account: MuseAccount) {
        if (activeAccountId == account.id) {
            flushActiveSessionDuration()
            activeAccountId = null
        }
        webViewManager.resetOrDeleteProfile(account.id)
        warmAccountIds = webViewManager.warmAccountIds
        val updated = accounts.map { item ->
            if (item.id == account.id) {
                item.copy(
                    status = AccountStatus.NEW,
                    lastOpenedText = "Sesi direset",
                    usageQuota = null
                )
            } else {
                item
            }
        }
        accounts = updated
        accountRepository.saveAccounts(updated)
        refreshTelemetry(probeNetwork = false, checkCookies = true)
    }

    private fun handleUsageCaptured(
        accountId: String,
        captured: MuseUsageQuota,
        showToast: Boolean
    ) {
        val target = accounts.firstOrNull { it.id == accountId } ?: return
        val normalized = captured.copy(syncedAtText = accountRepository.formatSyncTimestamp())
        val previous = target.usageQuota
        val valuesChanged = previous == null ||
            previous.planName != normalized.planName ||
            previous.weeklyUsedPercent != normalized.weeklyUsedPercent ||
            previous.weeklyResetText != normalized.weeklyResetText ||
            previous.additionalUsedPercent != normalized.additionalUsedPercent ||
            previous.additionalLeftText != normalized.additionalLeftText ||
            previous.additionalPermanent != normalized.additionalPermanent

        // v1.9.206 (P6): kuota tidak berubah = jangan tulis ulang seluruh
        // file akun di main thread. Sebelumnya saveAccounts jalan tanpa
        // syarat tiap sync kuota, walau nilainya sama.
        if (!valuesChanged) {
            if (showToast) {
                Toast.makeText(
                    this,
                    "Kuota ${target.label} sudah terbaru",
                    Toast.LENGTH_SHORT
                ).show()
            }
            return
        }

        val updated = accounts.map { item ->
            if (item.id == accountId) item.copy(usageQuota = normalized) else item
        }
        accounts = updated
        scheduleSaveAccounts()

        if (showToast) {
            val parts = buildList {
                normalized.weeklyUsedPercent?.let { add("Weekly $it%") }
                normalized.additionalUsedPercent?.let { add("Extra $it%") }
            }.joinToString(" • ")
            val suffix = if (parts.isNotEmpty()) ": $parts" else ""
            Toast.makeText(
                this,
                "Kuota ${target.label} tersimpan$suffix",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /** Sinkron kuota semua akun yang sudah login: panaskan WebView-nya
     *  lewat panggung rotasi lalu pindai kuota (mesin yang sama dengan
     *  sinkron di layar akun). Maks 5 akun per sinkron. */
    private fun syncAllQuotas() {
        if (syncingQuotas) return
        syncingQuotas = true
        lifecycleScope.launch {
            try {
                val withCookies = webViewManager.accountsWithCookies(accounts.map { it.id })
                val targets = accounts.filter { it.id in withCookies }.take(5)
                if (targets.isEmpty()) {
                    Toast.makeText(
                        this@MainActivity,
                        "Belum ada akun yang login — buka akun dulu untuk sinkron kuota.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }
                for (account in targets) {
                    val webView = runCatching { obtainRelayWebView(account) }.getOrNull() ?: continue
                    if (webView.url.isNullOrBlank() || webView.url == "about:blank") {
                        webView.loadUrl(account.targetUrl)
                    }
                    delay(6_000L)
                    runCatching { webViewManager.scanUsageNow(webView) }
                    delay(1_000L)
                }
                refreshTelemetry(probeNetwork = false, checkCookies = true)
                Toast.makeText(this@MainActivity, "Sinkron kuota selesai", Toast.LENGTH_SHORT).show()
            } finally {
                syncingQuotas = false
            }
        }
    }

    /** Kirim pesan ke agen lewat chat pribadinya (relay satu anggota). */
    private fun sendAgentMessage(agent: NfdAgent, text: String) {
        val account = accounts.firstOrNull { com.elixir.ai.ui.canonicalMemberKey(it.label) == com.elixir.ai.ui.canonicalMemberKey(agent.accountLabel) }
        if (account == null) {
            Toast.makeText(this, "Agen ${agent.name} belum dipetakan ke akun yang ada.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!agent.on) {
            Toast.makeText(this, "${agent.name} sedang mati.", Toast.LENGTH_SHORT).show()
            return
        }
        val group = ensurePrivateChatGroup(account)
        sendGroupMessage(group, text)
    }

    /** Jalankan Mode Tanya Jawab di grup dengan topik tertentu. */
    private fun runQa(group: LocalGroup, topic: String) {
        val clean = topic.trim().ifBlank { "topik grup" }
        setGroupQaMode(group, true)
        startRelay(group, clean)
    }

    /** Diskusi antar agen: Tanya Jawab di grup pertama yang anggotanya >= 2. */
    private fun runDiscussion(topic: String) {
        val target = groups.firstOrNull { it.privateAccountId == null && it.memberIds.size >= 2 }
        if (target == null) {
            Toast.makeText(this, "Butuh grup dengan minimal 2 anggota untuk diskusi.", Toast.LENGTH_LONG).show()
            return
        }
        setGroupQaMode(target, true)
        startRelay(target, topic)
        Toast.makeText(this, "Diskusi dimulai di grup ${target.name}.", Toast.LENGTH_SHORT).show()
    }

    /** Bersihkan log chat pribadi agen (pesan lokal dihapus). */
    private fun clearAgentLog(agent: NfdAgent) {
        val account = accounts.firstOrNull { com.elixir.ai.ui.canonicalMemberKey(it.label) == com.elixir.ai.ui.canonicalMemberKey(agent.accountLabel) } ?: return
        val group = groups.firstOrNull { it.privateAccountId == account.id } ?: return
        groupMessages = groupMessages.filterNot { it.groupId == group.id }
        groupRepository.saveMessages(groupMessages)
        saveTranscriptFile(group)
    }

    /** Umpan Aktivitas dari baris log relay terbaru (nyata, bukan contoh). */
    private fun parseFeedItems(messages: List<LocalGroupMessage>): List<FeedItem> {
        val pattern = Regex("""^\d{2}-\d{2} (\d{2}:\d{2}):\d{2}\.\d{3} \[([^\]]+)\] (.*)$""")
        return RelayLog.fullText().lines().takeLast(30).mapNotNull { line ->
            val m = pattern.find(line) ?: return@mapNotNull null
            FeedItem(time = m.groupValues[1], who = m.groupValues[2], text = m.groupValues[3])
        }.takeLast(20).reversed()
    }

    private fun deleteAccount(account: MuseAccount) {
        if (activeAccountId == account.id) {
            sessionStartElapsedMs = 0L
            activeAccountId = null
        }
        webViewManager.resetOrDeleteProfile(account.id)
        warmAccountIds = webViewManager.warmAccountIds
        val updated = accounts.filterNot { it.id == account.id }
        accounts = updated
        accountRepository.saveAccounts(updated)
        refreshTelemetry(probeNetwork = false, checkCookies = true)
    }

    private fun closeWarmTab(account: MuseAccount) {
        webViewManager.destroyWebView(account.id, clearCache = false)
        warmAccountIds = webViewManager.warmAccountIds
        refreshTelemetry(probeNetwork = false, checkCookies = false)
    }

    private fun closeAllWarmTabs() {
        webViewManager.destroyAll()
        warmAccountIds = webViewManager.warmAccountIds
        refreshTelemetry(probeNetwork = false, checkCookies = false)
    }

    private fun launchFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: WebChromeClient.FileChooserParams
    ): Boolean {
        // Cabang programatik (rotasi): lampiran yang sedang dikirim langsung
        // diserahkan ke chooser tanpa membuka pemilih file.
        val relayUri = relayPendingAttachmentUri
        if (relayUri != null) {
            relayPendingAttachmentUri = null
            relayAttachmentDelivered = true
            filePathCallback.onReceiveValue(arrayOf(relayUri))
            return true
        }
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = filePathCallback

        val intent = runCatching {
            fileChooserParams.createIntent().apply {
                if (fileChooserParams.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
            }
        }.getOrElse {
            pendingFileCallback = null
            filePathCallback.onReceiveValue(null)
            return false
        }

        return runCatching {
            fileChooserLauncher.launch(intent)
            true
        }.getOrElse {
            pendingFileCallback = null
            filePathCallback.onReceiveValue(null)
            false
        }
    }

    private fun parseFileChooserResult(resultCode: Int, data: Intent?): Array<Uri>? {
        if (resultCode != Activity.RESULT_OK || data == null) return null

        val clipData = data.clipData
        if (clipData != null && clipData.itemCount > 0) {
            return Array(clipData.itemCount) { index ->
                clipData.getItemAt(index).uri
            }
        }
        return WebChromeClient.FileChooserParams.parseResult(resultCode, data)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        // v1.9.0: ketukan notifikasi obrolan grup -> buka tab Grup + grup itu.
        val targetGroupId = intent?.getStringExtra(MuseNotificationHelper.EXTRA_GROUP_ID)
        if (targetGroupId != null && groups.any { it.id == targetGroupId }) {
            // v1.9.154: langsung masuk ruangan grup walau app sedang
            // terbuka — keluar dari layar akun WebView, tutup panel/dialog
            // yang menutupi, lalu buka tab Grup + grup tujuan.
            if (activeAccountId != null) returnToHome()
                showPermissionsOnboarding = false
            selectedTab = NfdTab.GRUP
            GroupChatNavigation.pendingOpenGroupId = targetGroupId
            GroupChatNavigation.pendingMentionMessageId =
                intent.getStringExtra(MuseNotificationHelper.EXTRA_MESSAGE_ID)
            GroupChatNavigation.openRequestTick++
            return
        }
        val targetAccountId = intent?.getStringExtra(MuseNotificationHelper.EXTRA_ACCOUNT_ID) ?: return
        val target = accounts.firstOrNull { it.id == targetAccountId } ?: return
        openAccount(target)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // v1.9.206 (P6): simpan akun di-debounce 1 detik di IO — event
    // JS-bridge (pesan masuk, status sesi, kuota) bisa datang
    // bertubi-tubi; tiap event dulu menulis ulang seluruh file akun
    // di main thread. State di layar diperbarui langsung, yang
    // ditunda hanya tulis disknya; onDestroy mem-flush sisanya.
    private var saveAccountsJob: Job? = null
    private var accountsSavePending = false

    private fun scheduleSaveAccounts() {
        accountsSavePending = true
        saveAccountsJob?.cancel()
        saveAccountsJob = lifecycleScope.launch(Dispatchers.IO) {
            delay(1_000L)
            accountRepository.saveAccounts(accounts)
            accountsSavePending = false
        }
    }

    private fun updateAccountField(accountId: String, transform: (MuseAccount) -> MuseAccount) {
        val target = accounts.firstOrNull { it.id == accountId } ?: return
        // v1.9.206 (P6): hasil transform sama dengan akun lama (mis.
        // approvals 0 -> 0, preview sama) = jangan recompose + simpan.
        val changed = transform(target)
        if (changed == target) return
        val updated = accounts.map { if (it.id == accountId) changed else it }
        accounts = updated
        scheduleSaveAccounts()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(stopAutoReceiver) }
        runCatching { unregisterReceiver(relayProgressReceiver) }
        runCatching { unregisterReceiver(bridgeMessagesReceiver) }
        // v1.9.206 (P6): flush simpan akun yang masih ter-debounce.
        saveAccountsJob?.cancel()
        if (accountsSavePending) {
            runCatching { accountRepository.saveAccounts(accounts) }
            accountsSavePending = false
        }
        flushActiveSessionDuration()
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        // v1.9.82: jangan hancurkan WebView bila ada lari service yang aktif —
        // service masih memakainya setelah Activity digeser dari recents.
        if (relayRunningGroupId == null && autoRunningGroupId == null && RelayRunStore.load(this) == null) {
            webViewManager.destroyAll()
        }
        super.onDestroy()
    }
}
