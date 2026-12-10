# Sistema de Visto Bueno Municipal

Aplicación para capturar solicitudes con OCR en español, generar oficios, seguir los plazos y emitir dictámenes. Esta distribución inicia con una base de datos nueva.

## Arranque con Docker

Necesitas Docker con Compose. Es la misma instalación para Windows, macOS y Linux. Docker descarga las dependencias en el primer arranque.

1. Descarga el repositorio y abre una terminal en su carpeta.
2. Copia `.env.example` como `.env`. En PowerShell usa `Copy-Item .env.example .env`. En macOS o Linux usa `cp .env.example .env`.
3. Abre `.env` y asigna una contraseña a `SPRING_DATASOURCE_PASSWORD` y contraseñas distintas de al menos 12 caracteres a `APP_ADMIN_PASSWORD`, `APP_ASISTENTE_PASSWORD` y `APP_SUPERVISOR_PASSWORD`.
4. Ejecuta `docker compose up --build -d`. Consulta el arranque con `docker compose logs -f app`.
5. Abre [http://localhost:8080](http://localhost:8080). MariaDB y los adjuntos se guardan en volúmenes locales. Para detener la aplicación ejecuta `docker compose stop`.

| Usuario | Perfil | Contraseña inicial |
| --- | --- | --- |
| `ADMIN01` | Administrador | `APP_ADMIN_PASSWORD` |
| `SEC01` | Asistente administrativo | `APP_ASISTENTE_PASSWORD` |
| `SUP01` | Supervisor | `APP_SUPERVISOR_PASSWORD` |

## Arranque con Java y MariaDB

Si prefieres usar IntelliJ o la terminal, instala **JDK 17** y **MariaDB**. Crea una base vacía llamada `sistema_visto_bueno` con codificación `utf8mb4`. Crea un usuario de MariaDB para esa base y dale permisos sobre ella. Define estas variables en la configuración de ejecución de IntelliJ o en el entorno de la terminal. Java no lee `.env` por sí solo.

- `SPRING_DATASOURCE_URL` (predeterminado `jdbc:mariadb://localhost:3306/sistema_visto_bueno`).
- `SPRING_DATASOURCE_USERNAME` y `SPRING_DATASOURCE_PASSWORD` con tus datos de MariaDB.
- Las tres contraseñas iniciales indicadas arriba.
- `UPLOADS_DIR` si quieres mover los adjuntos fuera de la carpeta `uploads`.

Ejecuta `.\mvnw.cmd spring-boot:run` en Windows o `sh ./mvnw spring-boot:run` en macOS o Linux. En IntelliJ, abre el `pom.xml`, selecciona el JDK 17 y ejecuta `SistemaOficiosApplication`. Hibernate crea las tablas en el primer arranque.

Los modelos OCR en español se incluyen con el código. En Linux y macOS instala las bibliotecas nativas de Tesseract compatibles con tu arquitectura. Por ejemplo, en Ubuntu instala `libtesseract-dev` y en macOS con Homebrew instala `tesseract`. Si Tess4J no encuentra la biblioteca nativa, define `-Djna.library.path` con el directorio de esa biblioteca en la configuración de Java. Docker incorpora la biblioteca nativa.

## Correo y dictámenes

Para habilitar el envío, configura `SPRING_MAIL_USERNAME` y `SPRING_MAIL_PASSWORD` con una cuenta autorizada. Los valores predeterminados de host y puerto son `smtp.gmail.com` y `587`. Puedes cambiarlos con `SPRING_MAIL_HOST` y `SPRING_MAIL_PORT`. Las cuentas alternativas de las dependencias se configuran con `DEPENDENCIAS_ECOLOGIA_CORREO` y `DEPENDENCIAS_ECOLOGIA_PASSWORD`, y los equivalentes `PROTECCION` e `INSPECCION`. La agenda permite definir los destinatarios de los oficios.

En una instalación local, abre los enlaces firmados del correo desde la misma computadora. `APP_URL_PUBLICA` contiene el origen del enlace y su valor predeterminado es `http://localhost:8080`. La firma gráfica se puede cargar en Configuración de firma.

## Pruebas

Con la base y las variables configuradas, ejecuta `.\mvnw.cmd test` en Windows o `sh ./mvnw test` en macOS o Linux. La prueba de arranque necesita una base MariaDB disponible.