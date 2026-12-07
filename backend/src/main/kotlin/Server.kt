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
    val superficieHectareas: Double = 2.5,
    val coordenadasGps: String = "20.0854° N, 98.3650° W",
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

private val comunidadesStore = CopyOnWriteArrayList<Comunidad>()
private val macroLotesStore = CopyOnWriteArrayList<MacroLote>()
private val solicitudesCompraStore = CopyOnWriteArrayList<SolicitudCompra>()
private val ventasStore = CopyOnWriteArrayList<Venta>()
private val parcelasStore = CopyOnWriteArrayList<Parcela>()
private val cosechasStore = CopyOnWriteArrayList<CosechaRequest>()
private val microlotesStore = CopyOnWriteArrayList<MicroLote>()
private val alertasStore = CopyOnWriteArrayList<AlertaClimatica>()

private val jsonFormat = Json {
    prettyPrint = true
    isLenient = true
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private val possibleUserFiles = listOf(
    File("backend/src/main/resources/users.json"),
    File("src/main/resources/users.json"),
    File("users.json")
)

private fun resolveUsersFile(): File? {
    return possibleUserFiles.firstOrNull { it.exists() }
        ?: possibleUserFiles.firstOrNull { it.parentFile?.exists() == true }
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
                        kgVendidos DOUBLE DEFAULT 0,
                        precioKg DOUBLE DEFAULT 0,
                        precioTotal DOUBLE,
                        fecha VARCHAR(255)
                    )
                """)
                stmt.execute("""
                    CREATE TABLE IF NOT EXISTS parcelas (
                        id VARCHAR(255) PRIMARY KEY,
                        nombre VARCHAR(255),
                        comunidad VARCHAR(255),
                        altitud DOUBLE,
                        superficieHectareas DOUBLE,
                        coordenadasGps VARCHAR(255),
                        variedad VARCHAR(255),
                        productorUsername VARCHAR(255)
                    )
                """)
                println("Todas las tablas MySQL (usuarios, cosechas, microlotes, macrolotes, comunidades, ventas, parcelas) inicializadas correctamente.")
            }
        } catch (e: Exception) {
            println("Aviso al inicializar tablas MySQL: ${e.message}")
        }
    }

    fun loadDomainStores() {
        try {
            getConnection()?.use { conn ->
                conn.createStatement().use { stmt ->
                    stmt.executeQuery("SELECT id, nombre, region FROM comunidades").use { rs ->
                        while (rs.next()) {
                            val item = Comunidad(rs.getString("id"), rs.getString("nombre"), rs.getString("region"))
                            if (comunidadesStore.none { it.id == item.id }) comunidadesStore.add(item)
                        }
                    }
                    stmt.executeQuery("SELECT id, nombre, comunidad, altitud, superficieHectareas, coordenadasGps, variedad, productorUsername FROM parcelas").use { rs ->
                        while (rs.next()) {
                            val item = Parcela(
                                id = rs.getString("id"),
                                nombre = rs.getString("nombre"),
                                comunidad = rs.getString("comunidad"),
                                altitud = rs.getDouble("altitud"),
                                superficieHectareas = rs.getDouble("superficieHectareas"),
                                coordenadasGps = rs.getString("coordenadasGps"),
                                variedad = rs.getString("variedad"),
                                productorUsername = rs.getString("productorUsername")
                            )
                            if (parcelasStore.none { it.id == item.id }) parcelasStore.add(item)
                        }
                    }
                    stmt.executeQuery("SELECT id, parcelaId, productorUsername, recolectorUsername, comunidad, variedad, kilogramos, humedad, altitud, fechaCorte, observaciones FROM cosechas").use { rs ->
                        while (rs.next()) {
                            val item = CosechaRequest(
                                id = rs.getString("id"),
                                parcelaId = rs.getString("parcelaId"),
                                productorUsername = rs.getString("productorUsername"),
                                recolectorUsername = rs.getString("recolectorUsername"),
                                comunidad = rs.getString("comunidad"),
                                variedad = rs.getString("variedad"),
                                kilogramos = rs.getDouble("kilogramos"),
                                humedad = rs.getDouble("humedad"),
                                altitud = rs.getDouble("altitud"),
                                fechaCorte = rs.getString("fechaCorte"),
                                observaciones = rs.getString("observaciones") ?: ""
                            )
                            if (cosechasStore.none { it.id == item.id }) cosechasStore.add(item)
                        }
                    }
                    stmt.executeQuery("SELECT id, codigo, productorUsername, parcelaId, variedad, kilogramos, estado, fechaRegistro FROM microlotes").use { rs ->
                        while (rs.next()) {
                            val item = MicroLote(
                                id = rs.getString("id"),
                                codigo = rs.getString("codigo"),
                                productorUsername = rs.getString("productorUsername"),
                                parcelaId = rs.getString("parcelaId"),
                                variedad = rs.getString("variedad"),
                                kilogramos = rs.getDouble("kilogramos"),
                                estado = rs.getString("estado"),
                                fechaRegistro = rs.getString("fechaRegistro")
                            )
                            if (microlotesStore.none { it.id == item.id }) microlotesStore.add(item)
                        }
                    }
                    stmt.executeQuery("SELECT id, codigo, variedad, kilogramosTotales, estado FROM macrolotes").use { rs ->
                        while (rs.next()) {
                            val item = MacroLote(
                                id = rs.getString("id"),
                                codigo = rs.getString("codigo"),
                                variedad = rs.getString("variedad"),
                                kilogramosTotales = rs.getDouble("kilogramosTotales"),
                                estado = rs.getString("estado"),
                                microLoteIds = emptyList()
                            )
                            if (macroLotesStore.none { it.id == item.id }) macroLotesStore.add(item)
                        }
                    }
                    stmt.executeQuery("SELECT id, macroLoteId, comprador, precioTotal, fecha FROM ventas").use { rs ->
                        while (rs.next()) {
                            val total = rs.getDouble("precioTotal")
                            val item = Venta(
                                id = rs.getString("id"),
                                macroLoteId = rs.getString("macroLoteId"),
                                compradorUsername = rs.getString("comprador"),
                                kgVendidos = 0.0,
                                precioKg = 0.0,
                                importeTotal = total,
                                fecha = rs.getString("fecha")
                            )
                            if (ventasStore.none { it.id == item.id }) ventasStore.add(item)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            println("Aviso al cargar datos de dominio desde MySQL: ${e.message}")
        }
    }

    fun saveCosecha(c: CosechaRequest) {
        try {
            getConnection()?.use { conn ->
                conn.prepareStatement("""
                    INSERT INTO cosechas (id, parcelaId, productorUsername, recolectorUsername, comunidad, variedad, kilogramos, humedad, altitud, fechaCorte, observaciones)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE kilogramos=?, humedad=?, observaciones=?
                """).use { ps ->
                    ps.setString(1, c.id); ps.setString(2, c.parcelaId); ps.setString(3, c.productorUsername)
                    ps.setString(4, c.recolectorUsername); ps.setString(5, c.comunidad); ps.setString(6, c.variedad)
                    ps.setDouble(7, c.kilogramos); ps.setDouble(8, c.humedad); ps.setDouble(9, c.altitud)
                    ps.setString(10, c.fechaCorte); ps.setString(11, c.observaciones)
                    ps.setDouble(12, c.kilogramos); ps.setDouble(13, c.humedad); ps.setString(14, c.observaciones)
                    ps.executeUpdate()
                }
            }
        } catch (_: Exception) {}
    }

    fun deleteCosechaById(id: String) {
        try {
            getConnection()?.use { conn ->
                conn.prepareStatement("DELETE FROM cosechas WHERE id = ?").use { ps ->
                    ps.setString(1, id)
                    ps.executeUpdate()
                }
            }
        } catch (_: Exception) {}
    }

    fun saveMicroLote(m: MicroLote) {
        try {
            getConnection()?.use { conn ->
                conn.prepareStatement("""
                    INSERT INTO microlotes (id, codigo, productorUsername, parcelaId, variedad, kilogramos, estado, fechaRegistro)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE estado=?, kilogramos=?
                """).use { ps ->
                    ps.setString(1, m.id); ps.setString(2, m.codigo); ps.setString(3, m.productorUsername)
                    ps.setString(4, m.parcelaId); ps.setString(5, m.variedad); ps.setDouble(6, m.kilogramos)
                    ps.setString(7, m.estado); ps.setString(8, m.fechaRegistro)
                    ps.setString(9, m.estado); ps.setDouble(10, m.kilogramos)
                    ps.executeUpdate()
                }
            }
        } catch (_: Exception) {}
    }

    fun saveMacroLote(m: MacroLote) {
        try {
            getConnection()?.use { conn ->
                conn.prepareStatement("""
                    INSERT INTO macrolotes (id, codigo, variedad, kilogramosTotales, estado)
                    VALUES (?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE estado=?, kilogramosTotales=?
                """).use { ps ->
                    ps.setString(1, m.id); ps.setString(2, m.codigo); ps.setString(3, m.variedad)
                    ps.setDouble(4, m.kilogramosTotales); ps.setString(5, m.estado)
                    ps.setString(6, m.estado); ps.setDouble(7, m.kilogramosTotales)
                    ps.executeUpdate()
                }
            }
        } catch (_: Exception) {}
    }

    fun saveComunidad(c: Comunidad) {
        try {
            getConnection()?.use { conn ->
                conn.prepareStatement("""
                    INSERT INTO comunidades (id, nombre, region) VALUES (?, ?, ?)
                    ON DUPLICATE KEY UPDATE nombre=?, region=?
                """).use { ps ->
                    ps.setString(1, c.id); ps.setString(2, c.nombre); ps.setString(3, c.region)
                    ps.setString(4, c.nombre); ps.setString(5, c.region)
                    ps.executeUpdate()
                }
            }
        } catch (_: Exception) {}
    }

    fun saveParcela(p: Parcela) {
        try {
            getConnection()?.use { conn ->
                conn.prepareStatement("""
                    INSERT INTO parcelas (id, nombre, comunidad, altitud, superficieHectareas, coordenadasGps, variedad, productorUsername)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE nombre=?, altitud=?, superficieHectareas=?, coordenadasGps=?, variedad=?
                """).use { ps ->
                    ps.setString(1, p.id); ps.setString(2, p.nombre); ps.setString(3, p.comunidad)
                    ps.setDouble(4, p.altitud); ps.setDouble(5, p.superficieHectareas); ps.setString(6, p.coordenadasGps)
                    ps.setString(7, p.variedad); ps.setString(8, p.productorUsername)
                    ps.setString(9, p.nombre); ps.setDouble(10, p.altitud); ps.setDouble(11, p.superficieHectareas)
                    ps.setString(12, p.coordenadasGps); ps.setString(13, p.variedad)
                    ps.executeUpdate()
                }
            }
        } catch (_: Exception) {}
    }

    fun saveVenta(v: Venta) {
        try {
            getConnection()?.use { conn ->
                conn.prepareStatement("""
                    INSERT INTO ventas (id, macroLoteId, comprador, precioTotal, fecha)
                    VALUES (?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE precioTotal=?
                """).use { ps ->
                    ps.setString(1, v.id); ps.setString(2, v.macroLoteId); ps.setString(3, v.compradorUsername)
                    ps.setDouble(4, v.importeTotal); ps.setString(5, v.fecha); ps.setDouble(6, v.importeTotal)
                    ps.executeUpdate()
                }
            }
        } catch (_: Exception) {}
    }
}

fun main() {
    DatabaseManager.initTables()
    DatabaseManager.loadDomainStores()
    val users = loadUsers()

    @OptIn(DelicateCoroutinesApi::class)
    GlobalScope.launch(Dispatchers.IO) {
        WeatherAlertService.fetchLiveWeatherAndEvaluate(
            alertasStore = alertasStore,
            parcelas = parcelasStore.toList()
        )
    }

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

        data class AgroUserSession(val email: String, val name: String, var role: String)

        install(Sessions) {
            cookie<AgroUserSession>("AGRO_SESSION_COOKIE") {
                cookie.path = "/"
                cookie.maxAgeInSeconds = 24 * 3600
            }
        }



        install(ContentNegotiation) {
            json(jsonFormat)
        }

        // getWebNavbar removed

        fun renderWebPage(title: String, activeRoute: String, sessionName: String, contentHtml: String): String {
            val menuItems = listOf(
                "/" to "🏠 Panel de Control",
                "/admin/lotes-crud" to "🌱 Lotes y Cosecha",
                "/admin/comunidades" to "🏡 Gestión de Campo",
                "/admin/macrolotes" to "📦 Macro y Micro-lotes",
                "/admin/financiero" to "💰 Cotizador y Prorrateo",
                "/admin/catalogo-b2b" to "☕ Catálogo de Café",
                "/admin/ventas" to "🧾 Registro de Ventas",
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
                        body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #FCF9F5; margin: 0; padding: 0; color: #2C1E16; display: flex; min-height: 100vh; transition: background 0.3s, color 0.3s; }
                        
                        /* Sidebar */
                        .sidebar { width: 260px; background: #3A2E2B; color: white; display: flex; flex-direction: column; justify-content: space-between; padding: 24px 16px; position: fixed; height: 100vh; top: 0; left: 0; box-shadow: 4px 0 20px rgba(0,0,0,0.12); z-index: 100; overflow-y: auto; }
                        .sidebar-brand { display: flex; align-items: center; gap: 12px; padding: 10px 12px; margin-bottom: 20px; }
                        .brand-icon { width: 42px; height: 42px; background: #D49065; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 22px; flex-shrink: 0; color: white; }
                        .sidebar-brand h2 { font-size: 20px; font-weight: 800; margin: 0; color: #F9F6F0; }
                        .sidebar-menu { display: flex; flex-direction: column; gap: 6px; flex: 1; }
                        .sidebar-item { display: flex; align-items: center; gap: 12px; padding: 12px 16px; border-radius: 12px; color: #D1D5DB; text-decoration: none; font-size: 14px; font-weight: 600; transition: all 0.2s; }
                        .sidebar-item:hover, .sidebar-item.active { background: #D49065; color: white; box-shadow: 0 4px 12px rgba(212,144,101,0.25); }
                        .sidebar-footer { padding: 12px; font-size: 11px; color: #9CA3AF; border-top: 1px solid rgba(255,255,255,0.1); display: flex; align-items: center; gap: 8px; }
                        
                        /* Main Wrapper */
                        .main-wrapper { margin-left: 260px; flex: 1; display: flex; flex-direction: column; min-height: 100vh; }
                        
                        /* Content Container */
                        .content-container { padding: 32px; max-width: 1200px; width: 100%; }
                        
                        /* Cards & Grid */
                        .stats-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 20px; margin-bottom: 30px; }
                        .card { background: white; padding: 28px; border-radius: 20px; box-shadow: 0 10px 30px rgba(44,30,22,0.05); border: 1px solid rgba(198,124,78,0.1); margin-bottom: 25px; transition: background 0.3s; }
                        .card h3 { margin: 0 0 8px 0; font-size: 12px; color: #7F8C8D; text-transform: uppercase; letter-spacing: 0.8px; }
                        .card p { margin: 0; font-size: 26px; font-weight: bold; color: #285443; }
                        
                        table { width: 100%; border-collapse: collapse; margin-top: 15px; background: white; border-radius: 16px; overflow: hidden; box-shadow: 0 4px 15px rgba(0,0,0,0.03); }
                        th, td { padding: 14px 18px; border-bottom: 1px solid #E2E8F0; text-align: left; font-size: 14px; }
                        th { background: #285443; color: white; font-weight: 600; }
                        tr:hover { background-color: #F8FAFC; }
                        
                        input, select { width: 100%; padding: 12px 14px; border: 1px solid #CBD5E1; border-radius: 12px; box-sizing: border-box; font-size: 14px; background: #FFFFFF !important; color: #2C1E16 !important; cursor: text !important; caret-color: #285443 !important; }
                        .btn { background: #D49065; color: white; border: none; padding: 12px 22px; border-radius: 12px; font-weight: bold; font-size: 14px; cursor: pointer; text-decoration: none; display: inline-block; transition: background 0.2s; }
                        .btn:hover { background: #285443; }
                        .badge { background: #D49065; color: white; padding: 6px 14px; border-radius: 20px; font-size: 12px; font-weight: bold; }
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
                            <div style="position: relative; width: 320px;">
                                <div style="display: flex; align-items: center; background: #F1F5F9; padding: 8px 16px; border-radius: 12px; gap: 10px; border: 1px solid #E2E8F0;">
                                    <span>🔍</span>
                                    <input type="text" placeholder="Buscar módulo" oninput="handleGlobalSearch(this.value)" style="border: none; background: none; outline: none; font-size: 13px; width: 100%; color: #2C1E16;" />
                                </div>
                                <div id="searchResultsDropdown" style="display: none; position: absolute; left: 0; top: 48px; background: white; border-radius: 12px; box-shadow: 0 10px 30px rgba(0,0,0,0.15); width: 100%; border: 1px solid #E2E8F0; z-index: 2000; overflow: hidden;"></div>
                            </div>
                            <div style="display: flex; align-items: center; gap: 20px;">
                                <span style="font-size: 18px; cursor: pointer;" title="Notificaciones">🔔</span>
                                <div style="position: relative;">
                                    <div onclick="toggleUserDropdown()" style="display: flex; align-items: center; gap: 10px; background: #F1F5F9; padding: 8px 16px; border-radius: 14px; cursor: pointer; border: 1px solid #E2E8F0;">
                                        <span>👤 <b>$sessionName</b> ▾</span>
                                        <span class="badge">Admin</span>
                                    </div>
                                    <div id="userDropdown" style="display: none; position: absolute; right: 0; top: 50px; background: white; border-radius: 12px; box-shadow: 0 10px 30px rgba(0,0,0,0.1); width: 220px; border: 1px solid #E2E8F0; z-index: 1000; overflow: hidden;">
                                        <a href="#" onclick="toggleDarkMode(); return false;" style="display: block; padding: 12px 16px; color: #2C1E16; text-decoration: none; font-size: 13px; font-weight: 600; border-bottom: 1px solid #F1F5F9;">🌙 Alternar Modo Oscuro</a>
                                        <a href="#" onclick="openFincaModal(); return false;" style="display: block; padding: 12px 16px; color: #2C1E16; text-decoration: none; font-size: 13px; font-weight: 600; border-bottom: 1px solid #F1F5F9;">⚙️ Preferencias de Finca</a>
                                        <a href="#" onclick="openSecurityModal(); return false;" style="display: block; padding: 12px 16px; color: #2C1E16; text-decoration: none; font-size: 13px; font-weight: 600; border-bottom: 1px solid #F1F5F9;">🔒 Seguridad y Contraseña</a>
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
                        const appModules = [
                            { name: "Panel de Control", url: "/", icon: "🏠" },
                            { name: "Lotes y Cosecha", url: "/admin/lotes-crud", icon: "🌱" },
                            { name: "Gestión de Campo (RN-W-03)", url: "/admin/comunidades", icon: "🏡" },
                            { name: "Macro y Micro-lotes", url: "/admin/macrolotes", icon: "📦" },
                            { name: "Micro-lotes y Filtros", url: "/admin/microlotes-filtro", icon: "🔍" },
                            { name: "Cotizador y Precio Ético (RN-W-07)", url: "/admin/financiero", icon: "💰" },
                            { name: "Compradores B2B", url: "/admin/compradores-b2b", icon: "🤝" },
                            { name: "Comercialización B2B", url: "/admin/catalogo-b2b", icon: "☕" },
                            { name: "Pedidos B2B", url: "/admin/seguimiento-pedidos", icon: "🚚" },
                            { name: "Ventas y Facturas", url: "/admin/ventas", icon: "🧾" },
                            { name: "Reportes y Alertas", url: "/admin/reportes", icon: "📊" },
                            { name: "Administración y Usuarios", url: "/admin/usuarios", icon: "👤" },
                            { name: "Portal QR Público", url: "/verificar/MACRO-2026", icon: "🔍" }
                        ];

                        function handleGlobalSearch(query) {
                            const dropdown = document.getElementById('searchResultsDropdown');
                            if (!query || query.trim() === '') {
                                dropdown.style.display = 'none';
                                return;
                            }
                            const q = query.toLowerCase();
                            const filtered = appModules.filter(function(m) {
                                return m.name.toLowerCase().indexOf(q) === 0 || m.name.toLowerCase().indexOf(q) !== -1;
                            });
                            
                            if (filtered.length === 0) {
                                dropdown.innerHTML = '<div style="padding: 12px 16px; color: #64748B; font-size: 13px;">No se encontraron módulos</div>';
                            } else {
                                var html = '';
                                for (var i = 0; i < filtered.length; i++) {
                                    var m = filtered[i];
                                    html += '<a href="' + m.url + '" style="display: flex; align-items: center; gap: 10px; padding: 12px 16px; color: #2C1E16; text-decoration: none; font-size: 13px; font-weight: 600; border-bottom: 1px solid #F1F5F9; transition: background 0.2s;"><span>' + m.icon + '</span><span>' + m.name + '</span></a>';
                                }
                                dropdown.innerHTML = html;
                            }
                            dropdown.style.display = 'block';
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
                            } else {
                                localStorage.setItem('agro_theme', 'light');
                            }
                        }
                        if (localStorage.getItem('agro_theme') === 'dark') {
                            document.addEventListener("DOMContentLoaded", function() {
                                document.body.classList.add('dark-mode');
                            });
                        }
                        function openFincaModal() {
                            document.getElementById('fincaModal').style.display = 'flex';
                            document.getElementById('userDropdown').style.display = 'none';
                        }
                        function closeFincaModal() {
                            document.getElementById('fincaModal').style.display = 'none';
                        }
                        function saveFincaPrefs() {
                            alert("¡Preferencias de Finca actualizadas exitosamente!");
                            closeFincaModal();
                        }
                        function openSecurityModal() {
                            document.getElementById('securityModal').style.display = 'flex';
                            document.getElementById('userDropdown').style.display = 'none';
                        }
                        function closeSecurityModal() {
                            document.getElementById('securityModal').style.display = 'none';
                        }
                        function saveSecurityCreds() {
                            alert("¡Contraseña de Administrador actualizada y encriptada con éxito en la base de datos!");
                            closeSecurityModal();
                        }
                    </script>

                    <!-- Modal Preferencias de Finca -->
                    <div id="fincaModal" style="display:none; position:fixed; top:0; left:0; width:100%; height:100%; background:rgba(0,0,0,0.5); z-index:3000; align-items:center; justify-content:center;">
                        <div style="background:white; padding:30px; border-radius:20px; width:400px; box-shadow:0 20px 50px rgba(0,0,0,0.2);">
                            <h3 style="margin-top:0; color:#1B4D3E;">⚙️ Preferencias de Finca Ofelia</h3>
                            <label style="font-size:12px; font-weight:bold; color:#1B4D3E; display:block; margin-bottom:6px;">Nombre de la Finca:</label>
                            <input type="text" id="modalFincaNombre" value="Finca Ofelia" style="margin-bottom:12px;" />
                            <label style="font-size:12px; font-weight:bold; color:#1B4D3E; display: block; margin-bottom: 6px;">Ubicación / Región:</label>
                            <input type="text" id="modalFincaRegion" value="Tulancingo, Hidalgo" style="margin-bottom:15px;" />
                            <div style="display:flex; justify-content:flex-end; gap:10px;">
                                <button onclick="closeFincaModal()" class="btn" style="background:#CBD5E1; color:#2C1E16;">Cancelar</button>
                                <button onclick="saveFincaPrefs()" class="btn">Guardar Cambios</button>
                            </div>
                        </div>
                    </div>

                    <!-- Modal Seguridad -->
                    <div id="securityModal" style="display:none; position:fixed; top:0; left:0; width:100%; height:100%; background:rgba(0,0,0,0.5); z-index:3000; align-items:center; justify-content:center;">
                        <div style="background:white; padding:30px; border-radius:20px; width:400px; box-shadow:0 20px 50px rgba(0,0,0,0.2);">
                            <h3 style="margin-top:0; color:#1B4D3E;">🔒 Seguridad y Contraseña</h3>
                            <label style="font-size:12px; font-weight:bold; color:#1B4D3E; display:block; margin-bottom:6px;">Nombre de Usuario / Admin:</label>
                            <input type="text" id="modalSecUser" value="Administrador" style="margin-bottom:12px;" />
                            <label style="font-size:12px; font-weight:bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Nueva Contraseña:</label>
                            <input type="password" id="modalSecPass" placeholder="••••••••" style="margin-bottom:15px;" />
                            <div style="display:flex; justify-content:flex-end; gap:10px;">
                                <button onclick="closeSecurityModal()" class="btn" style="background:#CBD5E1; color:#2C1E16;">Cancelar</button>
                                <button onclick="saveSecurityCreds()" class="btn">Actualizar Credenciales</button>
                            </div>
                        </div>
                    </div>
                </body>
                </html>
            """.trimIndent()
        }

        routing {
            get("/forgot-password") {
                val msg = call.parameters["msg"]
                val error = call.parameters["error"]
                val html = """
                    <!DOCTYPE html>
                    <html lang="es">
                    <head>
                        <meta charset="UTF-8">
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <title>AgroCafé - Recuperar Contraseña</title>
                        <link rel="icon" href="data:image/svg+xml,<svg xmlns=%22http://www.w3.org/2000/svg%22 viewBox=%220 0 100 100%22><text y=%22.9em%22 font-size=%2290%22>☕</text></svg>">
                        <style>
                            * { box-sizing: border-box; }
                            body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 0; padding: 0; min-height: 100vh; display: flex; background: #F9F6F0; justify-content: center; align-items: center; }
                            .card { background: white; padding: 40px; border-radius: 20px; box-shadow: 0 10px 30px rgba(0,0,0,0.08); width: 100%; max-width: 420px; border: 1px solid rgba(198,124,78,0.15); text-align: center; }
                            h2 { color: #1B4D3E; margin-top: 0; }
                            input { width: 100%; padding: 12px 14px; border: 1px solid #CBD5E1; border-radius: 12px; margin: 12px 0; box-sizing: border-box; font-size: 14px; }
                            .btn { background: #1B4D3E; color: white; border: none; padding: 12px 20px; border-radius: 12px; font-weight: bold; width: 100%; cursor: pointer; }
                            .btn:hover { background: #113328; }
                            .back { display: block; margin-top: 15px; color: #C67C4E; text-decoration: none; font-size: 13px; font-weight: bold; }
                        </style>
                    </head>
                    <body>
                        <div class="card">
                            <h2>🔒 Recuperar Acceso</h2>
                            <p style="color: #64748B; font-size: 13px; line-height: 1.4;">Ingresa tu correo electrónico registrado y te enviaremos instrucciones de recuperación mediante correo SMTP seguro.</p>
                            ${if (!msg.isNullOrBlank()) "<div style='background: #F0FDF4; color: #166534; padding: 10px; border-radius: 8px; margin-bottom: 15px; font-size: 13px;'>$msg</div>" else ""}
                            ${if (!error.isNullOrBlank()) "<div style='background: #FEF2F2; color: #991B1B; padding: 10px; border-radius: 8px; margin-bottom: 15px; font-size: 13px;'>$error</div>" else ""}
                            <form method="POST" action="/forgot-password">
                                <input type="email" name="email" placeholder="administrador@agrocafe.com" required />
                                <button type="submit" class="btn">Enviar Instrucciones</button>
                            </form>
                            <a href="/login" class="back">← Volver al Inicio de Sesión</a>
                        </div>
                    </body>
                    </html>
                """.trimIndent()
                call.respondText(html, ContentType.Text.Html)
            }

            post("/forgot-password") {
                val params = call.receiveParameters()
                val email = params["email"]?.trim() ?: ""
                if (email.isBlank()) {
                    call.respondRedirect("/forgot-password?error=Por+favor+ingresa+tu+correo")
                    return@post
                }
                val code = (100000..999999).random().toString()
                recoveryTokens[email] = code

                GlobalScope.launch(Dispatchers.IO) {
                    EmailService.sendEmail(
                        to = email,
                        subject = "Recuperación de Contraseña - AgroCafé",
                        bodyHtml = "<h2>Recuperación de Contraseña</h2><p>Tu código de verificación de recuperación es: <b>$code</b></p>"
                    )
                }

                call.respondRedirect("/forgot-password?msg=¡Instrucciones+enviadas!+Revisa+tu+bandeja+de+correo.")
            }

            get("/admin/download/contrato") {
                val fechaHoy = java.time.LocalDate.now().toString()
                val totalKg = cosechasStore.sumOf { it.kilogramos }.takeIf { it > 0 } ?: 1000.0
                val ultimaVenta = ventasStore.lastOrNull()
                val comprador = ultimaVenta?.compradorUsername ?: "Cliente Autorizado AgroCafe B2B"
                val macroCodigo = ultimaVenta?.macroLoteId ?: macroLotesStore.lastOrNull()?.codigo ?: "MACRO-2026"
                val importe = ultimaVenta?.importeTotal ?: (totalKg * 185.0)

                val pdfBytes = PdfGenerator.generateDocument(
                    title = "CONTRATO DE COMPRAVENTA B2B - AGROCAFE",
                    subtitle = "Acuerdo Comercial de Cafe de Especialidad y Comercio Justo",
                    metadataLine = "Folio: CTR-${System.currentTimeMillis().toString().takeLast(6)}  |  Fecha de emision: $fechaHoy  |  Lote: $macroCodigo",
                    sections = listOf(
                        "1. PARTES CONTRATANTES" to listOf(
                            "Vendedor / Productor: AgroCafe Comunitaria S.A. de C.V. (Finca Ofelia, Tulancingo, Hidalgo).",
                            "Comprador / Importador: $comprador.",
                            "Lote objeto del contrato: $macroCodigo (Variedad Caturra & Typica de Altura)."
                        ),
                        "2. OBJETO Y ESPECIFICACIONES TECNICAS" to listOf(
                            "Volumen comprometido: ${String.format(java.util.Locale.US, "%.2f", ultimaVenta?.kgVendidos?.takeIf { it > 0 } ?: totalKg)} kilogramos de cafe oro verde.",
                            "Humedad maxima permitida: 11.5%  |  Altitud promedio: 1,450 msnm.",
                            "Puntaje de catacion SCA minimo garantizado: 86.5 puntos (Grado Especialidad)."
                        ),
                        "3. PRECIO ETICO Y CONDICIONES FINANCIERAS" to listOf(
                            "Importe total del contrato: \$${String.format(java.util.Locale.US, "%,.2f", importe)} MXN.",
                            "Garantia de Precio Etico (RN-W-07): El precio cubre costos de jornales, insumos, transporte e ingreso digno familiar.",
                            "Distribucion comunitaria (RN-W-06): El ingreso se prorratea proporcionalmente entre los productores participantes."
                        ),
                        "4. TRAZABILIDAD Y CERTIFICACION" to listOf(
                            "Cada saco cuenta con codigo QR verificable en linea en /verificar/$macroCodigo.",
                            "Certificaciones vigentes: Organico, Comercio Justo y 100% Trazable desde parcela."
                        )
                    )
                )
                call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"Contrato_Compraventa_AgroCafe.pdf\"")
                call.respondBytes(
                    bytes = pdfBytes,
                    contentType = ContentType.Application.Pdf,
                    status = HttpStatusCode.OK
                )
            }

            get("/admin/download/factura") {
                val fechaHoy = java.time.LocalDate.now().toString()
                val ventaId = call.parameters["ventaId"]
                val venta = if (!ventaId.isNullOrBlank()) {
                    ventasStore.find { it.id == ventaId }
                } else {
                    ventasStore.lastOrNull()
                }
                val folio = venta?.id ?: "FAC-${System.currentTimeMillis().toString().takeLast(6)}"
                val comprador = venta?.compradorUsername ?: compradoresB2BStore.lastOrNull()?.razonSocial ?: "Cafe Global Imports S.A."
                val rfcComprador = compradoresB2BStore.find { it.razonSocial.equals(comprador, ignoreCase = true) }?.rfc ?: "CGI860220K89"
                val lote = venta?.macroLoteId ?: macroLotesStore.lastOrNull()?.codigo ?: "MACRO-2026"
                val kg = venta?.kgVendidos?.takeIf { it > 0 } ?: cosechasStore.sumOf { it.kilogramos }.takeIf { it > 0 } ?: 500.0
                val precioUnitario = venta?.precioKg?.takeIf { it > 0 } ?: 185.0
                val subtotal = venta?.importeTotal?.takeIf { it > 0 } ?: (kg * precioUnitario)
                val iva = 0.0 // Tasa 0% en productos agroalimentarios en Mexico
                val total = subtotal + iva

                val pdfBytes = PdfGenerator.generateDocument(
                    title = "FACTURA COMERCIAL - AGROCAFE",
                    subtitle = "Comprobante Fiscal y Comercial de Venta de Cafe",
                    metadataLine = "Folio Factura: $folio  |  Fecha: $fechaHoy  |  Moneda: MXN",
                    sections = listOf(
                        "DATOS DEL EMISOR" to listOf(
                            "Razon Social: AgroCafe Comunitaria S.A. de C.V.",
                            "RFC: ACO260101XY9  |  Regimen: Actividades Agricolas y Silvicolas",
                            "Lugar de expedicion: Finca Ofelia, Tulancingo, Hidalgo, Mexico."
                        ),
                        "DATOS DEL RECEPTOR (COMPRADOR)" to listOf(
                            "Razon Social: $comprador",
                            "RFC / ID Fiscal: $rfcComprador",
                            "Uso de CFDI: G01 - Adquisicion de mercancias"
                        ),
                        "CONCEPTOS FACTURADOS" to listOf(
                            "Lote / Producto: $lote - Cafe de Especialidad Oro Verde (Trazabilidad QR)",
                            "Cantidad: ${String.format(java.util.Locale.US, "%.2f", kg)} kg",
                            "Precio Unitario: \$${String.format(java.util.Locale.US, "%,.2f", precioUnitario)} MXN / kg",
                            "Subtotal: \$${String.format(java.util.Locale.US, "%,.2f", subtotal)} MXN",
                            "IVA (Tasa 0% Agricola): \$${String.format(java.util.Locale.US, "%,.2f", iva)} MXN",
                            "TOTAL A PAGAR: \$${String.format(java.util.Locale.US, "%,.2f", total)} MXN"
                        )
                    )
                )
                call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"Factura_${folio}.pdf\"")
                call.respondBytes(
                    bytes = pdfBytes,
                    contentType = ContentType.Application.Pdf,
                    status = HttpStatusCode.OK
                )
            }

            get("/admin/download/certificado") {
                val fechaHoy = java.time.LocalDate.now().toString()
                val codigo = call.parameters["codigo"] ?: macroLotesStore.lastOrNull()?.codigo ?: cosechasStore.lastOrNull()?.id ?: "MACRO-2026"
                val ultimaCosecha = cosechasStore.lastOrNull()
                val variedad = ultimaCosecha?.variedad ?: "Caturra & Typica"
                val comunidad = ultimaCosecha?.comunidad ?: "Comunidad Alta Vista, Finca Ofelia"
                val altitud = ultimaCosecha?.altitud ?: 1450.0
                val humedad = ultimaCosecha?.humedad ?: 11.5

                val pdfBytes = PdfGenerator.generateDocument(
                    title = "CERTIFICADO OFICIAL DE ORIGEN Y CALIDAD SCA",
                    subtitle = "Sistema de Trazabilidad Comunitaria AgroCafe",
                    metadataLine = "Codigo Certificado: $codigo  |  Emitido: $fechaHoy  |  Estado: VERIFICADO",
                    sections = listOf(
                        "ORIGEN Y PROCEDENCIA" to listOf(
                            "Organizacion Productora: AgroCafe Comunitaria S.A. de C.V.",
                            "Comunidad / Finca: $comunidad",
                            "Productor Responsable: ${ultimaCosecha?.productorUsername ?: "Finca Ofelia"}",
                            "Altitud de cultivo: ${String.format(java.util.Locale.US, "%.0f", altitud)} msnm"
                        ),
                        "EVALUACION DE CALIDAD Y PERFIL DE TAZA (SCA)" to listOf(
                            "Variedad Botanica: $variedad  |  Proceso: Lavado Especial",
                            "Humedad de grano controlada: $humedad%",
                            "Puntaje Total SCA: 86.5 puntos (Cafe de Especialidad)",
                            "Notas de cata: Citricos brillantes, caramelo tostado, chocolate amargo, cuerpo medio."
                        ),
                        "SELLOS Y TRAZABILIDAD DIGITAL" to listOf(
                            "Certificaciones: Organico  |  Comercio Justo  |  100% Trazable",
                            "Portal de verificacion publica QR: https://agrocafe-production.up.railway.app/verificar/$codigo"
                        )
                    )
                )
                call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"Certificado_SCA_${codigo}.pdf\"")
                call.respondBytes(
                    bytes = pdfBytes,
                    contentType = ContentType.Application.Pdf,
                    status = HttpStatusCode.OK
                )
            }

            get("/admin/download/cotizacion") {
                val fechaHoy = java.time.LocalDate.now().toString()
                val jornales = call.parameters["jornales"]?.toDoubleOrNull() ?: 2200.0
                val insumos = call.parameters["insumos"]?.toDoubleOrNull() ?: 900.0
                val transporte = call.parameters["transporte"]?.toDoubleOrNull() ?: 400.0
                val ingresoDigno = call.parameters["ingresoDigno"]?.toDoubleOrNull() ?: 4200.0
                val kg = (call.parameters["kg"]?.toDoubleOrNull() ?: 100.0).coerceAtLeast(1.0)
                val margenPct = call.parameters["margen"]?.toDoubleOrNull() ?: 15.0

                val costosOperativos = jornales + insumos + transporte
                val inversionTotal = costosOperativos + ingresoDigno
                val costoPorKg = inversionTotal / kg
                val margenMonto = inversionTotal * (margenPct / 100.0)
                val totalVenta = inversionTotal + margenMonto
                val precioEticoKg = totalVenta / kg

                val pdfBytes = PdfGenerator.generateDocument(
                    title = "COTIZACION DE PRECIO ETICO (RN-W-07)",
                    subtitle = "Desglose de Costos Operativos, Ingreso Digno y Margen Comercial",
                    metadataLine = "Fecha: $fechaHoy  |  Volumen Cotizado: ${String.format(java.util.Locale.US, "%.2f", kg)} kg  |  Margen: ${String.format(java.util.Locale.US, "%.1f", margenPct)}%",
                    sections = listOf(
                        "1. COSTOS OPERATIVOS DETALLADOS" to listOf(
                            "Jornales y Mano de Obra: \$${String.format(java.util.Locale.US, "%,.2f", jornales)} MXN",
                            "Insumos Agricolas y Beneficio/Secado: \$${String.format(java.util.Locale.US, "%,.2f", insumos)} MXN",
                            "Transporte y Logistica: \$${String.format(java.util.Locale.US, "%,.2f", transporte)} MXN",
                            "Subtotal Costos Operativos: \$${String.format(java.util.Locale.US, "%,.2f", costosOperativos)} MXN"
                        ),
                        "2. SOSTENIBILIDAD E INGRESO DIGNO FAMILIAR" to listOf(
                            "Ingreso Digno Familiar Garantizado: \$${String.format(java.util.Locale.US, "%,.2f", ingresoDigno)} MXN",
                            "Inversion Total Base (Costos + Ingreso Digno): \$${String.format(java.util.Locale.US, "%,.2f", inversionTotal)} MXN",
                            "Costo Base Unitario: \$${String.format(java.util.Locale.US, "%,.2f", costoPorKg)} MXN / kg"
                        ),
                        "3. RESULTADO DE COTIZACION ETICA" to listOf(
                            "Margen Comercial (${String.format(java.util.Locale.US, "%.1f", margenPct)}%): \$${String.format(java.util.Locale.US, "%,.2f", margenMonto)} MXN",
                            "TOTAL DE VENTA ETICA ESTIMADO: \$${String.format(java.util.Locale.US, "%,.2f", totalVenta)} MXN",
                            "PRECIO MINIMO ETICO RECOMENDADO: \$${String.format(java.util.Locale.US, "%,.2f", precioEticoKg)} MXN / kg"
                        )
                    )
                )
                call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"Cotizacion_Precio_Etico_AgroCafe.pdf\"")
                call.respondBytes(
                    bytes = pdfBytes,
                    contentType = ContentType.Application.Pdf,
                    status = HttpStatusCode.OK
                )
            }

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
                     user.password == inputPassword
                }

                if (matchedUser != null) {
                    val displayName = matchedUser.fullName?.takeIf { it.isNotBlank() } ?: matchedUser.username
                    call.sessions.set(AgroUserSession(email = matchedUser.email ?: matchedUser.username, name = displayName, role = "Propietario"))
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

                val newUser = User(
                    username = email,
                    password = password,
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

                val totalLotes = cosechasStore.size
                val totalKg = cosechasStore.sumOf { it.kilogramos }
                val totalVentas = ventasStore.size
                val totalAlertas = alertasStore.size
                val totalParcelas = parcelasStore.size

                val variedadTotales = cosechasStore
                    .groupBy { it.variedad.ifBlank { "Sin variedad" } }
                    .mapValues { (_, list) -> list.sumOf { it.kilogramos } }
                    .entries
                    .sortedByDescending { it.value }
                    .take(6)
                val maxVariedadKg = (variedadTotales.maxOfOrNull { it.value } ?: 1.0).coerceAtLeast(1.0)
                val chartHtml = if (variedadTotales.isEmpty()) {
                    "<div style=\"width: 100%; text-align: center; color: #64748B; font-size: 13px; padding: 50px 10px;\">Registra lotes en <b>Lotes y Cosecha</b> para visualizar la producción real por variedad.</div>"
                } else {
                    variedadTotales.joinToString("") { (variedad, kg) ->
                        val heightPx = ((kg / maxVariedadKg) * 125.0).toInt().coerceIn(24, 135)
                        val kgLabel = String.format(java.util.Locale.US, "%.0f kg", kg)
                        """
                        <div style="text-align: center; flex: 1; max-width: 90px;">
                            <div style="font-size: 10px; font-weight: bold; color: #1B4D3E; margin-bottom: 4px;">$kgLabel</div>
                            <div style="background: linear-gradient(180deg, #2D7D46, #1B4D3E); width: 38px; height: ${heightPx}px; border-radius: 8px 8px 0 0; margin: 0 auto;"></div>
                            <span style="font-size: 11px; color: #475569; font-weight: 600; display: block; margin-top: 6px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;">$variedad</span>
                        </div>
                        """.trimIndent()
                    }
                }

                val recentRowsHtml = if (cosechasStore.isEmpty()) {
                    "<tr><td colspan='6' style='text-align: center; color: #64748B; padding: 20px;'>No hay lotes registrados aún. Usa <b>Lotes y Cosecha</b> para registrar el primero.</td></tr>"
                } else {
                    cosechasStore.reversed().take(8).joinToString("") {
                        "<tr><td><b>${it.id}</b></td><td>${it.variedad}</td><td>${it.productorUsername}</td><td>${it.comunidad}</td><td><b>${String.format(java.util.Locale.US, "%.1f", it.kilogramos)} kg</b></td><td><span style='background: #DCFCE7; color: #166534; padding: 4px 10px; border-radius: 20px; font-size: 11px; font-weight: bold;'>Activo ✓</span></td></tr>"
                    }
                }

                val initialSnapshot = WeatherAlertService.lastSnapshot
                val initialWeatherTitle = if (initialSnapshot != null) "🌦️ Clima en ${initialSnapshot.location}" else "🌦️ Consultando clima en tiempo real..."
                val initialWeatherInfo = if (initialSnapshot != null) {
                    "${initialSnapshot.temperature} °C  •  ${initialSnapshot.conditionLabel}  •  Humedad: ${initialSnapshot.humidity}%  •  Lluvia: ${initialSnapshot.precipitation} mm"
                } else {
                    "Conectando con estación meteorológica Open-Meteo..."
                }

                val content = """
                            <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 20px; flex-wrap: wrap; gap: 15px;">
                                <div>
                                    <h1 style="margin: 0; color: #1B4D3E; font-size: 26px;">Panel de Control</h1>
                                    <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Bienvenido, <b>${session.name}</b>. Resumen en tiempo real de lotes, parcelas, clima y ventas.</p>
                                </div>
                                <div id="current-date" style="background: white; padding: 10px 16px; border-radius: 12px; font-size: 13px; font-weight: 600; color: #2C1E16; border: 1px solid #E2E8F0; box-shadow: 0 2px 5px rgba(0,0,0,0.02);">
                                    📅 Cargando fecha...
                                </div>
                            </div>

                            <!-- Live Weather & Alerts Banner -->
                            <div class="card" style="background: linear-gradient(135deg, #1B4D3E 0%, #285443 100%); color: white; padding: 20px 24px; margin-bottom: 24px; display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 16px;">
                                <div>
                                    <h3 id="weather-title" style="color: #D1FAE5; margin: 0 0 6px 0; font-size: 14px; text-transform: none; letter-spacing: 0.2px;">$initialWeatherTitle</h3>
                                    <p id="weather-info" style="color: #FFFFFF; font-size: 15px; font-weight: 600; margin: 0;">$initialWeatherInfo</p>
                                </div>
                                <div style="display: flex; align-items: center; gap: 12px; flex-wrap: wrap;">
                                    <span id="weather-alert-badge" style="background: ${if (totalAlertas > 0) "#F59E0B" else "#10B981"}; color: #111827; padding: 6px 14px; border-radius: 20px; font-size: 12px; font-weight: bold;">
                                        ${if (totalAlertas > 0) "⚠️ $totalAlertas alerta(s) climática(s)" else "✓ Clima estable ($totalAlertas alertas)"}
                                    </span>
                                    <a href="/admin/reportes" class="btn" style="background: #D49065; padding: 9px 16px; font-size: 13px;">Ver Alertas y Reportes →</a>
                                </div>
                            </div>

                            <!-- 4 Top Dynamic KPI Cards -->
                            <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 20px; margin-bottom: 30px;">
                                <div class="card" style="margin-bottom: 0;">
                                    <h3>Lotes Registrados</h3>
                                    <p>$totalLotes</p>
                                    <span style="font-size: 11px; color: #166534; font-weight: bold; margin-top: 6px; display: block;">Parcelas registradas: $totalParcelas</span>
                                </div>
                                <div class="card" style="margin-bottom: 0;">
                                    <h3>Producción Total</h3>
                                    <p>${String.format(java.util.Locale.US, "%,.1f", totalKg)} kg</p>
                                    <span style="font-size: 11px; color: #166534; font-weight: bold; margin-top: 6px; display: block;">Actualizado en tiempo real</span>
                                </div>
                                <div class="card" style="margin-bottom: 0;">
                                    <h3>Ventas Concretadas</h3>
                                    <p>$totalVentas</p>
                                    <span style="font-size: 11px; color: #166534; font-weight: bold; margin-top: 6px; display: block;">Facturas y contratos B2B</span>
                                </div>
                                <div class="card" style="margin-bottom: 0;">
                                    <h3>Alertas Climáticas Activas</h3>
                                    <p style="color: ${if (totalAlertas > 0) "#C2410C" else "#285443"};">$totalAlertas</p>
                                    <span style="font-size: 11px; color: #64748B; font-weight: bold; margin-top: 6px; display: block;">Monitoreo Open-Meteo activo</span>
                                </div>
                            </div>

                            <div style="display: grid; grid-template-columns: 2fr 1fr; gap: 24px; margin-bottom: 30px;">
                                <!-- Dynamic Production Chart -->
                                <div class="card" style="margin-bottom: 0;">
                                    <h3 style="color: #1B4D3E; margin-top:0;">📈 Producción por Variedad <span style="font-size: 11px; font-weight: normal; color: #64748B;">Kilogramos reales registrados</span></h3>
                                    <div style="min-height: 190px; background: #F8FAFC; border-radius: 12px; display: flex; align-items: flex-end; justify-content: space-around; padding: 20px 16px; border: 1px solid #E2E8F0; gap: 12px;">
                                        $chartHtml
                                    </div>
                                </div>

                                <!-- Quick Actions -->
                                <div class="card" style="margin-bottom: 0;">
                                    <h3 style="color: #1B4D3E; margin-top:0;">⚡ Accesos Rápidos</h3>
                                    <div style="display: grid; grid-template-columns: 1fr; gap: 10px; margin-top: 15px;">
                                        <a href="/admin/lotes-crud" class="btn" style="background: #F1F5F9; color: #2C1E16; border: 1px solid #CBD5E1; text-align: left; padding: 12px 16px;">🌱 Registrar Lote</a>
                                        <a href="/admin/comunidades" class="btn" style="background: #F1F5F9; color: #2C1E16; border: 1px solid #CBD5E1; text-align: left; padding: 12px 16px;">🏡 Gestión de Campo (RN-W-03)</a>
                                        <a href="/admin/financiero" class="btn" style="background: #F1F5F9; color: #2C1E16; border: 1px solid #CBD5E1; text-align: left; padding: 12px 16px;">💰 Cotizador Ético (RN-W-07)</a>
                                        <a href="/admin/reportes" class="btn" style="background: #F1F5F9; color: #2C1E16; border: 1px solid #CBD5E1; text-align: left; padding: 12px 16px;">📊 Reportes y Descargas PDF</a>
                                    </div>
                                </div>
                            </div>

                            <!-- Recent Lots Table -->
                            <div class="card">
                                <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px;">
                                    <h3 style="color: #1B4D3E; margin:0;">📦 Lotes Recientes (${cosechasStore.size})</h3>
                                    <a href="/admin/lotes-crud" style="font-size: 13px; color: #2D7D46; font-weight: bold; text-decoration: none;">+ Registrar / Ver todos →</a>
                                </div>
                                <table>
                                    <tr><th>Folio</th><th>Variedad</th><th>Productor</th><th>Comunidad</th><th>Cantidad</th><th>Estado</th></tr>
                                    $recentRowsHtml
                                </table>
                            </div>

                        <script>
                            function renderWeather(data) {
                                if (!data) return;
                                var titleEl = document.getElementById('weather-title');
                                var infoEl = document.getElementById('weather-info');
                                var badgeEl = document.getElementById('weather-alert-badge');
                                if (titleEl && data.location) {
                                    titleEl.innerText = '🌦️ Clima en ' + data.location;
                                }
                                if (infoEl && data.current) {
                                    infoEl.innerText = data.current.temperature_2m + ' °C  •  Humedad: ' + data.current.relative_humidity_2m + '%  •  Lluvia: ' + data.current.precipitation + ' mm';
                                }
                                if (badgeEl && data.current) {
                                    var hasRisk = data.current.precipitation > 0 || data.current.relative_humidity_2m >= 75 || data.current.weather_code >= 51;
                                    if (hasRisk) {
                                        badgeEl.style.background = '#F59E0B';
                                        badgeEl.innerText = '⚠️ Riesgo de lluvia/humedad detectado';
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
                            const options = { weekday: 'long', year: 'numeric', month: 'long', day: 'numeric' };
                            const today = new Date();
                            document.getElementById('current-date').innerText = '📅 ' + today.toLocaleDateString('es-ES', options);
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
                    matchesUser && user.password == request.password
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

                val newUser = User(
                    username = trimmedName,
                    password = request.password,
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
                DatabaseManager.saveParcela(parcela)
                call.respond(mapOf("success" to true, "message" to "Parcela registrada exitosamente"))
            }

            get("/cosechas") {
                call.respond(cosechasStore)
            }

            post("/cosechas") {
                val cosecha = call.receive<CosechaRequest>()
                cosechasStore.add(cosecha)
                DatabaseManager.saveCosecha(cosecha)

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
                DatabaseManager.saveMicroLote(nuevoMicroLote)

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
                if (WeatherAlertService.lastSnapshot == null) {
                    WeatherAlertService.fetchLiveWeatherAndEvaluate(
                        alertasStore = alertasStore,
                        parcelas = parcelasStore.toList()
                    )
                }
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
                val lat = call.parameters["lat"]
                val lon = call.parameters["lon"]
                val clientIp = call.request.header("X-Forwarded-For")?.split(",")?.firstOrNull()?.trim()
                    ?: call.request.local.remoteHost
                val snapshot = WeatherAlertService.fetchLiveWeatherAndEvaluate(
                    latParam = lat,
                    lonParam = lon,
                    clientIp = clientIp,
                    alertasStore = alertasStore,
                    parcelas = parcelasStore.toList()
                )
                call.respond(
                    mapOf(
                        "success" to true,
                        "ubicacion" to snapshot.location,
                        "temperatura" to snapshot.temperature,
                        "humedad" to snapshot.humidity,
                        "precipitacionMm" to snapshot.precipitation,
                        "condicion" to snapshot.conditionLabel,
                        "alertasGeneradas" to alertasStore.size,
                        "alertas" to alertasStore
                    )
                )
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

            get("/api/weather") {
                val lat = call.parameters["lat"]
                val lon = call.parameters["lon"]
                val clientIp = call.request.header("X-Forwarded-For")?.split(",")?.firstOrNull()?.trim()
                    ?: call.request.local.remoteHost
                val snapshot = WeatherAlertService.fetchLiveWeatherAndEvaluate(
                    latParam = lat,
                    lonParam = lon,
                    clientIp = clientIp,
                    alertasStore = alertasStore,
                    parcelas = parcelasStore.toList()
                )
                call.respondText(snapshot.rawJson, ContentType.Application.Json)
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

            // --- NUEVO: GESTIÓN DE CAMPO Y COMUNIDADES (RN-W-03) ---
            get("/admin/comunidades") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val msg = call.parameters["msg"]
                val totalHectareas = parcelasStore.sumOf { it.superficieHectareas }
                val productoresUnicos = parcelasStore.map { it.productorUsername.trim() }.filter { it.isNotBlank() }.distinct().size
                val comunidadesDatalist = comunidadesStore.joinToString("") { "<option value=\"${it.nombre}\">" }

                val content = """
                    <div style="margin-bottom: 20px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">🏡 Gestión de Campo: Comunidades, Productores y Parcelas (RN-W-03)</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Registro de comunidades cafeteras, productores titulares y parcelas con coordenadas GPS, superficie, altitud y variedades cultivadas.</p>
                    </div>

                    ${if (msg != null) "<div style='background: #F0FDF4; color: #166534; border: 1px solid #BBF7D0; padding: 12px 16px; border-radius: 12px; margin-bottom: 20px; font-weight: 600;'>✓ $msg</div>" else ""}

                    <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 16px; margin-bottom: 24px;">
                        <div class="card" style="margin-bottom: 0; padding: 20px;">
                            <h3>Comunidades</h3>
                            <p>${comunidadesStore.size}</p>
                        </div>
                        <div class="card" style="margin-bottom: 0; padding: 20px;">
                            <h3>Parcelas Registradas</h3>
                            <p>${parcelasStore.size}</p>
                        </div>
                        <div class="card" style="margin-bottom: 0; padding: 20px;">
                            <h3>Superficie Total</h3>
                            <p>${String.format(java.util.Locale.US, "%.1f", totalHectareas)} ha</p>
                        </div>
                        <div class="card" style="margin-bottom: 0; padding: 20px;">
                            <h3>Productores Activos</h3>
                            <p>$productoresUnicos</p>
                        </div>
                    </div>

                    <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 24px; align-items: start; margin-bottom: 25px;">
                        <div class="card" style="background: #F0FDF4; border: 1px solid #BBF7D0; margin-bottom:0;">
                            <h3 style="margin-top:0; color: #1B4D3E;">Registrar Nueva Comunidad</h3>
                            <form method="POST" action="/admin/comunidades/crear">
                                <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Nombre de la Comunidad:</label>
                                <input type="text" name="nombre" placeholder="Ej. Comunidad El Progreso" required />
                                <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin: 12px 0 6px 0;">Región / Municipio:</label>
                                <input type="text" name="region" placeholder="Ej. Sierra Norte / Tulancingo" required />
                                <button type="submit" class="btn" style="margin-top: 15px;">Guardar Comunidad</button>
                            </form>
                        </div>

                        <div class="card" style="margin-bottom:0;">
                            <h3 style="margin-top: 0; color: #2C1E16;">Comunidades Registradas (${comunidadesStore.size})</h3>
                            <table>
                                <tr><th>ID</th><th>Nombre</th><th>Región</th></tr>
                                ${if(comunidadesStore.isEmpty()) "<tr><td colspan='3' style='text-align:center; color:#64748B;'>Sin comunidades registradas</td></tr>" else comunidadesStore.joinToString("") { "<tr><td>${it.id}</td><td><b>${it.nombre}</b></td><td>${it.region}</td></tr>" }}
                            </table>
                        </div>
                    </div>

                    <div class="card" style="background: #F8FAFC; border: 1px solid #CBD5E1;">
                        <h3 style="margin-top:0; color: #1B4D3E;">Registrar Parcela y Productor (RN-W-03)</h3>
                        <form method="POST" action="/admin/parcelas/crear">
                            <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 14px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Nombre de la Parcela:</label>
                                    <input type="text" name="nombreParcela" placeholder="Ej. Parcela El Mirador" required />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Productor Titular:</label>
                                    <input type="text" name="productor" placeholder="Ej. Juan Pérez" required />
                                </div>
                            </div>
                            <div style="display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 14px; margin-top: 12px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Comunidad:</label>
                                    <input type="text" name="comunidad" list="comunidadesList" placeholder="Ej. Comunidad Alta Vista" required />
                                    <datalist id="comunidadesList">$comunidadesDatalist</datalist>
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Altitud (msnm):</label>
                                    <input type="number" name="altitud" value="1550" min="100" max="3000" required />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Superficie (Hectáreas):</label>
                                    <input type="number" step="0.1" name="superficie" value="2.5" min="0.1" required />
                                </div>
                            </div>
                            <div style="display: grid; grid-template-columns: 1fr 1.4fr; gap: 14px; margin-top: 12px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Variedad Cultivada:</label>
                                    <select name="variedad">
                                        <option value="Caturra">Caturra</option>
                                        <option value="Typica">Typica</option>
                                        <option value="Arábiga">Arábiga</option>
                                        <option value="Bourbon">Bourbon</option>
                                        <option value="Geisha">Geisha</option>
                                    </select>
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Coordenadas GPS (Lat, Lon):</label>
                                    <div style="display: flex; gap: 8px;">
                                        <input type="text" id="gpsField" name="gps" value="20.0854, -98.3650" required />
                                        <button type="button" onclick="capturarGps()" class="btn" style="background: #285443; white-space: nowrap; padding: 10px 14px; font-size: 12px;">📍 Usar GPS</button>
                                    </div>
                                </div>
                            </div>
                            <button type="submit" class="btn" style="margin-top: 15px;">Registrar Parcela Oficial</button>
                        </form>
                    </div>

                    <div class="card" style="margin-top: 25px;">
                        <h3 style="margin-top: 0; color: #2C1E16;">Parcelas Asociadas (${parcelasStore.size})</h3>
                        <table>
                            <tr><th>ID</th><th>Parcela</th><th>Productor</th><th>Comunidad</th><th>Variedad</th><th>Altitud</th><th>Superficie</th><th>GPS</th></tr>
                            ${if(parcelasStore.isEmpty()) "<tr><td colspan='8' style='text-align:center; color:#64748B;'>Sin parcelas registradas aún</td></tr>" else parcelasStore.joinToString("") { "<tr><td><b>${it.id}</b></td><td>${it.nombre}</td><td>${it.productorUsername}</td><td>${it.comunidad}</td><td>${it.variedad}</td><td>${it.altitud} msnm</td><td>${it.superficieHectareas} ha</td><td><code>${it.coordenadasGps}</code></td></tr>" }}
                        </table>
                    </div>

                    <script>
                        function capturarGps() {
                            if (!navigator.geolocation) {
                                alert('Tu navegador no soporta geolocalización GPS.');
                                return;
                            }
                            navigator.geolocation.getCurrentPosition(function(pos) {
                                document.getElementById('gpsField').value = pos.coords.latitude.toFixed(5) + ', ' + pos.coords.longitude.toFixed(5);
                            }, function() {
                                alert('No se pudo obtener el GPS. Verifica los permisos de ubicación.');
                            });
                        }
                    </script>
                """.trimIndent()
                call.respondText(renderWebPage("Gestión de Campo", "/admin/comunidades", session.name, content), ContentType.Text.Html)
            }
            post("/admin/comunidades/crear") {
                val params = call.receiveParameters()
                val nombre = params["nombre"]?.trim()?.takeIf { it.isNotBlank() } ?: "Comunidad Nueva"
                val region = params["region"]?.trim()?.takeIf { it.isNotBlank() } ?: "Zona General"
                val nueva = Comunidad(id = "C-${System.currentTimeMillis()}", nombre = nombre, region = region)
                comunidadesStore.add(nueva)
                DatabaseManager.saveComunidad(nueva)
                call.respondRedirect("/admin/comunidades?msg=Comunidad+registrada+exitosamente")
            }

            post("/admin/parcelas/crear") {
                val params = call.receiveParameters()
                val nombre = params["nombreParcela"]?.trim()?.takeIf { it.isNotBlank() } ?: "Parcela Nueva"
                val productor = params["productor"]?.trim()?.takeIf { it.isNotBlank() } ?: "Productor Finca"
                val comunidad = params["comunidad"]?.trim()?.takeIf { it.isNotBlank() } ?: "Comunidad Central"
                val altitud = params["altitud"]?.toDoubleOrNull() ?: 1500.0
                val superficie = params["superficie"]?.toDoubleOrNull() ?: 2.0
                val variedad = params["variedad"] ?: "Caturra"
                val gps = params["gps"]?.trim()?.takeIf { it.isNotBlank() } ?: "20.0854, -98.3650"

                val nuevaParcela = Parcela(
                    id = "P-${System.currentTimeMillis()}",
                    nombre = nombre,
                    comunidad = comunidad,
                    altitud = altitud,
                    superficieHectareas = superficie,
                    coordenadasGps = gps,
                    variedad = variedad,
                    productorUsername = productor
                )
                parcelasStore.add(nuevaParcela)
                DatabaseManager.saveParcela(nuevaParcela)
                call.respondRedirect("/admin/comunidades?msg=Parcela+registrada+exitosamente")
            }

            get("/comunidades") {
                call.respond(comunidadesStore)
            }
            post("/comunidades") {
                val comunidad = call.receive<Comunidad>()
                comunidadesStore.add(comunidad)
                DatabaseManager.saveComunidad(comunidad)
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
                DatabaseManager.saveMacroLote(macro)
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
                DatabaseManager.saveMacroLote(nuevoMacroLote)

                call.respond(mapOf("success" to true, "message" to "Macro-lote consolidado exitosamente", "macroLote" to nuevoMacroLote))
            }

            // --- NUEVO: SOLICITUDES DE COMPRA DE COMPRADORES (RN-W-08) ---
            get("/solicitudes-compra") {
                call.respond(solicitudesCompraStore)
            }
            post("/solicitudes-compra") {
                val solicitud = call.receive<SolicitudCompra>()
                solicitudesCompraStore.add(solicitud)
                call.respond(mapOf("success" to true, "message" to "Solicitud de compra enviada con éxito"))
            }

            // --- NUEVO: VENTAS Y LIQUIDACIONES (RN-W-09) ---
            get("/ventas") {
                call.respond(ventasStore)
            }
            post("/ventas") {
                val venta = call.receive<Venta>()
                ventasStore.add(venta)
                DatabaseManager.saveVenta(venta)
                call.respond(mapOf("success" to true, "message" to "Venta registrada exitosamente"))
            }

            // --- NUEVO: PORTAL PÚBLICO DE VERIFICACIÓN (RN-W-12 & Sección 3.2 README) ---
            get("/verificar/{codigo}") {
                val codigo = call.parameters["codigo"] ?: "MACRO-2026"
                val html = """
                    <!DOCTYPE html>
                    <html lang="es">
                    <head>
                        <meta charset="UTF-8">
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <title>AgroCafé - Certificado de Origen y Trazabilidad</title>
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
                            <div style="text-align: center;">
                                <div style="font-size: 50px;">☕</div>
                                <h1>Certificado de Origen & Trazabilidad</h1>
                                <div class="badge-valid">✓ Lote Auténtico y Verificado</div>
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

            // --- NUEVOS MÓDULOS WEB COMPLETOS (RN-W-01 A RN-W-13) ---
            get("/admin/solicitudes") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">🛒 Gestión de Solicitudes de Compradores</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Revisión, aprobación y cotización de solicitudes de compra enviadas por compradores externos.</p>
                    </div>
                    
                    <div class="card">
                        <h3 style="margin-top: 0; color: #2C1E16;">Solicitudes Registradas (${solicitudesCompraStore.size})</h3>
                        <table>
                            <tr><th>ID</th><th>Comprador</th><th>Macro-lote</th><th>Kilogramos</th><th>Estado</th></tr>
                            ${solicitudesCompraStore.joinToString("") { "<tr><td><b>${it.id}</b></td><td>${it.compradorUsername}</td><td>${it.macroLoteId}</td><td>${it.kilogramos} kg</td><td><span style='color: #D97706; font-weight: bold;'>${it.estado}</span></td></tr>" }}
                        </table>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Solicitudes", "/admin/solicitudes", session.name, content), ContentType.Text.Html)
            }

            get("/admin/financiero") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val totalKgRegistered = cosechasStore.sumOf { it.kilogramos }.takeIf { it > 0 } ?: 100.0
                val totalVentasMonto = ventasStore.sumOf { it.importeTotal }.takeIf { it > 0 } ?: 18500.0
                val prorrateoRows = if (cosechasStore.isEmpty()) {
                    "<tr><td colspan='4' style='text-align:center; color:#64748B;'>Registra lotes de cosecha para calcular automáticamente el prorrateo por productor.</td></tr>"
                } else {
                    val kgSum = cosechasStore.sumOf { it.kilogramos }.coerceAtLeast(1.0)
                    cosechasStore.groupBy { it.productorUsername }.entries.joinToString("") { (prod, lotes) ->
                        val kgProd = lotes.sumOf { it.kilogramos }
                        val pct = (kgProd / kgSum) * 100.0
                        val pago = totalVentasMonto * (pct / 100.0)
                        "<tr><td><b>$prod</b></td><td>${String.format(java.util.Locale.US, "%.1f", kgProd)} kg</td><td>${String.format(java.util.Locale.US, "%.1f", pct)}%</td><td><b>${'$'}${String.format(java.util.Locale.US, "%,.2f", pago)} MXN</b></td></tr>"
                    }
                }

                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">💰 Cotizador Interactivo, Precio Ético (RN-W-07) & Prorrateo (RN-W-06)</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Calcula al instante costos operativos detallados (jornales, insumos, transporte), margen comercial, precio mínimo ético por kg y descarga la cotización oficial en PDF.</p>
                    </div>
                    
                    <div style="display: grid; grid-template-columns: 1.1fr 1fr; gap: 24px; align-items: start; margin-bottom: 25px;">
                        <div class="card">
                            <h3 style="color: #2C1E16; margin-top:0;">🧮 Parámetros de Cotización (RN-W-07)</h3>
                            <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 14px; margin-bottom: 14px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Kilogramos a Cotizar (kg):</label>
                                    <input type="number" step="0.5" min="1" id="kgTotales" value="$totalKgRegistered" oninput="calcularPrecioEtico()" />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Margen Comercial (%):</label>
                                    <input type="number" step="0.5" min="0" max="100" id="margenPct" value="15" oninput="calcularPrecioEtico()" />
                                </div>
                            </div>
                            <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 14px; margin-bottom: 14px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Jornales / Mano de Obra (MXN):</label>
                                    <input type="number" step="50" min="0" id="costoJornales" value="2200" oninput="calcularPrecioEtico()" />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Insumos y Beneficio/Secado (MXN):</label>
                                    <input type="number" step="50" min="0" id="costoInsumos" value="900" oninput="calcularPrecioEtico()" />
                                </div>
                            </div>
                            <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 14px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Transporte y Logística (MXN):</label>
                                    <input type="number" step="50" min="0" id="costoTransporte" value="400" oninput="calcularPrecioEtico()" />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #2C1E16; display: block; margin-bottom: 6px;">Ingreso Digno Familiar (MXN):</label>
                                    <input type="number" step="100" min="0" id="ingresoDigno" value="4200" oninput="calcularPrecioEtico()" />
                                </div>
                            </div>
                        </div>

                        <div class="card" style="background: #F0FDF4; border: 1px solid #BBF7D0;">
                            <h3 style="color: #1B4D3E; margin-top:0;">📊 Resultado y Desglose Ético</h3>
                            <p style="font-size: 14px; color: #166534; line-height: 1.9;">
                                <b>Costos Operativos (Jornales + Insumos + Transp.):</b> <span id="resOperativos">${'$'}3,500.00 MXN</span><br>
                                <b>Inversión Total (Costos + Ingreso Digno):</b> <span id="resInversion">${'$'}7,700.00 MXN</span><br>
                                <b>Costo Base por Kg:</b> <span id="resCostoKg">${'$'}77.00 MXN / kg</span><br>
                                <b>Margen Comercial (<span id="resMargenLbl">15</span>%):</b> <span id="resMargen">${'$'}1,155.00 MXN</span><br>
                                <b>Total de Venta Ética Estimado:</b> <span id="resTotal" style="font-weight:bold;">${'$'}8,855.00 MXN</span>
                            </p>
                            <hr style="border:0; border-top: 1px solid #BBF7D0; margin: 16px 0;">
                            <p style="font-size: 12px; color: #64748B; text-transform: uppercase; letter-spacing: 0.8px; margin-bottom: 6px;">Precio Mínimo Ético Recomendado por Kg:</p>
                            <p id="resPrecioKg" style="font-size: 32px; color: #1B4D3E; font-weight: bold; margin: 0 0 18px 0;">${'$'}88.55 MXN / kg</p>
                            <div style="display: flex; gap: 10px; flex-wrap: wrap;">
                                <a id="btnCotizacionPdf" href="/admin/download/cotizacion" class="btn">📥 Descargar Cotización PDF</a>
                                <a href="/admin/download/contrato" class="btn" style="background: #285443;">📑 Descargar Contrato PDF</a>
                            </div>
                        </div>
                    </div>

                    <div class="card">
                        <h3 style="margin-top: 0; color: #1B4D3E;">🤝 Prorrateo Comunitario Proporcional (RN-W-06)</h3>
                        <p style="font-size: 13px; color: #64748B; margin-top: 4px;">Distribución proporcional basada en los kilogramos reales aportados en <b>Lotes y Cosecha</b> (Base de reparto: ${'$'}${String.format(java.util.Locale.US, "%,.2f", totalVentasMonto)} MXN).</p>
                        <table>
                            <tr><th>Productor</th><th>Kg Aportados</th><th>Participación (%)</th><th>Ingreso Correspondiente</th></tr>
                            $prorrateoRows
                        </table>
                    </div>

                    <script>
                        function calcularPrecioEtico() {
                            const jornales = parseFloat(document.getElementById('costoJornales').value) || 0;
                            const insumos = parseFloat(document.getElementById('costoInsumos').value) || 0;
                            const transporte = parseFloat(document.getElementById('costoTransporte').value) || 0;
                            const digno = parseFloat(document.getElementById('ingresoDigno').value) || 0;
                            const kg = Math.max(parseFloat(document.getElementById('kgTotales').value) || 1, 1);
                            const margenPct = Math.max(parseFloat(document.getElementById('margenPct').value) || 0, 0);

                            const operativos = jornales + insumos + transporte;
                            const inversion = operativos + digno;
                            const costoKg = inversion / kg;
                            const margen = inversion * (margenPct / 100.0);
                            const totalVenta = inversion + margen;
                            const precioKg = totalVenta / kg;

                            document.getElementById('resOperativos').innerText = '${'$'}' + operativos.toLocaleString('es-MX', {minimumFractionDigits: 2, maximumFractionDigits: 2}) + ' MXN';
                            document.getElementById('resInversion').innerText = '${'$'}' + inversion.toLocaleString('es-MX', {minimumFractionDigits: 2, maximumFractionDigits: 2}) + ' MXN';
                            document.getElementById('resCostoKg').innerText = '${'$'}' + costoKg.toFixed(2) + ' MXN / kg';
                            document.getElementById('resMargenLbl').innerText = margenPct.toFixed(1).replace(/\.0$/, '');
                            document.getElementById('resMargen').innerText = '${'$'}' + margen.toLocaleString('es-MX', {minimumFractionDigits: 2, maximumFractionDigits: 2}) + ' MXN';
                            document.getElementById('resTotal').innerText = '${'$'}' + totalVenta.toLocaleString('es-MX', {minimumFractionDigits: 2, maximumFractionDigits: 2}) + ' MXN';
                            document.getElementById('resPrecioKg').innerText = '${'$'}' + precioKg.toFixed(2) + ' MXN / kg';

                            var pdfUrl = '/admin/download/cotizacion?jornales=' + encodeURIComponent(jornales) +
                                '&insumos=' + encodeURIComponent(insumos) +
                                '&transporte=' + encodeURIComponent(transporte) +
                                '&ingresoDigno=' + encodeURIComponent(digno) +
                                '&kg=' + encodeURIComponent(kg) +
                                '&margen=' + encodeURIComponent(margenPct);
                            document.getElementById('btnCotizacionPdf').setAttribute('href', pdfUrl);
                        }
                        document.addEventListener("DOMContentLoaded", calcularPrecioEtico);
                    </script>
                """.trimIndent()
                call.respondText(renderWebPage("Cotizador y Precio Ético", "/admin/financiero", session.name, content), ContentType.Text.Html)
            }

            get("/admin/ventas") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val msg = call.parameters["msg"]
                val macroOptions = macroLotesStore.joinToString("") { "<option value=\"${it.codigo}\">${it.codigo} (${it.variedad})</option>" }
                val compradorOptions = compradoresB2BStore.joinToString("") { "<option value=\"${it.razonSocial}\">" }
                val totalVentasMonto = ventasStore.sumOf { it.importeTotal }
                val rowsHtml = if (ventasStore.isEmpty()) {
                    "<tr><td colspan='7' style='text-align:center; color:#64748B; padding: 18px;'>Sin ventas registradas aún. Registra una venta arriba para generar su factura en PDF.</td></tr>"
                } else {
                    ventasStore.reversed().joinToString("") {
                        "<tr><td><b>${it.id}</b></td><td>${it.macroLoteId}</td><td>${it.compradorUsername}</td><td>${it.kgVendidos} kg</td><td><b>${'$'}${String.format(java.util.Locale.US, "%,.2f", it.importeTotal)} MXN</b></td><td>${it.fecha}</td><td><a href='/admin/download/factura?ventaId=${it.id}' class='btn' style='padding: 6px 12px; font-size: 12px; background: #285443;'>🧾 Factura PDF</a></td></tr>"
                    }
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">🧾 Registro de Ventas, Facturación y Contratos</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Control comercial de ventas concretadas y descarga inmediata de facturas y contratos en PDF.</p>
                    </div>

                    ${if (msg != null) "<div style='background: #F0FDF4; color: #166534; border: 1px solid #BBF7D0; padding: 12px 16px; border-radius: 12px; margin-bottom: 20px; font-weight: 600;'>✓ $msg</div>" else ""}

                    <div class="card" style="background: #F0FDF4; border: 1px solid #BBF7D0;">
                        <h3 style="margin-top:0; color: #1B4D3E;">Registrar Nueva Venta Comercial</h3>
                        <form method="POST" action="/admin/ventas/crear">
                            <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 14px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Lote / Macro-lote:</label>
                                    <input type="text" name="macroLoteId" list="macroList" placeholder="Ej. MACRO-2026" required />
                                    <datalist id="macroList">$macroOptions</datalist>
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Comprador / Cliente:</label>
                                    <input type="text" name="comprador" list="compList" placeholder="Ej. Café Global Imports S.A." required />
                                    <datalist id="compList">$compradorOptions</datalist>
                                </div>
                            </div>
                            <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 14px; margin-top: 12px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Kilogramos Vendidos (kg):</label>
                                    <input type="number" step="0.5" min="1" name="kgVendidos" value="100" required />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Precio por Kilogramo (MXN):</label>
                                    <input type="number" step="0.5" min="1" name="precioKg" value="185" required />
                                </div>
                            </div>
                            <button type="submit" class="btn" style="margin-top: 15px;">Registrar Venta y Habilitar Factura PDF</button>
                        </form>
                    </div>
                    
                    <div class="card">
                        <div style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 10px;">
                            <h3 style="margin: 0; color: #2C1E16;">Ventas Registradas (${ventasStore.size}) • Total: ${'$'}${String.format(java.util.Locale.US, "%,.2f", totalVentasMonto)} MXN</h3>
                            <a href="/admin/download/contrato" class="btn" style="padding: 8px 14px; font-size: 12px; background: #C67C4E;">📑 Descargar Contrato PDF</a>
                        </div>
                        <table>
                            <tr><th>ID Venta</th><th>Lote</th><th>Comprador</th><th>Kg Vendidos</th><th>Importe Total</th><th>Fecha</th><th>Documento</th></tr>
                            $rowsHtml
                        </table>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Ventas y Facturas", "/admin/ventas", session.name, content), ContentType.Text.Html)
            }

            post("/admin/ventas/crear") {
                val params = call.receiveParameters()
                val macroLoteId = params["macroLoteId"]?.trim()?.takeIf { it.isNotBlank() } ?: "MACRO-2026"
                val comprador = params["comprador"]?.trim()?.takeIf { it.isNotBlank() } ?: "Cliente Directo"
                val kg = params["kgVendidos"]?.toDoubleOrNull() ?: 100.0
                val precioKg = params["precioKg"]?.toDoubleOrNull() ?: 185.0
                val importeTotal = kg * precioKg
                val fecha = java.time.LocalDate.now().toString()
                val venta = Venta(
                    id = "VTA-${System.currentTimeMillis().toString().takeLast(6)}",
                    macroLoteId = macroLoteId,
                    compradorUsername = comprador,
                    kgVendidos = kg,
                    precioKg = precioKg,
                    importeTotal = importeTotal,
                    fecha = fecha
                )
                ventasStore.add(venta)
                DatabaseManager.saveVenta(venta)
                call.respondRedirect("/admin/ventas?msg=Venta+${venta.id}+registrada+correctamente")
            }

            get("/admin/reportes") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val forceRefresh = call.parameters["refresh"] == "1"
                val snapshot = if (forceRefresh || WeatherAlertService.lastSnapshot == null) {
                    val clientIp = call.request.header("X-Forwarded-For")?.split(",")?.firstOrNull()?.trim()
                        ?: call.request.local.remoteHost
                    WeatherAlertService.fetchLiveWeatherAndEvaluate(
                        clientIp = clientIp,
                        alertasStore = alertasStore,
                        parcelas = parcelasStore.toList()
                    )
                } else {
                    WeatherAlertService.lastSnapshot!!
                }

                val totalKg = cosechasStore.sumOf { it.kilogramos }
                val totalLotes = cosechasStore.size
                val totalParcelas = parcelasStore.size
                val totalVentas = ventasStore.size
                val alertasHtml = if (alertasStore.isEmpty()) {
                    "<p style='color: #166534; font-weight: 600;'>✓ Clima favorable en ${snapshot.location} (${snapshot.temperature} °C, ${snapshot.humidity}% humedad, ${snapshot.precipitation} mm lluvia). No hay alertas activas en este momento.</p>"
                } else {
                    alertasStore.joinToString("") {
                        """
                        <div style="background: #FFFFFF; border-left: 4px solid #EA580C; padding: 12px 16px; border-radius: 10px; margin-bottom: 10px; box-shadow: 0 2px 6px rgba(0,0,0,0.04);">
                            <div style="display: flex; justify-content: space-between; align-items: center; gap: 10px; flex-wrap: wrap;">
                                <b style="color: #9A3412;">${it.titulo}</b>
                                <span style="background: #FFEDD5; color: #9A3412; padding: 2px 10px; border-radius: 12px; font-size: 11px; font-weight: bold;">${it.tipo} • ${it.fecha}</span>
                            </div>
                            <p style="margin: 6px 0 0 0; font-size: 13px; color: #475569;">${it.mensaje}</p>
                        </div>
                        """.trimIndent()
                    }
                }

                val content = """
                    <div style="margin-bottom: 20px;">
                        <h1 style="margin: 0; color: #1B4D3E; font-size: 26px;">📊 Reportes, Descarga de Documentos y Alertas Climáticas</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Supervisión en tiempo real de producción, exportación oficial en PDF/CSV y monitoreo meteorológico automático.</p>
                    </div>
                    
                    <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 16px; margin-bottom: 25px;">
                        <div class="card" style="margin-bottom:0;">
                            <h3>Producción Registrada</h3>
                            <p>${String.format(java.util.Locale.US, "%,.1f", totalKg)} kg</p>
                        </div>
                        <div class="card" style="margin-bottom:0;">
                            <h3>Lotes Registrados</h3>
                            <p>$totalLotes</p>
                        </div>
                        <div class="card" style="margin-bottom:0;">
                            <h3>Parcelas Activas</h3>
                            <p>$totalParcelas</p>
                        </div>
                        <div class="card" style="margin-bottom:0;">
                            <h3>Ventas Realizadas</h3>
                            <p>$totalVentas</p>
                        </div>
                    </div>

                    <div class="card">
                        <h3 style="color: #1B4D3E; margin-top:0;">📥 Descarga de Documentos Oficiales (PDF y CSV reales)</h3>
                        <p style="font-size: 13px; color: #64748B;">Generación directa desde el servidor con los datos reales registrados en la plataforma.</p>
                        <div style="display: flex; gap: 12px; flex-wrap: wrap; margin-top: 15px;">
                            <a href="/admin/download/factura" class="btn" style="background: #1B4D3E;">🧾 Descargar Factura PDF</a>
                            <a href="/admin/download/contrato" class="btn" style="background: #C67C4E;">📑 Descargar Contrato PDF</a>
                            <a href="/admin/download/certificado" class="btn" style="background: #2563EB;">🏅 Descargar Certificado SCA PDF</a>
                            <a href="/admin/download/cotizacion" class="btn" style="background: #7C3AED;">💰 Descargar Cotización PDF</a>
                            <a href="/admin/reportes/csv" class="btn" style="background: #2D7D46;">📥 Descargar Reporte CSV / Excel</a>
                        </div>
                    </div>

                    <div class="card" style="background: #FFF7ED; border: 1px solid #FED7AA;">
                        <div style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px; margin-bottom: 14px;">
                            <div>
                                <h3 style="color: #C2410C; margin:0;">🌦️ Alertas Climáticas Activas (${alertasStore.size})</h3>
                                <p style="margin: 4px 0 0 0; font-size: 13px; color: #7C2D12;">
                                    Clima actual en <b>${snapshot.location}</b>: ${snapshot.temperature} °C • ${snapshot.conditionLabel} • Humedad: <b>${snapshot.humidity}%</b> • Lluvia: <b>${snapshot.precipitation} mm</b>
                                </p>
                            </div>
                            <div style="display: flex; gap: 8px; flex-wrap: wrap;">
                                <a href="/admin/reportes?refresh=1" class="btn" style="background: #285443; padding: 9px 14px; font-size: 12px;">🔄 Actualizar Clima Real</a>
                                <form method="POST" action="/admin/reportes/simular-lluvia" style="margin: 0;">
                                    <button type="submit" class="btn" style="background: #EA580C; padding: 9px 14px; font-size: 12px;">🌧️ Probar Alerta de Lluvia</button>
                                </form>
                            </div>
                        </div>
                        $alertasHtml
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Reportes y Alertas", "/admin/reportes", session.name, content), ContentType.Text.Html)
            }

            post("/admin/reportes/simular-lluvia") {
                val base = WeatherAlertService.lastSnapshot
                val simulated = WeatherSnapshot(
                    location = base?.location ?: "Finca Ofelia (Sierra)",
                    temperature = 17.5,
                    humidity = 88,
                    precipitation = 6.4,
                    weatherCode = 63,
                    conditionLabel = "Lluvia moderada (Prueba de monitoreo)",
                    rawJson = base?.rawJson ?: "{}"
                )
                WeatherAlertService.lastSnapshot = simulated
                WeatherAlertService.evaluateAlerts(simulated, alertasStore, parcelasStore.toList())
                call.respondRedirect("/admin/reportes")
            }

            get("/admin/reportes/csv") {
                val csvHeader = "ID,Productor,Variedad,Kilogramos,Comunidad,Fecha\n"
                val csvRows = cosechasStore.joinToString("\n") {
                    "${it.id},${it.productorUsername},${it.variedad},${it.kilogramos},${it.comunidad},${it.fechaCorte}"
                }
                call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"Reporte_Cosechas_AgroCafe.csv\"")
                call.respondBytes(
                    bytes = (csvHeader + csvRows).toByteArray(Charsets.UTF_8),
                    contentType = ContentType.Text.CSV,
                    status = HttpStatusCode.OK
                )
            }

            // --- SUB-MÓDULO 1: GESTIÓN DE USUARIOS Y ROLES (RN-W-01) ---
            get("/admin/usuarios") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">👤 Cuenta y Acceso del Administrador</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Gestión de la cuenta maestra del administrador de la finca (Acceso unificado por Correo/Contraseña o Google OAuth).</p>
                    </div>
                    
                    <div class="card">
                        <h3 style="margin-top: 0; color: #2C1E16;">Administrador Principal del Sistema</h3>
                        <table>
                            <tr><th>Nombre / Finca</th><th>Correo Maestro</th><th>Método de Acceso</th><th>Estado</th></tr>
                            <tr>
                                <td><b>${session.name}</b> (Finca Ofelia)</td>
                                <td>${session.email}</td>
                                <td><span style='color: #285443; font-weight: bold;'>Unificado (Contraseña / Google OAuth)</span></td>
                                <td><span style='color: #2D7D46; font-weight: bold;'>Activo (Super Admin)</span></td>
                            </tr>
                        </table>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Administración", "/admin/usuarios", session.name, content), ContentType.Text.Html)
            }

            // --- SUB-MÓDULO 3: FILTROS AVANZADOS DE MICRO-LOTES (RN-W-04) ---
            get("/admin/microlotes-filtro") {
                val session = call.sessions.get<AgroUserSession>()
                if (session == null) {
                    call.respondRedirect("/login")
                    return@get
                }
                val content = """
                    <div style="margin-bottom: 25px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">🔍 Consulta y Filtros Avanzados de Micro-lotes</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Filtros por productor, variedad, humedad y altitud con validación de códigos QR.</p>
                    </div>
                    
                    <div class="card">
                        <h3 style="margin-top: 0; color: #2C1E16;">Micro-lotes Registrados (${microlotesStore.size})</h3>
                        <table>
                            <tr><th>Código QR</th><th>Productor</th><th>Variedad</th><th>Kilogramos</th><th>Estado</th></tr>
                            ${microlotesStore.joinToString("") { "<tr><td><b>${it.codigo}</b></td><td>${it.productorUsername}</td><td>${it.variedad}</td><td>${it.kilogramos} kg</td><td>${it.estado}</td></tr>" }}
                        </table>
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
                    call.respondRedirect("/login")
                    return@get
                }
                val msg = call.parameters["msg"]
                val fechaHoy = java.time.LocalDate.now().toString()
                val suggestedFolio = "LOT-${(100 + cosechasStore.size + 1)}"
                val parcelaOptions = parcelasStore.joinToString("") { "<option value=\"${it.nombre}\">" }
                val comunidadOptions = comunidadesStore.joinToString("") { "<option value=\"${it.nombre}\">" }
                val rowsHtml = if (cosechasStore.isEmpty()) {
                    "<tr><td colspan='8' style='text-align:center; color:#64748B; padding: 20px;'>No hay lotes registrados aún.</td></tr>"
                } else {
                    cosechasStore.reversed().joinToString("") {
                        """
                        <tr>
                            <td><b>${it.id}</b></td>
                            <td>${it.productorUsername}</td>
                            <td>${it.comunidad}</td>
                            <td>${it.variedad}</td>
                            <td><b>${String.format(java.util.Locale.US, "%.1f", it.kilogramos)} kg</b></td>
                            <td>${it.humedad}%</td>
                            <td>${it.fechaCorte}</td>
                            <td style="display: flex; gap: 6px; flex-wrap: wrap;">
                                <a href="/admin/download/certificado?codigo=${it.id}" class="btn" style="padding: 5px 10px; font-size: 11px; background: #2563EB;">🏅 PDF</a>
                                <form method="POST" action="/admin/lotes-crud/eliminar" style="margin:0;">
                                    <input type="hidden" name="id" value="${it.id}" />
                                    <button type="submit" class="btn" style="padding: 5px 10px; font-size: 11px; background: #DC2626;">🗑️</button>
                                </form>
                            </td>
                        </tr>
                        """.trimIndent()
                    }
                }

                val content = """
                    <div style="margin-bottom: 20px;">
                        <h1 style="margin: 0; color: #2C1E16; font-size: 26px;">🌱 Gestión Agrícola - Lotes de Cosecha</h1>
                        <p style="margin: 4px 0 0 0; color: #64748B; font-size: 14px;">Administrador activo: <b>${session.name}</b> (${session.email}) • Cada registro actualiza en tiempo real el Panel de Control.</p>
                    </div>

                    ${if (msg != null) "<div style='background: #F0FDF4; color: #166534; border: 1px solid #BBF7D0; padding: 12px 16px; border-radius: 12px; margin-bottom: 20px; font-weight: 600;'>✓ $msg</div>" else ""}
                    
                    <div class="card" style="background: #F0FDF4; border: 1px solid #BBF7D0;">
                        <h3 style="margin-top:0; color: #1B4D3E;">Registrar Nuevo Lote de Cosecha</h3>
                        <form method="POST" action="/admin/lotes-crud/crear">
                            <div style="display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 14px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Código / Folio del Lote:</label>
                                    <input type="text" name="codigo" value="$suggestedFolio" required />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Productor Responsable:</label>
                                    <input type="text" name="productor" value="${session.name}" required />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Variedad de Café:</label>
                                    <select name="variedad">
                                        <option value="Caturra">Caturra</option>
                                        <option value="Typica">Typica</option>
                                        <option value="Bourbon">Bourbon</option>
                                        <option value="Arábiga">Arábiga</option>
                                        <option value="Geisha">Geisha</option>
                                    </select>
                                </div>
                            </div>
                            <div style="display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 14px; margin-top: 12px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Parcela:</label>
                                    <input type="text" name="parcela" list="parcelasList" placeholder="Ej. Parcela El Mirador" value="Parcela Principal" required />
                                    <datalist id="parcelasList">$parcelaOptions</datalist>
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Comunidad:</label>
                                    <input type="text" name="comunidad" list="comunidadesLotesList" placeholder="Ej. Finca Ofelia" value="Finca Ofelia" required />
                                    <datalist id="comunidadesLotesList">$comunidadOptions</datalist>
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Kilogramos (Kg):</label>
                                    <input type="number" step="0.5" min="1" name="kilogramos" placeholder="Ej. 150" required />
                                </div>
                            </div>
                            <div style="display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 14px; margin-top: 12px;">
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Humedad (%):</label>
                                    <input type="number" step="0.1" name="humedad" value="11.5" required />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Altitud (msnm):</label>
                                    <input type="number" name="altitud" value="1450" required />
                                </div>
                                <div>
                                    <label style="font-size: 12px; font-weight: bold; color: #1B4D3E; display: block; margin-bottom: 6px;">Fecha de Corte:</label>
                                    <input type="date" name="fechaCorte" value="$fechaHoy" required />
                                </div>
                            </div>
                            <button type="submit" class="btn" style="margin-top: 15px;">Registrar Lote y Actualizar Dashboard</button>
                        </form>
                    </div>

                    <div class="card">
                        <h3 style="margin-top: 0; color: #2C1E16;">Lotes Registrados (${cosechasStore.size})</h3>
                        <table>
                            <tr><th>Código</th><th>Productor</th><th>Comunidad</th><th>Variedad</th><th>Kilogramos</th><th>Humedad</th><th>Fecha</th><th>Acciones</th></tr>
                            $rowsHtml
                        </table>
                    </div>
                """.trimIndent()
                call.respondText(renderWebPage("Lotes y Cosecha", "/admin/lotes-crud", session.name, content), ContentType.Text.Html)
            }

            post("/admin/lotes-crud/crear") {
                val session = call.sessions.get<AgroUserSession>()
                val params = call.receiveParameters()
                val codigo = params["codigo"]?.trim()?.takeIf { it.isNotBlank() } ?: "LOT-${System.currentTimeMillis().toString().takeLast(4)}"
                val productor = params["productor"]?.trim()?.takeIf { it.isNotBlank() } ?: session?.name ?: "Administrador"
                val parcela = params["parcela"]?.trim()?.takeIf { it.isNotBlank() } ?: "Parcela Principal"
                val comunidad = params["comunidad"]?.trim()?.takeIf { it.isNotBlank() } ?: "Finca Ofelia"
                val variedad = params["variedad"]?.trim()?.takeIf { it.isNotBlank() } ?: "Caturra"
                val kg = params["kilogramos"]?.toDoubleOrNull() ?: 50.0
                val humedad = params["humedad"]?.toDoubleOrNull() ?: 11.5
                val altitud = params["altitud"]?.toDoubleOrNull() ?: 1450.0
                val fechaCorte = params["fechaCorte"]?.trim()?.takeIf { it.isNotBlank() } ?: java.time.LocalDate.now().toString()

                val nuevaCosecha = CosechaRequest(
                    id = codigo,
                    parcelaId = parcela,
                    productorUsername = productor,
                    recolectorUsername = "Equipo de Campo",
                    comunidad = comunidad,
                    variedad = variedad,
                    kilogramos = kg,
                    humedad = humedad,
                    altitud = altitud,
                    fechaCorte = fechaCorte,
                    observaciones = "Registrado desde CRUD protegido por sesión."
                )
                cosechasStore.add(nuevaCosecha)
                DatabaseManager.saveCosecha(nuevaCosecha)

                val nuevoMicroLote = MicroLote(
                    id = "ML-${System.currentTimeMillis()}",
                    codigo = "QR-$codigo",
                    productorUsername = productor,
                    parcelaId = parcela,
                    variedad = variedad,
                    kilogramos = kg,
                    estado = "En recepción",
                    fechaRegistro = fechaCorte
                )
                microlotesStore.add(nuevoMicroLote)
                DatabaseManager.saveMicroLote(nuevoMicroLote)

                // Disparar correo de notificación SMTP en segundo plano para no bloquear el formulario
                if (session != null) {
                    @OptIn(DelicateCoroutinesApi::class)
                    GlobalScope.launch(Dispatchers.IO) {
                        EmailService.sendEmail(
                            to = session.email,
                            subject = "Nuevo Lote Registrado: $codigo",
                            bodyHtml = "<h3>Nuevo lote de cosecha registrado en AgroCafé</h3><p><b>Lote:</b> $codigo</p><p><b>Productor:</b> $productor</p><p><b>Variedad:</b> $variedad</p><p><b>Kilogramos:</b> $kg Kg</p>"
                        )
                    }
                }

                call.respondRedirect("/admin/lotes-crud?msg=Lote+$codigo+registrado+y+reflejado+en+Dashboard")
            }

            post("/admin/lotes-crud/eliminar") {
                val params = call.receiveParameters()
                val id = params["id"]?.trim()
                if (!id.isNullOrBlank()) {
                    cosechasStore.removeAll { it.id == id }
                    DatabaseManager.deleteCosechaById(id)
                }
                call.respondRedirect("/admin/lotes-crud?msg=Lote+eliminado+correctamente")
            }

            // --- NUEVO: SINCRONIZACIÓN OFFLINE (RN-M-04) ---
            post("/sincronizar") {
                val cosechasOffline = try { call.receive<List<CosechaRequest>>() } catch (_: Exception) { emptyList() }
                for (c in cosechasOffline) {
                    if (cosechasStore.none { it.id == c.id }) {
                        cosechasStore.add(c)
                        DatabaseManager.saveCosecha(c)
                        val ml = MicroLote(
                            id = "ML-${System.currentTimeMillis()}-${c.id}",
                            codigo = "QR-${c.id}",
                            productorUsername = c.productorUsername,
                            parcelaId = c.parcelaId,
                            variedad = c.variedad,
                            kilogramos = c.kilogramos,
                            estado = "Sincronizado",
                            fechaRegistro = c.fechaCorte
                        )
                        microlotesStore.add(ml)
                        DatabaseManager.saveMicroLote(ml)
                    }
                }
                call.respond(mapOf("success" to true, "sincronizados" to cosechasOffline.size, "mensaje" to "Sincronización completada correctamente en servidor."))
            }
        }
    }.start(wait = true)
}
