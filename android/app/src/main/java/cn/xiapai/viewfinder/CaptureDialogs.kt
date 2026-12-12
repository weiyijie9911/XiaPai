package cn.xiapai.viewfinder

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
internal fun PosePicker(poses:List<Pose>,selected:Pose?,choose:(Pose)->Unit,close:()->Unit) {
    AlertDialog(onDismissRequest=close,title={Text("选择姿势")},text={
        LazyColumn(Modifier.heightIn(max=420.dp)) {
            items(poses,key={it.id}) { p ->
                Column(Modifier.fillMaxWidth().clickable { choose(p) }.padding(vertical=10.dp)) {
                    Text(p.name, color=if(p.id==selected?.id) Coral else androidx.compose.ui.graphics.Color.White)
                    Text(p.typeName+" · "+p.scene+"   "+p.cue,style=MaterialTheme.typography.bodySmall,color=Mist)
                }
                HorizontalDivider()
            }
        }
    },confirmButton={TextButton(onClick=close){Text("关闭")}})
}

@Composable
internal fun ServiceDialog(initial:Service, save:(Service)->Unit, close:()->Unit) {
    var url by remember { mutableStateOf(initial.base) }
    var cloud by remember { mutableStateOf(initial.cloud) }
    var token by remember { mutableStateOf(initial.token) }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=close,title={Text("勘景服务")},text={
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(url,{url=it},label={Text("服务地址")},singleLine=true)
            Row(verticalAlignment=Alignment.CenterVertically) { Text("真实模型",Modifier.weight(1f));Switch(cloud,{cloud=it}) }
            Text(if(cloud) "发送时，服务端会将环境图交给云模型分析。" else "发送时，模拟服务仅返回固定示例。",color=Mist)
            OutlinedTextField(token,{token=it},label={Text("服务令牌（仅本次）")},singleLine=true,
                visualTransformation=PasswordVisualTransformation())
            if(error.isNotEmpty()) Text(error,color=Coral)
        }
    },confirmButton={TextButton(onClick={
        val service=Service(url.trim(),cloud,token)
        try { service.endpoint();save(service) } catch(e:Exception){error=e.message ?: "请检查地址"}
    }){Text("保存设置")}},dismissButton={TextButton(onClick=close){Text("取消")}})
}

internal fun openPhoto(context:android.content.Context, uri:Uri):Boolean = runCatching {
    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"image/jpeg")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}.isSuccess

@Composable
internal fun ReviewRound(round:RoundPhotos, again:()->Unit, home:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var strip by remember(round){mutableStateOf<Bitmap?>(null)}
    var finalPhoto by remember(round){mutableStateOf<Bitmap?>(null)}
    var saved by remember(round){mutableStateOf<Uri?>(null)}
    var busy by remember(round){mutableStateOf(false)}
    var error by remember(round){mutableStateOf("")}
    var retry by remember { mutableIntStateOf(0) }
    var selection by remember { mutableIntStateOf(2) }
    LaunchedEffect(round,retry) {
        try {
            val pair=withContext(Dispatchers.Default) {
                val photo=decodePhoto(context,round.photo)
                photo to comparison(round,photo)
            }
            finalPhoto=pair.first; strip=pair.second;error=""
        } catch(e:Exception){if(e is CancellationException) throw e;error="成片已存入相册，暂时无法生成预览"}
    }
    androidx.activity.compose.BackHandler { if(!busy) again() }
    Column(Modifier.fillMaxSize().padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("这一张，拍好了",Modifier.fillMaxWidth(),style=MaterialTheme.typography.headlineSmall)
        val selected=listOf(round.scene,round.guide,finalPhoto)[selection]
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment=Alignment.Center) {
            if(selected!=null) Image(selected.asImageBitmap(),listOf("现场画面","引导画面","原始成片")[selection],
                Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
        }
        Row { listOf("现场","引导","成片").forEachIndexed { i,label ->
            TextButton(onClick={selection=i}){Text(if(selection==i) "● "+label else label)}
        } }
        if(error.isNotEmpty()) Text(error,color=Coral)
        if(strip==null && error.isNotEmpty()) TextButton(onClick={retry++}) { Text("重新生成") }
        Button(enabled=strip!=null && !busy,onClick={
            val ready=strip ?: return@Button
            val uri=saved
            if(uri!=null) { if(!openPhoto(context,uri)) error="请在系统相册 XiaPai 中查看";return@Button }
            busy=true;error=""
            scope.launch {
                try { saved=withContext(Dispatchers.IO){saveComparison(context,round,ready)} }
                catch(e:Exception){if(e is CancellationException) throw e;error="保存失败，请检查相册空间后重试"}
                finally {busy=false}
            }
        },modifier=Modifier.fillMaxWidth()) { Text(if(busy) "正在保存…" else if(saved==null) "保存三联图" else "已保存 · 查看三联图") }
        Row { TextButton(enabled=!busy,onClick=again){Text("再拍一张")};TextButton(enabled=!busy,onClick=home){Text("返回首页")} }
    }
}
