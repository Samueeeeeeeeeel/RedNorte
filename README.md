# RedNorte — Sistema Hospitalario de Gestión Clínica y Triage

Plataforma web integral para la digitalización hospitalaria, categorización de urgencias mediante **Triage Manchester**, mantenedor de fichas clínicas y control de acceso basado en roles (**RBAC**).

Diseñado bajo una arquitectura desacoplada y self-hosted sobre **Ubuntu Server / Docker**, integrando **Cloudflare Tunnel (Ingress Seguro con SSL)**, **Nginx (Reverse Proxy)** y **Firebase Authentication (IDaaS)** junto con persistencia relacional en **MySQL 8.0**.

---

## 🏗️ Arquitectura del Sistema

El sistema implementa un patrón **Token Exchange / Delegated Authentication** y arquitectura **Same-Origin**:

```
┌────────────────────────────────────────────────────────────────────────┐
│                        CAPA CLIENTE (FRONTEND)                         │
│   • Angular 21 (Standalone Components, SCSS, TailwindCSS)              │
│   • Alojado bajo: https://rednorte.camnr.uk                            │
│   • Interceptor HTTP con inyección automática de Bearer JWT             │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │
           ┌────────────────────────┴────────────────────────┐
           │ (1) Autenticación Federada                      │ (2) HTTPS Requests (/api/**)
           ▼                                                 ▼
┌────────────────────────┐                        ┌──────────────────────┐
│  IDaaS (Firebase Auth) │                        │   Cloudflare Tunnel  │
│  Tenant: rednorte-c4b1e│                        │ (rednorte.camnr.uk)  │
│  Emite ID Token (1h)   │                        └──────────┬───────────┘
└────────────────────────┘                                   │
                                    ┌────────────────────────┘
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│                   SERVIDOR LOCAL UBUNTU (camnroot)                     │
│                                                                        │
│  ┌──────────────────────────────────────────────────────────────────┐  │
│  │ Ingress Nginx (rednorte-frontend)                                │  │
│  │   • Sirve Angular SPA estático                                   │  │
│  │   • Proxy reverso: /api/** -> rednorte-backend:8080              │  │
│  └────────────────────────────────┬─────────────────────────────────┘  │
│                                   │                                    │
│                                   ▼                                    │
│  ┌──────────────────────────────────────────────────────────────────┐  │
│  │ Backend Spring Boot 3.5 (rednorte-backend)                       │  │
│  │   • Java 17 + Spring Security Filter Chain                       │  │
│  │   • Firebase Admin SDK (Validación de ID Tokens)                 │  │
│  │   • Emisión de Token Institucional RedNorte (24h)                │  │
│  │   • Módulos: Pacientes, Triage Manchester, Fichas Clínicas, OTP  │  │
│  └────────────────────────────────┬─────────────────────────────────┘  │
│                                   │ JPA / Hibernate                    │
│                                   ▼                                    │
│  ┌──────────────────────────────────────────────────────────────────┐  │
│  │ Persistencia MySQL 8.0 (rednorte-mysql)                          │  │
│  │   • Base de datos: db_pacientes (Volumen: rednorte_mysql_data)   │  │
│  └──────────────────────────────────────────────────────────────────┘  │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 💻 Stack Tecnológico

| Capa | Tecnologías | Descripción |
| :--- | :--- | :--- |
| **Frontend** | Angular 21, TypeScript, SCSS | Interfaz reactiva con módulos de Triage, KPIs y Directorio Clínico. |
| **Backend** | Java 17, Spring Boot 3.5, Spring Security | REST API modular, validación Bearer JWT y control `@PreAuthorize`. |
| **Identidad (IDaaS)** | Google Firebase Authentication | Gestión segura de identidades y credenciales bajo Tenant institucional. |
| **Infraestructura** | Docker Compose & Cloudflare Tunnel | Despliegue en Homelab Ubuntu, SSL gestionado y cero apertura de puertos. |
| **Base de Datos** | MySQL 8.0 / HikariCP | Almacenamiento relacional normalizado con auditoría y persistencia de datos. |

---

## 🚀 Despliegue de Producción (Homelab)

* **Portal Web Institucional & API:** [https://rednorte.camnr.uk](https://rednorte.camnr.uk)
* **Gestión de Identidades:** Google Firebase Auth (Dominio autorizado: `rednorte.camnr.uk`)

### Comandos de Administración en el Servidor (`camnroot`):

```bash
# Levantar el stack completo en segundo plano (compilación automática):
docker compose up -d --build

# Ver estado y salud de los contenedores:
docker compose ps

# Inspeccionar logs del backend en tiempo real:
docker logs -f rednorte-backend

# Detener el stack:
docker compose down
```

---

## 👥 Credenciales de Acceso Institucional

El sistema inicializa automáticamente usuarios y roles semilla:

| Rol | Correo Institucional | RUT | Contraseña | Atribuciones |
| :--- | :--- | :--- | :--- | :--- |
| **Administrador** | `admin@rednorte.cl` | `12345678-9` | `Admin1234!` | Gestión de cuentas, altas institucionales y auditoría. |
| **Médico** | `medico@rednorte.cl` | `98765432-1` | `Medico1234!` | Atención en box, gestión de Triage y altas médicas. |
| **Admisión** | `admision@rednorte.cl` | `18765432-1` | `Admision1234!` | Recepción de pacientes y categorización a lista de espera. |
| **Enfermera** | `enfermera@rednorte.cl` | `16987654-3` | `Enfermera1234!` | Evaluación de triage y derivación a médico. |

---

## 🔒 Flujo de Seguridad y Autorización (RBAC)

1. **Autenticación Delegada (IDaaS):** El usuario ingresa credenciales en el cliente contra Firebase Authentication, obteniendo un `idToken`.
2. **Sincronización Backend (`POST /api/auth/firebase-login`):** Spring Boot valida el token mediante el SDK Admin de Firebase, verifica los permisos en la base de datos `db_pacientes` y genera un **JWT Institucional** firmado (HS256, vigencia 24h).
3. **Control de Acceso:** Todas las peticiones clínicas posteriores viajan con la cabecera `Authorization: Bearer <token_clinica>`, siendo filtradas por `JwtAuthenticationFilter`. Las peticiones no autorizadas son rechazadas con código `403 Forbidden` / `401 Unauthorized`.
