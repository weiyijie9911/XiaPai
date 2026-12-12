package cn.xiapai.viewfinder

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.view.View
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

internal fun photoValues(kind: String) = ContentValues().apply {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
    put(MediaStore.Images.Media.DISPLAY_NAME, "XP_${kind}_${stamp}_${UUID.randomUUID().toString().take(8)}.jpg")
    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/XiaPai")
}

internal class CameraSession(private val context: Context) {
    val view = PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }
    val capture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
    var streaming by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false)
        private set
    var saved by mutableStateOf<Uri?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    var disposed = false
    val ready get() = streaming && !saving && error == null && !disposed

    // A PreviewView snapshot is upright and already cropped. Compose overlays are separate.
    fun snapshot(): Bitmap? = if (ready) runCatching { view.bitmap }.getOrNull() else null

    fun shoot(onSaved: (Uri) -> Unit = {}) {
        if (!ready) return
        saving = true
        message = null
        fun failed() {
            saving = false
            message = "照片未保存，请检查存储空间和相机后重试"
        }
        try {
            capture.targetRotation = view.display.rotation
            val output = ImageCapture.OutputFileOptions.Builder(context.contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, photoValues("Photo")).build()
            capture.takePicture(output, context.mainExecutor, object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    if (disposed) return
                    val uri = result.savedUri ?: return failed()
                    saved = uri
                    saving = false
                    message = "已保存到相册 · Pictures/XiaPai"
                    onSaved(uri)
                }
                override fun onError(exception: ImageCaptureException) {
                    if (!disposed) failed()
                }
            })
        } catch (_: Exception) { failed() }
    }
}

@Composable
internal fun CameraFeed(camera: CameraSession, modifier: Modifier = Modifier) {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val view = camera.view
    key(view) { AndroidView(factory = { view }, modifier = modifier) }
    DisposableEffect(camera, owner) {
        var provider: ProcessCameraProvider? = null
        val preview = Preview.Builder().build()
        val capture = camera.capture
        var states: LiveData<CameraState>? = null
        var closed = false
        camera.disposed = false
        val streamObserver = Observer<PreviewView.StreamState> {
            camera.streaming = it == PreviewView.StreamState.STREAMING
        }
        view.previewStreamState.observe(owner, streamObserver)
        val stateObserver = Observer<CameraState> {
            if (it.error != null) {
                camera.error = "相机暂时不可用，请关闭其他占用相机的应用后重试"
            } else if (it.type == CameraState.Type.OPEN) camera.error = null
        }
        fun bind() {
            val p = provider ?: return
            val viewport = view.viewPort ?: return
            if (closed) return
            try {
                if (!p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    camera.error = "没有检测到后置相机"
                    return
                }
                states?.removeObserver(stateObserver)
                p.unbind(preview, capture)
                camera.streaming = false
                preview.setSurfaceProvider(view.surfaceProvider)
                capture.targetRotation = view.display.rotation
                val group = UseCaseGroup.Builder().setViewPort(viewport)
                    .addUseCase(preview).addUseCase(capture).build()
                states = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, group)
                    .cameraInfo.cameraState
                states?.observe(owner, stateObserver)
            } catch (e: Exception) {
                Log.w("XiaPaiCamera", "Camera binding failed", e)
                camera.error = "无法打开后置相机，请检查相机权限后重试"
            }
        }
        val layout = View.OnLayoutChangeListener { _, l,t,r,b,ol,ot,or,ob ->
            if (r - l != or - ol || b - t != ob - ot) bind()
        }
        view.addOnLayoutChangeListener(layout)
        try {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (!closed) try {
                    provider = future.get()
                    bind()
                } catch (_: Exception) {
                    camera.error = "相机初始化失败，请重试"
                }
            }, context.mainExecutor)
        } catch (_: Exception) {
            camera.error = "相机初始化失败，请重试"
        }
        onDispose {
            closed = true
            camera.disposed = true
            view.removeOnLayoutChangeListener(layout)
            states?.removeObserver(stateObserver)
            view.previewStreamState.removeObserver(streamObserver)
            provider?.unbind(preview, capture)
        }
    }
}
