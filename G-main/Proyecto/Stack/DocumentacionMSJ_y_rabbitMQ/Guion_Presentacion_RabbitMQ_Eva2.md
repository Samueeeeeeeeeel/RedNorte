# 🎤 Guión Oficial de Presentación y Defensa Técnica — RabbitMQ en RedNorte (Evaluación 2)

**Proyecto:** Sistema Hospitalario de Urgencias RedNorte  
**Evaluación:** Evaluación 2 — Arquitectura de Mensajería Asíncrona & Microservicios  
**Rol Sugerido:** Ingeniero de Software Senior / Arquitecto de Soluciones Backend  
**Tiempo Estimado:** 8 a 10 Minutos  
**Documentos Relacionados:** [`Cumplimiento_Eva2.md`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/DocumentacionMSJ_y_rabbitMQ/Cumplimiento_Eva2.md) y [`RedNorte_RabbitMQ_Admin.postman_collection.json`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/DocumentacionMSJ_y_rabbitMQ/RedNorte_RabbitMQ_Admin.postman_collection.json)

---

## ⏱️ Estructura y Tiempos de la Presentación

```
[0:00 - 1:30]  Acto 1: Introducción y Justificación Clínica (Síncrono vs. Asíncrono)
[1:30 - 3:30]  Acto 2: Topología AMQP y Arquitectura Limpia (Criterios 1, 2, 3 y 4)
[3:30 - 5:00]  Acto 3: Resiliencia Hospitalaria: ACK/NACK Manual, DLQ y TTL (Criterio 5)
[5:00 - 6:30]  Acto 4: API REST Administrativa y Validación Defensiva (Criterios 6, 7 y 8)
[6:30 - 8:30]  Acto 5: Demostración Práctica en Vivo con Postman (Live Demo)
[8:30 - 9:30]  Acto 6: Playbook de Preguntas Difíciles y Cierre Contundente
```

---

## 🟢 Acto 1: Introducción y Justificación Clínica (0:00 - 1:30)

> **Propósito:** Captar la atención del evaluador explicando el problema real de salud antes de hablar de código.

### 🗣️ Qué decir:
*"Buenos días profesor y comisión. Hoy les presentamos la arquitectura de mensajería asíncrona implementada en **RedNorte**, nuestro sistema de gestión hospitalaria de urgencias.*

*En un entorno de salud crítico, los milisegundos marcan la diferencia. Un médico en box de reanimación o un enfermero realizando triage Manchester no puede verse bloqueado esperando 3 a 5 segundos a que el servidor envíe un correo electrónico, genere un PDF de alta médica o rebaje inventario de fármacos en bodega.*

*Por esta razón, diseñamos una arquitectura desacoplada basada en dos modelos:*

1. ***Mensajería Síncrona:*** *Expuesta mediante API REST HTTP en Spring Boot para operaciones inmediatas con respuesta en menos de 50 milisegundos (autenticación médica, admisión de pacientes y categorización clínica).*
2. ***Mensajería Asíncrona:*** *Delegada a un clúster de **RabbitMQ**, donde las operaciones secundarias y pesadas —como despacho de correos OTP 2FA, compilación de recetas en PDF, trazabilidad legal (Ley 20.584) y alertas de reanimación Shock Room— se procesan en segundo plano con garantía de entrega y sin degradar la experiencia médica."*

---

## 🟢 Acto 2: Topología AMQP y Arquitectura Limpia (1:30 - 3:30)
*(Criterios 1, 2, 3 y 4 de la rúbrica — 50% de la nota)*

> **Acción en pantalla:** Mostrar brevemente el archivo [`RabbitMQConfig.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java) y el paquete de consumidores en el IDE.

### 🗣️ Qué decir:
*"Para cumplir de forma rigurosa con la rúbrica de evaluación y las buenas prácticas de la industria:*

- ***Configuración 100% Centralizada (Criterio 1 - 12%):*** *En la clase [`RabbitMQConfig.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java) definimos todas las constantes de exchanges, colas y routing keys (`TRIAGE_EXCHANGE`, `QUEUE_NOTIF_EMAIL`, etc.). No existe ningún valor quemado o disperso en el código de negocio.*
- ***Declaración Explícita de Beans (Criterio 2 - 13%):*** *Declaramos beans para 5 Exchanges durables (Topic, Fanout y Direct), 8 Colas persistentes y 8 Bindings tipados con routing keys semánticas para cada caso de uso hospitalario.*
- ***Separación de Responsabilidades (Criterio 3 - 10%):*** *Los controladores y servicios de dominio clínico jamás tocan la configuración ni las librerías de RabbitMQ. La interacción se realiza exclusivamente a través de productores desacoplados (`NotificationProducer`, `TriageEventProducer`, `FarmaciaEventProducer`, etc.).*
- ***Consumidores Organizados por Dominio Funcional (Criterio 4 - 15%):*** *En el paquete `cl.duoc.rednorte.consumer`, implementamos 7 consumidores con la anotación `@RabbitListener`, separados según su contexto clínico y funcional: Triage, Farmacia/Picking, Compilación Documental, Auditoría Legal y Dead Letter Queue."*

---

## 🟢 Acto 3: Resiliencia Hospitalaria — ACK/NACK, DLQ y TTL (3:30 - 5:00)
*(Criterio 5 de la rúbrica — 20% de la nota)*

> **Acción en pantalla:** Mostrar el método `procesarEmail` en [`EmailNotificationConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/EmailNotificationConsumer.java) o [`FarmaciaDispensacionConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/FarmaciaDispensacionConsumer.java).

### 🗣️ Qué decir:
*"En un hospital no se pueden perder datos. Por eso implementamos una estrategia de fiabilidad integral:*

1. ***Modo ACK Manual:*** *Configuramos `AcknowledgeMode.MANUAL` con `prefetch = 10`. RabbitMQ retiene el mensaje en la cola hasta que el microservicio confirma explícitamente su procesamiento.*
2. ***Árbol de Decisión ante Fallos:***
   - * **Éxito:** *Ejecutamos `channel.basicAck(deliveryTag, false)` garantizando que el mensaje se elimine solo tras persistirse en base de datos o enviarse por correo.*
   - * **Fallo Transitorio:** *Si hay congestión o timeout temporal de red, ejecutamos `channel.basicNack(deliveryTag, false, true)` para reencolar el mensaje inmediatamente.*
   - * **Fallo Fatal / Error No Recuperable:** *Ejecutamos `channel.basicNack(deliveryTag, false, false)`. Al no reencolarse, RabbitMQ lo desvía automáticamente a nuestro **Dead Letter Exchange (DLX)** y de ahí a la cola `queue.notificaciones.email.dlq`.*
3. ***Consumidor Dedicado de DLQ:*** *[`DeadLetterQueueConsumer.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/consumer/DeadLetterQueueConsumer.java) analiza las cabeceras `x-death` emitidas por el broker para registrar exactamente la causa del descarte, los reintentos y la cola de origen.*
4. ***Políticas TTL (Time-To-Live):*** *Definimos políticas de expiración en las colas: 2 minutos para datos volátiles de tableros de espera, 5 minutos para códigos OTP de correo y 10 minutos para renderizado de PDFs."*

---

## 🟢 Acto 4: API REST de Administración Dinámica (5:00 - 6:30)
*(Criterios 6, 7 y 8 de la rúbrica — 30% de la nota)*

> **Acción en pantalla:** Mostrar [`RabbitAdminService.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/service/RabbitAdminService.java) y [`RabbitAdminController.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/controller/RabbitAdminController.java).

### 🗣️ Qué decir:
*"Para la gestión dinámica de la mensajería:*

- ***Lógica Encapsulada en `RabbitAdminService` (Criterio 7 - 10%):*** *Toda la interacción con el bean `RabbitAdmin` de Spring AMQP está aislada dentro de una capa de servicio. Los controladores REST jamás interactúan con clases de bajo nivel de RabbitMQ.*
- ***Endpoints REST Estandarizados (Criterio 6 - 13%):*** *Expusimos una API REST clara que sigue las convenciones HTTP: `POST /api/admin/queues` (201 Created), `GET /api/admin/queues/{name}` (200 OK con métricas de mensajes y consumidores), `DELETE /api/admin/queues/{name}` y `POST /purge`.*
- ***Validación Defensiva Fail-Fast (Criterio 8 - 7%):*** *Ninguna solicitud entra al broker sin ser validada previamente por DTOs con Jakarta Validation (`@NotBlank`, `@Pattern`, `@Size`, `@Min`). Si un cliente envía un nombre vacío o caracteres ilegales, [`RabbitAdminExceptionHandler`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/admin/exception/RabbitAdminExceptionHandler.java) responde de inmediato con `HTTP 400 Bad Request` indicando el campo y mensaje claro del error."*

---

## 🟢 Acto 5: Demostración Práctica en Vivo (6:30 - 8:30)

> **Acción en pantalla:** Abrir Postman con la colección `RedNorte - RabbitMQ Admin API` en una mitad de pantalla y el panel Web de RabbitMQ (`http://localhost:15672` o IP del servidor) en la otra.

### 🧪 Flujo de la Demostración:

#### 1. Crear Cola Válida (`POST /api/admin/queues`)
- **Ejecutar request 1:**
  ```json
  {
    "name": "queue.demostracion.evaluacion2",
    "durable": true,
    "ttl": 120000
  }
  ```
- **Qué decir:** *"Enviamos una solicitud válida para crear una cola durable con política TTL de 2 minutos. Recibimos `HTTP 201 Created` y si refrescamos el panel de RabbitMQ, vemos cómo la cola aparece creada inmediatamente en el clúster con sus argumentos."*

#### 2. Probar Validación Defensiva (`POST /api/admin/queues` con error)
- **Ejecutar request 2:**
  ```json
  {
    "name": "",
    "ttl": -500
  }
  ```
- **Qué decir:** *"Ahora simulamos un error de entrada: nombre vacío y TTL negativo. La API intercepta la petición antes de tocar el broker y responde `HTTP 400 Bad Request` detallando exactamente qué campos incumplieron las reglas. Esto demuestra el cumplimiento del Criterio 8."*

#### 3. Consultar Métricas en Tiempo Real (`GET /api/admin/queues/{name}`)
- **Ejecutar request 3:** `GET /api/admin/queues/queue.demostracion.evaluacion2`
- **Qué decir:** *"Consultamos el estado de la cola en vivo. `RabbitAdminService` nos retorna `HTTP 200 OK` informando en tiempo real que tiene 0 mensajes encolados, 0 consumidores y que su estado es ACTIVA."*

#### 4. Eliminar la Cola (`DELETE /api/admin/queues/{name}`)
- **Ejecutar request 7:** `DELETE /api/admin/queues/queue.demostracion.evaluacion2`
- **Qué decir:** *"Procedemos a eliminar la cola del broker mediante el verbo DELETE. Recibimos `HTTP 200 OK` confirmando la eliminación."*

#### 5. Verificar Consistencia de Estado (`GET /api/admin/queues/{name}`)
- **Ejecutar request 8:** `GET /api/admin/queues/queue.demostracion.evaluacion2`
- **Qué decir:** *"Al intentar consultar nuevamente la cola eliminada, el sistema nos responde `HTTP 404 Not Found`, confirmando la consistencia del estado en el clúster."*

---

## 🟢 Acto 6: Playbook de Preguntas Difíciles (8:30 - 9:30)

Ten estas 3 respuestas preparadas por si el docente hace preguntas de profundización:

### ❓ Pregunta 1: *"¿Por qué aparece un banner amarillo en el panel de RabbitMQ que dice 'Se están utilizando funciones obsoletas'?"*
> **Tu respuesta:**
> *"Es una advertencia preventiva estándar de RabbitMQ 3.13. El broker notifica a los administradores que en la futura versión 4.0 se descontinuarán las classic mirrored queues y las métricas embebidas, promoviendo la migración hacia Quorum Queues basadas en el algoritmo de consenso Raft y métricas en Prometheus. En nuestra versión actual 3.13 todas las feature flags están habilitadas y operativas sin afectar el funcionamiento del sistema."*

### ❓ Pregunta 2: *"¿Qué sucede si un nodo del broker se apaga abruptamente?"*
> **Tu respuesta:**
> *"El sistema está protegido en 3 niveles:*
> 1. * **Infraestructura:** Clúster de 2 nodos con Docker Compose montando volúmenes persistentes en disco (`/var/lib/rabbitmq`).*
> 2. * **Broker:** Exchanges y colas durables (`durable = true`).*
> 3. * **Mensajes:** Publicados con modo de entrega persistente (`MessageDeliveryMode.PERSISTENT`), por lo que ningún mensaje pendiente se pierde al reiniciar."*

### ❓ Pregunta 3: *"¿Por qué usan `RabbitAdminService` en vez de inyectar `RabbitAdmin` directamente en el controlador?"*
> **Tu respuesta:**
> *"Por principio de inversión de dependencias y responsabilidad única (SOLID). Si inyectáramos `RabbitAdmin` en el `@RestController`, acoplaríamos la capa web a la librería del protocolo AMQP. Con `RabbitAdminService`, encapsulamos la lógica, manejamos excepciones específicas y transformamos los datos a DTOs limpios."*

---

## 🏁 Cierre de la Presentación

> *"En resumen, RedNorte cumple con el **100% de los indicadores de la rúbrica de evaluación**, sustentado tanto en la arquitectura declarativa de colas durables y dead-letter exchanges, como en la API REST administrativa moderna, desacoplada y validada defensivamente.*
> 
> *Muchas gracias por su atención, quedamos abiertos a sus preguntas."*

---

## 🛠️ Cheat Sheet de Recursos Rápidos

| Recurso | URL / Ruta | Credenciales |
|---|---|---|
| **Panel Web RabbitMQ** | `http://localhost:15672` (o `http://100.87.50.88:15672`) | `rednorte_admin` / `RedNorteRabbitSecure2026!` |
| **API Backend** | `http://localhost:8080` | Rutas `/api/admin/**` públicas para evaluación |
| **Colección Postman** | [`RedNorte_RabbitMQ_Admin.postman_collection.json`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/DocumentacionMSJ_y_rabbitMQ/RedNorte_RabbitMQ_Admin.postman_collection.json) | Importable con 1 clic |
| **Documento Oficial** | [`Cumplimiento_Eva2.md`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/DocumentacionMSJ_y_rabbitMQ/Cumplimiento_Eva2.md) | Evidencias y comandos cURL |
