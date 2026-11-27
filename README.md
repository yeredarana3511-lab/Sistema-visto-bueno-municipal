# Sistema de Visto Bueno Municipal - Gobierno de Tonalá, Jalisco

Plataforma web integral para la digitalización, extracción OCR, generación de oficios oficiales, despacho por correo institucional y monitoreo de plazos legales (semáforos de días hábiles) para el trámite de **Visto Bueno Municipal** del H. Ayuntamiento de Tonalá, Jalisco.

---

## 🛠️ Stack Tecnológico

- **Lenguaje:** Java 17 (LTS)
- **Framework Principal:** Spring Boot 3.2.5
- **Capa de Persistencia:** Spring Data JPA / Hibernate ORM
- **Base de Datos:** MariaDB 10.6+ / MySQL 8.0+
- **Motor de Plantillas:** Thymeleaf con integración Spring Security 6
- **Seguridad:** Spring Security con encriptación BCrypt (costo 10) y segregación estricta de funciones
- **Motor OCR:** Tess4J (Tesseract OCR nativo con modelos en español `spa.traineddata` y `osd.traineddata`)
- **Manipulación de Documentos:** Apache POI (Word `.docx`)
- **Servicios de Correo:** JavaMailSender con failover multi-cuenta y soporte para contraseñas de aplicación de Google
- **Frontend:** Bootstrap 5.3, Bootstrap Icons, CSS Institucional Tonalá (Guinda `#822828`, Oro `#c59b27`, Gris `#212529`)
- **Gestor de Construcción:** Apache Maven con Maven Wrapper (`mvnw` / `mvnw.cmd`)

---

## 📋 Requisitos Previos

Antes de ejecutar el proyecto, asegúrate de contar con lo siguiente instalado en tu equipo:

1. **Java Development Kit (JDK) 17** o superior.
   - Verifica en terminal con: `java -version`
   - Asegúrate de tener la variable de entorno `JAVA_HOME` configurada.
2. **MariaDB Server** (versión 10.6+) o **MySQL** (versión 8.0+).
   - Puerto predeterminado: `3306`.
3. **IDE Recomendado:** IntelliJ IDEA (Community o Ultimate), Eclipse o VS Code.
4. **Git:** Para clonar el repositorio.

---

## 🚀 Guía de Instalación y Puesta en Marcha

### 1. Clonar el repositorio
Abre una terminal y clona el proyecto en tu máquina:

```bash
git clone https://github.com/yeredarana3511-lab/Sistema-visto-bueno-municipal.git
cd Sistema-visto-bueno-municipal
```

---

### 2. Crear la Base de Datos en MariaDB
Accede a tu cliente de base de datos favorito (HeidiSQL, DBeaver, MySQL Workbench o desde la consola de MariaDB) y ejecuta:

```sql
CREATE DATABASE sistema_visto_bueno CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

> **Nota:** No es necesario ejecutar ningún script de creación de tablas. Gracias a `spring.jpa.hibernate.ddl-auto=update` y al componente `DataInitializer`, Spring Boot creará automáticamente todas las tablas, relaciones, roles y usuarios por defecto al arrancar por primera vez.

---

### 3. Configuración de Credenciales (`application.properties`)
El archivo de configuración principal se ubica en:
`src/main/resources/application.properties`

Por defecto, el proyecto busca la base de datos en `localhost:3306` con usuario `root` y contraseña `12345678`. Si tu instalación de MariaDB usa una contraseña distinta, puedes cambiarla directamente en el archivo o definir variables de entorno:

| Propiedad / Variable de Entorno | Valor por Defecto | Descripción |
| :--- | :--- | :--- |
| `DB_HOST` | `localhost` | Servidor de base de datos |
| `DB_PORT` | `3306` | Puerto de MariaDB / MySQL |
| `DB_NAME` | `sistema_visto_bueno` | Nombre de la base de datos |
| `DB_USER` | `root` | Usuario de conexión |
| `DB_PASSWORD` | `12345678` | Contraseña de conexión |

> 💡 **Tip:** También se incluye el archivo `src/main/resources/application.properties.example` como plantilla de referencia para nuevos entornos o despliegues.

---

### 4. Abrir y Ejecutar en IntelliJ IDEA

1. Abre **IntelliJ IDEA**.
2. Selecciona **File -> Open...** y elige la carpeta raíz del proyecto.
3. IntelliJ IDEA detectará automáticamente el archivo `pom.xml`. Espera unos segundos a que descargue las dependencias de Maven Central.
4. Verifica que el SDK del proyecto sea Java 17:
   - Ve a **File -> Project Structure -> Project -> SDK** y selecciona **17 (versión 17.x)**.
5. Ubica la clase principal:
   `src/main/java/com/proyecto/vistobueno/SistemaOficiosApplication.java`
6. Haz clic derecho sobre el archivo y selecciona **Run 'SistemaOficiosApplication'** (o presiona `Shift + F10`).

#### Ejecutar desde la terminal (con Maven Wrapper)
Si prefieres no usar el IDE para compilar o ejecutar, puedes usar los scripts incluidos:

- **En Windows:**
  ```cmd
  .\mvnw.cmd spring-boot:run
  ```
- **En Linux / macOS:**
  ```bash
  ./mvnw spring-boot:run
  ```

---

### 5. Acceso a la Aplicación Web
Una vez iniciado el servidor, abre tu navegador web e ingresa a:

👉 **[http://localhost:8080](http://localhost:8080)**

---

## 👥 Cuentas de Acceso Preconfiguradas

El sistema cuenta con inicialización automática de cuentas operativas bajo el **Principio de Segregación Estricta de Funciones**:

| Rol | Número de Empleado (Usuario) | Contraseña | Funciones y Permisos Asignados |
| :--- | :--- | :--- | :--- |
| **Super Administrador** | `ADMIN01` | `admin123` | **Gestión técnica exclusiva:** Edición de plantillas oficiales en Word (.docx), actualización de firma digital del Director, agenda de correos oficiales, alta/baja de usuarios y roles, días inhábiles. *(No interviene en captura ni dictamen)*. |
| **Secretaría (Operador OCR)** | `SEC01` | `secretaria123` | **Operación de ventanilla:** Subida de solicitudes, escaneo OCR con zoom interactivo, validación humana de datos, vinculación y despacho de oficios oficiales por Gmail a dependencias. |
| **Supervisor (Dictaminador)** | `SUP01` | `supervisor123` | **Facultad de resolución:** Evaluación del expediente de establecimientos y emisión del Dictamen oficial de Visto Bueno Municipal (**Aprobar** o **Rechazar**). |

---

## 🏛️ Dependencias Oficiales Vinculadas

El sistema auto-inicializa y sincroniza las tres dependencias técnicas requeridas por el Ayuntamiento de Tonalá:

1. **🌿 Dirección de Ecología y Medio Ambiente** (Prefijo: `ECO`, Correo: `ecologiatonala9@gmail.com`)
2. **📋 Dirección de Inspección y Reglamentos** (Prefijo: `INS`, Correo: `inspeccionreglamentos@gmail.com`)
3. **🚒 Dirección de Protección Civil y Bomberos** (Prefijo: `PC`, Correo: `proteccionbomberos75@gmail.com`)
4. **🏛️ Dirección de Padrón y Licencias** (Prefijo: `PL`, Correo: `padronlicenciastonala@gmail.com`)

---

## 🚦 Semáforo de Días Hábiles (Plazos Legales)

El cómputo de plazos legales excluye automáticamente sábados, domingos y los días festivos/inhábiles configurados en el calendario municipal:

- 🟢 **Verde (1 a 20 días hábiles):** Trámite dentro del plazo ordinario de respuesta.
- 🟡 **Amarillo (21 a 29 días hábiles):** Próximo a vencer; notificación preventiva.
- 🔴 **Rojo (30 a 37 días hábiles):** Término legal rebasado; requiere atención prioritaria.
- 🟣 **Morado (38 días en adelante):** Plazo crítico excedido.

---

## 📬 Buzón de Respuestas y Dictámenes Externos

Las dependencias externas reciben los oficios en formato institucional con recuadros interactivos de resolución:
- `[ ☑ ] APROBADO`
- `[ ☒ ] DENEGADO`

Al hacer clic, la dependencia ingresa su número de oficio y observaciones técnicas. La respuesta se impacta automáticamente en el **Buzón de Respuestas** (`/buzon`), donde se genera la **Cédula Oficial de Resolución y Dictamen** lista para consulta e impresión.

---

## 🧪 Pruebas y Compilación Limpia

Para verificar la integridad del código fuente y ejecutar la suite completa de pruebas unitarias:

```bash
# Ejecutar todas las pruebas unitarias
./mvnw test

# Construir el paquete JAR ejecutable sin errores
./mvnw clean package
```

El archivo ejecutable compilado se generará en:
`target/vistobueno-0.0.1-SNAPSHOT.jar`

---

## 📂 Estructura Principal del Proyecto

```text
├── .mvn/                      # Configuración oficial de Maven Wrapper
├── src/
│   ├── main/
│   │   ├── java/com/proyecto/vistobueno/
│   │   │   ├── config/        # Seguridad (BCrypt), WebMvc, inicialización de datos
│   │   │   ├── controller/    # Controladores MVC (Solicitudes, Oficios, Buzón, etc.)
│   │   │   ├── dto/           # Data Transfer Objects (OCR, Resumen de Oficios)
│   │   │   ├── entities/      # Entidades JPA (Solicitud, Oficio, Dependencia, etc.)
│   │   │   ├── model/         # Entidades de Seguridad (UsuarioSistema, Rol)
│   │   │   ├── repositories/  # Interfaces Spring Data JPA
│   │   │   └── services/      # Lógica de negocio (OCR, Cálculo días hábiles, Gmail)
│   │   └── resources/
│   │       ├── db/            # Scripts de migración y respaldos SQL
│   │       ├── templates/     # Vistas Thymeleaf (HTML5 / Bootstrap 5)
│   │       ├── tessdata/      # Modelos de entrenamiento OCR (español)
│   │       ├── application.properties         # Configuración activa
│   │       └── application.properties.example # Plantilla de ejemplo
│   └── test/                  # Pruebas unitarias de servicios y controladores
├── tessdata/                  # Modelos de entrenamiento OCR a nivel de raíz
├── .gitattributes             # Normalización de saltos de línea (CRLF/LF)
├── .gitignore                 # Exclusión estandarizada de IDE, builds y logs
├── mvnw / mvnw.cmd            # Scripts de Maven Wrapper portables
├── pom.xml                    # Descriptor de dependencias y plugins Maven
└── README.md                  # Documentación técnica del proyecto
```
