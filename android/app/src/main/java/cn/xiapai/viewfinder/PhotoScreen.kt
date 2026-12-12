package cn.xiapai.viewfinder

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

internal val Ink = Color(0xFF101F1C)
internal val Coral = Color(0xFFFF8965)
internal val Mist = Color(0xFFBECFC7)

@Composable
internal fun Shutter(camera: CameraSession, shoot: () -> Unit) {
    Box(Modifier.size(74.dp).border(2.dp, Color.White, CircleShape)
        .padding(5.dp).clip(CircleShape).background(if (camera.ready) Color.White else Mist)
        .semantics { contentDescription = "拍照" }
        .clickable(enabled = camera.ready, role = Role.Button, onClick = shoot),
        contentAlignment = Alignment.Center) {
        if (camera.saving) CircularProgressIndicator(Modifier.size(30.dp), color = Ink)
    }
}
