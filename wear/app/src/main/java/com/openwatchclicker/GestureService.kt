package com.openwatchclicker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Runs while "Presentation mode" is on. Reads motion sensors and the on-body sensor,
 * detects the selected gesture, and forwards it to the phone. Keeps working with the
 * watch screen off.
 */
class GestureService : Service(), SensorEventListener {

  private lateinit var sensors: SensorManager
  private var sensorThread: HandlerThread? = null
  private var sensorHandler: Handler? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var worn = true

  @Volatile private var recognizer: Recognizer = GestureType.TWIST.createRecognizer(::onGesture)

  override fun onCreate() {
    super.onCreate()
    WatchState.load(this)
    startInForeground()

    sensors = getSystemService(SensorManager::class.java)!!
    val thread = HandlerThread("gesture-sensors").also { it.start() }
    sensorThread = thread
    val handler = Handler(thread.looper)
    sensorHandler = handler

    val offBody = sensors.getDefaultSensor(Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT, true)
    if (offBody != null) {
      sensors.registerListener(this, offBody, SensorManager.SENSOR_DELAY_NORMAL, handler)
    } else {
      WatchState.worn.value = null
    }

    // Switch recognizer + motion sensors whenever the user picks another gesture.
    scope.launch { WatchState.gestureType.collect { type -> useGesture(type) } }

    // Keep the CPU awake so sensors keep flowing with the screen off. Auto-releases after 3 h.
    wakeLock =
        getSystemService(PowerManager::class.java)!!
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OpenWatchClicker:gestures")
            .apply { acquire(3 * 60 * 60 * 1000L) }

    PhoneLink.refresh(this)
    WatchState.presenting.value = true
  }

  private fun useGesture(type: GestureType) {
    val handler = sensorHandler ?: return
    sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sensors.unregisterListener(this, it) }
    sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.unregisterListener(this, it) }

    recognizer = type.createRecognizer(::onGesture)
    WatchState.triggerLevel.value = recognizer.triggerLevel

    // Gyro: ~50 Hz is plenty for arm movements (also used as "is the arm still?" for taps).
    sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
      sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, handler)
    }
    // Taps / pinches are very short jolts, so sample the accelerometer fast (~200 Hz).
    if (type.usesAccelerometer) {
      sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
        sensors.registerListener(this, it, 5_000, handler)
      }
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

  override fun onDestroy() {
    scope.cancel()
    sensors.unregisterListener(this)
    sensorThread?.quitSafely()
    wakeLock?.let { if (it.isHeld) it.release() }
    WatchState.presenting.value = false
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onSensorChanged(event: SensorEvent) {
    val r = recognizer
    val t = event.timestamp / 1_000_000
    when (event.sensor.type) {
      Sensor.TYPE_GYROSCOPE -> {
        if (!worn) return
        r.sensitivity = WatchState.sensitivity.value
        r.swap = WatchState.swap.value
        r.onGyro(event.values[0], event.values[1], event.values[2], t)
        WatchState.lastPeak.value = r.lastPeak
        WatchState.triggerLevel.value = r.triggerLevel
      }
      Sensor.TYPE_ACCELEROMETER -> {
        if (!worn) return
        r.onAccel(event.values[0], event.values[1], event.values[2], t)
      }
      Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT -> {
        worn = event.values[0] == 1.0f
        WatchState.worn.value = worn
        if (!worn) r.reset()
      }
    }
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

  private fun onGesture(direction: Direction) {
    PhoneLink.send(this, direction)
  }

  private fun startInForeground() {
    val nm = getSystemService(NotificationManager::class.java)!!
    nm.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Presentation mode", NotificationManager.IMPORTANCE_LOW))
    val open =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val builder =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_clicker)
            .setContentTitle("Presenting")
            .setContentText("Gestures change your slides")
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(true)

    // Shows a "Presenting" chip on the watch face so you can jump back to the app.
    OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, builder)
        .setStaticIcon(R.drawable.ic_clicker)
        .setTouchIntent(open)
        .build()
        .apply(applicationContext)

    val type =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        else 0
    ServiceCompat.startForeground(this, NOTIFICATION_ID, builder.build(), type)
  }

  companion object {
    private const val CHANNEL_ID = "presenting"
    private const val NOTIFICATION_ID = 1

    fun start(context: Context) =
        ContextCompat.startForegroundService(context, Intent(context, GestureService::class.java))

    fun stop(context: Context) = context.stopService(Intent(context, GestureService::class.java))
  }
}
