# 05 — Seguridad y hallazgos

Este documento describe el modelo de seguridad **tal como está implementado** y lista los hallazgos encontrados al revisar el código. Los hallazgos se verificaron por **lectura de código**; no se reprodujeron contra un sistema en ejecución porque el backend no pudo levantarse en el equipo de documentación (Java no instalado). Antes de corregirlos, conviene confirmarlos en un entorno de prueba.

> **Aviso:** los hallazgos H1 y H2 permiten acceso no autorizado a datos clínicos y a la administración de la mensajería. Deben tratarse como prioridad alta. No se han probado contra el entorno de producción.

## 1. Modelo de seguridad previsto

```
Navegador ──► Firebase Auth (contraseña, ID token)
   │
   └─► POST /api/auth/firebase-login ──► JWT institucional (HS256, 24 h, claim "roles")
            │
            └─► Authorization: Bearer ──► JwtAuthenticationFilter ──► @PreAuthorize por autoridad
```

Piezas previstas:

| Control | Implementación | Estado |
|---|---|---|
| Autenticación de usuarios | Firebase Auth en el cliente | Activo |
| Verificación del ID token | Firebase Admin SDK | **No implementada (H1)** |
| Emisión de JWT institucional | `JwtTokenProvider`, HS256, `APP_JWT_SECRET` | Activo |
| Validación del JWT en cada petición | `JwtAuthenticationFilter` | Activo |
| Autorización por rol | `@PreAuthorize` + `@EnableMethodSecurity` | Parcial (H2) |
| Segundo factor (OTP) | `OtpService`, correo institucional | Eludible (H1) |
| Hash de contraseñas | `BCryptPasswordEncoder` | Activo |
| Sin estado de sesión | `SessionCreationPolicy.STATELESS` | Activo |
| Protección CSRF | Desactivada (API con Bearer, sin cookies) | Adecuado para este modelo |
| Control de propiedad (BOLA/IDOR) | En servicios del portal del paciente (commit `06df69e`) | Activo, sin pruebas automatizadas |
| Cabeceras de seguridad | Nginx: `X-Frame-Options`, `X-Content-Type-Options`, `Referrer-Policy` | Parcial (sin CSP) |

## 2. Roles y autoridades

Los roles se crean en `DataInitializer` con prefijo `ROLE_`. Las anotaciones `@PreAuthorize` aceptan además alias en texto plano (`ADMIN`, `MEDICO`, `Administrador`, `Médico`…) por compatibilidad con datos antiguos. Esa mezcla amplía la superficie de autorización y dificulta auditar quién puede hacer qué.

| Rol | Uso |
|---|---|
| `ROLE_ADMIN` | Administración general, usuarios, RabbitMQ (en la intención del diseño) |
| `ROLE_MEDICO` | Atención, alta, recetas |
| `ROLE_ADMISION` | Registro e ingreso de pacientes |
| `ROLE_ENFERMERA` | Clasificación Manchester, asignación de box |
| `ROLE_FARMACEUTICO` | Dispensación y bodega (ver H6) |
| `ROLE_LABORATORIO` | Emisión de resultados |
| `ROLE_PACIENTE` | Portal del paciente |

Los superusuarios semilla reciben varios roles en el arranque (`asignarRolFarmaciaASuperusuarios`, `asignarRolLaboratorioASuperusuarios`, `sincronizarSuperusuariosComoPacientes`).

## 3. Doble factor (OTP)

- `POST /api/auth/solicitar-otp` genera un código de 6 dígitos y lo envía por correo (SMTP de Gmail, STARTTLS obligatorio).
- `POST /api/auth/verificar-otp` valida el código y devuelve el JWT.
- **Problema (H1):** `POST /api/auth/firebase-login` emite el mismo JWT **sin pasar por el OTP**. Por tanto, el segundo factor solo es obligatorio si el cliente decide usarlo.

<a id="hallazgos"></a>

## 4. Hallazgos

Escala: **Crítico** (acceso no autorizado a datos o funciones sin esfuerzo), **Alto** (exposición de credenciales o fallo de control relevante), **Medio** (desviación de la política del proyecto o riesgo condicionado), **Bajo** (mejora de higiene o documentación).

| ID | Severidad | Hallazgo | Verificación |
|---|---|---|---|
| H1 | **Crítico** | Login institucional sin verificación de identidad; OTP eludible | Lectura de código |
| H2 | **Crítico** | Rutas de administración de RabbitMQ, laboratorio y streaming públicas | Mitigado parcialmente (Laboratorio y Streaming asegurados el 24-Nov-2026; resta RabbitMQ) |
| H3 | **Alto** | Contraseña de respaldo de RabbitMQ escrita en el código fuente | Lectura de código |
| H4 | Medio | Clave de servicio de Firebase empaquetada en el JAR | Lectura de código |
| H5 | Medio | Puertos publicados en todas las interfaces, contrario a la política | Lectura de `docker-compose.yml` |
| H6 | Medio | Desajuste de nombres de rol para farmacia | Lectura de código |
| H7 | Medio | Consumidores que reencolan mensajes fallidos | Lectura de código |
| H8 | Medio | Token JWT en `localStorage` y sin Content-Security-Policy | Lectura de código |
| H9 | Bajo | CORS con patrones amplios y `@CrossOrigin("*")` en auditoría | Lectura de código |
| H10 | Bajo | OTP guardado en memoria del proceso | Lectura de código |
| H11 | Bajo | Cola `queue.triage.sincronizacion` sin consumidor y sin DLX | Lectura de código |
| H12 | Bajo | Pruebas no representativas y una prueba de frontend fallando | Ejecución |
| H13 | Info | Inconsistencias en comentarios y documentación | Lectura de código |

---

### <a id="h1"></a>H1 · Login institucional sin verificación de identidad (Crítico)

**Dónde:** `auth_service/controller/AuthController.java`, método `firebaseLogin` (`POST /api/auth/firebase-login`) y `extraerEmailDeFirebaseToken`; `auth_service/service/AuthService.java`, método `firebaseLogin(String email)`.

**Qué ocurre:**

1. Si el cuerpo trae `email` (y no hay `idToken`), el backend lo usa directamente. No se exige ningún token ni contraseña.
2. Si trae `idToken`, el método `extraerEmailDeFirebaseToken` solo decodifica el payload Base64 y lee el campo `email`. **No verifica la firma.** El propio comentario del código lo admite: "sin validación criptográfica completa".
3. En el repositorio no existe ninguna llamada a `FirebaseAuth.verifyIdToken` (el SDK está inicializado en `FirebaseConfig` pero no se usa para validar identidad).
4. `AuthService.firebaseLogin` busca al usuario activo por ese email y emite un JWT con sus roles reales.

**Efecto:** cualquier persona que conozca el correo institucional de un usuario activo (incluido un administrador) puede obtener un JWT válido por 24 horas con sus roles, sin contraseña y sin OTP. Desde ahí tiene acceso a datos clínicos y a las funciones protegidas por `@PreAuthorize`.

**Por qué es crítico:** el control de identidad completo descansa en este endpoint, que es público (`/api/auth/**` tiene `permitAll`).

**Corrección recomendada:**

- Eliminar la rama que acepta `email` sin token.
- Verificar el `idToken` con `FirebaseAuth.getInstance().verifyIdToken(idToken, true)` y usar el email del token **verificado**.
- Exigir el OTP en el mismo flujo para `ROLE_ADMIN` y `ROLE_MEDICO`, o emitir el JWT solo tras `verificar-otp`.
- Rotar las credenciales de usuarios afectados y revisar `auditoria_clinica` por inicios de sesión inesperados.

---

### <a id="h2"></a>H2 · Rutas de administración, laboratorio y streaming públicas (Crítico)

**Dónde:** `auth_service/security/SecurityConfig.java`, cadena de filtros:

```java
.requestMatchers("/api/auth/**").permitAll()
.requestMatchers("/api/admin/**").permitAll()
.requestMatchers("/api/laboratorio/**", "/api/streaming/**").permitAll()
.anyRequest().authenticated()
```

Los controladores afectados no tienen `@PreAuthorize`:

- `admin/controller/RabbitAdminController.java` y `RabbitTopologyAdminController.java`: crear, consultar, **eliminar** y **vaciar** colas; crear exchanges y bindings.
- `streaming/controller/LaboratorioStreamingController.java`: emitir resultados de laboratorio, consultar historial, **reproducir** streams, asignar médicos a box y **simular eventos** hospitalarios.

**Efecto:** sin ningún token, un atacante puede:

- Vaciar o eliminar colas de RabbitMQ (pérdida de eventos clínicos en tránsito).
- Inyectar resultados de laboratorio, incluidos valores de pánico, que disparan alertas y escalamientos.
- Leer el historial de laboratorio y el estado de saturación.

**Nota:** `/api/admin/**` también incluye `/api/admin/auditoria`. Ese endpoint sí tiene `@PreAuthorize`, así que sigue protegido por método; pero la regla de `SecurityConfig` lo marca como público, y la protección depende de que cada controlador declare su anotación. Conviene corregir la regla y no depender solo de la anotación.

**Corrección recomendada:**

- Quitar `permitAll` de `/api/admin/**` y de `/api/laboratorio/**` y `/api/streaming/**`. Dejar `hasAuthority` con `ROLE_ADMIN` para administración y con `ROLE_LABORATORIO` o `ROLE_ADMIN` para laboratorio.
- Añadir `@PreAuthorize` a todos los métodos de los controladores de `admin` y `streaming`.
- Mantener `permitAll` solo para `/api/auth/login`, `/api/auth/firebase-login` (tras corregir H1), `/api/auth/solicitar-otp` y `/api/auth/verificar-otp`.
- Revisar si los endpoints WebSocket (`/api/ws-rednorte/**`) deben exigir autenticación al conectar.

**Estado de mitigación (24-Nov-2026):**
- **Laboratorio y Streaming (`/api/laboratorio/**`, `/api/streaming/**`):** **MITIGADO**. Se eliminó `permitAll` en `SecurityConfig.java`, forzando `.authenticated()`, y se agregaron anotaciones `@PreAuthorize` con RBAC granular (`ADMIN`, `MEDICO`, `ENFERMERA`, `LABORATORIO`) en los 9 endpoints de `LaboratorioStreamingController.java`. Verificado en ejecución en el entorno productivo con respuesta `HTTP 403 Forbidden` a peticiones anónimas.
- **Administración de RabbitMQ (`/api/admin/**`):** Pendiente de mitigación.

---

### <a id="h3"></a>H3 · Contraseña de respaldo en el código fuente (Alto)

**Dónde:** `config/RabbitStreamConfig.java`, línea 31:

```java
@Value("${spring.rabbitmq.password:<valor-literal>}")
```

El valor por defecto es una contraseña real escrita en el código. Esto contradice la regla de `CLAUDE.md` ("nunca escribir credenciales en código") y, como el archivo está en git, **la contraseña queda en el historial** aunque se borre ahora.

**Corrección recomendada:**

- Eliminar el valor por defecto: `@Value("${spring.rabbitmq.password}")`, de modo que el arranque falle si la variable no existe.
- **Rotar la contraseña** de RabbitMQ (`RABBITMQ_PASSWORD`) si coincide con la usada en producción, porque ya está expuesta en el historial.
- Evaluar purgar el historial (`git filter-repo`) si el repositorio es privado y el riesgo lo justifica; si no, la rotación basta.

---

### <a id="h4"></a>H4 · Clave de servicio de Firebase dentro del JAR (Medio)

**Dónde:** `src/main/resources/serviceAccountKey.json`, leída en `config/FirebaseConfig.java` con `ClassPathResource`.

- El archivo **no está versionado** (`.gitignore`: `**/serviceAccountKey.json`), lo cual es correcto.
- Pero el `Dockerfile` del backend copia todo `src` y compila el JAR. La clave queda **dentro del JAR** y de la imagen Docker `rednorte-backend`, y cualquiera con acceso a la imagen puede extraerla.
- `.dockerignore` no excluye el archivo.

**Corrección recomendada:** cargar la clave desde una ruta externa montada como secreto (`GOOGLE_APPLICATION_CREDENTIALS` o un volumen de solo lectura), o con `GoogleCredentials.getApplicationDefault()`. Excluir el archivo del build.

---

### <a id="h5"></a>H5 · Puertos publicados en todas las interfaces (Medio)

**Dónde:** `docker-compose.yml`.

| Servicio | Publicación actual | Política de `CLAUDE.md` |
|---|---|---|
| `mysql_db` | `127.0.0.1:3306` | Correcto |
| `backend` | `"8080:8080"` (todas las interfaces) | **Debe ser `127.0.0.1:8080`** |
| `frontend` | `"${FRONTEND_PORT:-8081}:80"` | Coherente con `CLAUDE.md` (8081) |
| `rabbitmq1` | `5672`, `15672` (excepción intencional) y `5552` | `5552` no está en la lista de excepciones |

**Corrección recomendada:** cambiar a `"127.0.0.1:8080:8080"`. Documentar `5552` como excepción o restringirlo. Si el backend solo debe responder a través de Nginx, puede quitarse su publicación al host, porque el frontend lo alcanza por la red interna `rednorte-net`.

---

### <a id="h6"></a>H6 · Nombre de rol de farmacia inconsistente (Medio)

- `DataInitializer` crea el rol **`ROLE_FARMACEUTICO`**.
- `farmacia/controller/FarmaciaController.java`: todas las anotaciones `@PreAuthorize` exigen **`ROLE_FARMACIA`** (o `FARMACIA`, `Farmacia`), y **ningún** `@PreAuthorize` menciona `ROLE_FARMACEUTICO`.

**Efecto esperado:** un usuario que solo tenga `ROLE_FARMACEUTICO` recibe 403 en el módulo de farmacia. Un usuario con `ROLE_FARMACIA` no existe en el sistema semilla. Esto no se confirmó en ejecución; podría haber un usuario con rol adicional que enmascare el problema.

**Corrección recomendada:** unificar el nombre. Elegir `ROLE_FARMACEUTICO` (el que se crea y se documenta en los manuales) y reemplazar `ROLE_FARMACIA` en las anotaciones.

---

### <a id="h7"></a>H7 · Reencolado de mensajes fallidos (Medio)

`CLAUDE.md` establece: *"sin requeue al rechazar → DLQ"*. Cuatro consumidores incumplen esa regla con `basicNack(..., requeue = true)`:

- `TriageAlertConsumer` (línea 33)
- `FarmaciaDispensacionConsumer` (línea 71)
- `FarmaciaStockConsumer` (línea 51)
- `AuditLogConsumer` (línea 50), con el comentario "reintento transitorio"

**Efecto:** un mensaje que siempre falla se reencola de inmediato y se reprocesa en bucle. No hay contador de reintentos ni DLX para estas colas (las colas de triage y farmacia no tienen `deadLetterExchange`).

**Corrección recomendada:**

- Cambiar a `requeue = false` en los consumidores de triage y farmacia.
- Declarar DLX en esas colas, como ya se hace en `queue.notificaciones.email`.
- Para `AuditLogConsumer`, usar reintentos con retardo (plugin de retry, o colas de espera con TTL) en lugar de reencolado inmediato.

---

### <a id="h8"></a>H8 · JWT en `localStorage` sin CSP (Medio)

**Dónde:** `auth.interceptor.ts` lee el token de `localStorage.getItem('token_clinica')`; `nginx.conf` no envía `Content-Security-Policy`.

**Efecto:** cualquier script que se ejecute en el origen (por ejemplo, una dependencia comprometida o una inyección XSS) puede leer el JWT de 24 horas y reutilizarlo.

**Corrección recomendada:**

- Añadir una CSP restrictiva en Nginx (`default-src 'self'`; permitir solo los orígenes de Firebase necesarios).
- A mediano plazo, mover el JWT a una cookie `HttpOnly; Secure; SameSite=Strict` y reactivar CSRF si se usan cookies.
- Acortar la expiración o añadir renovación, dado que la sesión dura 24 horas.

---

### <a id="h9"></a>H9 · CORS con patrones amplios (Bajo)

- `SecurityConfig` acepta `http://100.*:*` y `http://localhost:*` como patrones. Son útiles en desarrollo, pero permiten cualquier puerto de esas direcciones.
- `auditoria/controller/AuditoriaController.java` declara `@CrossOrigin(origins = "*")`, que anula la lista blanca para ese controlador.

**Corrección recomendada:** eliminar `@CrossOrigin` del controlador de auditoría y restringir los patrones de desarrollo a un perfil de Spring (`dev`).

---

### <a id="h10"></a>H10 · OTP en memoria (Bajo)

`OtpService` guarda los códigos en un `Map` del proceso. Consecuencias: los códigos pendientes se pierden al reiniciar el backend, y con varias instancias un código emitido en una no es válido en otra. Hoy hay una sola instancia, así que el impacto es operativo, no de seguridad directa. Si se escala, conviene moverlo a Redis o a la base de datos con expiración.

---

### <a id="h11"></a>H11 · Cola de sincronización sin consumidor (Bajo)

`queue.triage.sincronizacion` recibe todos los eventos de triage (`triage.#`) con TTL de 120 s y **sin DLX**. Ningún `@RabbitListener` la consume. Los mensajes expiran y se descartan en silencio. Si la intención es sincronizar otro servicio, falta el consumidor; si no, la cola sobra.

---

### <a id="h12"></a>H12 · Pruebas insuficientes (Bajo)

Ver [07 — Pruebas](07-pruebas-y-verificacion.md). Resumen: el backend tiene una sola prueba (`contextLoads`), el frontend tiene una prueba fallando, y no hay pruebas de autorización, que son justamente donde están H1 y H2.

---

### <a id="h13"></a>H13 · Inconsistencias en comentarios y documentación (Info)

- `application.properties` indica "Java 21" y "Cloud Run"; el proyecto usa Java 17 y el despliegue es en Docker local.
- `environment.ts` menciona Firebase Hosting y Cloud Run como topología de producción; la real es Nginx + Cloudflare Tunnel.
- `firebase.json` sigue configurado para Firebase Hosting con la misma salida de build.
- `.env.example` no declara `RABBITMQ_STREAM_PORT`, aunque `docker-compose.yml` lo usa.
- `.env.example` declara `DB_PORT` y `BACKEND_PORT`, que `docker-compose.yml` no usa.
- `AuthController` tiene comentarios que dicen que el OTP es obligatorio para administrador y médico; el flujo real lo permite eludir (H1).
- La `apiKey` de Firebase en `environment.ts` **no es un secreto**: identifica el proyecto cliente. La seguridad real depende de las reglas de Firebase y de la verificación en el backend (H1).

---

## 5. Orden sugerido de corrección

1. **H1 y H2** (crítico): cambios de autenticación y de reglas de `SecurityConfig`. Antes de cualquier otra mejora.
2. **H3**: quitar la contraseña del código y rotarla.
3. **H5** y **H4**: cerrar la publicación de puertos y sacar la clave del JAR.
4. **H6** y **H7**: consistencia de roles y de reencolado.
5. **H8**: CSP y, a mediano plazo, cookies HttpOnly.
6. Resto (H9 a H13).

Cada corrección debe acompañarse de una prueba de autorización, para que la regla no vuelva a romperse sin que nadie lo note.
