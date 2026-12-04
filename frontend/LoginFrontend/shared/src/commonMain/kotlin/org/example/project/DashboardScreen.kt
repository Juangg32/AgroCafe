package org.example.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DeepCoffeeGreen = Color(0xFF1B4D3E)
private val BrightForestGreen = Color(0xFF2D7D46)
private val CoffeeAmber = Color(0xFFC67C4E)
private val WarmBackground = Color(0xFFF9F6F0)

@Composable
fun DashboardScreen(
    username: String,
    role: String,
    isDarkMode: Boolean,
    isOnline: Boolean,
    onToggleTheme: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenAgronomicCapture: () -> Unit,
    onOpenMicroLots: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSettings: () -> Unit,
    onLogout: () -> Unit
) {
    val roleBadge = when (role) {
        "Propietario", "Productor" -> "☕ Productor de Café"
        "Recolector de campo", "Colaborador" -> "🌿 Recolector de Campo"
        else -> "🛡️ $role"
    }

    val displayName = username.ifBlank { "Productor" }

    val bgColors = if (isDarkMode) {
        listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF090D16))
    } else {
        listOf(DeepCoffeeGreen, BrightForestGreen, WarmBackground)
    }

    val cardBg = if (isDarkMode) Color(0xFF1E293B) else Color(0xFFFFFFFF)
    val textColor = if (isDarkMode) Color(0xFFFFFFFF) else Color(0xFF2C3E50)
    val mutedColor = if (isDarkMode) Color(0xFF94A3B8) else Color(0xFF7F8C8D)

    var weatherResponse by remember { mutableStateOf<WeatherResponse?>(null) }
    var isLoadingWeather by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        try {
            val res = AuthService.fetchWeather()
            weatherResponse = res
        } catch (_: Exception) {
            weatherResponse = WeatherResponse(location = "Tulancingo, Hidalgo", current = WeatherData(temperature_2m = 20.0, relative_humidity_2m = 65, precipitation = 0.0))
        } finally {
            isLoadingWeather = false
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = bgColors,
                    startY = 0f,
                    endY = 600f
                )
            )
    ) {
        val isDesktop = this.maxWidth > 840.dp

        if (isDesktop) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(32.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Column(modifier = Modifier.weight(1.2f)) {
                    UserHeader(displayName, roleBadge, isOnline, onOpenSettings, onToggleTheme, onLogout)
                    Spacer(modifier = Modifier.height(24.dp))
                    WeatherCard(weatherResponse, isLoadingWeather, cardBg, textColor, mutedColor)
                    Spacer(modifier = Modifier.height(24.dp))
                    MetricsSection(role, isDarkMode, cardBg, textColor, mutedColor)
                }
                Column(modifier = Modifier.weight(1.1f)) {
                    ModulesSection(onOpenScanner, onOpenAgronomicCapture, onOpenMicroLots, onOpenNotifications, cardBg, textColor, mutedColor)
                    Spacer(modifier = Modifier.height(24.dp))
                    LogoutButton(onLogout)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                UserHeader(displayName, roleBadge, isOnline, onOpenSettings, onToggleTheme, onLogout)
                Spacer(modifier = Modifier.height(20.dp))
                WeatherCard(weatherResponse, isLoadingWeather, cardBg, textColor, mutedColor)
                Spacer(modifier = Modifier.height(24.dp))
                ModulesSection(onOpenScanner, onOpenAgronomicCapture, onOpenMicroLots, onOpenNotifications, cardBg, textColor, mutedColor)
                Spacer(modifier = Modifier.height(24.dp))
                MetricsSection(role, isDarkMode, cardBg, textColor, mutedColor)
                Spacer(modifier = Modifier.height(28.dp))
                LogoutButton(onLogout)
            }
        }
    }
}

@Composable
private fun UserHeader(
    displayName: String,
    roleBadge: String,
    isOnline: Boolean,
    onOpenSettings: () -> Unit,
    onToggleTheme: () -> Unit,
    onLogout: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .shadow(4.dp, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "☕", fontSize = 28.sp)
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = "¡Hola, $displayName!",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1
                )
                Surface(
                    color = CoffeeAmber,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Text(
                        text = roleBadge,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isOnline) Color(0xFF4CAF50) else Color(0xFFFF9800))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isOnline) "En Línea" else "Sin Conexión / Offline",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Configuración",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
            ) {
                Text(text = "☀️", fontSize = 15.sp)
            }

            IconButton(
                onClick = onLogout,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                    contentDescription = "Cerrar Sesión",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun WeatherCard(weatherResponse: WeatherResponse?, isLoadingWeather: Boolean, cardBg: Color, textColor: Color, mutedColor: Color) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(6.dp, RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(CoffeeAmber, BrightForestGreen))),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "🌤️", fontSize = 28.sp)
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                val locName = weatherResponse?.location ?: "Tulancingo, Hidalgo"
                Text(
                    text = "Clima en $locName",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = mutedColor
                )
                if (isLoadingWeather) {
                    Text(text = "Cargando clima...", fontSize = 14.sp, color = textColor)
                } else {
                    val temp = weatherResponse?.current?.temperature_2m ?: 20.0
                    val hum = weatherResponse?.current?.relative_humidity_2m ?: 65
                    val rain = weatherResponse?.current?.precipitation ?: 0.0
                    Text(
                        text = "$temp °C  •  Humedad: $hum%  •  Lluvia: ${rain}mm",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = textColor
                    )
                }
                Text(
                    text = "Condición óptima para maduración de café de altura",
                    fontSize = 11.sp,
                    color = CoffeeAmber
                )
            }
        }
    }
}

@Composable
private fun ModulesSection(
    onOpenScanner: () -> Unit,
    onOpenAgronomicCapture: () -> Unit,
    onOpenMicroLots: () -> Unit,
    onOpenNotifications: () -> Unit,
    cardBg: Color,
    textColor: Color,
    mutedColor: Color
) {
    Column {
        Text(
            text = "Acciones Principales & Módulos",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Card 1: Scanner
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(20.dp))
                .clickable { onOpenScanner() },
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = cardBg)
        ) {
            Row(modifier = Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(DeepCoffeeGreen.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Text(text = "📷", fontSize = 26.sp)
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Escáner de Códigos QR & Barras", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textColor)
                    Text(text = "Escanear costales y validar trazabilidad en campo", fontSize = 12.sp, color = mutedColor)
                }
                Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, tint = DeepCoffeeGreen)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Card 2: Agronomic Capture
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(20.dp))
                .clickable { onOpenAgronomicCapture() },
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = cardBg)
        ) {
            Row(modifier = Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(BrightForestGreen.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Text(text = "🌱", fontSize = 26.sp)
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Captura Agronómica de Cosecha", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textColor)
                    Text(text = "Registro rápido offline con colas de sincronización (RN-M-02)", fontSize = 12.sp, color = mutedColor)
                }
                Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, tint = BrightForestGreen)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Card 3: Micro-lotes
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(20.dp))
                .clickable { onOpenMicroLots() },
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = cardBg)
        ) {
            Row(modifier = Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(CoffeeAmber.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Text(text = "📦", fontSize = 26.sp)
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Consulta de Micro-lotes", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textColor)
                    Text(text = "Ver estado de lotes en secado y recepción (RN-M-06)", fontSize = 12.sp, color = mutedColor)
                }
                Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, tint = CoffeeAmber)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Card 4: Notifications
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(20.dp))
                .clickable { onOpenNotifications() },
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = cardBg)
        ) {
            Row(modifier = Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(BrightForestGreen.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Text(text = "🔔", fontSize = 26.sp)
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Centro de Notificaciones & Clima", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textColor)
                    Text(text = "Alertas de lluvia y avisos agrícolas (RN-M-08)", fontSize = 12.sp, color = mutedColor)
                }
                Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, tint = BrightForestGreen)
            }
        }
    }
}

@Composable
private fun MetricsSection(role: String, isDarkMode: Boolean, cardBg: Color, textColor: Color, mutedColor: Color) {
    Column {
        Text(
            text = "Panel de Control: $role",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Spacer(modifier = Modifier.height(14.dp))

        when (role) {
            "Propietario", "Productor" -> {
                MetricCard("Mis Parcelas", "3 Parcelas Finca El Mirador", "Variedad Caturra y Typica", Icons.Default.Place, cardBg, textColor, mutedColor)
                Spacer(modifier = Modifier.height(12.dp))
                MetricCard("Estado de Micro-lotes", "2 Lotes en Secado", "Trazabilidad activa", Icons.Default.CheckCircle, cardBg, textColor, mutedColor)
            }
            else -> {
                MetricCard("Jornal Recolectado", "18 Kg", "Corte del día registrado", Icons.Default.Favorite, cardBg, textColor, mutedColor)
                Spacer(modifier = Modifier.height(12.dp))
                MetricCard("Parcelas Asignadas", "Sector Norte - Lote 2", "Acceso autorizado", Icons.Default.Home, cardBg, textColor, mutedColor)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(4.dp, RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = if (isDarkMode) Color(0xFF33271A) else Color(0xFFFFF3E0))
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "🌧️", fontSize = 28.sp)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Alerta Climática: Lluvia Próxima",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color(0xFFE65100)
                    )
                    Text(
                        text = "Se pronostica precipitación en tu zona. Protege el café en secado.",
                        fontSize = 12.sp,
                        color = Color(0xFFBF360C)
                    )
                }
            }
        }
    }
}

@Composable
private fun LogoutButton(onLogout: () -> Unit) {
    Button(
        onClick = onLogout,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828))
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
            contentDescription = null,
            tint = Color.White
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Cerrar Sesión",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
private fun MetricCard(title: String, value: String, description: String, icon: ImageVector, cardBg: Color, textColor: Color, mutedColor: Color) {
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = CoffeeAmber,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(text = title, fontSize = 12.sp, color = mutedColor)
                Text(text = value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = textColor)
                Text(text = description, fontSize = 11.sp, color = CoffeeAmber, fontWeight = FontWeight.Medium)
            }
        }
    }
}
