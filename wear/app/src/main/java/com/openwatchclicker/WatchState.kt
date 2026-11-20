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
  val sensitivity = MutableStateFlow(WristGestureDetector.Sensitivity.MEDIUM)
  val swap = MutableStateFlow(false)

  private var loaded = false

  fun load(context: Context) {
    if (loaded) return
    loaded = true
    val p = prefs(context)
    sensitivity.value =
        runCatching {
              WristGestureDetector.Sensitivity.valueOf(
                  p.getString(KEY_SENSITIVITY, null) ?: "MEDIUM")
            }
            .getOrDefault(WristGestureDetector.Sensitivity.MEDIUM)
    swap.value = p.getBoolean(KEY_SWAP, false)
  }

  fun setSensitivity(context: Context, s: WristGestureDetector.Sensitivity) {
    sensitivity.value = s
    prefs(context).edit().putString(KEY_SENSITIVITY, s.name).apply()
  }

  fun setSwap(context: Context, value: Boolean) {
    swap.value = value
    prefs(context).edit().putBoolean(KEY_SWAP, value).apply()
  }

  private fun prefs(context: Context) =
      context.applicationContext.getSharedPreferences("clicker", Context.MODE_PRIVATE)

  private const val KEY_SENSITIVITY = "sensitivity"
  private const val KEY_SWAP = "swap"
}
