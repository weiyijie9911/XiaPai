package cn.xiapai.viewfinder

import android.app.Activity
import android.app.Instrumentation
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.SystemClock
import java.io.File

/** Optional positive control. Place the public MediaPipe pose.jpg in the target app cache. */
class PoseProbe : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }

    override fun onStart() {
        val result=Bundle()
        try {
            val photo=requireNotNull(BitmapFactory.decodeFile(File(targetContext.cacheDir,"pose-fixture.jpg").path))
            newPoseEngine(targetContext).use { engine ->
                val times=mutableListOf<Long>()
                var visible=0
                repeat(8) {
                    val start=SystemClock.elapsedRealtime()
                    val points=detectPoints(engine,photo,SystemClock.uptimeMillis())
                    times.add(SystemClock.elapsedRealtime()-start)
                    visible=points.values.count { it.visible }
                    check(points.size==33 && visible>=12) { "landmarks="+points.size+" visible="+visible }
                }
                result.putString("positive", "33 landmarks, visible="+visible+", inference ms="+times)
                val blank=Bitmap.createBitmap(360,640,Bitmap.Config.ARGB_8888)
                val empty=detectPoints(engine,blank,SystemClock.uptimeMillis())
                check(empty.isEmpty()) { "blank frame detected a person" }
                result.putString("blank", "0 landmarks")
            }
            finish(Activity.RESULT_OK,result)
        } catch(e:Throwable) { result.putString("failure",e.toString()); finish(Activity.RESULT_CANCELED,result) }
    }
}
