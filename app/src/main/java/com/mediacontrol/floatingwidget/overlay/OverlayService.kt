// Modified by thdlralt for MediaFloat squircle toggle button support.
package sw2.io.mediafloat.overlay

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import sw2.io.mediafloat.MediaControlAppServices
import sw2.io.mediafloat.R
import sw2.io.mediafloat.MainActivity
import sw2.io.mediafloat.debug.DebugLogWriter
import sw2.io.mediafloat.media.AndroidMediaSessionRepository
import sw2.io.mediafloat.media.MediaControllerCommandDispatcher
import sw2.io.mediafloat.media.MediaSessionStateListener
import sw2.io.mediafloat.model.MediaSessionState
import sw2.io.mediafloat.model.OverlayRuntimeState
import sw2.io.mediafloat.model.SquircleState
import sw2.io.mediafloat.model.WidgetConfig
import sw2.io.mediafloat.runtime.OverlayRuntimeCoordinator
import sw2.io.mediafloat.runtime.OverlayRuntimeRegistry
import sw2.io.mediafloat.widget.WidgetPreferencesListener
import sw2.io.mediafloat.widget.WidgetPreferencesRepository

class OverlayService : Service() {

    private lateinit var appServices: MediaControlAppServices
    private lateinit var runtimeCoordinator: OverlayRuntimeCoordinator
    private lateinit var positionStore: OverlayPositionStore
    private lateinit var mediaRepository: AndroidMediaSessionRepository
    private lateinit var mediaDispatcher: MediaControllerCommandDispatcher
    private lateinit var widgetPreferencesRepository: WidgetPreferencesRepository
    private lateinit var debugLogWriter: DebugLogWriter
    private lateinit var overlayHost: OverlayHost
    private var currentMediaState: MediaSessionState = MediaSessionState.Unavailable
    private var currentWidgetConfig: WidgetConfig = WidgetConfig()
    private var currentWidgetPosition = sw2.io.mediafloat.model.WidgetPosition()
    private var currentSquircleState = SquircleState()
    private var suppressNextPositionEcho = false
    private var suppressNextSquircleEcho = false
    private var runtimeStarted = false
    private val mediaStateListener = MediaSessionStateListener { mediaState ->
        currentMediaState = mediaState
        if (runtimeStarted) {
            overlayHost.update(
                OverlayViewState(
                    config = currentWidgetConfig,
                    position = currentWidgetPosition,
                    mediaState = mediaState,
                    squircleState = currentSquircleState
                )
            )
            publishShowingState()
        }
    }
    private val widgetPreferencesListener = WidgetPreferencesListener { preferencesState ->
        val isPositionEcho = suppressNextPositionEcho &&
            preferencesState.position == currentWidgetPosition &&
            preferencesState.config == currentWidgetConfig &&
            preferencesState.squircleState == currentSquircleState
        if (isPositionEcho) {
            suppressNextPositionEcho = false
            debugLogWriter.debug(TAG, "Ignored self-originated position echo")
            return@WidgetPreferencesListener
        }
        val isSquircleEcho = suppressNextSquircleEcho &&
            preferencesState.squircleState == currentSquircleState &&
            preferencesState.config == currentWidgetConfig &&
            preferencesState.position == currentWidgetPosition
        if (isSquircleEcho) {
            suppressNextSquircleEcho = false
            debugLogWriter.debug(TAG, "Ignored self-originated squircle state echo")
            return@WidgetPreferencesListener
        }
        suppressNextPositionEcho = false
        suppressNextSquircleEcho = false
        currentWidgetConfig = preferencesState.config
        currentWidgetPosition = preferencesState.position
        currentSquircleState = preferencesState.squircleState
        if (runtimeStarted) {
            overlayHost.update(
                OverlayViewState(
                    config = preferencesState.config,
                    position = preferencesState.position,
                    mediaState = currentMediaState,
                    squircleState = preferencesState.squircleState
                )
            )
            publishShowingState(position = preferencesState.position)
        }
    }

    override fun onCreate() {
        super.onCreate()
        OverlayNotificationChannels.ensureCreated(this)
        appServices = MediaControlAppServices.from(this)
        debugLogWriter = appServices.debugLogRepository
        runtimeCoordinator = appServices.runtimeCoordinator
        positionStore = appServices.overlayPositionStore
        mediaRepository = appServices.mediaRepository
        mediaDispatcher = appServices.mediaCommandDispatcher
        widgetPreferencesRepository = appServices.widgetPreferencesRepository
        currentWidgetConfig = widgetPreferencesRepository.currentState().config
        currentWidgetPosition = widgetPreferencesRepository.currentState().position
        currentSquircleState = widgetPreferencesRepository.currentState().squircleState
        overlayHost = WindowManagerOverlayHost(
            context = this,
            positionStore = positionStore,
            onMediaCommand = { command -> mediaDispatcher.dispatch(command) },
            onPositionChanged = {
                currentWidgetPosition = it
                suppressNextPositionEcho = true
                widgetPreferencesRepository.savePosition(it)
                publishShowingState(position = it)
            },
            onSquircleStateChanged = {
                currentSquircleState = it
                suppressNextSquircleEcho = true
                widgetPreferencesRepository.saveSquircleState(it)
            },
            debugLogWriter = debugLogWriter
        )
        mediaRepository.addListener(mediaStateListener)
        widgetPreferencesRepository.addListener(widgetPreferencesListener)
        debugLogWriter.info(TAG, "Overlay service created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Log.d(TAG, "Received explicit runtime stop")
            debugLogWriter.info(TAG, "Received explicit overlay stop action")
            stopRuntime()
            return START_NOT_STICKY
        }

        if (!runtimeCoordinator.capabilityState().isReadyForPersistentOverlay()) {
            val blockedState = runtimeCoordinator.readinessRuntimeState()
            OverlayRuntimeRegistry.update(blockedState)
            Log.w(TAG, "Overlay runtime blocked by readiness state: $blockedState")
            debugLogWriter.warn(TAG, "Overlay runtime blocked by readiness", blockedState.toString())
            stopSelf()
            return START_NOT_STICKY
        }

        val isExplicitStart = intent?.action == ACTION_START
        if (!runtimeStarted && isExplicitStart && currentWidgetConfig.squircleButtonEnabled && currentWidgetConfig.startWithBarOpen) {
            if (!currentSquircleState.isBarOpen) {
                currentSquircleState = currentSquircleState.copy(isBarOpen = true)
                suppressNextSquircleEcho = true
                widgetPreferencesRepository.saveSquircleState(currentSquircleState)
            }
        }

        startForegroundRuntime()
        ensureRuntimeAttached()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mediaRepository.removeListener(mediaStateListener)
        widgetPreferencesRepository.removeListener(widgetPreferencesListener)
        stopRuntime(updateRegistry = true, stopSelfService = false)
        debugLogWriter.info(TAG, "Overlay service destroyed")
        super.onDestroy()
    }

    fun buildForegroundNotification(): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            10,
            MainActivity.launchIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            11,
            stopIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, OverlayNotificationChannels.RUNTIME_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(getString(R.string.overlay_runtime_notification_title))
            .setContentText(getString(R.string.overlay_runtime_notification_body))
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.overlay_runtime_notification_stop),
                stopIntent
            )
            .build()
    }

    private fun startForegroundRuntime() {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildForegroundNotification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        )
    }

    private fun ensureRuntimeAttached() {
        if (!runtimeStarted) {
            mediaRepository.connect()
            runtimeStarted = true
        }

        currentMediaState = mediaRepository.refresh(reason = "overlay_attach")
        overlayHost.setOnStopWidget {
            runtimeCoordinator.stopOverlay()
        }
        overlayHost.attach(
            OverlayViewState(
                config = currentWidgetConfig,
                position = currentWidgetPosition,
                mediaState = currentMediaState,
                squircleState = currentSquircleState
            )
        )
        publishShowingState()
        Log.d(TAG, "Overlay runtime attached with media state $currentMediaState")
        debugLogWriter.info(TAG, "Overlay runtime attached", "mediaState=$currentMediaState config=$currentWidgetConfig")
    }

    private fun publishShowingState(position: sw2.io.mediafloat.model.WidgetPosition = widgetPreferencesRepository.currentState().position) {
        OverlayRuntimeRegistry.update(
            OverlayRuntimeState.Showing(
                position = position,
                layout = currentWidgetConfig.layout,
                mediaState = currentMediaState
            )
        )
    }

    private fun stopRuntime(
        updateRegistry: Boolean = true,
        stopSelfService: Boolean = true
    ) {
        if (runtimeStarted) {
            mediaRepository.disconnect()
            runtimeStarted = false
        }
        overlayHost.detach()
        stopForeground(STOP_FOREGROUND_REMOVE)
        debugLogWriter.info(TAG, "Stopped overlay runtime")

        if (updateRegistry) {
            OverlayRuntimeRegistry.update(runtimeCoordinator.readinessRuntimeState())
        }

        if (stopSelfService) {
            stopSelf()
        }
    }

    companion object {
        const val ACTION_START = "sw2.io.mediafloat.action.START_OVERLAY_RUNTIME"
        const val ACTION_STOP = "sw2.io.mediafloat.action.STOP_OVERLAY_RUNTIME"
        private const val NOTIFICATION_ID = 41
        private const val TAG = "OverlayService"

        fun startIntent(context: Context): Intent {
            return Intent(context, OverlayService::class.java).setAction(ACTION_START)
        }

        fun stopIntent(context: Context): Intent {
            return Intent(context, OverlayService::class.java).setAction(ACTION_STOP)
        }
    }
}
