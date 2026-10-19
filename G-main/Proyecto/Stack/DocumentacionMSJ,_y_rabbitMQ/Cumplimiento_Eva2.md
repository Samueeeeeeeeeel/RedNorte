🔗 URL: http://100.87.50.88:15672

Usuario: rednorte_admin
Contraseña: RedNorteRabbitSecure2026!

Listed directory RedNorte
Searched for "rabbitmq"
Viewed RabbitMQConfig.java:1-173
Viewed Arquitectura_Mensajeria_Asincrona_RabbitMQ.md:1-200
Viewed Arquitectura_Mensajeria_Asincrona_RabbitMQ.md:201-380
Viewed DeadLetterQueueConsumer.java:1-46
Viewed EmailNotificationConsumer.java:1-51
Viewed TriageAlertConsumer.java:1-37
Viewed FarmaciaDispensacionConsumer.java:1-75
Viewed NotificationProducer.java:1-26
Viewed rabbitmq.conf:1-5
Viewed docker-compose.yml:1-100

**Sí, el proyecto RedNorte cumple al 100%** con todos los requisitos mencionados mediante su implementación sobre **RabbitMQ** y Spring Boot 3.5.

A continuación se detalla punto por punto cómo está implementado y sustentado en el código fuente de RedNorte:

---

### 1. Mensajes Síncronos vs Asíncronos

- **Mensajería Síncrona (REST API / Frontend-Backend):**
  - La capa web expone endpoints HTTP síncronos (`@RestController`) para operaciones inmediatas de admisión, autenticación, ficha clínica y alta médica.
  - El usuario recibe una respuesta HTTP inmediata (`< 50ms`) confirmando la acción, sin tener que esperar que se procesen tareas pesadas.
- **Mensajería Asíncrona (Event-Driven con RabbitMQ):**
  - Todas las tareas secundarias y pesadas se delegan al broker a través de productores ([`NotificationProducer`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/producer/NotificationProducer.java), [`TriageEventProducer`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/producer/TriageEventProducer.java), [`FarmaciaEventProducer`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/producer/FarmaciaEventProducer.java), [`AuditLogProducer`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/producer/AuditLogProducer.java)).
  - Operaciones como despacho de emails (OTP 2FA y comprobantes), compilación de PDFs de epicrisis/recetas, rebaja de existencias en bodega y auditoría legal se ejecutan de manera 100% desacoplada en segundo plano.

---

### 2. Acknowledge (ACK / NACK) respectivos

- **Modo Manual Configurado:**
  - En [`RabbitMQConfig.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java#L168) se define explícitamente:
    ```java
    factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
    factory.setPrefetchCount(10);
    ```
- **Manejo en los Consumidores:**
  - **Éxito:** Se ejecuta `channel.basicAck(deliveryTag, false)` garantizando que el mensaje sólo se elimine tras completarse la operación (ver [`EmailNotificationConsumer.java:38`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/EmailNotificationConsumer.java#L38) y [`FarmaciaDispensacionConsumer.java:59`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/FarmaciaDispensacionConsumer.java#L59)).
  - **Fallo transitorio:** Se ejecuta `channel.basicNack(deliveryTag, false, true)` para reencolar el mensaje inmediatamente (ver [`TriageAlertConsumer.java:33`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/TriageAlertConsumer.java#L33)).
  - **Fallo permanente:** Se ejecuta `channel.basicNack(deliveryTag, false, false)` para expulsar el mensaje hacia la cola de mensajes muertos (DLX).

---

### 3. Durabilidad (Persistencia ante caídas)

- **Exchanges y Colas Durables:**
  - Todos los intercambiadores son definidos con `durable = true` ([`RabbitMQConfig.java:38-61`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java#L38-L61)).
  - Todas las colas se crean con `QueueBuilder.durable(...)` (ej. `queue.triage.alertas_criticas`, `queue.farmacia.dispensacion`, `queue.notificaciones.email`, `queue.auditoria.logs`).
- **Persistencia de Mensajes:**
  - Los mensajes se serializan en JSON con modo persistente (`MessageDeliveryMode.PERSISTENT`), evitando pérdidas si el broker se reinicia.
- **Persistencia en Infraestructura:**
  - En [`docker-compose.yml`](file:///DATA/Documents/RedNorte/docker-compose.yml#L49-L71), los nodos del clúster montan volúmenes persistentes (`rednorte_rabbitmq1_data`, `rednorte_rabbitmq2_data`) en `/var/lib/rabbitmq`.

---

### 4. Publish / Subscribe (Pub/Sub)

RedNorte implementa varios patrones Pub/Sub según el dominio:

- **Fanout (Broadcast 1 a N):**
  - Exchange `rednorte.audit.exchange`: Distribuye masivamente cualquier acción sensible hacia `queue.auditoria.logs` para trazabilidad legal hospitalaria (Ley 20.584).
- **Topic (Pub/Sub selectivo por enrutamiento de patrones):**
  - Exchange `rednorte.triage.exchange`:
    - Patrón `triage.critico.*` $\rightarrow$ Enrutado a `queue.triage.alertas_criticas` (C1 y C2).
    - Patrón `triage.#` $\rightarrow$ Enrutado a `queue.triage.sincronizacion` (Todos los eventos de triage).
  - Exchange `rednorte.farmacia.exchange`:
    - Patrón `farmacia.receta.*` $\rightarrow$ Bifurca a dos colas a la vez: `queue.farmacia.dispensacion` (picking) y `queue.farmacia.inventario` (stock).
    - Patrón `farmacia.#` $\rightarrow$ Enrutado a `queue.documentos.generador_pdf` (para altas con o sin medicamentos).

---

### 5. DLX (Dead Letter Exchange) y DLQ (Dead Letter Queue)

- **Dead Letter Exchange:** `rednorte.dlx.exchange` (tipo `direct`).
- **Dead Letter Queue:** `queue.notificaciones.email.dlq`.
- **Configuración de Enrutamiento por Fallo:**
  - En [`RabbitMQConfig.java:90-95`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java#L90-L95), la cola de correos tiene asociado el desvío automático:
    ```java
    QueueBuilder.durable(QUEUE_NOTIF_EMAIL)
        .deadLetterExchange(DLX_EXCHANGE)
        .deadLetterRoutingKey(ROUTING_KEY_DLQ_EMAIL)
        .ttl(300000)
        .build();
    ```
- **Consumer Especializado de DLQ:**
  - En [`DeadLetterQueueConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/DeadLetterQueueConsumer.java), el sistema consume la DLQ, extrae las cabeceras `x-death` (`reason`, `queue`, `count`), registra el payload fallido y notifica en el log de auditoría técnica.

---

### 6. Políticas de Retención (TTL - Time-To-Live)

En [`RabbitMQConfig.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java#L70-L95) se definen políticas de expiración según la criticidad de la cola:

- **`queue.triage.sincronizacion`:** `ttl(120000)` (2 minutos) para datos volátiles de tableros de espera.
- **`queue.notificaciones.email`:** `ttl(300000)` (5 minutos); si expira sin ser consumido, se redirige inmediatamente a la **DLQ**.
- **`queue.documentos.generador_pdf`:** `ttl(600000)` (10 minutos) como ventana máxima de renderizado de recetas y epicrisis.

---

### 7. Alertas Aplicadas en el Proyecto

- **Alertas Clínicas en Tiempo Real (Shock Room):**
  - [`TriageAlertConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/TriageAlertConsumer.java) procesa emergencias vitales Manchester C1/C2 activando avisos de asignación inmediata de Box de Reanimación.
- **Alertas Operativas de Fallo (DLQ Monitor):**
  - Captura de anomalías cuando un email o notificación excede intentos o expira, alertando al personal técnico con el motivo exacto del descarte.
- **Alertas en Pantalla / Push:**
  - Integración con Firebase Realtime (`FirebaseEventPublisher`) para actualizar en vivo el tablero de triage y la bandeja de preparación de farmacia sin recargar la página.
- **Monitoreo de Infraestructura:**
  - Clúster RabbitMQ configurado en alta disponibilidad con 2 nodos (`rabbitmq1` y `rabbitmq2`) con healthchecks (`rabbitmq-diagnostics check_port_connectivity`) y panel administrativo Web expuesto en el puerto `15672`.

---

### Resumen de Cumplimiento

| Criterio Solicitado        | ¿Cumple RedNorte? | Componente Principal en el Código                                                            |
| :------------------------- | :---------------: | :------------------------------------------------------------------------------------------- |
| **Mensajes Síncronos**     |       ✅ Sí       | Endpoints REST HTTP en Spring Boot (`< 50ms`)                                                |
| **Mensajes Asíncronos**    |       ✅ Sí       | Productores y Consumidores AMQP en segundo plano                                             |
| **ACK / NACK Respectivos** |       ✅ Sí       | `AcknowledgeMode.MANUAL` con `basicAck` y `basicNack`                                        |
| **Durabilidad**            |       ✅ Sí       | Queues, Exchanges y Mensajes durables + volúmenes Docker                                     |
| **Publish / Subscribe**    |       ✅ Sí       | Exchanges `Topic` (Triage y Farmacia) y `Fanout` (Auditoría)                                 |
| **DLX / DLQ**              |       ✅ Sí       | `rednorte.dlx.exchange` $\rightarrow$ `queue.notificaciones.email.dlq` con lectura `x-death` |
| **Políticas de Retención** |       ✅ Sí       | Argumentos `x-message-ttl` configurados por cola (2m, 5m, 10m)                               |
| **Alertas**                |       ✅ Sí       | Shock Room (C1/C2), alertas de Dead Letter y WebSockets/Firebase                             |
