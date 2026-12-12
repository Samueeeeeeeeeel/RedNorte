# Matriz de Cumplimiento Técnico — EFT DSY1107 Desarrollo Cloud Native I

**Proyecto:** RedNorte — Sistema Hospitalario de Gestión Clínica, Triage Manchester y Streaming Operativo  
**Equipo:** Camilo Núñez Reyes · Samuel Villanueva Prado · Julio Soto  
**Fecha de Verificación:** 2026-12-12  

---

## 1. Justificación y Equivalencia Arquitectónica: RabbitMQ Streams vs. Apache Kafka

Para el bloque de **Event Streaming** (30% de la rúbrica oficial: indicadores 10, 11 y 12), RedNorte **no despliega un segundo clúster redundante de Apache Kafka + Zookeeper**, sino que aprovecha el clúster **RabbitMQ 3.13 en Alta Disponibilidad (2 nodos)** habilitando los plugins nativos `rabbitmq_stream` (protocolo binario puerto `5552`) y `rabbitmq_stream_management` (consola web `:15672`).

| Capacidad Evaluada en Rúbrica | Enfoque Referencial (Kafka) | Implementación en RedNorte (RabbitMQ Streams HA) | Ventaja Cloud-Native |
| :--- | :--- | :--- | :--- |
| **Clúster Distribuido en Docker Compose** | Zookeeper + Brokers Kafka (`15%`) | Clúster 2 nodos (`rabbit@rabbitmq1` + `rabbit@rabbitmq2`) con `rabbitmq_stream` en puerto `5552` (`docker-compose.yml` + `infra/docker-compose.rabbitmq-streams-cluster.yml`) | Reutiliza el mismo plano de control y almacenamiento sin duplicar memoria RAM (`-1.5 a 2.5 GB` menos) |
| **Administración Visual de Brokers y Tópicos** | `Kafka-UI` | `rabbitmq_management` + `rabbitmq_stream_management` (`:15672`), mostrando streams, offsets, mensajes acumulados y consumidores activos | Consola unificada para AMQP + Streams |
| **Log Inmutable y Replay por Offset** | Tópicos Kafka con `offset` | Colas tipo `stream` (`x-queue-type: stream`, retención `200–500 MB` / `7 días`): `rednorte.laboratorio.resultados`, `rednorte.triage.escalamientos`, `rednorte.eventos.hospitalarios` | Lectura no destructiva con `OffsetSpecification.first()` y `OffsetSpecification.next()` |
| **Productores y Consumidores** | Kafka Producer / Consumer (`10%`) | `HospitalStreamProducer` (`RabbitStreamTemplate`) + `LaboratorioStreamConsumer` + `HospitalMetricsAggregatorService` | Integración nativa `spring-rabbit-stream` + WebSocket STOMP |
| **Microservicio Administrador de Tópicos/Streams** | Admin REST de tópicos y configs (`5%`) | `StreamAdminController` + `StreamAdminServiceImpl` (`/api/admin/streams` y `/api/admin/streaming/topics`) | `GET` listar, `POST` crear, `GET/{name}` offsets, `PUT/{name}/config` retención dinámica y `DELETE/{name}` |

---

## 2. Evaluación Punto por Punto de los 12 Indicadores (100%)

### Indicador 1 (11%) — Backend completo, compila y pasa todas las pruebas
- **Código fuente:** [pom.xml](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/pom.xml) (Spring Boot 3.5.0, Java 17, 93 archivos fuente compilados).
- **Pruebas unitarias y WebMvc:**
  - [AuthServiceApplicationTests.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/test/java/cl/duoc/rednorte/auth_service/AuthServiceApplicationTests.java) (`contextLoads` bajo perfil `test` con H2 en memoria en [application-test.yml](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/resources/application-test.yml)).
  - [SecurityAndRbacIntegrationTest.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/test/java/cl/duoc/rednorte/security/SecurityAndRbacIntegrationTest.java) (6 pruebas de autorización RBAC y rechazo 401/403).
  - [AdminMessagingAndStreamsTest.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/test/java/cl/duoc/rednorte/admin/AdminMessagingAndStreamsTest.java) (5 pruebas de Admin Exchanges/Bindings, Admin Streams CRUD+Config y `DeadLetterQueueConsumer`).
- **Resultado verificado (`mvn clean test`):** `Tests run: 12, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`).

### Indicador 2 (9%) — Frontend completo, modular, compila y ejecuta vistas
- **Código fuente:** Angular 21.2.0 modular en [src/app/](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/Frontend/src/app/app.routes.ts), servido vía Nginx en [nginx.conf](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/Frontend/nginx.conf).
- **Resultado verificado:**
  - `npx ng test --watch=false`: **4 test files passed, 6 tests passed** (`app.spec.ts`, `auth.guard.spec.ts`, `login.spec.ts`, `dashboard.spec.ts`).
  - `npm run build` (`ng build`): `Application bundle generation complete` (`dist/frontend-clinica`, 0 errores).

### Indicador 3 (6%) — Integración Frontend con IDaaS (login + JWT en llamadas)
- **Configuración IDaaS:** Tenant `rednorte-c4b1e` en [firebase.config.ts](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/Frontend/src/app/firebase.config.ts#L5-L20).
- **Flujo de login:** [login.ts](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/Frontend/src/app/login/login.ts#L78-L120) autentica mediante `signInWithEmailAndPassword` de Firebase Auth y realiza intercambio de token con `/api/auth/firebase-login` (+ 2FA OTP cuando aplica).
- **Inyección JWT:** [auth.interceptor.ts](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/Frontend/src/app/auth.interceptor.ts#L3-L25) adjunta automáticamente `Authorization: Bearer <token>` hacia `/api/**` (enrutado *Same-Origin* por [nginx.conf](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/Frontend/nginx.conf#L25-L38) y [environment.ts](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/Frontend/src/environments/environment.ts#L6-L8)).

### Indicador 4 (6%) — Integración Backend con IDaaS (valida JWT y controla acceso)
- **Validación ID Token Firebase:** [AuthController.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/controller/AuthController.java#L57-L105) verifica criptográficamente el `idToken` mediante `FirebaseAuth.getInstance().verifyIdToken(idToken)` ([FirebaseConfig.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/FirebaseConfig.java#L15-L38)).
- **Filtro JWT y Seguridad:** [JwtAuthenticationFilter.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/JwtAuthenticationFilter.java#L41-L79), [JwtTokenProvider.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/JwtTokenProvider.java#L43-L128) y [SecurityConfig.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/SecurityConfig.java#L43-L59).
- **Verificación en vivo:** Petición sin JWT a `/api/pacientes` rechazada con `HTTP 403`; con JWT válido responde `HTTP 200`.

### Indicador 5 (6%) — Integración Backend con Base de Datos Cloud (entidades, repositorios y CRUD)
- **Configuración BD:** [application.properties](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/resources/application.properties#L14-L50) configura `SPRING_DATASOURCE_URL` (MySQL 8.0 `db_pacientes` / cloud env vars) y `firebase.database.url`.
- **Operaciones CRUD:** Controladores y servicios JPA como [PacienteController.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/paciente/controller/PacienteController.java#L22-L100) y [TriageController.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/triage/controller/TriageController.java).

### Indicador 6 (8%) — Clúster RabbitMQ en Docker Compose
- **Definición de infraestructura:** [docker-compose.yml](file:///DATA/Documents/RedNorte/docker-compose.yml#L33-L79) (nodos `rabbitmq1` y `rabbitmq2`) + paquete autocontenido [docker-compose.rabbitmq-streams-cluster.yml](file:///DATA/Documents/RedNorte/Cloud_trasnv/infra/docker-compose.rabbitmq-streams-cluster.yml) con [rabbitmq.conf](file:///DATA/Documents/RedNorte/Cloud_trasnv/infra/rabbitmq_config/rabbitmq.conf) y [enabled_plugins](file:///DATA/Documents/RedNorte/Cloud_trasnv/infra/rabbitmq_config/enabled_plugins).
- **Verificación en vivo:** `running_nodes`: `['rabbit@rabbitmq1', 'rabbit@rabbitmq2']`.

### Indicador 7 (12%) — Microservicios producen y consumen mensajes en colas RabbitMQ
- **Topología centralizada:** [RabbitMQConfig.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java#L17-L179) declara constantes, 5 exchanges (`Topic`, `Fanout`, `Direct` DLX), 8 colas durables y 8 bindings con `AcknowledgeMode.MANUAL`.
- **Productores y Consumidores:** Paquete `producer/` (`AuditLogProducer`, `FarmaciaEventProducer`, `NotificationProducer`, `TriageEventProducer`) y paquete `consumer/` (`AuditLogConsumer`, `DocumentosPdfConsumer`, `EmailNotificationConsumer`, `FarmaciaDispensacionConsumer`, `FarmaciaStockConsumer`, `TriageAlertConsumer`).

### Indicador 8 (6%) — Registro de mensajes no entregados desde DLQ
- **Consumidor DLQ activo:** [DeadLetterQueueConsumer.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/DeadLetterQueueConsumer.java#L31-L83) con `@RabbitListener(queues = RabbitMQConfig.QUEUE_NOTIF_DLQ, containerFactory = "rabbitListenerContainerFactory")`, lectura de cabeceras `x-death` (`reason`, `queue`, `count`), logging estructurado (`🛡️ [DEAD LETTER MONITOR]`), `channel.basicAck(deliveryTag, false)` y buffer de auditoría en memoria expuesto en `GET /api/admin/queues/dlq/logs`.
- **Verificación en vivo:** Al desplegar, consumió y registró los 31 mensajes acumulados en `queue.notificaciones.email.dlq` dejando `consumers=1, messages=0`.

### Indicador 9 (6%) — Microservicio Administrador de RabbitMQ (colas, exchanges, bindings + eliminación)
- **Controladores y Servicios:**
  - [RabbitAdminController.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/controller/RabbitAdminController.java#L26-L141): `POST /api/admin/queues`, `GET /api/admin/queues/{name}`, `DELETE /api/admin/queues/{name}`, `POST /api/admin/queues/{name}/purge`, `GET /api/admin/queues/dlq/logs`.
  - [RabbitTopologyAdminController.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/controller/RabbitTopologyAdminController.java#L28-L110): `POST /api/admin/exchanges`, `DELETE /api/admin/exchanges/{name}`, `POST /api/admin/bindings`, `DELETE /api/admin/bindings`.
  - [RabbitAdminServiceImpl.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/service/RabbitAdminServiceImpl.java#L26-L224) y [RabbitAdminExceptionHandler.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/exception/RabbitAdminExceptionHandler.java#L20-L84).
- **Verificación en vivo:** Ciclo completo `POST` exchange/cola/binding → validación `400` → `GET` → `DELETE` binding/cola/exchange ejecutado en `./verificar_eft.sh` con todos los pasos en `PASS`.

### Indicador 10 (15%) — Arquitectura Streaming en Docker Compose + UI de Administración
- **Implementación:** Clúster RabbitMQ 3.13 HA (2 nodos `rabbit@rabbitmq1`, `rabbit@rabbitmq2`) con plugins `rabbitmq_stream` (puerto binario `5552`) y `rabbitmq_stream_management` (UI web en `:15672`).
- **Compose autocontenido:** [docker-compose.rabbitmq-streams-cluster.yml](file:///DATA/Documents/RedNorte/Cloud_trasnv/infra/docker-compose.rabbitmq-streams-cluster.yml), validado con `docker compose config -q`.

### Indicador 11 (10%) — Microservicios producen y consumen eventos en Streams/Tópicos
- **Configuración de Streams:** [RabbitStreamConfig.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitStreamConfig.java#L18-L109) declara `Environment` (`:5552`), 3 `RabbitStreamTemplate` y 3 streams durables (`rednorte.laboratorio.resultados`, `rednorte.triage.escalamientos`, `rednorte.eventos.hospitalarios`).
- **Productor y Consumidores:**
  - [HospitalStreamProducer.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/streaming/service/HospitalStreamProducer.java#L22-L129)
  - [LaboratorioStreamConsumer.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/streaming/service/LaboratorioStreamConsumer.java#L29-L112) (`OffsetSpecification.next()` + replay desde `OffsetSpecification.first()` vía `/api/laboratorio/replay`)
  - [HospitalMetricsAggregatorService.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/streaming/service/HospitalMetricsAggregatorService.java#L34-L106) (`OffsetSpecification.first()` reconstruyendo proyecciones en memoria al arranque)
  - [LaboratorioStreamingController.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/streaming/controller/LaboratorioStreamingController.java#L29-L160)

### Indicador 12 (5%) — Microservicio Administrador de Streams/Tópicos y Configuraciones
- **Controlador REST:** [StreamAdminController.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/controller/StreamAdminController.java#L28-L112) en `/api/admin/streams` y `/api/admin/streaming/topics`:
  - `GET` lista streams activos del clúster.
  - `POST` crea un stream con validación (`CreateStreamRequestDTO`: `maxLengthBytes`, `maxAgeSeconds`, `maxSegmentSizeBytes`).
  - `GET /{name}` consulta estado, `firstOffset`, `committedChunkId`, `messageCount` y `consumerCount`.
  - `PUT /{name}/config` modifica parámetros de retención dinámicamente mediante políticas en RabbitMQ Management API (`UpdateStreamConfigRequestDTO`).
  - `DELETE /{name}` elimina el stream del clúster y limpia su política asociada.
- **Servicio e Implementación:** [StreamAdminService.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/service/StreamAdminService.java) y [StreamAdminServiceImpl.java](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/service/StreamAdminServiceImpl.java).

---

## 3. Evidencia de Verificación Ejecutada (2026-12-12)

- **Backend (`mvn clean test`):** `12 tests, 0 failures, 0 errors, 0 skipped` (`BUILD SUCCESS`).
- **Frontend (`ng test --watch=false`):** `4 test files, 6 tests passed`.
- **Frontend (`ng build`):** `Application bundle generation complete` (`dist/frontend-clinica`).
- **Suite en vivo (`./Cloud_trasnv/verificar_eft.sh`):** **`24 PASSED | 0 FAILED`** (ver detalle completo en [evidencia_verificacion.log](./evidencia_verificacion.log)).
