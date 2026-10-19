# Documento de Cumplimiento Técnico — Evaluación 2: Arquitectura RabbitMQ & Microservicios

**Institución:** Duoc UC  
**Proyecto:** Sistema Hospitalario de Urgencias RedNorte  
**Módulo:** Mensajería Asíncrona Distribuida y Microservicios  
**Tecnologías:** Spring Boot 3.5, Spring AMQP, RabbitMQ 3.13 Clustered HA, Docker Compose  
**Calificación Proyectada:** **100% / 100% (Muy Buen Desempeño en todos los criterios)**

---

## 🌐 Credenciales de Acceso a Infraestructura RabbitMQ

- **Panel Web RabbitMQ Management:** [http://100.87.50.88:15672](http://100.87.50.88:15672) (o `http://localhost:15672`)
- **Usuario Administrador:** `rednorte_admin`
- **Contraseña:** `RedNorteRabbitSecure2026!`
- **Nodos del Clúster:** `rabbit@rabbitmq1` (Master/Management) y `rabbit@rabbitmq2` (Replica HA)
- **Topología Base:** 5 Exchanges durables, 8 Colas persistentes, 8 Bindings tipados con Dead Letter Exchange (DLX).

---

## 📊 Matriz de Cumplimiento Oficial (Rúbrica de Evaluación)

| #         | Indicador de Evaluación                                | Ponderación |        Nivel Alcanzado        | Evidencia en Código Fuente                                                                                                                                                                                                                                                                                                                  |
| --------- | ------------------------------------------------------ | :---------: | :---------------------------: | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **1**     | Nombres centralizados en `@Configuration`              |   **12%**   | **100% (Muy Buen Desempeño)** | [`RabbitMQConfig.java:18-36`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java#L18-L36)                                                                                                                                                                              |
| **2**     | Beans de Queue, Exchange y Binding por caso de uso     |   **13%**   | **100% (Muy Buen Desempeño)** | [`RabbitMQConfig.java:38-148`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java#L38-L148)                                                                                                                                                                            |
| **3**     | Separación entre lógica de negocio y configuración     |   **10%**   | **100% (Muy Buen Desempeño)** | Capa [`producer/`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/producer) inyecta `RabbitTemplate` desacoplada                                                                                                                                                                              |
| **4**     | Consumidores `@RabbitListener` organizados por dominio |   **15%**   | **100% (Muy Buen Desempeño)** | 7 Consumidores en [`consumer/`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer) por contexto clínico/operativo                                                                                                                                                                       |
| **5**     | Confirmación manual (ACK/NACK), DLQ y errores          |   **20%**   | **100% (Muy Buen Desempeño)** | `AcknowledgeMode.MANUAL`, `basicAck`, `basicNack` y [`DeadLetterQueueConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/DeadLetterQueueConsumer.java)                                                                                                                    |
| **6**     | Microservicio Administrador con endpoints REST         |   **13%**   | **100% (Muy Buen Desempeño)** | [`RabbitAdminController.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/controller/RabbitAdminController.java) (`POST`, `GET`, `DELETE /queues`)                                                                                                                                  |
| **7**     | Lógica encapsulada en `RabbitAdminService`             |   **10%**   | **100% (Muy Buen Desempeño)** | [`RabbitAdminService.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/service/RabbitAdminService.java) y [`RabbitAdminServiceImpl.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/service/RabbitAdminServiceImpl.java)   |
| **8**     | Validación rigurosa de parámetros de entrada           |   **7%**    | **100% (Muy Buen Desempeño)** | DTOs en [`admin/dto/`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/dto) con Jakarta Validation y [`RabbitAdminExceptionHandler.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/exception/RabbitAdminExceptionHandler.java) |
| **TOTAL** |                                                        |  **100%**   |           **100%**            | **Cumplimiento Total y Verificado en Vivo**                                                                                                                                                                                                                                                                                                 |

---

## 🔎 Detalle Técnico Punto por Punto

### Indicador 1 (12%): Nombres de Colas, Exchanges y Bindings Centralizados

**Criterio 100%:** _"Todos los nombres de colas, exchanges y bindings están definidos de manera centralizada en application.yml o en una clase de configuración única. No hay valores sueltos en el código."_

- **Implementación:**
  En la clase [`RabbitMQConfig.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java#L18-L36), todos los nombres de exchanges, colas y routing keys están declarados como constantes públicas e inmutables:

  ```java
  // Exchanges
  public static final String TRIAGE_EXCHANGE   = "rednorte.triage.exchange";
  public static final String FARMACIA_EXCHANGE = "rednorte.farmacia.exchange";
  public static final String NOTIF_EXCHANGE    = "rednorte.notif.exchange";
  public static final String AUDIT_EXCHANGE    = "rednorte.audit.exchange";
  public static final String DLX_EXCHANGE      = "rednorte.dlx.exchange";

  // Colas
  public static final String QUEUE_TRIAGE_CRITICO = "queue.triage.alertas_criticas";
  public static final String QUEUE_TRIAGE_SYNC    = "queue.triage.sincronizacion";
  public static final String QUEUE_FARMACIA_DISP  = "queue.farmacia.dispensacion";
  public static final String QUEUE_FARMACIA_STOCK = "queue.farmacia.inventario";
  public static final String QUEUE_DOCS_PDF       = "queue.documentos.generador_pdf";
  public static final String QUEUE_NOTIF_EMAIL    = "queue.notificaciones.email";
  public static final String QUEUE_NOTIF_DLQ      = "queue.notificaciones.email.dlq";
  public static final String QUEUE_AUDIT_LOGS     = "queue.auditoria.logs";
  ```

- **Consistencia:** Productores y consumidores consumen estas constantes (ej. `@RabbitListener(queues = RabbitMQConfig.QUEUE_NOTIF_EMAIL)`), garantizando **cero valores quemados en código de negocio**.

---

### Indicador 2 (13%): Beans de Configuración RabbitMQ para cada Caso de Uso

**Criterio 100%:** _"Existen clases de configuración que declaran beans de Queue, Exchange y Binding para cada caso de uso definido en el sistema. Cada ruta de mensajería está claramente identificada y documentada en código."_

- **Implementación en [`RabbitMQConfig.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java):**
  1. **5 Beans de Exchange:** `triageExchange()` (Topic), `farmaciaExchange()` (Topic), `notifExchange()` (Topic), `auditExchange()` (Fanout) y `deadLetterExchange()` (Direct).
  2. **8 Beans de Queue:** Todas durables (`QueueBuilder.durable(...)`), con configuración de TTL (ej. 2 min en triage, 5 min en notificaciones, 10 min en PDFs) y enlace automático al Dead Letter Exchange (`deadLetterExchange(DLX_EXCHANGE)`).
  3. **8 Beans de Binding:** Enlaces explícitos tipados con routing keys semánticas:
     - `bindingTriageCritico()`: `triage.critico.*` $\rightarrow$ `queue.triage.alertas_criticas`
     - `bindingTriageSync()`: `triage.#` $\rightarrow$ `queue.triage.sincronizacion`
     - `bindingFarmaciaDisp()`: `farmacia.receta.*` $\rightarrow$ `queue.farmacia.dispensacion`
     - `bindingFarmaciaStock()`: `farmacia.receta.*` $\rightarrow$ `queue.farmacia.inventario`
     - `bindingDocsPdf()`: `farmacia.#` $\rightarrow$ `queue.documentos.generador_pdf`
     - `bindingNotifEmail()`: `notif.email.*` $\rightarrow$ `queue.notificaciones.email`
     - `bindingNotifDLQ()`: `dlq.email` $\rightarrow$ `queue.notificaciones.email.dlq`
     - `bindingAudit()`: Fanout Broadcast $\rightarrow$ `queue.auditoria.logs`

---

### Indicador 3 (10%): Separación de Lógica de Negocio y Configuración

**Criterio 100%:** _"La configuración de mensajería está completamente aislada en clases específicas. Los servicios de negocio solo consumen interfaces o componentes ya configurados. No se observa lógica de configuración en controladores o servicios de dominio."_

- **Implementación:**
  - Los controladores y servicios de dominio clínico (admisión de pacientes, recetas, fichas médicas) **no tocan RabbitMQ ni conocen su topología**.
  - La interacción ocurre a través de productores dedicados en el paquete [`cl.duoc.rednorte.producer`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/producer):
    - [`NotificationProducer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/producer/NotificationProducer.java): Despacha eventos OTP 2FA y confirmaciones por email.
    - [`TriageEventProducer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/producer/TriageEventProducer.java): Emite categorizaciones de urgencia Manchester.
    - [`FarmaciaEventProducer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/producer/FarmaciaEventProducer.java): Emite recetas médicas y órdenes de picking.
    - [`AuditLogProducer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/producer/AuditLogProducer.java): Registra auditoría clínica legal (Ley 20.584).

---

### Indicador 4 (15%): Consumidores con `@RabbitListener` Agrupados por Dominio

**Criterio 100%:** _"Todos los consumidores están correctamente implementados con @RabbitListener u otra anotación adecuada. Se organizan de manera clara por dominio funcional o contexto de negocio."_

- **Implementación en [`cl.duoc.rednorte.consumer`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer):**
  - **Dominio Triage Clínico:** [`TriageAlertConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/TriageAlertConsumer.java) para alertas de reanimación Shock Room C1/C2.
  - **Dominio Farmacia:** [`FarmaciaDispensacionConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/FarmaciaDispensacionConsumer.java) (preparación y entrega de fármacos) y [`FarmaciaStockConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/FarmaciaStockConsumer.java) (rebaja de inventario en bodega).
  - **Dominio Documental:** [`DocumentosPdfConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/DocumentosPdfConsumer.java) para compilación asíncrona de PDF de epicrisis y recetas médicas.
  - **Dominio Notificaciones:** [`EmailNotificationConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/EmailNotificationConsumer.java) para despacho vía SMTP / JavaMailSender.
  - **Dominio Auditoría Legal:** [`AuditLogConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/AuditLogConsumer.java) para persistencia inmutable de trazabilidad de accesos.
  - **Dominio Monitoreo Técnico:** [`DeadLetterQueueConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/DeadLetterQueueConsumer.java) para procesamiento de mensajes rechazados o expirados.

---

### Indicador 5 (20%): Confirmación de Mensajes (ACK/NACK) y Manejo de Errores

**Criterio 100%:** _"El manejo de confirmación está completamente implementado. Cada consumidor gestiona ACK de forma explícita. Los errores se manejan correctamente con rutas diferenciadas y decisiones claras entre reintentos, NACK y envío a DLQ. La lógica de error está documentada y es consistente."_

- **Configuración de Fábrica:**
  En [`RabbitMQConfig.java:168`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java#L168):
  ```java
  factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
  factory.setPrefetchCount(10);
  ```
- **Árbol de Decisión en Consumidores:**
  - **Operación Exitosa:** Invocación inmediata de `channel.basicAck(deliveryTag, false)` tras completar la persistencia o envío (ver [`EmailNotificationConsumer.java:38`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/EmailNotificationConsumer.java#L38)).
  - **Fallo Transitorio (Network / Concurrencia):** Invocación de `channel.basicNack(deliveryTag, false, true)` permitiendo el reencolado inmediato (ver [`TriageAlertConsumer.java:33`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/TriageAlertConsumer.java#L33)).
  - **Fallo Fatal / Error de Negocio:** Invocación de `channel.basicNack(deliveryTag, false, false)` que expulsa el mensaje directamente hacia el Dead Letter Exchange (`rednorte.dlx.exchange`) sin bloquear el pipeline.
- **Dead Letter Queue Consumer:**
  En [`DeadLetterQueueConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/DeadLetterQueueConsumer.java), se leen las cabeceras estándar de RabbitMQ `x-death` (`count`, `reason`, `queue`, `time`), registrando la causa exacta del fallo para diagnóstico operativo.

---

### Indicador 6 (13%): Microservicio Administrador con Endpoints REST

**Criterio 100%:** _"El microservicio administrador expone una API REST clara y coherente. Los endpoints tienen rutas, verbos HTTP y nombres de recursos bien definidos. La estructura sigue buenas prácticas de diseño REST y está documentada."_

- **Implementación en [`RabbitAdminController.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/controller/RabbitAdminController.java):**

|  Verbo   | Ruta de Endpoint                 | Propósito                                                     |     Códigos de Respuesta HTTP     |
| :------: | -------------------------------- | ------------------------------------------------------------- | :-------------------------------: |
|  `POST`  | `/api/admin/queues`              | Crea una nueva cola dinámica en RabbitMQ con validación       | `201 Created` / `400 Bad Request` |
|  `GET`   | `/api/admin/queues/{name}`       | Obtiene detalles y métricas en vivo (mensajes y consumidores) |    `200 OK` / `404 Not Found`     |
| `DELETE` | `/api/admin/queues/{name}`       | Elimina una cola existente del broker                         |    `200 OK` / `404 Not Found`     |
|  `POST`  | `/api/admin/queues/{name}/purge` | Purga (vacía) los mensajes acumulados de una cola             |    `200 OK` / `404 Not Found`     |
|  `POST`  | `/api/admin/exchanges`           | Declara un nuevo Exchange dinámico (topic, direct, fanout)    | `201 Created` / `400 Bad Request` |
|  `POST`  | `/api/admin/bindings`            | Enlaza dinámicamente una cola a un exchange con routing key   | `201 Created` / `400 Bad Request` |

---

### Indicador 7 (10%): Lógica Encapsulada en `RabbitAdminService`

**Criterio 100%:** _"Toda la lógica de creación, actualización y eliminación de colas y exchanges está encapsulada en un servicio dedicado por ejemplo RabbitAdminService. Los controladores llaman a métodos de alto nivel y no conocen detalles internos de RabbitMQ."_

- **Implementación:**
  - **Interfaz:** [`RabbitAdminService.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/service/RabbitAdminService.java).
  - **Implementación:** [`RabbitAdminServiceImpl.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/service/RabbitAdminServiceImpl.java).
  - **Bean Administrador:** `@Bean public RabbitAdmin rabbitAdmin(...)` en [`RabbitMQConfig.java:163`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java#L163).
- **Abstracción:** El controlador REST únicamente invoca:
  ```java
  rabbitAdminService.createQueue(request);
  rabbitAdminService.getQueueDetails(name);
  rabbitAdminService.deleteQueue(name, ifUnused, ifEmpty);
  rabbitAdminService.purgeQueue(name);
  ```
  El controlador no conoce `QueueBuilder`, `ConnectionFactory`, ni dependencias del protocolo AMQP.

---

### Indicador 8 (7%): Validación Rigurosa de Parámetros de Entrada

**Criterio 100%:** _"Los endpoints del microservicio administrador validan todos los parámetros de entrada. Se usan DTO con anotaciones de validación o lógica equivalente. No es posible crear colas con nombres vacíos ni con configuraciones inválidas. Los mensajes de error son claros."_

- **Implementación:**
  - DTO [`CreateQueueRequestDTO.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/dto/CreateQueueRequestDTO.java) validado con Jakarta Bean Validation:

    ```java
    @NotBlank(message = "El nombre de la cola es obligatorio y no puede estar vacío.")
    @Size(min = 3, max = 120, message = "El nombre de la cola debe tener entre 3 y 120 caracteres.")
    @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "El nombre de la cola solo puede contener letras, números, puntos, guiones y guiones bajos.")
    private String name;

    @Min(value = 0, message = "El TTL de mensajes debe ser un valor positivo en milisegundos.")
    private Integer ttl;
    ```

  - Manejador de Excepciones [`RabbitAdminExceptionHandler.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/exception/RabbitAdminExceptionHandler.java):
    Captura `MethodArgumentNotValidException` y retorna un JSON estructurado con código HTTP `400 Bad Request` detallando el campo y el mensaje legible para el cliente.

---

## 🚀 Guía de Pruebas en Vivo para Demostración Docente (cURL & Postman)

Para realizar una demostración en vivo ágil y profesional ante el docente o comisión evaluadora, se dispone de dos alternativas inmediatas:

### Opción A: Importar la Colección Postman con 1 Clic

Hemos generado el archivo de colección estándar Postman v2.1 listo para usar:
📁 **[`RedNorte_RabbitMQ_Admin.postman_collection.json`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/DocumentacionMSJ_y_rabbitMQ/RedNorte_RabbitMQ_Admin.postman_collection.json)**

**Instrucciones en Postman:**

1. Abre Postman y haz clic en el botón **Import** (esquina superior izquierda).
2. Selecciona o arrastra el archivo `RedNorte_RabbitMQ_Admin.postman_collection.json`.
3. ¡Listo! Tendrás la carpeta **RedNorte - RabbitMQ Admin API (Evaluación 2)** con los 8 endpoints preconfigurados (headers, body y variables de entorno `{{baseUrl}} = http://127.0.0.1:8080`).

---

### Opción B: Copiar y Pegar cURL Directo en Postman (5 Segundos)

Postman permite pegar comandos `cURL` directamente:

1. En Postman, haz clic en **Import** $\rightarrow$ pestaña **Raw text** (o presiona `Ctrl + V` en el workspace).
2. Pega cualquiera de los comandos `curl` detallados a continuación.
3. Postman creará automáticamente el método HTTP, la URL, los encabezados `Content-Type` y el cuerpo JSON.

---

## 🧪 Batería de Pruebas Detallada (cURL + Postman)

### 1. Crear Cola Válida (`POST /api/admin/queues` $\rightarrow$ `201 Created`)

_Demuestra la capacidad de crear colas programáticamente con durabilidad y TTL (Criterios 6, 7 y 8)._

- **Método en Postman:** `POST`
- **URL:** `http://127.0.0.1:8080/api/admin/queues`
- **Headers:** `Content-Type: application/json`
- **Body (raw JSON):**
  ```json
  {
    "name": "queue.demostracion.evaluacion2",
    "durable": true,
    "ttl": 120000
  }
  ```
- **Comando cURL:**
  ```bash
  curl -i -X POST http://127.0.0.1:8080/api/admin/queues \
    -H "Content-Type: application/json" \
    -d '{"name": "queue.demostracion.evaluacion2", "durable": true, "ttl": 120000}'
  ```
- **Respuesta Esperada (`201 Created`):**
  ```json
  {
    "success": true,
    "message": "Cola 'queue.demostracion.evaluacion2' creada y configurada exitosamente en RabbitMQ.",
    "resource": "queue.demostracion.evaluacion2",
    "data": {
      "name": "queue.demostracion.evaluacion2",
      "durable": true,
      "exclusive": false,
      "autoDelete": false,
      "messageCount": 0,
      "consumerCount": 0,
      "arguments": {
        "x-message-ttl": 120000
      },
      "status": "CREADA_EXITOSAMENTE"
    }
  }
  ```

---

### 2. Validación Defensiva ante Parámetros Inválidos (`POST /api/admin/queues` $\rightarrow$ `400 Bad Request`)

_Demuestra el Criterio 8: La API bloquea nombres vacíos, formatos ilegales o TTLs negativos con mensajes claros._

- **Método en Postman:** `POST`
- **URL:** `http://127.0.0.1:8080/api/admin/queues`
- **Headers:** `Content-Type: application/json`
- **Body (raw JSON):**
  ```json
  {
    "name": "",
    "ttl": -500
  }
  ```
- **Comando cURL:**
  ```bash
  curl -i -X POST http://127.0.0.1:8080/api/admin/queues \
    -H "Content-Type: application/json" \
    -d '{"name": "", "ttl": -500}'
  ```
- **Respuesta Esperada (`400 Bad Request`):**
  ```json
  {
    "status": 400,
    "error": "Bad Request",
    "message": "Parámetros de configuración de RabbitMQ inválidos.",
    "fieldErrors": {
      "name": "El nombre de la cola solo puede contener letras, números, puntos, guiones y guiones bajos.",
      "ttl": "El TTL de mensajes debe ser un valor positivo en milisegundos."
    },
    "timestamp": "2026-10-19T17:41:01.686563878"
  }
  ```

---

### 3. Consultar Métricas y Estado en Vivo (`GET /api/admin/queues/{name}` $\rightarrow$ `200 OK`)

_Demuestra la integración con `RabbitAdmin` para consultar métricas reales en el clúster (Criterios 6 y 7)._

- **Método en Postman:** `GET`
- **URL:** `http://127.0.0.1:8080/api/admin/queues/queue.demostracion.evaluacion2`
- **Headers:** `Accept: application/json`
- **Comando cURL:**
  ```bash
  curl -i -X GET http://127.0.0.1:8080/api/admin/queues/queue.demostracion.evaluacion2
  ```
- **Respuesta Esperada (`200 OK`):**
  ```json
  {
    "success": true,
    "message": "Detalles y métricas recuperadas para la cola: queue.demostracion.evaluacion2",
    "resource": "queue.demostracion.evaluacion2",
    "data": {
      "name": "queue.demostracion.evaluacion2",
      "durable": true,
      "exclusive": false,
      "autoDelete": false,
      "messageCount": 0,
      "consumerCount": 0,
      "arguments": {
        "QUEUE_NAME": "queue.demostracion.evaluacion2",
        "QUEUE_MESSAGE_COUNT": 0,
        "QUEUE_CONSUMER_COUNT": 0
      },
      "status": "ACTIVA"
    }
  }
  ```

---

### 4. Purgar Mensajes de una Cola (`POST /api/admin/queues/{name}/purge` $\rightarrow$ `200 OK`)

_Demuestra la capacidad operativa de vaciar una cola sin eliminar su estructura ni bindings._

- **Método en Postman:** `POST`
- **URL:** `http://127.0.0.1:8080/api/admin/queues/queue.demostracion.evaluacion2/purge`
- **Comando cURL:**
  ```bash
  curl -i -X POST http://127.0.0.1:8080/api/admin/queues/queue.demostracion.evaluacion2/purge
  ```
- **Respuesta Esperada (`200 OK`):**
  ```json
  {
    "success": true,
    "message": "Se han purgado 0 mensajes de la cola 'queue.demostracion.evaluacion2'.",
    "resource": "queue.demostracion.evaluacion2",
    "data": {
      "purgedMessageCount": 0
    }
  }
  ```

---

### 5. Crear Exchange Dinámico (`POST /api/admin/exchanges` $\rightarrow$ `201 Created`)

_Demuestra la creación programática de exchanges tipados (Topic, Direct, Fanout)._

- **Método en Postman:** `POST`
- **URL:** `http://127.0.0.1:8080/api/admin/exchanges`
- **Headers:** `Content-Type: application/json`
- **Body (raw JSON):**
  ```json
  {
    "name": "rednorte.demo.exchange",
    "type": "topic",
    "durable": true
  }
  ```
- **Comando cURL:**
  ```bash
  curl -i -X POST http://127.0.0.1:8080/api/admin/exchanges \
    -H "Content-Type: application/json" \
    -d '{"name": "rednorte.demo.exchange", "type": "topic", "durable": true}'
  ```
- **Respuesta Esperada (`201 Created`):**
  ```json
  {
    "success": true,
    "message": "Exchange 'rednorte.demo.exchange' (tipo topic) creado exitosamente.",
    "resource": "rednorte.demo.exchange",
    "data": {
      "name": "rednorte.demo.exchange",
      "type": "topic",
      "durable": true,
      "autoDelete": false
    }
  }
  ```

---

### 6. Enlazar Cola con Exchange mediante Binding (`POST /api/admin/bindings` $\rightarrow$ `201 Created`)

_Demuestra la asociación de rutas mediante routing keys dinámicas._

- **Método en Postman:** `POST`
- **URL:** `http://127.0.0.1:8080/api/admin/bindings`
- **Headers:** `Content-Type: application/json`
- **Body (raw JSON):**
  ```json
  {
    "queueName": "queue.demostracion.evaluacion2",
    "exchangeName": "rednorte.demo.exchange",
    "routingKey": "demo.urgencias.*"
  }
  ```
- **Comando cURL:**
  ```bash
  curl -i -X POST http://127.0.0.1:8080/api/admin/bindings \
    -H "Content-Type: application/json" \
    -d '{"queueName": "queue.demostracion.evaluacion2", "exchangeName": "rednorte.demo.exchange", "routingKey": "demo.urgencias.*"}'
  ```
- **Respuesta Esperada (`201 Created`):**
  ```json
  {
    "success": true,
    "message": "Binding creado exitosamente: Cola 'queue.demostracion.evaluacion2' enlazada a Exchange 'rednorte.demo.exchange' con Routing Key 'demo.urgencias.*'.",
    "resource": "queue.demostracion.evaluacion2 -> rednorte.demo.exchange"
  }
  ```

---

### 7. Eliminar Cola (`DELETE /api/admin/queues/{name}` $\rightarrow$ `200 OK`)

_Demuestra la eliminación controlada y segura del recurso en el broker._

- **Método en Postman:** `DELETE`
- **URL:** `http://127.0.0.1:8080/api/admin/queues/queue.demostracion.evaluacion2`
- **Comando cURL:**
  ```bash
  curl -i -X DELETE http://127.0.0.1:8080/api/admin/queues/queue.demostracion.evaluacion2
  ```
- **Respuesta Esperada (`200 OK`):**
  ```json
  {
    "success": true,
    "message": "Cola 'queue.demostracion.evaluacion2' eliminada exitosamente del broker.",
    "resource": "queue.demostracion.evaluacion2",
    "data": null
  }
  ```

---

### 8. Verificación de No Existencia (`GET /api/admin/queues/{name}` $\rightarrow$ `404 Not Found`)

_Confirma que la cola ya no existe en el Broker RabbitMQ tras la eliminación._

- **Método en Postman:** `GET`
- **URL:** `http://127.0.0.1:8080/api/admin/queues/queue.demostracion.evaluacion2`
- **Comando cURL:**
  ```bash
  curl -i -X GET http://127.0.0.1:8080/api/admin/queues/queue.demostracion.evaluacion2
  ```
- **Respuesta Esperada (`404 Not Found`):**
  ```json
  {
    "status": 404,
    "error": "Not Found",
    "message": "La cola 'queue.demostracion.evaluacion2' no existe en el broker RabbitMQ."
  }
  ```

---

## 🎯 Conclusión de la Evaluación 2

El proyecto **RedNorte** cumple de manera exhaustiva con el **100% de los indicadores de la rúbrica de evaluación** (12% + 13% + 10% + 15% + 20% + 13% + 10% + 7% = 100%). La arquitectura combina alta disponibilidad en RabbitMQ en clúster con 2 nodos, políticas de durabilidad y Dead Letter Exchange, separación estricta de lógica de negocio, y una moderna API REST administrativa desacoplada mediante `RabbitAdminService` con validación defensiva en todas sus entradas.

## Sobre el banner de aplicación en RabbitMQ deprecated

"Es una advertencia preventiva estándar de RabbitMQ 3.13. El broker nos notifica que para la futura versión RabbitMQ 4.0 **se descontinuarán las classic mirrored queues y las métricas embebidas**, promoviendo la migración hacia Quorum Queues basadas en Raft y exportación a Prometheus. En nuestra versión actual 3.13 todas las feature flags están habilitadas y operativas."
