# 04 — Mensajería y streaming

Fuente de verdad: `G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java` (AMQP) y `config/RabbitStreamConfig.java` (Streams). Las reglas del proyecto exigen mantener el patrón **DLX/DLQ** y el **ACK manual** en los consumidores.

## 1. Modelo de mensajería

RedNorte usa dos mecanismos de RabbitMQ con propósitos distintos:

| Mecanismo | Uso | Características |
|---|---|---|
| **AMQP 0-9-1** (colas clásicas durables) | Tareas y eventos que deben procesarse una vez por consumidor | ACK manual, prefetch 10, rechazo sin reencolar → DLQ |
| **RabbitMQ Streams** (`x-queue-type: stream`) | Telemetría y eventos de urgencias con retención y reproducción | Log append-only, retención por tamaño y tiempo, varios lectores independientes |

Serialización: `Jackson2JsonMessageConverter` en `RabbitTemplate` y en el contenedor de listeners.

## 2. Exchanges

| Exchange | Tipo | Durable | Productor | Propósito |
|---|---|---|---|---|
| `rednorte.triage.exchange` | topic | sí | `TriageEventProducer` | Evaluaciones de triage |
| `rednorte.farmacia.exchange` | topic | sí | `FarmaciaEventProducer` | Recetas y altas |
| `rednorte.notif.exchange` | topic | sí | `NotificationProducer` | Notificaciones por correo |
| `rednorte.audit.exchange` | fanout | sí | `AuditLogProducer` | Registro de auditoría |
| `rednorte.dlx.exchange` | direct | sí | (RabbitMQ, al expirar o rechazar) | Dead-letter |

## 3. Colas y bindings

| Cola | Argumentos | Binding (exchange → clave) | Consumidor |
|---|---|---|---|
| `queue.triage.alertas_criticas` | durable | triage → `triage.critico.*` | `TriageAlertConsumer` |
| `queue.triage.sincronizacion` | durable, **TTL 120 s**, sin DLX | triage → `triage.#` | **Ninguno** (ver H11 en [05](05-seguridad-y-hallazgos.md#h11)) |
| `queue.farmacia.dispensacion` | durable | farmacia → `farmacia.receta.*` | `FarmaciaDispensacionConsumer` |
| `queue.farmacia.inventario` | durable | farmacia → `farmacia.receta.*` | `FarmaciaStockConsumer` |
| `queue.documentos.generador_pdf` | durable, **TTL 600 s** | farmacia → `farmacia.#` | `DocumentosPdfConsumer` |
| `queue.notificaciones.email` | durable, **TTL 300 s**, **DLX** → `dlq.email` | notif → `notif.email.*` | `EmailNotificationConsumer` |
| `queue.notificaciones.email.dlq` | durable | dlx → `dlq.email` | `DeadLetterQueueConsumer` |
| `queue.auditoria.logs` | durable | audit (fanout) | `AuditLogConsumer` |

Notas de diseño:

- La receta con medicamentos se entrega a **dos** colas (`dispensacion` e `inventario`) porque ambas enlazan `farmacia.receta.*`. Es un fanout deliberado: una consume para dispensar y otra para descontar stock.
- `queue.documentos.generador_pdf` enlaza `farmacia.#`, por lo que también recibe `farmacia.alta.epicrisis`.
- En `queue.notificaciones.email`, un mensaje que expira por TTL se redirige al DLX, de modo que no se pierde silenciosamente. Es el patrón DLX/DLQ que describe `CLAUDE.md`.

### 3.1 Claves de enrutamiento

| Productor | Clave | Ejemplo |
|---|---|---|
| `TriageEventProducer` | `triage.{critico\|estandar}.{categoria}` | `triage.critico.c1`, `triage.estandar.c3` |
| `FarmaciaEventProducer` | `farmacia.receta.emitida` o `farmacia.alta.epicrisis` | — |
| `NotificationProducer` | `notif.email.{tipoNotificacion}` (en minúsculas; `general` si es nulo) | — |
| `AuditLogProducer` | (vacía, fanout) | — |

Regla de triage: categoría `C1` o `C2` → `critico`; cualquier otra → `estandar`. Si la categoría es nula, se usa `c3`.

## 4. Consumidores y confirmaciones

Todos los listeners usan `containerFactory = "rabbitListenerContainerFactory"`, con `AcknowledgeMode.MANUAL` y prefetch 10. Cada método recibe `Channel` y `Message` y confirma explícitamente.

| Consumidor | Cola | Ante éxito | Ante fallo | Observación |
|---|---|---|---|---|
| `TriageAlertConsumer` | alertas_criticas | `basicAck` | `basicNack(requeue=**true**)` | **Contradice la política** (H7) |
| `FarmaciaDispensacionConsumer` | dispensacion | `basicAck` | `basicNack(requeue=**true**)` | **Contradice la política** (H7) |
| `FarmaciaStockConsumer` | inventario | `basicAck` | `basicNack(requeue=**true**)` | **Contradice la política** (H7) |
| `AuditLogConsumer` | auditoria.logs | `basicAck` | `basicNack(requeue=**true**)` | Reintento transitorio intencional, sin límite visible |
| `EmailNotificationConsumer` | notificaciones.email | `basicAck` | `basicNack(requeue=false)` → DLX | Cumple la política |
| `DocumentosPdfConsumer` | documentos.generador_pdf | `basicAck` | `basicNack(requeue=false)` | Cumple la política |
| `DeadLetterQueueConsumer` | notificaciones.email.dlq | `basicAck` | `basicAck` | Confirma también en error; revisar que el fallo quede registrado |

> **Riesgo de bucle (H7):** con `requeue=true`, un mensaje que siempre falla (mensaje envenenado) vuelve a la cola de inmediato y se reprocesa sin fin, consumiendo CPU y saturando logs. La política del proyecto es rechazar sin reencolar y dejar que la DLX capture el mensaje.

## 5. Productores

| Productor | Entrada | Salida |
|---|---|---|
| `TriageEventProducer` | `TriageEventDTO` (paciente, RUT, categoría, box, signos vitales) | `rednorte.triage.exchange` |
| `FarmaciaEventProducer` | `RecetaMedicaEventDTO` | `rednorte.farmacia.exchange` |
| `NotificationProducer` | `NotificationEmailDTO` (destinatario, subtipo) | `rednorte.notif.exchange` |
| `AuditLogProducer` | `AuditLogDTO` (`modulo`, `accion`, `rutPaciente`, `usuarioEjecutor`, `detalle`, `timestamp`) | `rednorte.audit.exchange` |

`RabbitTemplate` está configurado con `setMandatory(true)`: los mensajes no enrutables generan retorno en lugar de perderse en silencio.

## 6. Administración de topología en caliente

El módulo `admin` permite crear colas, exchanges y bindings mediante la API REST, usando `RabbitAdmin` en tiempo de ejecución. Endpoints en [02 — Backend](02-backend.md#47-administración-de-rabbitmq--apiadmin).

> **Riesgo (H2):** estos endpoints están abiertos sin autenticación. Cualquier cliente de la red que alcance el backend puede crear, vaciar o eliminar colas.

## 7. RabbitMQ Streams

Tres streams, declarados como colas `stream` durables en `RabbitStreamConfig`:

| Stream | Retención por tamaño | Retención por tiempo | Escritor | Lector |
|---|---|---|---|---|
| `rednorte.laboratorio.resultados` | 500 MB | 7 días | `HospitalStreamProducer` | `LaboratorioStreamConsumer` (en vivo y en *replay*) |
| `rednorte.triage.escalamientos` | 200 MB | 7 días | `HospitalStreamProducer` | `LaboratorioStreamConsumer` |
| `rednorte.eventos.hospitalarios` | 500 MB | 7 días | `HospitalStreamProducer` | `HospitalMetricsAggregatorService` |

`HospitalStreamProducer` crea estos streams al arrancar si no existen (`crearStreamSiNoExiste`), con los mismos límites de tamaño que declara `RabbitStreamConfig`. Los beans `RabbitStreamTemplate` de esa clase son la vía de publicación.

Argumentos comunes: `x-queue-leader-locator = least-leaders`, `x-max-age = 604800s`.

Eventos hospitalarios (`TipoEventoHospitalario`): `PACIENTE_ARRIBO`, `TRIAGE_COMPLETADO`, `BOX_ASIGNADO`, `ESCALAMIENTO_CRITICO_LIS`, `PACIENTE_ALTA`.

`HospitalStreamProducer` escribe en los streams. `HospitalMetricsAggregatorService` calcula las métricas de saturación y las difunde por WebSocket.

### 7.1 Conexión

`Environment` de RabbitMQ Streams se conecta a `SPRING_RABBITMQ_HOST:SPRING_RABBITMQ_STREAM_PORT` (5552). Si el host es `localhost`, un *address resolver* fuerza la dirección local. Reintento de reconexión fijo cada 3 s y `lazyInitialization(true)`.

Credenciales: usuario y contraseña de RabbitMQ. La contraseña tiene un valor de respaldo escrito en el código: ver H3.

## 8. Difusión a navegadores

| Fuente | Destino WebSocket STOMP | Contenido |
|---|---|---|
| `HospitalMetricsAggregatorService` | `/topic/metricas-urgencia` | Snapshot de saturación |
| `LaboratorioStreamConsumer` | `/topic/resultados-laboratorio` | Resultado de examen |
| `LaboratorioStreamConsumer` | `/topic/alertas-laboratorio` | Valor de pánico |
| `LaboratorioStreamConsumer` | `/topic/triage-actualizaciones` | Escalamiento hacia triage |

Broker simple en memoria (`enableSimpleBroker("/topic")`), prefijo de aplicación `/app`. Endpoint de handshake `/api/ws-rednorte` (y variante SockJS `/api/ws-rednorte-sockjs`).

Consecuencia: el broker STOMP es **en memoria**. Con varias instancias del backend, cada una difunde solo a sus propios clientes; hoy hay una instancia, así que no es un problema real, pero limita el escalado horizontal.

## 9. Operación: cómo verificar la mensajería

En la UI de administración (`http://<servidor>:15672`) revisar:

- Que existan las 8 colas de AMQP y los 3 streams.
- Que `queue.notificaciones.email.dlq` no acumule mensajes sin atender.
- Que `queue.triage.sincronizacion` tenga mensajes acumulándose: sin consumidor, expiran a los 120 s y se pierden (H11).
- En `queue.triage.alertas_criticas`, que la tasa de `unacked` no crezca: indicaría reencolado continuo (H7).

Las pruebas manuales con Postman están descritas en la documentación de la evaluación 2 (carpeta `G-main/Proyecto/Stack/Documentacion/`, no versionada).
