# 📘 Arquitectura de Mensajería Asíncrona con RabbitMQ Cluster — RedNorte

**Proyecto:** Sistema de Gestión Hospitalaria, Triage Clínico y Ficha Médica — RedNorte  
**Versión:** 1.1.0 (Producción / Homelab)  
**Autor:** Equipo de Arquitectura & Desarrollo Senior RedNorte  
**Fecha:** Octubre 2026  

---

## 📑 Tabla de Contenidos
1. [Resumen Ejecutivo y Justificación](#1-resumen-ejecutivo-y-justificación)
2. [Análisis de Roles de Usuario e Impacto en el Modelo](#2-análisis-de-roles-de-usuario-e-impacto-en-el-modelo)
3. [Flujos de Negocio Clínico Desacoplados](#3-flujos-de-negocio-clínico-desacoplados)
   - [Flujo 1: Categorización y Triage de Urgencias C1-C5 (Topic Pub/Sub)](#flujo-1-categorización-y-triage-de-urgencias-topic-pubsub)
   - [Flujo 2: Receta Electrónica, Despacho en Farmacia y Generador de PDF (Direct & Fanout)](#flujo-2-receta-electrónica-despacho-en-farmacia-y-generador-de-pdf)
   - [Flujo 3: Notificaciones OTP 2FA y Comunicaciones al Paciente (Direct con DLX/DLQ)](#flujo-3-notificaciones-otp-2fa-y-comunicaciones-al-paciente)
   - [Flujo 4: Trazabilidad y Auditoría Legal Hospitalaria (Fanout Broadcast)](#flujo-4-trazabilidad-y-auditoría-legal-hospitalaria)
4. [Topología de Mensajería AMQP (Exchanges, Colas y Routing Keys)](#4-topología-de-mensajería-amqp)
5. [Patrones de Resiliencia, Durabilidad y Manual ACK](#5-patrones-de-resiliencia-durabilidad-y-manual-ack)
6. [Estrategia de Dead Letter Exchanges (DLX) y Dead Letter Queues (DLQ)](#6-estrategia-de-dead-letter-exchanges-dlx-y-dead-letter-queues-dlq)
7. [Clúster de RabbitMQ en Alta Disponibilidad con Docker Compose](#7-clúster-de-rabbitmq-con-docker-compose)
8. [Guía de Implementación Técnica en Spring Boot 3.5](#8-guía-de-implementación-técnica-en-spring-boot-35)
9. [Matriz de Pruebas y Validación de Resiliencia](#9-matriz-de-pruebas-y-validación)

---

## 1. Resumen Ejecutivo y Justificación

En un entorno hospitalario crítico como **RedNorte**, la atención médica y el triage no pueden verse degradados por latencias en servicios externos (envío de correos SMTP, generación pesada de documentos PDF o sincronización de inventario en bodega).

La incorporación de **RabbitMQ** como message broker empresarial permite:
- **Respuesta Ultrarrápida en Frontend (< 50ms):** Las operaciones de admisión, triage y alta responden inmediatamente al usuario mientras las tareas secundarias se procesan en segundo plano.
- **Desacoplamiento Total:** Los fallos en servicios de correo, farmacia o reportería no bloquean los flujos clínicos vitales.
- **Tolerancia a Fallos y Reintentos (DLQ):** Ningún mensaje clínico crítico, receta médica o código OTP se pierde; los fallos transitorios se reintentan y los permanentes se aíslan en Dead Letter Queues para su análisis.
- **Alta Disponibilidad:** Despliegue en clúster multi-nodo para garantizar continuidad operativa 24/7.

```mermaid
flowchart TD
    subgraph Productores_Clinicos [Eventos de Negocio en Spring Boot]
        P1[Enfermería: Triage C1-C5] -->|HTTP POST| S1[Spring Boot API]
        P2[Médico: Alta + Receta Rx] -->|HTTP POST| S1
        P3[Auth: Solicitud OTP 2FA] -->|HTTP POST| S1
        P4[Admisión: Ingreso DAU] -->|HTTP POST| S1
    end

    subgraph RabbitMQ_Exchanges [Exchanges del Broker]
        S1 -->|triage.critico.c1| EX1[Topic: rednorte.triage.exchange]
        S1 -->|farmacia.receta.emitida / farmacia.alta.epicrisis| EX2[Topic: rednorte.farmacia.exchange]
        S1 -->|notif.email.otp| EX3[Direct: rednorte.notif.exchange]
        S1 -->|audit.evento| EX4[Fanout: rednorte.audit.exchange]
    end

    subgraph Colas_RabbitMQ [Colas de Procesamiento Asíncrono]
        EX1 -->|triage.critico.*| Q1[queue.triage.alertas_criticas]
        EX1 -->|triage.#| Q2[queue.triage.sincronizacion]
        
        EX2 -->|farmacia.receta.* (Con Fármacos)| Q3[queue.farmacia.dispensacion]
        EX2 -->|farmacia.receta.* (Con Fármacos)| Q4[queue.farmacia.inventario]
        EX2 -->|farmacia.# (Alta con/sin Fármacos)| Q5[queue.documentos.generador_pdf]
        
        EX3 -->|notif.email.*| Q6[queue.notificaciones.email]
        EX4 --> Q7[queue.auditoria.logs]
    end

    subgraph Resiliencia_DLX_DLQ [Dead Letter Exchange & Queue]
        Q6 -.->|Error SMTP / 3 reintentos| DLX[DLX: rednorte.dlx.exchange]
        DLX --> DLQ[queue.notificaciones.email.dlq]
    end

    subgraph Consumidores_Workers [Workers en Background]
        Q1 --> W1[🚨 Alerta Inmediata Shock Room / Box Reanimación]
        Q2 --> W2[🔄 Firebase RTDB Sync & Sockets]
        Q3 --> W3[💊 Pantalla de Picking en Farmacia Hospitalaria]
        Q4 --> W4[📦 Actualizador de Stock en Bodega]
        Q5 --> W5[📄 Generador de PDF de Receta y Epicrisis]
        Q6 --> W6[📧 JavaMailSender Asíncrono]
        Q7 --> W7[⚖️ Historial Clínico Inmutable]
        DLQ --> W8[🛡️ Dead Letter Monitor & Alertas Admin]
    end
```

---

## 2. Análisis de Roles de Usuario e Impacto en el Modelo

### ¿Es necesario crear nuevos roles en el sistema?
**No es obligatorio.** La arquitectura asíncrona está diseñada para operar de forma transparente aprovechando los roles que el sistema ya posee:

| Rol Existente | Participación en el Flujo Asíncrono | Impacto en Interfaz (UI) |
| :--- | :--- | :--- |
| **🩺 Médico (`ROLE_MEDICO`)** | **Emisor de la Receta / Alta:** Al finalizar la consulta y prescribir los fármacos del vademécum (Amoxicilina, Paracetamol, etc.), el sistema publica el evento a RabbitMQ de forma invisible. | Ningún cambio molesto; la acción de dar el alta es ahora instantánea (< 50ms). |
| **👩‍⚕️ Enfermera (`ROLE_ENFERMERA`)** | **Emisora de Triage:** Al clasificar los signos vitales y el nivel Manchester, emite el evento de categorización. | Respuesta inmediata al confirmar la evaluación. |
| **📋 Admisión (`ROLE_ADMISION`)** | **Emisora de Ingreso:** Registra el DAU y emite el evento de llegada a sala de espera. | Cero latencia en ventanilla de atención. |
| **👑 Administrador (`ROLE_ADMIN`)** | **Supervisor:** Monitorea las métricas del clúster RabbitMQ, el tráfico de mensajes y las alertas de la Dead Letter Queue (DLQ). | Acceso directo al panel RabbitMQ Management UI (`:15672`). |
| **👤 Paciente (`ROLE_PACIENTE`)** | **Receptor:** Recibe la receta digital en PDF y la notificación de que sus medicamentos están listos para retiro. | Consulta su receta emitida en tiempo real. |

> [!NOTE]
> **Extensibilidad Futura Opcional:** Si en el futuro se deseara añadir un rol exclusivo para el químico farmacéutico (`ROLE_FARMACIA`), nuestra estructura de base de datos (`usuario_roles` M:N) y el **Superuser Switcher** permiten agregarlo en cualquier momento sin rehacer la arquitectura.

---

## 3. Flujos de Negocio Clínico Desacoplados

### Flujo 1: Categorización y Triage de Urgencias (Topic Pub/Sub)
* **Emisor:** Enfermera evaluando triage en el box.
* **Exchange:** `rednorte.triage.exchange` (Tipo: `topic`).
* **Routing Keys:**
  - `triage.critico.c1` $\rightarrow$ Paciente en paro / riesgo vital inminente.
  - `triage.critico.c2` $\rightarrow$ Emergencia severa / dolor torácico / hipoxia.
  - `triage.estandar.c3` $\rightarrow$ Urgencia relativa.
  - `triage.estandar.c4` / `triage.estandar.c5` $\rightarrow$ Menos urgente / Ambulatorio.
* **Comportamiento Pub/Sub:**
  - `queue.triage.alertas_criticas` (binding: `triage.critico.*`): Notificación prioritaria a médicos de urgencia y pre-reserva del *Box de Reanimación (Shock Room)*.
  - `queue.triage.sincronizacion` (binding: `triage.#`): Sincroniza tableros de espera en tiempo real.

---

### Flujo 2: Bifurcación AMQP de Alta Médica (Topic Routing & Generador de Epicrisis/Receta)
* **Emisor:** Médico al completar la atención de urgencia en el modal de alta clínica.
* **Exchange:** `rednorte.farmacia.exchange` (Tipo: `topic`).
* **Bifurcación Inteligente según Prescripción de Medicamentos:**
  - **Caso A (Con Fármacos prescritos):** Routing Key `farmacia.receta.emitida`.
    1. **Dispensación / Picking (`queue.farmacia.dispensacion` via `farmacia.receta.*`):** Se crea la orden de preparación en Farmacia Hospitalaria para que el técnico aliste los medicamentos.
    2. **Control de Stock (`queue.farmacia.inventario` via `farmacia.receta.*`):** Descuenta las unidades del inventario sin bloquear la transacción principal.
    3. **Generador de PDF (`queue.documentos.generador_pdf` via `farmacia.#`):** Compila el documento oficial con título *"RECETA MÉDICA OFICIAL & EPICRISIS DE ALTA"*, tabla de fármacos, posología, firma y hash AMQP.
  - **Caso B (Sin Fármacos prescritos - Ej: Alta simple, reposo o derivación):** Routing Key `farmacia.alta.epicrisis`.
    1. **Omisión de Farmacia:** No viaja a `queue.farmacia.dispensacion` ni a `queue.farmacia.inventario`, evitando pedidos fantasma en farmacia.
    2. **Generador de Epicrisis (`queue.documentos.generador_pdf` via `farmacia.#`):** Compila el documento oficial con título *"EPICRISIS OFICIAL DE ALTA MÉDICA"*, diagnóstico CIE-10, anamnesis e indicaciones generales.

---

### Flujo 2.1: Portal del Paciente (Self-Service Multi-Criterio, Descarga de Documentos y Auditoría AMQP)
* **Actor:** Pacientes registrados y superusuarios homologados (`camilo.nunez@icloud.com` y `artemions@gmail.com`).
* **Seguridad y 2FA:** Acceso protegido por **Doble Factor de Autenticación (2FA / OTP vía RabbitMQ)**, asegurando la confidencialidad de los datos sensibles de salud (Ley 20.584).
* **Filtros Multi-Criterio (UI/UX Pulido):**
  - Búsqueda en tiempo real por diagnósticos CIE-10, médicos tratantes o principios activos.
  - Filtro por tipo de documento: *💊 Con Receta de Fármacos* vs *📄 Solo Epicrisis de Alta*.
  - Filtro por nivel de urgencia Manchester (C1 a C5) y médico tratante.
* **Auditoría AMQP:** Cada consulta y descarga de PDF emite un evento `AuditLogDTO` hacia `rednorte.audit.exchange` con acuse manual (`basicAck`).

---

### Flujo 2.2: Consulta y Edición de Ficha Clínica en Box de Atención (`EN_ATENCION`)
* **Actor:** Médico de Urgencia en proceso de atención directa en Box.
* **Integración Clínica & UX:**
  - En la tarjeta del paciente en atención (`EN_ATENCION`), se incorpora el botón inteligente **`📋 Ficha Médica`** junto al botón de **`🩺 Dar Alta`**.
  - Permite al facultativo consultar antecedentes mórbidos, cirugías, alergias y fármacos de uso continuo antes de prescribir medicamentos, previniendo reacciones adversas y errores de medicación.
  - Al editar los datos clínicos sensibles (vía `PUT /api/pacientes/rut/{rut}`), las modificaciones se sincronizan en tiempo real con el tablero de triage y alimentan directamente el payload del futuro evento de alta (`farmacia.receta.emitida` o `farmacia.alta.epicrisis`).
  - **Navegación con Retorno Contextual:** El sistema preserva el origen (`vistaOrigen = 'triage'`), permitiendo al médico regresar instantáneamente al Box con un solo clic en *"← Volver a Triage"*.

---

### Flujo 3: Notificaciones OTP 2FA y Despacho Asíncrono de Comprobantes de Alta (Direct con DLX/DLQ)
* **Emisor:** Módulo de autenticación (Login 2FA para médicos, funcionarios y pacientes) y Servicio de Altas Médicas (`TriageService`).
* **Exchange:** `rednorte.notif.exchange` (Tipo: `direct`).
* **Routing Keys:**
  - `notif.email.otp`: Código de 6 dígitos enviado en `< 20ms` al correo personal del usuario.
  - `notif.email.alta`: Despacho automático y desacoplado del **Comprobante Oficial de Alta & Receta Médica** al correo electrónico del paciente con resumen de diagnóstico, indicaciones y enlace al Portal del Paciente.
* **Resiliencia con Dead Letter Queue (DLQ):**
  - Si el servidor SMTP externo experimenta micro-cortes, el mensaje se reintenta hasta 3 veces antes de canalizarse a `queue.notificaciones.email.dlq` sin interrumpir la experiencia del usuario ni del médico.

---

### Flujo 4: Trazabilidad y Auditoría Legal Hospitalaria (Fanout Broadcast)
* **Emisor:** Eventos de clasificación clínica, emisión de altas, rectificaciones de identidad y descargas de documentos desde el Portal del Paciente.
* **Exchange:** `rednorte.audit.exchange` (Tipo: `fanout`).
* **Comportamiento:** Difusión masiva hacia `queue.auditoria.logs` para cumplimiento de la **Ley 20.584 de Derechos y Deberes del Paciente** y la **Ley 19.799 sobre Documentos Electrónicos y Firma Digital**.

---

## 4. Topología de Mensajería AMQP

### Tabla de Exchanges
| Nombre del Exchange | Tipo | Durabilidad | Propósito Clínico |
| :--- | :---: | :---: | :--- |
| `rednorte.triage.exchange` | `topic` | `Durable` | Distribución de eventos de triage categorizados por criticidad (C1–C5). |
| `rednorte.farmacia.exchange` | `direct` | `Durable` | Despacho de recetas electrónicas, control de stock y generación de PDFs. |
| `rednorte.notif.exchange` | `direct` | `Durable` | Enrutamiento de emails transaccionales (OTP 2FA, confirmaciones). |
| `rednorte.audit.exchange` | `fanout` | `Durable` | Difusión broadcast de eventos clínicos para auditoría inmutable. |
| `rednorte.dlx.exchange` | `direct` | `Durable` | **Dead Letter Exchange** para canalizar mensajes fallidos. |

### Tabla de Colas y Argumentos de Resiliencia
| Nombre de la Cola | Durabilidad | Argumentos Especiales | Propósito |
| :--- | :---: | :--- | :--- |
| `queue.triage.alertas_criticas` | `Durable` | `x-max-priority`: 10 | Recepción de emergencias vitales C1/C2. |
| `queue.triage.sincronizacion` | `Durable` | `x-message-ttl`: 120000 | Sincronización de tableros de espera. |
| `queue.farmacia.dispensacion` | `Durable` | `x-queue-type`: `quorum` | Pantalla de preparación de recetas en farmacia. |
| `queue.farmacia.inventario` | `Durable` | `x-queue-type`: `quorum` | Actualización asíncrona de existencias de bodega. |
| `queue.documentos.generador_pdf`| `Durable` | `x-message-ttl`: 600000 | Renderizado pesado de documentos PDF. |
| `queue.notificaciones.email` | `Durable` | `x-dead-letter-exchange`: `rednorte.dlx.exchange`<br>`x-dead-letter-routing-key`: `dlq.email` | Procesamiento de emails con respaldo DLQ. |
| `queue.notificaciones.email.dlq`| `Durable` | N/A | **Dead Letter Queue:** Almacén de correos fallidos. |
| `queue.auditoria.logs` | `Durable` | `x-queue-type`: `quorum` | Registro inmutable de auditoría médica. |

### Tabla de Bindings y Routing Keys
| Origen (Exchange) | Destino (Cola) | Routing Key | Patrón AMQP |
| :--- | :--- | :---: | :---: |
| `rednorte.triage.exchange` | `queue.triage.alertas_criticas` | `triage.critico.*` | Topic (C1, C2) |
| `rednorte.triage.exchange` | `queue.triage.sincronizacion` | `triage.#` | Topic (Todos los eventos) |
| `rednorte.farmacia.exchange` | `queue.farmacia.dispensacion` | `farmacia.receta.*` | Topic (Solo con Fármacos) |
| `rednorte.farmacia.exchange` | `queue.farmacia.inventario` | `farmacia.receta.*` | Topic (Solo con Fármacos) |
| `rednorte.farmacia.exchange` | `queue.documentos.generador_pdf`| `farmacia.#` | Topic (Altas con o sin Fármacos) |
| `rednorte.notif.exchange` | `queue.notificaciones.email` | `notif.email.*` | Direct |
| `rednorte.audit.exchange` | `queue.auditoria.logs` | *(Sin routing key)* | Fanout |
| `rednorte.dlx.exchange` | `queue.notificaciones.email.dlq` | `dlq.email` | Direct (DLQ Handler) |

---

## 5. Patrones de Resiliencia, Durabilidad y Manual ACK

### 1. Durabilidad de Entidades y Mensajes
- Todas las colas e intercambiadores se configuran con `durable = true`.
- Los mensajes emitidos por los productores utilizan `MessageDeliveryMode.PERSISTENT`, forzando a RabbitMQ a escribirlos en disco para sobrevivir a reinicios imprevistos de los contenedores.

### 2. Manual Acknowledgements (Acuse de Recibo Manual)
Para evitar la pérdida silenciosa de mensajes en caso de que un hilo de ejecución falle en pleno procesamiento:
- El consumidor opera en modo `AcknowledgeMode.MANUAL`.
- **Procesamiento Exitoso:** Se ejecuta `channel.basicAck(tag, false)` confirmando la remoción del mensaje de la cola.
- **Fallo Transitorio (ej. micro-corte de red):** Se ejecuta `channel.basicNack(tag, false, true)` para reencolar el mensaje inmediatamente.
- **Fallo Permanente / Límite de Reintentos:** Se ejecuta `channel.basicNack(tag, false, false)` $\rightarrow$ RabbitMQ enruta automáticamente el mensaje hacia el **Dead Letter Exchange (DLX)**.

---

## 6. Estrategia de Dead Letter Exchanges (DLX) y Dead Letter Queues (DLQ)

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuario / Médico
    participant API as Spring Boot API
    participant Ex as rednorte.notif.exchange
    participant Q as queue.notificaciones.email
    participant W as Consumer Worker (SMTP)
    participant DLX as rednorte.dlx.exchange
    participant DLQ as queue.notificaciones.email.dlq
    participant Mon as Administrador / Monitor DLQ

    U->>API: Solicita OTP o Firma Alta
    API->>Ex: Publica Notificación (Persistent)
    Ex->>Q: Enruta mensaje
    API-->>U: Respuesta HTTP 200 OK Inmediata
    
    Q->>W: Entrega mensaje para envío
    Note over W: Intento 1: Error SMTP Timeout<br/>Intento 2: Error SMTP Timeout<br/>Intento 3: Fallo Definitivo
    W->>Q: channel.basicNack(requeue = false)
    Q->>DLX: Desvía a Dead Letter Exchange
    DLX->>DLQ: Almacena en Dead Letter Queue (con headers x-death)
    DLQ->>Mon: Dispara Alerta de Mensaje Fallido
```

### Inspección del Header `x-death`
Cuando un mensaje ingresa a la DLQ, RabbitMQ adjunta automáticamente metadatos en los encabezados del mensaje:
- **`reason`:** Causa de descarte (`rejected`, `expired`, `maxlen`).
- **`queue`:** Cola original de procedencia (`queue.notificaciones.email`).
- **`time`:** Timestamp del fallo.
- **`count`:** Número de veces que el mensaje fue redirigido.

---

## 7. Clúster de RabbitMQ con Docker Compose

Configuración de producción para un **Clúster de RabbitMQ de 2 nodos con soporte para Quorum Queues y UI de Administración**:

```yaml
version: '3.8'

services:
  # ── Nodo 1 del Clúster RabbitMQ (Master / Management) ───────────────
  rabbitmq1:
    image: rabbitmq:3.13-management-alpine
    container_name: rednorte-rabbitmq-node1
    hostname: rabbitmq1
    environment:
      RABBITMQ_ERLANG_COOKIE: "RedNorteSecretClusterCookie2026"
      RABBITMQ_DEFAULT_USER: "rednorte_admin"
      RABBITMQ_DEFAULT_PASS: "RedNorteRabbitSecure2026!"
      RABBITMQ_NODENAME: "rabbit@rabbitmq1"
    ports:
      - "5672:5672"      # AMQP Protocol
      - "15672:15672"    # Web Management UI
    volumes:
      - rabbitmq1_data:/var/lib/rabbitmq
    networks:
      - rednorte-network
    healthcheck:
      test: ["CMD", "rabbitmq-diagnostics", "check_port_connectivity"]
      interval: 10s
      timeout: 5s
      retries: 5

  # ── Nodo 2 del Clúster RabbitMQ (Replica HA) ────────────────────────
  rabbitmq2:
    image: rabbitmq:3.13-management-alpine
    container_name: rednorte-rabbitmq-node2
    hostname: rabbitmq2
    environment:
      RABBITMQ_ERLANG_COOKIE: "RedNorteSecretClusterCookie2026"
      RABBITMQ_NODENAME: "rabbit@rabbitmq2"
    volumes:
      - rabbitmq2_data:/var/lib/rabbitmq
    depends_on:
      rabbitmq1:
        condition: service_healthy
    networks:
      - rednorte-network
    entrypoint: >
      sh -c "
      rabbitmq-server -detached
      sleep 5
      rabbitmqctl wait /var/lib/rabbitmq/mnesia/rabbit@rabbitmq2.pid
      rabbitmqctl stop_app
      rabbitmqctl join_cluster rabbit@rabbitmq1
      rabbitmqctl start_app
      tail -f /dev/null
      "

volumes:
  rabbitmq1_data:
  rabbitmq2_data:

networks:
  rednorte-network:
    driver: bridge
```

---

## 8. Guía de Implementación Técnica en Spring Boot 3.5

### 1. Dependencia Maven (`pom.xml`)
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>
```

### 2. Configuración AMQP (`RabbitMQConfig.java`)
```java
package cl.duoc.rednorte.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class RabbitMQConfig {

    // ── Nombres de Exchanges ────────────────────────────────────────
    public static final String TRIAGE_EXCHANGE   = "rednorte.triage.exchange";
    public static final String FARMACIA_EXCHANGE = "rednorte.farmacia.exchange";
    public static final String NOTIF_EXCHANGE    = "rednorte.notif.exchange";
    public static final String AUDIT_EXCHANGE    = "rednorte.audit.exchange";
    public static final String DLX_EXCHANGE      = "rednorte.dlx.exchange";

    // ── Nombres de Colas ────────────────────────────────────────────
    public static final String QUEUE_TRIAGE_CRITICO   = "queue.triage.alertas_criticas";
    public static final String QUEUE_TRIAGE_SYNC      = "queue.triage.sincronizacion";
    public static final String QUEUE_FARMACIA_DISP    = "queue.farmacia.dispensacion";
    public static final String QUEUE_FARMACIA_STOCK   = "queue.farmacia.inventario";
    public static final String QUEUE_DOCS_PDF         = "queue.documentos.generador_pdf";
    public static final String QUEUE_NOTIF_EMAIL      = "queue.notificaciones.email";
    public static final String QUEUE_NOTIF_DLQ        = "queue.notificaciones.email.dlq";
    public static final String QUEUE_AUDIT_LOGS       = "queue.auditoria.logs";

    public static final String ROUTING_KEY_DLQ_EMAIL  = "dlq.email";

    // ── Exchanges ───────────────────────────────────────────────────
    @Bean
    public TopicExchange triageExchange() {
        return new TopicExchange(TRIAGE_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange farmaciaExchange() {
        return new DirectExchange(FARMACIA_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange notifExchange() {
        return new DirectExchange(NOTIF_EXCHANGE, true, false);
    }

    @Bean
    public FanoutExchange auditExchange() {
        return new FanoutExchange(AUDIT_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX_EXCHANGE, true, false);
    }

    // ── Colas Clínicas y de Farmacia ────────────────────────────────
    @Bean
    public Queue queueFarmaciaDispensacion() {
        return new Queue(QUEUE_FARMACIA_DISP, true);
    }

    @Bean
    public Queue queueFarmaciaInventario() {
        return new Queue(QUEUE_FARMACIA_STOCK, true);
    }

    @Bean
    public Queue queueDocumentosPdf() {
        return new Queue(QUEUE_DOCS_PDF, true);
    }

    @Bean
    public Queue queueNotificacionesEmail() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-dead-letter-exchange", DLX_EXCHANGE);
        args.put("x-dead-letter-routing-key", ROUTING_KEY_DLQ_EMAIL);
        args.put("x-message-ttl", 300000); // 5 minutos
        return new Queue(QUEUE_NOTIF_EMAIL, true, false, false, args);
    }

    @Bean
    public Queue queueNotificacionesDLQ() {
        return new Queue(QUEUE_NOTIF_DLQ, true);
    }

    @Bean
    public Queue queueTriageCritico() {
        return new Queue(QUEUE_TRIAGE_CRITICO, true);
    }

    @Bean
    public Queue queueTriageSync() {
        return new Queue(QUEUE_TRIAGE_SYNC, true);
    }

    @Bean
    public Queue queueAuditLogs() {
        return new Queue(QUEUE_AUDIT_LOGS, true);
    }

    // ── Bindings ────────────────────────────────────────────────────
    @Bean
    public Binding bindingFarmaciaDisp() {
        return BindingBuilder.bind(queueFarmaciaDispensacion()).to(farmaciaExchange()).with("farmacia.receta.*");
    }

    @Bean
    public Binding bindingFarmaciaStock() {
        return BindingBuilder.bind(queueFarmaciaInventario()).to(farmaciaExchange()).with("farmacia.receta.*");
    }

    @Bean
    public Binding bindingDocsPdf() {
        return BindingBuilder.bind(queueDocumentosPdf()).to(farmaciaExchange()).with("farmacia.receta.*");
    }

    @Bean
    public Binding bindingTriageCritico() {
        return BindingBuilder.bind(queueTriageCritico()).to(triageExchange()).with("triage.critico.*");
    }

    @Bean
    public Binding bindingTriageSync() {
        return BindingBuilder.bind(queueTriageSync()).to(triageExchange()).with("triage.#");
    }

    @Bean
    public Binding bindingNotifEmail() {
        return BindingBuilder.bind(queueNotificacionesEmail()).to(notifExchange()).with("notif.email.*");
    }

    @Bean
    public Binding bindingNotifDLQ() {
        return BindingBuilder.bind(queueNotificacionesDLQ()).to(deadLetterExchange()).with(ROUTING_KEY_DLQ_EMAIL);
    }

    @Bean
    public Binding bindingAudit() {
        return BindingBuilder.bind(queueAuditLogs()).to(auditExchange());
    }

    // ── Serialización JSON y Manual ACK ─────────────────────────────
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jsonMessageConverter());
        template.setMandatory(true);
        return template;
    }

    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setMessageConverter(jsonMessageConverter());
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        factory.setPrefetchCount(10);
        return factory;
    }
}
```

### 3. Productor de Receta Electrónica y Alta (`FarmaciaEventProducer.java`)
```java
package cl.duoc.rednorte.producer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class FarmaciaEventProducer {

    private final RabbitTemplate rabbitTemplate;

    public record FarmacoItem(String principioActivo, String dosis, String frecuencia) implements Serializable {}

    public record RecetaMedicaPayload(
        Long idListaEspera,
        String rutPaciente,
        String nombrePaciente,
        String medicoTratante,
        String diagnosticoCIE10,
        List<FarmacoItem> medicamentos,
        String indicaciones,
        LocalDateTime fechaAlta
    ) implements Serializable {}

    public void emitirRecetaAlta(RecetaMedicaPayload payload) {
        String routingKey = "farmacia.receta.emitida";
        log.info("💊 Publicando evento Receta Médica a [{}] con Routing Key: {}", RabbitMQConfig.FARMACIA_EXCHANGE, routingKey);
        rabbitTemplate.convertAndSend(RabbitMQConfig.FARMACIA_EXCHANGE, routingKey, payload);
    }
}
```

### 4. Consumidor de Dispensación en Farmacia (`FarmaciaDispensacionConsumer.java`)
```java
package cl.duoc.rednorte.consumer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.producer.FarmaciaEventProducer.RecetaMedicaPayload;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.io.IOException;

@Service
@Slf4j
public class FarmaciaDispensacionConsumer {

    @RabbitListener(queues = RabbitMQConfig.QUEUE_FARMACIA_DISP, containerFactory = "rabbitListenerContainerFactory")
    public void procesarRecetaParaPicking(RecetaMedicaPayload payload, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        try {
            log.info("🏥 FARMACIA: Orden de preparación recibida para paciente: {} (RUT: {})", 
                     payload.nombrePaciente(), payload.rutPaciente());
            log.info("📋 Fármacos a preparar: {}", payload.medicamentos());

            // Simulación de procesamiento de picking / dispensación
            // En producción: actualiza pantalla de farmacia o cola de preparación

            channel.basicAck(deliveryTag, false);
            log.info("✅ Receta procesada exitosamente en Farmacia (ACK).");

        } catch (Exception e) {
            log.error("❌ Error en dispensación: {}", e.getMessage());
            // Si es un error transitorio reencola, si no descarta/DLQ
            channel.basicNack(deliveryTag, false, true);
        }
    }
}
```

---

## 9. Matriz de Pruebas y Validación

| Caso de Prueba | Escenario de Ejecución | Resultado Esperado |
| :--- | :--- | :--- |
| **CP-01: Despacho Asíncrono de Receta** | Médico registra alta con 3 medicamentos. | La respuesta al médico toma `< 40ms` y en paralelo se encolan las tareas en Farmacia, Stock y Generador PDF. |
| **CP-02: Filtro Topic C1/C2 (Triage)** | Evaluación de paciente en Manchester C1 (Reanimación). | Mensaje recibido simultáneamente en `queue.triage.alertas_criticas` y `queue.triage.sincronizacion`. |
| **CP-03: Desvío a Dead Letter Queue** | Intento de envío a correo bloqueado o con credenciales SMTP erróneas. | El consumidor ejecuta `basicNack(requeue=false)` y el mensaje aparece en `queue.notificaciones.email.dlq` con metadata `x-death`. |
| **CP-04: Resiliencia de Clúster** | Detención abrupta del nodo 1 (`docker stop rednorte-rabbitmq-node1`). | El nodo 2 (`rabbitmq2`) asume el tráfico sin pérdida de mensajes ni caída de la aplicación. |

---
**RedNorte — Plataforma de Gestión Clínica & Triage Hospitalario**  
*Documento técnico de arquitectura de software para implementación y homologación.*
