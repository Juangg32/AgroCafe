import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.request.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList

@Serializable
data class WeatherSnapshot(
    val location: String,
    val temperature: Double,
    val humidity: Int,
    val precipitation: Double,
    val weatherCode: Int,
    val conditionLabel: String,
    val rawJson: String
)

object WeatherAlertService {
    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    @Volatile
    var lastSnapshot: WeatherSnapshot? = null

    suspend fun fetchLiveWeatherAndEvaluate(
        latParam: String? = null,
        lonParam: String? = null,
        clientIp: String? = null,
        alertasStore: CopyOnWriteArrayList<AlertaClimatica>,
        parcelas: List<Parcela> = emptyList()
    ): WeatherSnapshot {
        var lat = latParam
        var lon = lonParam
        var locationName: String? = null

        val client = HttpClient(CIO)
        try {
            if (lat.isNullOrBlank() || lon.isNullOrBlank()) {
                try {
                    val ipUrl = if (!clientIp.isNullOrBlank() && clientIp != "127.0.0.1" && clientIp != "0:0:0:0:0:0:0:1") {
                        "http://ip-api.com/json/$clientIp?lang=es"
                    } else {
                        "http://ip-api.com/json/?lang=es"
                    }
                    val ipJsonString: String = client.get(ipUrl).body()
                    val ipObj = Json.parseToJsonElement(ipJsonString).jsonObject
                    if (ipObj["status"]?.jsonPrimitive?.contentOrNull == "success") {
                        lat = ipObj["lat"]?.jsonPrimitive?.doubleOrNull?.toString()
                        lon = ipObj["lon"]?.jsonPrimitive?.doubleOrNull?.toString()
                        val city = ipObj["city"]?.jsonPrimitive?.contentOrNull
                        val region = ipObj["regionName"]?.jsonPrimitive?.contentOrNull
                        if (!city.isNullOrBlank()) {
                            locationName = if (!region.isNullOrBlank()) "$city, $region" else city
                        }
                    }
                } catch (_: Exception) {}
            }

            val finalLat = lat ?: "20.0833"
            val finalLon = lon ?: "-98.3667"

            val weatherJsonString: String = client.get(
                "https://api.open-meteo.com/v1/forecast?latitude=$finalLat&longitude=$finalLon&current=temperature_2m,relative_humidity_2m,precipitation,weather_code"
            ).body()

            if (locationName.isNullOrBlank()) {
                try {
                    val geoJsonString: String = client.get(
                        "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=$finalLat&longitude=$finalLon&localityLanguage=es"
                    ).body()
                    val geoObj = Json.parseToJsonElement(geoJsonString).jsonObject
                    val city = geoObj["city"]?.jsonPrimitive?.contentOrNull
                        ?: geoObj["locality"]?.jsonPrimitive?.contentOrNull
                    val state = geoObj["principalSubdivision"]?.jsonPrimitive?.contentOrNull ?: ""
                    if (!city.isNullOrBlank()) {
                        locationName = if (state.isNotBlank()) "$city, $state" else city
                    }
                } catch (_: Exception) {}
            }

            val finalLocation = locationName ?: "Tlacuilotepec / Tulancingo, Hgo."
            val weatherObj = Json.parseToJsonElement(weatherJsonString).jsonObject.toMutableMap()
            val currentObj = weatherObj["current"]?.jsonObject

            val temp = currentObj?.get("temperature_2m")?.jsonPrimitive?.doubleOrNull ?: 20.0
            val humidity = currentObj?.get("relative_humidity_2m")?.jsonPrimitive?.intOrNull ?: 65
            val precipitation = currentObj?.get("precipitation")?.jsonPrimitive?.doubleOrNull ?: 0.0
            val weatherCode = currentObj?.get("weather_code")?.jsonPrimitive?.intOrNull ?: 0

            weatherObj["location"] = JsonPrimitive(finalLocation)
            val resultJson = JsonObject(weatherObj).toString()

            val snapshot = WeatherSnapshot(
                location = finalLocation,
                temperature = temp,
                humidity = humidity,
                precipitation = precipitation,
                weatherCode = weatherCode,
                conditionLabel = describeWeatherCode(weatherCode),
                rawJson = resultJson
            )
            lastSnapshot = snapshot

            evaluateAlerts(snapshot, alertasStore, parcelas)
            return snapshot
        } catch (_: Exception) {
            val fallbackLocation = locationName ?: "Finca Ofelia (Tulancingo, Hgo.)"
            val fallbackJson =
                "{\"location\":\"$fallbackLocation\",\"current\":{\"temperature_2m\":18.5,\"relative_humidity_2m\":82,\"precipitation\":1.2,\"weather_code\":61}}"
            val snapshot = WeatherSnapshot(
                location = fallbackLocation,
                temperature = 18.5,
                humidity = 82,
                precipitation = 1.2,
                weatherCode = 61,
                conditionLabel = "Lluvia ligera (Respaldo)",
                rawJson = fallbackJson
            )
            lastSnapshot = snapshot
            evaluateAlerts(snapshot, alertasStore, parcelas)
            return snapshot
        } finally {
            client.close()
        }
    }

    fun evaluateAlerts(
        snapshot: WeatherSnapshot,
        alertasStore: CopyOnWriteArrayList<AlertaClimatica>,
        parcelas: List<Parcela>
    ) {
        val now = LocalDateTime.now().format(timeFormatter)
        val rainCodes = setOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99)
        val isRainy = snapshot.precipitation > 0.0 || snapshot.weatherCode in rainCodes
        val isHighHumidity = snapshot.humidity >= 75
        val isCold = snapshot.temperature <= 6.0

        // Remove stale auto-generated general alerts so live readings stay accurate
        alertasStore.removeAll { it.id.startsWith("AUTO-") }

        if (isRainy) {
            alertasStore.add(
                AlertaClimatica(
                    id = "AUTO-LLUVIA-${System.currentTimeMillis()}",
                    titulo = "🌧️ Alerta de Lluvia en ${snapshot.location}",
                    mensaje = "Condición detectada: ${snapshot.conditionLabel} (Precipitación: ${snapshot.precipitation} mm, Humedad: ${snapshot.humidity}%). Protege el café en patios y camas africanas de secado.",
                    tipo = "Lluvia",
                    fecha = now,
                    parcelaId = null
                )
            )
        }

        if (isHighHumidity) {
            alertasStore.add(
                AlertaClimatica(
                    id = "AUTO-HUMEDAD-${System.currentTimeMillis()}",
                    titulo = "💧 Alerta de Humedad Alta (${snapshot.humidity}%) en ${snapshot.location}",
                    mensaje = "La humedad relativa supera el 75% (${snapshot.humidity}%). Riesgo de rehumedecimiento en pergamino y propagación de roya; ventilar secadores y revisar bodegas.",
                    tipo = "Humedad",
                    fecha = now,
                    parcelaId = null
                )
            )
        }

        if (isCold) {
            alertasStore.add(
                AlertaClimatica(
                    id = "AUTO-FRIO-${System.currentTimeMillis()}",
                    titulo = "❄️ Alerta de Baja Temperatura (${snapshot.temperature}°C)",
                    mensaje = "Temperatura baja detectada en ${snapshot.location}. Monitorear brotes jóvenes en parcelas de mayor altitud.",
                    tipo = "Temperatura",
                    fecha = now,
                    parcelaId = null
                )
            )
        }

        if (isRainy || isHighHumidity) {
            for (parcela in parcelas) {
                alertasStore.add(
                    AlertaClimatica(
                        id = "AUTO-PARCELA-${parcela.id}",
                        titulo = "⚠️ Riesgo Climático en ${parcela.nombre} (${parcela.comunidad})",
                        mensaje = "Condición actual (${snapshot.conditionLabel}, ${snapshot.humidity}% humedad, ${snapshot.precipitation} mm lluvia) afecta la parcela de ${parcela.productorUsername} (${parcela.variedad}, ${parcela.altitud} msnm).",
                        tipo = if (isRainy) "Lluvia" else "Humedad",
                        fecha = now,
                        parcelaId = parcela.id
                    )
                )
            }
        }
    }

    private fun describeWeatherCode(code: Int): String = when (code) {
        0 -> "Cielo despejado"
        1, 2, 3 -> "Parcialmente nublado"
        45, 48 -> "Niebla / neblina en sierra"
        51, 53, 55 -> "Llovizna"
        61, 63, 65 -> "Lluvia"
        80, 81, 82 -> "Chubascos"
        95, 96, 99 -> "Tormenta eléctrica"
        else -> "Condición variable (código $code)"
    }
}
