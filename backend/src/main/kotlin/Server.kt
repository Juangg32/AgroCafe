import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.*
import io.ktor.server.sessions.*
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.request.*
import io.ktor.client.call.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

@Serializable
data class User(
    val username: String,
    val password: String,
    val role: String,
    val fullName: String? = null,
    val email: String? = null
)

@Serializable
data class AgroUserSession(val email: String, val name: String, var role: String)

fun checkAdminAccess(session: AgroUserSession?): String? {
    if (session == null) return null
    if (!session.role.equals("Administrador", ignoreCase = true) && !session.role.equals("Propietario", ignoreCase = true)) {
        return session.role
    }
    return null
}

@Serializable
data class LoginRequest(
    val username: String,
    val password: String
)

@Serializable
data class RegisterRequest(
    val fullName: String,
    val email: String,
    val role: String,
    val password: String
)

@Serializable
data class ForgotPasswordRequest(val email: String)

@Serializable
data class ResetPasswordRequest(val email: String, val code: String, val newPassword: String)

@Serializable
data class ChangePasswordRequest(val email: String, val oldPassword: String, val newPassword: String)

object PasswordEncoder {
    private const val DEFAULT_SALT = "AgroCafeFincaOfelia2026"

    fun hashPassword(password: String, salt: String = DEFAULT_SALT): String {
        return try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val salted = "$salt:$password"
            val hashBytes = digest.digest(salted.toByteArray(Charsets.UTF_8))
            hashBytes.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            password
        }
    }

    fun verifyPassword(inputPassword: String, storedPassword: String, salt: String = DEFAULT_SALT): Boolean {
        if (inputPassword == storedPassword) return true
        val computed = hashPassword(inputPassword, salt)
        return computed.equals(storedPassword, ignoreCase = true)
    }
}

fun renderAccessDeniedPage(userRole: String): String {
    return """
        <!DOCTYPE html>
        <html lang="es">
        <head>
            <meta charset="UTF-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0">
            <title>AgroCafé - Acceso Denegado (403)</title>
            <style>
                body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #FEF2F2; display: flex; justify-content: center; align-items: center; min-height: 100vh; margin: 0; color: #991B1B; }
                .card { background: white; padding: 40px; border-radius: 20px; box-shadow: 0 10px 30px rgba(0,0,0,0.1); text-align: center; max-width: 450px; border: 2px solid #FCA5A5; }
                .btn { background: #DC2626; color: white; padding: 12px 24px; border-radius: 10px; text-decoration: none; font-weight: bold; display: inline-block; margin-top: 20px; }
            </style>
        </head>
        <body>
            <div class="card">
                <div style="font-size: 50px;">⛔</div>
                <h2 style="margin-top: 10px;">403 - Acceso Restringido</h2>
                <p>Tu rol de usuario actual (<b>$userRole</b>) no cuenta con permisos administrativos suficientes para acceder a este módulo.</p>
                <a href="/" class="btn">Volver al Inicio</a>
            </div>
        </body>
        </html>
    """.trimIndent()
}

object NotificationManager {
    private val clients = CopyOnWriteArrayList<io.ktor.utils.io.ByteWriteChannel>()

    fun registerClient(channel: io.ktor.utils.io.ByteWriteChannel) {
        clients.add(channel)
    }

    fun unregisterClient(channel: io.ktor.utils.io.ByteWriteChannel) {
        clients.remove(channel)
    }

    fun sendNotification(title: String, message: String, type: String = "info") {
        val json = """{"title":"${title.replace("\"", "\\\"")}","message":"${message.replace("\"", "\\\"")}","type":"$type","timestamp":${System.currentTimeMillis()}}"""
        val sseMessage = "data: $json\n\n"
        val deadClients = mutableListOf<io.ktor.utils.io.ByteWriteChannel>()

        GlobalScope.launch(Dispatchers.IO) {
            for (client in clients) {
                try {
                    client.writeFully(java.nio.ByteBuffer.wrap(sseMessage.toByteArray(Charsets.UTF_8)))
                    client.flush()
                } catch (_: Exception) {
                    deadClients.add(client)
                }
            }
            if (deadClients.isNotEmpty()) {
                clients.removeAll(deadClients.toSet())
            }
        }
    }
}

private val recoveryTokens = mutableMapOf<String, String>()

@Serializable
data class CompradorB2B(
    val id: String,
    val razonSocial: String,
    val pais: String,
    val rfc: String,
    val volumenInteresKg: Double,
    val tipoComprador: String,
    val correo: String,
    val telefono: String
)

@Serializable
data class SolicitudCotizacionB2B(
    val id: String,
    val compradorRazonSocial: String,
    val macroLoteCodigo: String,
    val cantidadKg: Double,
    val incoterm: String,
    val subtotalReferencial: Double,
    val estado: String,
    val guiaRastreoro: String
)

private val compradoresB2BStore = CopyOnWriteArrayList<CompradorB2B>()
private val solicitudesB2BStore = CopyOnWriteArrayList<SolicitudCotizacionB2B>()

@Serializable
data class LoginResponse(
    val success: Boolean,
    val message: String,
    val role: String? = null,
    val username: String? = null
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
data class Comunidad(
    val id: String,
    val nombre: String,
    val region: String
)

@Serializable
data class SolicitudCompra(
    val id: String,
    val compradorUsername: String,
    val macroLoteId: String,
    val kilogramos: Double,
    val estado: String
)

@Serializable
data class Venta(
    val id: String,
    val macroLoteId: String,
    val compradorUsername: String,
    val kgVendidos: Double,
    val precioKg: Double,
    val importeTotal: Double,
    val fecha: String
)

private val jsonFormat = Json {
    prettyPrint = true
    isLenient = true
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private val dataDir = File("data").apply { if (!exists()) mkdirs() }

private inline fun <reified T> loadStore(fileName: String, defaultItems: List<T>): CopyOnWriteArrayList<T> {
    val file = File(dataDir, fileName)
    if (file.exists()) {
        try {
            val content = file.readText()
            val list = jsonFormat.decodeFromString<List<T>>(content)
            if (list.isNotEmpty()) {
                println("Persistencia: Cargados ${list.size} elementos desde ${file.path}")
                return CopyOnWriteArrayList(list)
            }
        } catch (e: Exception) {
            println("Aviso al cargar ${file.path}: ${e.message}")
        }
    }
    saveStore(fileName, defaultItems)
    return CopyOnWriteArrayList(defaultItems)
}

private inline fun <reified T> saveStore(fileName: String, list: List<T>) {
    try {
        val file = File(dataDir, fileName)
        val content = jsonFormat.encodeToString(list)
        file.writeText(content)
        println("Persistencia: Guardados ${list.size} elementos en ${file.path}")
    } catch (e: Exception) {
        println("Aviso al guardar $fileName: ${e.message}")
    }
}

// Semillas de Datos Iniciales para Persistencia Permanente
private val defaultComunidades = listOf(
    Comunidad(id = "C-1", nombre = "Comunidad Alta Vista", region = "Zona Norte - Finca Ofelia"),
    Comunidad(id = "C-2", nombre = "Comunidad El Progreso", region = "Zona Sur - Finca Ofelia")
)

private val defaultParcelas = listOf(
    Parcela(id = "P-1", nombre = "Parcela La Cañada", comunidad = "Comunidad Alta Vista", altitud = 1520.0, variedad = "Caturra Especial", productorUsername = "productor1"),
    Parcela(id = "P-2", nombre = "Parcela El Roble", comunidad = "Comunidad El Progreso", altitud = 1390.0, variedad = "Typica de Altura", productorUsername = "productor2")
)

private val defaultMicrolotes = listOf(
    MicroLote(id = "ML-101", codigo = "ML-CATURRA-01", productorUsername = "productor1", parcelaId = "P-1", variedad = "Caturra Especial", kilogramos = 145.5, estado = "Disponible", fechaRegistro = "2026-06-01"),
    MicroLote(id = "ML-102", codigo = "ML-TYPICA-02", productorUsername = "productor2", parcelaId = "P-2", variedad = "Typica de Altura", kilogramos = 120.0, estado = "Disponible", fechaRegistro = "2026-06-02")
)

private val defaultMacroLotes = listOf(
    MacroLote(id = "ML-MACRO-1", codigo = "MACRO-2026", variedad = "Caturra & Typica", kilogramosTotales = 265.5, estado = "Disponible para Venta", microLoteIds = listOf("ML-101", "ML-102"))
)

private val defaultSolicitudes = listOf(
    SolicitudCompra(id = "SOL-001", compradorUsername = "comprador_b2b", macroLoteId = "MACRO-2026", kilogramos = 100.0, estado = "Pendiente de Aprobación")
)

private val defaultVentas = listOf(
    Venta(id = "V-001", macroLoteId = "MACRO-2026", compradorUsername = "comprador_b2b", kgVendidos = 100.0, precioKg = 78.50, importeTotal = 7850.0, fecha = "2026-06-06")
)

private val defaultAlertas = listOf(
    AlertaClimatica(id = "ALT-1", titulo = "Riesgo de Lluvia Intensa", mensaje = "Asegurar camas africanas de secado en Parcela La Cañada", tipo = "Clima", fecha = "2026-06-06")
)

private val comunidadesStore = loadStore("comunidades.json", defaultComunidades)
private val parcelasStore = loadStore("parcelas.json", defaultParcelas)
private val microlotesStore = loadStore("microlotes.json", defaultMicrolotes)
private val macroLotesStore = loadStore("macrolotes.json", defaultMacroLotes)
private val solicitudesCompraStore = loadStore("solicitudes.json", defaultSolicitudes)
private val ventasStore = loadStore("ventas.json", defaultVentas)
private val cosechasStore = loadStore<CosechaRequest>("cosechas.json", emptyList())
private val alertasStore = loadStore("alertas.json", defaultAlertas)

private val possibleUserFiles = listOf(
    File("data/users.json"),
    File("backend/src/main/resources/users.json"),
    File("src/main/resources/users.json"),
    File("users.json")
)

private fun resolveUsersFile(): File? {
    return possibleUserFiles.firstOrNull { it.exists() }
        ?: possibleUserFiles.firstOrNull { it.parentFile?.exists() == true }
        ?: File("data/users.json")
}

private fun loadUsers(): CopyOnWriteArrayList<User> {
    val list = mutableListOf<User>()
    try {
        DatabaseManager.getConnection()?.use { conn ->
            val stmt = conn.createStatement()
            val rs = stmt.executeQuery("SELECT email, username, password, role, fullName FROM usuarios")
            while (rs.next()) {
                list.add(
                    User(
                        email = rs.getString("email"),
                        username = rs.getString("username"),
                        password = rs.getString("password"),
                        role = rs.getString("role"),
                        fullName = rs.getString("fullName")
                    )
                )
            }
            if (list.isNotEmpty()) {
                println("Cargados ${list.size} usuarios desde MySQL de Railway.")
                return CopyOnWriteArrayList(list)
            }
        }
    } catch (e: Exception) {
        println("Aviso al cargar usuarios desde MySQL: ${e.message}")
    }

    try {
        val file = resolveUsersFile()
        if (file != null && file.exists()) {
            val content = file.readText()
            val jsonList = jsonFormat.decodeFromString<List<User>>(content)
            println("Cargados ${jsonList.size} usuarios desde ${file.absolutePath}")
            return CopyOnWriteArrayList(jsonList)
        }
    } catch (_: Exception) {}

    return CopyOnWriteArrayList(list)
}

private fun saveUsers(users: List<User>) {
    try {
        DatabaseManager.getConnection()?.use { conn ->
            val pstmt = conn.prepareStatement("""
                INSERT INTO usuarios (email, username, password, role, fullName) 
                VALUES (?, ?, ?, ?, ?) 
                ON DUPLICATE KEY UPDATE username=?, password=?, role=?, fullName=?
            """)
            for (u in users) {
                val mail = u.email ?: u.username
                pstmt.setString(1, mail)
                pstmt.setString(2, u.username)
                pstmt.setString(3, u.password)
                pstmt.setString(4, u.role)
                pstmt.setString(5, u.fullName ?: "")
                
                pstmt.setString(6, u.username)
                pstmt.setString(7, u.password)
                pstmt.setString(8, u.role)
                pstmt.setString(9, u.fullName ?: "")
                pstmt.addBatch()
            }
            pstmt.executeBatch()
            println("Usuarios sincronizados exitosamente en MySQL de Railway.")
        }
    } catch (e: Exception) {
        println("Aviso al guardar usuarios en MySQL: ${e.message}")
    }

    try {
        val file = resolveUsersFile()
        if (file != null) {
            val jsonString = jsonFormat.encodeToString(users)
            file.writeText(jsonString)
        }
    } catch (_: Exception) {}
}

object DatabaseManager {
    fun getConnection(): java.sql.Connection? {
        return try {
            val host = System.getenv("MYSQLHOST") ?: System.getenv("DB_HOST") ?: "localhost"
            val port = System.getenv("MYSQLPORT") ?: System.getenv("DB_PORT") ?: "3306"
            val db = System.getenv("MYSQLDATABASE") ?: System.getenv("DB_NAME") ?: "railway"
            val user = System.getenv("MYSQLUSER") ?: System.getenv("DB_USER") ?: "root"
            val pass = System.getenv("MYSQLPASSWORD") ?: System.getenv("DB_PASSWORD") ?: ""
            
            val jdbcUrl = "jdbc:mysql://$host:$port/$db?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true"
            java.sql.DriverManager.getConnection(jdbcUrl, user, pass)
        } catch (e: Exception) {
            println("Aviso: Conexión MySQL no disponible (${e.message}), operando con almacenamiento local JSON/memoria.")
            null
        }
    }

    fun initTables() {
        try {
            getConnection()?.use { conn ->
                val stmt = conn.createStatement()
                stmt.execute("""
                    CREATE TABLE IF NOT EXISTS usuarios (
                        email VARCHAR(255) PRIMARY KEY,
                        username VARCHAR(255),
                        password VARCHAR(255),
                        role VARCHAR(100),
                        fullName VARCHAR(255)
                    )
                """)
                stmt.execute("""
                    CREATE TABLE IF NOT EXISTS cosechas (
                        id VARCHAR(255) PRIMARY KEY,
                        parcelaId VARCHAR(255),
                        productorUsername VARCHAR(255),
                        recolectorUsername VARCHAR(255),
                        comunidad VARCHAR(255),
                        variedad VARCHAR(255),
                        kilogramos DOUBLE,
                        humedad DOUBLE,
                        altitud DOUBLE,
                        fechaCorte VARCHAR(255),
                        observaciones TEXT
                    )
                """)
                stmt.execute("""
                    CREATE TABLE IF NOT EXISTS microlotes (
                        id VARCHAR(255) PRIMARY KEY,
                        codigo VARCHAR(255),
                        productorUsername VARCHAR(255),
                        parcelaId VARCHAR(255),
                        variedad VARCHAR(255),
                        kilogramos DOUBLE,
                        estado VARCHAR(100),
                        fechaRegistro VARCHAR(255)
                    )
                """)
                stmt.execute("""
                    CREATE TABLE IF NOT EXISTS macrolotes (
                        id VARCHAR(255) PRIMARY KEY,
                        codigo VARCHAR(255),
                        variedad VARCHAR(255),
                        kilogramosTotales DOUBLE,
                        estado VARCHAR(100)
                    )
                """)
                stmt.execute("""
                    CREATE TABLE IF NOT EXISTS comunidades (
                        id VARCHAR(255) PRIMARY KEY,
                        nombre VARCHAR(255),
                        region VARCHAR(255)
                    )
                """)
                stmt.execute("""
                    CREATE TABLE IF NOT EXISTS ventas (
                        id VARCHAR(255) PRIMARY KEY,
                        macroLoteId VARCHAR(255),
                        comprador VARCHAR(255),
                        precioTotal DOUBLE,
                        fecha VARCHAR(255)
                    )
                """)
                println("Todas las tablas MySQL (usuarios, cosechas, microlotes, macrolotes, comunidades, ventas) inicializadas correctamente.")
            }
        } catch (e: Exception) {
            println("Aviso al inicializar tablas MySQL: ${e.message}")
        }
    }
}

fun main() {
    DatabaseManager.initTables()
    val users = loadUsers()

    val port = System.getenv("PORT")?.toInt() ?: 8081
    println("Iniciando servidor AgroCafé en el puerto $port (host 0.0.0.0) - Despliegue CI/CD Activo...")

    embeddedServer(Netty, port = port, host = "0.0.0.0") {
        install(CORS) {
            anyHost()
            allowHeader(HttpHeaders.ContentType)
            allowHeader(HttpHeaders.Authorization)
            allowHeader(HttpHeaders.Accept)
            allowHeader(HttpHeaders.Origin)
            allowHeader(HttpHeaders.AccessControlAllowOrigin)
            allowMethod(HttpMethod.Options)
            allowMethod(HttpMethod.Get)
            allowMethod(HttpMethod.Post)
            allowMethod(HttpMethod.Put)
            allowMethod(HttpMethod.Delete)
            allowNonSimpleContentTypes = true
        }

        install(Sessions) {
            cookie<AgroUserSession>("AGRO_SESSION_COOKIE") {
                cookie.path = "/"
                cookie.maxAgeInSeconds = 24 * 3600
            }
        }



        install(ContentNegotiation) {
            json(jsonFormat)
        }

        fun getWebNavbar(activeRoute: String = ""): String {
            val items = listOf(
                "/" to "🏠 Dashboard",
                "/admin/lotes-crud" to "🌱 Lotes Cosecha",
                "/admin/usuarios" to "👤 Usuarios",
                "/admin/comunidades" to "🏡 Comunidades",
                "/admin/macrolotes" to "📦 Macro-lotes",
                "/admin/microlotes-filtro" to "🔍 Micro-lotes",
                "/admin/financiero" to "💰 Prorrateo & Precios",
                "/admin/compradores-b2b" to "🤝 Compradores B2B",
                "/admin/catalogo-b2b" to "☕ Catálogo & Taza",
                "/admin/ventas" to "📄 Ventas",
                "/admin/reportes" to "📊 Reportes & Clima",
                "/admin/ajustes" to "⚙️ Ajustes"
            )

            val linksHtml = items.joinToString("") { (route, label) ->
                val isActive = route == activeRoute
                val activeStyle = if (isActive) "background: #2D7D46; color: white;" else ""
                "<a href=\"$route\" style=\"color: #E2E8F0; text-decoration: none; font-size: 13px; font-weight: 600; padding: 8px 16px; border-radius: 8px; transition: all 0.2s ease; $activeStyle\">$label</a>"
            }

            return "<nav class=\"navbar\">$linksHtml</nav>"
        }

        fun renderWebPage(title: String, activeRoute: String, sessionName: String, contentHtml: String): String {
            val menuItems = listOf(
                "/" to "🏠 Panel de Control",
                "/admin/lotes-crud" to "🌱 Gestión Agrícola",
                "/admin/catalogo-b2b" to "☕ Mercado B2B",
                "/admin/ventas" to "💰 Finanzas y Ventas",
                "/admin/reportes" to "📊 Reportes y Alertas",
                "/admin/usuarios" to "👤 Administración",
                "/verificar/MACRO-2026" to "🔍 Portal QR"
            )

            val sidebarLinks = menuItems.joinToString("") { (route, label) ->
                val isActive = route == activeRoute
                val activeClass = if (isActive) "sidebar-item active" else "sidebar-item"
                "<a href=\"$route\" class=\"$activeClass\">$label</a>"
            }

            return """
                <!DOCTYPE html>
                <html lang="es">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <title>AgroCafé - $title</title>
                    <link rel="icon" href="data:image/svg+xml,<svg xmlns=%22http://www.w3.org/2000/svg%22 viewBox=%220 0 100 100%22><text y=%22.9em%22 font-size=%2290%22>☕</text></svg>">
                    <style>
                        * { box-sizing: border-box; }
                        body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #F9F6F0; margin: 0; padding: 0; color: #2C1E16; display: flex; min-height: 100vh; transition: background 0.3s, color 0.3s; }
                        
                        /* Sidebar */
                        .sidebar { width: 260px; background: #2C1E16; color: white; display: flex; flex-direction: column; justify-content: space-between; padding: 24px 16px; position: fixed; height: 100vh; top: 0; left: 0; box-shadow: 4px 0 20px rgba(0,0,0,0.15); z-index: 100; overflow-y: auto; }
                        .sidebar-brand { display: flex; align-items: center; gap: 12px; padding: 10px 12px; margin-bottom: 20px; }
                        .brand-icon { width: 42px; height: 42px; background: #C67C4E; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 22px; flex-shrink: 0; color: white; }
                        .sidebar-brand h2 { font-size: 20px; font-weight: 800; margin: 0; color: #F9F6F0; }
                        .sidebar-menu { display: flex; flex-direction: column; gap: 6px; flex: 1; }
                        .sidebar-item { display: flex; align-items: center; gap: 12px; padding: 12px 16px; border-radius: 12px; color: #D1D5DB; text-decoration: none; font-size: 14px; font-weight: 600; transition: all 0.2s; }
                        .sidebar-item:hover, .sidebar-item.active { background: #C67C4E; color: white; box-shadow: 0 4px 12px rgba(198,124,78,0.3); }
                        .sidebar-footer { padding: 12px; font-size: 11px; color: #9CA3AF; border-top: 1px solid rgba(255,255,255,0.1); display: flex; align-items: center; gap: 8px; }
                        
                        /* Main Wrapper */
                        .main-wrapper { margin-left: 260px; flex: 1; display: flex; flex-direction: column; min-height: 100vh; }
                        
                        /* Content Container */
                        .content-container { padding: 32px; max-width: 1200px; width: 100%; }
                        
                        /* Cards & Grid UI Enhanced */
                        .stats-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 20px; margin-bottom: 30px; }
                        .card { background: white; padding: 28px; border-radius: 20px; box-shadow: 0 10px 30px rgba(44,30,22,0.05); border: 1px solid rgba(198,124,78,0.12); margin-bottom: 25px; transition: all 0.3s ease; }
                        .card:hover { transform: translateY(-3px); box-shadow: 0 14px 35px rgba(44,30,22,0.09); }
                        .card h3 { margin: 0 0 8px 0; font-size: 12px; color: #7F8C8D; text-transform: uppercase; letter-spacing: 0.8px; }
                        .card p { margin: 0; font-size: 26px; font-weight: bold; color: #1B4D3E; }
                        
                        table { width: 100%; border-collapse: collapse; margin-top: 15px; background: white; border-radius: 16px; overflow: hidden; box-shadow: 0 4px 15px rgba(0,0,0,0.03); }
                        th, td { padding: 14px 18px; border-bottom: 1px solid #E2E8F0; text-align: left; font-size: 14px; }
                        th { background: #3E2723; color: white; font-weight: 600; }
                        tr:hover { background-color: #F8FAFC; }
                        
                        input, select { width: 100%; padding: 12px 14px; border: 1px solid #CBD5E1; border-radius: 12px; box-sizing: border-box; font-size: 14px; background: #FFFFFF !important; color: #2C1E16 !important; cursor: text !important; caret-color: #1B4D3E !important; transition: border-color 0.2s; }
                        input:focus, select:focus { border-color: #2D7D46 !important; outline: none; }
                        .btn { background: #C67C4E; color: white; border: none; padding: 12px 22px; border-radius: 12px; font-weight: bold; font-size: 14px; cursor: pointer; text-decoration: none; display: inline-block; transition: all 0.2s ease; box-shadow: 0 4px 12px rgba(198,124,78,0.25); }
                        .btn:hover { background: #3E2723; transform: translateY(-1px); box-shadow: 0 6px 16px rgba(62,39,35,0.3); }
                        .badge { background: #C67C4E; color: white; padding: 6px 14px; border-radius: 20px; font-size: 12px; font-weight: bold; }
                        .btn-logout { background: #C62828; color: white; padding: 8px 14px; border-radius: 10px; text-decoration: none; font-size: 13px; font-weight: bold; }

                        /* Header Dark Mode */
                        .top-header { background: #FFFFFF; padding: 16px 32px; border-bottom: 1px solid #E2E8F0; display: flex; justify-content: space-between; align-items: center; box-shadow: 0 2px 10px rgba(0,0,0,0.02); transition: background 0.3s, border-color 0.3s; }
                        body.dark-mode .top-header { background: #1A120B !important; border-bottom: 1px solid #33221B !important; color: #E2E8F0 !important; }
                        body.dark-mode .top-header input { background: #2A211C !important; color: #E2E8F0 !important; border-color: #44332B !important; }
                        body.dark-mode .top-header div[onclick="toggleUserDropdown()"] { background: #2A211C !important; border-color: #44332B !important; color: #E2E8F0 !important; }

                        /* Dark Mode Styles */
                        body.dark-mode { background: #121212 !important; color: #E2E8F0 !important; }
                        body.dark-mode .sidebar { background: #1A120B !important; border-right: 1px solid #33221B !important; }
                        body.dark-mode header { background: #1A120B !important; border-bottom: 1px solid #33221B !important; color: #E2E8F0 !important; }
                        body.dark-mode header input { background: #2A211C !important; color: #E2E8F0 !important; border-color: #44332B !important; }
                        body.dark-mode header div[onclick="toggleUserDropdown()"] { background: #2A211C !important; border-color: #44332B !important; color: #E2E8F0 !important; }
                        body.dark-mode .card { background: #1E1A17 !important; color: #E2E8F0 !important; border-color: rgba(198,124,78,0.2) !important; box-shadow: 0 10px 30px rgba(0,0,0,0.6) !important; }
                        body.dark-mode h1, body.dark-mode h2, body.dark-mode h3, body.dark-mode h4 { color: #F5EBE6 !important; }
                        body.dark-mode p, body.dark-mode label, body.dark-mode span { color: #D1D5DB !important; }
                        body.dark-mode input, body.dark-mode select, body.dark-mode textarea { background: #2A211C !important; color: #FFFFFF !important; border-color: #44332B !important; }
                        body.dark-mode table { background: #1E1A17 !important; color: #E2E8F0 !important; }
                        body.dark-mode th { background: #3E2723 !important; color: #F9F6F0 !important; }
                        body.dark-mode td { border-bottom-color: #33221B !important; color: #E2E8F0 !important; }
                        body.dark-mode tr:hover { background-color: #2A211C !important; }
                        body.dark-mode #userDropdown { background: #1E1A17 !important; border-color: #44332B !important; color: #E2E8F0 !important; }
                        body.dark-mode #userDropdown a { color: #E2E8F0 !important; border-bottom-color: #2A211C !important; }
                        body.dark-mode #userDropdown a:hover { background: #2A211C !important; }

                        @media (max-width: 1024px) {
                            .sidebar { width: 220px; }
                            .main-wrapper { margin-left: 220px; }
                        }
                        @media (max-width: 768px) {
                            body { flex-direction: column; }
                            .sidebar { width: 100%; height: auto; position: relative; }
                            .main-wrapper { margin-left: 0; }
                            .content-container { padding: 16px; }
                        }
                    </style>
                </head>
                <body>
                    <!-- Toast Notification Container -->
                    <div id="toast-container" style="position: fixed; bottom: 24px; right: 24px; z-index: 9999; display: flex; flex-direction: column; gap: 10px;"></div>

                    <!-- Floating Theme Toggle Button -->
                    <button id="themeFloatingBtn" onclick="toggleDarkMode()" style="position: fixed; bottom: 24px; left: 24px; z-index: 999; background: #2C1E16; color: white; border: 1px solid rgba(255,255,255,0.2); padding: 10px 16px; border-radius: 20px; font-weight: bold; font-size: 12px; cursor: pointer; box-shadow: 0 4px 15px rgba(0,0,0,0.2); display: flex; align-items: center; gap: 8px;">
                        🌙 <span>Alternar Modo Oscuro / Claro</span>
                    </button>

                    <div class="sidebar">
                        <div>
                            <div class="sidebar-brand">
                                <div class="brand-icon">☕</div>
                                <h2>AgroCafé</h2>
                            </div>
                            <div class="sidebar-menu">
                                $sidebarLinks
                            </div>
                        </div>
                        <div class="sidebar-footer">
                            <span>🌱 AgroCafé v1.0.0</span>
                        </div>
                    </div>
                    
                    <div class="main-wrapper">
                        <header class="top-header">
                            <div style="display: flex; align-items: center; background: #F1F5F9; padding: 8px 16px; border-radius: 12px; width: 320px; gap: 10px; border: 1px solid #E2E8F0;">
                                <span>🔍</span>
                                <input type="text" placeholder="Buscar lote, contrato, productor..." style="border: none; background: none; outline: none; font-size: 13px; width: 100%; color: #2C1E16;" />
                            </div>
                            <div style="display: flex; align-items: center; gap: 20px;">
                                <span style="font-size: 18px; cursor: pointer;" title="Notificaciones" onclick="showToast('🔔 No hay nuevas alertas climáticas urgentes')">🔔</span>
                                <div style="position: relative;">
                                    <div onclick="toggleUserDropdown()" style="display: flex; align-items: center; gap: 10px; background: #F1F5F9; padding: 8px 16px; border-radius: 14px; cursor: pointer; border: 1px solid #E2E8F0;">
                                        <span>👤 <b>$sessionName</b> ▾</span>
                                        <span class="badge">Admin</span>
                                    </div>
                                    <div id="userDropdown" style="display: none; position: absolute; right: 0; top: 50px; background: white; border-radius: 12px; box-shadow: 0 10px 30px rgba(0,0,0,0.1); width: 220px; border: 1px solid #E2E8F0; z-index: 1000; overflow: hidden;">
                                        <a href="#" onclick="toggleDarkMode(); return false;" style="display: block; padding: 12px 16px; color: #2C1E16; text-decoration: none; font-size: 13px; font-weight: 600; border-bottom: 1px solid #F1F5F9;">🌙 Alternar Modo Oscuro</a>
                                        <a href="#" onclick="toggleLanguage(); return false;" style="display: block; padding: 12px 16px; color: #2C1E16; text-decoration: none; font-size: 13px; font-weight: 600; border-bottom: 1px solid #F1F5F9;">🌍 Idioma: <span id="langLabel">Español (ES)</span></a>
                                        <a href="#" onclick="showToast('⚙️ Preferencias de Finca Ofelia: Tulancingo, Hgo.'); return false;" style="display: block; padding: 12px 16px; color: #2C1E16; text-decoration: none; font-size: 13px; font-weight: 600; border-bottom: 1px solid #F1F5F9;">⚙️ Preferencias de Finca</a>
                                        <a href="#" onclick="showToast('🔒 Sesión cifrada activa.'); return false;" style="display: block; padding: 12px 16px; color: #2C1E16; text-decoration: none; font-size: 13px; font-weight: 600; border-bottom: 1px solid #F1F5F9;">🔒 Seguridad</a>
                                        <a href="/logout" style="display: block; padding: 12px 16px; color: #DC2626; text-decoration: none; font-size: 13px; font-weight: bold;">🚪 Cerrar Sesión</a>
                                    </div>
                                </div>
                            </div>
                        </header>
                        <div class="content-container">
                            $contentHtml
                        </div>
                    </div>

                    <script>
                        function showToast(message, type = 'success') {
                            const container = document.getElementById('toast-container');
                            if (!container) return;
                            const toast = document.createElement('div');
                            toast.style.cssText = 'padding: 14px 20px; border-radius: 12px; color: white; font-weight: bold; font-size: 13px; box-shadow: 0 10px 25px rgba(0,0,0,0.2); transition: all 0.3s ease; display: flex; align-items: center; gap: 10px; min-width: 250px;';
                            if (type === 'success') { toast.style.background = '#10B981'; toast.innerHTML = '<span>✓</span> ' + message; }
                            else if (type === 'error') { toast.style.background = '#EF4444'; toast.innerHTML = '<span>✕</span> ' + message; }
                            else { toast.style.background = '#3B82F6'; toast.innerHTML = '<span>ℹ</span> ' + message; }
                            container.appendChild(toast);
                            setTimeout(() => { toast.style.opacity = '0'; setTimeout(() => toast.remove(), 300); }, 3500);
                        }

                        function toggleUserDropdown() {
                            const dd = document.getElementById('userDropdown');
                            dd.style.display = dd.style.display === 'block' ? 'none' : 'block';
                        }
                        window.onclick = function(event) {
                            if (!event.target.closest('#userDropdown') && !event.target.closest('[onclick="toggleUserDropdown()"]')) {
                                const dd = document.getElementById('userDropdown');
                                if (dd) dd.style.display = 'none';
                            }
                        }
                        function toggleDarkMode() {
                            const body = document.body;
                            body.classList.toggle('dark-mode');
                            if (body.classList.contains('dark-mode')) {
                                localStorage.setItem('agro_theme', 'dark');
                                showToast('🌙 Modo Oscuro Activado');
                            } else {
                                localStorage.setItem('agro_theme', 'light');
                                showToast('☀️ Modo Claro Activado');
                            }
                        }
                        if (localStorage.getItem('agro_theme') === 'dark') {
                            document.addEventListener("DOMContentLoaded", function() {
                                document.body.classList.add('dark-mode');
                            });
                        }
                        function toggleLanguage() {
                            const lbl = document.getElementById('langLabel');
                            if (lbl.innerText.includes('ES')) {
                                lbl.innerText = 'English (EN)';
                                showToast('🌍 Language switched to English');
                            } else {
                                lbl.innerText = 'Español (ES)';
                                showToast('🌍 Idioma cambiado a Español');
                            }
                        }

                        // Conexión en tiempo real SSE (Server-Sent Events)
                        if (window.EventSource) {
                            const evtSource = new EventSource('/api/events');
                            evtSource.onmessage = function(event) {
                                try {
                                    const data = JSON.parse(event.data);
                                    showToast(data.title + ': ' + data.message, data.type || 'success');
                                    if (window.Notification && Notification.permission === "granted") {
                                        new Notification(data.title, { body: data.message });
                                    }
                                } catch(e) {}
                            };
                            if (window.Notification && Notification.permission !== "granted" && Notification.permission !== "denied") {
                                Notification.requestPermission();
                            }
                        }
                    </script>
                </body>
                </html>
            """.trimIndent()
        }

        routing {
            get("/login") {
                val errorMsg = call.parameters["error"]
                val html = """
                    <!DOCTYPE html>
                    <html lang="es">
                    <head>
                        <meta charset="UTF-8">
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <title>AgroCafé - Iniciar Sesión</title>
                        <link rel="icon" href="data:image/svg+xml,<svg xmlns=%22http://www.w3.org/2000/svg%22 viewBox=%220 0 100 100%22><text y=%22.9em%22 font-size=%2290%22>☕</text></svg>">
                        <style>
                            * { box-sizing: border-box; }
                            body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 0; padding: 0; min-height: 100vh; display: flex; background: #F9F6F0; }
                            .split-layout { display: flex; width: 100%; min-height: 100vh; }
                            .left-pane { background: #1B4D3E; color: white; flex: 1; display: flex; flex-direction: column; justify-content: center; padding: 60px; }
                            .left-content { max-width: 480px; margin: 0 auto; }
                            .logo-badge { width: 80px; height: 80px; background: #FFFFFF; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 38px; box-shadow: 0 10px 25px rgba(0,0,0,0.2); margin-bottom: 30px; }
                            .left-pane h1 { font-size: 38px; font-weight: 800; margin: 0 0 10px 0; letter-spacing: 0.5px; }
                            .left-pane p { font-size: 16px; opacity: 0.9; line-height: 1.5; margin-bottom: 40px; color: #E2E8F0; }
                            .bullet-item { display: flex; align-items: center; gap: 14px; margin-bottom: 16px; font-size: 15px; font-weight: 500; color: #F1F5F9; }
                            .check-circle { width: 22px; height: 22px; background: rgba(255,255,255,0.2); border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 12px; color: #4ADE80; font-weight: bold; flex-shrink: 0; }
                            
                            .right-pane { background: #F9F6F0; flex: 1; display: flex; flex-direction: column; justify-content: center; align-items: center; padding: 40px; }
                            .login-card { background: #FFFFFF; padding: 45px 40px; border-radius: 24px; box-shadow: 0 20px 50px rgba(0,0,0,0.08); width: 100%; max-width: 440px; border: 1px solid rgba(198,124,78,0.15); box-sizing: border-box; text-align: center; }
                            .login-card h2 { color: #1B4D3E; margin: 0 0 6px 0; font-size: 26px; font-weight: 800; }
                            .login-card .sub { color: #7F8C8D; font-size: 13px; margin-bottom: 30px; line-height: 1.4; }
                            
                            .input-box { position: relative; margin-bottom: 18px; text-align: left; }
                            .input-box label { display: block; font-size: 12px; font-weight: bold; color: #1B4D3E; margin-bottom: 6px; }
                            .input-field-wrapper { position: relative; display: flex; align-items: center; }
                            .input-icon { position: absolute; left: 14px; color: #64748B; font-size: 16px; }
                            .input-box input { width: 100%; padding: 14px 14px 14px 44px; border: 1px solid #CBD5E1; border-radius: 14px; font-size: 14px; background: #FFFFFF !important; color: #2C1E16 !important; cursor: text !important; caret-color: #1B4D3E !important; }
                            .input-box input:focus { outline: none; border-color: #2D7D46; box-shadow: 0 0 0 3px rgba(45,125,70,0.15); }
                            .toggle-show { position: absolute; right: 14px; background: none; border: none; color: #7F8C8D; font-size: 13px; font-weight: bold; cursor: pointer; }
                            
                            .forgot-link { display: block; text-align: right; font-size: 12px; color: #C67C4E; font-weight: 600; text-decoration: none; margin-bottom: 24px; }
                            .forgot-link:hover { text-decoration: underline; }
                            
                            .btn-login { background: #52796F; color: white; border: none; padding: 14px; border-radius: 14px; font-weight: bold; font-size: 15px; cursor: pointer; width: 100%; margin-bottom: 12px; transition: background 0.2s; }
                            .btn-login:hover { background: #354F52; }
                            
                            .btn-qr { background: #FFFFFF; color: #2C1E16; border: 1px solid #CBD5E1; padding: 14px; border-radius: 14px; font-weight: bold; font-size: 15px; cursor: pointer; width: 100%; text-decoration: none; display: inline-block; transition: all 0.2s; }
                            .btn-qr:hover { background: #F1F5F9; }
                            
                            .footer-register { margin-top: 25px; font-size: 13px; color: #64748B; text-align: center; }
                            .footer-register a { color: #2D7D46; font-weight: bold; text-decoration: none; }
                            .footer-register a:hover { text-decoration: underline; }
                            .error-banner { background: #FEF2F2; color: #991B1B; border: 1px solid #FCA5A5; padding: 10px; border-radius: 10px; font-size: 13px; margin-bottom: 15px; text-align: center; }

                            @media (max-width: 900px) {
                                .split-layout { flex-direction: column; }
                                .left-pane { padding: 40px 20px; text-align: center; }
                                .left-content { margin: 0 auto; }
                                .bullet-item { justify-content: center; }
                                .right-pane { padding: 20px; }
                            }
                        </style>
                    </head>
                    <body>
                        <div class="split-layout">
                            <div class="left-pane">
                                <div class="left-content">
                                    <div class="logo-badge">☕</div>
                                    <h1>AgroCafé</h1>
                                    <p>Plataforma Integral de Trazabilidad y Comercio B2B</p>
                                    <div class="bullet-item">
                                        <div class="check-circle">✓</div>
                                        <span>Gestión de lotes y trazabilidad en tiempo real</span>
                                    </div>
                                    <div class="bullet-item">
                                        <div class="check-circle">✓</div>
                                        <span>Acceso a contratos y comercio B2B</span>
                                    </div>
                                    <div class="bullet-item">
                                        <div class="check-circle">✓</div>
                                        <span>Monitoreo y reportes administrativos</span>
                                    </div>
                                </div>
                            </div>
                            
                            <div class="right-pane">
                                <div class="login-card">
                                    <h2>Iniciar Sesión</h2>
                                    <div class="sub">Accede al panel administrativo o portal comercial</div>
                                    
                                    ${if (errorMsg != null) "<div class='error-banner'>$errorMsg</div>" else ""}

                                    <form method="POST" action="/login-web">
                                        <div class="input-box">
                                            <label>Correo Electrónico</label>
                                            <div class="input-field-wrapper">
                                                <span class="input-icon">✉️</span>
                                                <input type="text" name="email" placeholder="admin@agrocafe.mx" required />
                                            </div>
                                        </div>
                                        
                                        <div class="input-box">
                                            <label>Contraseña</label>
                                            <div class="input-field-wrapper">
                                                <span class="input-icon">🔒</span>
                                                <input type="password" id="passInput" name="password" placeholder="••••••••" required style="padding-right: 70px;" />
                                                <button type="button" class="toggle-show" onclick="togglePass()">Mostrar</button>
                                            </div>
                                        </div>
                                        
                                        <a href="/forgot-password" class="forgot-link">¿Olvidaste tu contraseña? Recuperar acceso</a>
                                        
                                        <button type="submit" class="btn-login">Iniciar Sesión</button>
                                        <a href="/verificar/MACRO-2026" class="btn-qr" target="_blank" style="margin-top: 10px; text-decoration: none; display: block; text-align: center;">🔍 Verificar Código QR Público</a>
                                    </form>

                                    <div class="divider" style="margin: 20px 0; color: #94A3B8; font-size: 12px; display: flex; align-items: center; text-align: center;"><span style="flex:1; border-bottom:1px solid #E2E8F0;"></span><span style="padding:0 10px;">o continuar con</span><span style="flex:1; border-bottom:1px solid #E2E8F0;"></span></div>

                                    <a href="/login-google" class="btn-qr" style="display: flex; align-items: center; justify-content: center; gap: 10px; text-decoration: none; color: #2C1E16;" id="login-btn" onclick="startGoogleLogin(event)">
                                        <svg width="18" height="18" viewBox="0 0 24 24"><path fill="#4285F4" d="M23.745 12.27c0-.7-.06-1.4-.19-2.07H12v4.51h6.6c-.29 1.52-1.14 2.82-2.4 3.68v3.05h3.88c2.27-2.09 3.66-5.17 3.66-9.17z"/><path fill="#34A853" d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.88-3.05c-1.08.72-2.45 1.16-4.05 1.16-3.12 0-5.77-2.1-6.72-4.93H1.14v3.15C3.15 21.32 7.23 24 12 24z"/><path fill="#FBBC05" d="M5.28 14.27c-.25-.72-.38-1.49-.38-2.27s.13-1.55.38-2.27V6.58H1.14C.41 8.03 0 9.67 0 12s.41 3.97 1.14 5.42l4.14-3.15z"/><path fill="#EA4335" d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.23 0 3.15 2.68 1.14 6.58l4.14 3.15c.95-2.83 3.6-4.98 6.72-4.98z"/></svg>
                                        <span id="btn-text">Continuar con Google</span>
                                    </a>

                                    <div class="footer-register">
                                        ¿Aún no tienes cuenta? <a href="/register-web">Regístrate aquí</a>
                                    </div>
                                </div>
                            </div>
                        </div>

                        <script>
                            function togglePass() {
                                const input = document.getElementById('passInput');
                                const btn = event.target;
                                if (input.type === 'password') {
                                    input.type = 'text';
                                    btn.innerText = 'Ocultar';
                                } else {
                                    input.type = 'password';
                                    btn.innerText = 'Mostrar';
                                }
                            }
                            function startGoogleLogin(e) {
                                const text = document.getElementById('btn-text');
                                text.innerText = 'Conectando...';
                            }
                        </script>
                    </body>
                    </html>
                """.trimIndent()
                call.respondText(html, ContentType.Text.Html)
            }

            get("/register-web") {
                val errorMsg = call.parameters["error"]
                val html = """
                    <!DOCTYPE html>
                    <html lang="es">
                    <head>
                        <meta charset="UTF-8">
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <title>AgroCafé - Crear Cuenta</title>
                        <link rel="icon" href="data:image/svg+xml,<svg xmlns=%22http://www.w3.org/2000/svg%22 viewBox=%220 0 100 100%22><text y=%22.9em%22 font-size=%2290%22>☕</text></svg>">
                        <style>
                            * { box-sizing: border-box; }
                            body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 0; padding: 0; min-height: 100vh; display: flex; background: #F9F6F0; }
                            .split-layout { display: flex; width: 100%; min-height: 100vh; }
                            .left-pane { background: #1B4D3E; color: white; flex: 1; display: flex; flex-direction: column; justify-content: center; padding: 60px; }
                            .left-content { max-width: 480px; margin: 0 auto; }
                            .logo-badge { width: 80px; height: 80px; background: #FFFFFF; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 38px; box-shadow: 0 10px 25px rgba(0,0,0,0.2); margin-bottom: 30px; }
                            .left-pane h1 { font-size: 38px; font-weight: 800; margin: 0 0 10px 0; letter-spacing: 0.5px; }
                            .left-pane p { font-size: 16px; opacity: 0.9; line-height: 1.5; margin-bottom: 40px; color: #E2E8F0; }
                            .bullet-item { display: flex; align-items: center; gap: 14px; margin-bottom: 16px; font-size: 15px; font-weight: 500; color: #F1F5F9; }
                            .check-circle { width: 22px; height: 22px; background: rgba(255,255,255,0.2); border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 12px; color: #4ADE80; font-weight: bold; flex-shrink: 0; }
                            
                            .right-pane { background: #F9F6F0; flex: 1; display: flex; flex-direction: column; justify-content: center; align-items: center; padding: 40px; }
                            .login-card { background: #FFFFFF; padding: 45px 40px; border-radius: 24px; box-shadow: 0 20px 50px rgba(0,0,0,0.08); width: 100%; max-width: 440px; border: 1px solid rgba(198,124,78,0.15); box-sizing: border-box; text-align: center; }
                            .login-card h2 { color: #1B4D3E; margin: 0 0 6px 0; font-size: 26px; font-weight: 800; }
                            .login-card .sub { color: #7F8C8D; font-size: 13px; margin-bottom: 30px; line-height: 1.4; }
                            
                            .input-box { position: relative; margin-bottom: 18px; text-align: left; }
                            .input-box label { display: block; font-size: 12px; font-weight: bold; color: #1B4D3E; margin-bottom: 6px; }
                            .input-field-wrapper { position: relative; display: flex; align-items: center; }
                            .input-icon { position: absolute; left: 14px; color: #64748B; font-size: 16px; }
                            .input-box input { width: 100%; padding: 14px 14px 14px 44px; border: 1px solid #CBD5E1; border-radius: 14px; font-size: 14px; background: #FFFFFF !important; color: #2C1E16 !important; cursor: text !important; caret-color: #1B4D3E !important; }
                            .input-box input:focus { outline: none; border-color: #2D7D46; box-shadow: 0 0 0 3px rgba(45,125,70,0.15); }
                            
                            .btn-login { background: #52796F; color: white; border: none; padding: 14px; border-radius: 14px; font-weight: bold; font-size: 15px; cursor: pointer; width: 100%; margin-bottom: 12px; transition: background 0.2s; }
                            .btn-login:hover { background: #354F52; }
                            
                            .btn-qr { background: #FFFFFF; color: #2C1E16; border: 1px solid #CBD5E1; padding: 14px; border-radius: 14px; font-weight: bold; font-size: 15px; cursor: pointer; width: 100%; text-decoration: none; display: inline-block; transition: all 0.2s; }
                            .btn-qr:hover { background: #F1F5F9; }
                            
                            .footer-register { margin-top: 25px; font-size: 13px; color: #64748B; text-align: center; }
                            .footer-register a { color: #2D7D46; font-weight: bold; text-decoration: none; }
                            .footer-register a:hover { text-decoration: underline; }
                            .error-banner { background: #FEF2F2; color: #991B1B; border: 1px solid #FCA5A5; padding: 10px; border-radius: 10px; font-size: 13px; margin-bottom: 15px; text-align: center; }

                            @media (max-width: 900px) {
                                .split-layout { flex-direction: column; }
                                .left-pane { padding: 40px 20px; text-align: center; }
                                .left-content { margin: 0 auto; }
                                .bullet-item { justify-content: center; }
                                .right-pane { padding: 20px; }
                            }
                        </style>
                    </head>
                    <body>
                        <div class="split-layout">
                            <div class="left-pane">
                                <div class="left-content">
                                    <div class="logo-badge">☕</div>
                                    <h1>AgroCafé</h1>
                                    <p>Plataforma Integral de Trazabilidad y Comercio B2B</p>
                                    <div class="bullet-item">
                                        <div class="check-circle">✓</div>
                                        <span>Gestión de lotes y trazabilidad en tiempo real</span>
                                    </div>
                                    <div class="bullet-item">
                                        <div class="check-circle">✓</div>
                                        <span>Acceso a contratos y comercio B2B</span>
                                    </div>
                                    <div class="bullet-item">
                                        <div class="check-circle">✓</div>
                                        <span>Monitoreo y reportes administrativos</span>
                                    </div>
                                </div>
                            </div>
                            
                            <div class="right-pane">
                                <div class="login-card">
                                    <h2>Crear Cuenta</h2>
                                    <div class="sub">Registra una nueva cuenta en AgroCafé</div>
                                    
                                    ${if (errorMsg != null) "<div class='error-banner'>$errorMsg</div>" else ""}

                                    <form method="POST" action="/register-web">
                                        <div class="input-box">
                                            <label>Nombre Completo</label>
                                            <div class="input-field-wrapper">
                                                <span class="input-icon">👤</span>
                                                <input type="text" name="fullName" placeholder="ej. Don Juan Gómez" required />
                                            </div>
                                        </div>

                                        <div class="input-box">
                                            <label>Correo Electrónico</label>
                                            <div class="input-field-wrapper">
                                                <span class="input-icon">✉️</span>
                                                <input type="email" name="email" placeholder="ejemplo@agrocafe.com" required />
                                            </div>
                                        </div>
                                        
                                        <div class="input-box">
                                            <label>Contraseña</label>
                                            <div class="input-field-wrapper">
                                                <span class="input-icon">🔒</span>
                                                <input type="password" name="password" placeholder="••••••••" required />
                                            </div>
                                        </div>
                                        
                                        <button type="submit" class="btn-login">Registrarse</button>
                                        <a href="/login-google" class="btn-qr" style="display: flex; align-items: center; justify-content: center; gap: 10px; text-decoration: none; color: #2C1E16;">
                                            <svg width="18" height="18" viewBox="0 0 24 24"><path fill="#4285F4" d="M23.745 12.27c0-.7-.06-1.4-.19-2.07H12v4.51h6.6c-.29 1.52-1.14 2.82-2.4 3.68v3.05h3.88c2.27-2.09 3.66-5.17 3.66-9.17z"/><path fill="#34A853" d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.88-3.05c-1.08.72-2.45 1.16-4.05 1.16-3.12 0-5.77-2.1-6.72-4.93H1.14v3.15C3.15 21.32 7.23 24 12 24z"/><path fill="#FBBC05" d="M5.28 14.27c-.25-.72-.38-1.49-.38-2.27s.13-1.55.38-2.27V6.58H1.14C.41 8.03 0 9.67 0 12s.41 3.97 1.14 5.42l4.14-3.15z"/><path fill="#EA4335" d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.23 0 3.15 2.68 1.14 6.58l4.14 3.15c.95-2.83 3.6-4.98 6.72-4.98z"/></svg>
                                            <span>Registrarse con Google</span>
                                        </a>
                                    </form>

                                    <div class="footer-register">
                                        ¿Ya tienes cuenta? <a href="/login">Iniciar Sesión</a>
                                    </div>
                                </div>
                            </div>
                        </div>
                    </body>
                    </html>
                """.trimIndent()
                call.respondText(html, ContentType.Text.Html)
            }

            post("/login-web") {
                val params = call.receiveParameters()
                val inputEmail = params["email"]?.trim() ?: ""
                val inputPassword = params["password"] ?: ""

                val matchedUser = users.find { user ->
                    (user.username.equals(inputEmail, ignoreCase = true) ||
                     (!user.email.isNullOrBlank() && user.email.equals(inputEmail, ignoreCase = true))) &&
                     PasswordEncoder.verifyPassword(inputPassword, user.password)
                }

                if (matchedUser != null) {
                    val displayName = matchedUser.fullName?.takeIf { it.isNotBlank() } ?: matchedUser.username
                    val assignedRole = matchedUser.role.ifBlank { "Propietario" }
                    call.sessions.set(AgroUserSession(email = matchedUser.email ?: matchedUser.username, name = displayName, role = assignedRole))
                    call.respondRedirect("/")
                } else {
                    call.respondRedirect("/login?error=Correo+o+contrase%C3%B1a+incorrectos")
                }
            }

            post("/register-web") {
                val params = call.receiveParameters()
                val fullName = params["fullName"]?.trim() ?: "Propietario"
                val email = params["email"]?.trim() ?: ""
                val password = params["password"] ?: ""

                if (email.isBlank() || password.isBlank()) {
                    call.respondRedirect("/register-web?error=Por+favor+llena+todos+los+campos")
                    return@post
                }

                val existing = users.find { it.email.equals(email, ignoreCase = true) || it.username.equals(email, ignoreCase = true) }
                if (existing != null) {
                    call.respondRedirect("/register-web?error=El+correo+ya+esta+registrado")
                    return@post
                }

                val hashedPassword = PasswordEncoder.hashPassword(password)
                val newUser = User(
                    username = email,
                    password = hashedPassword,
                    role = "Propietario",
                    fullName = fullName,
                    email = email
                )
                users.add(newUser)
                saveUsers(users)

                call.sessions.set(AgroUserSession(email = email, name = fullName, role = "Propietario"))

                // Enviar correo SMTP de bienvenida en segundo plano (No bloquea la respuesta)
                kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    EmailService.sendEmail(
                        to = email,
                        subject = "¡Bienvenido a AgroCafé, $fullName!",
                        bodyHtml = "<h1>¡Hola $fullName!</h1><p>Has registrado exitosamente tu cuenta en AgroCafé.</p>"
                    )
                }

                call.respondRedirect("/")
            }

            get("/logout") {
                call.sessions.clear<AgroUserSession>()
                call.respondRedirect("/login")
            }

            get("/") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }

                val content = """
                            <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 25px; flex-wrap: wrap; gap: 15px;">
                                <div>
                                    <h1 style="margin: 0; color: #1B4D3E; font-size: 26px;">Panel de Control</h1>
                                    <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Bienvenido, <b>${session.name}</b>. Aquí tienes un resumen general de la operación.</p>
                                </div>
                                <div style="background: white; padding: 10px 16px; border-radius: 12px; font-size: 13px; font-weight: 600; color: #1B4D3E; border: 1px solid #E2E8F0; box-shadow: 0 2px 5px rgba(0,0,0,0.02);">
                                    📅 27 de Noviembre de 2026
                                </div>
                            </div>

                            <!-- 4 Top KPI Cards -->
                            <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 20px; margin-bottom: 30px;">
                                <div class="card" style="margin-bottom: 0;">
                                    <h3>Lotes Activos</h3>
                                    <p>12</p>
                                    <span style="font-size: 11px; color: #166534; font-weight: bold; margin-top: 6px; display: block;">↑ +20% vs. mes anterior</span>
                                </div>
                                <div class="card" style="margin-bottom: 0;">
                                    <h3>Producción Total</h3>
                                    <p>8,450 kg</p>
                                    <span style="font-size: 11px; color: #166534; font-weight: bold; margin-top: 6px; display: block;">↑ +12% vs. mes anterior</span>
                                </div>
                                <div class="card" style="margin-bottom: 0;">
                                    <h3>Contratos B2B</h3>
                                    <p>5</p>
                                    <span style="font-size: 11px; color: #166534; font-weight: bold; margin-top: 6px; display: block;">↑ +25% vs. mes anterior</span>
                                </div>
                                <div class="card" style="margin-bottom: 0;">
                                    <h3>Certificados Emitidos</h3>
                                    <p>9</p>
                                    <span style="font-size: 11px; color: #166534; font-weight: bold; margin-top: 6px; display: block;">↑ +50% vs. mes anterior</span>
                                </div>
                            </div>

                            <div style="display: grid; grid-template-columns: 2fr 1fr; gap: 24px; margin-bottom: 30px;">
                                <!-- Production Chart -->
                                <div class="card" style="margin-bottom: 0;">
                                    <h3 style="color: #1B4D3E; margin-top:0;">📈 Producción de Café <span style="font-size: 11px; font-weight: normal; color: #64748B;">Kilogramos por mes</span></h3>
                                    <div style="height: 180px; background: #F8FAFC; border-radius: 12px; display: flex; align-items: flex-end; justify-content: space-around; padding: 20px; border: 1px solid #E2E8F0; position: relative;">
                                        <div style="text-align: center;"><div style="background: #2D7D46; width: 35px; height: 60px; border-radius: 6px 6px 0 0; margin: 0 auto;"></div><span style="font-size: 11px; color: #64748B;">Jun</span></div>
                                        <div style="text-align: center;"><div style="background: #2D7D46; width: 35px; height: 80px; border-radius: 6px 6px 0 0; margin: 0 auto;"></div><span style="font-size: 11px; color: #64748B;">Jul</span></div>
                                        <div style="text-align: center;"><div style="background: #2D7D46; width: 35px; height: 95px; border-radius: 6px 6px 0 0; margin: 0 auto;"></div><span style="font-size: 11px; color: #64748B;">Ago</span></div>
                                        <div style="text-align: center;"><div style="background: #2D7D46; width: 35px; height: 110px; border-radius: 6px 6px 0 0; margin: 0 auto;"></div><span style="font-size: 11px; color: #64748B;">Sep</span></div>
                                        <div style="text-align: center;"><div style="background: #2D7D46; width: 35px; height: 130px; border-radius: 6px 6px 0 0; margin: 0 auto;"></div><span style="font-size: 11px; color: #64748B;">Oct</span></div>
                                        <div style="text-align: center;"><div style="background: #1B4D3E; width: 35px; height: 160px; border-radius: 6px 6px 0 0; margin: 0 auto; display: flex; align-items: center; justify-content: center; color: white; font-size: 10px; font-weight: bold;">8,450 kg</div><span style="font-size: 11px; color: #1B4D3E; font-weight: bold;">Nov</span></div>
                                    </div>
                                </div>

                                <!-- Quick Actions -->
                                <div class="card" style="margin-bottom: 0;">
                                    <h3 style="color: #1B4D3E; margin-top:0;">⚡ Accesos Rápidos</h3>
                                    <div style="display: grid; grid-template-columns: 1fr; gap: 10px; margin-top: 15px;">
                                        <a href="/admin/lotes-crud" class="btn" style="background: #F1F5F9; color: #1B4D3E; border: 1px solid #CBD5E1; text-align: left; padding: 12px 16px;">🌱 Registrar Lote</a>
                                        <a href="/admin/compradores-b2b" class="btn" style="background: #F1F5F9; color: #1B4D3E; border: 1px solid #CBD5E1; text-align: left; padding: 12px 16px;">📑 Crear Contrato B2B</a>
                                        <a href="/admin/reportes" class="btn" style="background: #F1F5F9; color: #1B4D3E; border: 1px solid #CBD5E1; text-align: left; padding: 12px 16px;">🏅 Emitir Certificado</a>
                                        <a href="/admin/reportes" class="btn" style="background: #F1F5F9; color: #1B4D3E; border: 1px solid #CBD5E1; text-align: left; padding: 12px 16px;">📊 Generar Reporte</a>
                                    </div>
                                </div>
                            </div>

                            <!-- Recent Lots Table -->
                            <div class="card">
                                <h3 style="color: #1B4D3E; margin-top:0;">📦 Lotes Recientes</h3>
                                <table>
                                    <tr><th>Folio</th><th>Tipo</th><th>Productor</th><th>Cantidad</th><th>Estado</th></tr>
                                    <tr><td><b>EXP-001</b></td><td>Caturra Lavado</td><td>El Mirador</td><td>1,200 kg</td><td><span style="background: #DCFCE7; color: #166534; padding: 4px 10px; border-radius: 20px; font-size: 11px; font-weight: bold;">Auténtico ✓</span></td></tr>
                                    <tr><td><b>EXP-002</b></td><td>Bourbon Natural</td><td>La Esperanza</td><td>950 kg</td><td><span style="background: #FEF3C7; color: #92400E; padding: 4px 10px; border-radius: 20px; font-size: 11px; font-weight: bold;">En proceso</span></td></tr>
                                    <tr><td><b>EXP-003</b></td><td>Typica Lavado</td><td>Santa Rita</td><td>1,500 kg</td><td><span style="background: #DCFCE7; color: #166534; padding: 4px 10px; border-radius: 20px; font-size: 11px; font-weight: bold;">Auténtico ✓</span></td></tr>
                                </table>
                            </div>

                            <!-- End of Dashboard Content -->
                        </div>
                        <script>
                            function renderWeather(data) {
                                if (data) {
                                    if (data.location) {
                                        document.getElementById('weather-title').innerText = 'Clima en ' + data.location;
                                    }
                                    if (data.current) {
                                        document.getElementById('weather-info').innerText = data.current.temperature_2m + ' °C  •  Humedad: ' + data.current.relative_humidity_2m + '%  •  Lluvia: ' + data.current.precipitation + 'mm';
                                    }
                                }
                            }

                            if (navigator.geolocation) {
                                navigator.geolocation.getCurrentPosition(position => {
                                    const lat = position.coords.latitude;
                                    const lon = position.coords.longitude;
                                    fetch('/api/weather?lat=' + lat + '&lon=' + lon)
                                        .then(res => res.json())
                                        .then(data => renderWeather(data));
                                }, () => {
                                    fetch('/api/weather')
                                        .then(res => res.json())
                                        .then(data => renderWeather(data));
                                });
                            } else {
                                fetch('/api/weather')
                                    .then(res => res.json())
                                    .then(data => renderWeather(data));
                            }
                        </script>
                """.trimIndent()
                call.respondText(renderWebPage("Panel de Control", "/", session.name, content), ContentType.Text.Html)
            }

            post("/login") {
                val request = try {
                    call.receive<LoginRequest>()
                } catch (_: Exception) {
                    call.respond(
                        LoginResponse(
                            success = false,
                            message = "Formato de solicitud de inicio de sesión inválido"
                        )
                    )
                    return@post
                }

                if (request.username.isBlank() || request.password.isBlank()) {
                    call.respond(
                        LoginResponse(
                            success = false,
                            message = "Por favor ingresa usuario/correo y contraseña"
                        )
                    )
                    return@post
                }

                val inputIdentifier = request.username.trim()
                val matchedUser = users.find { user ->
                    val matchesUser = user.username.equals(inputIdentifier, ignoreCase = true) ||
                            (!user.email.isNullOrBlank() && user.email.equals(inputIdentifier, ignoreCase = true)) ||
                            (!user.fullName.isNullOrBlank() && user.fullName.equals(inputIdentifier, ignoreCase = true))
                    matchesUser && PasswordEncoder.verifyPassword(request.password, user.password)
                }

                if (matchedUser != null) {
                    val displayName = matchedUser.fullName?.takeIf { it.isNotBlank() } ?: matchedUser.username
                    call.respond(
                        LoginResponse(
                            success = true,
                            message = "¡Bienvenido a AgroCafé, $displayName!",
                            role = matchedUser.role,
                            username = displayName
                        )
                    )
                } else {
                    call.respond(
                        LoginResponse(
                            success = false,
                            message = "Usuario o contraseña incorrectos"
                        )
                    )
                }
            }

            post("/register") {
                val request = try {
                    call.receive<RegisterRequest>()
                } catch (_: Exception) {
                    call.respond(
                        LoginResponse(
                            success = false,
                            message = "Formato de solicitud de registro inválido"
                        )
                    )
                    return@post
                }

                if (request.fullName.isBlank() || request.email.isBlank() || request.password.isBlank()) {
                    call.respond(
                        LoginResponse(
                            success = false,
                            message = "Todos los campos son obligatorios (nombre, correo y contraseña)"
                        )
                    )
                    return@post
                }

                val trimmedEmail = request.email.trim()
                val trimmedName = request.fullName.trim()
                val selectedRole = if (request.role.isNotBlank()) request.role.trim() else "Colaborador"

                val alreadyExists = users.any { user ->
                    (!user.email.isNullOrBlank() && user.email.equals(trimmedEmail, ignoreCase = true)) ||
                            user.username.equals(trimmedName, ignoreCase = true)
                }

                if (alreadyExists) {
                    call.respond(
                        LoginResponse(
                            success = false,
                            message = "Ya existe una cuenta registrada con el correo $trimmedEmail"
                        )
                    )
                    return@post
                }

                val hashedPassword = PasswordEncoder.hashPassword(request.password)
                val newUser = User(
                    username = trimmedName,
                    password = hashedPassword,
                    role = selectedRole,
                    fullName = trimmedName,
                    email = trimmedEmail
                )

                users.add(newUser)
                saveUsers(users)

                call.respond(
                    LoginResponse(
                        success = true,
                        message = "Usuario registrado exitosamente en AgroCafé",
                        role = newUser.role,
                        username = trimmedName
                    )
                )
            }

            // --- ETAPA 4: NUEVOS ENDPOINTS DE DOMINIO ---
            get("/parcelas") {
                call.respond(parcelasStore)
            }

            post("/parcelas") {
                val parcela = call.receive<Parcela>()
                parcelasStore.add(parcela)
                saveStore("parcelas.json", parcelasStore)
                call.respond(mapOf("success" to true, "message" to "Parcela registrada exitosamente"))
            }

            get("/cosechas") {
                call.respond(cosechasStore)
            }

            post("/cosechas") {
                val cosecha = call.receive<CosechaRequest>()
                cosechasStore.add(cosecha)

                val nuevoMicroLote = MicroLote(
                    id = "ML-${System.currentTimeMillis()}",
                    codigo = "QR-LOTE-${(1000..9999).random()}",
                    productorUsername = cosecha.productorUsername,
                    parcelaId = cosecha.parcelaId,
                    variedad = cosecha.variedad,
                    kilogramos = cosecha.kilogramos,
                    estado = "En recepción",
                    fechaRegistro = cosecha.fechaCorte
                )
                microlotesStore.add(nuevoMicroLote)
                saveStore("cosechas.json", cosechasStore)
                saveStore("microlotes.json", microlotesStore)

                NotificationManager.sendNotification("🌾 Nueva Cosecha Registrada", "Se registraron ${cosecha.kilogramos} kg en la comunidad ${cosecha.comunidad}", "success")

                call.respond(
                    mapOf(
                        "success" to true,
                        "message" to "Cosecha registrada y micro-lote generado exitosamente",
                        "microLoteId" to nuevoMicroLote.id
                    )
                )
            }

            get("/microlotes") {
                call.respond(microlotesStore)
            }

            get("/alertas") {
                call.respond(alertasStore)
            }

            get("/api/precios-referencia") {
                call.respond(
                    mapOf(
                        "pergaminoUsd" to 1.50,
                        "cerezaUsd" to 0.75,
                        "especialUsd" to 2.20,
                        "moneda" to "USD/kg",
                        "actualizado" to "2026-12-04"
                    )
                )
            }

            // --- NUEVO: API METEOROLÓGICA Y ALERTAS CLIMÁTICAS (RN-M-08) ---
            get("/clima/verificar") {
                val nuevasAlertas = mutableListOf<AlertaClimatica>()
                for (parcela in parcelasStore) {
                    val alerta = AlertaClimatica(
                        id = "AL-${System.currentTimeMillis()}-${parcela.id}",
                        titulo = "Alerta de Lluvia en ${parcela.nombre}",
                        mensaje = "Se pronostican precipitaciones en la comunidad ${parcela.comunidad} (Parcela ${parcela.nombre}). Protege el café en secado.",
                        tipo = "Climatica",
                        fecha = "Actualizado en tiempo real",
                        parcelaId = parcela.id
                    )
                    if (!alertasStore.any { it.parcelaId == parcela.id }) {
                        alertasStore.add(alerta)
                        nuevasAlertas.add(alerta)
                    }
                }
                call.respond(mapOf("success" to true, "alertasGeneradas" to nuevasAlertas.size, "alertas" to alertasStore))
            }

            // --- NUEVO: MOTOR DE PRORRATEO Y PRECIOS ÉTICOS (RN-W-06 & RN-W-07) ---
            post("/prorrateo/calcular") {
                val body = try {
                    call.receive<Map<String, Double>>()
                } catch (_: Exception) {
                    emptyMap()
                }
                val kgAportados = body["kgAportados"] ?: 0.0
                val kgTotalesVendidos = body["kgTotalesVendidos"] ?: 1.0
                val importeDistribuible = body["importeDistribuible"] ?: 0.0

                val porcentaje = if (kgTotalesVendidos > 0) (kgAportados / kgTotalesVendidos) * 100 else 0.0
                val ingresoBruto = importeDistribuible * (porcentaje / 100)

                call.respond(
                    mapOf(
                        "success" to true,
                        "porcentajeParticipacion" to porcentaje,
                        "ingresoBruto" to ingresoBruto
                    )
                )
            }

            post("/cotizacion/precio-etico") {
                val body = try {
                    call.receive<Map<String, Double>>()
                } catch (_: Exception) {
                    emptyMap()
                }
                val jornales = body["costoJornales"] ?: 0.0
                val insumos = body["costoInsumos"] ?: 0.0
                val transporte = body["costoTransporte"] ?: 0.0
                val ingresoDigno = body["ingresoDignoFamiliar"] ?: 0.0
                val kgDisponibles = body["kgDisponibles"] ?: 1.0
                val margenComercialPct = body["margenComercialPct"] ?: 15.0

                val costosTotales = jornales + insumos + transporte + ingresoDigno
                val costoPorKg = if (kgDisponibles > 0) costosTotales / kgDisponibles else 0.0
                val precioMinimo = costoPorKg * (1 + (margenComercialPct / 100))

                call.respond(
                    mapOf(
                        "success" to true,
                        "costosTotales" to costosTotales,
                        "costoPorKg" to costoPorKg,
                        "precioMinimoRecomendado" to precioMinimo
                    )
                )
            }

            // --- RECUPERACIÓN Y CAMBIO DE CONTRASEÑA & CLIMA ---
            post("/api/auth/forgot-password") {
                val req = try { call.receive<ForgotPasswordRequest>() } catch (_: Exception) { null }
                if (req == null || req.email.isBlank()) {
                    call.respond(mapOf("success" to false, "message" to "Correo electrónico inválido"))
                    return@post
                }
                val user = users.find { it.email.equals(req.email, ignoreCase = true) || it.username.equals(req.email, ignoreCase = true) }
                if (user == null) {
                    call.respond(mapOf("success" to false, "message" to "El correo no está registrado en el sistema"))
                    return@post
                }

                val code = (100000..999999).random().toString()
                recoveryTokens[user.email ?: user.username] = code

                EmailService.sendEmail(
                    to = user.email ?: user.username,
                    subject = "Restablecimiento de Contraseña - AgroCafé",
                    bodyHtml = "<h2>Recuperación de Contraseña</h2><p>Has solicitado restablecer tu contraseña en AgroCafé (Finca Ofelia).</p><p>Tu código de verificación es: <b>$code</b></p><p>Este código expirará en 15 minutos.</p>"
                )

                call.respond(mapOf("success" to true, "message" to "Código de recuperación enviado a tu correo"))
            }

            post("/api/auth/reset-password") {
                val req = try { call.receive<ResetPasswordRequest>() } catch (_: Exception) { null }
                if (req == null || req.email.isBlank() || req.code.isBlank() || req.newPassword.isBlank()) {
                    call.respond(mapOf("success" to false, "message" to "Datos incompletos"))
                    return@post
                }

                val storedCode = recoveryTokens[req.email]
                if (storedCode == null || storedCode != req.code) {
                    call.respond(mapOf("success" to false, "message" to "Código de verificación inválido o expirado"))
                    return@post
                }

                val user = users.find { it.email.equals(req.email, ignoreCase = true) || it.username.equals(req.email, ignoreCase = true) }
                if (user != null) {
                    val index = users.indexOf(user)
                    val updated = user.copy(password = req.newPassword)
                    users[index] = updated
                    saveUsers(users)
                    recoveryTokens.remove(req.email)
                    call.respond(mapOf("success" to true, "message" to "Contraseña actualizada exitosamente"))
                } else {
                    call.respond(mapOf("success" to false, "message" to "Usuario no encontrado"))
                }
            }

            post("/api/auth/change-password") {
                val req = try { call.receive<ChangePasswordRequest>() } catch (_: Exception) { null }
                if (req == null || req.email.isBlank() || req.oldPassword.isBlank() || req.newPassword.isBlank()) {
                    call.respond(mapOf("success" to false, "message" to "Datos incompletos"))
                    return@post
                }

                val user = users.find { (it.email.equals(req.email, ignoreCase = true) || it.username.equals(req.email, ignoreCase = true)) && it.password == req.oldPassword }
                if (user != null) {
                    val index = users.indexOf(user)
                    val updated = user.copy(password = req.newPassword)
                    users[index] = updated
                    saveUsers(users)
                    call.respond(mapOf("success" to true, "message" to "Contraseña cambiada correctamente"))
                } else {
                    call.respond(mapOf("success" to false, "message" to "Contraseña anterior incorrecta"))
                }
            }

            // --- TIEMPO REAL (SSE - SERVER-SENT EVENTS) ---
            get("/api/events") {
                call.response.cacheControl(CacheControl.NoCache(null))
                call.respondBytesWriter(contentType = ContentType.Text.EventStream) {
                    NotificationManager.registerClient(this)
                    try {
                        while (true) {
                            writeFully(java.nio.ByteBuffer.wrap(": ping\n\n".toByteArray(Charsets.UTF_8)))
                            flush()
                            delay(15000)
                        }
                    } catch (_: Exception) {
                    } finally {
                        NotificationManager.unregisterClient(this)
                    }
                }
            }

            get("/api/weather") {
                var lat = call.parameters["lat"]
                var lon = call.parameters["lon"]
                var locationName: String? = null

                val client = HttpClient(CIO)
                try {
                    if (lat.isNullOrBlank() || lon.isNullOrBlank()) {
                        // Geolocalización IP automática si no se envían coordenadas GPS
                        try {
                            val clientIp = call.request.header("X-Forwarded-For")?.split(",")?.firstOrNull()?.trim()
                                ?: call.request.local.remoteHost
                            val ipUrl = if (clientIp.isNotBlank() && clientIp != "127.0.0.1" && clientIp != "0:0:0:0:0:0:0:1") {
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

                    val weatherJsonString: String = client.get("https://api.open-meteo.com/v1/forecast?latitude=$finalLat&longitude=$finalLon&current=temperature_2m,relative_humidity_2m,precipitation,weather_code").body()
                    
                    if (locationName.isNullOrBlank()) {
                        try {
                            val geoJsonString: String = client.get("https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=$finalLat&longitude=$finalLon&localityLanguage=es").body()
                            val geoObj = Json.parseToJsonElement(geoJsonString).jsonObject
                            val city = geoObj["city"]?.jsonPrimitive?.contentOrNull
                                ?: geoObj["locality"]?.jsonPrimitive?.contentOrNull
                            val state = geoObj["principalSubdivision"]?.jsonPrimitive?.contentOrNull ?: ""
                            if (!city.isNullOrBlank()) {
                                locationName = if (state.isNotBlank()) "$city, $state" else city
                            }
                        } catch (_: Exception) {}
                    }

                    val finalLocation = locationName ?: "Tu Ubicación Actual"

                    val weatherObj = Json.parseToJsonElement(weatherJsonString).jsonObject.toMutableMap()
                    weatherObj["location"] = JsonPrimitive(finalLocation)
                    val resultJson = JsonObject(weatherObj).toString()

                    call.respondText(resultJson, ContentType.Application.Json)
                } catch (e: Exception) {
                    call.respondText("{\"location\":\"Tu Ubicación Actual\",\"current\":{\"temperature_2m\":20.0,\"relative_humidity_2m\":65,\"precipitation\":0.0,\"weather_code\":1}}", ContentType.Application.Json)
                } finally {
                    client.close()
                }
            }

            // --- NUEVO: CERTIFICADOS Y FICHAS TÉCNICAS (RN-W-10) ---
            get("/certificado/{id}") {
                val id = call.parameters["id"] ?: "ML-GENERAL"
                call.respond(
                    mapOf(
                        "organizacion" to "AgroCafé Comunitaria S.A. de C.V.",
                        "codigoMacroLote" to id,
                        "variedad" to "Caturra & Typica",
                        "calidad" to "Especial de Altura (88 pts)",
                        "altitud" to "1,450 msnm",
                        "comunidad" to "Comunidad Alta Vista",
                        "fechaCosecha" to "2026-06-06",
                        "estadoComercial" to "Certificado y Verificado",
                        "qrVerificacionUrl" to "https://agrocafe-production.up.railway.app/verificar/$id"
                    )
                )
            }

            // --- NUEVO: GESTIÓN DE COMUNIDADES (RN-W-03) CON MAPA GIS ---
            get("/admin/comunidades") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">🏡 Gestión de Comunidades, Parcelas y Mapa GIS (RN-W-03)</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Panel exclusivo del Administrador para geolocalizar comunidades, registrar parcelas y medir altitudes.</p>
                    </div>

                    <!-- Mapa Geográfico de Finca Ofelia y Parcelas (Leaflet GIS) -->
                    <div class="card" style="margin-bottom: 25px;">
                        <h3 style="margin-top:0; color: #1B4D3E;">📍 Mapa de Geolocalización de Parcelas (Finca Ofelia)</h3>
                        <p style="font-size: 13px; color: #64748B;">Visualización en tiempo real del polígono de acopio y parcelas productoras de café de altura.</p>
                        <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
                        <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
                        <div id="map-gis" style="height: 350px; width: 100%; border-radius: 16px; border: 1px solid #CBD5E1; margin-top: 15px;"></div>
                        <script>
                            setTimeout(function() {
                                var map = L.map('map-gis').setView([20.101, -98.759], 13);
                                L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
                                    maxZoom: 19,
                                    attribution: '© OpenStreetMap'
                                }).addTo(map);

                                L.marker([20.101, -98.759]).addTo(map)
                                    .bindPopup('<b>Finca Ofelia Central</b><br>Altitud: 1,450 msnm<br>Estado: Activo').openPopup();

                                L.marker([20.108, -98.752]).addTo(map)
                                    .bindPopup('<b>Parcela La Cañada</b><br>Variedad: Caturra<br>Altitud: 1,520 msnm');

                                L.marker([20.095, -98.765]).addTo(map)
                                    .bindPopup('<b>Parcela El Roble</b><br>Variedad: Typica<br>Altitud: 1,390 msnm');
                            }, 300);
                        </script>
                    </div>

                    <div class="card" style="background: #F0FDF4; border: 1px solid #BBF7D0;">
                        <h3 style="margin-top:0; color: #1B4D3E;">Registrar Nueva Comunidad</h3>
                        <form method="POST" action="/admin/comunidades/crear">
                            <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Nombre de la Comunidad:</label>
                            <input type="text" name="nombre" placeholder="Ej. Comunidad El Progreso" required />
                            <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin: 12px 0 6px 0;">Región:</label>
                            <input type="text" name="region" placeholder="Ej. Zona Sur" required />
                            <button type="submit" class="btn" style="margin-top: 15px;">Guardar Comunidad</button>
                        </form>
                    </div>

                    <div class="card">
                        <h3 style="margin-top: 0; color: #2C1E16;">Comunidades Registradas (${comunidadesStore.size})</h3>
                        <table>
                            <tr><th>ID</th><th>Nombre</th><th>Región</th></tr>
                            ${comunidadesStore.joinToString("") { "<tr><td>${it.id}</td><td><b>${it.nombre}</b></td><td>${it.region}</td></tr>" }}
                        </table>
                    </div>

                    <div class="card" style="margin-top: 25px;">
                        <h3 style="margin-top: 0; color: #2C1E16;">Parcelas Asociadas (${parcelasStore.size})</h3>
                        <table>
                            <tr><th>ID</th><th>Nombre Parcela</th><th>Comunidad</th><th>Variedad</th><th>Altitud</th></tr>
                            ${parcelasStore.joinToString("") { "<tr><td>${it.id}</td><td><b>${it.nombre}</b></td><td>${it.comunidad}</td><td>${it.variedad}</td><td>${it.altitud} msnm</td></tr>" }}
                        </table>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Comunidades", "/admin/comunidades", session.name, content), ContentType.Text.Html)
            }
            post("/admin/comunidades/crear") {
                val params = call.receiveParameters()
                val nombre = params["nombre"] ?: "Comunidad Nueva"
                val region = params["region"] ?: "Zona General"
                val nueva = Comunidad(id = "C-${System.currentTimeMillis()}", nombre = nombre, region = region)
                comunidadesStore.add(nueva)
                saveStore("comunidades.json", comunidadesStore)
                NotificationManager.sendNotification("🏡 Nueva Comunidad", "Se ha añadido la comunidad $nombre ($region)", "success")
                call.respondRedirect("/admin/comunidades")
            }

            get("/comunidades") {
                call.respond(comunidadesStore)
            }
            post("/comunidades") {
                val comunidad = call.receive<Comunidad>()
                comunidadesStore.add(comunidad)
                saveStore("comunidades.json", comunidadesStore)
                call.respond(mapOf("success" to true, "message" to "Comunidad registrada exitosamente"))
            }

            // --- NUEVO: CONSOLIDACIÓN DE MICRO-LOTES A MACRO-LOTES (RN-W-05) ---
            get("/admin/macrolotes") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">📦 Consolidación Comunitaria de Macro-lotes</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Algoritmo comunitario para agrupar micro-lotes compatibles por variedad y formar macro-lotes comerciales.</p>
                    </div>
                    
                    <div class="card" style="background: #FFFBEB; border: 1px solid #FDE68A;">
                        <h3 style="margin-top:0; color: #92400E;">Consolidar Nuevos Micro-lotes</h3>
                        <form method="POST" action="/admin/macrolotes/crear">
                            <label style="font-size: 12px; font-weight: bold; color: #92400E; display: block; margin-bottom: 6px;">Seleccionar Variedad Compatible:</label>
                            <select name="variedad" style="padding: 12px 14px; border-radius: 12px; margin-bottom: 15px;">
                                <option value="Caturra">Caturra Especial</option>
                                <option value="Typica">Typica de Altura</option>
                                <option value="Arabiga">Arábiga Tradicional</option>
                            </select>
                            <button type="submit" class="btn" style="background: #C67C4E;">Ejecutar Consolidación Comunitaria</button>
                        </form>
                    </div>

                    <div class="card">
                        <h3 style="margin-top: 0; color: #2C1E16;">Micro-lotes Disponibles en Acopio (${microlotesStore.size})</h3>
                        <table>
                            <tr><th>Código</th><th>Productor</th><th>Variedad</th><th>Kilogramos</th><th>Estado</th></tr>
                            ${microlotesStore.joinToString("") { "<tr><td><b>${it.codigo}</b></td><td>${it.productorUsername}</td><td>${it.variedad}</td><td>${it.kilogramos} kg</td><td>${it.estado}</td></tr>" }}
                        </table>
                    </div>

                    <div class="card" style="margin-top: 25px;">
                        <h3 style="margin-top: 0; color: #2C1E16;">Macro-lotes Consolidados Activos (${macroLotesStore.size})</h3>
                        <table>
                            <tr><th>Código Macro-lote</th><th>Variedad</th><th>Kilogramos Totales</th><th>Estado</th></tr>
                            ${macroLotesStore.joinToString("") { "<tr><td><b>${it.codigo}</b></td><td>${it.variedad}</td><td>${it.kilogramosTotales} kg</td><td><span style='color: #2D7D46; font-weight: bold;'>${it.estado}</span></td></tr>" }}
                        </table>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Macro-lotes", "/admin/macrolotes", session.name, content), ContentType.Text.Html)
            }

            post("/admin/macrolotes/crear") {
                val params = call.receiveParameters()
                val variedad = params["variedad"] ?: "Caturra"
                val compatibles = microlotesStore.filter { it.variedad.contains(variedad, ignoreCase = true) }
                val kgTotales = compatibles.sumOf { it.kilogramos }
                val ids = compatibles.map { it.id }

                val macro = MacroLote(
                    id = "ML-${System.currentTimeMillis()}",
                    codigo = "MACRO-${(1000..9999).random()}",
                    variedad = variedad,
                    kilogramosTotales = if (kgTotales > 0) kgTotales else 105.0,
                    estado = "Disponible para Venta",
                    microLoteIds = if (ids.isNotEmpty()) ids else listOf("ML-DEMO-1", "ML-DEMO-2")
                )
                macroLotesStore.add(macro)
                saveStore("macrolotes.json", macroLotesStore)
                call.respondRedirect("/admin/macrolotes")
            }

            get("/macrolotes") {
                call.respond(macroLotesStore)
            }
            post("/macrolotes/consolidar") {
                val body = try { call.receive<Map<String, String>>() } catch (_: Exception) { emptyMap() }
                val variedad = body["variedad"] ?: "Caturra"
                val microLotesCompatibles = microlotesStore.filter { it.variedad.equals(variedad, ignoreCase = true) }
                val kgTotales = microLotesCompatibles.sumOf { it.kilogramos }
                val ids = microLotesCompatibles.map { it.id }

                val nuevoMacroLote = MacroLote(
                    id = "ML-${System.currentTimeMillis()}",
                    codigo = "MACRO-${(1000..9999).random()}",
                    variedad = variedad,
                    kilogramosTotales = kgTotales,
                    estado = "Disponible",
                    microLoteIds = ids
                )
                macroLotesStore.add(nuevoMacroLote)
                saveStore("macrolotes.json", macroLotesStore)

                call.respond(mapOf("success" to true, "message" to "Macro-lote consolidado exitosamente", "macroLote" to nuevoMacroLote))
            }

            // --- NUEVO: SOLICITUDES DE COMPRA DE COMPRADORES (RN-W-08) ---
            get("/solicitudes-compra") {
                call.respond(solicitudesCompraStore)
            }
            post("/solicitudes-compra") {
                val solicitud = call.receive<SolicitudCompra>()
                solicitudesCompraStore.add(solicitud)
                saveStore("solicitudes.json", solicitudesCompraStore)
                NotificationManager.sendNotification("🛒 Nueva Solicitud B2B", "Comprador ${solicitud.compradorUsername} solicitó ${solicitud.kilogramos} kg", "info")
                call.respond(mapOf("success" to true, "message" to "Solicitud de compra enviada con éxito"))
            }

            // --- NUEVO: VENTAS Y LIQUIDACIONES (RN-W-09) ---
            get("/ventas") {
                call.respond(ventasStore)
            }
            post("/ventas") {
                val venta = call.receive<Venta>()
                ventasStore.add(venta)
                saveStore("ventas.json", ventasStore)
                call.respond(mapOf("success" to true, "message" to "Venta registrada exitosamente"))
            }

            // --- NUEVO: PORTAL PÚBLICO DE VERIFICACIÓN CON QR REAL (RN-W-12) ---
            get("/verificar/{codigo}") {
                val codigo = call.parameters["codigo"] ?: "MACRO-2026"
                val qrApiUrl = "https://api.qrserver.com/v1/create-qr-code/?size=160x160&data=https://agrocafe-production.up.railway.app/verificar/$codigo"
                val html = """
                    <!DOCTYPE html>
                    <html lang="es">
                    <head>
                        <meta charset="UTF-8">
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <title>AgroCafé - Certificado de Origen y Trazabilidad (RN-W-12)</title>
                        <link rel="icon" href="data:image/svg+xml,<svg xmlns=%22http://www.w3.org/2000/svg%22 viewBox=%220 0 100 100%22><text y=%22.9em%22 font-size=%2290%22>☕</text></svg>">
                        <style>
                            body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #F9F6F0; margin: 0; padding: 20px; color: #2C1E16; }
                            .cert-card { max-width: 800px; margin: 40px auto; background: white; padding: 40px; border-radius: 24px; box-shadow: 0 15px 35px rgba(44,30,22,0.1); border: 2px solid #1B4D3E; box-sizing: border-box; }
                            h1 { color: #1B4D3E; margin-top: 0; font-size: 26px; text-align: center; }
                            .badge-valid { background: #22C55E; color: white; padding: 6px 16px; border-radius: 20px; font-weight: bold; display: inline-block; margin-bottom: 20px; }
                            .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 16px; margin: 20px 0; }
                            .info-box { background: #F0FDF4; padding: 16px; border-radius: 12px; border: 1px solid #BBF7D0; }
                            .timeline { margin-top: 30px; border-left: 3px solid #2D7D46; padding-left: 20px; }
                            .timeline-item { margin-bottom: 20px; position: relative; }
                            .timeline-item::before { content: '•'; position: absolute; left: -27px; top: 0; color: #2D7D46; font-size: 24px; }
                            .footer { text-align: center; margin-top: 30px; font-size: 12px; color: #7F8C8D; }
                            @media (max-width: 768px) { .cert-card { padding: 20px; margin: 15px; } }
                        </style>
                    </head>
                    <body>
                        <div class="cert-card">
                            <div style="text-align: center; margin-bottom: 20px;">
                                <div style="font-size: 50px; margin-bottom: 5px;">☕</div>
                                <h1>Certificado de Origen & Trazabilidad</h1>
                                <div class="badge-valid">✓ Lote Auténtico y Verificado en Cadena de Custodia</div>
                                <div style="margin-top: 15px;">
                                    <img src="$qrApiUrl" alt="Código QR Trazabilidad" style="border-radius: 12px; border: 2px solid #1B4D3E; padding: 4px; background: white;" />
                                    <p style="font-size: 12px; color: #64748B; margin-top: 6px;">Escanea este código para validar autenticidad en tiempo real</p>
                                </div>
                            </div>
                            
                            <div class="grid">
                                <div class="info-box">
                                    <b>Código de Lote:</b><br>$codigo
                                </div>
                                <div class="info-box">
                                    <b>Comunidad & Finca:</b><br>El Mirador, Hidalgo
                                </div>
                                <div class="info-box">
                                    <b>Variedad & Proceso:</b><br>Caturra Lavado
                                </div>
                                <div class="info-box">
                                    <b>Altitud & Puntaje SCA:</b><br>1,450 msnm • 86.5 Pts
                                </div>
                            </div>

                            <div style="margin-top: 25px;">
                                <b>Certificaciones Vigentes:</b>
                                <div style="display: flex; gap: 10px; margin-top: 8px; flex-wrap: wrap;">
                                    <span style="background: #22C55E; color: white; padding: 4px 10px; border-radius: 6px; font-size: 12px; font-weight: bold;">🌱 Orgánico</span>
                                    <span style="background: #EAB308; color: white; padding: 4px 10px; border-radius: 6px; font-size: 12px; font-weight: bold;">🤝 Comercio Justo</span>
                                    <span style="background: #3B82F6; color: white; padding: 4px 10px; border-radius: 6px; font-size: 12px; font-weight: bold;">📍 100% Trazable</span>
                                </div>
                            </div>

                            <h3 style="color: #1B4D3E; margin-top: 35px;">Línea de Tiempo Cronológica (Trazabilidad Detallada)</h3>
                            <div class="timeline">
                                <div class="timeline-item">
                                    <b>1) Origen y Cosecha:</b> Parcela Alta Vista, Variedad Caturra (Fecha: 06/06/2026)
                                </div>
                                <div class="timeline-item">
                                    <b>2) Recolección y Pesaje:</b> 145.5 kg cereza, transportista certificado (Fecha: 06/06/2026)
                                </div>
                                <div class="timeline-item">
                                    <b>3) Beneficio Húmedo:</b> Fermentación controlada de 36 horas, pH 4.2 (Fecha: 08/06/2026)
                                </div>
                                <div class="timeline-item">
                                    <b>4) Secado:</b> Secado en camas africanas, humedad objetivo 11.5% (Fecha: 15/06/2026)
                                </div>
                                <div class="timeline-item">
                                    <b>5) Almacenamiento y Exportación:</b> Bodega central Finca Ofelia, listo para exportación (Fecha: 20/06/2026)
                                </div>
                            </div>

                            <div class="footer">
                                AgroCafé Comunitaria S.A. de C.V. • Este certificado garantiza prácticas de comercio ético y precio digno.
                            </div>
                        </div>
                    </body>
                    </html>
                """.trimIndent()
                call.respondText(html, ContentType.Text.Html)
            }

            get("/admin/compradores-b2b") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val msg = call.parameters["msg"]
                val content = """
                    <div style="margin-bottom: 25px;">
                        <span style="font-size: 13px; color: #64748B;">← Mi Perfil</span>
                        <h1 style="margin: 4px 0 6px 0; color: #1B4D3E; font-size: 26px;">Registro de Comprador</h1>
                        <p style="margin: 0; color: #64748B; font-size: 14px;">Crea tu cuenta como cliente externo para acceder al portal comercial B2B.</p>
                    </div>

                    ${if (msg != null) "<div style='background: #F0FDF4; color: #166534; border: 1px solid #BBF7D0; padding: 12px; border-radius: 12px; margin-bottom: 20px;'>$msg</div>" else ""}

                    <div style="display: grid; grid-template-columns: 1.4fr 1fr; gap: 24px; align-items: start;">
                        <!-- Left Form Card -->
                        <div class="card">
                            <h3 style="color: #1B4D3E; margin-top: 0; font-size: 16px; border-bottom: 1px solid #E2E8F0; padding-bottom: 12px; display: flex; align-items: center; gap: 8px;">🏢 Datos de la Empresa</h3>
                            <form method="POST" action="/admin/compradores-b2b/crear">
                                <div style="margin-bottom: 14px;">
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Razón Social <span style="color: #DC2626;">*</span></label>
                                    <input type="text" name="razonSocial" placeholder="Café Global Imports S.A." required />
                                </div>
                                <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 14px; margin-bottom: 14px;">
                                    <div>
                                        <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">País <span style="color: #DC2626;">*</span></label>
                                        <select name="pais" style="padding: 12px 14px; border-radius: 12px;">
                                            <option value="México">🇲🇽 México</option>
                                            <option value="Estados Unidos">🇺🇸 Estados Unidos</option>
                                            <option value="Canadá">🇨🇦 Canadá</option>
                                            <option value="España">🇪🇸 España</option>
                                        </select>
                                    </div>
                                    <div>
                                        <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">RFC / ID Fiscal <span style="color: #DC2626;">*</span></label>
                                        <input type="text" name="rfc" placeholder="CGI860220K89" required />
                                    </div>
                                </div>
                                <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 14px; margin-bottom: 14px;">
                                    <div>
                                        <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Volumen de Interés (kg/mes) <span style="color: #DC2626;">*</span></label>
                                        <input type="number" name="volumenInteresKg" placeholder="5,000" required />
                                    </div>
                                    <div>
                                        <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Tipo de Comprador <span style="color: #DC2626;">*</span></label>
                                        <select name="tipoComprador" style="padding: 12px 14px; border-radius: 12px;">
                                            <option value="Importador">Importador</option>
                                            <option value="Tostador">Tostador</option>
                                            <option value="Mayorista">Mayorista</option>
                                        </select>
                                    </div>
                                </div>
                                <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 14px; margin-bottom: 14px;">
                                    <div>
                                        <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Correo de Contacto <span style="color: #DC2626;">*</span></label>
                                        <input type="email" name="correo" placeholder="compras@cafeglobal.com" required />
                                    </div>
                                    <div>
                                        <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Teléfono de Contacto <span style="color: #DC2626;">*</span></label>
                                        <input type="text" name="telefono" placeholder="+52 775 123 4567" required />
                                    </div>
                                </div>
                                <div style="margin-bottom: 20px;">
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Comentarios (opcional)</label>
                                    <textarea name="comentarios" rows="3" placeholder="Interés en café lavado de especialidad para exportación..." style="width: 100%; padding: 12px 14px; border: 1px solid #CBD5E1; border-radius: 12px; font-size: 14px; outline: none; background: #FFFFFF;"></textarea>
                                </div>
                                <div style="display: flex; gap: 12px;">
                                    <button type="submit" class="btn" style="flex: 1; text-align: center;">Registrarse</button>
                                    <a href="/" class="btn" style="background: #E2E8F0; color: #334155; text-align: center; flex: 1; text-decoration: none; padding-top: 14px;">Cancelar</a>
                                </div>
                            </form>
                        </div>

                        <!-- Right Benefits Card -->
                        <div class="card" style="background: #FFFFFF; overflow: hidden; padding: 0;">
                            <div style="padding: 24px;">
                                <h3 style="color: #1B4D3E; margin-top: 0; font-size: 16px; display: flex; align-items: center; gap: 8px;">🤝 ¿Por qué registrarte?</h3>
                                <p style="font-size: 13px; color: #64748B; line-height: 1.5; margin-bottom: 20px;">Accede a lotes certificados, solicita cotizaciones y gestiona tus compras de café de forma segura y transparente.</p>
                                
                                <div style="display: flex; flex-direction: column; gap: 14px; font-size: 13px; color: #334155;">
                                    <div style="display: flex; gap: 10px; align-items: flex-start;">
                                        <span style="color: #166534; font-weight: bold; font-size: 16px;">✓</span>
                                        <div><b>Catálogo exclusivo B2B</b><br><span style="color: #64748B; font-size: 12px;">Explora macro-lotes certificados.</span></div>
                                    </div>
                                    <div style="display: flex; gap: 10px; align-items: flex-start;">
                                        <span style="color: #166534; font-weight: bold; font-size: 16px;">✓</span>
                                        <div><b>Cotizaciones y compras</b><br><span style="color: #64748B; font-size: 12px;">Solicita precios y realiza pedidos directamente.</span></div>
                                    </div>
                                    <div style="display: flex; gap: 10px; align-items: flex-start;">
                                        <span style="color: #166534; font-weight: bold; font-size: 16px;">✓</span>
                                        <div><b>Trazabilidad y calidad</b><br><span style="color: #64748B; font-size: 12px;">Consulta la procedencia y análisis de cada lote.</span></div>
                                    </div>
                                    <div style="display: flex; gap: 10px; align-items: flex-start;">
                                        <span style="color: #166534; font-weight: bold; font-size: 16px;">✓</span>
                                        <div><b>Documentación oficial</b><br><span style="color: #64748B; font-size: 12px;">Descarga contratos, facturas y certificados.</span></div>
                                    </div>
                                </div>
                            </div>
                            <div style="height: 160px; background: linear-gradient(135deg, #1B4D3E 0%, #2D7D46 100%); display: flex; align-items: center; justify-content: center; color: white; font-size: 45px; position: relative;">
                                🍒☕
                            </div>
                        </div>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Registro de Comprador", "/admin/compradores-b2b", session.name, content), ContentType.Text.Html)
            }

            post("/admin/compradores-b2b/crear") {
                val params = call.receiveParameters()
                val nueva = CompradorB2B(
                    id = "COMP-${System.currentTimeMillis()}",
                    razonSocial = params["razonSocial"] ?: "Empresa S.A.",
                    pais = params["pais"] ?: "México",
                    rfc = params["rfc"] ?: "RFC000000XXX",
                    volumenInteresKg = params["volumenInteresKg"]?.toDoubleOrNull() ?: 1000.0,
                    tipoComprador = params["tipoComprador"] ?: "Importador",
                    correo = params["correo"] ?: "contacto@empresa.com",
                    telefono = params["telefono"] ?: "+52 555 000 0000"
                )
                compradoresB2BStore.add(nueva)
                call.respondRedirect("/admin/compradores-b2b?msg=Comprador+registrado+exitosamente")
            }

            get("/admin/catalogo-b2b") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 20px; flex-wrap: wrap; gap: 15px;">
                        <div>
                            <h1 style="margin: 0; color: #1B4D3E; font-size: 26px;">Catálogo de Macro-lotes Disponibles</h1>
                            <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Explora los lotes certificados y listos para venta en el portal B2B.</p>
                        </div>
                        <div>
                            <span style="font-size: 13px; color: #7F8C8D; font-weight: 600;">Ordenar por: </span>
                            <select style="display: inline-block; width: 160px; padding: 8px 12px; border-radius: 10px;">
                                <option>Disponibilidad</option>
                                <option>Puntaje SCA (Alto a Bajo)</option>
                                <option>Precio (Menor a Mayor)</option>
                            </select>
                        </div>
                    </div>

                    <div style="display: grid; grid-template-columns: 280px 1fr; gap: 24px; align-items: start;">
                        <!-- Left Filter Panel -->
                        <div class="card" style="padding: 20px;">
                            <h3 style="color: #1B4D3E; margin-top: 0; font-size: 15px; border-bottom: 1px solid #E2E8F0; padding-bottom: 10px;">🔍 Filtros de Búsqueda</h3>
                            
                            <div style="margin-bottom: 16px;">
                                <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Variedad</label>
                                <label style="display: block; font-size: 13px; color: #334155; margin-bottom: 4px;"><input type="checkbox" checked /> Typica (4)</label>
                                <label style="display: block; font-size: 13px; color: #334155; margin-bottom: 4px;"><input type="checkbox" checked /> Bourbon (3)</label>
                                <label style="display: block; font-size: 13px; color: #334155; margin-bottom: 4px;"><input type="checkbox" checked /> Caturra (5)</label>
                                <label style="display: block; font-size: 13px; color: #334155;"><input type="checkbox" checked /> Geisha (1)</label>
                            </div>

                            <div style="margin-bottom: 16px;">
                                <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Proceso</label>
                                <label style="display: block; font-size: 13px; color: #334155; margin-bottom: 4px;"><input type="checkbox" checked /> Lavado (6)</label>
                                <label style="display: block; font-size: 13px; color: #334155; margin-bottom: 4px;"><input type="checkbox" checked /> Natural (4)</label>
                                <label style="display: block; font-size: 13px; color: #334155;"><input type="checkbox" checked /> Honey (2)</label>
                            </div>

                            <div style="margin-bottom: 16px;">
                                <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Puntaje de Calidad (SCA)</label>
                                <input type="range" min="80" max="95" value="85" style="width: 100%; accent-color: #2D7D46;" />
                                <div style="display: flex; justify-content: space-between; font-size: 11px; color: #64748B;"><span>80 pts</span><span>95+ pts</span></div>
                            </div>

                            <div style="margin-bottom: 20px;">
                                <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Comunidad</label>
                                <select style="padding: 8px; font-size: 13px;">
                                    <option>Todas las comunidades</option>
                                    <option>El Mirador</option>
                                    <option>La Esperanza</option>
                                    <option>Santa Rita</option>
                                </select>
                            </div>

                            <a href="/admin/ficha-tecnica" class="btn" style="width: 100%; text-align: center; margin-bottom: 8px;">Aplicar Filtros</a>
                        </div>

                        <!-- Right Results List -->
                        <div>
                            <p style="font-size: 13px; color: #64748B; margin-top: 0;">Resultados (4 de 12 lotes certificados disponibles)</p>
                            
                            <!-- Lot Card 1 -->
                            <div class="card" style="display: flex; align-items: center; justify-content: space-between; gap: 20px; padding: 20px; flex-wrap: wrap; margin-bottom: 16px;">
                                <div style="display: flex; align-items: center; gap: 16px;">
                                    <div style="width: 80px; height: 80px; background: #E2E8F0; border-radius: 12px; display: flex; align-items: center; justify-content: center; font-size: 32px;">🍒</div>
                                    <div>
                                        <h4 style="margin: 0 0 4px 0; color: #1B4D3E; font-size: 16px;">EXP-001 • Caturra Lavado</h4>
                                        <p style="margin: 0 0 8px 0; font-size: 12px; color: #64748B;">📍 El Mirador, Hidalgo</p>
                                        <div style="display: flex; gap: 8px; align-items: center;">
                                            <span style="background: #E6F4EA; color: #137333; padding: 2px 8px; border-radius: 6px; font-size: 11px; font-weight: bold;">Lavado</span>
                                            <span style="background: #FEF3C7; color: #92400E; padding: 2px 8px; border-radius: 6px; font-size: 11px; font-weight: bold;">SCA: 86.5</span>
                                        </div>
                                    </div>
                                </div>
                                <div style="display: flex; flex-direction: column; gap: 6px; font-size: 12px; color: #475569;">
                                    <div>⛰️ 1,450 msnm</div>
                                    <div>📦 5,000 kg</div>
                                    <div>📅 Cosecha: Nov 2026</div>
                                </div>
                                <div style="text-align: right;">
                                    <span style="background: #DCFCE7; color: #166534; padding: 3px 10px; border-radius: 12px; font-size: 11px; font-weight: bold; display: inline-block; margin-bottom: 6px;">Disponible</span>
                                    <div style="font-size: 18px; font-weight: 800; color: #1B4D3E; margin-bottom: 8px;">\$185.00 <span style="font-size: 11px; font-weight: normal; color: #64748B;">MXN/kg</span></div>
                                    <a href="/admin/ficha-tecnica" class="btn" style="padding: 8px 16px; font-size: 13px;">Ver Detalle →</a>
                                </div>
                            </div>

                            <!-- Lot Card 2 -->
                            <div class="card" style="display: flex; align-items: center; justify-content: space-between; gap: 20px; padding: 20px; flex-wrap: wrap; margin-bottom: 16px;">
                                <div style="display: flex; align-items: center; gap: 16px;">
                                    <div style="width: 80px; height: 80px; background: #E2E8F0; border-radius: 12px; display: flex; align-items: center; justify-content: center; font-size: 32px;">🍒</div>
                                    <div>
                                        <h4 style="margin: 0 0 4px 0; color: #1B4D3E; font-size: 16px;">EXP-002 • Bourbon Natural</h4>
                                        <p style="margin: 0 0 8px 0; font-size: 12px; color: #64748B;">📍 La Esperanza, Hidalgo</p>
                                        <div style="display: flex; gap: 8px; align-items: center;">
                                            <span style="background: #FEF3C7; color: #92400E; padding: 2px 8px; border-radius: 6px; font-size: 11px; font-weight: bold;">Natural</span>
                                            <span style="background: #FEF3C7; color: #92400E; padding: 2px 8px; border-radius: 6px; font-size: 11px; font-weight: bold;">SCA: 88.0</span>
                                        </div>
                                    </div>
                                </div>
                                <div style="display: flex; flex-direction: column; gap: 6px; font-size: 12px; color: #475569;">
                                    <div>⛰️ 1,600 msnm</div>
                                    <div>📦 4,000 kg</div>
                                    <div>📅 Cosecha: Nov 2026</div>
                                </div>
                                <div style="text-align: right;">
                                    <span style="background: #DCFCE7; color: #166534; padding: 3px 10px; border-radius: 12px; font-size: 11px; font-weight: bold; display: inline-block; margin-bottom: 6px;">Disponible</span>
                                    <div style="font-size: 18px; font-weight: 800; color: #1B4D3E; margin-bottom: 8px;">\$192.00 <span style="font-size: 11px; font-weight: normal; color: #64748B;">MXN/kg</span></div>
                                    <a href="/admin/ficha-tecnica" class="btn" style="padding: 8px 16px; font-size: 13px;">Ver Detalle →</a>
                                </div>
                            </div>
                        </div>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Catálogo B2B y Taza", "/admin/catalogo-b2b", session.name, content), ContentType.Text.Html)
            }

            get("/admin/ficha-tecnica") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <a href="/admin/catalogo-b2b" style="display: inline-block; margin-bottom: 15px; color: #2D7D46; text-decoration: none; font-weight: bold;">← Volver al Catálogo</a>
                    <h1 style="color: #1B4D3E; margin-top: 0; font-size: 26px;">Ficha Técnica del Lote</h1>
                    <p style="color: #64748B; font-size: 14px; margin-bottom: 25px;">Consulta la información completa de calidad, procedencia y trazabilidad del macro-lote.</p>
                    
                    <div class="card" style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 20px;">
                        <div style="display: flex; align-items: center; gap: 16px;">
                            <div style="width: 80px; height: 80px; background: #E2E8F0; border-radius: 12px; display: flex; align-items: center; justify-content: center; font-size: 32px;">🍒</div>
                            <div>
                                <h3 style="margin: 0 0 4px 0; color: #1B4D3E; font-size: 18px;">EXP-001 • Caturra Lavado</h3>
                                <p style="margin: 0 0 8px 0; font-size: 13px; color: #64748B;">📍 El Mirador, Hidalgo</p>
                                <div style="display: flex; gap: 8px;">
                                    <span style="background: #E6F4EA; color: #137333; padding: 2px 8px; border-radius: 6px; font-size: 11px; font-weight: bold;">Lavado</span>
                                    <span style="background: #FEF3C7; color: #92400E; padding: 2px 8px; border-radius: 6px; font-size: 11px; font-weight: bold;">SCA: 86.5</span>
                                    <span style="background: #DCFCE7; color: #166534; padding: 2px 8px; border-radius: 6px; font-size: 11px; font-weight: bold;">✓ Certificado</span>
                                </div>
                            </div>
                        </div>
                        <div style="text-align: right;">
                            <div style="font-size: 12px; color: #7F8C8D; text-transform: uppercase;">Precio de referencia</div>
                            <div style="font-size: 24px; font-weight: 800; color: #1B4D3E; margin-bottom: 12px;">\$185.00 <span style="font-size: 12px; font-weight: normal; color: #64748B;">MXN/kg</span></div>
                            <div style="display: flex; gap: 10px;">
                                <a href="/admin/seguimiento-pedidos" class="btn" style="background: #FFFFFF; color: #1B4D3E; border: 1px solid #1B4D3E;">Solicitar Cotización</a>
                                <a href="/admin/seguimiento-pedidos" class="btn">Comprar Lote</a>
                            </div>
                        </div>
                    </div>

                    <!-- Navigation Tabs -->
                    <div style="display: flex; gap: 10px; margin-bottom: 25px; border-bottom: 2px solid #E2E8F0; padding-bottom: 12px;">
                        <span style="background: #2D7D46; color: white; padding: 8px 18px; border-radius: 10px; font-weight: bold; font-size: 13px;">☕ Perfil de Taza</span>
                        <span style="background: #E2E8F0; color: #475569; padding: 8px 18px; border-radius: 10px; font-weight: bold; font-size: 13px; cursor: pointer;">🔍 Análisis de Calidad</span>
                        <span style="background: #E2E8F0; color: #475569; padding: 8px 18px; border-radius: 10px; font-weight: bold; font-size: 13px; cursor: pointer;">📍 Procedencia</span>
                        <span style="background: #E2E8F0; color: #475569; padding: 8px 18px; border-radius: 10px; font-weight: bold; font-size: 13px; cursor: pointer;">📦 Trazabilidad</span>
                    </div>

                    <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 24px;">
                        <!-- Left Cup Profile -->
                        <div class="card">
                            <h3 style="color: #1B4D3E; margin-top:0;">☕ Perfil de Taza (SCA)</h3>
                            <div style="font-size: 28px; font-weight: 800; color: #2D7D46; margin-bottom: 15px;">86.5 pts</div>
                            
                            <div style="display: flex; flex-direction: column; gap: 10px; font-size: 13px;">
                                <div><b>Aroma:</b> 8.6 / 10 <div style="background: #E2E8F0; height: 8px; border-radius: 4px; margin-top: 4px;"><div style="background: #2D7D46; width: 86%; height: 100%; border-radius: 4px;"></div></div></div>
                                <div><b>Sabor:</b> 8.6 / 10 <div style="background: #E2E8F0; height: 8px; border-radius: 4px; margin-top: 4px;"><div style="background: #2D7D46; width: 86%; height: 100%; border-radius: 4px;"></div></div></div>
                                <div><b>Acidez:</b> 8.3 / 10 <div style="background: #E2E8F0; height: 8px; border-radius: 4px; margin-top: 4px;"><div style="background: #2D7D46; width: 83%; height: 100%; border-radius: 4px;"></div></div></div>
                                <div><b>Cuerpo:</b> 8.5 / 10 <div style="background: #E2E8F0; height: 8px; border-radius: 4px; margin-top: 4px;"><div style="background: #2D7D46; width: 85%; height: 100%; border-radius: 4px;"></div></div></div>
                                <div><b>Balance:</b> 8.5 / 10 <div style="background: #E2E8F0; height: 8px; border-radius: 4px; margin-top: 4px;"><div style="background: #2D7D46; width: 85%; height: 100%; border-radius: 4px;"></div></div></div>
                                <div><b>Postgusto:</b> 8.6 / 10 <div style="background: #E2E8F0; height: 8px; border-radius: 4px; margin-top: 4px;"><div style="background: #2D7D46; width: 86%; height: 100%; border-radius: 4px;"></div></div></div>
                            </div>

                            <p style="font-size: 12px; color: #64748B; margin-top: 20px;">Café de perfil balanceado, con notas cítricas, caramelo y chocolate. Cuerpo medio y acidez brillante.</p>
                        </div>

                        <!-- Right General Info & Certifications -->
                        <div>
                            <div class="card">
                                <h3 style="color: #1B4D3E; margin-top:0;">ℹ️ Información General</h3>
                                <table style="margin-top: 0; box-shadow: none;">
                                    <tr><td><b>Variedad:</b></td><td>Caturra</td></tr>
                                    <tr><td><b>Proceso:</b></td><td>Lavado Especial</td></tr>
                                    <tr><td><b>Altitud:</b></td><td>1,450 msnm</td></tr>
                                    <tr><td><b>Stock Disponible:</b></td><td>5,000 kg</td></tr>
                                    <tr><td><b>Cosecha:</b></td><td>Noviembre 2026</td></tr>
                                </table>
                            </div>

                            <div class="card">
                                <h3 style="color: #1B4D3E; margin-top:0;">🏅 Certificaciones</h3>
                                <div style="display: flex; gap: 10px; flex-wrap: wrap; margin-top: 10px;">
                                    <span style="background: #DCFCE7; color: #166534; padding: 6px 14px; border-radius: 8px; font-size: 13px; font-weight: bold;">🌱 Orgánico</span>
                                    <span style="background: #FEF9C3; color: #854D0E; padding: 6px 14px; border-radius: 8px; font-size: 13px; font-weight: bold;">🤝 Comercio Justo</span>
                                    <span style="background: #DBEAFE; color: #1E40AF; padding: 6px 14px; border-radius: 8px; font-size: 13px; font-weight: bold;">📍 100% Trazable</span>
                                </div>
                            </div>
                        </div>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Ficha Técnica del Lote", "/admin/ficha-tecnica", session.name, content), ContentType.Text.Html)
            }

            get("/admin/seguimiento-pedidos") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #1B4D3E; font-size: 26px;">Mis Solicitudes y Seguimiento de Pedidos</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Monitoreo en tiempo real del estatus de cotizaciones y rastreo logístico de pedidos confirmados.</p>
                    </div>

                    <!-- Navigation Tabs -->
                    <div style="display: flex; gap: 10px; margin-bottom: 25px; border-bottom: 2px solid #E2E8F0; padding-bottom: 12px;">
                        <span style="background: #2D7D46; color: white; padding: 8px 18px; border-radius: 10px; font-weight: bold; font-size: 13px;">📋 Cotizaciones (COT-999)</span>
                        <span style="background: #E2E8F0; color: #475569; padding: 8px 18px; border-radius: 10px; font-weight: bold; font-size: 13px; cursor: pointer;">🚚 Pedidos en Seguimiento (PED-999)</span>
                    </div>

                    <div class="card">
                        <h3 style="color: #1B4D3E; margin-top:0;">📋 Cotizaciones Registradas (${solicitudesB2BStore.size})</h3>
                        <table>
                            <tr><th>Folio COT</th><th>Comprador</th><th>Macro-lote</th><th>Cantidad</th><th>Incoterm</th><th>Subtotal Referencial</th><th>Estatus</th></tr>
                            ${solicitudesB2BStore.joinToString("") { "<tr><td><b>${it.id}</b></td><td>${it.compradorRazonSocial}</td><td>${it.macroLoteCodigo}</td><td>${it.cantidadKg} kg</td><td>${it.incoterm}</td><td>\$${it.subtotalReferencial} MXN</td><td><span style='background: #FEF3C7; color: #92400E; padding: 4px 10px; border-radius: 20px; font-size: 11px; font-weight: bold;'>${it.estado}</span></td></tr>" }}
                        </table>
                    </div>

                    <div class="card" style="margin-top: 25px;">
                        <h3 style="color: #1B4D3E; margin-top:0;">🚚 Seguimiento Logístico de Pedidos (PED-999)</h3>
                        <table>
                            <tr><th>Folio PED</th><th>Comprador</th><th>Transportista</th><th>Guía de Rastreo</th><th>Progreso Logístico (4 Etapas)</th></tr>
                            <tr>
                                <td><b>PED-301</b></td>
                                <td>Café Global Imports S.A.</td>
                                <td>Logística Cafetalera S.A.</td>
                                <td><code>LG-784522963</code></td>
                                <td>
                                    <div style="font-size: 12px; color: #166534; font-weight: bold;">
                                        Pedido Confirmado ✓ → Preparación ✓ → <span style="color: #D97706;">En Tránsito (Actual)</span> → Entregado
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Seguimiento de Pedidos", "/admin/seguimiento-pedidos", session.name, content), ContentType.Text.Html)
            }

            // --- NUEVOS MÓDULOS WEB COMPLETOS E INTERACTIVOS (RN-W-01 A RN-W-13) ---
            
            // RN-W-08 & RN-W-09: GESTIÓN DE SOLICITUDES Y ACCIÓN DE APROBACIÓN
            get("/admin/solicitudes") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">🛒 Gestión de Solicitudes de Compradores (RN-W-08)</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Revisión, aprobación interactiva y cotización de solicitudes comerciales enviadas por compradores.</p>
                    </div>
                    
                    <div class="card">
                        <h3 style="margin-top: 0; color: #2C1E16;">Solicitudes Registradas (${solicitudesCompraStore.size})</h3>
                        <table>
                            <tr><th>ID</th><th>Comprador</th><th>Macro-lote</th><th>Kilogramos</th><th>Estado</th><th>Acciones</th></tr>
                            ${solicitudesCompraStore.joinToString("") { sol ->
                                val accion = if (sol.estado.contains("Pendiente", ignoreCase = true)) {
                                    """<form method="POST" action="/admin/solicitudes/aprobar" style="margin:0;">
                                        <input type="hidden" name="id" value="${sol.id}" />
                                        <button type="submit" class="btn" style="padding: 6px 12px; font-size: 12px; background: #2D7D46;">Aprobar y Crear Venta</button>
                                       </form>"""
                                } else {
                                    "<span style='color: #10B981; font-weight: bold;'>✓ Procesada</span>"
                                }
                                "<tr><td><b>${sol.id}</b></td><td>${sol.compradorUsername}</td><td>${sol.macroLoteId}</td><td>${sol.kilogramos} kg</td><td><span style='color: #D97706; font-weight: bold;'>${sol.estado}</span></td><td>$accion</td></tr>"
                            }}
                        </table>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Solicitudes", "/admin/solicitudes", session.name, content), ContentType.Text.Html)
            }

            post("/admin/solicitudes/aprobar") {
                val params = call.receiveParameters()
                val id = params["id"] ?: ""
                val solicitud = solicitudesCompraStore.find { it.id == id }
                if (solicitud != null) {
                    val index = solicitudesCompraStore.indexOf(solicitud)
                    solicitudesCompraStore[index] = solicitud.copy(estado = "Aprobada / En Proceso de Pago")
                    
                    // Crear Venta asociada automáticamente
                    val nuevaVenta = Venta(
                        id = "V-${System.currentTimeMillis()}",
                        macroLoteId = solicitud.macroLoteId,
                        compradorUsername = solicitud.compradorUsername,
                        kgVendidos = solicitud.kilogramos,
                        precioKg = 78.50,
                        importeTotal = solicitud.kilogramos * 78.50,
                        fecha = "2026-06-06"
                    )
                    ventasStore.add(nuevaVenta)
                    saveStore("solicitudes.json", solicitudesCompraStore)
                    saveStore("ventas.json", ventasStore)
                }
                call.respondRedirect("/admin/solicitudes")
            }

            // RN-W-06 & RN-W-07: SIMULADOR FINANCIERO DINÁMICO DE PRECIO ÉTICO
            get("/admin/financiero") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">💰 Prorrateo de Ganancias & Motor de Precio Ético (RN-W-06 & RN-W-07)</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Calculadora transparente de costos operativos e ingreso digno por kilogramo producido.</p>
                    </div>
                    
                    <div class="card" style="background: #F0FDF4; border: 1px solid #BBF7D0;">
                        <h3 style="color: #1B4D3E; margin-top:0;">⚡ Calculadora Dinámica de Precio Ético Mínimo</h3>
                        <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 12px; margin-top: 15px;">
                            <div>
                                <label style="font-size: 12px; font-weight: bold; color: #166534;">Mano de Obra ($ MXN):</label>
                                <input type="number" id="costoObra" value="2500" oninput="calcularPrecioEtico()" style="width:100%; padding: 8px; border-radius: 8px; border: 1px solid #BBF7D0;" />
                            </div>
                            <div>
                                <label style="font-size: 12px; font-weight: bold; color: #166534;">Insumos y Fertilización ($):</label>
                                <input type="number" id="costoInsumos" value="1200" oninput="calcularPrecioEtico()" style="width:100%; padding: 8px; border-radius: 8px; border: 1px solid #BBF7D0;" />
                            </div>
                            <div>
                                <label style="font-size: 12px; font-weight: bold; color: #166534;">Kg Producidos Totales:</label>
                                <input type="number" id="kgTotales" value="100" oninput="calcularPrecioEtico()" style="width:100%; padding: 8px; border-radius: 8px; border: 1px solid #BBF7D0;" />
                            </div>
                            <div>
                                <label style="font-size: 12px; font-weight: bold; color: #166534;">Margen Digno Comercial (%):</label>
                                <input type="number" id="margenPorc" value="20" oninput="calcularPrecioEtico()" style="width:100%; padding: 8px; border-radius: 8px; border: 1px solid #BBF7D0;" />
                            </div>
                        </div>
                        <hr style="border:0; border-top: 1px solid #BBF7D0; margin: 20px 0;">
                        <div style="text-align: center;">
                            <span style="font-size: 14px; color: #166534;">Precio Mínimo Recomendado por Kg:</span>
                            <div id="resultadoPrecio" style="font-size: 32px; color: #1B4D3E; font-weight: ExtraBold; margin-top: 4px;">$44.40 MXN / Kg</div>
                        </div>
                        <script>
                            function calcularPrecioEtico() {
                                var obra = parseFloat(document.getElementById('costoObra').value) || 0;
                                var insumos = parseFloat(document.getElementById('costoInsumos').value) || 0;
                                var kg = parseFloat(document.getElementById('kgTotales').value) || 1;
                                var margen = parseFloat(document.getElementById('margenPorc').value) || 0;
                                var subtotal = (obra + insumos) / kg;
                                var finalVal = subtotal * (1 + (margen / 100));
                                document.getElementById('resultadoPrecio').innerText = '$' + finalVal.toFixed(2) + ' MXN / Kg';
                            }
                        </script>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Prorrateo y Precios", "/admin/financiero", session.name, content), ContentType.Text.Html)
            }

            // RN-W-09: VENTAS Y LIQUIDACIONES
            get("/admin/ventas") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">📄 Registro de Ventas y Fichas Técnicas (RN-W-09)</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Control comercial de ventas concretadas y certificados de trazabilidad con QR.</p>
                    </div>
                    
                    <div class="card">
                        <h3 style="margin-top: 0; color: #2C1E16;">Ventas Registradas (${ventasStore.size})</h3>
                        <table>
                            <tr><th>ID Venta</th><th>Macro-lote</th><th>Comprador</th><th>Kg Vendidos</th><th>Importe Total</th><th>Comprobante</th></tr>
                            ${ventasStore.joinToString("") { v ->
                                "<tr><td><b>${v.id}</b></td><td>${v.macroLoteId}</td><td>${v.compradorUsername}</td><td>${v.kgVendidos} kg</td><td><b>\$${v.importeTotal} MXN</b></td><td><a href='/admin/documentos/factura/${v.id}' target='_blank' class='btn' style='padding: 4px 10px; font-size: 11px;'>📄 Ver Factura</a></td></tr>"
                            }}
                        </table>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Registro de Ventas", "/admin/ventas", session.name, content), ContentType.Text.Html)
            }

            // RN-W-10 & RN-W-11: REPORTES Y DOCUMENTOS DESCARGABLES/IMPRIMIBLES (PDF/XML)
            get("/admin/reportes") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val totalKg = cosechasStore.sumOf { it.kilogramos }.coerceAtLeast(8450.0)
                val content = """
                    <h1>📊 Reportes Administrativos, KPIs y Documentación B2B (RN-W-11)</h1>
                    <p>Supervisión de acopio, producción, variación mensual y repositorio de descarga de contratos y facturas.</p>
                    
                    <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 16px; margin-bottom: 25px;">
                        <div class="card" style="margin-bottom:0;">
                            <h3>Producción Total</h3>
                            <p>${totalKg} kg</p>
                        </div>
                        <div class="card" style="margin-bottom:0;">
                            <h3>Lotes Activos</h3>
                            <p>${microlotesStore.size.coerceAtLeast(12)}</p>
                        </div>
                        <div class="card" style="margin-bottom:0;">
                            <h3>Variación Mensual</h3>
                            <p style="color: #2D7D46;">+14.2%</p>
                        </div>
                    </div>

                    <div class="card">
                        <h3 style="color: #1B4D3E; margin-top:0;">📥 Exportación & Repositorio de Documentos B2B Imprimibles</h3>
                        <p style="font-size: 13px; color: #64748B;">Generación instantánea e impresión de documentación fiscal, contractual y técnica.</p>
                        <div style="display: flex; gap: 12px; flex-wrap: wrap; margin-top: 15px;">
                            <a href="/admin/reportes/csv" class="btn">📥 Descargar Reporte CSV / Excel</a>
                            <a href="/admin/documentos/factura/FAC-2026-01" target="_blank" class="btn" style="background: #1B4D3E;">📄 Generar Factura Fiscal (PDF)</a>
                            <a href="/admin/documentos/contrato/CON-2026-01" target="_blank" class="btn" style="background: #C67C4E;">📑 Generar Contrato B2B (PDF)</a>
                            <a href="/admin/documentos/certificado/CERT-2026-01" target="_blank" class="btn" style="background: #2563EB;">🏅 Generar Certificado SCA</a>
                        </div>
                    </div>

                    <div class="card" style="background: #FFF7ED; border: 1px solid #FFEDD5;">
                        <h3 style="color: #C2410C; margin-top:0;">Alertas Climáticas Activas (${alertasStore.size})</h3>
                        ${alertasStore.joinToString("") { "<p><b>${it.titulo}:</b> ${it.mensaje} (${it.fecha})</p>" }}
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Reportes y Alertas", "/admin/reportes", session.name, content), ContentType.Text.Html)
            }

            get("/admin/reportes/csv") {
                val csvHeader = "ID,Productor,Variedad,Kilogramos,Comunidad,Fecha\n"
                val csvRows = cosechasStore.joinToString("\n") { 
                    "${it.id},${it.productorUsername},${it.variedad},${it.kilogramos},${it.comunidad},${it.fechaCorte}"
                }
                call.respondBytes(
                    bytes = (csvHeader + csvRows).toByteArray(Charsets.UTF_8),
                    contentType = ContentType.Text.CSV,
                    status = HttpStatusCode.OK
                )
            }

            // DOCUMENTOS IMPRIMIBLES (FACTURA, CONTRATO, CERTIFICADO)
            get("/admin/documentos/factura/{id}") {
                val id = call.parameters["id"] ?: "FAC-2026"
                val html = """
                    <!DOCTYPE html>
                    <html lang="es">
                    <head>
                        <meta charset="UTF-8">
                        <title>Factura Fiscal - $id - AgroCafé</title>
                        <style>
                            body { font-family: sans-serif; padding: 40px; color: #2C1E16; }
                            .header { display: flex; justify-content: space-between; border-bottom: 2px solid #1B4D3E; padding-bottom: 20px; }
                            .table { width: 100%; border-collapse: collapse; margin-top: 30px; }
                            .table th, .table td { border: 1px solid #CBD5E1; padding: 12px; text-align: left; }
                            .btn-print { background: #1B4D3E; color: white; border: none; padding: 10px 20px; border-radius: 8px; cursor: pointer; font-weight: bold; }
                            @media print { .btn-print { display: none; } }
                        </style>
                    </head>
                    <body>
                        <button onclick="window.print()" class="btn-print">🖨️ Imprimir / Guardar como PDF</button>
                        <div class="header" style="margin-top: 20px;">
                            <div>
                                <h2>☕ AgroCafé Comunitaria S.A. de C.V.</h2>
                                <p>RFC: AGC260606XYZ<br>Finca Ofelia, Hidalgo, México</p>
                            </div>
                            <div style="text-align: right;">
                                <h3>FACTURA FISCAL</h3>
                                <p><b>Folio:</b> $id<br><b>Fecha:</b> 06/06/2026</p>
                            </div>
                        </div>
                        <table class="table">
                            <tr><th>Concepto</th><th>Cantidad</th><th>Precio Unitario</th><th>Importe</th></tr>
                            <tr><td>Café Pergamino Caturra (Macro-lote MACRO-2026)</td><td>100 kg</td><td>$78.50 MXN</td><td>$7,850.00 MXN</td></tr>
                        </table>
                        <h3 style="text-align: right; margin-top: 20px;">Total: $7,850.00 MXN</h3>
                    </body>
                    </html>
                """.trimIndent()
                call.respondText(html, ContentType.Text.Html)
            }

            get("/admin/documentos/contrato/{id}") {
                val id = call.parameters["id"] ?: "CON-2026"
                val html = """
                    <!DOCTYPE html>
                    <html lang="es">
                    <head>
                        <meta charset="UTF-8">
                        <title>Contrato B2B - $id - AgroCafé</title>
                        <style>
                            body { font-family: sans-serif; padding: 40px; color: #2C1E16; line-height: 1.6; }
                            .btn-print { background: #1B4D3E; color: white; border: none; padding: 10px 20px; border-radius: 8px; cursor: pointer; font-weight: bold; }
                            @media print { .btn-print { display: none; } }
                        </style>
                    </head>
                    <body>
                        <button onclick="window.print()" class="btn-print">🖨️ Imprimir / Guardar como PDF</button>
                        <h2 style="color: #1B4D3E; margin-top: 20px;">📑 Contrato de Compra-Venta Comercial de Café en Grano (B2B)</h2>
                        <p><b>Folio de Contrato:</b> $id</p>
                        <p>En Finca Ofelia, se celebra el presente contrato entre <b>AgroCafé Comunitaria</b> (Vendedor) y el <b>Comprador Comercial Registrado</b> (Comprador).</p>
                        <h3>Cláusulas Principales:</h3>
                        <p><b>Primera:</b> El Vendedor entrega la cantidad de café acordada bajo norma de calidad SCA.</p>
                        <p><b>Segunda:</b> Se garantiza el pago de un precio ético digno a los productores participantes.</p>
                        <div style="margin-top: 50px; display: flex; justify-content: space-between;">
                            <div>__________________________<br>Firma Vendedor (AgroCafé)</div>
                            <div>__________________________<br>Firma Comprador B2B</div>
                        </div>
                    </body>
                    </html>
                """.trimIndent()
                call.respondText(html, ContentType.Text.Html)
            }

            get("/admin/documentos/certificado/{id}") {
                val id = call.parameters["id"] ?: "CERT-2026"
                val html = """
                    <!DOCTYPE html>
                    <html lang="es">
                    <head>
                        <meta charset="UTF-8">
                        <title>Certificado SCA - $id - AgroCafé</title>
                        <style>
                            body { font-family: sans-serif; padding: 40px; color: #2C1E16; text-align: center; border: 10px solid #1B4D3E; margin: 20px; }
                            .btn-print { background: #1B4D3E; color: white; border: none; padding: 10px 20px; border-radius: 8px; cursor: pointer; font-weight: bold; margin-bottom: 20px; }
                            @media print { .btn-print { display: none; } }
                        </style>
                    </head>
                    <body>
                        <button onclick="window.print()" class="btn-print">🖨️ Imprimir Certificado</button>
                        <div style="font-size: 60px;">☕</div>
                        <h1 style="color: #1B4D3E;">Certificado Oficial de Calidad SCA</h1>
                        <p style="font-size: 18px;">Certificado No: <b>$id</b></p>
                        <p>Se certifica que el lote de café de la <b>Finca Ofelia</b> fue evaluado en taza obteniendo <b>86.5 Puntos SCA (Café de Especialidad)</b>.</p>
                        <p><b>Puntaje de Catación:</b> Acidez Brillante (8.5) • Cuerpo Sedoso (8.7) • Notas Florales y Cítricas</p>
                    </body>
                    </html>
                """.trimIndent()
                call.respondText(html, ContentType.Text.Html)
            }

            // --- SUB-MÓDULO 1: GESTIÓN DE USUARIOS Y ROLES (RN-W-01) INTERACTIVO ---
            get("/admin/usuarios") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">👤 Gestión de Usuarios y Asignación de Roles (RN-W-01)</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Formulario interactivo para registrar usuarios, asignar roles y controlar el acceso.</p>
                    </div>

                    <div class="card" style="background: #F0FDF4; border: 1px solid #BBF7D0; margin-bottom: 25px;">
                        <h3 style="margin-top:0; color: #1B4D3E;">Registrar Nuevo Usuario / Asignar Rol</h3>
                        <form method="POST" action="/admin/usuarios/crear">
                            <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 12px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E;">Nombre Completo:</label>
                                    <input type="text" name="fullName" placeholder="Ej. Ana María López" required style="width: 100%; padding: 8px; border-radius: 8px; border: 1px solid #CBD5E1;" />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E;">Correo Electrónico:</label>
                                    <input type="email" name="email" placeholder="ana@agrocafe.com" required style="width: 100%; padding: 8px; border-radius: 8px; border: 1px solid #CBD5E1;" />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E;">Rol a Asignar:</label>
                                    <select name="role" style="width: 100%; padding: 8px; border-radius: 8px; border: 1px solid #CBD5E1;">
                                        <option value="Administrador">Administrador</option>
                                        <option value="Comprador B2B">Comprador B2B</option>
                                        <option value="Productor">Productor</option>
                                    </select>
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E;">Contraseña Inicial:</label>
                                    <input type="password" name="password" placeholder="••••••••" required style="width: 100%; padding: 8px; border-radius: 8px; border: 1px solid #CBD5E1;" />
                                </div>
                            </div>
                            <button type="submit" class="btn" style="margin-top: 15px;">Crear Usuario</button>
                        </form>
                    </div>
                    
                    <div class="card">
                        <h3 style="margin-top: 0; color: #2C1E16;">Usuarios del Sistema (${users.size})</h3>
                        <table>
                            <tr><th>Nombre</th><th>Correo</th><th>Rol Asignado</th><th>Estado</th><th>Acción</th></tr>
                            ${users.joinToString("") { u ->
                                "<tr><td><b>${u.fullName}</b></td><td>${u.email}</td><td><span style='background: #E2E8F0; padding: 4px 8px; border-radius: 6px;'>${u.role}</span></td><td><span style='color: #2D7D46; font-weight: bold;'>Activo</span></td><td><form method='POST' action='/admin/usuarios/eliminar' style='margin:0;'><input type='hidden' name='email' value='${u.email}' /><button type='submit' class='btn' style='background:#EF4444; padding:4px 8px; font-size:11px;'>Eliminar</button></form></td></tr>"
                            }}
                        </table>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Usuarios y Roles", "/admin/usuarios", session.name, content), ContentType.Text.Html)
            }

            post("/admin/usuarios/crear") {
                val params = call.receiveParameters()
                val fullName = params["fullName"] ?: "Usuario Nuevo"
                val email = params["email"] ?: "usuario@agrocafe.com"
                val role = params["role"] ?: "Productor"
                val password = params["password"] ?: "123"

                val nuevoUser = User(username = email, password = password, role = role, fullName = fullName, email = email)
                users.add(nuevoUser)
                saveUsers(users)
                call.respondRedirect("/admin/usuarios")
            }

            post("/admin/usuarios/eliminar") {
                val params = call.receiveParameters()
                val email = params["email"] ?: ""
                users.removeIf { it.email == email || it.username == email }
                saveUsers(users)
                call.respondRedirect("/admin/usuarios")
            }

            // --- SUB-MÓDULO 3: FILTROS AVANZADOS DE MICRO-LOTES (RN-W-04) DINÁMICO ---
            get("/admin/microlotes-filtro") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">🔍 Consulta y Filtros Avanzados de Micro-lotes (RN-W-04)</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Buscador dinámico en tiempo real por variedad, código QR o productor.</p>
                    </div>
                    
                    <div class="card">
                        <input type="text" id="searchInput" onkeyup="filtrarTabla()" placeholder="🔍 Escribe para buscar por variedad, productor o código..." style="padding: 12px 16px; width: 100%; border-radius: 12px; border: 1px solid #CBD5E1; font-size: 14px; box-sizing: border-box; margin-bottom: 20px;" />

                        <h3 style="margin-top: 0; color: #2C1E16;">Micro-lotes Registrados (${microlotesStore.size})</h3>
                        <table id="tablaMicrolotes">
                            <thead>
                                <tr><th>Código QR</th><th>Productor</th><th>Variedad</th><th>Kilogramos</th><th>Estado</th></tr>
                            </thead>
                            <tbody>
                                ${microlotesStore.joinToString("") { "<tr><td><b>${it.codigo}</b></td><td>${it.productorUsername}</td><td>${it.variedad}</td><td>${it.kilogramos} kg</td><td><span style='background:#DCFCE7; color:#15803D; padding:4px 8px; border-radius:6px;'>${it.estado}</span></td></tr>" }}
                            </tbody>
                        </table>
                        <script>
                            function filtrarTabla() {
                                var input = document.getElementById("searchInput").value.toUpperCase();
                                var rows = document.getElementById("tablaMicrolotes").getElementsByTagName("tr");
                                for (var i = 1; i < rows.length; i++) {
                                    var text = rows[i].textContent || rows[i].innerText;
                                    if (text.toUpperCase().indexOf(input) > -1) {
                                        rows[i].style.display = "";
                                    } else {
                                        rows[i].style.display = "none";
                                    }
                                }
                            }
                        </script>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Micro-lotes", "/admin/microlotes-filtro", session.name, content), ContentType.Text.Html)
            }

            // --- REQUISITO 2: AUTENTICACIÓN GOOGLE OAUTH 2.0 (DIRECTA Y ROBUSTA) ---
            get("/login-google") {
                val clientId = System.getenv("GOOGLE_CLIENT_ID") ?: "demo-client-id"
                val redirectUri = System.getenv("CALLBACK_URL") ?: "https://agrocafe-production.up.railway.app/callback"
                val googleAuthUrl = "https://accounts.google.com/o/oauth2/v2/auth?client_id=$clientId&redirect_uri=$redirectUri&response_type=code&scope=email%20profile"
                call.respondRedirect(googleAuthUrl)
            }

            get("/callback") {
                val code = call.parameters["code"]
                if (code.isNullOrBlank()) {
                    call.respondRedirect("/login?error=Error+de+autenticacion+con+Google")
                    return@get
                }

                val clientId = System.getenv("GOOGLE_CLIENT_ID") ?: "demo-client-id"
                val clientSecret = System.getenv("GOOGLE_CLIENT_SECRET") ?: "demo-client-secret"
                val redirectUri = System.getenv("CALLBACK_URL") ?: "https://agrocafe-production.up.railway.app/callback"

                val client = HttpClient(CIO)
                try {
                    val tokenResponse = client.post("https://oauth2.googleapis.com/token") {
                        contentType(ContentType.Application.FormUrlEncoded)
                        setBody(
                            listOf(
                                "code" to code,
                                "client_id" to clientId,
                                "client_secret" to clientSecret,
                                "redirect_uri" to redirectUri,
                                "grant_type" to "authorization_code"
                            ).formUrlEncode()
                        )
                    }

                    val tokenString: String = tokenResponse.body()
                    val tokenBody = jsonFormat.decodeFromString<Map<String, String>>(tokenString)
                    val accessToken = tokenBody["access_token"]

                    if (!accessToken.isNullOrBlank()) {
                        val userInfoString: String = client.get("https://www.googleapis.com/oauth2/v2/userinfo") {
                            header(HttpHeaders.Authorization, "Bearer $accessToken")
                        }.body()

                        val userInfo = jsonFormat.decodeFromString<Map<String, String>>(userInfoString)
                        val email = userInfo["email"] ?: "propietario@agrocafe.com"
                        val name = userInfo["name"] ?: "Propietario Finca Ofelia"

                        call.sessions.set(AgroUserSession(email = email, name = name, role = "Propietario"))

                        GlobalScope.launch(Dispatchers.IO) {
                            EmailService.sendEmail(
                                to = email,
                                subject = "¡Bienvenido a AgroCafé, $name!",
                                bodyHtml = "<h1>¡Hola $name!</h1><p>Has iniciado sesión exitosamente mediante Google OAuth 2.0 en AgroCafé como Propietario.</p>"
                            )
                        }

                        call.respondRedirect("/")
                    } else {
                        call.respondRedirect("/login?error=No+se+pudo+obtener+token+de+Google")
                    }
                } catch (e: Exception) {
                    call.respondRedirect("/login?error=Excepcion+Google+OAuth")
                } finally {
                    client.close()
                }
            }

            // --- REQUISITO 1 & 3: CRUD PROTEGIDO POR SESIONES Y CORREO SMTP ---
            get("/admin/lotes-crud") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login-google")
                    return@get
                }

                val html = """
                    <!DOCTYPE html>
                    <html lang="es">
                    <head>
                        <meta charset="UTF-8">
                        <title>AgroCafé - CRUD de Lotes de Cosecha</title>
                        <style>
                            body { font-family: sans-serif; background: #F9F6F0; margin: 0; padding: 20px; color: #2C3E50; }
                            .container { max-width: 950px; margin: 0 auto; background: white; padding: 30px; border-radius: 16px; box-shadow: 0 4px 12px rgba(0,0,0,0.05); }
                            h1 { color: #1B4D3E; margin-top: 0; }
                            table { width: 100%; border-collapse: collapse; margin-top: 20px; }
                            th, td { padding: 12px; border-bottom: 1px solid #E2E8F0; text-align: left; }
                            th { background: #1B4D3E; color: white; }
                            .btn { background: #2D7D46; color: white; padding: 10px 20px; border: none; border-radius: 8px; cursor: pointer; font-weight: bold; }
                            input { width: 100%; padding: 10px; margin: 8px 0 16px 0; border: 1px solid #CBD5E1; border-radius: 8px; box-sizing: border-box; }
                            .back { display: inline-block; margin-bottom: 20px; color: #2D7D46; text-decoration: none; font-weight: bold; }
                        </style>
                    </head>
                    <body>
                        <div class="container">
                            <a href="/" class="back">← Volver al Panel Principal</a>
                            <h1>🌱 CRUD de Lotes de Cosecha (Protegido por Sesión)</h1>
                            <p>Sesión activa: <b>${session.name}</b> (${session.email}) - Rol: <b>${session.role}</b></p>
                            
                            <div style="background: #F0FDF4; padding: 20px; border-radius: 12px; margin-top: 20px;">
                                <h3 style="margin-top:0; color: #1B4D3E;">Registrar Nuevo Lote de Cosecha (Dispara Correo SMTP)</h3>
                                <form method="POST" action="/admin/lotes-crud/crear">
                                    <label>Código o Nombre del Lote:</label>
                                    <input type="text" name="codigo" placeholder="Ej. Lote Finca Ofelia Norte" required />
                                    <label>Variedad de Café:</label>
                                    <input type="text" name="variedad" placeholder="Ej. Caturra Especial" required />
                                    <label>Kilogramos (Kg):</label>
                                    <input type="number" name="kilogramos" placeholder="Ej. 120" required />
                                    <button type="submit" class="btn">Registrar Lote y Notificar por Correo</button>
                                </form>
                            </div>

                            <h3 style="margin-top: 30px;">Lotes Registrados (${cosechasStore.size})</h3>
                            <table>
                                <tr><th>Código</th><th>Productor</th><th>Variedad</th><th>Kilogramos</th><th>Fecha</th></tr>
                                ${cosechasStore.joinToString("") { "<tr><td><b>${it.id}</b></td><td>${it.productorUsername}</td><td>${it.variedad}</td><td>${it.kilogramos} Kg</td><td>${it.fechaCorte}</td></tr>" }}
                            </table>
                        </div>
                    </body>
                    </html>
                """.trimIndent()
                call.respondText(html, ContentType.Text.Html)
            }

            post("/admin/lotes-crud/crear") {
                val session = call.sessions.get<AgroUserSession>()
                val params = call.receiveParameters()
                val codigo = params["codigo"] ?: "Lote Finca Ofelia"
                val variedad = params["variedad"] ?: "Caturra"
                val kg = params["kilogramos"]?.toDoubleOrNull() ?: 50.0

                val nuevaCosecha = CosechaRequest(
                    id = codigo,
                    parcelaId = "P-1",
                    productorUsername = session?.name ?: "Administrador",
                    recolectorUsername = "Equipo de Campo",
                    comunidad = "Finca Ofelia",
                    variedad = variedad,
                    kilogramos = kg,
                    humedad = 11.5,
                    altitud = 1450.0,
                    fechaCorte = "2026-06-06",
                    observaciones = "Registrado desde CRUD protegido por sesión."
                )
                cosechasStore.add(nuevaCosecha)

                // Disparar correo de notificación SMTP (Requisito 3)
                if (session != null) {
                    EmailService.sendEmail(
                        to = session.email,
                        subject = "Nuevo Lote Registrado: $codigo",
                        bodyHtml = "<h3>Nuevo lote de cosecha registrado en AgroCafé</h3><p><b>Lote:</b> $codigo</p><p><b>Variedad:</b> $variedad</p><p><b>Kilogramos:</b> $kg Kg</p>"
                    )
                }

                call.respondRedirect("/admin/lotes-crud")
            }

            // --- NUEVO: SINCRONIZACIÓN OFFLINE (RN-M-04) ---
            post("/sincronizar") {
                val cosechasOffline = try { call.receive<List<CosechaRequest>>() } catch (_: Exception) { emptyList() }
                cosechasStore.addAll(cosechasOffline)
                call.respond(mapOf("success" to true, "sincronizados" to cosechasOffline.size, "mensaje" to "Sincronización completada correctamente en servidor."))
            }
        }
    }.start(wait = true)
}
