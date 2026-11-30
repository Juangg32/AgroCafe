package org.example.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.default.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val DeepCoffeeGreen = Color(0xFF1B4D3E)
private val BrightForestGreen = Color(0xFF2D7D46)
private val CoffeeAmber = Color(0xFFC67C4E)
private val WarmBackground = Color(0xFFF9F6F0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgronomicCaptureScreen(
    username: String,
    isDarkMode: Boolean,
    onBack: () -> Unit,
    onSubmitSuccess: () -> Unit
) {
    var parcelaNombre by remember { mutableStateOf("Parcela El Mirador") }
    var comunidad by remember { mutableStateOf("Comunidad Alta Vista") }
    var variedad by remember { mutableStateOf("Caturra") }
    var kilogramos by remember { mutableStateOf("45.0") }
    var humedad by remember { mutableStateOf("11.5") }
    var altitud by remember { mutableStateOf("1450") }
    var observaciones by remember { mutableStateOf("Corte de grano maduro seleccionado.") }
    var isLoading by remember { mutableStateOf(false) }
    var successMessage by remember { mutableStateOf<String?>(null) }

    val coroutineScope = rememberCoroutineScope()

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
                    text = "Registro Agronómico (RN-M-02)",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(text = "Captura con Soporte Offline (RN-M-04)", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textColor)
                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = username,
                        onValueChange = {},
                        label = { Text("Productor / Recolector") },
                        modifier = Modifier.fillMaxWidth(),
                        readOnly = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = parcelaNombre,
                        onValueChange = { parcelaNombre = it },
                        label = { Text("Parcela y Código") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = comunidad,
                        onValueChange = { comunidad = it },
                        label = { Text("Comunidad") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = variedad,
                        onValueChange = { variedad = it },
                        label = { Text("Variedad (Arábiga, Caturra, Typica)") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = kilogramos,
                            onValueChange = { kilogramos = it },
                            label = { Text("Kilogramos (Kg)") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = humedad,
                            onValueChange = { humedad = it },
                            label = { Text("Humedad (%)") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = altitud,
                        onValueChange = { altitud = it },
                        label = { Text("Altitud (msnm)") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = observaciones,
                        onValueChange = { observaciones = it },
                        label = { Text("Observaciones") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    if (successMessage != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(text = successMessage!!, color = BrightForestGreen, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Button(
                        onClick = {
                            coroutineScope.launch {
                                isLoading = true
                                val cosecha = CosechaRequest(
                                    id = "C-${System.currentTimeMillis()}",
                                    productorUsername = username,
                                    recolectorUsername = username,
                                    comunidad = comunidad,
                                    parcelaId = parcelaNombre,
                                    variedad = variedad,
                                    kilogramos = kilogramos.toDoubleOrNull() ?: 0.0,
                                    humedad = humedad.toDoubleOrNull() ?: 0.0,
                                    altitud = altitud.toDoubleOrNull() ?: 0.0,
                                    fechaCorte = "2026-06-06",
                                    observaciones = observaciones
                                )
                                val success = AuthService.registerCosecha(cosecha)
                                isLoading = false
                                if (success) {
                                    successMessage = "¡Cosecha sincronizada con el servidor y micro-lote QR generado!"
                                } else {
                                    successMessage = "Sin conexión: Cosecha guardada en cola local offline y lista para sincronizar."
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrightForestGreen)
                    ) {
                        Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Guardar / Sincronizar Cosecha", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }
}
