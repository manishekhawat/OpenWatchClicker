package com.openwatchclicker

import org.json.JSONObject

/** Shared, thread-safe-enough snapshot of what the native side is doing. Read by the JS UI. */
object ClickerState {
  @Volatile var serviceRunning = false
  @Volatile var keyboardRegistered = false
  @Volatile var hostName: String? = null
  @Volatile var hostAddress: String? = null
  @Volatile var watchName: String? = null
  @Volatile var lastCommand: String? = null
  @Volatile var lastCommandAt: Long = 0L
  @Volatile var lastCommandSource: String? = null
  @Volatile var error: String? = null

  fun toJson(): String =
      JSONObject()
          .put("serviceRunning", serviceRunning)
          .put("keyboardRegistered", keyboardRegistered)
          .put("hostName", hostName ?: JSONObject.NULL)
          .put("hostAddress", hostAddress ?: JSONObject.NULL)
          .put("watchName", watchName ?: JSONObject.NULL)
          .put("lastCommand", lastCommand ?: JSONObject.NULL)
          .put("lastCommandAt", lastCommandAt)
          .put("lastCommandSource", lastCommandSource ?: JSONObject.NULL)
          .put("error", error ?: JSONObject.NULL)
          .toString()

  fun reset() {
    serviceRunning = false
    keyboardRegistered = false
    hostName = null
    hostAddress = null
    watchName = null
  }
}
