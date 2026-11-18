# RedNorte — Sistema Hospitalario de Gestión Clínica, Triage y Streaming Operativo

[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.0-brightgreen.svg?logo=springboot)](https://spring.io/projects/spring-boot)
[![Angular](https://img.shields.io/badge/Angular-21.2-dd0031.svg?logo=angular)](https://angular.dev/)
[![Java](https://img.shields.io/badge/Java-17-orange.svg?logo=openjdk)](https://openjdk.org/)
[![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3.13%20Cluster%20%2B%20Streams-ff6600.svg?logo=rabbitmq)](https://www.rabbitmq.com/)
[![MySQL](https://img.shields.io/badge/MySQL-8.0-blue.svg?logo=mysql)](https://www.mysql.com/)
[![Docker Compose](https://img.shields.io/badge/Docker-Compose%20v2-2496ed.svg?logo=docker)](https://www.docker.com/)

Plataforma hospitalaria integral diseñada para la digitalización clínica, categorización de urgencias bajo estándar internacional **Triage Manchester**, telemetría hospitalaria en tiempo real mediante **RabbitMQ Streams & WebSockets**, control de acceso basado en roles (**RBAC**), gestión de farmacia, laboratorio clínico y trazabilidad total de atenciones.

Desplegado bajo arquitectura de microservicios contenerizados y autoalojados en servidor **Ubuntu Server (Homelab)**, expuesto mediante **Cloudflare Tunnel (Zero Trust Ingress)** con arquitectura *Same-Origin* sobre proxy inverso **Nginx**.

---

## 👥 Equipo de Desarrollo

| Integrante | Rol / Especialidad |
| :--- | :--- |
| **Camilo Nuñez** | Arquitectura de Software, Backend Engineering & Cloud Infrastructure |
| **Samuel Villanueva** | Documentación Técnica, Testing, Frontend & Security Analysis |
| **Julio Soto** | Full Stack Engineering, Integración de Sistemas & Operaciones |

---

## 🏗️ Arquitectura General del Sistema

El sistema opera bajo un patrón **Token Exchange / Delegated Identity** combinado con arquitectura orientada a eventos (**Event-Driven Architecture**) y streaming append-only:

```
┌─────────────────────────────────────────────────────────────────────────────────┐
│                           CAPA CLIENTE (FRONTEND SPA)                           │
│   • Angular 21 (Standalone Components, Signals, SCSS, TailwindCSS v4)           │
│   • WebSocket STOMP Client (Suscripción reactiva a telemetría hospitalaria)     │
│   • Interceptor HTTP con inyección de Bearer JWT Institucional                  │
│   • URL Producción: https://rednorte.camnr.uk                                   │
└────────────────────────────────────────┬────────────────────────────────────────┘
                                         │
             ┌───────────────────────────┴────────────────────────────┐
             │ (1) Autenticación Federada                             │ (2) HTTPS (/api/**) & WSS (/api/ws-rednorte)
             ▼                                                        ▼
  ┌────────────────────────┐                               ┌──────────────────────┐
  │  IDaaS (Firebase Auth) │                               │  Cloudflare Tunnel   │
  │  Tenant: rednorte      │                               │ (rednorte.camnr.uk)  │
  │  Emite ID Token (1h)   │                               └──────────┬───────────┘
  └────────────────────────┘                                          │
                                         ┌────────────────────────────┘
                                         ▼
┌─────────────────────────────────────────────────────────────────────────────────┐
│                       SERVIDOR LOCAL UBUNTU (camnroot)                          │
│                                                                                 │
│  ┌───────────────────────────────────────────────────────────────────────────┐  │
│  │ Ingress Nginx (rednorte-frontend:80)                                      │  │
│  │   • Servidor SPA de archivos estáticos Angular                            │  │
│  │   • Proxy reverso: /api/** y /api/ws-rednorte -> rednorte-backend:8080    │  │
│  └─────────────────────────────────────┬─────────────────────────────────────┘  │
│                                        │                                        │
│                                        ▼                                        │
│  ┌───────────────────────────────────────────────────────────────────────────┐  │
│  │ Backend Core Spring Boot 3.5 (rednorte-backend:8080)                      │  │
│  │   • Java 17 + Spring Security Filter Chain (RBAC con @PreAuthorize)       │  │
│  │   • Token Exchange: Emisión de JWT Institucional RedNorte (24h)           │  │
│  │   • Módulo 2FA / OTP institucional mediante Spring Mail (SMTP Gmail)      │  │
│  │   • WebSocket Broker STOMP en memoria (/topic/**)                         │  │
│  │   • Motor de generación de reportes y recetas clínicas (OpenPDF)          │  │
│  └───────────┬─────────────────────────┬────────────────────────────┬────────┘  │
│              │                         │                            │           │
│              ▼ JPA / Hibernate         ▼ AMQP 0-9-1 (5672)          ▼ Streams   │
│  ┌────────────────────────┐  ┌──────────────────────────────────────────┐ (5552)│
│  │ Base de Datos          │  │ Clúster RabbitMQ 3.13 (HA 2 Nodos)       │       │
│  │ (rednorte-mysql:3306)  │  │  • rabbitmq1 (Master + Management :15672)│       │
│  │   • MySQL 8.0          │  │  • rabbitmq2 (Replica Clúster HA)        │       │
│  │   • Esquema:           │  ├──────────────────────────────────────────┤       │
│  │     db_pacientes       │  │ Exchanges: Triage, Farmacia, Notif, Audit│       │
│  │   • Hikari Connection  │  │ Colas durables con ACK manual y DLX/DLQ  │       │
│  │     Pool               │  │ Streams: Telemetría, Labs, Saturación    │       │
│  └────────────────────────┘  └──────────────────────────────────────────┘       │
└─────────────────────────────────────────────────────────────────────────────────┘
```

---

## 🧩 Módulos Funcionales

1. **Categorización Triage Manchester:**
   - Clasificación por gravedad clínica: C1 (Rojo - Resucitación), C2 (Naranja - Emergencia), C3 (Amarillo - Urgencia), C4 (Verde - Menor) y C5 (Azul - No urgente).
   - Control de tiempos máximos de espera por algoritmo clínico.
   - Enrutamiento dinámico a boxes de atención y activación de alarmas críticas.
2. **Atención Médica, Boxes y Fichas Clínicas:**
   - Asignación de boxes en tiempo real y turnos médicos activos.
   - Registro de evoluciones clínicas, diagnósticos CIE, signos vitales y antecedentes.
   - Generación de recetas electrónicas e informes de epicrisis en PDF digital.
3. **Farmacia y Dispensación:**
   - Control de inventario en bodega central, stock mínimo y alertas de quiebre.
   - Recepción automatizada de recetas vía colas AMQP desacopladas y dispensación con trazabilidad.
4. **Laboratorio Clínico y Banco de Sangre:**
   - Procesamiento de órdenes y toma de muestras.
   - Detección inmediata de **valores de pánico** con escalamiento automático hacia Triage mediante Streams.
5. **Telemetría y Métricas en Tiempo Real (Streaming):**
   - Ingesta de eventos hospitalarios en log *append-only* (RabbitMQ Streams).
   - Capacidad de *replay* histórico y agregación de métricas de saturación de boxes.
   - Difusión instantánea al personal mediante WebSocket STOMP (`/topic/metricas-urgencia`).
6. **Seguridad Institucional y 2FA:**
   - Autenticación híbrida (Firebase Auth IDaaS + JWT Institucional HS256).
   - Verificación en dos pasos (OTP de 6 dígitos enviado por correo electrónico).

---

## 💻 Stack Tecnológico

| Capa / Componente | Tecnología | Versión | Rol en la Plataforma |
| :--- | :--- | :--- | :--- |
| **Backend** | Java / Spring Boot | 17 / 3.5.0 | Monolito modular, REST API, WebSocket STOMP y lógica clínica |
| **Seguridad Backend** | Spring Security + JJWT | 6.x / 0.12.6 | Cadena de filtros JWT, validación de firmas y control `@PreAuthorize` |
| **Frontend** | Angular | 21.2.x | SPA reactiva con componentes standalone, signals y diseño Tailwind v4 |
| **Testing Frontend**| Vitest / JSDOM | 4.0.x / 28.0.x | Pruebas unitarias de componentes y servicios |
| **Base de Datos** | MySQL Server | 8.0 | Persistencia relacional ACID, dialecto UTF-8mb4 y time zone Chile |
| **Mensajería AMQP** | RabbitMQ Clúster | 3.13 Alpine | 2 nodos en alta disponibilidad, exchanges topic/fanout y colas durables |
| **Streaming** | RabbitMQ Streams | 3.13 (puerto 5552) | Log append-only de eventos hospitalarios de alta velocidad |
| **Documentos** | OpenPDF | 2.0.3 | Motor de renderizado vectorial para recetas y epicrisis |
| **Notificaciones** | Spring Boot Mail | 3.5.0 | Servicio SMTP integrado con Gmail para entrega de códigos OTP |
| **Infraestructura** | Docker Compose v2 | Latest | Orquestación de contenedores, redes bridge y volúmenes persistentes |
| **Ingreso y Red** | Cloudflare Tunnel + Nginx | Latest / Alpine | Ingress seguro sin puertos abiertos al exterior y proxy inverso Same-Origin |

---

## 👥 Credenciales de Acceso Institucional (Semillas)

El sistema inicializa automáticamente usuarios y roles institucionales al arrancar (`DataInitializer`):

| Rol | Correo Institucional | RUT | Contraseña | Atribuciones del Perfil |
| :--- | :--- | :--- | :--- | :--- |
| **Administrador** | `admin@rednorte.cl` | `12345678-9` | `Admin1234!` | Gestión de cuentas, altas institucionales, auditoría y control de colas. |
| **Médico (General)** | `medico@rednorte.cl` | `98765432-1` | `Medico1234!` | Atención en box, prescripción farmacológica, solicitud de labs y altas. |
| **Médico (Cardiología)** | `roberto.silva@rednorte.cl` | `15444333-2` | `Medico1234!` | Atención de urgencias cardiológicas y evaluación de interconsultas. |
| **Enfermera / TENS** | `enfermera@rednorte.cl` | `16987654-3` | `Enfermera1234!` | Control de signos vitales, evaluación de Triage y derivación a boxes. |
| **Admisión** | `admision@rednorte.cl` | `18765432-1` | `Admision1234!` | Recepción de pacientes, ingreso administrativo a sala de espera. |
| **Farmacéutico** | `farmacia@rednorte.cl` | `19888777-6` | `Farmacia2026!` | Validación de recetas, dispensación de fármacos y control de inventario. |
| **Laboratorio** | `lab@rednorte.cl` | `16890123-K` | `Lab2026!*` | Carga de resultados de exámenes y escalamiento de valores de pánico. |
| **Paciente (Portal)** | `paciente@rednorte.cl` | `11111111-1` | `Paciente1234!` | Consulta de historial de atenciones, recetas emitidas y epicrisis. |

---

## 🚀 Despliegue y Puesta en Marcha

### Requisitos Previos
* Docker Engine 24+ y Docker Compose v2.
* Servidor Linux (Ubuntu Server recomendado) o entorno compatible.
* Conexión a Internet (para túnel Cloudflare y resolución de dependencias).

### 1. Variables de Entorno
Clonar el archivo de variables base y configurar las credenciales institucionales:
```bash
cp .env.example .env
```
Asegurar la configuración de claves críticas en `.env`:
* `DB_PASSWORD` y `DB_ROOT_PASSWORD` (MySQL).
* `RABBITMQ_USER`, `RABBITMQ_PASSWORD` y `RABBITMQ_ERLANG_COOKIE` (Clúster RabbitMQ).
* `APP_JWT_SECRET` (Clave HMAC-SHA256 de al menos 32 caracteres).
* `MAIL_USERNAME` y `MAIL_PASSWORD` (Credenciales SMTP Gmail para OTP).
* `TUNNEL_TOKEN` (Token de Cloudflare Tunnel).

### 2. Comandos de Operación (Docker Compose)

```bash
# Levantar el stack completo (construcción automática de frontend y backend):
docker compose up -d --build

# Verificar el estado y salud de los contenedores:
docker compose ps

# Monitorear logs del backend en tiempo real:
docker logs -f rednorte-backend

# Monitorear eventos del clúster RabbitMQ:
docker logs -f rednorte-rabbitmq-node1

# Detener el stack preservando los volúmenes de datos:
docker compose down
```

### 3. Matriz de Puertos Locales

| Servicio | Puerto Host | Puerto Contenedor | Propósito |
| :--- | :--- | :--- | :--- |
| `mysql_db` | `127.0.0.1:3306` | `3306` | Persistencia relacional MySQL |
| `rabbitmq1` (AMQP) | `5672` | `5672` | Broker de mensajería AMQP |
| `rabbitmq1` (UI) | `15672` | `15672` | Panel Web de Gestión RabbitMQ |
| `rabbitmq1` (Streams) | `5552` | `5552` | Ingesta de alta velocidad RabbitMQ Streams |
| `backend` | `8080` | `8080` | Spring Boot REST API & WebSockets |
| `frontend` | `8081` | `80` | Nginx SPA + Proxy Reverso Same-Origin |

---

## 📚 Documentación del Proyecto

El repositorio incluye documentación detallada organizada por perfil técnico y operativo:

### 📖 Documentación Técnica (`docs/documentacion-tecnica/`)
* [01 — Arquitectura del Sistema](docs/documentacion-tecnica/01-arquitectura.md): Diagramas de componentes, flujos de datos y diseño.
* [02 — Backend Spring Boot](docs/documentacion-tecnica/02-backend.md): Módulos, entidades, contratos REST y reglas de negocio.
* [03 — Frontend Angular](docs/documentacion-tecnica/03-frontend.md): Arquitectura SPA, servicios, interceptores y vistas.
* [04 — Mensajería y Streaming](docs/documentacion-tecnica/04-mensajeria-y-streaming.md): Topología RabbitMQ, exchanges, colas, DLQ, streams y WebSockets.
* [05 — Seguridad y Hallazgos](docs/documentacion-tecnica/05-seguridad-y-hallazgos.md): Auditoría de seguridad y matriz de vulnerabilidades.
* [06 — Despliegue y Operación](docs/documentacion-tecnica/06-despliegue-y-operacion.md): Gestión de contenedores, variables y respaldos.
* [07 — Pruebas y Verificación](docs/documentacion-tecnica/07-pruebas-y-verificacion.md): Cobertura de pruebas unitarias y verificación funcional.

### 👤 Manuales de Usuario (`docs/manuales-usuario/`)
* [00 — Acceso y Navegación General](docs/manuales-usuario/00-acceso-y-navegacion.md)
* [01 — Módulo Administrador](docs/manuales-usuario/01-administrador.md)
* [02 — Módulo Admisión](docs/manuales-usuario/02-admision.md)
* [03 — Módulo Enfermería (Triage)](docs/manuales-usuario/03-enfermeria.md)
* [04 — Módulo Médico](docs/manuales-usuario/04-medico.md)
* [05 — Módulo Farmacia](docs/manuales-usuario/05-farmacia.md)
* [06 — Módulo Laboratorio](docs/manuales-usuario/06-laboratorio.md)
* [07 — Portal del Paciente](docs/manuales-usuario/07-paciente.md)
