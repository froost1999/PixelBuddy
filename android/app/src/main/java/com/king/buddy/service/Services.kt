package com.king.buddy.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.service.dreams.DreamService
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.king.buddy.BuddyApplication
import com.king.buddy.Graph
import com.king.buddy.MainActivity
import com.king.buddy.R
import com.king.buddy.engine.BuddyUi
import com.king.buddy.ui.BuddyTheme
import com.king.buddy.ui.DeskScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.graph: Graph get() = (applicationContext as BuddyApplication).graph
/** False in safe mode (after a crash, until the report has been seen). */
private val Context.ready: Boolean get() = (applicationContext as BuddyApplication).graphOrNull != null

private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
    context, 0,
    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** Keeps the PC connection (and the buddy's reactions) alive while the app is in the background. */
class BuddyService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(ui: BuddyUi?): Notification {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, BuddyService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val name = graph.settings.value.name
        return NotificationCompat.Builder(this, BuddyApplication.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_paw)
            .setContentTitle(if (ui != null) "${ui.frame.mood.emoji} $name" else name)
            .setContentText(ui?.frame?.line ?: "Keeping you company")
            .setContentIntent(openAppIntent(this))
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        if (!ready) {
            // Safe mode after a crash. Android still expects startForeground() from a service it was
            // asked to start in the foreground, or it kills the app, so show a plain notification and stop.
            runCatching {
                val n = NotificationCompat.Builder(this, BuddyApplication.CHANNEL_SERVICE)
                    .setSmallIcon(R.drawable.ic_paw).setContentTitle("Pixel Buddy").setContentText("Open the app").build()
                ServiceCompat.startForeground(this, NOTIFICATION_ID, n, type)
            }
            stopSelf()
            return
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(null), type)
        graph.acquire("service")
        scope.launch {
            graph.engine.ui.map { it.frame.mood.id to it.frame.line }.distinctUntilChanged().collect {
                val nm = getSystemService(android.app.NotificationManager::class.java)
                nm.notify(NOTIFICATION_ID, notification(graph.engine.ui.value))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!ready) return START_NOT_STICKY
        if (intent?.action == ACTION_STOP) {
            graph.settings.update { it.copy(keepAlive = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (ready) graph.release("service")
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 7
        private const val ACTION_STOP = "com.king.buddy.STOP"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, BuddyService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BuddyService::class.java))
        }
    }
}

/** Screensaver: the desk clock + buddy whenever the phone is docked/charging. */
class BuddyDream : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedState.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false
        if (!ready) {
            finish()
            return
        }
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@BuddyDream)
            setViewTreeSavedStateRegistryOwner(this@BuddyDream)
            setContent { BuddyTheme { DeskScreen(graph, inDream = true, onExit = {}) } }
        }
        setContentView(view)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        if (!ready) return
        graph.acquire("dream")
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onDreamingStopped() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        if (ready) graph.release("dream")
        super.onDreamingStopped()
    }

    override fun onDestroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }
}

/** Quick Settings tile: shows the buddy's mood; tap to open the app. */
class BuddyTile : TileService() {
    private var scope: CoroutineScope? = null
    private var job: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        if (!ready) return
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
        graph.acquire("tile")
        job = s.launch { graph.engine.ui.collect { render(it) } }
    }

    override fun onStopListening() {
        job?.cancel()
        scope?.cancel()
        scope = null
        if (ready) graph.release("tile")
        super.onStopListening()
    }

    private fun render(ui: BuddyUi) {
        val tile = qsTile ?: return
        tile.label = "${ui.frame.mood.emoji} ${graph.settings.value.name}"
        tile.state = if (ui.online) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = ui.frame.line.take(40)
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(openAppIntent(this))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
