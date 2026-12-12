# RedNorte — Análisis de seguridad: falencias detectadas

> **Documento confidencial y local.** Vive en `G-main/Proyecto/Stack/Documentacion/`, que está ignorada por git. No copiar a repositorios públicos ni a canales externos.

| Campo | Valor |
|---|---|
| Fecha del análisis | 2026-11-16 |
| Alcance | Backend Spring Boot (`BackEnd/`), frontend Angular (`Frontend/`), `docker-compose.yml`, `nginx.conf`, `.env.example` |
| Método | Revisión estática del código fuente. **No se realizaron pruebas dinámicas** contra un entorno en ejecución. |
| Ruta base | `G-main/Proyecto/Stack/` (las rutas de abajo son relativas a esta carpeta) |

---

## 1. Resumen ejecutivo

Se identificaron **20 falencias**: **3 críticas**, **4 altas**, **8 medias** y **5 bajas**.

Las tres críticas permiten, sin credenciales, **obtener un token de administrador**, **administrar la mensajería RabbitMQ** y **emitir resultados de laboratorio simulados**. Son las prioridades inmediatas.

Hay una contradicción importante con la documentación: `CLAUDE.md` afirma que *"el backend valida el token con Firebase Admin"*. En el código **no existe ninguna llamada a `verifyIdToken`**. La documentación no refleja el estado real del sistema.

### Distribución por categoría

| Categoría | Críticas | Altas | Medias | Bajas | Total |
|---|:-:|:-:|:-:|:-:|:-:|
| A. Autenticación | 1 | — | 1 | — | 2 |
| B. Autorización (control de acceso) | 2 | — | — | — | 2 |
| C. Exposición de datos personales | — | 1 | 1 | — | 2 |
| D. Mecanismo 2FA (OTP) | — | 2 | 1 | — | 3 |
| E. Gestión de secretos y credenciales | — | 1 | — | — | 1 |
| F. Sesión y tokens | — | — | 1 | — | 1 |
| G. Configuración de CORS y cabeceras HTTP | — | — | 3 | 2 | 5 |
| H. Registro y trazabilidad (logging) | — | — | 1 | — | 1 |
| I. Infraestructura y red | — | — | — | 2 | 2 |
| J. Documentación vs. realidad | — | — | — | 1 | 1 |
| **Total** | **3** | **4** | **8** | **5** | **20** |

> Nota: cada falencia se asigna a una sola categoría, la principal.

### Criterio de severidad

- **Crítica:** explotable sin autenticación, con impacto directo sobre datos clínicos, cuentas privilegiadas o la infraestructura.
- **Alta:** explotable con poco esfuerzo o expone datos personales; requiere corrección antes de producción.
- **Media:** debilita una defensa existente o aumenta la superficie de ataque; requiere un plan de corrección.
- **Baja:** buena práctica o higiene; corregir cuando sea conveniente.

---

## 2. Índice de falencias

| ID | Severidad | Categoría | Título | Ubicación principal |
|---|---|---|---|---|
| SEC-01 | Crítica | A. Autenticación | Login de Firebase sin verificación de identidad | `auth_service/controller/AuthController.java:61-75` |
| SEC-02 | Crítica | B. Autorización | Administración de RabbitMQ sin autenticación | `security/SecurityConfig.java:50`, `admin/controller/*` |
| SEC-03 | Crítica | B. Autorización | Endpoints de laboratorio y streaming sin autenticación | `security/SecurityConfig.java:51`, `streaming/controller/LaboratorioStreamingController.java` | **Mitigado (24-Nov-2026)** |
| SEC-04 | Alta | A. Autenticación | El 2FA se puede saltar mediante `firebase-login` | `AuthController.java:61`, `AuthController.java:159` |
| SEC-05 | Alta | C. Exposición de datos | Enumeración de usuarios y fuga de correo por RUT | `AuthController.java:30-37` |
| SEC-06 | Alta | D. 2FA (OTP) | El código OTP se escribe en el log en texto plano | `auth_service/service/OtpService.java:115` |
| SEC-07 | Alta | E. Secretos | Contraseñas semilla fijas en el código | `auth_service/config/DataInitializer.java:141-274`, `:583` |
| SEC-08 | Media | C. Exposición de datos | Correos OTP redirigidos a una dirección personal fija | `OtpService.java:110-112` |
| SEC-09 | Media | D. 2FA (OTP) | Sin límite de intentos ni bloqueo para el OTP | `OtpService.java:80-98`, `AuthController.java:104-165` |
| SEC-10 | Media | A. Autenticación | Endpoint `/api/auth/validar` público | `AuthController.java:236` |
| SEC-11 | Media | F. Sesión | JWT de 24 h sin revocación ni logout del lado del servidor | `security/JwtTokenProvider.java`, `application.properties` |
| SEC-12 | Media | G. CORS | Dos configuraciones de CORS contradictorias | `security/SecurityConfig.java:62-76`, `config/CorsConfig.java:13` |
| SEC-13 | Media | G. CORS | Patrón de origen `http://100.*:*` demasiado amplio | `security/SecurityConfig.java:70` |
| SEC-14 | Media | H. Logging | Logs de seguridad en nivel DEBUG | `application.properties:31-35` |
| SEC-15 | Media | G. Cabeceras | Falta Content-Security-Policy y HSTS en Nginx | `Frontend/nginx.conf:13-17` |
| SEC-16 | Baja | G. Cabeceras | `X-XSS-Protection` es obsoleta | `Frontend/nginx.conf:16` |
| SEC-17 | Baja | G. CORS | Cabecera `Authorization` expuesta sin necesidad | `security/SecurityConfig.java`, `config/CorsConfig.java:18` |
| SEC-18 | Baja | I. Infraestructura | Puerto de streaming de RabbitMQ (5552) publicado en todas las interfaces | `docker-compose.yml:47` |
| SEC-19 | Baja | I. Infraestructura | `Nginx` sin límite de tasa (rate limiting) | `Frontend/nginx.conf` |
| SEC-20 | Baja | J. Documentación | `CLAUDE.md` afirma una validación con Firebase Admin que no existe | `CLAUDE.md` (sección Flujo de autenticación) |

---

## 3. Detalle por falencia

### A. Autenticación

#### SEC-01 — Login de Firebase sin verificación de identidad
- **Severidad:** Crítica
- **Ubicación:** `BackEnd/src/main/java/cl/duoc/rednorte/auth_service/controller/AuthController.java:61-75` (y `:175-190` para la decodificación del token)
- **Descripción:** `POST /api/auth/firebase-login` toma el campo `email` del cuerpo de la petición y lo usa directamente para emitir un JWT institucional. Si no se envía `email`, decodifica el payload del `idToken` en base64 **sin validar la firma**. En ningún caso se consulta a Firebase.
- **Evidencia:**
  - `String email = request.get("email");` (línea 61) y `authService.firebaseLogin(emailResuelto)` (línea 75).
  - La función `extraerEmailDeFirebaseToken` solo hace `split(".")` y `Base64.decode` del payload.
  - `grep verifyIdToken` en todo el backend no devuelve resultados.
- **Impacto:** cualquier persona que conozca un correo institucional (por ejemplo `admin@rednorte.cl`, que es semilla) obtiene un JWT con `ROLE_ADMIN` sin contraseña. Esto compromete historia clínica, farmacia y administración.
- **Nota:** el frontend (`Frontend/src/app/login/login.ts:130-133`) envía **ambos campos**, `idToken` y `email`. Como el backend prioriza `email`, la confianza en el correo es lo que realmente ocurre en el flujo normal.
- **Recomendación:** validar el ID token con `FirebaseAuth.getInstance().verifyIdToken(idToken)`, tomar el email **solo** de los claims verificados, y eliminar la rama que acepta `email` del cuerpo.

#### SEC-10 — Endpoint `/api/auth/validar` público
- **Severidad:** Media
- **Ubicación:** `AuthController.java:236-246`, `security/SecurityConfig.java:49`
- **Descripción:** `/api/auth/**` es `permitAll`, por lo que `POST /api/auth/validar` puede llamarse sin autenticación. Devuelve roles y datos del usuario para cualquier token válido que se le envíe. Está pensado para comunicación entre microservicios, pero no hay ninguna barrera.
- **Impacto:** permite validar tokens robados y sondear el sistema sin autenticarse.
- **Recomendación:** restringirlo a una red interna o a un token de servicio dedicado.

### B. Autorización (control de acceso)

#### SEC-02 — Administración de RabbitMQ sin autenticación
- **Severidad:** Crítica
- **Ubicación:** `security/SecurityConfig.java:50` (`/api/admin/**` → `permitAll`); `admin/controller/RabbitAdminController.java:19,30,68,100`; `admin/controller/RabbitTopologyAdminController.java:21,28,45`
- **Descripción:** la regla de seguridad deja abierto `/api/admin/**`. Los controladores no tienen `@PreAuthorize` (0 anotaciones en ambos archivos).
- **Operaciones expuestas:**
  - `POST /api/admin/queues`: crear colas.
  - `DELETE /api/admin/queues/{name}`: eliminar colas.
  - `POST /api/admin/queues/{name}/purge`: **vaciar colas** (pérdida de mensajes de triage, farmacia y notificaciones).
  - `POST /api/admin/exchanges` y `POST /api/admin/bindings`: modificar la topología.
- **Impacto:** cualquier cliente de red puede interrumpir el flujo clínico asíncrono, borrar mensajes pendientes o alterar el enrutamiento.
- **Recomendación:** cambiar la regla a `hasRole('ADMIN')` y poner `@PreAuthorize` en cada método. Mantener la excepción de `permitAll` solo si se justifica.

#### SEC-03 — Endpoints de laboratorio y streaming sin autenticación
- **Severidad:** Crítica
- **Estado:** **Mitigado / Resuelto (24-Nov-2026)**
- **Ubicación:** `security/SecurityConfig.java:51`; `streaming/controller/LaboratorioStreamingController.java:51,70,130,143,151,160,193,202,226`
- **Descripción:** Originalmente `/api/laboratorio/**` y `/api/streaming/**` tenían `permitAll` en Spring Security y el controlador carecía de `@PreAuthorize`, exponiendo emisión de exámenes, replay, consulta de historial clínico y manipulación de saturación a cualquier cliente anónimo.
- **Impacto original:** Fuga de datos clínicos protegidos (RUT, nombres, diagnósticos críticos en `/laboratorio/historial`) e inserción no autenticada de resultados clínicos simulados.
- **Resolución implementada:**
  1. En `SecurityConfig.java`: se eliminó `permitAll` y se declaró `.requestMatchers("/api/laboratorio/**", "/api/streaming/**").authenticated()`.
  2. En `LaboratorioStreamingController.java`: se implementó control de acceso basado en roles (RBAC) con anotaciones `@PreAuthorize` en todos los métodos del controlador:
     - `/laboratorio/historial` y `/laboratorio/catalogo-examenes`: `ADMIN`, `MEDICO`, `ENFERMERA`, `LABORATORIO`.
     - `/laboratorio/emitir-resultado`: `ADMIN`, `LABORATORIO`.
     - `/laboratorio/replay` y `/streaming/saturacion/simular-evento`: `ADMIN`.
     - `/streaming/saturacion/snapshot` y `/medicos-turnos`: `ADMIN`, `MEDICO`, `ENFERMERA`, `ADMISION`, `LABORATORIO`.
     - `/streaming/saturacion/medico-box`: `ADMIN`, `MEDICO`, `ENFERMERA`.
     - `/streaming/saturacion/triage-enfermeria`: `ADMIN`, `ENFERMERA`.
- **Evidencia de verificación:**
  Peticiones anónimas a `https://rednorte.camnr.uk/api/laboratorio/historial` devuelven `HTTP 403 Forbidden` con longitud de contenido 0. Verificado en entorno de producción el 24 de noviembre de 2026.

### C. Exposición de datos personales

#### SEC-05 — Enumeración de usuarios y fuga de correo por RUT
- **Severidad:** Alta
- **Ubicación:** `auth_service/controller/AuthController.java:30-37`
- **Descripción:** `GET /api/auth/resolver-rut/{rut}` es público y devuelve el correo y el nombre de cualquier usuario activo a partir de su RUT. El mensaje de error también confirma si el RUT existe.
- **Impacto:** un atacante puede recorrer RUTs y obtener un listado de funcionarios y pacientes con sus correos, que luego sirven para phishing o ataques dirigidos. Es un dato personal protegido por la ley.
- **Recomendación:** eliminar el endpoint o resolver el correo solo para el flujo de login, sin devolverlo en la respuesta. Responder siempre con el mismo mensaje.

#### SEC-08 — Correos OTP redirigidos a una dirección personal fija
- **Severidad:** Media
- **Ubicación:** `auth_service/service/OtpService.java:110-112`
- **Descripción:** cualquier correo que termine en `@rednorte.cl` se reenvía a `<correo-personal-redactado>@gmail.com`, una dirección fija escrita en el código.
- **Impacto:** los códigos de acceso de administradores y médicos llegan a un tercero. Es una falla de confidencialidad y además hace que el 2FA no proteja la cuenta real. Un desarrollador que lo olvide puede enviarlo a producción.
- **Recomendación:** eliminar la redirección. Si se necesita para pruebas, usar una variable de entorno en un perfil de desarrollo, nunca en el código.

### D. Mecanismo 2FA (OTP)

#### SEC-04 — El 2FA se puede saltar mediante `firebase-login`
- **Severidad:** Alta
- **Ubicación:** `AuthController.java:61-75` (ruta de login) frente a `:104-165` (ruta OTP)
- **Descripción:** el OTP se valida en `/verificar-otp`, pero el JWT definitivo también se puede obtener directamente desde `/firebase-login` (ver SEC-01), que no exige OTP. El 2FA es, por tanto, opcional para un atacante.
- **Impacto:** el segundo factor no cumple su función para `ROLE_ADMIN` y `ROLE_MEDICO`, que son los roles que lo requieren según `OtpService.requiere2FA`.
- **Recomendación:** el JWT debe emitirse solo desde `/verificar-otp` para roles con 2FA, y `/firebase-login` debe rechazar esos roles hasta que el OTP se haya validado en la misma sesión.

#### SEC-06 — El código OTP se escribe en el log en texto plano
- **Severidad:** Alta
- **Ubicación:** `auth_service/service/OtpService.java:115`
- **Descripción:** `log.info("🔐 [OTP GENERADO] Para: {} (destino: {}) | Código: {}", ...)` escribe el código válido en el log de la aplicación.
- **Impacto:** cualquiera con acceso a `docker logs rednorte-backend` o a la plataforma de logs puede usar el código mientras esté vigente (5 minutos) y completar el 2FA.
- **Recomendación:** eliminar el código del mensaje de log. Si se necesita depurar, registrar solo un identificador o un hash.

#### SEC-09 — Sin límite de intentos ni bloqueo para el OTP
- **Severidad:** Media
- **Ubicación:** `OtpService.java:80-98`; `AuthController.java:104-165`
- **Descripción:** el código tiene 6 dígitos (900 000 combinaciones) y una vigencia de 5 minutos. No hay contador de intentos fallidos, ni bloqueo, ni limitación de tasa por correo o IP. Un atacante puede probar combinaciones de forma automatizada durante la ventana de validez, sobre todo si también puede solicitar nuevos códigos.
- **Impacto:** fuerza bruta contra el segundo factor.
- **Recomendación:** limitar a 3 a 5 intentos por código, invalidarlo tras superar el límite, y limitar la frecuencia de `solicitar-otp`.

### E. Gestión de secretos y credenciales

#### SEC-07 — Contraseñas semilla fijas en el código
- **Severidad:** Alta
- **Ubicación:** `auth_service/config/DataInitializer.java:141` (`Admin1234!`), `:192` (`Enfermera1234!`), `:212` (`Admision1234!`), `:235` y `:274` (`Paciente1234!`), `:583` (`Admin1234!`)
- **Descripción:** las contraseñas de las cuentas semilla están en claro en el código fuente. `DataInitializer` implementa `CommandLineRunner` **sin perfil**, así que se ejecuta en cualquier arranque, incluido producción. Además, `CLAUDE.md` remite a `README.md` para las contraseñas, lo que confirma que son públicas dentro del equipo.
- **Impacto:** si las cuentas no se cambian tras el primer despliegue, cualquiera que conozca el repositorio puede entrar como administrador. Como SEC-01 ya permite entrar sin contraseña, el riesgo se combina.
- **Recomendación:** generar contraseñas aleatorias desde una variable de entorno en el primer arranque, o desactivar el seed fuera de desarrollo (perfil `dev`). Rotar las contraseñas actuales.

### F. Sesión y tokens

#### SEC-11 — JWT de 24 h sin revocación
- **Severidad:** Media
- **Ubicación:** `security/JwtTokenProvider.java` (generación con expiración de `app.jwt.expiration-ms`), `application.properties` (`APP_JWT_EXPIRATION_MS`, valor por defecto 86 400 000 ms)
- **Descripción:** el token no tiene revocación. Cerrar sesión en el frontend no invalida el JWT en el servidor, y un cambio de contraseña o la desactivación de un usuario no corta el acceso hasta que el token expira. El filtro sí recarga el usuario desde la BD en cada petición, lo que ayuda a que la desactivación de la cuenta sea efectiva.
- **Impacto:** un token robado (por ejemplo, desde un equipo compartido) sigue válido hasta 24 horas.
- **Recomendación:** reducir la vigencia (15 a 60 minutos) con refresh token, o mantener una lista de revocación por `jti`/fecha de cambio de contraseña.

### G. Configuración de CORS y cabeceras HTTP

#### SEC-12 — Dos configuraciones de CORS contradictorias
- **Severidad:** Media
- **Ubicación:** `security/SecurityConfig.java:62-76` (orígenes explícitos) y `config/CorsConfig.java:10-18` (`allowedOriginPatterns("*")`)
- **Descripción:** existen dos configuraciones de CORS. Spring Security usa la de `SecurityConfig`, pero la de MVC (`CorsConfig`) acepta cualquier origen. La existencia de ambas hace que el comportamiento dependa del orden de procesamiento y es difícil de auditar.
- **Impacto:** cualquier sitio web puede hacer peticiones a la API desde el navegador de un usuario autenticado en algunos flujos, y la política real es ambigua.
- **Recomendación:** eliminar `CorsConfig.java` y dejar una única fuente de verdad en `SecurityConfig`.

#### SEC-13 — Patrón de origen `http://100.*:*` demasiado amplio
- **Severidad:** Media
- **Ubicación:** `security/SecurityConfig.java:70`
- **Descripción:** el patrón `http://100.*:*` acepta cualquier IP que empiece por `100.`, que incluye todo el rango CGNAT y redes de terceros. Está pensado para una red privada concreta.
- **Recomendación:** restringirlo al rango exacto de la red privada usada, o eliminarlo en producción.

#### SEC-15 — Falta Content-Security-Policy y HSTS en Nginx
- **Severidad:** Media
- **Ubicación:** `Frontend/nginx.conf:13-17`
- **Descripción:** las cabeceras de seguridad presentes son `X-Frame-Options`, `X-Content-Type-Options`, `Referrer-Policy` y `X-XSS-Protection`. No hay `Content-Security-Policy` (la principal defensa contra XSS en una SPA) ni `Strict-Transport-Security`.
- **Impacto:** un fallo de XSS en el frontend no tiene una segunda barrera, y el navegador puede aceptar conexiones HTTP sin forzar HTTPS.
- **Recomendación:** agregar una CSP restrictiva y `Strict-Transport-Security` (si el dominio ya siempre sirve HTTPS a través de Cloudflare).

#### SEC-16 — `X-XSS-Protection` es obsoleta
- **Severidad:** Baja
- **Ubicación:** `Frontend/nginx.conf:16`
- **Descripción:** los navegadores modernos ya no usan este filtro, y en algunos casos puede introducir vulnerabilidades. La CSP (SEC-15) la reemplaza.
- **Recomendación:** eliminar la cabecera al implementar la CSP.

#### SEC-17 — Cabecera `Authorization` expuesta sin necesidad
- **Severidad:** Baja
- **Ubicación:** `security/SecurityConfig.java` (`setExposedHeaders`), `config/CorsConfig.java:18`
- **Descripción:** el backend expone la cabecera `Authorization` al JavaScript del navegador. Solo sería necesaria si el cliente leyera el token desde la respuesta, cosa que este sistema no hace.
- **Recomendación:** quitar `Authorization` de `exposedHeaders`.

### H. Registro y trazabilidad

#### SEC-14 — Logs de seguridad en nivel DEBUG
- **Severidad:** Media
- **Ubicación:** `BackEnd/src/main/resources/application.properties:31-35`
- **Descripción:** están activados `cl.duoc.rednorte=DEBUG`, `org.springframework.security=DEBUG` y `org.springframework.web=DEBUG`, y además `org.springframework.web.cors=TRACE`. En producción pueden registrarse cabeceras, parámetros y datos de peticiones, incluido el código OTP (SEC-06) y datos personales.
- **Impacto:** exposición de datos sensibles en los logs del contenedor, que tienen un acceso más amplio que la base de datos.
- **Recomendación:** usar `INFO` o `WARN` en producción, y `DEBUG` solo en un perfil de desarrollo.

### I. Infraestructura y red

#### SEC-18 — Puerto de streaming de RabbitMQ publicado en todas las interfaces
- **Severidad:** Baja
- **Ubicación:** `docker-compose.yml:47` (`"${RABBITMQ_STREAM_PORT:-5552}:5552"`)
- **Descripción:** el puerto 5552 (streams) se publica en `0.0.0.0`. `CLAUDE.md` solo declara como excepción intencional `5672` y `15672`. El 5552 no aparece en esa lista, así que es una inconsistencia entre la política y la configuración.
- **Impacto:** superficie de ataque adicional en la red del servidor, sin una justificación documentada.
- **Recomendación:** confirmar si el streaming se usa desde fuera del host. Si no, publicarlo en `127.0.0.1` o eliminar la línea. Si sí, documentarlo en `CLAUDE.md`.

#### SEC-19 — Nginx sin límite de tasa (rate limiting)
- **Severidad:** Baja
- **Ubicación:** `Frontend/nginx.conf`
- **Descripción:** no hay `limit_req` ni `limit_conn` sobre `/api/auth/`, donde están el login y el envío de OTP.
- **Impacto:** facilita la fuerza bruta de contraseñas y el envío masivo de correos (SEC-09, SEC-06).
- **Recomendación:** definir `limit_req_zone` para `/api/auth/` (por ejemplo, 5 peticiones por minuto por IP).

### J. Documentación frente a realidad

#### SEC-20 — `CLAUDE.md` describe una validación de Firebase que no existe
- **Severidad:** Baja (pero tiene impacto en la toma de decisiones)
- **Ubicación:** `CLAUDE.md`, sección *Flujo de autenticación*, paso 2
- **Descripción:** la documentación dice que el backend *"valida el token con Firebase Admin"*. El código no lo hace (ver SEC-01). Quien lea la documentación asumirá que el login es seguro.
- **Recomendación:** corregir la documentación al estado real hasta que se implemente la validación, y actualizarla al corregir SEC-01.

---

## 4. Lo que está bien implementado

Estos controles existen y deben mantenerse:

- **Firma del JWT** con HMAC-SHA256 y clave desde `APP_JWT_SECRET` (`JwtTokenProvider.java`). La validación rechaza tokens mal formados, expirados o con firma inválida.
- **Roles recargados desde la BD** en cada petición (`JwtAuthenticationFilter.java`). Un cambio de rol o la desactivación de una cuenta surten efecto de inmediato en el filtro.
- **`@PreAuthorize` en los controladores clínicos**: triage (12), farmacia (6), pacientes (7), portal de pacientes (4), auditoría (2) y auth (8). Es el patrón correcto.
- **Corrección de BOLA/IDOR** en el portal de pacientes (commit `06df69e`).
- **Contraseñas con BCrypt** (`SecurityConfig.passwordEncoder`).
- **Sesión stateless** y CSRF deshabilitado, coherente con una API que usa Bearer y no cookies.
- **Secretos por variable de entorno**: `.env` está ignorado por git y no hay archivos de credenciales trackeados. `.env.example` no incluye valores reales.
- **Puertos sensibles en localhost**: MySQL y backend solo en `127.0.0.1`.
- **OTP con `SecureRandom`** y eliminación del código tras usarlo.
- **Cabeceras básicas** en Nginx (`X-Frame-Options`, `nosniff`, `Referrer-Policy`).

---

## 5. Plan de corrección sugerido

| Fase | Falencias | Acción | Prioridad |
|---|---|---|---|
| 1. Inmediata | SEC-01, SEC-02 | Validar ID token con Firebase Admin; proteger `/api/admin/**` con rol. | Urgente |
| 1. Inmediata | SEC-03 | Endpoints de laboratorio y streaming protegidos con `@PreAuthorize` y `.authenticated()`. | **Mitigado (24-Nov-2026)** |
| 1. Inmediata | SEC-06, SEC-07 | Quitar el OTP del log; rotar contraseñas semilla y desactivar el seed fuera de desarrollo. | Urgente |
| 2. Corto plazo | SEC-04, SEC-05, SEC-08, SEC-09, SEC-10 | Forzar OTP en el flujo para roles 2FA; eliminar `resolver-rut` y la redirección de correo; límite de intentos; restringir `/validar`. | Alta |
| 3. Mediano plazo | SEC-11, SEC-12, SEC-13, SEC-14, SEC-15 | Vigencia corta de JWT con refresh; una sola config de CORS; logs en INFO; CSP y HSTS. | Media |
| 4. Mantenimiento | SEC-16 a SEC-20 | Limpiar cabeceras, rate limiting en Nginx, revisar puerto 5552, corregir `CLAUDE.md`. | Baja |

### Verificación posterior

Después de cada corrección conviene comprobar, con pruebas dinámicas (por ejemplo, con `curl` o Postman sobre el entorno local):

- `GET /api/laboratorio/historial` sin token responde **403 Forbidden** (Verificado en producción el 24-Nov-2026).
- `POST /api/auth/firebase-login` con solo `{"email":"admin@rednorte.cl"}` debe responder **401**.
- `POST /api/admin/queues/{name}/purge` sin token debe responder **401** o **403**.
- `GET /api/auth/resolver-rut/{rut}` no debe devolver el correo.
- Los logs de `rednorte-backend` no deben contener códigos OTP.
- `POST /api/auth/verificar-otp` con el mismo código dos veces debe fallar la segunda vez.

---

## 6. Limitaciones de este análisis

- Revisión **estática**: no se ejecutó la aplicación ni se enviaron peticiones reales. Algunas severidades podrían cambiar tras una prueba dinámica.
- No se revisó el código del frontend en profundidad más allá del flujo de login, ni la configuración real de Cloudflare, ni el contenido de `README.md`.
- No se revisó la seguridad de RabbitMQ (usuarios, permisos por vhost, TLS) más allá de la configuración de compose.
- No se revisó la configuración de Firebase en la consola (reglas de Realtime Database, dominios autorizados).
- Las recomendaciones son orientativas; cada cambio debe probarse antes de desplegarse.
