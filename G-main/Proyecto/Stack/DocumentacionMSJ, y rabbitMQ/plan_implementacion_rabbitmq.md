# 📋 Plan de Implementación Integral: Mensajería Asíncrona & Clúster RabbitMQ — RedNorte

**Objetivo:** Integrar un sistema de mensajería asíncrona empresarial tolerante a fallos con RabbitMQ en clúster sobre la infraestructura homelab de RedNorte, desacoplando los flujos de Triage de Urgencias, Receta Electrónica / Farmacia, Notificaciones 2FA y Auditoría Clínica.

---

## 🏗️ Fases del Plan de Implementación

### Fase 1: Infraestructura & Clúster RabbitMQ en Docker Compose
1. **Actualizar el archivo raíz [`/DATA/Documents/RedNorte/docker-compose.yml`](file:///DATA/Documents/RedNorte/docker-compose.yml):**
   - Integrar 2 nodos RabbitMQ (`rabbitmq1` y `rabbitmq2`) con imagen oficial `rabbitmq:3.13-management-alpine`.
   - Configurar `RABBITMQ_ERLANG_COOKIE` compartida para clustering automático.
   - Exponer puerto AMQP `5672` y Management Web UI `15672`.
   - Configurar volúmenes persistentes `rednorte_rabbitmq1_data` y `rednorte_rabbitmq2_data`.
2. **Actualizar variables de entorno (`.env` y `.env.example`):**
   - `SPRING_RABBITMQ_HOST=rabbitmq1`
   - `SPRING_RABBITMQ_PORT=5672`
   - `SPRING_RABBITMQ_USERNAME=rednorte_admin`
   - `SPRING_RABBITMQ_PASSWORD=...`

---

### Fase 2: Dependencias Maven y Configuración Spring AMQP
1. **Agregar dependencia en [`BackEnd/pom.xml`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/pom.xml):**
   - `spring-boot-starter-amqp`
2. **Crear clase de configuración [`RabbitMQConfig.java`](file:///DATA/Documents/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/config/RabbitMQConfig.java):**
   - Definir 5 Exchanges (`rednorte.triage.exchange`, `rednorte.farmacia.exchange`, `rednorte.notif.exchange`, `rednorte.audit.exchange`, `rednorte.dlx.exchange`).
   - Definir colas durables con argumentos `x-dead-letter-exchange`, `x-dead-letter-routing-key` y `x-message-ttl`.
   - Configurar Bindings y Routing Keys (`triage.critico.*`, `farmacia.receta.*`, `notif.email.*`, `dlq.email`).
   - Configurar `Jackson2JsonMessageConverter` para serializar payloads como JSON.
   - Configurar `SimpleRabbitListenerContainerFactory` con `AcknowledgeMode.MANUAL` y prefetch count de 10.

---

### Fase 3: DTOs y Productores de Eventos Clínicos
1. **Crear DTOs de eventos serializables:**
   - `TriageEventDTO` (RUT, Nombre, Nivel Manchester C1-C5, Box Destino, Signos Vitales).
   - `RecetaMedicaEventDTO` (RUT, Diagnóstico CIE-10, Lista de Fármacos Rx con dosis/frecuencia, Indicaciones).
   - `NotificationEmailDTO` (Destinatario, Asunto, Código OTP o Contenido).
   - `AuditLogDTO` (Módulo, Acción, RUT Paciente, Usuario Ejecutor, Detalle, Timestamp).
   - `RectificarIdentidadRequestDTO` (Nuevo Nombre, Motivo de Rectificación Legal).
2. **Crear Productores en `cl.duoc.rednorte.producer`:**
   - `TriageEventProducer.java` $\rightarrow$ Emite eventos a `rednorte.triage.exchange`.
   - `FarmaciaEventProducer.java` $\rightarrow$ Emite recetas a `rednorte.farmacia.exchange`.
   - `NotificationProducer.java` $\rightarrow$ Emite correos a `rednorte.notif.exchange`.
   - `AuditLogProducer.java` $\rightarrow$ Emite trazas inmutables a `rednorte.audit.exchange` (Fanout broadcast).
3. **Conectar Productores en los Servicios Clínicos y Administrativos:**
   - En `AuthService.java` $\rightarrow$ Desacoplar el envío de código OTP 2FA hacia RabbitMQ.
   - En `TriageService.java` $\rightarrow$ Emitir evento al clasificar Manchester y al registrar Alta con fármacos Rx.
   - En `PacienteService.java` $\rightarrow$ Emitir evento `RECTIFICACION_IDENTIDAD` hacia `queue.auditoria.logs` ante modificaciones autorizadas de nombre de pacientes por el Administrador.

---

### Fase 4: Consumidores Asíncronos con Manual ACK y Resiliencia (DLQ)
1. **Crear Consumidores en `cl.duoc.rednorte.consumer`:**
   - **`EmailNotificationConsumer.java`:** Consume de `queue.notificaciones.email`. Envía el correo mediante `JavaMailSender`. Ejecuta `basicAck` en éxito o `basicNack(requeue=false)` tras reintentos para desviar automáticamente a la **DLQ**.
   - **`FarmaciaDispensacionConsumer.java`:** Consume de `queue.farmacia.dispensacion`. Procesa la orden de preparación de medicamentos para farmacia.
   - **`FarmaciaStockConsumer.java`:** Consume de `queue.farmacia.inventario`. Descuenta existencias del vademécum en background.
   - **`DocumentosPdfConsumer.java`:** Consume de `queue.documentos.generador_pdf`. Simula/genera el documento oficial de alta y receta digital.
   - **`TriageAlertConsumer.java`:** Consume de `queue.triage.alertas_criticas`. Monitorea llegadas C1 (Reanimación) y C2 (Emergencia).
   - **`DeadLetterQueueConsumer.java`:** Monitorea `queue.notificaciones.email.dlq`, registra las alertas de fallos en logs con metadata `x-death` y permite reintentos manuales.

---

### Fase 5: Despliegue, Pruebas y Validación Integral
1. **Compilación y Arranque de Contenedores:**
   - Iniciar Clúster RabbitMQ (`docker compose up -d rabbitmq1 rabbitmq2`).
   - Reconstruir e iniciar Backend (`docker compose up -d --build backend`).
2. **Verificación de Salud:**
   - Comprobar que ambos nodos RabbitMQ están en clúster mediante `rabbitmqctl cluster_status`.
   - Verificar exchanges, colas y bindings creados en `http://localhost:15672`.
3. **Ejecución de Matriz de Pruebas Clínicas:**
   - **Prueba 1:** Inicio de sesión con 2FA $\rightarrow$ Verificación de respuesta HTTP en `< 50ms` y recepción asíncrona del OTP.
   - **Prueba 2:** Clasificación Triage C1 en panel de Enfermería $\rightarrow$ Verificación de enrutamiento simultáneo a alertas de Shock Room y sincronización.
   - **Prueba 3:** Alta médica con receta de 2 medicamentos en panel Médico $\rightarrow$ Verificación de activación paralela de las 3 colas de farmacia (dispensación, stock, PDF).
   - **Prueba 4 (Resiliencia DLQ):** Simulación de fallo en correo $\rightarrow$ Verificación del desvío automático del mensaje hacia la Dead Letter Queue.

---

## 🔒 Garantías de Seguridad & No-Regresión
- Los contenedores personales del homelab de `camnroot` permanecen 100% aislados e intactos.
- No se rompen los endpoints REST ni la interfaz Angular existente.
- Credenciales seguras almacenadas en `.env` no versionado.
