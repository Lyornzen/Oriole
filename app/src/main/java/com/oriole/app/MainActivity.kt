package com.oriole.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.PerformanceHintManager
import android.os.Process
import android.view.Choreographer
import android.view.Display
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.oriole.app.backend.audio.AndroidAudioEngine
import com.oriole.app.backend.audio.MediaSessionController
import com.oriole.app.backend.bilibili.BiliApiClient
import com.oriole.app.backend.bilibili.BiliMusicProvider
import com.oriole.app.backend.core.AggregatedMusicRepository
import com.oriole.app.backend.net.UrlConnectionHttpClient
import com.oriole.app.backend.netease.NetEaseApiClient
import com.oriole.app.backend.netease.NetEaseMusicProvider
import com.oriole.app.backend.qqmusic.QqMusicApiClient
import com.oriole.app.backend.qqmusic.QqMusicProvider
import com.oriole.app.backend.storage.AndroidDiskCacheManager
import com.oriole.app.backend.storage.AppLogger
import com.oriole.app.backend.storage.DiskCacheHolder
import com.oriole.app.backend.storage.SharedPreferencesStore
import com.oriole.app.data.AnimationSpeedPreset
import com.oriole.app.data.AppLanguage
import com.oriole.app.data.PlayerStateHolder
import com.oriole.app.data.ThemePreference
import com.oriole.app.ui.components.RemoteCoverLoader
import com.oriole.app.ui.theme.OrioleTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private data class ThemeSettingsSnapshot(
    val themePreference: ThemePreference = ThemePreference.LIGHT,
    val animationSpeedPreset: AnimationSpeedPreset = AnimationSpeedPreset.NORMAL,
    val customAnimationSpeed: Float = 1.0f,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val selectedFontPath: String = ""
)

/**
 * Single edge-to-edge activity hosting the Oriole Compose hierarchy,
 * native NetEase Cloud backend, AudioEngine, system MediaSession notification controls,
 * real disk cache manager, 120Hz display hints, unbuffered touch dispatch, and Android ADPF
 * frame-timing hints for MediaTek/HyperOS scheduling.
 */
class MainActivity : ComponentActivity() {

    private var activeStateHolder: PlayerStateHolder? = null
    private var mediaSessionController: MediaSessionController? = null
    private var hintSession: PerformanceHintManager.Session? = null
    private var isFrameCallbackActive = false
    private var interactionBoostUntilNanos = 0L
    private var lastFrameNanos = 0L

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val adpfFrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val session = hintSession
                if (session != null && lastFrameNanos > 0L) {
                    val actualNs = (frameTimeNanos - lastFrameNanos).coerceIn(500_000L, 16_000_000L)
                    session.reportActualWorkDuration(actualNs)
                }
            }
            lastFrameNanos = frameTimeNanos
            if (System.nanoTime() < interactionBoostUntilNanos) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                isFrameCallbackActive = false
                lastFrameNanos = 0L
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        requestHighestRefreshRate()
        initAdpfHintSession()
        requestNotificationPermissionIfNeeded()
        AppLogger.init(applicationContext)

        val stateHolder = createStateHolder().also { activeStateHolder = it }
        val controller = MediaSessionController(
            context = this,
            onPlay = { if (!stateHolder.uiState.value.isPlaying) stateHolder.togglePlayPause() },
            onPause = { if (stateHolder.uiState.value.isPlaying) stateHolder.togglePlayPause() },
            onNext = { stateHolder.nextTrack() },
            onPrev = { stateHolder.previousTrack() },
            onSeekTo = { posSec -> stateHolder.seekTo(posSec) }
        ).also { mediaSessionController = it }

        setContent {
            // Only recompose MainActivity when theme, animation speed, language, or global font changes.
            val themeConfig by remember(stateHolder) {
                stateHolder.uiState
                    .map {
                        ThemeSettingsSnapshot(
                            themePreference = it.settings.themePreference,
                            animationSpeedPreset = it.settings.animationSpeedPreset,
                            customAnimationSpeed = it.settings.customAnimationSpeed,
                            appLanguage = it.settings.appLanguage,
                            selectedFontPath = it.settings.selectedFontPath
                        )
                    }
                    .distinctUntilChanged()
            }.collectAsState(initial = ThemeSettingsSnapshot())

            // Update system MediaSession & Notification when active track or play/pause changes.
            LaunchedEffect(stateHolder) {
                stateHolder.uiState
                    .map { it.currentSong to it.isPlaying }
                    .distinctUntilChanged()
                    .collect { (song, playing) ->
                        val posSec = stateHolder.playbackPositionSec.value
                        val coverUrl = song?.coverUrl
                        val cachedArt = if (!coverUrl.isNullOrBlank()) {
                            withContext(Dispatchers.IO) { loadCoverBitmap(coverUrl) }
                        } else {
                            null
                        }
                        controller.updatePlayback(song, playing, posSec, cachedArt)
                    }
            }

            // Live 250ms playback ticker mutates only StateFlow<Float> playbackPositionSec.
            LaunchedEffect(stateHolder) {
                while (true) {
                    delay(250L)
                    stateHolder.tickPlayback(0.25f)
                }
            }

            OrioleTheme(
                themePreference = themeConfig.themePreference,
                animationSpeedPreset = themeConfig.animationSpeedPreset,
                customAnimationSpeed = themeConfig.customAnimationSpeed,
                appLanguage = themeConfig.appLanguage,
                fontPath = themeConfig.selectedFontPath
            ) {
                OrioleApp(stateHolder = stateHolder)
            }
        }

        requestUnbufferedTouch()
    }

    override fun onResume() {
        super.onResume()
        requestHighestRefreshRate()
        requestUnbufferedTouch()
        val decor = window.decorView
        decor.clearFocus()
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(decor.windowToken, 0)
    }

    override fun onPause() {
        super.onPause()
        Choreographer.getInstance().removeFrameCallback(adpfFrameCallback)
        isFrameCallbackActive = false
        lastFrameNanos = 0L
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev != null) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            ) {
                window.decorView.requestUnbufferedDispatch(ev)
            }
            if (ev.actionMasked == MotionEvent.ACTION_DOWN ||
                ev.actionMasked == MotionEvent.ACTION_MOVE ||
                ev.actionMasked == MotionEvent.ACTION_UP
            ) {
                boostInteractionFrames()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDestroy() {
        super.onDestroy()
        Choreographer.getInstance().removeFrameCallback(adpfFrameCallback)
        mediaSessionController?.release()
        mediaSessionController = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { hintSession?.close() }
            hintSession = null
        }
        if (isFinishing) {
            if (activeStateHolder?.uiState?.value?.settings?.autoClearCacheOnExit == true) {
                activeStateHolder?.clearAudioCache()
            }
            activeStateHolder?.release()
            activeStateHolder = null
        }
    }

    private fun createStateHolder(): PlayerStateHolder {
        val preferencesStore = SharedPreferencesStore(applicationContext)
        val initialSession = preferencesStore.loadSession()
        val httpClient = UrlConnectionHttpClient()
        val netEaseClient = NetEaseApiClient(
            httpClient = httpClient,
            baseUrl = initialSession.netEaseBaseUrl,
            cookie = initialSession.netEaseCookie,
            connectionMode = initialSession.connectionMode
        )
        val netEaseProvider = NetEaseMusicProvider(netEaseClient)
        val biliClient = BiliApiClient(
            httpClient = httpClient,
            cookie = initialSession.biliCookie
        )
        val biliProvider = BiliMusicProvider(biliClient)
        val qqClient = QqMusicApiClient(
            httpClient = httpClient,
            baseUrl = initialSession.qqBaseUrl,
            cookie = initialSession.qqCookie,
            connectionMode = initialSession.qqConnectionMode,
            deviceJson = initialSession.qqDeviceJson
        )
        val qqProvider = QqMusicProvider(qqClient)
        val repository = AggregatedMusicRepository(
            providers = listOf(netEaseProvider, biliProvider, qqProvider)
        )
        val audioEngine = AndroidAudioEngine(applicationContext)
        val diskCacheManager = AndroidDiskCacheManager(applicationContext)
        val backendScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        return PlayerStateHolder(
            repository = repository,
            netEaseClient = netEaseClient,
            biliClient = biliClient,
            qqClient = qqClient,
            audioEngine = audioEngine,
            preferencesStore = preferencesStore,
            diskCacheManager = diskCacheManager,
            scope = backendScope
        ).also { holder ->
            holder.coverPreloader = { url, maxSizePx ->
                RemoteCoverLoader.loadCover(url, maxSizePx)
            }
        }
    }

    private fun loadCoverBitmap(coverUrl: String): Bitmap? = runCatching {
        val disk = DiskCacheHolder.instance
        val cachedBytes = disk.readCoverCache(coverUrl)
        val bytes = if (cachedBytes != null) {
            cachedBytes
        } else {
            val conn = (URL(coverUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 8_000
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { it.readBytes() }.also { downloaded ->
                        if (downloaded.isNotEmpty()) {
                            disk.writeCoverCache(coverUrl, downloaded)
                        }
                    }
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }
        if (bytes == null || bytes.isEmpty()) return@runCatching null
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun initAdpfHintSession() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(PerformanceHintManager::class.java) ?: return
            hintSession = runCatching {
                manager.createHintSession(
                    intArrayOf(Process.myTid()),
                    8_333_333L // 120 Hz frame budget
                )
            }.getOrNull()
        }
    }

    private fun boostInteractionFrames() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || hintSession == null) return
        interactionBoostUntilNanos = System.nanoTime() + 450_000_000L
        if (!isFrameCallbackActive) {
            isFrameCallbackActive = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(adpfFrameCallback)
        }
    }

    private fun requestUnbufferedTouch() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.decorView.requestUnbufferedDispatch(InputDevice.SOURCE_TOUCHSCREEN)
        }
    }

    private fun requestHighestRefreshRate() {
        val activeDisplay: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        }
        val currentMode = activeDisplay?.mode
        if (currentMode != null) {
            val matchingModes = activeDisplay.supportedModes.filter { mode ->
                mode.physicalWidth == currentMode.physicalWidth &&
                    mode.physicalHeight == currentMode.physicalHeight
            }
            val bestMode = (matchingModes.ifEmpty { activeDisplay.supportedModes.toList() })
                .maxByOrNull { it.refreshRate }
            if (bestMode != null) {
                val attrs = window.attributes
                if (attrs.preferredDisplayModeId != bestMode.modeId ||
                    attrs.preferredRefreshRate != bestMode.refreshRate
                ) {
                    attrs.preferredDisplayModeId = bestMode.modeId
                    attrs.preferredRefreshRate = bestMode.refreshRate
                    window.attributes = attrs
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.decorView.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            window.setFrameRateBoostOnTouchEnabled(true)
            window.setFrameRatePowerSavingsBalanced(false)
        }
    }
}
