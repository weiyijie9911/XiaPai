package cn.xiapai.viewfinder

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import kotlinx.coroutines.*
import kotlin.math.*
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class Tracking(val points: Map<Int,Pt> = emptyMap(), val label: String = "准备姿态检测",
                             val good: Boolean = false)

private val engineLock = Mutex()
private var model: ByteBuffer? = null

@Synchronized
private fun modelBuffer(context: Context): ByteBuffer {
    val mapped = model ?: context.assets.openFd("pose_landmarker_lite.task").use { asset ->
        FileInputStream(asset.fileDescriptor).channel.use { channel ->
            channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.length)
        }
    }.also { model = it }
    return mapped.duplicate().order(java.nio.ByteOrder.nativeOrder())
}

internal fun newPoseEngine(context: Context): PoseLandmarker =
    PoseLandmarker.createFromOptions(context, PoseLandmarker.PoseLandmarkerOptions.builder()
        .setBaseOptions(BaseOptions.builder().setModelAssetBuffer(modelBuffer(context)).build())
        .setRunningMode(RunningMode.VIDEO).setNumPoses(1).build())

internal fun detectPoints(engine: PoseLandmarker, bitmap: Bitmap, timestamp: Long): Map<Int,Pt> {
    val scale = min(1f,512f/max(bitmap.width,bitmap.height))
    val scaled = Bitmap.createScaledBitmap(bitmap,(bitmap.width*scale).roundToInt().coerceAtLeast(1),
        (bitmap.height*scale).roundToInt().coerceAtLeast(1),true)
    try {
        return BitmapImageBuilder(scaled).build().use { image ->
            engine.detectForVideo(image,timestamp).landmarks().firstOrNull()
                ?.mapIndexed { i,l -> i to Pt(l.x(),l.y(),min(l.visibility().orElse(0f),l.presence().orElse(1f))) }
                ?.toMap().orEmpty()
        }
    } finally { if (scaled !== bitmap) scaled.recycle() }
}

@Composable
internal fun tracking(camera: CameraSession, pose: Pose?, frame: Frame, enabled: Boolean): Tracking {
    val ctx = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    var output by remember(camera,pose != null,enabled) { mutableStateOf(Tracking()) }
    val latestFrame by rememberUpdatedState(frame)
    val latestPose by rememberUpdatedState(pose)
    LaunchedEffect(owner,camera,pose != null,enabled) {
        if (pose == null || !enabled) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            engineLock.withLock {
            var engine: PoseLandmarker? = null
            try {
                withContext(Dispatchers.Default) { engine = newPoseEngine(ctx) }
                var stability = StableMatch()
                var prior: Frame? = null
                var priorId: String? = null
                var count = 0
                val started = SystemClock.elapsedRealtime()
                while (isActive) {
                    val bitmap = camera.snapshot()
                    if (bitmap == null) { output = Tracking(label="等相机画面"); delay(200); continue }
                    val aspect = bitmap.width.toFloat()/bitmap.height
                    val points = withContext(Dispatchers.Default) {
                        try {
                            detectPoints(requireNotNull(engine), bitmap, SystemClock.uptimeMillis())
                        } finally { bitmap.recycle() }
                    }
                    val current = latestPose ?: break
                    if (prior != latestFrame || priorId != current.id) {
                        stability = StableMatch()
                        prior = latestFrame
                        priorId = current.id
                    }
                    val match = stability.feed(evaluate(current.targets(latestFrame,aspect),points,aspect),SystemClock.elapsedRealtime())
                    output = Tracking(points,match.label,match == Match.GOOD)
                    if (++count % 15 == 0) Log.i("XiaPaiPose","frames=$count elapsedMs="+(SystemClock.elapsedRealtime()-started)+" landmarks="+points.size)
                    delay(120)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { Log.w("XiaPaiPose","Detector unavailable", e); output=Tracking(label="检测不可用，可按轮廓拍照") }
            catch (e: LinkageError) { Log.w("XiaPaiPose","Native runtime unavailable",e); output=Tracking(label="检测不可用，可按轮廓拍照") }
            finally { withContext(NonCancellable + Dispatchers.Default) { engine?.close() } }
            }
        }
    }
    return if (enabled) output else Tracking(label="手动对齐轮廓")
}

@Composable
internal fun pitchNotice(enabled: Boolean): String? {
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    var notice by remember(enabled) { mutableStateOf<String?>(null) }
    LaunchedEffect(enabled,owner) {
        if (!enabled) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val sm=context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val sensor=sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (sensor != null) {
                val filter=TiltFilter()
                val listener=object:SensorEventListener {
                    override fun onAccuracyChanged(s:Sensor?,a:Int) {}
                    override fun onSensorChanged(e:SensorEvent) {
                        val (x,y,z)=e.values
                        val degrees=Math.toDegrees(atan2(z.toDouble(),hypot(x,y).toDouble())).toFloat()
                        notice=if(filter.update(degrees,SystemClock.elapsedRealtime())) "镜头朝下，可放低手机并抬平" else null
                    }
                }
                sm.registerListener(listener,sensor,SensorManager.SENSOR_DELAY_UI)
                try { awaitCancellation() } finally { sm.unregisterListener(listener); notice=null }
            }
        }
    }
    return notice
}
