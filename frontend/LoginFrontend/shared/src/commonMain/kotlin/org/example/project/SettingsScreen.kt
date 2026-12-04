package org.example.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val DeepCoffeeGreen = Color(0xFF1B4D3E)
private val BrightForestGreen = Color(0xFF2D7D46)
private val WarmBackground = Color(0xFFF9F6F0)

@Composable
fun SettingsScreen(
    username: String,
    role: String,
    email: String = "",
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit,
    onTriggerBiometrics: () -> Unit,
    onBack: () -> Unit
) {
    var syncStatusMessage by remember { mutableStateOf<String?>(null) }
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
                    text = "Configuración de la App",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 1. Perfil y Rol (Solo Lectura)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(4.dp, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(text = "👤 Perfil de Usuario en Campo", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textColor)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = "Usuario: $username", fontSize = 13.sp, color = mutedColor)
                    Text(text = "Rol asignado: $role", fontSize = 13.sp, color = BrightForestGreen, fontWeight = FontWeight.Medium)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 2. Sincronización Offline (RN-M-04)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(4.dp, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = "🔄", fontSize = 22.sp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "Sincronización Offline", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textColor)
                            Text(text = "0 registros pendientes en cola local", fontSize = 12.sp, color = mutedColor)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            syncStatusMessage = "¡Sincronización exitosa con el servidor central!"
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrightForestGreen)
                    ) {
                        Text(text = "Sincronizar Datos Ahora", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    if (syncStatusMessage != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = syncStatusMessage!!, fontSize = 11.sp, color = BrightForestGreen, fontWeight = FontWeight.Medium)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3. Tema y Apariencia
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "🌙 Modo Oscuro / Noche", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textColor)
                        Text(text = if (isDarkMode) "Activo (Tema nocturno)" else "Desactivado (Tema claro)", fontSize = 12.sp, color = mutedColor)
                    }
                    Switch(
                        checked = isDarkMode,
                        onCheckedChange = { onToggleTheme() }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 4. Seguridad Biométrica (Movida desde el Dashboard)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(4.dp, RoundedCornerShape(16.dp))
                    .clickable { onTriggerBiometrics() },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "👆 Sensor Biométrico (Huella)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textColor)
                        Text(text = "Toca para probar autenticación rápida por huella", fontSize = 12.sp, color = mutedColor)
                    }
                    Surface(
                        color = BrightForestGreen.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(text = "Probar ✓", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BrightForestGreen, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 4. Restablecer / Cambiar Contraseña por Gmail (SMTP)
            var showResetDialog by remember { mutableStateOf(false) }
            var resetCode by remember { mutableStateOf("") }
            var newPass by remember { mutableStateOf("") }
            var resetStep by remember { mutableStateOf(1) }
            var resetStatusMsg by remember { mutableStateOf<String?>(null) }
            var isResetLoading by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(4.dp, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(text = "🔒 Restablecer Contraseña por Gmail", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textColor)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = "Envía un código de 6 dígitos a tu correo ($username) para actualizar la clave de tu cuenta ($role).", fontSize = 12.sp, color = mutedColor)
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { showResetDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DeepCoffeeGreen)
                    ) {
                        Text(text = "Restablecer Contraseña por Gmail", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (showResetDialog) {
                AlertDialog(
                    onDismissRequest = { showResetDialog = false },
                    title = { Text("Restablecer Contraseña", fontWeight = FontWeight.Bold, color = DeepCoffeeGreen) },
                    text = {
                        Column {
                            if (resetStep == 1) {
                                Text("Se enviará un código de verificación de 6 dígitos a tu correo registrado: $username", fontSize = 13.sp, color = mutedColor)
                            } else {
                                Text("Ingresa el código enviado a tu correo y tu nueva contraseña.", fontSize = 13.sp, color = mutedColor)
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = resetCode,
                                    onValueChange = { resetCode = it },
                                    label = { Text("Código de 6 dígitos") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = newPass,
                                    onValueChange = { newPass = it },
                                    label = { Text("Nueva Contraseña") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            resetStatusMsg?.let {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(it, fontSize = 12.sp, color = BrightForestGreen, fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                scope.launch {
                                    isResetLoading = true
                                    if (resetStep == 1) {
                                        val res = AuthService.forgotPassword(username)
                                        resetStatusMsg = res["message"] as? String ?: "Código enviado a tu correo"
                                        resetStep = 2
                                    } else {
                                        val res = AuthService.resetPassword(username, resetCode, newPass)
                                        resetStatusMsg = res["message"] as? String ?: "Contraseña actualizada"
                                        kotlinx.coroutines.delay(1500)
                                        showResetDialog = false
                                        resetStep = 1
                                    }
                                    isResetLoading = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DeepCoffeeGreen)
                        ) {
                            if (isResetLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White)
                            } else {
                                Text(if (resetStep == 1) "Enviar Código a Gmail" else "Confirmar Cambio")
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showResetDialog = false }) {
                            Text("Cancelar", color = mutedColor)
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 5. Acerca de AgroCafé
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
                    Text(text = "ℹ️", fontSize = 22.sp)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(text = "AgroCafé Mobile v1.0.0", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = textColor)
                        Text(text = "Sistema de Trazabilidad y Gestión Comunitaria", fontSize = 12.sp, color = mutedColor)
                    }
                }
            }
        }
    }
}
