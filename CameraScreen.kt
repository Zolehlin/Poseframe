package com.poseframe

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*

@Composable
fun CameraScreen() {
  val context = LocalContext.current
  val view = LocalView.current
  val owner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()
  val prefs = remember { context.getSharedPreferences("pf", Context.MODE_PRIVATE) }
  val controller = remember { LifecycleCameraController(context) }
  var ready by remember { mutableStateOf(false) }
  var front by remember { mutableStateOf(false) }
  var flash by remember { mutableStateOf(false) }
  var timer by remember { mutableIntStateOf(0) }
  var countdown by remember { mutableIntStateOf(0) }
  var busy by remember { mutableStateOf(false) }
  var zoom by remember { mutableFloatStateOf(0f) }
  var message by remember { mutableStateOf("") }
  var lastPhoto by remember { mutableStateOf<Uri?>(null) }
  var reference by remember { mutableStateOf(prefs.getString("ref", null)?.let(Uri::parse)) }
  var image by remember { mutableStateOf<ImageBitmap?>(null) }
  var opacity by remember { mutableFloatStateOf(0.5f) }
  var visible by remember { mutableStateOf(true) }
  var offset by remember { mutableStateOf(Offset.Zero) }
  var scale by remember { mutableFloatStateOf(1f) }
  var angle by remember { mutableFloatStateOf(0f) }
  fun reset() { offset = Offset.Zero; scale = 1f; angle = 0f }

  LaunchedEffect(Unit) {
    controller.bindToLifecycle(owner)
    controller.initializationFuture.addListener({
      try { controller.initializationFuture.get(); ready = true }
      catch (e: Exception) { message = "Camera unavailable" }
    }, context.mainExecutor)
  }
  LaunchedEffect(front, ready) {
    if (ready) {
      val wanted = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
      if (controller.hasCamera(wanted)) controller.cameraSelector = wanted else message = "Camera unavailable"
      zoom = 0f; controller.setLinearZoom(0f)
    }
  }
  LaunchedEffect(reference) {
    image = reference?.let { uri ->
      withContext(Dispatchers.IO) {
        runCatching {
          ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            val largest = maxOf(info.size.width, info.size.height)
            d.setTargetSampleSize(maxOf(1, largest / 2048))
          }.asImageBitmap()
        }.getOrNull()
      }
    }
  }
  val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
    if (uri != null) {
      runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
      prefs.edit().putString("ref", uri.toString()).apply()
      reference = uri; visible = true; reset()
    }
  }
  fun capture() {
    if (!ready || busy) return
    busy = true
    scope.launch {
      for (s in timer downTo 1) { countdown = s; delay(1000) }
      countdown = 0
      controller.imageCaptureFlashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
      val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "POSEFRAME_${System.currentTimeMillis()}")
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/POSEFRAME")
      }
      val options = ImageCapture.OutputFileOptions.Builder(context.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values).build()
      runCatching {
        controller.takePicture(options, context.mainExecutor, object : ImageCapture.OnImageSavedCallback {
          override fun onImageSaved(result: ImageCapture.OutputFileResults) { lastPhoto = result.savedUri; message = "Saved"; busy = false }
          override fun onError(e: ImageCaptureException) { message = "Capture failed"; busy = false }
        })
      }.onFailure { message = "Capture failed"; busy = false }
    }
  }
  fun open(action: String) {
    val uri = lastPhoto ?: return
    val intent = if (action == Intent.ACTION_SEND)
      Intent.createChooser(Intent(action).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share")
      else Intent(action).setDataAndType(uri, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(intent) }.onFailure { message = "No app found" }
  }

  Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
      Text("  POSEFRAME", letterSpacing = androidx.compose.ui.unit.TextUnit(4f, androidx.compose.ui.unit.TextUnitType.Sp))
      Row {
        if (ready && !front && controller.cameraInfo?.hasFlashUnit() == true) TextButton({ flash = !flash }) { Text(if (flash) "Flash on" else "Flash off") }
        TextButton({ timer = when (timer) { 0 -> 3; 3 -> 5; 5 -> 10; else -> 0 } }) { Text(if (timer == 0) "Timer off" else "${timer}s") }
      }
    }
    Box(Modifier.weight(1f), Alignment.Center) {
      Box(Modifier.aspectRatio(3f / 4f).clipToBounds(), Alignment.Center) {
        AndroidView({ PreviewView(it).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FIT_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }, Modifier.fillMaxSize())
        val bitmap = image
        if (bitmap != null && visible) {
          Image(bitmap, "Reference", Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, rotationZ = angle, translationX = offset.x, translationY = offset.y), contentScale = ContentScale.Fit, alpha = opacity)
          Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectTransformGestures { _, pan, z, r -> offset += pan; scale = (scale * z).coerceIn(0.2f, 5f); angle += r }
          })
        }
        if (countdown > 0) Text("$countdown", style = MaterialTheme.typography.displayLarge)
      }
    }
    Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      if (image != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Slider(opacity, { opacity = it }, Modifier.weight(1f))
          Text(" ${(opacity * 100).toInt()}%")
        }
        Row {
          TextButton({ visible = !visible }) { Text(if (visible) "Hide" else "Show") }
          TextButton({ reset() }) { Text("Reset") }
          TextButton({ reference = null; prefs.edit().remove("ref").apply() }) { Text("Remove") }
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Zoom ")
        Slider(zoom, { zoom = it; controller.setLinearZoom(it) }, enabled = ready)
      }
      Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        TextButton({ picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) { Text("Reference") }
        Box(Modifier.size(76.dp).border(3.dp, Color(0xFF333333), CircleShape).padding(8.dp)
          .background(if (busy) Color(0xFF888888) else Color(0xFFD5D5D5), CircleShape)
          .clickable(enabled = ready && !busy, onClickLabel = "Take photo") { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); capture() })
        TextButton({ front = !front }, enabled = !busy) { Text("Flip") }
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(message, color = Color(0xFF888888))
        if (lastPhoto != null) {
          TextButton({ open(Intent.ACTION_VIEW) }) { Text("Open") }
          TextButton({ open(Intent.ACTION_SEND) }) { Text("Share") }
        }
      }
    }
  }
}
