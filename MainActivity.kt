package com.poseframe

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContent {
      MaterialTheme(darkColorScheme(primary = Color(0xFFD5D5D5), onPrimary = Color(0xFF090909))) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF090909), contentColor = Color(0xFFF5F5F5)) {
          val context = LocalContext.current
          var granted by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
          val ask = rememberLauncherForActivityResult(RequestPermission()) { granted = it }
          LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
          if (granted) CameraScreen() else Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            Text("POSEFRAME needs your camera.")
            Button({ ask.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            Text("If nothing happens, allow it in phone Settings, then reopen.", color = Color(0xFF888888))
          }
        }
      }
    }
  }
}
