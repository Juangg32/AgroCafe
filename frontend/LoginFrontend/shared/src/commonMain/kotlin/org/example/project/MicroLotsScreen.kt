package org.example.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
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
fun MicroLotsScreen(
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
                    text = "Estado de Mis Micro-lotes (RN-M-06)",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Micro-lote 1
            MicroLotCard(
                codigo = "QR-LOTE-8492",
                variedad = "Caturra Especial",
                kilogramos = "45.0 Kg",
                estado = "En secado",
                cardBg = cardBg,
                textColor = textColor,
                mutedColor = mutedColor
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Micro-lote 2
            MicroLotCard(
                codigo = "QR-LOTE-3910",
                variedad = "Typica Altura",
                kilogramos = "60.0 Kg",
                estado = "Consolidado en macro-lote",
                cardBg = cardBg,
                textColor = textColor,
                mutedColor = mutedColor
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Micro-lote 3
            MicroLotCard(
                codigo = "QR-LOTE-1029",
                variedad = "Arábiga Tradicional",
                kilogramos = "30.0 Kg",
                estado = "En recepción",
                cardBg = cardBg,
                textColor = textColor,
                mutedColor = mutedColor
            )
        }
    }
}

@Composable
private fun MicroLotCard(codigo: String, variedad: String, kilogramos: String, estado: String, cardBg: Color, textColor: Color, mutedColor: Color) {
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
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = CoffeeAmber,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = codigo, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textColor)
                Text(text = "Variedad: $variedad | Peso: $kilogramos", fontSize = 12.sp, color = mutedColor)
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    color = BrightForestGreen.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "Estado: $estado",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = BrightForestGreen,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}
