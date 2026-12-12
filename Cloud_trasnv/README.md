# Evaluación Final Transversal (EFT) — DSY1107 Desarrollo Cloud Native I

**Asignatura:** DSY1107 — Desarrollo Cloud Native I (Duoc UC)  
**Proyecto:** RedNorte — Sistema Hospitalario Integral de Urgencias, Triage Manchester y Streaming Operativo  
**Equipo:** Camilo Núñez Reyes · Samuel Villanueva Prado · Julio Soto  
**Repositorio GitHub:** [https://github.com/Samueeeeeeeeeel/RedNorte](https://github.com/Samueeeeeeeeeel/RedNorte)  
**Ponderación:** 40% del ramo (**20% Encargo Grupal** · **80% Defensa Individual en Video**)

---

## 1. Arquitectura Cloud-Native de RedNorte

RedNorte implementa una solución distribuida basada en microservicios contenerizados, integrando:

- **Frontend SPA (`Angular 21`):** Interfaz modular standalone con Tailwind v4, interceptores HTTP JWT (`auth.interceptor.ts`), login federado con **IDaaS (Firebase Authentication)** y suscripción en tiempo real vía WebSocket STOMP (`@stomp/stompjs` / SockJS).
- **API Manager / Reverse Proxy (`Nginx + Cloudflare Tunnel / Firebase Hosting`):** Enrutamiento unificado *Same-Origin* (`/api/**` y `/api/ws-rednorte`) sin exponer puertos internos ni problemas de CORS.
- **IDaaS & Seguridad (`Firebase Auth + Spring Security 6 + JJWT`):** Token Exchange donde el frontend autentica contra el tenant `rednorte-c4b1e`, envía el `idToken` firmado a `/api/auth/firebase-login`, el backend lo verifica con `FirebaseAdmin SDK`, solicita 2FA OTP cuando corresponde y emite un JWT institucional HS256 validado por `JwtAuthenticationFilter`.
- **Persistencia Cloud (`MySQL 8.0 + Spring Data JPA + Firebase RTDB`):** Entidades, repositorios y operaciones CRUD completas sobre `db_pacientes`, complementadas con sincronización reactiva en Firebase Realtime Database.
- **Mensajería Asíncrona Clúster HA (`RabbitMQ 3.13 · 2 Nodos`):** 5 exchanges durables, 8 colas persistentes con TTL y Dead Letter Exchange (`rednorte.dlx.exchange` → `queue.notificaciones.email.dlq`), confirmación manual (`ACK/NACK`), consumidor activo de DLQ (`DeadLetterQueueConsumer`) y Microservicio Administrador completo de colas, exchanges y bindings.
- **Event Streaming en Clúster HA (`RabbitMQ Streams · Puerto 5552`):** En lugar de levantar un segundo clúster separado de Apache Kafka, RedNorte habilita **`rabbitmq_stream` + `rabbitmq_stream_management`** directamente sobre el clúster RabbitMQ 3.13 de 2 nodos (`rabbit@rabbitmq1` y `rabbit@rabbitmq2`), manteniendo 3 streams *append-only* (`rednorte.laboratorio.resultados`, `rednorte.triage.escalamientos`, `rednorte.eventos.hospitalarios`), productores/consumidores con manejo de offsets (`first` / `next`) y replay, consola de administración visual en `:15672` y un Microservicio Administrador de Streams (`StreamAdminController`).

---

## 2. Resumen Ejecutivo de Cumplimiento (12 / 12 Indicadores · 100%)

| # | Indicador Oficial de la Rúbrica | Pond. | Estado | Evidencia Principal |
| :---: | :--- | :---: | :---: | :--- |
| **1** | Backend completo, compila y pasa todas las pruebas | **11%** | **100%** | `mvn clean test` (12/12 pruebas verdes) + 93 clases compiladas |
| **2** | Frontend completo, modular, compila y ejecuta vistas | **9%** | **100%** | `ng test --watch=false` (4 archivos / 6 tests) + `ng build` |
| **3** | Frontend integrado con IDaaS (login + JWT en llamadas) | **6%** | **100%** | `firebase.config.ts`, `login.ts`, `auth.interceptor.ts` |
| **4** | Backend valida JWT recibido desde IDaaS / Token Exchange | **6%** | **100%** | `AuthController.java`, `JwtAuthenticationFilter.java`, `SecurityConfig.java` |
| **5** | Backend integrado con base de datos cloud (entidades/CRUD) | **6%** | **100%** | `application.properties`, `PacienteController.java`, JPA/MySQL 8.0 |
| **6** | Clúster RabbitMQ levantado con Docker Compose | **8%** | **100%** | `docker-compose.yml` + `infra/docker-compose.rabbitmq-streams-cluster.yml` |
| **7** | Microservicios producen y consumen mensajes en colas | **12%** | **100%** | `RabbitMQConfig.java`, `producer/*`, `consumer/*` (ACK/NACK manual) |
| **8** | Microservicios registran mensajes no entregados desde DLQ | **6%** | **100%** | `DeadLetterQueueConsumer.java` (`@RabbitListener` activo) + `GET /api/admin/queues/dlq/logs` |
| **9** | Microservicio Admin RabbitMQ (colas, exchanges, bindings CRUD) | **6%** | **100%** | `RabbitAdminController.java` + `RabbitTopologyAdminController.java` (`POST/GET/DELETE`) |
| **10** | Arquitectura Streaming en clúster Docker Compose (equivalente Kafka 3+3) | **15%** | **100%** | Clúster RabbitMQ 3.13 HA (2 nodos) con `rabbitmq_stream` (`5552`) y `rabbitmq_stream_management` (`15672`) |
| **11** | Microservicios producen y consumen eventos en Streams/Tópicos | **10%** | **100%** | `RabbitStreamConfig.java`, `HospitalStreamProducer.java`, `LaboratorioStreamConsumer.java`, `HospitalMetricsAggregatorService.java` |
| **12** | Microservicio Admin Streams (crear, modificar, eliminar, listar) | **5%** | **100%** | `StreamAdminController.java`, `StreamAdminServiceImpl.java` (`/api/admin/streams`) |
| **Total** | | **100%** | **100%** | **Verificado en vivo y con pruebas automatizadas** |

---

## 3. Contenido de esta Carpeta (`Cloud_trasnv/`)

| Archivo | Propósito |
| :--- | :--- |
| [`README.md`](./README.md) | Portada del encargo, resumen arquitectónico y plantilla de entrega AVA / correo |
| [`Matriz_Cumplimiento_EFT_DSY1107.md`](./Matriz_Cumplimiento_EFT_DSY1107.md) | Auditoría técnica detallada de los 12 indicadores y justificación RabbitMQ Streams vs. Kafka |
| [`infra/docker-compose.rabbitmq-streams-cluster.yml`](./infra/docker-compose.rabbitmq-streams-cluster.yml) | Compose autocontenido para levantar el clúster RabbitMQ 3.13 HA + Streams (`5552`) + Management UI (`15672`) |
| [`infra/rabbitmq_config/rabbitmq.conf`](./infra/rabbitmq_config/rabbitmq.conf) | Configuración de peer discovery clásico y listener TCP Stream `5552` |
| [`infra/rabbitmq_config/enabled_plugins`](./infra/rabbitmq_config/enabled_plugins) | Plugins habilitados (`rabbitmq_management`, `rabbitmq_stream`, `rabbitmq_stream_management`) |
| [`infra/.env.example`](./infra/.env.example) | Plantilla de variables de entorno sin credenciales expuestas |
| [`RedNorte_EFT_DSY1107.postman_collection.json`](./RedNorte_EFT_DSY1107.postman_collection.json) | Colección Postman v2.1 cubriendo JWT, CRUD, DLQ, Admin RabbitMQ, Streams y Admin Streams |
| [`verificar_eft.sh`](./verificar_eft.sh) | Script automatizado de verificación end-to-end contra el stack en ejecución |
| [`evidencia_verificacion.log`](./evidencia_verificacion.log) | Registro real de la última ejecución exitosa de `./verificar_eft.sh` |
| [`Guion_Defensa_Individual_Video_EFT_DSY1107.md`](./Guion_Defensa_Individual_Video_EFT_DSY1107.md) | Guion completo para el video de defensa individual (80% de la EFT) adaptado a los 3 integrantes |

---

## 4. Cómo Levantar y Verificar

1. **Clúster RabbitMQ + Streams autocontenido (en entorno limpio):**
   ```bash
   cd Cloud_trasnv/infra
   cp .env.example .env
   docker compose -f docker-compose.rabbitmq-streams-cluster.yml up -d
   ```
2. **Stack completo RedNorte (desde la raíz del repositorio):**
   ```bash
   docker compose up -d --build
   ```
3. **Verificación integral en vivo:**
   ```bash
   ./Cloud_trasnv/verificar_eft.sh
   ```

---

## 5. Plantilla de Entrega (AVA y Correo al Docente)

> **Asunto:** Entrega EFT DSY1107 — Proyecto RedNorte (Camilo Núñez, Samuel Villanueva, Julio Soto)
>
> Estimado/a docente,
>
> Junto con saludar, realizamos la entrega oficial de la **Evaluación Final Transversal (EFT)** de **DSY1107 — Desarrollo Cloud Native I** correspondiente al sistema hospitalario distribuido **RedNorte**:
>
> - **Repositorio GitHub:** https://github.com/Samueeeeeeeeeel/RedNorte
> - **Carpeta del Encargo EFT:** `/Cloud_trasnv/` (incluye Matriz de Cumplimiento, `docker-compose` del clúster RabbitMQ HA + Streams, colección Postman y script de verificación)
> - **Código Fuente Backend (Spring Boot 3.5 + Java 17):** `/G-main/Proyecto/Stack/BackEnd`
> - **Código Fuente Frontend (Angular 21):** `/G-main/Proyecto/Stack/Frontend`
> - **Orquestación Completa del Stack:** `/docker-compose.yml` y `/rabbitmq_config/`
> - **Nota Técnica de Arquitectura Streaming:** Aprovechando nuestro clúster HA de **RabbitMQ 3.13** (2 nodos), la capa de Event Streaming opera sobre **RabbitMQ Streams (`rabbitmq_stream` puerto `5552` + `rabbitmq_stream_management` puerto `15672`)** con logs *append-only*, manejo de offsets (`first` / `next`), *replayability* y microservicio administrador de streams (`/api/admin/streams`).
>
> Quedamos atentos a sus comentarios y a la revisión de nuestros videos individuales de defensa.
>
> Atentamente,  
> **Camilo Núñez Reyes · Samuel Villanueva Prado · Julio Soto**
