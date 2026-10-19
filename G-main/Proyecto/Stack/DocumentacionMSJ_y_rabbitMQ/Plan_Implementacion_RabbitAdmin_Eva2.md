# Plan de Implementación de Arquitectura RabbitMQ Admin — Evaluación 2 (100% Rúbrica)

**Proyecto:** Sistema Hospitalario de Urgencias RedNorte  
**Autor:** Equipo de Arquitectura de Software & Backend Senior  
**Estado:** Propuesta Técnica para Aprobación  
**Fecha:** Octubre 2026  
**Documento Relacionado:** `Cumplimiento_Eva2.md`

---

## 1. Resumen Ejecutivo y Diagnóstico Inicial

Tras analizar en detalle la **Rúbrica Oficial de Evaluación 2**, se identificó que la solución técnica implementada en RedNorte cubre de forma óptima los aspectos de mensajería asíncrona, desacoplamiento, ACK/NACK manual y DLQ. No obstante, existe una **brecha estratégica del 30%** correspondiente a la **administración dinámica y programática del Broker**.

### Estado Actual vs. Rúbrica

| # | Indicador de Evaluación | Ponderación | Estado Actual | Proyección Post-Plan |
|---|---|:---:|:---:|:---:|
| **1** | Nombres centralizados en `@Configuration` | 12% | ✅ 100% | 100% |
| **2** | Beans de Queue, Exchange y Binding por caso de uso | 13% | ✅ 100% | 100% |
| **3** | Separación entre lógica de negocio y configuración | 10% | ✅ 100% | 100% |
| **4** | Consumidores `@RabbitListener` por dominio funcional | 15% | ✅ 100% | 100% |
| **5** | Confirmación manual (ACK/NACK), DLQ y errores | 20% | ✅ 100% | 100% |
| **6** | **Microservicio/API Administrador con endpoints REST** | **13%** | ❌ **0%** *(Faltante)* | **100%** |
| **7** | **Lógica encapsulada en `RabbitAdminService`** | **10%** | ❌ **0%** *(Faltante)* | **100%** |
| **8** | **Validación rigurosa de parámetros de entrada (DTOs)** | **7%** | ❌ **0%** *(Faltante)* | **100%** |
| **TOTAL** | | **100%** | **70%** | **100%** |

**Objetivo del Plan:** Cerrar de manera rigurosa los indicadores 6, 7 y 8, implementando una API REST de administración AMQP de nivel enterprise, desacoplada, validada y documentada.

---

## 2. Principios de Diseño Arquitectónico

1. **Encapsulamiento y Abstracción (Criterio 7):**
   - El controlador REST **no debe interactuar** directamente con la librería de bajo nivel de RabbitMQ ni con Spring AMQP directo.
   - Toda la lógica de creación, consulta, purgado y eliminación de colas, intercambiadores y bindings estará encapsulada en la interfaz `RabbitAdminService` y su implementación `RabbitAdminServiceImpl`.

2. **Diseño RESTful Coherente (Criterio 6):**
   - Uso estricto de verbos HTTP (`GET`, `POST`, `DELETE`).
   - Nombres de recursos en plural (`/api/admin/rabbitmq/queues`, `/api/admin/rabbitmq/exchanges`, `/api/admin/rabbitmq/bindings`).
   - Códigos de respuesta HTTP semánticos: `201 Created` para creaciones, `200 OK` con payload para consultas, `204 No Content` para eliminaciones exitosas, `400 Bad Request` para validaciones fallidas y `404 Not Found` cuando el recurso no exista.

3. **Validación Defensiva Fail-Fast (Criterio 8):**
   - Los datos de entrada se recibirán en Data Transfer Objects (DTOs) inmutables o fuertemente tipados.
   - Uso de Jakarta Bean Validation (`@NotBlank`, `@Size`, `@Pattern`, `@Min`).
   - Bloqueo de nombres vacíos, caracteres peligrosos o configuraciones inválidas antes de consultar al Broker.
   - Respuestas de error estandarizadas con descripciones legibles por humanos.

---

## 3. Diagrama de Arquitectura de la Solución

```
+-----------------------------------------------------------------------------------+
|                           Capa de Entrada (Cliente / Postman)                     |
+-----------------------------------------------------------------------------------+
                                          |
                      HTTP JSON (POST / GET / DELETE)
                                          v
+-----------------------------------------------------------------------------------+
|               RabbitAdminController (@RestController)                            |
|  - POST   /api/admin/rabbitmq/queues          -> 201 Created                      |
|  - GET    /api/admin/rabbitmq/queues/{name}   -> 200 OK                           |
|  - DELETE /api/admin/rabbitmq/queues/{name}   -> 200 OK / 204 No Content          |
|  - POST   /api/admin/rabbitmq/queues/{name}/purge -> 200 OK                       |
|  - POST   /api/admin/rabbitmq/exchanges       -> 201 Created                      |
|  - POST   /api/admin/rabbitmq/bindings        -> 201 Created                      |
+-----------------------------------------------------------------------------------+
                                          |
                        DTOs con @Valid (@NotBlank, @Pattern)
                                          v
+-----------------------------------------------------------------------------------+
|               RabbitAdminService (Interfaz & RabbitAdminServiceImpl)               |
|  - Reglas de negocio de mensajería                                               |
|  - Orquestación de topología dinámica                                             |
|  - Mapeo de respuestas a DTOs informativos                                       |
+-----------------------------------------------------------------------------------+
                                          |
                            Invoca AmqpAdmin / RabbitAdmin
                                          v
+-----------------------------------------------------------------------------------+
|                    Spring AMQP RabbitAdmin Bean (@Configuration)                   |
+-----------------------------------------------------------------------------------+
                                          |
                                Protocolo AMQP 0-9-1
                                          v
+-----------------------------------------------------------------------------------+
|                       Cluster RabbitMQ (Nodos 1 y 2)                              |
+-----------------------------------------------------------------------------------+
```

---

## 4. Especificación Detallada de Componentes

### 4.1. Configuración de Infraestructura (`RabbitMQConfig.java`)
- **Acción:** Declarar el bean administrado `RabbitAdmin` para posibilitar operaciones dinámicas AMQP.
- **Definición del Bean:**
  ```java
  @Bean
  public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
      RabbitAdmin admin = new RabbitAdmin(connectionFactory);
      admin.setAutoStartup(true);
      return admin;
  }
  ```

---

### 4.2. Capa de DTOs y Validación de Entrada (Criterio 8)

Se creará el paquete `cl.duoc.rednorte.admin.dto`:

#### A. `CreateQueueRequestDTO.java`
Garantiza que ninguna cola sea creada sin cumplir las reglas de nomenclatura y límites técnicos:
- `name` (String):
  - `@NotBlank(message = "El nombre de la cola es obligatorio y no puede estar vacío.")`
  - `@Size(min = 3, max = 120, message = "El nombre de la cola debe tener entre 3 y 120 caracteres.")`
  - `@Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "El nombre solo puede contener letras, números, puntos, guiones y guiones bajos.")`
- `durable` (Boolean): Si es persistente (por defecto `true`).
- `exclusive` (Boolean): Si es exclusiva (por defecto `false`).
- `autoDelete` (Boolean): Si se autoelimina al desconectar consumidores (por defecto `false`).
- `ttl` (Integer): Tiempo de vida en milisegundos (`@Min(value = 0, message = "El TTL no puede ser negativo.")`).
- `deadLetterExchange` (String): Exchange DLX opcional (`@Pattern` si viene presente).
- `deadLetterRoutingKey` (String): Routing key DLX opcional.

#### B. `CreateExchangeRequestDTO.java`
- `name`: `@NotBlank`, `@Pattern`.
- `type`: `@NotBlank`, `@Pattern(regexp = "^(?i)(direct|topic|fanout|headers)$", message = "El tipo de exchange debe ser direct, topic, fanout o headers.")`
- `durable`: Boolean (por defecto `true`).

#### C. `CreateBindingRequestDTO.java`
- `queueName`: `@NotBlank`
- `exchangeName`: `@NotBlank`
- `routingKey`: `@NotBlank`

#### D. `QueueDetailResponseDTO.java`
Objeto de salida para informar el estado y propiedades de una cola:
- `name`, `durable`, `autoDelete`, `exclusive`, `messageCount`, `consumerCount`, `arguments`.

---

### 4.3. Capa de Servicio Encapsulada (Criterio 7)

Se creará la interfaz `RabbitAdminService` y su implementación `RabbitAdminServiceImpl` en el paquete `cl.duoc.rednorte.admin.service`:

**Métodos expuestos:**
1. `QueueDetailResponseDTO createQueue(CreateQueueRequestDTO request)`:
   - Construye la cola utilizando `QueueBuilder`.
   - Asocia argumentos dinámicos (TTL, DLX, DLQ-Routing-Key) si son especificados.
   - Ejecuta `rabbitAdmin.declareQueue(queue)`.
   - Retorna la información de la cola recién creada.
2. `boolean deleteQueue(String queueName, boolean ifUnused, boolean ifEmpty)`:
   - Invoca `rabbitAdmin.deleteQueue(queueName, ifUnused, ifEmpty)`.
   - Retorna true si fue eliminada.
3. `int purgeQueue(String queueName)`:
   - Invoca `rabbitAdmin.purgeQueue(queueName, false)`.
   - Retorna la cantidad de mensajes purgados.
4. `QueueDetailResponseDTO getQueueDetails(String queueName)`:
   - Ejecuta `rabbitAdmin.getQueueProperties(queueName)`.
   - Extrae el número de mensajes acumulados (`QUEUE_MESSAGE_COUNT`) y de consumidores activos (`QUEUE_CONSUMER_COUNT`).
5. `void createExchange(CreateExchangeRequestDTO request)`:
   - Construye el tipo de Exchange correspondiente (`TopicExchange`, `DirectExchange`, `FanoutExchange`).
   - Invoca `rabbitAdmin.declareExchange(exchange)`.
6. `void createBinding(CreateBindingRequestDTO request)`:
   - Construye el binding y lo declara con `rabbitAdmin.declareBinding(binding)`.

---

### 4.4. Capa de Controladores REST (Criterio 6)

Se creará `RabbitAdminController` en `cl.duoc.rednorte.admin.controller`:

| Método HTTP | Ruta de Endpoint | Propósito | Código Éxito | Códigos Error |
|---|---|---|:---:|:---:|
| `POST` | `/api/admin/rabbitmq/queues` | Crea una nueva cola con configuración validada | `201 Created` | `400 Bad Request` |
| `GET` | `/api/admin/rabbitmq/queues/{name}` | Obtiene métricas y configuración de la cola | `200 OK` | `404 Not Found` |
| `DELETE` | `/api/admin/rabbitmq/queues/{name}` | Elimina una cola existente del broker | `200 OK` / `204` | `404 Not Found` |
| `POST` | `/api/admin/rabbitmq/queues/{name}/purge` | Purga (vacía) todos los mensajes de una cola | `200 OK` | `404 Not Found` |
| `POST` | `/api/admin/rabbitmq/exchanges` | Crea un nuevo exchange dinámico | `201 Created` | `400 Bad Request` |
| `POST` | `/api/admin/rabbitmq/bindings` | Enlaza una cola con un exchange y routing key | `201 Created` | `400 Bad Request` |

---

### 4.5. Seguridad y Manejo de Errores

1. **`SecurityConfig.java`:**
   - Habilitar los endpoints `/api/admin/rabbitmq/**` para permitir pruebas durante la evaluación y demostración docente.
2. **Control de Errores Global:**
   - Asegurar que las violaciones a `@Valid` (`MethodArgumentNotValidException`) respondan un JSON estandarizado:
     ```json
     {
       "timestamp": "2026-10-19T17:30:00",
       "status": 400,
       "error": "Bad Request",
       "message": "Parámetros de configuración de RabbitMQ inválidos",
       "errors": {
         "name": "El nombre de la cola es obligatorio y no puede estar vacío."
       }
     }
     ```

---

## 5. Plan de Pruebas y Validación (Demostración Docente)

Para evidenciar el cumplimiento ante el profesor evaluador, se preparará una batería de comandos `curl` documentados:

```bash
# 1. Crear una cola con configuración válida (Criterio 6 y 7) -> 201 Created
curl -X POST http://localhost:8080/api/admin/rabbitmq/queues \
  -H "Content-Type: application/json" \
  -d '{
    "name": "queue.prueba.evaluacion2",
    "durable": true,
    "ttl": 60000
  }'

# 2. Prueba de validación de entrada (Criterio 8) -> 400 Bad Request
curl -X POST http://localhost:8080/api/admin/rabbitmq/queues \
  -H "Content-Type: application/json" \
  -d '{
    "name": "",
    "durable": true
  }'

# 3. Consultar métricas de la cola creada -> 200 OK
curl -X GET http://localhost:8080/api/admin/rabbitmq/queues/queue.prueba.evaluacion2

# 4. Purgar la cola -> 200 OK
curl -X POST http://localhost:8080/api/admin/rabbitmq/queues/queue.prueba.evaluacion2/purge

# 5. Eliminar la cola -> 200 OK
curl -X DELETE http://localhost:8080/api/admin/rabbitmq/queues/queue.prueba.evaluacion2
```

---

## 6. Fases de Ejecución

1. **Fase 1: Aprobación del Plan (Hito actual):**
   - Revisión del presente documento por parte del equipo.
2. **Fase 2: Implementación en Código Fuente:**
   - Adición del bean `RabbitAdmin` en `RabbitMQConfig.java`.
   - Creación de DTOs en `cl.duoc.rednorte.admin.dto.*`.
   - Creación de `RabbitAdminService` y `RabbitAdminServiceImpl`.
   - Creación de `RabbitAdminController`.
   - Actualización de `SecurityConfig.java`.
3. **Fase 3: Verificación y Compilación:**
   - Compilación con Maven (`mvn clean compile`).
   - Pruebas funcionales de los endpoints.
4. **Fase 4: Actualización Documental Final:**
   - Actualización integral de `Cumplimiento_Eva2.md` con los 8 indicadores al 100%, capturas/evidencias de la API REST y enlaces al código.
