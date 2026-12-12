package cn.xiapai.viewfinder

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.provider.MediaStore

internal data class RoundPhotos(val scene: Bitmap, val guide: Bitmap, val photo: Uri, val label: String)

internal fun decodePhoto(context: Context, uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver,uri)) { decoder,info,_ ->
        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        val scale=minOf(1f,1600f/maxOf(info.size.width,info.size.height))
        decoder.setTargetSize((info.size.width*scale).toInt().coerceAtLeast(1),(info.size.height*scale).toInt().coerceAtLeast(1))
    }

internal fun comparison(round: RoundPhotos, photo: Bitmap): Bitmap {
    val w=480
    val h=(w.toFloat()*round.scene.height/round.scene.width).toInt().coerceIn(480,1050)
    val out=Bitmap.createBitmap(w*3+32,h+80,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(out)
    canvas.drawColor(Color.rgb(18,37,31))
    val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    listOf(round.scene,round.guide,photo).forEachIndexed { i,image ->
        val x=8+i*(w+8)
        val scale=minOf(w.toFloat()/image.width,h.toFloat()/image.height)
        val dx=(w-image.width*scale)/2
        val dy=(h-image.height*scale)/2
        canvas.drawBitmap(image,null,RectF(x+dx,8+dy,x+w-dx,8+h-dy),paint)
        paint.color=Color.WHITE
        paint.textSize=25f
        canvas.drawText(listOf("现场", "引导 · "+round.label, "成片")[i],x+9f,h+50f,paint)
    }
    return out
}

internal fun saveComparison(context: Context, round: RoundPhotos, strip: Bitmap): Uri {
    val resolver=context.contentResolver
    val pending=mutableListOf<Uri>()
    try {
        for ((kind,image) in listOf("Scene" to round.scene,"Guide" to round.guide,"Triptych" to strip)) {
            val values=photoValues(kind).apply { put(MediaStore.Images.Media.IS_PENDING,1) }
            val uri=checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values))
            pending.add(uri)
            resolver.openOutputStream(uri)?.use { check(image.compress(Bitmap.CompressFormat.JPEG,93,it)) }
                ?: error("无法写入相册")
        }
        for(uri in pending) {
            val values=android.content.ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING,0) }
            check(resolver.update(uri,values,null,null)==1)
        }
        return pending.last()
    } catch(e:Exception) {
        pending.forEach { runCatching { resolver.delete(it,null,null) } }
        throw e
    }
}
