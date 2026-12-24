/**
 * QR code scanning from the camera and from an image file.
 * A decoded payload is handed back as plain text for the
 * import flow to parse.
 */
package com.pira.veloce

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

private fun qrReader(): MultiFormatReader =
    MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
            )
        )
    }

/** Decode a QR code from an image the user picked; null when none is found. */
fun decodeQrImage(context: Context, uri: Uri): String? =
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
        val options =
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            }
        val bitmap =
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@runCatching null
        try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
            val reader = qrReader()
            for (candidate in listOf(source, source.invert())) {
                for (binarizer in
                    listOf(HybridBinarizer(candidate), GlobalHistogramBinarizer(candidate))) {
                    val text =
                        runCatching { reader.decodeWithState(BinaryBitmap(binarizer)).text }
                            .getOrNull()
                    reader.reset()
                    if (!text.isNullOrBlank()) return@runCatching text.trim()
                }
            }
            null
        } finally {
            bitmap.recycle()
        }
    }
        .getOrNull()

/** Camera QR scanner dialog; returns the decoded text. */
@Composable
fun QrScannerDialog(
    onResult: (String) -> Unit,
    onDismiss: () -> Unit,
    onError: () -> Unit,
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            granted = it
        }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }
    var preview by remember { mutableStateOf<TextureView?>(null) }
    DisposableEffect(granted, preview) {
        val view = preview
        if (granted && view != null) {
            val camera = QrCamera(context, view, onResult, onError)
            camera.start()
            onDispose { camera.close() }
        } else {
            onDispose {}
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.widthIn(max = 510.dp)
                .fillMaxWidth()
                .padding(16.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Panel)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr(LocalLang.current, "Scan QR code"),
                    fontSize = 24.sp,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, tr(LocalLang.current, "Close"))
                }
            }
            if (granted) {
                Box(
                    Modifier.fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(androidx.compose.ui.graphics.Color.Black)
                ) {
                    AndroidView(
                        factory = { TextureView(it).also { view -> preview = view } },
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    )
                }
                Text(tr(LocalLang.current, "Point the camera at a QR code"), color = Mist)
            } else {
                Text(
                    tr(
                        LocalLang.current,
                        "Camera permission is needed to scan a QR code.",
                    ),
                    color = Mist,
                )
                Button(
                    onClick = { permission.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(tr(LocalLang.current, "Allow camera"))
                }
            }
        }
    }
}

private class QrCamera(
    private val context: Context,
    private val view: TextureView,
    private val onResult: (String) -> Unit,
    private val onError: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("veloce-qr")
    private var handler: Handler? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var images: ImageReader? = null
    private var surface: Surface? = null
    private var texture: SurfaceTexture? = null
    private var previewSize = Size(1280, 720)
    private var sensorOrientation = 90
    private val reader = qrReader()
    private val delivered = AtomicBoolean(false)
    private val failed = AtomicBoolean(false)
    private val decoding = AtomicBoolean(false)
    @Volatile private var closed = false
    private var lastDecode = 0L

    fun start() {
        thread.start()
        handler = Handler(thread.looper)
        if (view.isAvailable) {
            open(view.surfaceTexture)
        } else {
            view.surfaceTextureListener =
                object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surfaceTexture: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) = open(surfaceTexture)

                    override fun onSurfaceTextureSizeChanged(
                        surfaceTexture: SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) = configureTransform(width, height)

                    override fun onSurfaceTextureDestroyed(
                        surfaceTexture: SurfaceTexture
                    ): Boolean {
                        close()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {}
                }
        }
    }

    private fun fail() {
        if (failed.compareAndSet(false, true) && !delivered.get()) {
            main.post { onError() }
        }
    }

    private fun chooseSize(sizes: Array<Size>?): Size {
        if (sizes.isNullOrEmpty()) return Size(1280, 720)
        val capped = sizes.filter { it.width <= 1280 && it.height <= 1280 }
        return (capped.ifEmpty { sizes.toList() }).maxByOrNull { it.width * it.height }
            ?: Size(1280, 720)
    }

    private fun open(surfaceTexture: SurfaceTexture?) {
        if (surfaceTexture == null || closed) return
        texture = surfaceTexture
        runCatching {
                val manager =
                    context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id =
                    manager.cameraIdList.firstOrNull {
                        manager
                            .getCameraCharacteristics(it)
                            .get(CameraCharacteristics.LENS_FACING) ==
                            CameraCharacteristics.LENS_FACING_BACK
                    } ?: manager.cameraIdList.firstOrNull()
                if (id == null) {
                    fail()
                    return
                }
                val characteristics = manager.getCameraCharacteristics(id)
                sensorOrientation =
                    characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
                val map =
                    characteristics.get(
                        CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
                    )
                previewSize = chooseSize(map?.getOutputSizes(SurfaceTexture::class.java))
                val analysis = chooseSize(map?.getOutputSizes(ImageFormat.YUV_420_888))
                surfaceTexture.setDefaultBufferSize(previewSize.width, previewSize.height)
                configureTransform(view.width, view.height)
                images =
                    ImageReader.newInstance(
                        analysis.width,
                        analysis.height,
                        ImageFormat.YUV_420_888,
                        2,
                    )
                        .apply {
                            setOnImageAvailableListener(
                                { reader ->
                                    val image = reader.acquireLatestImage()
                                    if (image != null) {
                                        try {
                                            decode(image)
                                        } finally {
                                            image.close()
                                        }
                                    }
                                },
                                handler,
                            )
                        }
                manager.openCamera(
                    id,
                    object : CameraDevice.StateCallback() {
                        override fun onOpened(camera: CameraDevice) {
                            if (closed) {
                                camera.close()
                                return
                            }
                            device = camera
                            createSession(camera)
                        }

                        override fun onDisconnected(camera: CameraDevice) {
                            camera.close()
                            if (device === camera) device = null
                        }

                        override fun onError(camera: CameraDevice, error: Int) {
                            camera.close()
                            if (device === camera) device = null
                            if (!closed) fail()
                        }
                    },
                    handler,
                )
            }
            .onFailure { if (!closed) fail() }
    }

    private fun createSession(camera: CameraDevice) {
        val target = texture ?: return
        val previewSurface = Surface(target)
        surface = previewSurface
        val analysisSurface = images?.surface ?: return
        runCatching {
                camera.createCaptureSession(
                    listOf(previewSurface, analysisSurface),
                    object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(captureSession: CameraCaptureSession) {
                            if (closed) {
                                captureSession.close()
                                return
                            }
                            session = captureSession
                            runCatching {
                                    val request =
                                        camera
                                            .createCaptureRequest(
                                                CameraDevice.TEMPLATE_PREVIEW
                                            )
                                            .apply {
                                                addTarget(previewSurface)
                                                addTarget(analysisSurface)
                                                set(
                                                    CaptureRequest.CONTROL_AF_MODE,
                                                    CaptureRequest
                                                        .CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                                                )
                                                set(
                                                    CaptureRequest.CONTROL_AE_MODE,
                                                    CaptureRequest.CONTROL_AE_MODE_ON,
                                                )
                                            }
                                    captureSession.setRepeatingRequest(
                                        request.build(),
                                        null,
                                        handler,
                                    )
                                }
                                .onFailure { if (!closed) fail() }
                        }

                        override fun onConfigureFailed(
                            captureSession: CameraCaptureSession
                        ) {
                            captureSession.close()
                            if (!closed) fail()
                        }
                    },
                    handler,
                )
            }
            .onFailure { if (!closed) fail() }
    }

    private fun configureTransform(viewWidth: Int, viewHeight: Int) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        val rotation =
            when (view.display?.rotation) {
                Surface.ROTATION_90 -> 90
                Surface.ROTATION_180 -> 180
                Surface.ROTATION_270 -> 270
                else -> 0
            }
        val swapped = (sensorOrientation - rotation + 360) % 360 in listOf(90, 270)
        val bufferWidth = if (swapped) previewSize.height else previewSize.width
        val bufferHeight = if (swapped) previewSize.width else previewSize.height
        val viewRect = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        val bufferRect = RectF(0f, 0f, bufferWidth.toFloat(), bufferHeight.toFloat())
        bufferRect.offset(
            viewRect.centerX() - bufferRect.centerX(),
            viewRect.centerY() - bufferRect.centerY(),
        )
        val matrix = Matrix()
        matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
        val scale = max(viewHeight.toFloat() / bufferHeight, viewWidth.toFloat() / bufferWidth)
        matrix.postScale(scale, scale, viewRect.centerX(), viewRect.centerY())
        view.setTransform(matrix)
    }

    private fun decode(image: Image) {
        if (closed || delivered.get()) return
        val now = System.currentTimeMillis()
        if (now - lastDecode < 120 || !decoding.compareAndSet(false, true)) return
        lastDecode = now
        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val width = image.width
            val height = image.height
            val data = ByteArray(width * height)
            if (plane.pixelStride == 1) {
                for (y in 0 until height) {
                    buffer.position(y * plane.rowStride)
                    buffer.get(data, y * width, width)
                }
            } else {
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        data[y * width + x] =
                            buffer.get(y * plane.rowStride + x * plane.pixelStride)
                    }
                }
            }
            val source =
                PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
            val text =
                runCatching {
                        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
                    }
                    .getOrNull()
            reader.reset()
            val clean = text?.trim().orEmpty()
            if (clean.isNotEmpty() && delivered.compareAndSet(false, true)) {
                main.post { onResult(clean) }
            }
        } finally {
            decoding.set(false)
        }
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { session?.close() }
        runCatching { device?.close() }
        runCatching { images?.close() }
        runCatching { surface?.release() }
        session = null
        device = null
        images = null
        surface = null
        if (thread.isAlive) thread.quitSafely()
    }
}
