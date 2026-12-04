# Plan de Refactorización y Mejora Integral - AgroCafé

Este plan detalla las modificaciones y nuevos componentes para cumplir con los requerimientos de autenticación, recuperación de contraseña, widget del clima, navegación responsive y optimización de rendimiento.

## Archivos a Modificar / Crear

### 1. Backend (Ktor)
- **[MODIFY] [Server.kt](file:///C:/Users/juand/AndroidStudioProjects/AgroCafe/backend/src/main/kotlin/Server.kt)**
  - Añadir endpoint `POST /api/auth/forgot-password` para generar y enviar token de recuperación vía SMTP (`EmailService`).
  - Añadir endpoint `POST /api/auth/reset-password` para actualizar la contraseña encriptada.
  - Añadir endpoint `POST /api/auth/change-password` para cambio de contraseña desde el Dashboard.
  - Añadir endpoint `GET /api/weather` para consultar datos climáticos en tiempo real de Open-Meteo para Tlacuilotepec, Puebla.
  - Limpiar textos e interfaces HTML web.

### 2. Frontend (Compose Multiplatform / Compartido)
- **[MODIFY] [AuthService.kt](file:///C:/Users/juand/AndroidStudioProjects/AgroCafe/frontend/LoginFrontend/shared/src/commonMain/kotlin/org/example/project/AuthService.kt)**
  - Añadir métodos `forgotPassword`, `resetPassword`, `changePassword`, y `fetchWeather`.
- **[MODIFY] [LoginScreen.kt](file:///C:/Users/juand/AndroidStudioProjects/AgroCafe/frontend/LoginFrontend/shared/src/commonMain/kotlin/org/example/project/LoginScreen.kt)**
  - Limpiar subtítulos y cambiar texto inferior a `"Registrarse"`.
  - Añadir diálogo/flujo de `"¿Olvidaste tu contraseña?"`.
- **[MODIFY] [RegisterScreen.kt](file:///C:/Users/juand/AndroidStudioProjects/AgroCafe/frontend/LoginFrontend/shared/src/commonMain/kotlin/org/example/project/RegisterScreen.kt)**
  - Eliminar etiquetas de "cuenta de propietario" y subtítulos innecesarios.
- **[MODIFY] [DashboardScreen.kt](file:///C:/Users/juand/AndroidStudioProjects/AgroCafe/frontend/LoginFrontend/shared/src/commonMain/kotlin/org/example/project/DashboardScreen.kt)**
  - Integrar Navigation Rail / TopBar responsiva (`BoxWithConstraints`).
  - Integrar Tarjeta Meteorológica (Open-Meteo).
  - Añadir modal de configuración para cambio de contraseña.
