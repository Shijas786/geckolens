package com.geckolens.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.geckolens.R
import com.geckolens.data.SOL_MINT
import com.geckolens.ui.theme.*
import com.geckolens.util.parseMint
import com.geckolens.util.QrGenerator
import kotlinx.coroutines.launch
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors

private val quickAudits = listOf(
    Triple("BONK", "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", "28600/small/bonk.jpg"),
    Triple("JUP", "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", "34188/small/jup.png"),
    Triple("WIF", "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm", "33566/small/dogwifhat.jpg"),
    Triple("USDY", "A1KLoBrKBde8Ty9qtNQUtq3C2ortoC3u7twggz7sEto6", "31700/small/usdy_%281%29.png"),
    Triple("SOL", SOL_MINT, "21629/small/solana.jpg"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LensScreen(modifier: Modifier, open: (String) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var mint by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val parsed = QrGenerator.readMint(context.contentResolver, uri)
            if (parsed != null) open(parsed) else problem = "No Solana mint QR found in that image."
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LazyColumn(modifier.imePadding(), contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { RouteHeader("Check any token", "Scan or paste a Solana mint. We’ll show other listings with the same ticker.", R.drawable.scope) }
        item {
            Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(261.dp).clip(RoundedCornerShape(26.dp)).background(Elevated), contentAlignment = Alignment.Center) {
                if (allowed) {
                    CameraPreview({ scanned ->
                        val parsed = parseMint(scanned)
                        if (parsed == null) problem = "That QR does not contain a Solana token mint."
                        else open(parsed)
                    }, { problem = "Camera unavailable. Paste a mint or use Quick Audit." })
                    Reticle()
                    Pip(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(52.dp), searching = true)
                } else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(155.dp), contentAlignment = Alignment.Center) {
                        Reticle()
                        Pip(Modifier.size(119.dp), searching = true)
                    }
                    SpringButton(onClick = { permission.launch(Manifest.permission.CAMERA) }) {
                        Icon(Icons.Outlined.QrCodeScanner, null, Modifier.size(18.dp))
                        Text("  Enable camera")
                    }
                    Text("Camera access is optional", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                problem?.let { Text(it, color = CautionAmber) }
                OutlinedTextField(mint, { mint = it; problem = null }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Paste mint address") })
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.weight(1f)) {
                        Text("QR from photo")
                    }
                    SpringButton(onClick = {
                        val parsed = parseMint(mint)
                        if (parsed == null) problem = "Enter a valid Solana mint address." else open(parsed)
                    }, enabled = mint.isNotBlank(), modifier = Modifier.weight(1f)) { Text("Check mint") }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Try a ticker mix-up", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "JUP" to "JUPrJXKV6MyLkbFgZMDXPn7mYR4yqMNn5Pwg27zcyyG",
                        "WIF" to "FXY7wYo5N5BhXFsJ8izNgiScQatuUgHHbdgbvLfppump",
                        "BONK" to "BonkUg9t46HnxF4erZzmnB4Ae6oEcDS4V66zqUoUhwWY",
                    ).forEach { (symbol, address) ->
                        OutlinedButton(onClick = { open(address) }, modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp)) { Text("$symbol  →") }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text("Quick audit", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quickAudits.forEach { (symbol, address, logo) ->
                        Row(Modifier.clip(CircleShape).background(Elevated).clickable { open(address) }
                            .padding(start = 7.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            TokenMark(address, symbol, "https://coin-images.coingecko.com/coins/images/$logo", Modifier.size(30.dp))
                            Text("  $symbol", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPreview(onCode: (String) -> Unit, onError: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val currentCode by rememberUpdatedState(onCode)
    val currentError by rememberUpdatedState(onError)
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    AndroidView({ previewView }, Modifier.fillMaxSize())
    DisposableEffect(owner, previewView) {
        val main = ContextCompat.getMainExecutor(context)
        val executor = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(context)
        val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        var provider: ProcessCameraProvider? = null
        var disposed = false
        var lastCode: String? = null
        var lastRead = 0L
        analysis.setAnalyzer(executor) { image ->
            val result = try { decode(image) } finally { image.close() }
            if (result != null && (result != lastCode || android.os.SystemClock.elapsedRealtime() - lastRead > 2500)) {
                lastRead = android.os.SystemClock.elapsedRealtime()
                lastCode = result
                main.execute { if (!disposed) currentCode(result) }
            }
        }
        future.addListener({
            if (!disposed) runCatching {
                future.get().also {
                    provider = it
                    it.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
            }.onFailure { currentError() }
        }, main)
        onDispose {
            disposed = true
            analysis.clearAnalyzer()
            provider?.unbind(preview, analysis)
            executor.shutdown()
        }
    }
}

private fun decode(image: ImageProxy): String? = runCatching {
    val plane = image.planes.first()
    val source = plane.buffer
    val width = image.width
    val height = image.height
    val luminance = ByteArray(width * height) { index ->
        source.get(index / width * plane.rowStride + index % width * plane.pixelStride)
    }
    val frame = PlanarYUVLuminanceSource(luminance, width, height, 0, 0, width, height, false)
    QRCodeReader().decode(BinaryBitmap(HybridBinarizer(frame))).text
}.getOrNull()

@Composable
private fun Reticle() {
    val animation = rememberInfiniteTransition(label = "scan")
    val sweep = animation.animateFloat(0f, 360f, infiniteRepeatable(tween(3100, easing = LinearEasing)), label = "Sweep angle")
    val pulse = animation.animateFloat(.48f, 1f, infiniteRepeatable(tween(950), RepeatMode.Reverse), label = "Corner glow")
    Canvas(Modifier.size(155.dp)) {
        val edge = 23.dp.toPx()
        val stroke = 3.dp.toPx()
        val radius = size.minDimension * .43f
        val bounds = Size(radius * 2, radius * 2)
        val top = center - Offset(radius, radius)
        drawCircle(SolanaMint.copy(alpha = .22f), radius, style = Stroke(1.dp.toPx()))
        drawArc(Brush.sweepGradient(listOf(SolanaMint.copy(alpha = .28f), SolanaMint.copy(alpha = .04f),
            SolanaMint.copy(alpha = .28f)), center), sweep.value - 55f, 55f, true, top, bounds)
        val angle = Math.toRadians(sweep.value.toDouble())
        val end = center + Offset(kotlin.math.cos(angle).toFloat() * radius, kotlin.math.sin(angle).toFloat() * radius)
        drawLine(Brush.linearGradient(listOf(SolanaMint.copy(alpha = .25f), SolanaMint), center, end), center, end, 2.dp.toPx())
        listOf(Offset.Zero to Offset(1f, 1f), Offset(size.width, 0f) to Offset(-1f, 1f),
            Offset(0f, size.height) to Offset(1f, -1f), Offset(size.width, size.height) to Offset(-1f, -1f)).forEach { (point, direction) ->
            val color = SolanaMint.copy(alpha = pulse.value)
            drawLine(color, point, point + Offset(edge * direction.x, 0f), stroke)
            drawLine(color, point, point + Offset(0f, edge * direction.y), stroke)
        }
    }
}
