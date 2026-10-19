# 🧪 Guía de Pruebas y Demostración: Mensajería Asíncrona con RabbitMQ Cluster — RedNorte

**Proyecto:** Sistema de Gestión Hospitalaria, Triage Clínico y Ficha Médica — RedNorte  
**Objetivo:** Proporcionar una guía paso a paso para validar, auditar y demostrar en vivo el funcionamiento de la mensajería asíncrona, topología AMQP, clúster de alta disponibilidad, confirmaciones manuales (ACK) y Dead Letter Queues (DLQ).  
**Fecha de Publicación:** Octubre 2026  

---

## 📑 Índice de Pruebas
1. [Acceso al Panel de Administración de RabbitMQ (Management UI)](#1-acceso-al-panel-de-administración-de-rabbitmq)
2. [Prueba 1: Login Asíncrono con Segundo Factor (OTP 2FA)](#prueba-1-login-asíncrono-con-segundo-factor-otp-2fa)
3. [Prueba 2: Triage Clínico Manchester C1 y Alerta de Shock Room](#prueba-2-triage-clínico-manchester-c1-y-alerta-de-shock-room)
4. [Prueba 3: Alta Médica — Bifurcación AMQP (Con Fármacos vs Solo Epicrisis)](#prueba-3-alta-médica--bifurcación-amqp-con-fármacos-vs-solo-epicrisis)
5. [Prueba 4: Resiliencia, Fallo Controlado y Dead Letter Queue (DLQ)](#prueba-4-resiliencia-fallo-controlado-y-dead-letter-queue-dlq)
6. [Prueba 5: Rectificación Legal de Identidad de Pacientes con Bitácora Inmutable (RabbitMQ Audit)](#prueba-5-rectificación-legal-de-identidad-de-pacientes-con-bitácora-inmutable-rabbitmq-audit)
7. [Prueba 6: Alta Disponibilidad del Clúster (Tolerancia a Caída de Nodo)](#prueba-6-alta-disponibilidad-del-clúster-tolerancia-a-caída-de-nodo)
8. [Prueba 7: Portal del Paciente — Self-Service y Descarga de Epicrisis / Receta Digital](#prueba-7-portal-del-paciente--self-service-y-descarga-de-epicrisis--receta-digital)
9. [Comandos Rápidos de Monitoreo y Diagnóstico](#8-comandos-rápidos-de-monitoreo-y-diagnóstico)

---

## 1. Acceso al Panel de Administración de RabbitMQ

RabbitMQ cuenta con una interfaz web integrada de monitoreo en tiempo real.

* **URL local:** [http://localhost:15672](http://localhost:15672) o `http://127.0.0.1:15672`
* **Credenciales de Acceso:**
  - **Usuario:** `rednorte_admin`
  - **Contraseña:** `RedNorteRabbitSecure2026!`
* **Secciones Clave a Monitorear:**
  - **Overview:** Muestra los 2 nodos activos del clúster (`rabbit@rabbitmq1` y `rabbit@rabbitmq2`), uso de memoria y tasas de mensajes/segundo.
  - **Exchanges:** Permite ver los 5 intercambiadores creados (`rednorte.triage.exchange`, `rednorte.farmacia.exchange`, `rednorte.notif.exchange`, `rednorte.audit.exchange`, `rednorte.dlx.exchange`).
  - **Queues:** Visualiza el estado de las 8 colas, cantidad de mensajes encolados y consumidores conectados en tiempo real.

---

## Prueba 1: Login Asíncrono con Segundo Factor (OTP 2FA)

### Objetivo:
Verificar que la solicitud de código OTP se encola en RabbitMQ en `< 30ms`, respondiendo inmediatamente al usuario mientras el correo se envía de forma asíncrona mediante `JavaMailSender` y se confirma con Manual ACK.

### Pasos para Probar:

#### Opción A: Desde la Interfaz Web
1. Abre [https://rednorte.camnr.uk](https://rednorte.camnr.uk) en tu navegador.
2. Ingresa el correo `camilo.nunez@icloud.com` (o `artemions@gmail.com`) y tu contraseña.
3. Haz clic en **"Ingresar"**.
4. Observa que el paso 2 de verificación (código de 6 dígitos) aparece de forma casi instantánea en pantalla.

#### Opción B: Mediante Comando cURL
Ejecuta en tu terminal:
```bash
curl -i -X POST http://127.0.0.1:8080/api/auth/solicitar-otp \
  -H "Content-Type: application/json" \
  -d '{"email":"camilo.nunez@icloud.com","nombre":"Camilo Núñez"}'
```

### Verificación de Logs:
Ejecuta en la terminal del servidor:
```bash
docker logs rednorte-backend --tail 20
```
**Salida esperada:**
```log
INFO --- [auth-service] c.d.r.producer.NotificationProducer : 📧 [AMQP Producer] Encolando notificación email a [rednorte.notif.exchange] con Routing Key: notif.email.otp para: camilo.nunez@icloud.com
INFO --- [auth-service] c.d.r.auth_service.service.OtpService : 🚀 [OTP ENCOLADO EXITOSAMENTE] en RabbitMQ para camilo.nunez@icloud.com
INFO --- [auth-service] c.d.r.c.EmailNotificationConsumer     : 📧 [AMQP Consumer] Procesando envío asíncrono de correo a: camilo.nunez@icloud.com (Tipo: otp)
INFO --- [auth-service] c.d.r.c.EmailNotificationConsumer     : ✅ [AMQP Consumer] Correo enviado y confirmado (ACK) exitosamente a: camilo.nunez@icloud.com
```

---

## Prueba 2: Triage Clínico Manchester C1 y Alerta de Shock Room

### Objetivo:
Comprobar el patrón **Publish/Subscribe con Topic Exchange**. Al categorizar a un paciente crítico (C1 - Reanimación o C2 - Emergencia), el evento se enruta simultáneamente a la cola de alertas críticas de Shock Room y a la cola de sincronización general.

### Pasos para Probar:

#### Opción A: Desde la Interfaz Web (Rol Enfermera o Superuser)
1. En [https://rednorte.camnr.uk](https://rednorte.camnr.uk), cambia a la perspectiva **👩‍⚕️ Enfermera** (o usa el Superuser Switcher).
2. En la lista de pacientes pendientes de triage, haz clic en **"💉 Evaluar y Derivar al Médico"**.
3. En el modal de evaluación:
   - Selecciona la tarjeta 🔴 **C1 — Reanimación / Paro (0 min)**.
   - Asigna el Box **🚨 Box de Reanimación (Shock Room)**.
   - Ingresa signos vitales críticos (ej: PA 180/110, FC 135, SpO2 88%).
4. Haz clic en **"💉 Confirmar Evaluación & Derivar al Médico"**.

#### Opción B: Mediante Comando cURL
```bash
# 1. Obtener Token de Administrador
TOKEN=$(curl -s -X POST http://127.0.0.1:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"admin@rednorte.cl","contrasena":"Admin1234!"}' | grep -o '"token":"[^"]*' | cut -d'"' -f4)

# 2. Enviar Evaluación C1
curl -s -X PATCH http://127.0.0.1:8080/api/triage/1/clasificar \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "nivelUrgencia": "ALTA",
    "medicoTratante": "Dr. Juan Pérez",
    "observaciones": "[TRIAGE C1 - Box de Reanimación (Shock Room)] VITALES: PA: 180/110 mmHg, FC: 135 lpm, SpO2: 88%, T°: 38.5°C | HALLAZGOS: Dificultad respiratoria / Tiraje intercostal"
  }'
```

### Verificación de Logs:
```bash
docker logs rednorte-backend 2>&1 | grep -E "SHOCK ROOM|TriageEventProducer"
```
**Salida esperada:**
```log
INFO --- [auth-service] c.d.r.producer.TriageEventProducer : 🚑 [AMQP Producer] Publicando evento Triage a [rednorte.triage.exchange] con Routing Key: triage.critico.c1
WARN --- [auth-service] c.d.r.consumer.TriageAlertConsumer : 🚨 [SHOCK ROOM ALERT] ¡EMERGENCIA VITAL! Paciente clasificado en Manchester [C1]
WARN --- [auth-service] c.d.r.consumer.TriageAlertConsumer : 🚨 [SHOCK ROOM ALERT] Box asignado: Box de Reanimación (Shock Room) | Signos Vitales: PA: 180/110, FC: 135
INFO --- [auth-service] c.d.r.consumer.TriageAlertConsumer : ✅ [SHOCK ROOM ALERT] Alerta médica confirmada (ACK).
```

---

## Prueba 3: Alta Médica, Receta de Farmacia y Generador de PDF en Paralelo

### Objetivo:
Demostrar cómo un solo evento clínico de **Alta Médica con Prescripción** activa tres procesos paralelos en segundo plano:
1. **Dispensación:** Orden de picking para farmacia.
2. **Inventario:** Descuento de stock en bodega.
3. **Generación de PDF:** Renderizado del documento oficial de receta y firma médica.

### Pasos para Probar:

#### Opción A: Desde la Interfaz Web (Rol Médico o Superuser)
## Prueba 3: Alta Médica — Bifurcación AMQP (Con Fármacos vs Solo Epicrisis)

### Objetivo:
Verificar que `rednorte.farmacia.exchange` bifurca inteligentemente los eventos según si el médico prescribió o no medicamentos:
- **Caso A (Con Medicamentos):** Emite con routing key `farmacia.receta.emitida`. Viaja a `queue.farmacia.dispensacion` (picking en farmacia), `queue.farmacia.inventario` (descuento de stock) y `queue.documentos.generador_pdf` (*"RECETA MÉDICA OFICIAL & EPICRISIS DE ALTA"*).
- **Caso B (Sin Medicamentos):** Emite con routing key `farmacia.alta.epicrisis`. Viaja **únicamente** a `queue.documentos.generador_pdf` (*"EPICRISIS OFICIAL DE ALTA MÉDICA"*), evitando crear órdenes de preparación fantasmas en farmacia ni alterar inventarios innecesariamente.

### Pasos para Probar:

#### Caso A: Alta Médica con Receta de Fármacos
1. En [https://rednorte.camnr.uk](https://rednorte.camnr.uk), ingresa con rol **🩺 Médico** o usa el Superuser Switcher.
2. En la lista de espera / triage, pulsa **"🩺 Atender en Box"** en un paciente evaluado.
3. Observa la tarjeta del paciente en estado **👨‍⚕️ EN ATENCIÓN**:
   - Pulsa el botón **`📋 Ficha Médica`** en el pie de la tarjeta (o el botón `Ficha` en la cabecera).
   - El sistema carga la ficha clínica completa con antecedentes mórbidos, cirugías, alergias y fármacos de uso continuo.
   - Pulsa **"✏️ Editar Información"**, agrega o actualiza antecedentes/alergias y pulsa **"💾 Guardar Ficha Médica"**.
   - Haz clic en **"← Volver a Triage"** para regresar directamente al Box de atención preservando el contexto.
4. Pulsa **"🩺 Dar Alta"**, selecciona el diagnóstico CIE-10 (ej: *J45 Asma Bronquial*), prescribe medicamentos del vademécum (ej: *Salbutamol*, *Amoxicilina*) y confirma el alta.
5. **Verificación de logs:**
   ```bash
   docker logs rednorte-backend 2>&1 | grep -E "FARMACIA|CONTROL DE STOCK|GENERADOR PDF"
   ```
   **Salida esperada:**
   ```log
   INFO --- [auth-service] c.d.r.producer.FarmaciaEventProducer : 💊 [AMQP Producer] Publicando Receta Médica a [rednorte.farmacia.exchange] con Routing Key: farmacia.receta.emitida (Medicamentos: 2)
   INFO --- [auth-service] c.d.r.c.FarmaciaDispensacionConsumer : 🏥 [FARMACIA DISPENSACIÓN] Nueva orden recibida para paciente -> Picking confirmado (ACK)
   INFO --- [auth-service] c.d.r.consumer.FarmaciaStockConsumer : 📦 [CONTROL DE STOCK] Descontando existencias de bodega -> Inventario actualizado (ACK)
   INFO --- [auth-service] c.d.r.consumer.DocumentosPdfConsumer : 📄 [GENERADOR PDF] Generando documento digital de Receta & Epicrisis
   INFO --- [auth-service] c.d.r.consumer.DocumentosPdfConsumer : ✅ [GENERADOR PDF] Documento almacenado y confirmado (ACK): receta_77777777-7_1791263704651.pdf
   ```

#### Caso B: Alta Médica Sin Fármacos (Solo Epicrisis e Indicaciones)
1. En la perspectiva **🩺 Médico**, da de alta a un paciente sin prescribir medicamentos (solo indicaciones de reposo o derivación).
2. **Verificación de logs:**
   ```bash
   docker logs rednorte-backend 2>&1 | grep -E "FARMACIA|CONTROL DE STOCK|GENERADOR PDF"
   ```
   **Salida esperada:**
   ```log
   INFO --- [auth-service] c.d.r.producer.FarmaciaEventProducer : 📄 [AMQP Producer] Publicando Epicrisis de Alta Sin Medicamentos a [rednorte.farmacia.exchange] con Routing Key: farmacia.alta.epicrisis
   INFO --- [auth-service] c.d.r.consumer.DocumentosPdfConsumer : 📄 [GENERADOR PDF] Generando documento digital de Receta & Epicrisis
   INFO --- [auth-service] c.d.r.consumer.DocumentosPdfConsumer : ✅ [GENERADOR PDF] Documento almacenado y confirmado (ACK): epicrisis_12345678-9_1791263854120.pdf
   ```
   *(Observa que `FarmaciaDispensacionConsumer` y `FarmaciaStockConsumer` NO se ejecutan, garantizando que farmacia no reciba tareas espurias).*

---

## Prueba 4: Resiliencia, Fallo Controlado y Dead Letter Queue (DLQ)

### Objetivo:
Verificar que cuando un mensaje no puede procesarse (por ejemplo, fallo en el servidor SMTP o correo de destino corrupto), el consumidor ejecuta `channel.basicNack(deliveryTag, false, false)` y RabbitMQ redirige automáticamente el mensaje al **Dead Letter Exchange (`rednorte.dlx.exchange`)** almacenándolo en la **Dead Letter Queue (`queue.notificaciones.email.dlq`)** con todos sus metadatos de auditoría `x-death`.

### Pasos para Probar:

Inyecta un mensaje intencionalmente fallido directo al broker:
```bash
docker exec rednorte-rabbitmq-node1 rabbitmqadmin -u rednorte_admin -p RedNorteRabbitSecure2026! \
  publish exchange=rednorte.notif.exchange routing_key=notif.email.error \
  payload='{"tipoNotificacion":"error_simulado","destinatario":"correo_invalido_sin_arroba","nombreDestinatario":"Paciente Test","asunto":"Prueba DLQ","cuerpoTexto":"Mensaje de prueba de Dead Letter Queue"}'
```

### Verificación en Logs de la Dead Letter Queue:
```bash
docker logs rednorte-backend 2>&1 | grep "DEAD LETTER"
```
**Salida esperada:**
```log
ERROR --- [auth-service] c.d.r.c.EmailNotificationConsumer      : ❌ [AMQP Consumer] Error enviando correo a correo_invalido_sin_arroba: Invalid Address
WARN  --- [auth-service] c.d.r.c.EmailNotificationConsumer      : ⚠️ [AMQP Consumer] Mensaje rechazado y enrutado a la Dead Letter Queue (DLQ): queue.notificaciones.email.dlq
ERROR --- [auth-service] c.d.r.consumer.DeadLetterQueueConsumer : 🛡️ [DEAD LETTER MONITOR] ── Mensaje no entregable detectado en DLQ ──
ERROR --- [auth-service] c.d.r.consumer.DeadLetterQueueConsumer : 🛡️ [DEAD LETTER MONITOR] Contenido: {"tipoNotificacion":"error_simulado",...}
ERROR --- [auth-service] c.d.r.consumer.DeadLetterQueueConsumer : 🛡️ [DEAD LETTER MONITOR] Causa del descarte (reason): rejected
ERROR --- [auth-service] c.d.r.consumer.DeadLetterQueueConsumer : 🛡️ [DEAD LETTER MONITOR] Cola de origen: queue.notificaciones.email
INFO  --- [auth-service] c.d.r.consumer.DeadLetterQueueConsumer : 🛡️ [DEAD LETTER MONITOR] Mensaje fallido archivado e indexado para revisión técnica.
```

---

## Prueba 5: Rectificación Legal de Identidad de Pacientes con Bitácora Inmutable (RabbitMQ Audit)

### Objetivo:
Verificar que la modificación del nombre de un paciente solo puede ser realizada por un **Administrador** (quedando bloqueada para Admisión), exigiendo un motivo justificado y emitiendo un evento asíncrono a `rednorte.audit.exchange` $\rightarrow$ `queue.auditoria.logs` que se persiste con acuse de recibo manual (`basicAck`).

### Pasos para Probar:

#### Opción A: Mediante la Interfaz Web (Frontend)
1. En [https://rednorte.camnr.uk](https://rednorte.camnr.uk), inicia sesión con rol **👑 Administrador**.
2. Ingresa a la ficha de cualquier paciente en el directorio.
3. Haz clic en el botón **"Rectificar Identidad"**.
4. Ingresa el nuevo nombre (ej: *Juan Carlos Pérez González*) y el motivo legal (ej: *Rectificación registral según RUN 12.345.678-9 del Registro Civil*).
5. Confirma la rectificación.

#### Opción B: Mediante Comando cURL
```bash
TOKEN=$(curl -s -X POST http://127.0.0.1:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"admin@rednorte.cl","contrasena":"Admin1234!"}' | grep -o '"token":"[^"]*' | cut -d'"' -f4)

curl -s -X PUT http://127.0.0.1:8080/api/pacientes/rut/12345678-9/rectificar-identidad \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "nuevoNombre": "Juan Carlos Pérez González",
    "motivo": "Rectificación de RUN y nombres según partida de nacimiento y cédula de identidad presentada en SOME"
  }'
```

### Verificación de Logs:
```bash
docker logs rednorte-backend 2>&1 | grep -E "AMQP Producer|AUDITORIA CONSUMER"
```
**Salida esperada:**
```log
INFO --- [auth-service] c.d.r.producer.AuditLogProducer : ⚖️ [AMQP Producer] Emitiendo log de auditoría clínica a [rednorte.audit.exchange] - Acción: RECTIFICACION_IDENTIDAD
INFO --- [auth-service] c.d.r.consumer.AuditLogConsumer : ⚖️ [AUDITORIA CONSUMER] Recibiendo evento AMQP: Modulo=GESTION_PACIENTES | Accion=RECTIFICACION_IDENTIDAD | RUT=12345678-9
INFO --- [auth-service] c.d.r.consumer.AuditLogConsumer : ✅ [AUDITORIA CONSUMER] Registro de auditoría persistido en MySQL y confirmado (ACK).
```

---

## Prueba 6: Alta Disponibilidad del Clúster (Tolerancia a Caída de Nodo)

### Objetivo:
Demostrar que al estar configurado en **Clúster con política `ha-all`**, si uno de los nodos de RabbitMQ se detiene abruptamente, el otro nodo asume todo el tráfico sin desconectar la aplicación.

### Pasos para Probar:

1. **Comprueba el estado del clúster:**
   ```bash
   docker exec rednorte-rabbitmq-node1 rabbitmqctl cluster_status
   ```
   *(Verás ambos nodos `rabbit@rabbitmq1` y `rabbit@rabbitmq2` en estado Running).*

2. **Simula la caída del Nodo 2:**
   ```bash
   docker stop rednorte-rabbitmq-node2
   ```

3. **Ejecuta una petición de Login u OTP:**
   ```bash
   curl -s -X POST http://127.0.0.1:8080/api/auth/solicitar-otp \
     -H "Content-Type: application/json" \
     -d '{"email":"camilo.nunez@icloud.com","nombre":"Camilo Núñez"}'
   ```
   *(La solicitud responderá `200 OK` inmediatamente; el nodo 1 procesa todo el flujo sin interrupción).*

4. **Restaura el Nodo 2:**
   ```bash
   docker start rednorte-rabbitmq-node2
   ```

5. **Verifica la auto-recuperación y sincronización:**
   ```bash
   docker exec rednorte-rabbitmq-node1 rabbitmqctl cluster_status
   ```
   *(Ambos nodos vuelven a sincronizarse automáticamente).*

---

## Prueba 7: Portal del Paciente — Self-Service, Filtros Avanzados y Descarga con Auditoría AMQP

### Objetivo:
Verificar que un paciente (incluyendo los perfiles de superusuario `camilo.nunez@icloud.com` y `artemions@gmail.com`) puede acceder de forma segura con **Autenticación en Dos Pasos (2FA OTP)** a su historial de urgencias, aplicar **filtros dinámicos multicriterio** (tipo de documento, urgencia Manchester, médico tratante y buscador de texto), y descargar su comprobante oficial en PDF con **Sello Criptográfico AMQP**, emitiendo automáticamente un evento de auditoría a la cola `queue.auditoria.logs`.

### Pasos para Probar:

#### Opción A: Desde la Interfaz Web (Portal del Paciente con 2FA)
1. **Inicio de Sesión con 2FA:**
   - En [https://rednorte.camnr.uk](https://rednorte.camnr.uk), ingresa con el correo `camilo.nunez@icloud.com` (o `artemions@gmail.com`).
   - El sistema solicitará obligatoriamente el código **OTP de 6 dígitos** enviado a tu casilla electrónica vía RabbitMQ (`notif.email.otp`).
   - Tras ingresar el código, el sistema te redirigirá a tu vista correspondiente o podrás acceder directamente a la perspectiva **👤 Paciente**.
2. **Exploración y Filtrado Inteligente en el Portal:**
   - **Buscador Omnibox:** Escribe `"Asma"`, `"Pérez"` o `"Traumatología"` para filtrar instantáneamente en tiempo real.
   - **Filtro de Tipo de Documento:** Selecciona *"💊 Con Receta de Farmacia"* para ver solo las atenciones con retiro farmacológico, o *"📄 Solo Epicrisis Médica"* para altas sin medicamentos adicionales.
   - **Filtro de Urgencia Manchester:** Filtra por nivel de criticidad (🔴 C1, 🟠 C2, 🟡 C3, 🟢 C4, 🔵 C5).
   - **Filtro por Médico:** Selecciona un profesional específico del cuerpo médico.
3. **Descarga de Documento Oficial:**
   - Haz clic en el botón **"📄 Descargar Epicrisis Oficial (PDF)"** o **"💊 Descargar Receta y Epicrisis (PDF)"**.
   - Abre el archivo PDF descargado y comprueba:
     - Encabezado oficial del Servicio de Urgencia Hospitalaria RedNorte.
     - Diagnóstico CIE-10, anamnesis e indicaciones farmacológicas detalladas.
     - **Sello de Trazabilidad AMQP con Hash SHA-256 e ID de Entrega Inmutable**.

#### Opción B: Mediante API REST (cURL)
```bash
# 1. Obtener Token JWT del Paciente / Superusuario
TOKEN=$(curl -s -X POST http://127.0.0.1:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"camilo.nunez@icloud.com","contrasena":"Admin1234!"}' | grep -o '"token":"[^"]*' | cut -d'"' -f4)

# 2. Consultar historial de atenciones de urgencia
curl -s -X GET http://127.0.0.1:8080/api/portal-paciente/mis-atenciones \
  -H "Authorization: Bearer $TOKEN"

# 3. Descargar PDF oficial y gatillar auditoría AMQP
curl -s -X GET http://127.0.0.1:8080/api/portal-paciente/mis-documentos/1/pdf \
  -H "Authorization: Bearer $TOKEN" --output epicrisis_paciente.pdf
```

### Verificación de Auditoría AMQP en Cola:
Ejecuta en la terminal para confirmar la trazabilidad del evento:
```bash
docker logs rednorte-backend 2>&1 | grep -E "AUDITORIA|PORTAL PACIENTE"
```
**Salida esperada:**
```log
INFO --- [auth-service] c.d.r.p.c.PortalPacienteController : 👤 [PORTAL PACIENTE] Descarga de PDF solicitada para atención ID: 1 por paciente RUT: 18999888-7
INFO --- [auth-service] c.d.r.producer.AuditLogProducer    : ⚖️ [AMQP Producer] Emitiendo log de auditoría clínica a [rednorte.audit.exchange] - Acción: DESCARGA_PDF_PORTAL
INFO --- [auth-service] c.d.r.consumer.AuditLogConsumer    : ⚖️ [AUDITORIA CONSUMER] Evento persistido y confirmado (ACK) en bitácora inmutable.
```

---

## 8. Comandos Rápidos de Monitoreo y Diagnóstico

| Acción | Comando Terminal |
| :--- | :--- |
| **Ver estado de todas las colas y mensajes** | `docker exec rednorte-rabbitmq-node1 rabbitmqctl list_queues name messages consumers` |
| **Ver intercambiadores (Exchanges)** | `docker exec rednorte-rabbitmq-node1 rabbitmqctl list_exchanges name type` |
| **Ver políticas de alta disponibilidad (HA)** | `docker exec rednorte-rabbitmq-node1 rabbitmqctl list_policies` |
| **Ver logs en tiempo real de eventos AMQP** | `docker logs -f rednorte-backend \| grep -E "AMQP\|SHOCK ROOM\|FARMACIA\|DEAD LETTER\|PORTAL PACIENTE"` |
| **Ver estado del clúster RabbitMQ** | `docker exec rednorte-rabbitmq-node1 rabbitmqctl cluster_status` |

---
**RedNorte — Plataforma de Gestión Clínica & Triage Hospitalario**  
*Documento de pruebas y control de calidad de software.*
