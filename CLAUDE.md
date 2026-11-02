# RedNorte — Guía para Claude

Sistema hospitalario: triage Manchester, fichas clínicas, farmacia, auditoría y RBAC.
Monorepo con backend Spring Boot, frontend Angular y stack Docker Compose desplegado
en un homelab Ubuntu (`camnroot`), expuesto por Cloudflare Tunnel en `https://rednorte.camnr.uk`.

## Idioma

Todo en español: respuestas, mensajes de commit, comentarios y documentación.

## Estructura

| Ruta | Contenido |
|---|---|
| `docker-compose.yml` | Stack principal (raíz). Es el que se usa. |
| `.env.example` | Plantilla de variables. `.env` real en la raíz (ignorado por git). |
| `rabbitmq_config/rabbitmq.conf` | Config compartida del clúster RabbitMQ. |
| `G-main/Proyecto/Stack/BackEnd/` | API Spring Boot (Maven, `mvnw`). |
| `G-main/Proyecto/Stack/Frontend/` | SPA Angular + `nginx.conf` + `Dockerfile`. |
| `G-main/Proyecto/Stack/Documentacion/` | Docs por evaluación. **Ignorada por git**, solo local. |
| `G-main/Proyecto/Stack/BackEnd/docker-compose.yml`, `Contenedores_RedNorte/` | Versiones antiguas; no usar salvo que se pida. |

## Stack

- **Backend:** Java 17, Spring Boot 3.5, Spring Security, JPA/Hibernate (`ddl-auto=update`), JJWT 0.12, Lombok, Firebase Admin SDK, Spring AMQP, JavaMail (OTP).
- **Frontend:** Angular 21 (standalone components), TypeScript 5.9, SCSS, Firebase Auth.
- **Datos:** MySQL 8.0, base `db_pacientes`.
- **Mensajería:** RabbitMQ 3.13, clúster de 2 nodos (`rabbitmq1` con UI de administración, `rabbitmq2` réplica).
- **Infra:** Docker Compose, Nginx (sirve la SPA y hace proxy de `/api/**` → `backend:8080`), Cloudflare Tunnel.

## Backend (`cl.duoc.rednorte`)

Organizado por módulo de dominio, cada uno con `controller/ service/ repository/ model/ dto/`:

- `auth_service`: login, JWT institucional, OTP, usuarios/roles, `SecurityConfig`, `DataInitializer` (usuarios semilla).
- `paciente`, `datos_clinicos`, `triage`, `farmacia`, `auditoria`: módulos clínicos.
- `admin`: API de administración de RabbitMQ (crear colas/exchanges/bindings en caliente).
- `config/RabbitMQConfig.java`: **toda la topología** (exchanges, colas, DLX). Revisar aquí antes de tocar mensajería.
- `producer/` y `consumer/`: publicadores y listeners de RabbitMQ (ack **manual**, prefetch 10, sin requeue al rechazar → DLQ).

Exchanges: `rednorte.{triage,farmacia,notif,audit,dlx}.exchange`.
Colas: `queue.triage.*`, `queue.farmacia.*`, `queue.notificaciones.email` (+ `.dlq`), `queue.auditoria.logs`, `queue.documentos.generador_pdf`.

### Flujo de autenticación

1. El frontend inicia sesión en Firebase Auth y obtiene un `idToken`.
2. `POST /api/auth/firebase-login`: el backend valida el token con Firebase Admin y emite un JWT institucional HS256 (24 h).
3. El resto de las peticiones llevan `Authorization: Bearer <jwt>` (lo pone `auth.interceptor.ts`) y pasan por `JwtAuthenticationFilter`; los permisos se controlan con `@PreAuthorize`.

## Frontend (`Frontend/src/app`)

- `core/services/`: un servicio HTTP por dominio (`triage`, `paciente`, `farmacia`, `auditoria`, …).
- `features/<dominio>/<componente>/`: pantallas (triage, pacientes, farmacia, reportes, admin).
- `auth.interceptor.ts`, `app.routes.ts`, `environments/environment.ts`.
- La API se llama siempre con rutas relativas `/api/...` (same-origin vía Nginx).

## Comandos

```bash
# Stack completo (desde la raíz)
docker compose up -d --build
docker compose ps
docker logs -f rednorte-backend
docker compose down

# Backend local (requiere MySQL y RabbitMQ arriba)
cd G-main/Proyecto/Stack/BackEnd && ./mvnw spring-boot:run
./mvnw test

# Frontend local
cd G-main/Proyecto/Stack/Frontend && npm start   # ng serve
npm run build
```

Puertos: backend `127.0.0.1:8080`, MySQL `127.0.0.1:3306`, frontend `8081`, RabbitMQ `5672` y UI `15672` (abiertos en la IP del servidor).

## Reglas

- **Secretos:** nunca escribir credenciales en código, `application.properties` ni commits. Todo va por variables de entorno (`${VAR}`) definidas en `.env`. Si agregas una variable, añádela también a `.env.example` sin valor real.
- **Puertos:** MySQL y backend se publican solo en `127.0.0.1`. **Excepción intencional:** RabbitMQ (`5672` y UI `15672`) se expone en la IP del servidor para acceso desde la red; no cambiarlo a localhost. No exponer otros puertos nuevos a `0.0.0.0`.
- **Topología RabbitMQ:** cambios de colas/exchanges en `RabbitMQConfig.java`; mantener el patrón DLX/DLQ y el ack manual en los consumers.
- **Esquema BD:** lo gestiona Hibernate (`ddl-auto=update`); no hay migraciones. Cambiar entidades con cuidado para no perder datos.
- **Commits:** estilo Conventional Commits (`feat:`, `fix:`, `docs:`, `chore:`), mensaje en español.

## Usuarios semilla

`admin@rednorte.cl`, `medico@rednorte.cl`, `admision@rednorte.cl`, `enfermera@rednorte.cl` (contraseñas en `README.md`).

## Documentación detallada (local, no versionada)

En `G-main/Proyecto/Stack/Documentacion/`. Leer solo si la tarea lo requiere:

- `Evaluacion_1_Arquitectura_Base/Guia_de_Ejecucion_y_Comandos.md`: ejecución y despliegue.
- `Evaluacion_2_RabbitMQ_Mensajeria/Arquitectura_Mensajeria_Asincrona_RabbitMQ.md`: diseño de mensajería.
- `Evaluacion_2_RabbitMQ_Mensajeria/Guia_de_Pruebas_y_Demostracion_RabbitMQ.md`: pruebas con Postman.
- `Evaluacion_3_Streaming_Eventos/Plan_Estrategico_Streaming_Eva3.md`: próxima etapa (streaming).
