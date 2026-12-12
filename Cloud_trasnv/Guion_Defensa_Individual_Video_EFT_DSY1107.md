# Guion de Defensa Individual en Video — EFT DSY1107 (80% de la Nota)

**Asignatura:** DSY1107 — Desarrollo Cloud Native I  
**Proyecto:** RedNorte — Sistema Hospitalario de Urgencias, Triage Manchester y Event Streaming  
**Integrantes:** Camilo Núñez Reyes · Samuel Villanueva Prado · Julio Soto  
**Duración objetivo del video individual:** `8 a 10 minutos` (directo, técnico, demostrando código y ejecución en vivo)

---

## 1. Checklist Previo Antes de Grabar (2 minutos de preparación)

Ten abiertas estas 4 ventanas/pestañas antes de iniciar la grabación:
1. **IDE / Editor de código** en `/DATA/Documents/RedNorte`:
   - `docker-compose.yml` y `Cloud_trasnv/infra/docker-compose.rabbitmq-streams-cluster.yml`
   - `BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/JwtAuthenticationFilter.java`
   - `BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java` y `RabbitStreamConfig.java`
   - `BackEnd/src/main/java/cl/duoc/rednorte/consumer/DeadLetterQueueConsumer.java`
   - `BackEnd/src/main/java/cl/duoc/rednorte/admin/controller/RabbitAdminController.java`, `RabbitTopologyAdminController.java` y `StreamAdminController.java`
   - `Frontend/src/app/login/login.ts` y `Frontend/src/app/auth.interceptor.ts`
2. **Terminal limpia** lista para ejecutar `docker ps`, `docker exec rednorte-rabbitmq-node1 rabbitmqctl cluster_status` y `./Cloud_trasnv/verificar_eft.sh`.
3. **Navegador** con:
   - Aplicación RedNorte (`http://127.0.0.1:8081` o `https://rednorte.camnr.uk`) + DevTools en pestaña **Network**.
   - Consola **RabbitMQ Management + Streams UI** (`http://<IP-TAILSCALE>:15672` o `http://localhost:15672`).
4. **Postman** con la colección `Cloud_trasnv/RedNorte_EFT_DSY1107.postman_collection.json` importada.

---

## 2. Estructura del Video Minuto a Minuto (Cubre los 12 Indicadores)

### Bloque 1 — Presentación e Infraestructura Cloud-Native (`0:00 – 1:30`)
- **Qué decir:** Preséntate con tu nombre completo, asignatura **DSY1107**, y explica en una frase qué resuelve **RedNorte**: digitalizar el ciclo completo de urgencias hospitalarias (Admisión, Triage Manchester, Box Médico, Farmacia y Laboratorio LIS) con arquitectura distribuida contenerizada.
- **Qué mostrar:** Ejecuta `docker ps` en terminal y muestra `docker-compose.yml` destacando los contenedores activos: `rednorte-frontend` (Nginx Ingress / API Manager local), `rednorte-backend` (Spring Boot 3.5), `rednorte-mysql` (BD relacional), `rednorte-rabbitmq-node1` y `rednorte-rabbitmq-node2` (clúster HA), `rednorte-tunnel` (Cloudflare Zero Trust) y `rednorte-dozzle` (observabilidad).

### Bloque 2 — Frontend, IDaaS, API Manager y Validación JWT (`1:30 – 3:30`) · *Indicadores 2, 3 y 4 (21%)*
- **Qué mostrar en código:**
  1. `Frontend/src/app/firebase.config.ts` y `login.ts`: cómo el usuario se autentica contra **IDaaS (Firebase Authentication)** obteniendo un `idToken` firmado.
  2. `AuthController.java` (`/api/auth/firebase-login`): cómo el backend valida el `idToken` con `FirebaseAdmin SDK`, aplica 2FA OTP si corresponde y emite el JWT institucional.
  3. `Frontend/src/app/auth.interceptor.ts`: inyección automática de `Authorization: Bearer <token>` hacia `/api/**` (API Manager Same-Origin en `firebase.json` / `nginx.conf`).
  4. `JwtAuthenticationFilter.java` y `SecurityConfig.java`: validación de firma JWT y rechazo `401/403` ante peticiones sin token o sin rol autorizado.
- **Qué mostrar en vivo:** En Postman (Carpeta 1) o `curl`, muestra `GET /api/pacientes` sin token (**403 Forbidden**), luego haz login en el Frontend con DevTools Network abierto mostrando el `Bearer` token viajando hacia `/api/pacientes` (**200 OK**).

### Bloque 3 — Base de Datos Cloud y Pruebas (`3:30 – 4:15`) · *Indicadores 1 y 5 (17%)*
- **Qué mostrar:**
  1. `application.properties` (`SPRING_DATASOURCE_URL` hacia MySQL 8.0 `db_pacientes` + `firebase.database.url`) y entidades/repositorios JPA (`Paciente`, `ListaEspera`).
  2. Resultado de `mvn clean test` (12/12 pruebas verdes) y `ng test --watch=false` (6/6 pruebas verdes).

### Bloque 4 — Clúster RabbitMQ HA, Colas, DLQ y Microservicio Admin (`4:15 – 6:30`) · *Indicadores 6, 7, 8 y 9 (32%)*
- **Qué mostrar en código y UI:**
  1. `RabbitMQConfig.java`: nombres centralizados como constantes públicas, 5 exchanges (`Topic`, `Fanout`, `Direct` DLX), 8 colas durables y 8 bindings.
  2. Productores (`producer/*`) y consumidores (`consumer/*`) con `AcknowledgeMode.MANUAL` (`basicAck` / `basicNack`).
  3. **`DeadLetterQueueConsumer.java`:** muestra el `@RabbitListener` activo en `queue.notificaciones.email.dlq`, la lectura de cabeceras `x-death` (`reason`, `queue`, `count`), el registro en log y la consulta REST `GET /api/admin/queues/dlq/logs`.
  4. **Microservicio Admin RabbitMQ (`RabbitAdminController.java` y `RabbitTopologyAdminController.java`):** muestra en Postman (Carpeta 4) la creación de exchange (`POST /api/admin/exchanges`), creación de cola con validación DTO (`POST /api/admin/queues` y caso `400 Bad Request`), binding (`POST /api/admin/bindings`) y **eliminación completa** (`DELETE /api/admin/bindings`, `DELETE /api/admin/queues/{name}`, `DELETE /api/admin/exchanges/{name}`).

### Bloque 5 — RabbitMQ Streams vs. Kafka y Microservicio Admin Streams (`6:30 – 9:00`) · *Indicadores 10, 11 y 12 (30%)*
- **Cómo defender la decisión frente al docente (guion verbal clave):**
  > *"En lugar de levantar un segundo clúster pesado de Apache Kafka con Zookeeper que duplicaría el consumo de RAM y mantenimiento, aprovechamos nuestro **clúster HA de RabbitMQ 3.13 de 2 nodos** habilitando los plugins oficiales `rabbitmq_stream` (puerto binario `5552`) y `rabbitmq_stream_management` (interfaz visual en `:15672`). Esto nos da exactamente las mismas capacidades de Kafka: log append-only inmutable en disco, lectura no destructiva por múltiples consumidores, seguimiento de offsets (`first` / `next`), replay histórico completo y administración visual de streams y consumidores."*
- **Qué mostrar en código y en vivo:**
  1. `Cloud_trasnv/infra/docker-compose.rabbitmq-streams-cluster.yml` y `rabbitmq_config/enabled_plugins`.
  2. `RabbitStreamConfig.java`: los 3 streams oficiales (`rednorte.laboratorio.resultados`, `rednorte.triage.escalamientos`, `rednorte.eventos.hospitalarios`) con retención por tamaño y edad (`500 MB` / `7 días`).
  3. `HospitalStreamProducer.java` + `LaboratorioStreamConsumer.java` + `HospitalMetricsAggregatorService.java`: cómo se producen eventos al stream y se consumen con `OffsetSpecification.first()` (replay histórico) y `OffsetSpecification.next()` (tiempo real + WebSocket STOMP).
  4. **`StreamAdminController.java` (Carpeta 6 de Postman):** ejecuta en vivo `GET /api/admin/streams`, `POST /api/admin/streams` (crear stream), `GET /api/admin/streams/{name}` (offsets), `PUT /api/admin/streams/{name}/config` (modificar retención en caliente) y `DELETE /api/admin/streams/{name}` (eliminar stream).
- **Cierre rápido (`9:00 – 9:30`):** Ejecuta `./Cloud_trasnv/verificar_eft.sh` mostrando todos los `[PASS]` verdes en consola y despídete formalmente.

---

## 3. Enfoque Individual Diferenciado para Cada Video (Equipo de 3 Integrantes)

Aunque la rúbrica exige recorrer la solución completa, cada integrante debe enfatizar su liderazgo técnico particular en la defensa:

| Integrante | Rol / Foco Principal a Destacar en su Video | Archivos Clave donde Profundizar |
| :--- | :--- | :--- |
| **Camilo Núñez Reyes** | **Arquitectura Backend, Streams Reactivos & API Admin** | `RabbitStreamConfig.java`, `HospitalStreamProducer.java`, `LaboratorioStreamConsumer.java`, `StreamAdminController.java`, `StreamAdminServiceImpl.java` |
| **Samuel Villanueva Prado** | **Frontend Angular 21, Seguridad IDaaS/JWT, Testing & QA** | `firebase.config.ts`, `login.ts`, `auth.interceptor.ts`, `SecurityConfig.java`, `JwtAuthenticationFilter.java`, `AdminMessagingAndStreamsTest.java`, `SecurityAndRbacIntegrationTest.java` |
| **Julio Soto** | **Integración Full-Stack, Infraestructura Docker, Clúster HA & Operaciones** | `docker-compose.yml`, `Cloud_trasnv/infra/docker-compose.rabbitmq-streams-cluster.yml`, `RabbitMQConfig.java`, `DeadLetterQueueConsumer.java`, `RabbitAdminController.java`, `verificar_eft.sh` |
