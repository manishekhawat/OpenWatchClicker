package com.openwatchclicker

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.facebook.react.bridge.ReactApplicationContext
import org.json.JSONArray
import org.json.JSONObject

/** React Native (TurboModule) bridge. Spec: specs/NativeOpenWatchClicker.ts */
class ClickerModule(reactContext: ReactApplicationContext) : NativeOpenWatchClickerSpec(reactContext) {

  override fun getName() = NAME

  private val ctx get() = reactApplicationContext

  private fun hasConnectPermission(): Boolean =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
          ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) ==
              PackageManager.PERMISSION_GRANTED

  override fun startService() {
    if (!hasConnectPermission()) {
      ClickerState.error = "Bluetooth permission not granted."
      return
    }
    ClickerState.error = null
    ContextCompat.startForegroundService(ctx, Intent(ctx, ClickerService::class.java))
  }

  override fun stopService() {
    ctx.stopService(Intent(ctx, ClickerService::class.java))
  }

  @SuppressLint("MissingPermission")
  override fun getBondedDevices(): String {
    val arr = JSONArray()
    if (!hasConnectPermission()) return arr.toString()
    val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return arr.toString()
    adapter.bondedDevices?.forEach { d ->
      arr.put(JSONObject().put("name", d.name ?: d.address).put("address", d.address))
    }
    return arr.toString()
  }

  override fun connectHost(address: String) {
    ClickerService.instance?.keyboard?.connect(address)
        ?: run { ClickerState.error = "Start the service first." }
  }

  override fun disconnectHost() {
    ClickerService.instance?.keyboard?.disconnect()
  }

  override fun makeDiscoverable() {
    val intent =
        Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
    val activity = ctx.currentActivity
    if (activity != null) {
      activity.startActivity(intent)
    } else {
      ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }

  override fun sendKey(direction: String) {
    ClickerService.instance?.send(direction, "phone")
        ?: run { ClickerState.error = "Start the service first." }
  }

  override fun getStatus(): String = ClickerState.toJson()

  companion object {
    const val NAME = "NativeOpenWatchClicker"
  }
}
