package cn.xiapai.viewfinder

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

@Composable
internal fun PhotoScreen() {
    val context=LocalContext.current
    val prefs=remember {context.getSharedPreferences("capture",0)}
    val poses=remember {context.assets.open("catalog.json").bufferedReader().use {parseCatalog(it.readText())}}
    var retry by remember {mutableIntStateOf(0)}
    val camera=remember(context,retry){CameraSession(context)}
    val scope=rememberCoroutineScope()
    val gate=remember { RequestGate() }
    var viewport by remember {mutableStateOf(IntSize.Zero)}
    var request by remember {mutableStateOf<Job?>(null)}
    var service by remember {mutableStateOf(Service(prefs.getString("base",null) ?: "http://127.0.0.1:8000",prefs.getBoolean("cloud",false)))}
    var settings by remember {mutableStateOf(false)}
    var confirm by remember {mutableStateOf(false)}
    var picking by remember {mutableStateOf(false)}
    var help by remember {mutableStateOf(false)}
    var pose by remember {mutableStateOf<Pose?>(null)}
    var advice by remember {mutableStateOf<Advice?>(null)}
    var frame by remember {mutableStateOf(Frame.offline)}
    var scene by remember {mutableStateOf<Bitmap?>(null)}
    var round by remember {mutableStateOf<RoundPhotos?>(null)}
    var detect by remember {mutableStateOf(prefs.getBoolean("detect",true))}
    var tilt by remember {mutableStateOf(prefs.getBoolean("tilt",true))}
    var failure by remember {mutableStateOf("")}
    fun cancel() {gate.cancel();request?.cancel();request=null}
    fun home() {cancel();round=null;pose=null;advice=null;scene=null;failure="";frame=Frame.offline;camera.message=null}
    fun snapshot():Bitmap? = camera.snapshot().also { if(it==null) failure="还没取到相机画面，请稍后重试" }
    fun scan() {
        val photo=snapshot() ?: return
        val id=gate.begin() ?: return
        failure=""
        request=scope.launch {
            try {
                val result=analyzeScene(photo,service,poses)
                if(gate.accept(id)) {scene=photo;advice=result;pose=result.pose;frame=result.frame;request=null}
            } catch(e:CancellationException){throw e}
            catch(e:Exception){if(gate.accept(id)){
                request=null
                failure=when(e){is java.io.InterruptedIOException -> "请求超时，可重试或离线选姿势"
                    is java.io.IOException -> "连不上勘景服务，可重试或离线选姿势"
                    else -> e.message ?: "勘景失败，请重试"}
            }}
        }
    }
    if(settings) ServiceDialog(service,{
        service=it;prefs.edit().putString("base",it.base).putBoolean("cloud",it.cloud).apply();settings=false
    },{settings=false})
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text(if(service.cloud)"发送环境图给云模型？" else "发送环境图到模拟服务？")},
        text={Text("目标服务 "+service.base+"\n"+if(service.cloud)"请先让同行者离开画面。此操作可能产生模型用量。" else "这次会发送一张取景画面并返回固定示例。")},
        confirmButton={TextButton(onClick={confirm=false;scan()}){Text("发送环境图")}},
        dismissButton={TextButton(onClick={confirm=false}){Text("取消")}})
    if(picking) PosePicker(poses,pose,{selected ->
        if(scene==null) scene=snapshot()
        if(scene!=null){pose=selected;frame=advice?.frame ?: Frame.offline;failure="";camera.message=null}
        picking=false
    },{picking=false})
    if(help) AlertDialog(onDismissRequest={help=false},title={Text("拍摄辅助")},text={
        Column{
            Row(verticalAlignment=Alignment.CenterVertically){Text("本机姿态检测",Modifier.weight(1f));Switch(detect,{detect=it;prefs.edit().putBoolean("detect",it).apply()})}
            Row(verticalAlignment=Alignment.CenterVertically){Text("防俯拍提醒",Modifier.weight(1f));Switch(tilt,{tilt=it;prefs.edit().putBoolean("tilt",it).apply()})}
            Text("拖动轮廓调整站位，双指缩放。移动机位后请重新勘景。",color=Mist)
        }
    },confirmButton={TextButton(onClick={help=false}){Text("完成")}})
    val currentRound=round
    if(currentRound!=null){ReviewRound(currentRound,{round=null;camera.message=null},{home()});return}
    BackHandler(enabled=pose!=null || request!=null){if(!camera.saving) home()}
    val selected=pose
    val tracking=tracking(camera,selected,frame,detect)
    val notice=pitchNotice(tilt && selected!=null)
    val busy=request!=null || camera.saving
    val obstacles=advice?.obstacles.orEmpty()
    val sourceLabel=when(advice?.source){"mock"->"模拟建议";"qwen"->"AI 建议";else->"离线"}
    Column(Modifier.fillMaxSize().background(Ink), horizontalAlignment=Alignment.CenterHorizontally){
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
            Text(if(selected==null)"虾拍" else "引导相机",color=Color.White,fontSize=21.sp,fontWeight=FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(if(selected==null)"后置 · 1×" else sourceLabel,color=Mist,fontSize=14.sp)
            TextButton(enabled=!busy,onClick={if(selected==null)settings=true else help=true}){Text(if(selected==null)"服务" else "辅助")}
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black).onSizeChanged { size ->
            if(viewport!=IntSize.Zero && viewport!=size && (pose!=null || request!=null)) {
                home(); failure="取景范围已改变，请重新勘景或选姿势"
            }
            viewport=size
        },contentAlignment=Alignment.Center){
            CameraFeed(camera,Modifier.fillMaxSize())
            if(selected!=null){
                Canvas(Modifier.fillMaxSize().pointerInput(selected,busy) {
                    if(!busy) detectTransformGestures { centroid,pan,zoom,_ ->
                        if(size.width>0 && size.height>0)
                            frame=frame.move(Pt(pan.x/size.width,pan.y/size.height),zoom,Pt(centroid.x/size.width,centroid.y/size.height))
                    }
                }) {drawGuide(drawContext.canvas.nativeCanvas,size.width.toInt(),size.height.toInt(),selected,frame,obstacles,tracking.points,tracking.good)}
                Column(Modifier.align(Alignment.TopCenter).padding(8.dp), horizontalAlignment=Alignment.CenterHorizontally){
                    Hint(tracking.label)
                    notice?.let {Hint(it)}
                }
                val text=listOfNotNull(advice?.let{it.summary+" · 建议 "+it.zoom.toString().removeSuffix(".0")+"×"},
                    obstacles.firstOrNull()?.tip,selected.cue).joinToString("\n")
                Hint(text,Modifier.align(Alignment.BottomStart).padding(8.dp))
            } else if(camera.ready && failure.isEmpty()) Hint("先拍环境，或直接选择离线姿势",Modifier.align(Alignment.TopCenter).padding(10.dp))
            if(request!=null) Column(Modifier.background(Ink,RoundedCornerShape(16.dp)).padding(18.dp),
                horizontalAlignment=Alignment.CenterHorizontally){Text("正在勘景…");TextButton(onClick={cancel()}){Text("取消勘景")}}
            camera.error?.let { Column(Modifier.background(Ink).padding(16.dp)){Text(it);Button(onClick={retry++}){Text("重试相机")}} }
            if(!camera.streaming && camera.error==null) Hint("正在启动相机…")
            val message=failure.ifEmpty {camera.message.orEmpty()}
            if(message.isNotEmpty()) Hint(message,Modifier.align(Alignment.Center).padding(10.dp))
        }
        // Keep the camera viewport identical across environment and guidance screens.
        Row(Modifier.fillMaxWidth().height(54.dp),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
            if(selected==null){
                Button(enabled=camera.ready && !busy,onClick={confirm=true}){Text(if(failure.isEmpty()) "拍环境勘景" else "重试勘景")}
                OutlinedButton(enabled=camera.ready && !busy,onClick={picking=true}){Text("离线选姿势")}
            } else {
                TextButton(enabled=!busy,onClick={picking=true}){Text(selected.name+" ▾")}
                TextButton(enabled=!busy,onClick={frame=frame.move(zoom=.87f)}){Text("缩小")}
                TextButton(enabled=!busy,onClick={frame=frame.move(zoom=1.15f)}){Text("放大")}
                TextButton(enabled=!busy,onClick={frame=advice?.frame ?: Frame.offline}){Text("复位")}
            }
        }
        Row(Modifier.fillMaxWidth().height(84.dp),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.weight(1f),contentAlignment=Alignment.Center){
                TextButton(enabled=!busy && (selected!=null || camera.saved!=null),onClick={
                    if(selected!=null) home() else camera.saved?.let {if(!openPhoto(context,it))failure="请在系统相册查看照片"}
                }){Text(if(selected!=null)"重新勘景" else "查看照片")}
            }
            if(request==null) Shutter(camera){
                camera.message=null;failure=""
                val start=scene
                if(selected==null || start==null) camera.shoot()
                else {
                    val live=snapshot() ?: return@Shutter
                    val guided=live.copy(Bitmap.Config.ARGB_8888,true)
                    live.recycle()
                    drawGuide(android.graphics.Canvas(guided),guided.width,guided.height,selected,frame,obstacles,tracking.points,tracking.good)
                    camera.shoot {uri -> round=RoundPhotos(start,guided,uri,sourceLabel+" · "+selected.name)}
                }
            } else Spacer(Modifier.width(74.dp))
            Box(Modifier.weight(1f),contentAlignment=Alignment.Center){Text(if(selected==null)"直接拍照" else selected.typeName,color=Mist)}
        }
    }
    LaunchedEffect(camera.message){if(camera.message!=null){delay(2600);camera.message=null}}
}

@Composable private fun Hint(text:String,modifier:Modifier=Modifier) {
    Text(text,modifier.background(Ink.copy(alpha=.88f),RoundedCornerShape(12.dp)).padding(horizontal=12.dp,vertical=7.dp),
        color=Color.White,fontSize=13.sp,lineHeight=18.sp)
}
