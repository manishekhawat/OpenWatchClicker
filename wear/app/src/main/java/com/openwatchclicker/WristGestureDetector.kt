package com.openwatchclicker

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Detects a quick wrist twist (forearm rotation) from gyroscope samples.
 *
 * On a wrist-worn watch the device X axis runs along the forearm, so a twist shows
 * up as a sharp spike in gyro X. Its sign tells us which way you twisted:
 *   one way  -> NEXT,  the other way -> PREV   (use `swap` if it feels backwards,
 *   e.g. when the watch is on the right wrist).
 *
 * False-trigger protection (people move their hands a lot while presenting):
 *  - Spike must be strong (>= triggerThreshold rad/s).
 *  - Rotation must be mostly around the forearm (X dominates Y and Z).
 *  - Spike must rise sharply: within RISE_MS of the last "calm" sample.
 *    Slow, natural hand movements don't qualify.
 *  - After a gesture: COOLDOWN_MS lockout, and the wrist must go calm again before
 *    the next gesture. This also swallows the return twist back to neutral.
 */
class WristGestureDetector(private val onGesture: (Direction) -> Unit) {

  enum class Direction { NEXT, PREV }

  /** rad/s; lower = more sensitive. */
  @Volatile var triggerThreshold = Sensitivity.MEDIUM.threshold
  @Volatile var swap = false

  /** Strongest forearm rotation of the most recent movement — shown on screen for tuning. */
  @Volatile var lastPeak = 0f
    private set

  private var lastCalmMs = 0L
  private var lockoutUntilMs = 0L
  private var armed = true
  private var currentPeak = 0f

  fun reset() {
    lastCalmMs = 0L
    lockoutUntilMs = 0L
    armed = true
    currentPeak = 0f
  }

  fun onGyro(gx: Float, gy: Float, gz: Float, timeMs: Long) {
    val magnitude = sqrt(gx * gx + gy * gy + gz * gz)
    val calmFloor = triggerThreshold * CALM_FRACTION

    if (magnitude < calmFloor) {
      lastCalmMs = timeMs
      if (currentPeak > 0f) {
        lastPeak = currentPeak
        currentPeak = 0f
      }
      if (timeMs >= lockoutUntilMs) armed = true
      return
    }

    val ax = abs(gx)
    if (ax > currentPeak) currentPeak = ax
    if (!armed) return

    val strongEnough = ax >= triggerThreshold
    val aroundForearm = ax >= DOMINANCE * max(abs(gy), abs(gz))
    val sharp = timeMs - lastCalmMs <= RISE_MS

    if (strongEnough && aroundForearm && sharp) {
      armed = false
      lockoutUntilMs = timeMs + COOLDOWN_MS
      var dir = if (gx > 0) Direction.NEXT else Direction.PREV
      if (swap) dir = if (dir == Direction.NEXT) Direction.PREV else Direction.NEXT
      onGesture(dir)
    }
  }

  enum class Sensitivity(val label: String, val threshold: Float) {
    LOW("Low", 7.0f),
    MEDIUM("Medium", 5.0f),
    HIGH("High", 3.5f);

    fun next(): Sensitivity = entries[(ordinal + 1) % entries.size]
  }

  companion object {
    private const val CALM_FRACTION = 0.35f
    private const val DOMINANCE = 1.5f
    private const val RISE_MS = 250L
    private const val COOLDOWN_MS = 900L
  }
}
