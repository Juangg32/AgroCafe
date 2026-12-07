import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AgroCafeFeaturesTest {

    @Test
    fun `pdf generator produces valid multi-section PDF binary`() {
        val bytes = PdfGenerator.generateDocument(
            title = "FACTURA COMERCIAL - AGROCAFE",
            subtitle = "Prueba unitaria de generacion PDF",
            metadataLine = "Folio: FAC-001 | Fecha: 2026-12-06",
            sections = listOf(
                "DATOS GENERALES" to listOf(
                    "Productor: Juan Perez (Finca Ofelia)",
                    "Variedad: Caturra Lavado (86.5 pts SCA)",
                    "Total a pagar: \$18,500.00 MXN"
                ),
                "CONDICIONES ETICAS" to listOf(
                    "Incluye costos operativos, transporte e ingreso digno familiar."
                )
            )
        )

        val content = String(bytes, StandardCharsets.ISO_8859_1)
        assertTrue(content.startsWith("%PDF-1.4"), "PDF debe iniciar con encabezado %PDF-1.4")
        assertTrue(content.contains("%%EOF"), "PDF debe finalizar con marcador %%EOF")
        assertTrue(content.contains("FACTURA COMERCIAL - AGROCAFE"), "PDF debe contener el titulo")
        assertTrue(content.contains("xref"), "PDF debe incluir tabla xref valida")
    }

    @Test
    fun `weather alert service generates rain and humidity alerts automatically`() {
        val alertas = CopyOnWriteArrayList<AlertaClimatica>()
        val parcelas = listOf(
            Parcela(
                id = "P-10",
                nombre = "El Mirador",
                comunidad = "Alta Vista",
                altitud = 1550.0,
                superficieHectareas = 3.2,
                coordenadasGps = "20.0854, -98.3650",
                variedad = "Caturra",
                productorUsername = "Juan Perez"
            )
        )

        val rainySnapshot = WeatherSnapshot(
            location = "Tulancingo, Hidalgo",
            temperature = 17.5,
            humidity = 86,
            precipitation = 4.2,
            weatherCode = 63,
            conditionLabel = "Lluvia",
            rawJson = "{}"
        )

        WeatherAlertService.evaluateAlerts(rainySnapshot, alertas, parcelas)

        assertTrue(alertas.any { it.tipo == "Lluvia" && it.id.startsWith("AUTO-LLUVIA-") })
        assertTrue(alertas.any { it.tipo == "Humedad" && it.id.startsWith("AUTO-HUMEDAD-") })
        assertTrue(alertas.any { it.parcelaId == "P-10" })
        assertEquals(3, alertas.size)

        // When weather clears up, stale AUTO-* alerts are replaced and count drops to 0
        val clearSnapshot = WeatherSnapshot(
            location = "Tulancingo, Hidalgo",
            temperature = 23.0,
            humidity = 52,
            precipitation = 0.0,
            weatherCode = 0,
            conditionLabel = "Cielo despejado",
            rawJson = "{}"
        )
        WeatherAlertService.evaluateAlerts(clearSnapshot, alertas, parcelas)
        assertEquals(0, alertas.size)
    }
}
