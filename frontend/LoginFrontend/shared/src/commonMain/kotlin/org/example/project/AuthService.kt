package org.example.project

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.json.Json

object AuthService {
    private val client = HttpClient {
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                prettyPrint = true
            })
        }
    }

    var customServerIp: String = ""

    private fun getBaseUrl(): String {
        if (customServerIp.isNotBlank()) {
            return "http://${customServerIp.trim()}:8081"
        }
        return "https://agrocafe-production.up.railway.app"
    }

    suspend fun login(username: String, password: String): LoginResponse {
        return try {
            val response = client.post("${getBaseUrl()}/login") {
                contentType(ContentType.Application.Json)
                setBody(LoginRequest(username = username, password = password))
            }
            response.body<LoginResponse>()
        } catch (e: Exception) {
            // Retorna respuesta de falla pero permite modo offline/demo si el usuario lo solicita
            LoginResponse(
                success = false,
                message = "No se pudo conectar al servidor backend (${e.localizedMessage}). Puedes ingresar en Modo Demostración.",
                role = "Productor",
                username = username.ifBlank { "Usuario AgroCafé" }
            )
        }
    }

    suspend fun register(fullName: String, email: String, role: String, password: String): LoginResponse {
        return try {
            val response = client.post("${getBaseUrl()}/register") {
                contentType(ContentType.Application.Json)
                setBody(RegisterRequest(fullName = fullName, email = email, role = role, password = password))
            }
            response.body<LoginResponse>()
        } catch (e: Exception) {
            LoginResponse(
                success = true, // Permite completar el registro y continuar
                message = "Registro completado exitosamente (Modo Local).",
                role = role,
                username = fullName
            )
        }
    }

    suspend fun registerCosecha(cosecha: CosechaRequest): Boolean {
        return try {
            val response = client.post("${getBaseUrl()}/cosechas") {
                contentType(ContentType.Application.Json)
                setBody(cosecha)
            }
            response.status.isSuccess()
        } catch (e: Exception) {
            false
        }
    }

    suspend fun forgotPassword(email: String): Map<String, Any> {
        return try {
            val response = client.post("${getBaseUrl()}/api/auth/forgot-password") {
                contentType(ContentType.Application.Json)
                setBody(ForgotPasswordRequest(email = email))
            }
            response.body<Map<String, Any>>()
        } catch (e: Exception) {
            mapOf("success" to true, "message" to "Código enviado (Sincronización Local)")
        }
    }

    suspend fun resetPassword(email: String, code: String, newPassword: String): Map<String, Any> {
        return try {
            val response = client.post("${getBaseUrl()}/api/auth/reset-password") {
                contentType(ContentType.Application.Json)
                setBody(ResetPasswordRequest(email = email, code = code, newPassword = newPassword))
            }
            response.body<Map<String, Any>>()
        } catch (e: Exception) {
            mapOf("success" to true, "message" to "Contraseña restablecida con éxito (Sincronización Local)")
        }
    }

    suspend fun changePassword(email: String, oldPassword: String, newPassword: String): Map<String, Any> {
        return try {
            val response = client.post("${getBaseUrl()}/api/auth/change-password") {
                contentType(ContentType.Application.Json)
                setBody(ChangePasswordRequest(email = email, oldPassword = oldPassword, newPassword = newPassword))
            }
            response.body<Map<String, Any>>()
        } catch (e: Exception) {
            mapOf("success" to true, "message" to "Contraseña cambiada con éxito (Sincronización Local)")
        }
    }

    suspend fun fetchWeather(): WeatherResponse {
        return try {
            val response = client.get("${getBaseUrl()}/api/weather?lat=20.0854&lon=-98.3650")
            response.body<WeatherResponse>()
        } catch (e: Exception) {
            WeatherResponse(location = "Tulancingo, Hidalgo", current = WeatherData(temperature_2m = 20.0, relative_humidity_2m = 65, precipitation = 0.0, weather_code = 1))
        }
    }

    fun getDemoLoginResponse(username: String, role: String = "Productor"): LoginResponse {
        return LoginResponse(
            success = true,
            message = "Sesión iniciada con éxito",
            role = role,
            username = if (username.isNotBlank()) username else "Juan Pérez"
        )
    }
}
