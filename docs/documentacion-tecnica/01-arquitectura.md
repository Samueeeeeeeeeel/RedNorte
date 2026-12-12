# 01 — Arquitectura

## 1. Visión general

RedNorte es una aplicación web de tres capas, desacoplada y autoalojada en un servidor Ubuntu (autoalojado), expuesta a Internet mediante **Cloudflare Tunnel** en `https://rednorte.camnr.uk`. Todo el tráfico del navegador llega al mismo origen: la SPA y la API se sirven desde el mismo dominio (*same-origin*), lo que evita CORS en producción.

```mermaid
flowchart LR
    U[Usuario<br/>navegador] -->|HTTPS| CF[Cloudflare Tunnel<br/>rednorte.camnr.uk]
    U -. login .-> FB[(Firebase Auth<br/>IDaaS)]
    CF --> NX[Nginx<br/>rednorte-frontend :80]
    NX -->|archivos estáticos| SPA[SPA Angular]
    NX -->|/api/** y /ws-rednorte| BE[Backend Spring Boot<br/>rednorte-backend :8080]
    BE --> DB[(MySQL 8.0<br/>db_pacientes)]
    BE <-->|AMQP 5672| MQ[RabbitMQ clúster<br/>rabbitmq1 + rabbitmq2]
    BE <-->|Streams 5552| MQ
    BE -->|Admin SDK| FBDB[(Firebase Realtime DB)]
    BE -->|SMTP| MAIL[Gmail SMTP<br/>OTP]
```

## 2. Componentes

| Componente | Imagen / origen | Responsabilidad | Puerto |
|---|---|---|---|
| `rednorte-mysql` | `mysql:8.0` | Persistencia relacional | `127.0.0.1:3306` |
| `rednorte-rabbitmq-node1` | `rabbitmq:3.13-management-alpine` | Broker AMQP, UI de administración, nodo maestro | `5672`, `15672` (UI), `5552` (Streams) |
| `rednorte-rabbitmq-node2` | `rabbitmq:3.13-management-alpine` | Réplica del clúster | interno |
| `rednorte-backend` | Build local (`BackEnd/Dockerfile`, multi-stage Maven → JRE 17 Alpine) | API REST, WebSocket STOMP, consumidores y productores AMQP | `8080` |
| `rednorte-frontend` | Build local (`Frontend/Dockerfile`, Node 20 → Nginx Alpine) | SPA + proxy inverso | `8081` → `80` |
| `rednorte-tunnel` | `cloudflare/cloudflared:latest` | Ingress seguro hacia el frontend | — |

La red interna es `rednorte-net` (bridge). Los servicios se referencian por nombre de contenedor (`backend`, `mysql_db`, `rabbitmq1`).

## 3. Arquitectura lógica del backend

El backend es un **monolito modular** (un único artefacto `auth-service-0.0.1-SNAPSHOT.jar`) organizado por dominio. Cada módulo sigue la misma estructura:

```
<modulo>/
├── controller/   endpoints REST (@RestController)
├── service/      lógica de negocio
├── repository/   Spring Data JPA
├── model/        entidades JPA
└── dto/          contratos de entrada y salida
```

Módulos transversales:

| Paquete | Rol |
|---|---|
| `auth_service` | Login, JWT institucional, OTP por correo, usuarios y roles, `SecurityConfig`, `DataInitializer` |
| `config` | `RabbitMQConfig` (topología AMQP), `RabbitStreamConfig` (Streams), `WebSocketConfig` (STOMP), `FirebaseConfig` |
| `producer` / `consumer` | Publicación y consumo de eventos AMQP |
| `streaming` | Eventos de laboratorio, escalamientos de triage, métricas de saturación en tiempo real |
| `service` | `FirebaseEventPublisher` (notificaciones a Realtime Database), `PdfGeneratorService` (OpenPDF) |
| `admin` | API de administración de RabbitMQ (crear colas/exchanges/bindings en caliente) |
| `auditoria` | Consulta del registro de auditoría clínica |

Detalle por módulo en [02 — Backend](02-backend.md).

## 4. Flujos principales

### 4.1 Autenticación (Token Exchange)

El sistema no usa sesiones. Firebase Auth autentica la identidad y el backend emite su propio token institucional.

```mermaid
sequenceDiagram
    participant FE as Frontend (Angular)
    participant FB as Firebase Auth
    participant BE as Backend
    participant DB as MySQL
    FE->>FB: signInWithEmailAndPassword
    FB-->>FE: idToken (≈1 h)
    FE->>BE: POST /api/auth/firebase-login {idToken}
    Note over BE: ⚠ Diseño actual: el idToken se decodifica<br/>sin verificar la firma (ver hallazgo H1)
    BE->>DB: Busca Usuario y roles por email
    BE-->>FE: JWT institucional HS256 (24 h, claim roles)
    FE->>BE: Peticiones con Authorization: Bearer <jwt>
    Note over BE: JwtAuthenticationFilter valida firma y expiración<br/>@PreAuthorize decide por autoridad
```

Puntos clave:

- **Estado real (hallazgo crítico H1):** `AuthController.firebaseLogin` no llama a `FirebaseAuth.verifyIdToken`; en el repositorio no existe ninguna invocación de esa API. El backend toma el campo `email` del payload del `idToken` sin comprobar la firma, y además acepta un campo `email` en el cuerpo de la petición **sin token alguno**. Por lo tanto, el flujo descrito arriba **no protege la identidad** hoy. Ver [05 — Seguridad y hallazgos](05-seguridad-y-hallazgos.md#h1).
- El JWT institucional usa el email como `subject` y un claim `roles` con los nombres de rol (`ROLE_ADMIN`, `ROLE_MEDICO`, …). La expiración la define `APP_JWT_EXPIRATION_MS` (por defecto 86 400 000 ms = 24 h).
- `auth.interceptor.ts` añade el encabezado `Authorization` a cada petición HTTP del frontend.
- Existe también un flujo de **OTP por correo** (`/api/auth/solicitar-otp`, `/api/auth/verificar-otp`) como segundo factor para personal institucional. Ver [05 — Seguridad](05-seguridad-y-hallazgos.md#h1): el OTP puede eludirse por `/firebase-login`.

### 4.2 Triage Manchester con propagación asíncrona

```mermaid
sequenceDiagram
    participant ENF as Enfermería (SPA)
    participant BE as TriageController / TriageService
    participant P as TriageEventProducer
    participant X as rednorte.triage.exchange
    participant Q1 as queue.triage.alertas_criticas
    participant Q2 as queue.triage.sincronizacion
    participant C as TriageAlertConsumer
    ENF->>BE: POST /api/triage/ingreso (clasificación)
    BE->>P: publicarEvaluacionTriage(evento)
    P->>X: routing key triage.{critico|estandar}.{c1..c3}
    X->>Q1: triage.critico.*  (C1 y C2)
    X->>Q2: triage.#  (todos; sin consumidor)
    Q1->>C: entrega con ACK manual
    C-->>C: log SHOCK ROOM + basicAck
```

La clave de enrutamiento se construye así: si la categoría Manchester es `C1` o `C2` la prioridad es `critico`; en otro caso, `estandar`. Ejemplo: `triage.critico.c1`.

### 4.3 Dispensación de recetas

Al emitir una receta, `FarmaciaEventProducer` publica en `rednorte.farmacia.exchange` con la clave `farmacia.receta.emitida` (si hay medicamentos) o `farmacia.alta.epicrisis` (alta sin fármacos). Dos colas consumen las recetas (`dispensacion` e `inventario`) y una tercera genera el PDF. Detalle en [04 — Mensajería](04-mensajeria-y-streaming.md).

### 4.4 Streaming operativo (saturación y laboratorio)

El módulo `streaming` usa **RabbitMQ Streams** (log append-only con retención de 7 días) para tres flujos:

- `rednorte.laboratorio.resultados`: resultados de laboratorio, con detección de valores de pánico.
- `rednorte.triage.escalamientos`: escalamientos de triage hacia shock room.
- `rednorte.eventos.hospitalarios`: eventos de llegada, triage, asignación de box, escalamiento y alta.

Los consumidores agregan las métricas (`HospitalMetricsAggregatorService`) y las difunden por **WebSocket STOMP** a `/topic/metricas-urgencia`, `/topic/resultados-laboratorio`, `/topic/alertas-laboratorio` y `/topic/triage-actualizaciones`.

## 5. Decisiones de arquitectura

| Decisión | Motivo | Consecuencia |
|---|---|---|
| Monolito modular, no microservicios | Escala del proyecto académico y despliegue en un único host | Un solo artefacto y una sola base de datos; la separación es por paquete |
| Auth delegada en Firebase + JWT propio | Evitar gestionar contraseñas de pacientes y MFA en el backend | Dependencia de Firebase; el backend mantiene su propio RBAC |
| Esquema con `ddl-auto=update` | Sin herramienta de migraciones | Cambios de entidades sin control de versiones; ver [06 — Despliegue](06-despliegue-y-operacion.md#6-persistencia-y-esquema) |
| Mensajería AMQP con ACK manual y DLX | Entrega confiable y trazabilidad de fallos | Los consumidores deben invocar `basicAck`/`basicNack` explícitamente |
| Streams para telemetría de urgencias | Reproducir historial y varios consumidores independientes | Requiere el puerto 5552 del clúster y configuración propia |
| Nginx como único punto de entrada | Mismo origen, sin CORS en producción, caché de estáticos | Nginx debe mantener los timeouts largos de WebSocket (3600 s) |

## 6. Estructura del repositorio

```
RedNorte/
├── docker-compose.yml          Stack principal (único que se usa)
├── .env.example                Plantilla de variables (el .env real no se versiona)
├── rabbitmq_config/            rabbitmq.conf y enabled_plugins del clúster
├── docs/                       Documentación (manuales de usuario y esta carpeta)
├── G-main/Proyecto/Stack/
│   ├── BackEnd/                API Spring Boot (Maven, mvnw)
│   ├── Frontend/               SPA Angular + nginx.conf + Dockerfile
│   ├── Documentacion/          Documentación por evaluación (ignorada por git)
│   └── Contenedores_RedNorte/  Versión antigua; no usar
└── CLAUDE.md                   Instrucciones para el asistente de desarrollo
```
