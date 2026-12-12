package cn.xiapai.viewfinder

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.*
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

internal data class Service(val base: String = "http://127.0.0.1:8000", val cloud: Boolean = false,
                            val token: String = "") {
    fun endpoint(): HttpUrl {
        val url=base.trim().toHttpUrlOrNull() ?: error("请填写有效的服务地址")
        require((url.isHttps || (!cloud && url.host=="127.0.0.1")) &&
            url.username.isEmpty() && url.password.isEmpty() && url.query==null && url.fragment==null) {
            "请使用 HTTPS 地址，本机模拟可使用 http://127.0.0.1"
        }
        return url.newBuilder().addPathSegments("v2/scene/analyze").build()
    }
}
private val client = OkHttpClient.Builder().callTimeout(27,TimeUnit.SECONDS)
    .readTimeout(25,TimeUnit.SECONDS)
    .connectTimeout(6,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false)
    .retryOnConnectionFailure(false).build()

internal suspend fun analyzeScene(photo: Bitmap, service: Service, poses: List<Pose>): Advice {
    val source = if (service.cloud) "qwen" else "mock"
    val bytes=withContext(Dispatchers.Default) {
        val scale=min(1f,1280f/max(photo.width,photo.height))
        val small=Bitmap.createScaledBitmap(photo,max(1,(photo.width*scale).roundToInt()),
            max(1,(photo.height*scale).roundToInt()),true)
        try { ByteArrayOutputStream().use { check(small.compress(Bitmap.CompressFormat.JPEG,82,it)); it.toByteArray() } }
        finally { if(small !== photo) small.recycle() }
    }
    val endpoint = service.endpoint()
    val req=Request.Builder().url(endpoint).header("X-XiaPai-Source",source)
        // Each loopback upload should use the current ADB reverse mapping.
        .apply { if (endpoint.host == "127.0.0.1") header("Connection", "close") }
        .apply { if(service.token.isNotBlank()) header("Authorization","Bearer "+service.token.trim()) }
        .post(bytes.toRequestBody("image/jpeg".toMediaType())).build()
    val body=suspendCancellableCoroutine<String> { cont ->
        val call=client.newCall(req)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object:Callback {
            override fun onFailure(call:Call,e:IOException) { cont.resumeWithException(e) }
            override fun onResponse(call:Call,response:Response) {
                try {
                    val result=response.use {
                        if(!it.isSuccessful) error(when(it.code){
                            401 -> "服务访问令牌无效"; 409 -> "服务模式与手机选择不一致"
                            429 -> "服务繁忙，请稍后再试"; 504 -> "模型响应超时"
                            else -> "服务暂不可用（HTTP "+it.code+"）"
                        })
                        val stream=it.body?.source() ?: error("服务返回空结果")
                        check(!stream.request(65537)) { "服务返回内容过大" }
                        stream.readUtf8()
                    }
                    cont.resume(result)
                } catch(e:Exception) { cont.resumeWithException(e) }
            }
        })
    }
    return runCatching { parseAdvice(body,poses,source) }.getOrElse { error("建议格式有误，请重试或离线选姿势") }
}
