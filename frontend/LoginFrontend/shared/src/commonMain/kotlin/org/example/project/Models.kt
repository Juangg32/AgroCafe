package org.example.project

import kotlinx.serialization.Serializable

@Serializable
data class LoginRequest(
    val username: String,
    val password: String
)

@Serializable
data class LoginResponse(
    val success: Boolean,
    val message: String,
    val role: String? = null,
    val username: String? = null
)

@Serializable
data class RegisterRequest(
    val fullName: String,
    val email: String,
    val role: String,
    val password: String
)

@Serializable
data class ForgotPasswordRequest(
    val email: String
)

@Serializable
data class ResetPasswordRequest(
    val email: String,
    val code: String = "",
    val token: String = "",
    val newPassword: String
)

@Serializable
data class ChangePasswordRequest(
    val email: String = "",
    val username: String = "",
    val oldPassword: String,
    val newPassword: String
)

@Serializable
data class CoffeeLotScan(
    val code: String,
    val lotName: String,
    val variety: String,
    val weightKg: Double,
    val moistureContent: String,
    val qualityGrade: String,
    val scanTimestamp: String
)

@Serializable
data class Parcela(
    val id: String,
    val nombre: String,
    val comunidad: String,
    val altitud: Double,
    val variedad: String,
    val productorUsername: String
)

@Serializable
data class CosechaRequest(
    val id: String,
    val parcelaId: String,
    val productorUsername: String,
    val recolectorUsername: String,
    val comunidad: String,
    val variedad: String,
    val kilogramos: Double,
    val humedad: Double,
    val altitud: Double,
    val fechaCorte: String,
    val observaciones: String = ""
)

@Serializable
data class MicroLote(
    val id: String,
    val codigo: String,
    val productorUsername: String,
    val parcelaId: String,
    val variedad: String,
    val kilogramos: Double,
    val estado: String,
    val fechaRegistro: String
)

@Serializable
data class MacroLote(
    val id: String,
    val codigo: String,
    val variedad: String,
    val kilogramosTotales: Double,
    val estado: String,
    val microLoteIds: List<String>
)

@Serializable
data class AlertaClimatica(
    val id: String,
    val titulo: String,
    val mensaje: String,
    val tipo: String,
    val fecha: String,
    val parcelaId: String? = null
)

@Serializable
data class WeatherData(
    val temperature_2m: Double = 22.5,
    val relative_humidity_2m: Int = 80,
    val precipitation: Double = 0.0,
    val weather_code: Int = 0
)

@Serializable
data class WeatherResponse(
    val location: String = "Tulancingo, Hidalgo",
    val current: WeatherData = WeatherData()
)
