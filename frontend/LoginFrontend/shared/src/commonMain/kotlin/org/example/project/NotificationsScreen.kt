package org.example.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.default.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DeepCoffeeGreen = Color(0xFF1B4D3E)
private val BrightForestGreen = Color(0xFF2D7D46)
private val CoffeeAmber = Color(0xFFC67C4E)
private val WarmBackground = Color(0xFFF9F6F0)

@Composable
fun NotificationsScreen(
    isDarkMode: Boolean,
    onBack: () -> Unit
) {
    val cardBg = if (isDarkMode) Color(0xFF1E293B) else Color(0xFFFFFFFF)
    val textColor = if (isDarkMode) Color(0xFFFFFFFF) else Color(0xFF2C3E50)
    val mutedColor = if (isDarkMode) Color(0xFF94A3B8) else Color(0xFF7F8C8D)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = if (isDarkMode) listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF090D16))
                    else listOf(DeepCoffeeGreen, BrightForestGreen, WarmBackground),
                    startY = 0f,
                    endY = 600f
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Volver",
                        tint = Color.White
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Centro de Notificaciones & Clima (RN-M-08)",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            NotificationItemCard(
                emoji = "🌧️",
                titulo = "Alerta de Lluvia Próxima",
                mensaje = "Se pronostica precipitación en la parcela El Mirador durante las próximas horas. Revisa tus actividades de cosecha y secado.",
                fecha = "Hoy, 08:30 AM",
                cardBg = cardBg,
                textColor = textColor,
                mutedColor = mutedColor
            )

            Spacer(modifier = Modifier.height(14.dp))

            NotificationItemCard(
                emoji = "🔄",
                titulo = "Sincronización Completada",
                mensaje = "Tus registros de cosecha recientes se guardaron correctamente en la base de datos central.",
                fecha = "Ayer, 04:15 PM",
                cardBg = cardBg,
                textColor = textColor,
                mutedColor = mutedColor
            )

            Spacer(modifier = Modifier.height(14.dp))

            NotificationItemCard(
                emoji = "☕",
                titulo = "Micro-lote en Secado",
                mensaje = "Tu lote QR-LOTE-8492 ha avanzado exitosamente al estado de secado bajo sombra.",
                fecha = "Hace 2 días",
                cardBg = cardBg,
                textColor = textColor,
                mutedColor = mutedColor
            )
        }
    }
}

@Composable
private fun NotificationItemCard(emoji: String, titulo: String, mensaje: String, fecha: String, cardBg: Color, textColor: Color, mutedColor: Color) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg)
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(CoffeeAmber.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = emoji, fontSize = 24.sp)
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = titulo, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textColor)
                Text(text = mensaje, fontSize = 12.sp, color = mutedColor)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = fecha, fontSize = 10.sp, color = CoffeeAmber, fontWeight = FontWeight.Medium)
            }
        }
    }
}
