package com.nezyops.bar.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventBus
import com.nezyops.bar.core.event.BAREventType
import com.nezyops.bar.notifications.BARNotificationService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Media state kept in memory. Title/artist are for on-device display only; never persisted/logging. */
data class MediaState(
    val packageName: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val hasArtwork: Boolean = false,
    val isPlaying: Boolean = false,
    val playbackState: Int? = null,
    val updatedAtMs: Long = 0L,
    val detail: String = "not started"
)

/** Pure helpers, unit-tested. */
object MediaMath {
    fun isPlayingState(playbackState: Int?): Boolean =
        playbackState == PlaybackState.STATE_PLAYING

    /** Prefer a playing session; otherwise the most recently updated one. */
    fun primaryOf(sessions: List<MediaState>): MediaState? =
        sessions.firstOrNull { it.isPlaying }
            ?: sessions.maxByOrNull { it.updatedAtMs }
}

/**
 * Watches other apps' media sessions through MediaSessionManager.
 *
 * Seeing other apps' sessions requires BAR's notification access (the listener component
 * below). Without it, [MediaSessionManager.getActiveSessions] throws/returns empty and this
 * monitor reports that honestly instead of inventing a now-playing item.
 *
 * Only this app's own ui would have controls via [playPausePrimary]; Stage 3 decides presentation.
 */
/** Transport commands sendable to the primary media session (Stage 2 facade). */
enum class MediaTransportCommand { PLAY, PAUSE, PLAY_PAUSE, NEXT, PREVIOUS, STOP }

class MediaMonitor(
    private val context: Context,
    private val bus: BAREventBus
) {
    private val sessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val listenerComponent =
        ComponentName(context, BARNotificationService::class.java)

    private val _state = MutableStateFlow(MediaState())
    val state: StateFlow<MediaState> = _state.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val controllers = mutableMapOf<String, MediaController>()
    private val callbacks = mutableMapOf<String, MediaController.Callback>()
    private val statesByPackage = mutableMapOf<String, MediaState>()
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        val listener = MediaSessionManager.OnActiveSessionsChangedListener {
            refreshSessions()
        }
        sessionsListener = listener
        try {
            sessionManager.addOnActiveSessionsChangedListener(listener, listenerComponent, mainHandler)
        } catch (t: Throwable) {
            BARLog.e("MediaMonitor: cannot listen for session changes (notification access?)", t)
        }
        refreshSessions()
    }

    fun stop() {
        sessionsListener?.let {
            try {
                sessionManager.removeOnActiveSessionsChangedListener(it)
            } catch (_: Throwable) {
            }
        }
        sessionsListener = null
        controllers.keys.toList().forEach { unregisterController(it) }
        started = false
    }

    fun refreshSessions() {
        val active: List<MediaController> = try {
            sessionManager.getActiveSessions(listenerComponent)
        } catch (t: Throwable) {
            BARLog.e("MediaMonitor: getActiveSessions failed (notification access not granted?)", t)
            _state.value = MediaState(detail = "media sessions unavailable: notification access required")
            return
        }

        val activePackages = active.mapNotNull { it.packageName }.toSet()

        // Drop controllers that vanished.
        controllers.keys.filter { it !in activePackages }.forEach { unregisterController(it) }

        for (controller in active) {
            val pkg = controller.packageName ?: continue
            if (pkg !in controllers) {
                registerController(controller)
            }
            updateFromController(controller, publish = false)
        }
        publishPrimary()
    }

    /** Real transport control for the primary session. Returns false when there is none. */
    fun playPausePrimary(): Boolean = sendCommand(MediaTransportCommand.PLAY_PAUSE)

    /**
     * Sends [command] to the primary session through its real MediaController
     * transport controls. Returns false when there is no session/controller or
     * Android refuses the command — callers must not claim success then.
     */
    fun sendCommand(command: MediaTransportCommand): Boolean {
        val primary = MediaMath.primaryOf(statesByPackage.values.toList()) ?: return false
        val controller = controllers[primary.packageName] ?: return false
        return try {
            when (command) {
                MediaTransportCommand.PLAY -> controller.transportControls.play()
                MediaTransportCommand.PAUSE -> controller.transportControls.pause()
                MediaTransportCommand.PLAY_PAUSE ->
                    if (primary.isPlaying) controller.transportControls.pause()
                    else controller.transportControls.play()
                MediaTransportCommand.NEXT -> controller.transportControls.skipToNext()
                MediaTransportCommand.PREVIOUS -> controller.transportControls.skipToPrevious()
                MediaTransportCommand.STOP -> controller.transportControls.stop()
            }
            true
        } catch (t: Throwable) {
            BARLog.e("MediaMonitor command $command failed", t)
            false
        }
    }

    private fun registerController(controller: MediaController) {
        val pkg = controller.packageName ?: return
        if (pkg in controllers) return
        val callback = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                updateFromController(controller, publish = true)
            }

            override fun onPlaybackStateChanged(state: PlaybackState?) {
                updateFromController(controller, publish = true)
            }

            override fun onSessionDestroyed() {
                unregisterController(pkg)
                publishPrimary()
            }
        }
        callbacks[pkg] = callback
        controllers[pkg] = controller
        try {
            controller.registerCallback(callback, mainHandler)
        } catch (t: Throwable) {
            BARLog.e("MediaMonitor registerCallback failed for $pkg", t)
        }
    }

    private fun unregisterController(pkg: String) {
        val callback = callbacks.remove(pkg)
        val controller = controllers.remove(pkg)
        statesByPackage.remove(pkg)
        if (callback != null && controller != null) {
            try {
                controller.unregisterCallback(callback)
            } catch (_: Throwable) {
            }
        }
    }

    private fun updateFromController(controller: MediaController, publish: Boolean) {
        val pkg = controller.packageName ?: return
        val metadata = controller.metadata
        val playback = controller.playbackState
        val next = MediaState(
            packageName = pkg,
            title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
            album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM),
            // Display icon only: album art bitmaps can be large; Stage 3 decides what to decode.
            hasArtwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) != null,
            isPlaying = MediaMath.isPlayingState(playback?.state),
            playbackState = playback?.state,
            updatedAtMs = System.currentTimeMillis(),
            detail = "from MediaSession"
        )
        statesByPackage[pkg] = next
        if (publish) publishPrimary()
    }

    private fun publishPrimary() {
        val primary = MediaMath.primaryOf(statesByPackage.values.toList())
        val previous = _state.value
        _state.value = primary ?: MediaState(
            detail = if (started) "no active media sessions visible" else "not started"
        )
        if (primary != null && primary != previous) {
            bus.publish(
                BAREvent(
                    type = BAREventType.MEDIA_CHANGED,
                    source = "MediaMonitor",
                    // No title/artist here: events are recorded. The island reads MediaState directly.
                    payload = mapOf(
                        "package" to (primary.packageName ?: "unknown"),
                        "playback_state" to (primary.playbackState?.toString() ?: "unknown"),
                        "is_active" to primary.isPlaying.toString(),
                        "has_artwork" to primary.hasArtwork.toString(),
                        "title_present" to (!primary.title.isNullOrBlank()).toString()
                    )
                )
            )
        }
    }
}
