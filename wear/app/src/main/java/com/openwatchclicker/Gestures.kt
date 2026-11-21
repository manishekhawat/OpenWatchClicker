package com.openwatchclicker

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

enum class Direction {
  NEXT,
  PREV;

  fun flipped() = if (this == NEXT) PREV else NEXT
}

enum class Sensitivity(val label: String) {
  LOW("Low"),
  MEDIUM("Medium"),
  HIGH("High");

  fun next(): Sensitivity = entries[(ordinal + 1) % entries.size]
}

/**
 * Gestures the user can pick from. Watch axes (Android sensor frame, watch on the wrist):
 *   X = along the forearm, Y = across the wrist, Z = out of the watch face.
 */
enum class GestureType(val label: String, val hint: String) {
  TWIST("Wrist twist", "Twist fast, like turning a doorknob"),
  FLICK("Wrist flick", "Palm down: flick hand up or down"),
  SWIPE("Side swipe", "Palm down: swipe hand left or right"),
  DOUBLE_TAP("Tap watch", "Tap watch 2× = next, 3× = prev"),
  PINCH("Pinch (beta)", "Pinch thumb + finger 2× = next, 3× = prev");

  fun next(): GestureType = entries[(ordinal + 1) % entries.size]

  /** Tap-style gestures need the high-rate accelerometer. */
  val usesAccelerometer: Boolean
    get() = this == DOUBLE_TAP || this == PINCH

  fun createRecognizer(onGesture: (Direction) -> Unit): Recognizer =
      when (this) {
        // Forearm rotation (pronation / supination).
        TWIST -> RotationRecognizer(axis = 0, scale = 1.0f, onGesture = onGesture)
        // Wrist bending up/down (flexion / extension).
        FLICK -> RotationRecognizer(axis = 1, scale = 1.0f, onGesture = onGesture)
        // Hand / forearm sweeping sideways with palm down. Bigger, slower movement.
        SWIPE ->
            RotationRecognizer(
                axis = 2, scale = 0.7f, riseMs = 300, dominance = 1.3f, onGesture = onGesture)
        // Finger taps on the watch: clear, sharp spikes.
        DOUBLE_TAP ->
            TapRecognizer(levels = floatArrayOf(8f, 5f, 3f), maxGyro = 2.0f, onGesture = onGesture)
        // Thumb-to-finger pinches: tiny spikes, so the arm must be still.
        PINCH ->
            TapRecognizer(
                levels = floatArrayOf(1.6f, 1.0f, 0.6f), maxGyro = 0.8f, onGesture = onGesture)
      }
}

/** Common base: settings, swap, and a "peak" readout for on-screen tuning. */
abstract class Recognizer(private val onGesture: (Direction) -> Unit) {
  @Volatile var sensitivity = Sensitivity.MEDIUM
  @Volatile var swap = false

  /** Strongest recent movement, in the same units as [triggerLevel]. */
  @Volatile var lastPeak = 0f
    protected set

  abstract val triggerLevel: Float

  open fun onGyro(gx: Float, gy: Float, gz: Float, timeMs: Long) {}

  open fun onAccel(ax: Float, ay: Float, az: Float, timeMs: Long) {}

  abstract fun reset()

  protected fun fire(direction: Direction) = onGesture(if (swap) direction.flipped() else direction)
}

/**
 * Detects a sharp rotation around one axis (twist, flick, swipe).
 *
 * False-trigger protection:
 *  - Spike must be strong (>= triggerLevel rad/s).
 *  - Rotation must be mostly around the chosen axis.
 *  - Spike must rise sharply from a calm moment (within riseMs). Slow, natural
 *    hand movements don't qualify.
 *  - After a gesture: cooldown, and the wrist must go calm again. This also swallows
 *    the return movement back to neutral.
 */
class RotationRecognizer(
    private val axis: Int,
    private val scale: Float,
    private val riseMs: Long = 250,
    private val dominance: Float = 1.5f,
    private val cooldownMs: Long = 900,
    onGesture: (Direction) -> Unit,
) : Recognizer(onGesture) {

  override val triggerLevel: Float
    get() = BASE_RAD_S[sensitivity.ordinal] * scale

  private var lastCalmMs = 0L
  private var lockoutUntilMs = 0L
  private var armed = true
  private var currentPeak = 0f

  override fun reset() {
    lastCalmMs = 0L
    lockoutUntilMs = 0L
    armed = true
    currentPeak = 0f
  }

  override fun onGyro(gx: Float, gy: Float, gz: Float, timeMs: Long) {
    val trigger = triggerLevel
    val magnitude = sqrt(gx * gx + gy * gy + gz * gz)

    if (magnitude < trigger * CALM_FRACTION) {
      lastCalmMs = timeMs
      if (currentPeak > 0f) {
        lastPeak = currentPeak
        currentPeak = 0f
      }
      if (timeMs >= lockoutUntilMs) armed = true
      return
    }

    val main = when (axis) {
      0 -> gx
      1 -> gy
      else -> gz
    }
    val others = when (axis) {
      0 -> max(abs(gy), abs(gz))
      1 -> max(abs(gx), abs(gz))
      else -> max(abs(gx), abs(gy))
    }
    val a = abs(main)
    if (a > currentPeak) currentPeak = a
    if (!armed) return

    if (a >= trigger && a >= dominance * others && timeMs - lastCalmMs <= riseMs) {
      armed = false
      lockoutUntilMs = timeMs + cooldownMs
      fire(if (main > 0) Direction.NEXT else Direction.PREV)
    }
  }

  companion object {
    /** rad/s for Low / Medium / High sensitivity. */
    private val BASE_RAD_S = floatArrayOf(7.0f, 5.0f, 3.5f)
    private const val CALM_FRACTION = 0.35f
  }
}

/**
 * Counts short, sharp accelerometer spikes (taps on the watch, or finger pinches).
 *   2 taps -> NEXT, 3 taps -> PREV, anything else is ignored.
 *
 * The accelerometer is high-pass filtered so gravity and slow arm motion drop out;
 * only sudden jolts remain. Taps only count while the arm is fairly still (gyro), so
 * walking and gesturing don't register.
 */
class TapRecognizer(
    /** m/s² of filtered jolt needed, for Low / Medium / High sensitivity. */
    private val levels: FloatArray,
    /** Max arm rotation (rad/s) allowed while tapping. */
    private val maxGyro: Float,
    private val minGapMs: Long = 90,
    private val maxGapMs: Long = 450,
    private val cooldownMs: Long = 800,
    onGesture: (Direction) -> Unit,
) : Recognizer(onGesture) {

  override val triggerLevel: Float
    get() = levels[sensitivity.ordinal]

  private var initialized = false
  private var lpX = 0f
  private var lpY = 0f
  private var lpZ = 0f
  private var lastSampleMs = 0L
  private var gyroLevel = 0f
  private var tapCount = 0
  private var lastTapMs = 0L
  private var lockoutUntilMs = 0L
  private var peakAtMs = 0L

  override fun reset() {
    initialized = false
    tapCount = 0
    lastTapMs = 0L
    lockoutUntilMs = 0L
    gyroLevel = 0f
  }

  override fun onGyro(gx: Float, gy: Float, gz: Float, timeMs: Long) {
    // Fast-attack, slow-decay level of arm rotation.
    gyroLevel = max(sqrt(gx * gx + gy * gy + gz * gz), gyroLevel * 0.9f)
  }

  override fun onAccel(ax: Float, ay: Float, az: Float, timeMs: Long) {
    if (!initialized) {
      lpX = ax
      lpY = ay
      lpZ = az
      lastSampleMs = timeMs
      initialized = true
      return
    }
    val dt = ((timeMs - lastSampleMs).coerceIn(1, 50)) / 1000f
    lastSampleMs = timeMs
    val alpha = dt / (LOW_PASS_TAU_S + dt)
    lpX += alpha * (ax - lpX)
    lpY += alpha * (ay - lpY)
    lpZ += alpha * (az - lpZ)
    val hx = ax - lpX
    val hy = ay - lpY
    val hz = az - lpZ
    val jolt = sqrt(hx * hx + hy * hy + hz * hz)

    if (jolt > lastPeak || timeMs - peakAtMs > 1500) {
      lastPeak = jolt
      peakAtMs = timeMs
    }

    // Ignore everything during cooldown — this also hides our own vibration feedback.
    if (timeMs < lockoutUntilMs) {
      tapCount = 0
      return
    }

    // Tap sequence finished?
    if (tapCount > 0 && timeMs - lastTapMs > maxGapMs) {
      val count = tapCount
      tapCount = 0
      when (count) {
        2 -> fireAndLock(Direction.NEXT, timeMs)
        3 -> fireAndLock(Direction.PREV, timeMs)
      }
      return
    }

    if (jolt >= triggerLevel && gyroLevel <= maxGyro && timeMs - lastTapMs >= minGapMs) {
      tapCount++
      lastTapMs = timeMs
      if (tapCount > 3) tapCount = 4 // too many taps: will be ignored
    }
  }

  private fun fireAndLock(direction: Direction, timeMs: Long) {
    lockoutUntilMs = timeMs + cooldownMs
    fire(direction)
  }

  companion object {
    private const val LOW_PASS_TAU_S = 0.03f
  }
}
