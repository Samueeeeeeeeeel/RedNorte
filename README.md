# RedNorte — Sistema Hospitalario de Gestión Clínica y Triage

Plataforma web integral para la digitalización hospitalaria, categorización de urgencias mediante **Triage Manchester**, mantenedor de fichas clínicas y control de acceso basado en roles (**RBAC**).

Diseñado bajo una arquitectura desacoplada y cloud-ready, integrando **Google Cloud Run**, **Firebase Hosting (API Gateway / Reverse Proxy)** y **Firebase Authentication (IDaaS)** junto con persistencia relacional.

---

## 🏗️ Arquitectura del Sistema

El sistema implementa un patrón **Token Exchange / Delegated Authentication**:

```
┌────────────────────────────────────────────────────────────────────────┐
│                        CAPA CLIENTE (FRONTEND)                         │
│   • Angular 21 (Standalone Components, ChangeDetection, SCSS)          │
│   • Interceptor HTTP con inyección automática de Bearer JWT             │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
           ┌────────────────────────┴────────────────────────┐
           │ (1) Autenticación Federada                      │ (2) API Requests (/api/**)
           ▼                                                 ▼
┌────────────────────────┐                        ┌──────────────────────┐
│  IDaaS (Firebase Auth) │                        │   API Gateway Proxy  │
│  Tenant: rednorte-c4b1e│                        │  (Firebase Hosting)  │
│  Emite ID Token (1h)   │                        └──────────┬───────────┘
└────────────────────────┘                                   │
                                    ┌────────────────────────┘
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│                        CAPA SERVICIOS (BACKEND)                        │
│   • Java 17 + Spring Boot 3.5 (Desplegado en Google Cloud Run)         │
│   • Spring Security Filter Chain (Validación estricta de JWT)          │
│   • Emisión de Token Institucional RedNorte (Vigencia 24h)             │
│   • Módulos de Dominio:                                                │
│     ├── auth_service    : Seguridad, RBAC y sincronización IDaaS       │
│     ├── paciente        : CRUD clínico, antecedentes y datos sensibles │
│     ├── triage          : Sistema de categorización y lista de espera  │
│     └── datos_clinicos  : Fichas, anamnesis y evolución médica         │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │ JPA / Hibernate
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│                          CAPA DE PERSISTENCIA                          │
│   • MySQL (db_pacientes) en entorno productivo / Cloud SQL             │
│   • H2 In-Memory para tests unitarios y de integración                 │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 💻 Stack Tecnológico

| Capa | Tecnologías | Descripción |
| :--- | :--- | :--- |
| **Frontend** | Angular 21, TypeScript, SCSS | Interfaz reactiva con módulos de Triage, KPIs y Directorio Clínico. |
| **Backend** | Java 17, Spring Boot 3.5, Spring Security | REST API modular, validación Bearer JWT y control `@PreAuthorize`. |
| **Identidad (IDaaS)** | Google Firebase Authentication | Gestión segura de identidades y credenciales bajo Tenant institucional. |
| **Infraestructura Cloud** | Google Cloud Run & Firebase Hosting | Despliegue serverless, proxy inverso sin CORS y escalado automático. |
| **Base de Datos** | MySQL 8.x / HikariCP | Almacenamiento relacional normalizado con auditoría lógica de estados. |

---

## 🚀 Despliegues en la Nube (Producción)

* **Portal Web (Frontend):** [https://rednorte-c4b1e.web.app](https://rednorte-c4b1e.web.app)
* **Backend Microservicio (Cloud Run):** `https://rednorte-backend-517296727801.us-central1.run.app`
* **API Gateway Route:** `https://rednorte-c4b1e.web.app/api/**`

---

## 🛠️ Puesta en Marcha Local

### Prerrequisitos
* **Java 17 o superior** y **Maven**
* **Node.js 18+** y **npm**
* **MySQL** (ejecutándose en el puerto `3306` con la base de datos `db_pacientes`)

### 1. Base de datos
```sql
CREATE DATABASE db_pacientes CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### 2. Arranque Automatizado (Recomendado en Windows)
Ejecutar el script en la raíz del repositorio:
```powershell
.\iniciar-rednorte.bat
```
*Este comando levantará el backend (`:8080`) y el frontend (`:4200`) en ventanas independientes.*

### 3. Arranque Manual

**Backend:**
```bash
cd G-main/Proyecto/Stack/BackEnd
./mvnw spring-boot:run
```

**Frontend:**
```bash
cd G-main/Proyecto/Stack/Frontend
npm install
npm start
```
Abrir en el navegador: `http://localhost:4200`

---

## 👥 Credenciales de Acceso Institucional

El sistema incluye usuarios preconfigurados según el perfil de acceso:

| Rol | Correo Institucional | RUT | Contraseña | Atribuciones |
| :--- | :--- | :--- | :--- | :--- |
| **Administrador** | `admin@rednorte.cl` | `12345678-9` | `Admin1234!` | Gestión de cuentas, altas institucionales y auditoría. |
| **Médico** | `medico@rednorte.cl` | `98765432-1` | `Medico1234!` | Atención en box, gestión de Triage y altas médicas. |
| **Admisión** | `admision@rednorte.cl` | `18765432-1` | `Admision1234!` | Recepción de pacientes y categorización a lista de espera. |

---

## 🔒 Flujo de Seguridad y Autorización (RBAC)

1. **Autenticación Delegada (IDaaS):** El usuario ingresa credenciales en el cliente contra Firebase Authentication, obteniendo un `idToken`.
2. **Sincronización Backend (`POST /api/auth/firebase-login`):** Spring Boot valida el token, verifica los permisos en la base de datos y genera un **JWT Institucional** firmado con algoritmo HS256 y vigencia de 24 horas.
3. **Control de Acceso:** Todas las peticiones clínicas posteriores viajan con la cabecera `Authorization: Bearer <token_clinica>`, siendo filtradas por `JwtAuthenticationFilter`. Las peticiones no autorizadas o adulteradas son rechazadas con código `403 Forbidden` / `401 Unauthorized`.

---

## 📦 Comandos de Despliegue Cloud

Para publicar nuevas versiones a la infraestructura en la nube:

```powershell
# 1. Compilación del Frontend
npm --prefix G-main/Proyecto/Stack/Frontend run build

# 2. Despliegue a Firebase Hosting
npx firebase deploy --only hosting

# 3. Despliegue del Backend a Cloud Run (cuando aplique)
cd G-main/Proyecto/Stack/BackEnd
gcloud run deploy rednorte-backend --source . --region us-central1
```
