# 02 — Backend

Ruta base del código: `G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/`.
Clase principal: `RedNorteApplication` con `@SpringBootApplication(scanBasePackages = "cl.duoc.rednorte")`.

## 1. Dependencias principales (`pom.xml`)

| Grupo | Artefacto | Uso |
|---|---|---|
| Parent | `spring-boot-starter-parent` 3.5.0 | Gestión de versiones |
| Web | `spring-boot-starter-web`, `spring-boot-starter-websocket` | REST y STOMP |
| Datos | `spring-boot-starter-data-jpa`, `mysql-connector-j` | JPA/Hibernate |
| Seguridad | `spring-boot-starter-security`, `jjwt-api/impl/jackson` 0.12.6 | Filtro JWT y firma HS256 |
| Mensajería | `spring-boot-starter-amqp`, `spring-rabbit-stream` | AMQP y RabbitMQ Streams |
| Correo | `spring-boot-starter-mail` | Envío de OTP |
| Firebase | `firebase-admin` 9.2.0 | Inicialización de Firebase (ver hallazgo H1) |
| PDF | `openpdf` 2.0.3 | Recetas, fichas y certificados |
| Validación | `spring-boot-starter-validation` | `@Valid` en DTOs |
| Utilidad | Lombok | Getters, builders y `@Slf4j` |
| Test | `spring-boot-starter-test`, `spring-security-test`, `h2` (runtime) | Ver [07 — Pruebas](07-pruebas-y-verificacion.md) |

> El `pom.xml` también declara `postgresql` y `mysql-connector-j`. Solo MySQL se usa en tiempo de ejecución; la dependencia de PostgreSQL es residual.

Java: el `pom.xml` y el `Dockerfile` usan **Java 17**. El comentario de `application.properties` menciona Java 21; el comentario está desactualizado.

## 2. Módulos y responsabilidades

| Módulo | Controladores | Entidades | Función principal |
|---|---|---|---|
| `auth_service` | `AuthController` | `Usuario`, `Rol` | Login, JWT, OTP, administración de usuarios y roles, semillas |
| `paciente` | `PacienteController`, `PortalPacienteController` | `Paciente` | Registro, búsqueda por RUT, activación, rectificación de identidad, portal del paciente |
| `datos_clinicos` | (usado desde `paciente`) | `DatosClinicos`, `FarmacoHabitual` (embebidos en JSON) | Antecedentes: alergias, crónicos, fármacos habituales, peso, altura, anamnesis |
| `triage` | `TriageController` | `ListaEspera` | Ingreso, clasificación Manchester, atención, alta, reasignación, reportes |
| `farmacia` | `FarmaciaController` | `DispensacionReceta`, `InventarioFarmacia` | Recetas, entrega, inventario, PDF de receta |
| `auditoria` | `AuditoriaController` | `AuditoriaClinica` | Consulta paginada del registro de auditoría |
| `streaming` | `LaboratorioStreamingController` | (DTOs, sin tabla) | Laboratorio, saturación, simulación, replay |
| `admin` | `RabbitAdminController`, `RabbitTopologyAdminController` | (sin tabla) | Administración en caliente de RabbitMQ |

## 3. Modelo de datos

Hibernate genera el esquema con `ddl-auto=update`. No hay migraciones (Flyway/Liquibase); ver [06 — Despliegue](06-despliegue-y-operacion.md#6-persistencia-y-esquema).

| Entidad | Tabla | Campos destacados |
|---|---|---|
| `Usuario` | `usuarios` | `idUsuario`, `rut`, `nombre`, `email`, `contrasena` (BCrypt), `estado` (activo), `especialidad`, `roles` (N:M) |
| `Rol` | `roles` | `idRol`, `nombreRol` (p. ej. `ROLE_MEDICO`), `descripcion`, `usuarios` |
| `Paciente` | `pacientes` | `idPaciente` (PK, también FK a `usuarios`), `prevision`, `sexoBiologico`, `datosClinicosSensibles` (columna JSON), `usuario` |
| `ListaEspera` | `listas_espera` | `idListaEspera`, `paciente`, `especialidad`, `nivelUrgencia`, `estado`, `motivoConsulta`, `diagnostico`, `medicoTratante`, fechas de ingreso, atención y alta |
| `DispensacionReceta` | `dispensacion_recetas` | `idDispensacion`, `idListaEspera`, `rutPaciente`, `farmacosDetalle`, `estado` (PENDIENTE, PREPARADO, ENTREGADO), `despachadoPor` |
| `InventarioFarmacia` | `inventario_farmacia` | `idMedicamento`, `codigo`, `principioActivo`, `concentracion`, `stockActual`, `stockMinimo`, `ubicacionBodega` |
| `AuditoriaClinica` | `auditoria_clinica` | `modulo`, `accion`, `rutAfectado`, `usuarioResponsable`, `detalle`, `fechaRegistro` |

**Datos clínicos:** `DatosClinicos` se guarda como JSON en `pacientes.datos_clinicos_sensibles`. Contiene grupo sanguíneo, alergias, enfermedades crónicas, fármacos habituales, síntomas guía, anamnesis, peso y altura. Es información sensible de salud; cualquier cambio en su tratamiento debe revisarse con cuidado.

**Roles semilla** (creados por `DataInitializer`): `ROLE_ADMIN`, `ROLE_MEDICO`, `ROLE_ADMISION`, `ROLE_PACIENTE`, `ROLE_ENFERMERA`, `ROLE_FARMACEUTICO`, `ROLE_LABORATORIO`. Ver la inconsistencia con `ROLE_FARMACIA` en [05 — Seguridad](05-seguridad-y-hallazgos.md#h6).

## 4. API REST

Todas las rutas van bajo `/api`. La columna "Acceso" resume la regla **real** de `SecurityConfig` y de `@PreAuthorize`; ver [05 — Seguridad](05-seguridad-y-hallazgos.md) para los riesgos.

### 4.1 Autenticación — `/api/auth`

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/resolver-rut/{rut}` | Público | Resuelve el email asociado a un RUT |
| POST | `/login` | Público | Login con contraseña (BCrypt) |
| POST | `/firebase-login` | Público (ver H1) | Emite JWT institucional a partir de `idToken` o `email` |
| POST | `/solicitar-otp` | Público | Genera OTP de 6 dígitos y lo envía por correo |
| POST | `/verificar-otp` | Público | Valida OTP y emite JWT |
| POST | `/registro` | ADMIN, ADMISIÓN (`@PreAuthorize`) | Registro de paciente y ficha |
| POST | `/admin/registro` | ADMIN (`@PreAuthorize`) | Alta de personal institucional |
| POST | `/validar` | Público (sin `@PreAuthorize`); devuelve datos solo si el Bearer tiene firma válida | Introspección de token |
| PUT | `/cambiar-password` | Autenticado (`anyRequest().authenticated()`) | Cambio de contraseña |
| GET | `/medicos` | ADMIN, MÉDICO, ADMISIÓN, ENFERMERA (`@PreAuthorize`) | Lista de médicos |
| GET | `/admin/usuarios` | ADMIN | Listado de usuarios |
| PATCH | `/admin/usuarios/{id}/activar` | ADMIN | Activa usuario |
| PATCH | `/admin/usuarios/{id}/desactivar` | ADMIN | Desactiva usuario |
| PUT | `/admin/usuarios/{id}` | ADMIN | Edita usuario |

### 4.2 Pacientes — `/api/pacientes` y portal

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/api/pacientes` | ADMIN, MÉDICO, ADMISIÓN, ENFERMERA | Listado |
| GET | `/api/pacientes/rut/{rut}` | Igual que el listado | Ficha por RUT |
| PUT | `/api/pacientes/rut/{rut}/clinicos` | Personal clínico | Actualiza datos clínicos |
| PUT | `/api/pacientes/rut/{rut}/rectificar-identidad` | ADMIN | Corrige identidad |
| PATCH | `/api/pacientes/rut/{rut}/desactivar` | ADMIN | Desactiva paciente |
| PATCH | `/api/pacientes/rut/{rut}/activar` | ADMIN | Activa paciente |
| GET | `/api/portal-paciente/mis-atenciones` | PACIENTE, ADMIN, MÉDICO, ENFERMERA (`@PreAuthorize`) | Atenciones propias |
| GET | `/api/portal-paciente/mi-perfil` | Igual que la fila anterior | Perfil propio |
| GET | `/api/portal-paciente/mis-documentos/{idListaEspera}/pdf` | Igual que la fila anterior | Documento PDF; el control de propiedad (BOLA/IDOR) está en el servicio, ver commit `06df69e` |

### 4.3 Triage — `/api/triage`

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| POST | `/ingreso` | ADMISIÓN | Registra llegada del paciente |
| GET | `/activos` | ADMIN, MÉDICO, ADMISIÓN, ENFERMERA, LABORATORIO | Pacientes en curso |
| GET | `/enfermera/pendientes` | ENFERMERA | Pendientes de clasificar |
| GET | `/medico/lista-espera` | MÉDICO | Cola de atención médica |
| GET | `/todos` | Personal clínico | Histórico |
| GET | `/paciente/rut/{rut}` | Personal clínico | Atenciones por RUT |
| PUT | `/{id}/atender` | MÉDICO | Inicia atención |
| PUT | `/{id}/alta` | MÉDICO, ADMIN | Alta médica (dispara evento de farmacia) |
| PUT | `/{id}/reasignar` | MÉDICO, ADMIN | Reasigna destino |
| PATCH | `/{id}/clasificar` | ENFERMERA, ADMIN | Asigna categoría Manchester |
| GET | `/reportes` | Personal clínico | Estadísticas (`ReporteEstadisticasDTO`) |
| GET | `/{id}/receta-pdf` | Personal clínico | PDF de receta |

### 4.4 Farmacia — `/api/farmacia`

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/recetas` | ADMIN, MÉDICO, ENFERMERA, FARMACIA | Recetas pendientes |
| PUT | `/recetas/{id}/entregar` | ADMIN, ENFERMERA, FARMACIA | Marca receta como entregada |
| GET | `/inventario` | ADMIN, MÉDICO, ENFERMERA, FARMACIA | Stock |
| PUT | `/inventario/{id}/stock` | ADMIN, ENFERMERA, FARMACIA | Ajusta stock |
| GET | `/recetas/{id}/pdf` | ADMIN, MÉDICO, ENFERMERA, FARMACIA | PDF de receta |

### 4.5 Auditoría — `/api/admin/auditoria`

`GET /api/admin/auditoria?modulo=...` con `@PreAuthorize` para ADMIN, MÉDICO y ENFERMERA. Consulta `AuditoriaClinica`. El controlador declara además `@CrossOrigin(origins = "*")`, que contradice la lista blanca de `CorsConfig`/`SecurityConfig`; con el proxy de Nginx no tiene efecto práctico, pero conviene eliminarlo.

### 4.6 Laboratorio y streaming — `/api`

| Método | Ruta | Acceso real | Descripción |
|---|---|---|---|
| POST | `/laboratorio/emitir-resultado` (alias `/laboratorio/simular`) | **Protegido (`@PreAuthorize`)** — `ADMIN`, `LABORATORIO` | Emite resultado de examen; detecta valor de pánico y publica en stream |
| GET | `/laboratorio/catalogo-examenes` | **Protegido (`@PreAuthorize`)** — `ADMIN`, `MEDICO`, `ENFERMERA`, `LABORATORIO` | Catálogo de exámenes |
| GET | `/laboratorio/historial` | **Protegido (`@PreAuthorize`)** — `ADMIN`, `MEDICO`, `ENFERMERA`, `LABORATORIO` | Historial de resultados clínicos y escalamientos |
| POST | `/laboratorio/replay` | **Protegido (`@PreAuthorize`)** — `ADMIN` | Reproduce eventos desde el stream RabbitMQ |
| GET | `/streaming/saturacion/snapshot` | **Protegido (`@PreAuthorize`)** — `ADMIN`, `MEDICO`, `ENFERMERA`, `ADMISION`, `LABORATORIO` | Estado actual de saturación en memoria |
| POST | `/streaming/saturacion/medico-box` | **Protegido (`@PreAuthorize`)** — `ADMIN`, `MEDICO`, `ENFERMERA` | Asigna o desvincula médico a box de urgencia |
| GET | `/streaming/saturacion/medicos-turnos` | **Protegido (`@PreAuthorize`)** — `ADMIN`, `MEDICO`, `ENFERMERA`, `ADMISION`, `LABORATORIO` | Turnos médicos vigentes en boxes |
| POST | `/streaming/saturacion/triage-enfermeria` | **Protegido (`@PreAuthorize`)** — `ADMIN`, `ENFERMERA` | Asigna o libera box de triage a enfermería |
| POST | `/streaming/saturacion/simular-evento` | **Protegido (`@PreAuthorize`)** — `ADMIN` | Inyecta evento hospitalario simulado |

### 4.7 Administración de RabbitMQ — `/api/admin`

| Método | Ruta | Acceso real | Descripción |
|---|---|---|---|
| POST | `/api/admin/queues` (alias `/api/admin/rabbitmq/queues`) | **Sin autenticación (H2)** | Crea cola con validación |
| GET | `/api/admin/queues/{name}` | Sin autenticación | Detalle y métricas de cola |
| DELETE | `/api/admin/queues/{name}` | Sin autenticación | Elimina cola |
| POST | `/api/admin/queues/{name}/purge` | Sin autenticación | Vacía cola |
| POST | `/api/admin/exchanges` (alias `/api/admin/rabbitmq/exchanges`) | Sin autenticación | Crea exchange |
| POST | `/api/admin/bindings` | Sin autenticación | Crea binding |

## 5. Reglas de negocio relevantes

- **Clasificación Manchester.** Las categorías del código van de `C1` (máxima urgencia) a `C4`. El `TriageEventProducer` trata `C1` y `C2` como prioridad `critico` y el resto como `estandar`. Si la categoría falta, se asume `C3`.
- **Alerta de shock room.** Un evento `critico` llega a `queue.triage.alertas_criticas`, donde `TriageAlertConsumer` registra la alerta y confirma con ACK.
- **Valor de pánico de laboratorio.** En `LaboratorioResultadoDTO`, `esValorPanico` se marca cuando `valorMedido` supera `umbralCritico`. El consumidor de laboratorio emite alerta a `/topic/alertas-laboratorio`.
- **Receta y alta.** Al emitir una receta con medicamentos se publica `farmacia.receta.emitida`; un alta sin fármacos publica `farmacia.alta.epicrisis`.
- **OTP.** Código de 6 dígitos con expiración configurable (`app.otp.expiration-minutes`, 5 por defecto). Se guarda en un `Map` en memoria de `OtpService`: no sobrevive a un reinicio ni funciona con varias instancias.
- **Estados de Triage.** `ListaEspera.estado` controla el ciclo de vida: ingreso → clasificación → atención → alta (o reasignación).

## 6. Seguridad a nivel de aplicación

- Sin sesiones (`SessionCreationPolicy.STATELESS`), CSRF desactivado (la API usa Bearer, no cookies).
- `JwtAuthenticationFilter` se registra antes de `UsernamePasswordAuthenticationFilter`.
- `@EnableMethodSecurity` activa `@PreAuthorize` en los controladores que lo usan.
- Contraseñas con `BCryptPasswordEncoder`.
- CORS: orígenes permitidos `https://rednorte.camnr.uk`, dominios de Firebase y patrones de `localhost`, `127.0.0.1` y `100.*` (ver [05](05-seguridad-y-hallazgos.md#h9)).

Los riesgos concretos (rutas públicas, autenticación de Firebase, credenciales embebidas) están en [05 — Seguridad y hallazgos](05-seguridad-y-hallazgos.md).

## 7. Configuración

Todas las propiedades sensibles se leen de variables de entorno (`${VAR}`). Principales claves de `application.properties`:

| Propiedad | Variable de entorno | Valor por defecto |
|---|---|---|
| `server.port` | `PORT` | `8080` |
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` | `jdbc:mysql://localhost:3306/db_pacientes?...` |
| `spring.datasource.username` | `SPRING_DATASOURCE_USERNAME` | `root` |
| `spring.datasource.password` | (variable sin valor por defecto) | — |
| `spring.jpa.hibernate.ddl-auto` | `SPRING_JPA_HIBERNATE_DDL_AUTO` | `update` |
| `app.jwt.secret` | (variable sin valor por defecto) | — (mínimo 32 caracteres) |
| `app.jwt.expiration-ms` | `APP_JWT_EXPIRATION_MS` | `86400000` |
| `spring.mail.username` / `password` | `MAIL_USERNAME` / `MAIL_PASSWORD` | — |
| `spring.rabbitmq.host` | `SPRING_RABBITMQ_HOST` | `localhost` |
| `spring.rabbitmq.port` / `stream.port` | `SPRING_RABBITMQ_PORT` / `SPRING_RABBITMQ_STREAM_PORT` | `5672` / `5552` |
| `spring.rabbitmq.username` / `password` | `SPRING_RABBITMQ_USERNAME` / `SPRING_RABBITMQ_PASSWORD` | `rednorte_admin` / (sin valor) |
| `spring.rabbitmq.listener.simple.acknowledge-mode` | — | `manual` |
| `spring.rabbitmq.listener.simple.prefetch` | — | `10` |
| `spring.rabbitmq.listener.simple.default-requeue-rejected` | — | `false` |
| `app.otp.expiration-minutes` | — | `5` |
| `firebase.database.url` | — | URL de Realtime Database del proyecto |

Notas:

- `RabbitStreamConfig` tiene una contraseña de respaldo **escrita en el código** para `spring.rabbitmq.password`. Ver hallazgo H3.
- `serviceAccountKey.json` se carga desde el classpath (`FirebaseConfig`). El archivo existe localmente en `src/main/resources/`, está excluido de git, pero **sí se empaqueta en el JAR** porque el `Dockerfile` copia todo `src`. Ver hallazgo H4.

## 8. Flujo de build

```
Dockerfile (etapa 1, maven:3.9.6-eclipse-temurin-17-alpine)
  → mvn dependency:go-offline
  → mvn clean package -DskipTests        (las pruebas no se ejecutan en la imagen)
Dockerfile (etapa 2, eclipse-temurin:17-jre-alpine)
  → usuario sin privilegios "spring"
  → app.jar, EXPOSE 8080
```

Consecuencia: el build de la imagen **omite las pruebas** (`-DskipTests`). Un fallo de prueba no bloquea el despliegue.
