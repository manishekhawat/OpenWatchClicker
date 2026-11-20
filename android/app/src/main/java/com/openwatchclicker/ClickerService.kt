package com.openwatchclicker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable

/**
 * Foreground service that keeps the Bluetooth keyboard alive while you present
 * (screen off, app in background) and receives gesture messages from the watch.
 */
class ClickerService : Service(), MessageClient.OnMessageReceivedListener {

  lateinit var keyboard: HidKeyboard
    private set

  private val main = Handler(Looper.getMainLooper())
  private val refreshWatch =
      object : Runnable {
        override fun run() {
          Wearable.getNodeClient(this@ClickerService).connectedNodes.addOnSuccessListener { nodes ->
            ClickerState.watchName = nodes.firstOrNull()?.displayName
          }
          main.postDelayed(this, 10_000)
        }
      }

  override fun onCreate() {
    super.onCreate()
    instance = this
    startInForeground()
    keyboard = HidKeyboard(this)
    keyboard.start()
    Wearable.getMessageClient(this).addListener(this)
    main.post(refreshWatch)
    ClickerState.serviceRunning = true
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

  override fun onDestroy() {
    main.removeCallbacksAndMessages(null)
    Wearable.getMessageClient(this).removeListener(this)
    keyboard.stop()
    ClickerState.reset()
    instance = null
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onMessageReceived(event: MessageEvent) {
    when (event.path) {
      PATH_NEXT -> send("next", "watch")
      PATH_PREV -> send("prev", "watch")
    }
  }

  fun send(direction: String, source: String) {
    val key = if (direction == "prev") HidKeyboard.Key.LEFT_ARROW else HidKeyboard.Key.RIGHT_ARROW
    val ok = keyboard.press(key)
    ClickerState.lastCommand = direction
    ClickerState.lastCommandAt = System.currentTimeMillis()
    ClickerState.lastCommandSource = source
    if (!ok) ClickerState.error = "Gesture received, but no laptop is connected."
  }

  private fun startInForeground() {
    val nm = getSystemService(NotificationManager::class.java)!!
    nm.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Presentation remote", NotificationManager.IMPORTANCE_LOW))
    val open =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification: Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("OpenWatchClicker is running")
            .setContentText("Flick your wrist to change slides")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    val type =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        else 0
    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
  }

  companion object {
    const val PATH_NEXT = "/clicker/next"
    const val PATH_PREV = "/clicker/prev"
    private const val CHANNEL_ID = "clicker"
    private const val NOTIFICATION_ID = 1

    @Volatile var instance: ClickerService? = null
      private set
  }
}
