# 06 — Despliegue y operación

## 1. Requisitos

| Elemento | Versión / detalle |
|---|---|
| Docker Engine y Docker Compose v2 | Obligatorios para el stack completo |
| Servidor | Ubuntu Server (host de despliegue) con acceso a Internet para Cloudflare Tunnel |
| Node.js | 20 (imagen de build del frontend); 22 usado en el equipo de documentación |
| JDK | 17 (`pom.xml`, `Dockerfile`). Para ejecución local fuera de Docker |
| Maven | Incluido como `mvnw` (no hace falta instalarlo) |

## 2. Stack completo

Desde la raíz del repositorio:

```bash
cp .env.example .env          # completar valores reales; .env no se versiona
docker compose up -d --build  # construye backend y frontend, levanta todo
docker compose ps             # estado de contenedores
docker logs -f rednorte-backend
docker compose down           # detiene (conserva volúmenes)
```

Orden de arranque (según `depends_on` y `healthcheck`):

1. `mysql_db` (espera a `mysqladmin ping`).
2. `rabbitmq1` (espera a `rabbitmq-diagnostics ping`).
3. `rabbitmq2` (espera a `rabbitmq1`).
4. `backend` (espera a MySQL y RabbitMQ sanos).
5. `frontend` (espera al backend).
6. `tunnel` (espera al frontend).

## 3. Puertos

| Servicio | Host | Contenedor | Interfaz | Estado frente a la política |
|---|---|---|---|---|
| MySQL | `3306` | `3306` | `127.0.0.1` | Conforme |
| RabbitMQ AMQP | `${RABBITMQ_PORT:-5672}` | `5672` | todas | Excepción intencional |
| RabbitMQ UI | `${RABBITMQ_MANAGEMENT_PORT:-15672}` | `15672` | todas | Excepción intencional |
| RabbitMQ Streams | `${RABBITMQ_STREAM_PORT:-5552}` | `5552` | todas | No documentada como excepción (H5) |
| Backend | `8080` | `8080` | **todas** | **No conforme** (H5); debe ser `127.0.0.1` |
| Frontend | `${FRONTEND_PORT:-8081}` | `80` | todas | Coherente con `CLAUDE.md` (8081) |
| Cloudflare Tunnel | — | — | — | Saliente, sin puertos publicados |

Acceso externo: `https://rednorte.camnr.uk` llega por Cloudflare Tunnel al frontend. Nadie accede al backend directamente desde Internet.

## 4. Variables de entorno

Definidas en `.env` (no versionado). La plantilla `.env.example` documenta cada una sin valor real.

| Variable | Usada por | Obligatoria | Observación |
|---|---|---|---|
| `DB_NAME` | MySQL, backend | No (`db_pacientes`) | |
| `DB_USER` | MySQL, backend | No (`rednorte_user`) | |
| `DB_PASSWORD` | MySQL, backend | Sí | |
| `DB_ROOT_PASSWORD` | MySQL | Sí | |
| `DB_PORT` | — | — | En `.env.example` pero **no usada** por el compose |
| `APP_JWT_SECRET` | backend | Sí | Mínimo 32 caracteres para HS256 |
| `APP_JWT_EXPIRATION_MS` | backend | No (`86400000`) | 24 h |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | backend (SMTP) | Sí para OTP | Gmail con contraseña de aplicación |
| `TUNNEL_TOKEN` | tunnel | Sí | Token de Cloudflare |
| `RABBITMQ_USER` / `RABBITMQ_PASSWORD` | rabbitmq, backend | Sí | |
| `RABBITMQ_ERLANG_COOKIE` | rabbitmq1, rabbitmq2 | Sí | Debe ser igual en los dos nodos |
| `RABBITMQ_PORT` / `RABBITMQ_MANAGEMENT_PORT` | compose | No | Por defecto `5672` / `15672` |
| `RABBITMQ_STREAM_PORT` | compose | No (`5552`) | **Falta en `.env.example`** |
| `FRONTEND_PORT` | compose | No (`8081`) | |
| `BACKEND_PORT` | — | — | En `.env.example` pero **no usada** (el backend fija `8080`) |

Variables que el backend lee aunque no están en el compose, porque tienen valor por defecto: `PORT`, `SPRING_RABBITMQ_HOST` (`localhost` fuera de Docker), `SPRING_RABBITMQ_PORT`, `SPRING_JPA_HIBERNATE_DDL_AUTO`.

## 5. Configuración de RabbitMQ

- `rabbitmq_config/rabbitmq.conf`: clúster `rednorte_cluster` con descubrimiento `classic_config` de los nodos `rabbit@rabbitmq1` y `rabbit@rabbitmq2`; listener de streams en `5552`.
- `rabbitmq_config/enabled_plugins`: `rabbitmq_management`, `rabbitmq_stream`, `rabbitmq_stream_management`.
- Ambos nodos montan la misma configuración en solo lectura.

Para verificar el clúster:

```bash
docker exec rednorte-rabbitmq-node1 rabbitmq-diagnostics cluster_status
docker exec rednorte-rabbitmq-node1 rabbitmqctl list_queues name type messages consumers
```

## 6. Persistencia y esquema

- **MySQL:** volumen `rednorte_mysql_data`. `ddl-auto=update` crea y modifica tablas al arrancar. **No hay migraciones versionadas**: un cambio de entidad se aplica en el arranque sin revisión, y algunos cambios (eliminar columnas, cambiar tipos) pueden perder datos. Revisar antes de tocar `@Entity`.
- **RabbitMQ:** volúmenes `rednorte_rabbitmq1_data` y `rednorte_rabbitmq2_data`. Las colas durables sobreviven reinicios de los nodos. Si un mensaje sobrevive depende de que se publique como persistente (`delivery_mode=2`), lo cual no se verificó en el código. Las colas `stream` aplican su propia retención (7 días).
- **Firebase Realtime Database:** externa al stack.

## 7. Respaldo y restauración

El repositorio no incluye scripts de respaldo. Procedimiento recomendado (no probado en este documento):

```bash
# Respaldo de la base
docker exec rednorte-mysql sh -c 'exec mysqldump -u root -p"$MYSQL_ROOT_PASSWORD" --single-transaction db_pacientes' > backup_$(date +%F).sql

# Restauración
docker exec -i rednorte-mysql sh -c 'exec mysql -u root -p"$MYSQL_ROOT_PASSWORD" db_pacientes' < backup_AAAA-MM-DD.sql
```

Respaldar también `.env` y el archivo `serviceAccountKey.json` por separado y de forma segura; ninguno está en git.

## 8. Desarrollo local

### 8.1 Backend fuera de Docker

Requiere MySQL y RabbitMQ accesibles (puede levantarse solo la infraestructura con compose).

```bash
cd G-main/Proyecto/Stack/BackEnd
./mvnw spring-boot:run
```

Variables mínimas: `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_PASSWORD`, `APP_JWT_SECRET`, `SPRING_RABBITMQ_*`. Si `SPRING_RABBITMQ_HOST` es `localhost`, el cliente de Streams usa la dirección local.

### 8.2 Frontend

```bash
cd G-main/Proyecto/Stack/Frontend
npm ci
npm start                 # ng serve en http://localhost:4200
npm run build             # build de producción en dist/frontend-clinica/browser
```

En `localhost`, `environment.ts` apunta a `http://localhost:8080/api`.

### 8.3 Lanzador de Windows

`iniciar-rednorte.bat` abre dos ventanas de PowerShell: backend con `mvnw.cmd spring-boot:run` y frontend con `npm start`. Es un lanzador de **desarrollo**, no de producción; el frontend queda en el puerto 4200.

## 9. Imágenes y build

| Imagen | Base | Etapas | Observación |
|---|---|---|---|
| `rednorte-backend` | `maven:3.9.6-eclipse-temurin-17-alpine` → `eclipse-temurin:17-jre-alpine` | 2 | Usuario sin privilegios `spring`; **pruebas omitidas** (`-DskipTests`); incluye `serviceAccountKey.json` (H4) |
| `rednorte-frontend` | `node:20-alpine` → `nginx:alpine` | 2 | `npm ci` y `npm run build`; sirve `nginx.conf` |

El backend tiene `JAVA_OPTS` con `-Xms256m -Xmx512m` y `MaxRAMPercentage=75`.

## 10. Verificación tras desplegar

1. `docker compose ps`: todos los servicios en `healthy` o `running`.
2. `docker logs rednorte-backend` sin excepciones al arrancar; buscar errores de conexión a RabbitMQ o de Firebase.
3. Desde el servidor: `curl -i http://127.0.0.1:8081/` devuelve la SPA.
4. Desde el servidor: `curl -i http://127.0.0.1:8081/api/auth/medicos` devuelve **401** o **403** (si devuelve datos, H2 sigue vigente en esa ruta).
5. UI de RabbitMQ en `http://<servidor>:15672`: colas y streams presentes.

## 11. Riesgos operativos conocidos

- Un cambio en `docker-compose.yml` que quite `127.0.0.1` del backend reabre el puerto 8080 (H5).
- Un reinicio del backend invalida los OTP pendientes (H10).
- El build de imagen no ejecuta pruebas (ver [07](07-pruebas-y-verificacion.md)).
- `ddl-auto=update` aplica cambios de esquema sin revisión (ver punto 6).
