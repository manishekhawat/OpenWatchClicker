package com.openwatchclicker

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.Executors

/**
 * Makes the phone appear to a laptop as a standard Bluetooth keyboard
 * (Bluetooth HID Device profile, Android 9+), and sends arrow-key presses.
 *
 * Arrow keys work in PowerPoint, Google Slides, Keynote, Canva, PDF viewers, etc.
 */
@SuppressLint("MissingPermission") // BLUETOOTH_CONNECT is requested by the JS layer before start.
class HidKeyboard(private val context: Context) {

  enum class Key(val usage: Byte) {
    RIGHT_ARROW(0x4F),
    LEFT_ARROW(0x50),
  }

  private val adapter: BluetoothAdapter? =
      context.getSystemService(BluetoothManager::class.java)?.adapter
  private val executor = Executors.newSingleThreadExecutor()
  private val main = Handler(Looper.getMainLooper())
  private val prefs = context.getSharedPreferences("clicker", Context.MODE_PRIVATE)

  private var hid: BluetoothHidDevice? = null
  private var host: BluetoothDevice? = null

  fun start() {
    val a = adapter
    if (a == null) {
      ClickerState.error = "This phone has no Bluetooth adapter."
      return
    }
    if (!a.isEnabled) {
      ClickerState.error = "Bluetooth is off. Turn it on and restart the service."
      return
    }
    if (hid != null) return
    val ok = a.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE)
    if (!ok) ClickerState.error = "This phone does not support acting as a Bluetooth keyboard."
  }

  fun stop() {
    try {
      host?.let { hid?.disconnect(it) }
      hid?.unregisterApp()
      hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
    } catch (e: Exception) {
      Log.w(TAG, "stop", e)
    }
    hid = null
    host = null
    ClickerState.keyboardRegistered = false
    ClickerState.hostName = null
    ClickerState.hostAddress = null
  }

  fun connect(address: String) {
    val h = hid
    if (h == null) {
      ClickerState.error = "Keyboard not ready yet. Wait a second and try again."
      return
    }
    try {
      val device = adapter?.getRemoteDevice(address) ?: return
      prefs.edit().putString(PREF_LAST_HOST, address).apply()
      h.connect(device)
    } catch (e: IllegalArgumentException) {
      ClickerState.error = "Invalid device address."
    }
  }

  fun disconnect() {
    host?.let { hid?.disconnect(it) }
  }

  /** Presses and releases a key. Returns false if no laptop is connected. */
  fun press(key: Key): Boolean {
    val h = hid ?: return false
    val d = host ?: return false
    // Boot keyboard report: [modifiers, reserved, key1..key6]
    val down = byteArrayOf(0, 0, key.usage, 0, 0, 0, 0, 0)
    val up = ByteArray(8)
    val sent = h.sendReport(d, REPORT_ID, down)
    main.postDelayed({ hid?.sendReport(d, REPORT_ID, up) }, 30)
    return sent
  }

  private val serviceListener =
      object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
          if (profile != BluetoothProfile.HID_DEVICE) return
          val h = proxy as BluetoothHidDevice
          hid = h
          val sdp =
              BluetoothHidDeviceAppSdpSettings(
                  "OpenWatchClicker",
                  "Presentation remote",
                  "OpenWatchClicker",
                  BluetoothHidDevice.SUBCLASS1_KEYBOARD,
                  KEYBOARD_DESCRIPTOR,
              )
          val ok = h.registerApp(sdp, null, null, executor, callback)
          if (!ok) ClickerState.error = "Could not register as a keyboard. Is another keyboard app active?"
        }

        override fun onServiceDisconnected(profile: Int) {
          hid = null
          host = null
          ClickerState.keyboardRegistered = false
          ClickerState.hostName = null
          ClickerState.hostAddress = null
        }
      }

  private val callback =
      object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
          ClickerState.keyboardRegistered = registered
          if (!registered) return
          ClickerState.error = null
          // Reconnect to the laptop used last time, if any.
          val target =
              pluggedDevice
                  ?: prefs.getString(PREF_LAST_HOST, null)?.let {
                    try {
                      adapter?.getRemoteDevice(it)
                    } catch (_: Exception) {
                      null
                    }
                  }
          target?.let { hid?.connect(it) }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
          when (state) {
            BluetoothProfile.STATE_CONNECTED -> {
              host = device
              ClickerState.hostName = device.name ?: device.address
              ClickerState.hostAddress = device.address
              ClickerState.error = null
            }
            BluetoothProfile.STATE_DISCONNECTED -> {
              if (host?.address == device.address) {
                host = null
                ClickerState.hostName = null
                ClickerState.hostAddress = null
              }
            }
          }
        }
      }

  companion object {
    private const val TAG = "HidKeyboard"
    private const val PREF_LAST_HOST = "last_host"
    private const val REPORT_ID = 1

    /** Standard 8-byte boot keyboard, report ID 1. */
    private val KEYBOARD_DESCRIPTOR =
        byteArrayOf(
            0x05, 0x01, // Usage Page (Generic Desktop)
            0x09, 0x06, // Usage (Keyboard)
            0xA1.toByte(), 0x01, // Collection (Application)
            0x85.toByte(), 0x01, //   Report ID (1)
            0x05, 0x07, //   Usage Page (Key Codes)
            0x19, 0xE0.toByte(), //   Usage Minimum (224)
            0x29, 0xE7.toByte(), //   Usage Maximum (231)
            0x15, 0x00, //   Logical Minimum (0)
            0x25, 0x01, //   Logical Maximum (1)
            0x75, 0x01, //   Report Size (1)
            0x95.toByte(), 0x08, //   Report Count (8)
            0x81.toByte(), 0x02, //   Input (Data, Variable, Absolute) — modifiers
            0x95.toByte(), 0x01, //   Report Count (1)
            0x75, 0x08, //   Report Size (8)
            0x81.toByte(), 0x01, //   Input (Constant) — reserved byte
            0x95.toByte(), 0x06, //   Report Count (6)
            0x75, 0x08, //   Report Size (8)
            0x15, 0x00, //   Logical Minimum (0)
            0x25, 0x65, //   Logical Maximum (101)
            0x05, 0x07, //   Usage Page (Key Codes)
            0x19, 0x00, //   Usage Minimum (0)
            0x29, 0x65, //   Usage Maximum (101)
            0x81.toByte(), 0x00, //   Input (Data, Array) — key array
            0xC0.toByte(), // End Collection
        )
  }
}
