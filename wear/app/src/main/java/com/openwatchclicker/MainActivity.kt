package com.openwatchclicker

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.ToggleChip

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    WatchState.load(this)
    PhoneLink.refresh(this)
    setContent { MaterialTheme { ClickerScreen() } }
  }

  override fun onResume() {
    super.onResume()
    PhoneLink.refresh(this)
  }
}

@Composable
private fun ClickerScreen() {
  val context = LocalContext.current
  val presenting by WatchState.presenting.collectAsState()
  val worn by WatchState.worn.collectAsState()
  val phone by WatchState.phoneConnected.collectAsState()
  val last by WatchState.lastGesture.collectAsState()
  val peak by WatchState.lastPeak.collectAsState()
  val sensitivity by WatchState.sensitivity.collectAsState()
  val gesture by WatchState.gestureType.collectAsState()
  val trigger = remember(gesture, sensitivity) {
    gesture.createRecognizer {}.also { it.sensitivity = sensitivity }.triggerLevel
  }
  val swap by WatchState.swap.collectAsState()

  val notifPermission =
      rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  LaunchedEffect(Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
  }

  Scaffold(timeText = { TimeText() }) {
    ScalingLazyColumn(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      item {
        val status =
            when {
              !phone -> "Phone not connected"
              worn == false -> "Watch not on wrist — paused"
              presenting -> "Gestures ON"
              else -> "Ready"
            }
        Text(
            status,
            textAlign = TextAlign.Center,
            color = if (!phone || worn == false) Color(0xFFFFB4AB) else Color(0xFF8FE3B0),
            fontSize = 13.sp,
        )
      }
      item {
        ToggleChip(
            modifier = Modifier.fillMaxWidth(),
            checked = presenting,
            onCheckedChange = { on ->
              if (on) GestureService.start(context) else GestureService.stop(context)
            },
            label = { Text("Presentation mode") },
            toggleControl = { Switch(checked = presenting) },
        )
      }
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Button(
              modifier = Modifier.size(56.dp),
              onClick = { PhoneLink.send(context, Direction.PREV) },
          ) {
            Text("◀", fontSize = 20.sp)
          }
          Button(
              modifier = Modifier.size(56.dp),
              onClick = { PhoneLink.send(context, Direction.NEXT) },
          ) {
            Text("▶", fontSize = 20.sp)
          }
        }
      }
      item {
        Chip(
            modifier = Modifier.fillMaxWidth(),
            onClick = { WatchState.setGestureType(context, gesture.next()) },
            label = { Text("Gesture: ${gesture.label}") },
            secondaryLabel = { Text(gesture.hint, maxLines = 2) },
            colors = ChipDefaults.primaryChipColors(),
        )
      }
      item {
        Chip(
            modifier = Modifier.fillMaxWidth(),
            onClick = { WatchState.setSensitivity(context, sensitivity.next()) },
            label = { Text("Sensitivity: ${sensitivity.label}") },
            colors = ChipDefaults.secondaryChipColors(),
        )
      }
      item {
        ToggleChip(
            modifier = Modifier.fillMaxWidth(),
            checked = swap,
            onCheckedChange = { WatchState.setSwap(context, it) },
            label = { Text("Swap directions") },
            toggleControl = { Switch(checked = swap) },
        )
      }
      item {
        Text(
            "Last: ${last ?: "—"}\nPeak: %.1f (trigger %.1f)".format(peak, trigger),
            textAlign = TextAlign.Center,
            fontSize = 11.sp,
            color = Color.LightGray,
        )
      }
    }
  }
}
