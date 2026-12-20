package com.lifevault

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LifeVaultSplash() {
    val scale = remember { Animatable(0.72f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        alpha.animateTo(1f, tween(450))
        scale.animateTo(1f, tween(650))
    }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF050A20), Color(0xFF102C67), Color(0xFF07111E)))), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.scale(scale.value).alpha(alpha.value)) {
            Box(Modifier.size(112.dp).background(Brush.linearGradient(listOf(Color(0xFF16D9FF), Color(0xFF2456DB))), RoundedCornerShape(32.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(58.dp))
            }
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Life", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                Text("Vault", color = Color(0xFF7DFF4D), fontSize = 36.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(7.dp))
            Text("Your Life. Your Data. Your Control.", color = Color(0xFFD8E5FF), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(28.dp))
            Box(Modifier.width(100.dp).height(3.dp).background(Brush.horizontalGradient(listOf(Color(0xFF00D9FF), Color(0xFF74FF55))), RoundedCornerShape(3.dp)))
        }
    }
}
