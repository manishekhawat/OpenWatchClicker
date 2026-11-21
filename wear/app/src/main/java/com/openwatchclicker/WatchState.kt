package com.openwatchclicker

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** App-wide state shared by the screen and the background gesture service. */
object WatchState {
  val presenting = MutableStateFlow(false)
  /** null = watch has no on-body sensor, so we assume it's worn. */
  val worn = MutableStateFlow<Boolean?>(null)
  val phoneConnected = MutableStateFlow(false)
  val lastGesture = MutableStateFlow<String?>(null)
  val lastPeak = MutableStateFlow(0f)
  val triggerLevel = MutableStateFlow(0f)
  val gestureType = MutableStateFlow(GestureType.TWIST)
  val sensitivity = MutableStateFlow(Sensitivity.MEDIUM)
  val swap = MutableStateFlow(false)

  private var loaded = false

  fun load(context: Context) {
    if (loaded) return
    loaded = true
    val p = prefs(context)
    gestureType.value =
        runCatching { GestureType.valueOf(p.getString(KEY_GESTURE, null) ?: "TWIST") }
            .getOrDefault(GestureType.TWIST)
    sensitivity.value =
        runCatching { Sensitivity.valueOf(p.getString(KEY_SENSITIVITY, null) ?: "MEDIUM") }
            .getOrDefault(Sensitivity.MEDIUM)
    swap.value = p.getBoolean(KEY_SWAP, false)
  }

  fun setGestureType(context: Context, type: GestureType) {
    gestureType.value = type
    lastPeak.value = 0f
    prefs(context).edit().putString(KEY_GESTURE, type.name).apply()
  }

  fun setSensitivity(context: Context, s: Sensitivity) {
    sensitivity.value = s
    prefs(context).edit().putString(KEY_SENSITIVITY, s.name).apply()
  }

  fun setSwap(context: Context, value: Boolean) {
    swap.value = value
    prefs(context).edit().putBoolean(KEY_SWAP, value).apply()
  }

  private fun prefs(context: Context) =
      context.applicationContext.getSharedPreferences("clicker", Context.MODE_PRIVATE)

  private const val KEY_GESTURE = "gesture"
  private const val KEY_SENSITIVITY = "sensitivity"
  private const val KEY_SWAP = "swap"
}
