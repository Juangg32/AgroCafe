package org.example.project

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

enum class Screen {
    LOGIN,
    REGISTER,
    DASHBOARD,
    SCANNER,
    AGRONOMIC_CAPTURE,
    MICRO_LOTS,
    NOTIFICATIONS,
    SETTINGS
}

@Composable
fun App() {
    var currentScreen by remember { mutableStateOf(Screen.LOGIN) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var currentUsername by remember { mutableStateOf("Juan Pérez") }
    var currentUserRole by remember { mutableStateOf("Propietario") }

    // Sensor / Estado para modo nocturno automático y manual
    var isDarkMode by remember { mutableStateOf(false) }
    var isManualOverride by remember { mutableStateOf(false) }

    // Estado de conectividad de red (WiFi / Datos móviles)
    var isOnline by remember { mutableStateOf(true) }

    // Integración del sensor de luz físico del teléfono (Android Sensor.TYPE_LIGHT)
    rememberAmbientLightDetector { lux ->
        if (!isManualOverride) {
            isDarkMode = (lux < 10f)
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val biometricAuthenticator = rememberBiometricAuthenticator()

    MaterialTheme(
        colorScheme = if (isDarkMode) darkColorScheme() else lightColorScheme()
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            when (currentScreen) {
                Screen.LOGIN -> LoginScreen(
                    onLoginClick = { username, password ->
                        coroutineScope.launch {
                            isLoading = true
                            errorMessage = null
                            val response = AuthService.login(username, password)
                            isLoading = false
                            if (response.success) {
                                isOnline = true
                                currentUsername = response.username ?: username
                                currentUserRole = response.role ?: "Propietario"
                                currentScreen = Screen.DASHBOARD
                            } else {
                                isOnline = false
                                errorMessage = response.message
                                currentUsername = if (username.isNotBlank()) username else "Juan Pérez"
                            }
                        }
                    },
                    onBiometricLoginClick = {
                        biometricAuthenticator.authenticate(
                            title = "Autenticación AgroCafé",
                            subtitle = "Coloca tu huella dactilar para acceder",
                            onSuccess = {
                                errorMessage = null
                                currentScreen = Screen.DASHBOARD
                            },
                            onError = { err ->
                                errorMessage = err
                            }
                        )
                    },
                    onDemoLoginClick = {
                        val response = AuthService.getDemoLoginResponse(currentUsername, currentUserRole)
                        currentUsername = response.username ?: "Juan Pérez"
                        currentUserRole = response.role ?: "Propietario"
                        errorMessage = null
                        currentScreen = Screen.DASHBOARD
                    },
                    onNavigateToRegister = {
                        errorMessage = null
                        currentScreen = Screen.REGISTER
                    },
                    isLoading = isLoading,
                    errorMessage = errorMessage
                )

                Screen.REGISTER -> RegisterScreen(
                    onBackClick = {
                        errorMessage = null
                        currentScreen = Screen.LOGIN
                    },
                    onRegisterSubmit = { fullName, email, role, password ->
                        coroutineScope.launch {
                            isLoading = true
                            errorMessage = null
                            val response = AuthService.register(fullName, email, role, password)
                            isLoading = false
                            if (response.success) {
                                isOnline = true
                                currentUsername = fullName
                                currentUserRole = role
                                currentScreen = Screen.DASHBOARD
                            } else {
                                isOnline = false
                                errorMessage = response.message
                            }
                        }
                    },
                    isLoading = isLoading
                )
                Screen.DASHBOARD -> DashboardScreen(
                    username = currentUsername,
                    role = currentUserRole,
                    isDarkMode = isDarkMode,
                    isOnline = isOnline,
                    onToggleTheme = {
                        isDarkMode = !isDarkMode
                        isManualOverride = true
                    },
                    onOpenScanner = {
                        currentScreen = Screen.SCANNER
                    },
                    onOpenAgronomicCapture = {
                        currentScreen = Screen.AGRONOMIC_CAPTURE
                    },
                    onOpenMicroLots = {
                        currentScreen = Screen.MICRO_LOTS
                    },
                    onOpenNotifications = {
                        currentScreen = Screen.NOTIFICATIONS
                    },
                    onOpenSettings = {
                        currentScreen = Screen.SETTINGS
                    },
                    onLogout = {
                        currentUsername = ""
                        currentUserRole = "Propietario"
                        errorMessage = null
                        currentScreen = Screen.LOGIN
                    }
                )

                Screen.SCANNER -> BarcodeScannerScreen(
                    onCloseScanner = {
                        currentScreen = Screen.DASHBOARD
                    }
                )

                Screen.AGRONOMIC_CAPTURE -> AgronomicCaptureScreen(
                    username = currentUsername,
                    isDarkMode = isDarkMode,
                    onBack = { currentScreen = Screen.DASHBOARD },
                    onSubmitSuccess = { currentScreen = Screen.DASHBOARD }
                )

                Screen.MICRO_LOTS -> MicroLotsScreen(
                    isDarkMode = isDarkMode,
                    onBack = { currentScreen = Screen.DASHBOARD }
                )

                Screen.NOTIFICATIONS -> NotificationsScreen(
                    isDarkMode = isDarkMode,
                    onBack = { currentScreen = Screen.DASHBOARD }
                )

                Screen.SETTINGS -> SettingsScreen(
                    username = currentUsername,
                    role = currentUserRole,
                    isDarkMode = isDarkMode,
                    onToggleTheme = {
                        isDarkMode = !isDarkMode
                        isManualOverride = true
                    },
                    onTriggerBiometrics = {
                        biometricAuthenticator.authenticate(
                            title = "Seguridad Biométrica",
                            subtitle = "Confirma tu huella digital en AgroCafé",
                            onSuccess = {},
                            onError = {}
                        )
                    },
                    onBack = { currentScreen = Screen.DASHBOARD }
                )
            }
        }
    }
}
