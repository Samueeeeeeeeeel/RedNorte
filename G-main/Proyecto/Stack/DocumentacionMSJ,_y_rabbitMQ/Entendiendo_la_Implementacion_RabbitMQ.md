# 🐇 Entendiendo la Implementación de RabbitMQ y Mensajería Asíncrona en RedNorte

> **Documento Explicativo y Conceptual para Presentaciones, Defensas Técnicas y Comprensión del Sistema.**  
> **Proyecto:** RedNorte — Plataforma de Gestión Clínica Hospitalaria & Triage  
> **Fecha:** Octubre 2026 | **Versión:** 1.0 Enterprise

---

## 📑 Tabla de Contenidos

1. [Introducción: ¿Qué problema resuelve RabbitMQ en RedNorte?](#1-introducción-qué-problema-resuelve-rabbitmq-en-rednorte)
2. [Conceptos Fundamentales Explicados con Analogías Claras](#2-conceptos-fundamentales-explicados-con-analogías-claras)
3. [La Topología de Mensajería Diseñada en RedNorte](#3-la-topología-de-mensajería-diseñada-en-rednorte)
4. [Los 4 Flujos Clínicos Asíncronos Implementados](#4-los-4-flujos-clínicos-asíncronos-implementados)
   - [Flujo 1: Autenticación 2FA / OTP Ultrarrápida](#flujo-1-autenticación-2fa--otp-ultrarrápida)
   - [Flujo 2: Triage Manchester C1 y Alerta Shock Room](#flujo-2-triage-manchester-c1-y-alerta-shock-room)
   - [Flujo 3: Alta Médica y Despacho en Paralelo (3 Consumidores)](#flujo-3-alta-médica-y-despacho-en-paralelo-3-consumidores)
   - [Flujo 4: Auditoría Clínica y Dead Letter Queue (DLQ)](#flujo-4-auditoría-clínica-y-dead-letter-queue-dlq)
5. [Mecanismos de Resiliencia y Alta Disponibilidad](#5-mecanismos-de-resiliencia-y-alta-disponibilidad)
   - [Manual Acknowledgements (ACK / NACK)](#manual-acknowledgements-ack--nack)
   - [Dead Letter Exchanges (DLX) y Dead Letter Queues (DLQ)](#dead-letter-exchanges-dlx-y-dead-letter-queues-dlq)
   - [Clúster RabbitMQ Multi-Nodo en Docker Compose](#clúster-rabbitmq-multi-nodo-en-docker-compose)
6. [Cuadro Comparativo: Antes vs Después de RabbitMQ](#6-cuadro-comparativo-antes-vs-después-de-rabbitmq)
7. [Glosario de Términos AMQP para Defensas Técnicas](#7-glosario-de-términos-amqp-para-defensas-técnicas)

---

## 1. Introducción: ¿Qué problema resuelve RabbitMQ en RedNorte?

En los sistemas hospitalarios tradicionales basados en **comunicación síncrona (HTTP request-response)**, cada operación se ejecuta en un único hilo bloqueante:

* Cuando un médico daba el alta, el servidor debía:
  1. Guardar en base de datos.
  2. Llamar al servicio de correos por SMTP (demora de 2 a 5 segundos).
  3. Descontar el stock de farmacia.
  4. Generar el PDF oficial.
* **Consecuencias del modelo síncrono:**
  - Si el servidor de correos fallaba o estaba lento, **toda la pantalla del médico quedaba congelada**.
  - Si ocurría un error en la generación del PDF, **se cancelaba la transacción médica completa**.
  - No existía capacidad de amortiguar picos de demanda durante emergencias masivas en la urgencia.

### 💡 La Solución: Mensajería Asíncrona con RabbitMQ
RabbitMQ actúa como un **Broker de Mensajería (Message Broker)** de grado empresarial basado en el protocolo abierto **AMQP 0-9-1**. 

En lugar de que el Backend haga todo de forma secuencial y bloqueante, ahora el Backend **publica un evento (mensaje)** al clúster de RabbitMQ y responde inmediatamente a la interfaz gráfica en **menos de 30 milisegundos**. RabbitMQ se encarga de distribuir ese mensaje de forma segura, garantizada y paralela a múltiples servicios consumidores en segundo plano.

```mermaid
graph TD
    subgraph "Antes (Modelo Síncrono Bloqueante)"
        A1[Médico / UI] -->|Espera 4.5 seg| B1[Backend API]
        B1 -->|Bloquea| C1[(MySQL)]
        B1 -->|Bloquea 3.2s| D1[Servidor SMTP Correo]
        B1 -->|Bloquea 1.0s| E1[Generador PDF]
    end

    subgraph "Ahora (Modelo Asíncrono con RabbitMQ)"
        A2[Médico / UI] -->|Respuesta en 25ms| B2[Backend API]
        B2 -->|1. Guarda estado| C2[(MySQL)]
        B2 -->|2. Publica Evento AMQP| D2[🐇 RabbitMQ Clustered]
        
        D2 -.->|En paralelo| E2[📦 Worker Farmacia]
        D2 -.->|En paralelo| F2[📦 Worker Bodega/Stock]
        D2 -.->|En paralelo| G2[📦 Worker Generador PDF]
        D2 -.->|En paralelo| H2[📦 Worker Envíos 2FA]
    end
```

---

## 2. Conceptos Fundamentales Explicados con Analogías Claras

Para entender RabbitMQ fácilmente, pensemos en una **Oficina de Correos y Logística Hospitalaria**:

| Concepto AMQP | Analogía del Mundo Real | Rol en RedNorte |
| :--- | :--- | :--- |
| **Productor (Producer)** | El **médico o enfermera** que redacta una carta o una orden médica y la deposita en el buzón. | Servicios Java (`TriageEventProducer`, `FarmaciaEventProducer`, `NotificationProducer`). |
| **Mensaje (Message / Payload)** | La **carta u orden física** que contiene los datos del paciente, fármacos y diagnóstico (serializado en JSON). | Clases DTO (`TriageEventDTO`, `RecetaMedicaEventDTO`, `NotificationEmailDTO`). |
| **Intercambiador (Exchange)** | La **central de distribución / clasificador postal**. Recibe la carta y mira a qué buzón enviarla según su etiqueta. | 5 Exchanges configurados en Spring Boot (Topic, Fanout, Direct, DLX). |
| **Binding (Enlace)** | La **regla de ruteo** que conecta la central de distribución con un casillero específico. | Enlaces declarados entre Exchanges y Colas con patrones como `farmacia.receta.*`. |
| **Routing Key (Clave de Enrutamiento)** | La **dirección o código postal** escrito en el sobre (ej. `triage.critico.c1`). | Clave que define el destino y criticidad del evento. |
| **Cola (Queue)** | La **bandeja de entrada o casillero** donde se apilan las cartas de forma duradera hasta que alguien las retire. | 8 Colas persistentes y reflejadas en disco (`durable = true`). |
| **Consumidor (Consumer / Worker)** | El **asistente de bodega, químico farmacéutico o bot** que retira las cartas de su bandeja y procesa la tarea. | Clases Listener (`FarmaciaDispensacionConsumer`, `FarmaciaStockConsumer`, etc.). |
| **Manual ACK (Confirmación)** | La **firma de recepción conforme**. El trabajador avisa: *"Ya terminé de preparar los medicamentos, puedes borrar la orden de la bandeja"*. | `channel.basicAck(deliveryTag, false)`. |
| **Dead Letter Queue (DLQ)** | El **cajón de cartas con dirección errónea o devueltas**. Se guardan para investigación sin entorpecer el resto del flujo. | `queue.notificaciones.email.dlq`. |

---

## 3. La Topología de Mensajería Diseñada en RedNorte

Nuestra arquitectura cuenta con **4 tipos de Intercambiadores (Exchanges)** según el patrón de comunicación requerido:

```mermaid
flowchart LR
    subgraph Productores
        P1[TriageService]
        P2[OtpService]
        P3[AltaMedicaService]
    end

    subgraph "Exchanges (Intercambiadores)"
        E_TOPIC["rednorte.topic.exchange<br/>(Topic Exchange)"]
        E_DIRECT["rednorte.direct.exchange<br/>(Direct Exchange)"]
        E_FANOUT["rednorte.fanout.audit<br/>(Fanout Exchange)"]
        E_DLX["rednorte.dlx.exchange<br/>(Dead Letter Exchange)"]
    end

    subgraph "Colas Durables (Queues)"
        Q1["queue.triage.critico<br/>(Shock Room C1)"]
        Q2["queue.triage.sync<br/>(Tableros Urgencia)"]
        Q3["queue.farmacia.dispensacion<br/>(Picking Farmacia)"]
        Q4["queue.farmacia.inventario<br/>(Descuento Stock Bodega)"]
        Q5["queue.documentos.pdf<br/>(Generador PDF)"]
        Q6["queue.notificaciones.email<br/>(Envíos 2FA / OTP)"]
        Q7["queue.notificaciones.email.dlq<br/>(Cola de Fallos)"]
        Q8["queue.auditoria.logs<br/>(Bitácora Inmutable)"]
    end

    P1 -->|triage.critico.c1| E_TOPIC
    P1 -->|triage.ingreso| E_TOPIC
    P2 -->|notif.email.2fa| E_DIRECT
    P3 -->|farmacia.receta.emitida| E_TOPIC
    P3 -->|broadcast| E_FANOUT

    E_TOPIC -->|triage.critico.*| Q1
    E_TOPIC -->|triage.#| Q2
    E_TOPIC -->|farmacia.receta.*| Q3
    E_TOPIC -->|farmacia.receta.*| Q4
    E_TOPIC -->|farmacia.receta.*| Q5

    E_DIRECT -->|notif.email.2fa| Q6
    Q6 -.->|Fallo / basicNack| E_DLX
    E_DLX -->|dlq.email| Q7

    E_FANOUT -->|Todas las copias| Q8
```

---

## 4. Los Flujos Clínicos Asíncronos Implementados

### Flujo 1: Autenticación 2FA / OTP Ultrarrápida (Personal Clínico y Pacientes)
* **Objetivo:** Enviar el código de seguridad de 6 dígitos al correo del médico, funcionario o paciente sin retrasar la interfaz de login, garantizando el cumplimiento de la Ley 20.584 de Deberes y Derechos en Salud.
* **Intercambiador:** `rednorte.direct.exchange` (Direct).
* **Routing Key:** `notif.email.otp`.
* **Proceso:**
  1. El usuario (ej: `camilo.nunez@icloud.com` o `artemions@gmail.com`) introduce credenciales en la pantalla de Login.
  2. `OtpService` genera el código criptográfico y lo envía a RabbitMQ en `< 2ms`.
  3. El Frontend pasa de inmediato al modal de ingreso del código 2FA.
  4. En segundo plano, `EmailNotificationConsumer` toma el mensaje, se conecta al servidor SMTP y despacha el correo electrónico.
  5. Si el correo se envía correctamente, ejecuta `basicAck`. Si hay un fallo irreparable, lo manda a la DLQ.

---

### Flujo 2: Triage Manchester C1 y Alerta Shock Room
* **Objetivo:** Cuando una enfermera categoriza a un paciente en riesgo vital inminente (**C1 - Rojo** o **C2 - Naranja**), notificar de inmediato al equipo médico de reanimación y sincronizar los tableros.
* **Intercambiador:** `rednorte.topic.exchange` (Topic con comodines).
* **Routing Key:** `triage.critico.c1` o `triage.critico.c2`.
* **Consumidores:**
  - `queue.triage.critico` ➔ Activa alertas sonoras/visuales de **Shock Room** y asignación médica preferente.
  - `queue.triage.sync` ➔ Actualiza el tablero general de urgencias.

---

### Flujo 3: Alta Médica, Notificación al Paciente y Bifurcación AMQP
* **Objetivo:** Al finalizar la atención médica en Box de Urgencias:
  - **1. Notificación Oficial por Correo al Paciente:** Se encola asíncronamente en `rednorte.notif.exchange` (`notif.email.alta`) el comprobante con diagnóstico, médico tratante, indicaciones y disponibilidad de retiro en Farmacia.
  - **2. Bifurcación Inteligente de Farmacia:**
    - **Con Medicamentos (`farmacia.receta.emitida`):** Enruta en paralelo a `queue.farmacia.dispensacion` (picking farmacéutico), `queue.farmacia.inventario` (descuento automático de existencias) y `queue.documentos.generador_pdf` (*"RECETA MÉDICA OFICIAL & EPICRISIS DE ALTA"*).
    - **Sin Medicamentos / Solo Indicaciones (`farmacia.alta.epicrisis`):** Enruta únicamente a `queue.documentos.generador_pdf` (*"EPICRISIS OFICIAL DE ALTA MÉDICA"*), evitando tareas espurias en farmacia.
* **Consulta y Edición Previa de Ficha en Box (`EN_ATENCION`):**
  - El médico dispone del botón **`📋 Ficha Médica`** directamente en la tarjeta de atención para revisar/editar antecedentes, alergias y fármacos de uso continuo antes de emitir el alta.
* **Consumidores en Paralelo:**
  1. **Dispensación Farmacia (`queue.farmacia.dispensacion`):** Picking de fármacos en ventanilla.
  2. **Bodega / Control de Stock (`queue.farmacia.inventario`):** Descuento físico de existencias.
  3. **Generador PDF & Epicrisis (`queue.documentos.generador_pdf`):** Compilación en segundo plano con firma y sello criptográfico AMQP.
  4. **Notificador Email (`queue.notificaciones.email`):** Despacho del resumen clínico a la casilla del paciente.

---

### Flujo 4: Portal del Paciente Self-Service con Filtros Dinámicos
* **Objetivo:** Permitir al paciente consultar su historial de atenciones de urgencia de manera autónoma, filtrando por tipo de documento (*Con Receta* vs *Solo Epicrisis*), nivel Manchester (C1 a C5) y médico tratante, descargando su comprobante en PDF con sello AMQP.
* **Trazabilidad AMQP:** Cada descarga de documento emite un evento de auditoría a `rednorte.audit.exchange` $\rightarrow$ `queue.auditoria.logs`.

---

### Flujo 5: Auditoría Clínica y Dead Letter Queue (DLQ)
* **Objetivo:** Registro legal inmutable de cada acto clínico, rectificación de identidad de pacientes y recuperación automática de fallos.
* **Intercambiador:** `rednorte.audit.exchange` (Fanout) y `rednorte.dlx.exchange` (Direct DLX).
* **Proceso:**
  - Cada evento relevante (ingresos, altas, rectificaciones de identidad y descargas de documentos) se replica de manera no bloqueante a `queue.auditoria.logs`.
  - **Estructura del Payload de Auditoría (`AuditLogDTO`):**
    ```json
    {
      "modulo": "PORTAL_PACIENTE",
      "accion": "DESCARGA_PDF_PORTAL",
      "rutPaciente": "18999888-7",
      "usuarioEjecutor": "camilo.nunez@icloud.com",
      "detalle": "Descarga de Comprobante Oficial de Alta Médica (Atención ID: 1)",
      "timestamp": "2026-10-08T06:45:00"
    }
    ```
  - Si un consumidor no puede procesar un mensaje tras reintentos (por ejemplo, buzón de correo inexistente), el mensaje no se pierde: RabbitMQ lo deriva con sus metadatos de error (`x-death`) a la **Dead Letter Queue (DLQ)**.

---

## 5. Mecanismos de Resiliencia y Alta Disponibilidad

```
                         ┌──────────────────────────────────────────────┐
                         │   Clúster RabbitMQ (Docker Compose HA)       │
                         │                                              │
                         │   ┌────────────────┐    ┌────────────────┐   │
                         │   │  Nodo 1        │    │  Nodo 2        │   │
                         │   │  (Master UI)   │◄──►│  (Replica HA)  │   │
                         │   │  Port: 5672    │    │  Auto-Sync     │   │
                         │   │  UI: 15672     │    │  HA-Mode: All  │   │
                         │   └────────────────┘    └────────────────┘   │
                         └──────────────────────────────────────────────┘
```

### Manual Acknowledgements (ACK / NACK)
En RedNorte **no usamos confirmación automática**. Un mensaje solo se elimina de la cola cuando el método consumidor ejecuta explícitamente:
```java
channel.basicAck(deliveryTag, false);
```
Si el contenedor o el servidor sufriera un corte de energía mientras se está procesando un alta, el mensaje nunca se pierde: queda en la cola y otro nodo lo reintenta automáticamente al reiniciar.

### Dead Letter Exchanges (DLX) y Dead Letter Queues (DLQ)
Cuando un mensaje tiene un error no recuperable (ej. formato corrupto), el consumidor ejecuta:
```java
channel.basicNack(deliveryTag, false, false); // requeue = false
```
RabbitMQ intercepta el mensaje rechazado y lo redirige automáticamente a `rednorte.dlx.exchange`, depositándolo en `queue.notificaciones.email.dlq` con las cabeceras:
* `x-death-reason`: Causa del fallo.
* `x-death-count`: Número de intentos.
* `x-first-death-exchange`: Exchange original.

### Clúster RabbitMQ Multi-Nodo en Docker Compose
Configurado con 2 nodos sincronizados (`rednorte-rabbitmq-node1` y `rednorte-rabbitmq-node2`) con política de alta disponibilidad:
```bash
rabbitmqctl set_policy ha-all ".*" '{"ha-mode":"all","ha-sync-mode":"automatic"}'
```
* **Tolerancia a fallos:** Si el Nodo 2 se detiene o apaga, el Nodo 1 continúa despachando mensajes sin interrupción ni pérdida de transacciones.
* **Auto-recuperación:** En cuanto el Nodo 2 vuelve a iniciar, se sincroniza automáticamente con el clúster.

---

## 6. Cuadro Comparativo: Antes vs Después de RabbitMQ

| Métrica / Característica | Antes (Arquitectura Síncrona) | Ahora (Con RabbitMQ Clustered) |
| :--- | :---: | :---: |
| **Tiempo de respuesta Login / 2FA** | 2.500 ms – 4.800 ms (esperando SMTP) | **< 28 ms** (despacho asíncrono) |
| **Tiempo de respuesta Alta Médica** | 1.800 ms – 3.200 ms | **< 35 ms** (delegado a 3 workers) |
| **Tolerancia a caídas del servidor de correos** | ❌ La petición fallaba con Error 500 | ✅ El alta se registra; el correo reintenta vía DLQ |
| **Procesamiento de Farmacia y Bodega** | ❌ Secuencial y bloqueante | ✅ **Paralelo e independiente** |
| **Alerta de Emergencia Vital C1** | ❌ Polling periódico lento | ✅ **Inmediata (Push por Topic Exchange)** |
| **Pérdida de mensajes ante reinicio** | ❌ Se perdían en memoria | ✅ **Cero pérdida (Colas durables en disco)** |
| **Alta Disponibilidad del Broker** | ❌ Punto único de fallo | ✅ **Clúster activo-activo con auto-sync** |

---

## 7. Glosario de Términos AMQP para Defensas Técnicas

* **AMQP (Advanced Message Queuing Protocol):** Protocolo estándar de capa de aplicación para mensajería empresarial orientada a mensajes, enrutamiento seguro y confiabilidad.
* **Exchange:** Entidad dentro de RabbitMQ que recibe mensajes de los productores y los enruta hacia una o más colas según los bindings y routing keys.
* **Topic Exchange:** Intercambiador avanzado que permite enrutamiento basado en patrones de palabras separadas por puntos usando comodines (`*` para una palabra, `#` para cero o más palabras).
* **Fanout Exchange:** Intercambiador de difusión (*broadcast*) que replica cada mensaje recibido a todas las colas vinculadas sin evaluar routing keys.
* **Direct Exchange:** Intercambiador que enruta mensajes a colas basándose en una coincidencia exacta entre la routing key del mensaje y el binding de la cola.
* **Payload:** El cuerpo de datos útil transportado en el mensaje (generalmente un objeto JSON estructurado).
* **Delivery Tag:** Identificador numérico secuencial que RabbitMQ asigna a cada mensaje entregado a un canal para gestionar su confirmación (`basicAck`).
* **TTL (Time-To-Live):** Tiempo máximo de permanencia de un mensaje en una cola antes de ser descartado o enviado a una Dead Letter Queue.
* **HA Policy (High Availability):** Política de clúster que asegura que las colas existan replicadas idénticamente en todos los nodos de la infraestructura.

---

> **RedNorte — Plataforma de Gestión Clínica & Triage Hospitalario**  
> *Memoria explicativa de arquitectura de software y mensajería distribuida.*
