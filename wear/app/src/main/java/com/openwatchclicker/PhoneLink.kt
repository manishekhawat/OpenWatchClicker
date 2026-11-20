package com.openwatchclicker

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.google.android.gms.wearable.Wearable

/** Sends slide commands to the phone app and gives haptic feedback. */
object PhoneLink {
  private const val PATH_NEXT = "/clicker/next"
  private const val PATH_PREV = "/clicker/prev"

  @Volatile private var nodeIds: List<String> = emptyList()

  /** Refreshes the list of connected phones. Called on start and periodically. */
  fun refresh(context: Context, then: (() -> Unit)? = null) {
    Wearable.getNodeClient(context.applicationContext)
        .connectedNodes
        .addOnSuccessListener { nodes ->
          nodeIds = nodes.map { it.id }
          WatchState.phoneConnected.value = nodes.isNotEmpty()
          then?.invoke()
        }
        .addOnFailureListener {
          nodeIds = emptyList()
          WatchState.phoneConnected.value = false
          then?.invoke()
        }
  }

  fun send(context: Context, direction: WristGestureDetector.Direction) {
    vibrate(context, direction)
    WatchState.lastGesture.value = if (direction == WristGestureDetector.Direction.NEXT) "Next ▶" else "◀ Prev"
    val path = if (direction == WristGestureDetector.Direction.NEXT) PATH_NEXT else PATH_PREV
    val client = Wearable.getMessageClient(context.applicationContext)
    val doSend = { nodeIds.forEach { id -> client.sendMessage(id, path, ByteArray(0)) } }
    if (nodeIds.isEmpty()) refresh(context) { doSend() } else doSend()
  }

  /** NEXT = one short buzz, PREV = two short buzzes. You can feel which way you went. */
  private fun vibrate(context: Context, direction: WristGestureDetector.Direction) {
    val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          context.getSystemService(VibratorManager::class.java)!!.defaultVibrator
        } else {
          @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)!!
        }
    val effect =
        if (direction == WristGestureDetector.Direction.NEXT) {
          VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE)
        } else {
          VibrationEffect.createWaveform(longArrayOf(0, 40, 70, 40), -1)
        }
    vibrator.vibrate(effect)
  }
}
