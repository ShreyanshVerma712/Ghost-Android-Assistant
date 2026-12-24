package com.ghost.assistant.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.ghost.assistant.GhostServiceLocator
import com.ghost.assistant.R
import com.ghost.assistant.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service keeping the floating GHOST robot drone alive across apps
 * and providing instant Stop Task / Hide Mascot notification actions.
 */
class GhostOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var overlayManager: FloatingOverlayManager? = null

    override fun onCreate() {
        super.onCreate()
        if (!GhostServiceLocator.isInitialized()) {
            GhostServiceLocator.init(applicationContext)
        }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_TASK -> {
                GhostServiceLocator.taskPlanner.cancelTask()
                return START_STICKY
            }

            ACTION_HIDE_MASCOT -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        startAsForeground(
            title = getString(R.string.notification_title_idle),
            text = getString(R.string.notification_text_idle),
            isRunning = false
        )

        if (overlayManager == null) {
            val manager = FloatingOverlayManager(
                context = this,
                settingsRepository = GhostServiceLocator.settingsRepository,
                providerManager = GhostServiceLocator.providerManager,
                customizationManager = GhostServiceLocator.mascotCustomizationManager,
                menuManager = GhostServiceLocator.mascotMenuManager,
                dynamicUIManager = GhostServiceLocator.dynamicUIManager,
                historyStore = GhostServiceLocator.taskHistoryStore,
                taskPlanner = GhostServiceLocator.taskPlanner
            )
            val shown = manager.show()
            if (!shown) {
                GhostServiceLocator.setOverlayRunning(false)
                stopSelf()
                return START_NOT_STICKY
            }
            overlayManager = manager
            GhostServiceLocator.setOverlayRunning(true)

            val planner = GhostServiceLocator.taskPlanner
            planner.onSetOverlayTemporarilyHidden = { hidden ->
                manager.setTemporarilyHidden(hidden)
            }
            planner.onShowClickIndicator = { x, y ->
                manager.showClickIndicator(x, y)
            }
            planner.onSpeakReply = { text ->
                manager.speak(text)
            }

            scope.launch {
                planner.uiState.collectLatest { state ->
                    val title = if (state.isRunning) {
                        "GHOST Working (${state.stepNumber}/${state.maxSteps})"
                    } else {
                        getString(R.string.notification_title_idle)
                    }
                    val text = state.statusMessage.ifBlank {
                        getString(R.string.notification_text_idle)
                    }
                    updateNotification(title, text, state.isRunning)
                }
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        val planner = GhostServiceLocator.taskPlanner
        planner.onSetOverlayTemporarilyHidden = null
        planner.onShowClickIndicator = null
        planner.onSpeakReply = null
        overlayManager?.destroy()
        overlayManager = null
        GhostServiceLocator.setOverlayRunning(false)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForeground(title: String, text: String, isRunning: Boolean) {
        val notification = buildNotification(title, text, isRunning)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, text: String, isRunning: Boolean) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(title, text, isRunning))
    }

    private fun buildNotification(title: String, text: String, isRunning: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopTaskIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, GhostOverlayService::class.java).setAction(ACTION_STOP_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hideIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, GhostOverlayService::class.java).setAction(ACTION_HIDE_MASCOT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_ghost)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .apply {
                if (isRunning) {
                    addAction(0, getString(R.string.notification_action_stop), stopTaskIntent)
                }
                addAction(0, getString(R.string.notification_action_dismiss), hideIntent)
            }
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val ACTION_START = "com.ghost.assistant.action.START"
        const val ACTION_STOP_TASK = "com.ghost.assistant.action.STOP_TASK"
        const val ACTION_HIDE_MASCOT = "com.ghost.assistant.action.HIDE_MASCOT"
        private const val CHANNEL_ID = "ghost_overlay_channel"
        private const val NOTIFICATION_ID = 4107

        fun start(context: Context) {
            val intent = Intent(context, GhostOverlayService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GhostOverlayService::class.java))
        }
    }
}
