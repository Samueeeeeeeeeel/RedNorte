# 📋 Guía de Demostración y Evaluación Docente
## Integración Cloud (Firebase, Google Cloud, Railway), API Manager, IDaaS y Despliegue en Vivo — RedNorte

**Proyecto:** RedNorte — Sistema de Gestión Clínica y Triage Hospitalario  
**Materia / Módulo:** Arquitectura de Software, Cloud Computing & Seguridad  
**Fecha:** 2026  
**Documento para:** Demostración práctica en vivo frente al docente / evaluador, con detalle exacto de archivos y números de línea.

---

## 🗺️ Mapa de Arquitectura Cloud: Migración de Local a Cloud

El software fue migrado desde una infraestructura local tradicional (XAMPP/MySQL local + localhost:8080 + localhost:4200) hacia un ecosistema de nube híbrido y serverless compuesto por tres proveedores:

```text
┌──────────────────────────────────────────────────────────────────────────────────┐
│                             CLIENTE / NAVEGADOR WEB                              │
└────────────────────────────────────────┬─────────────────────────────────────────┘
                                         │ HTTPS
                                         ▼
┌──────────────────────────────────────────────────────────────────────────────────┐
│ 1. FIREBASE HOSTING (CDN Global) & REVERSE PROXY / API GATEWAY                   │
│    • Dominio Cloud: https://rednorte-c4b1e.web.app                               │
│    • Aloja la SPA Angular 21 (HTML, SCSS, JS compilado)                          │
│    • Regla de Reescritura / Proxy: /api/**  ──> Google Cloud Run                 │
└──────────────────────┬───────────────────────────────────┬───────────────────────┘
                       │                                   │
      (Autenticación)  │                                   │ (Proxy HTTP /api/**)
      OAuth 2.0 / OIDC │                                   │
                       ▼                                   ▼
┌──────────────────────────────┐   ┌───────────────────────────────────────────────┐
│ 2. FIREBASE AUTHENTICATION   │   │ 3. GOOGLE CLOUD PLATFORM (GCP)                │
│    (IDaaS - Identity Tenant) │   │    Cloud Run: Servicio "rednorte-backend"     │
│    • Tenant: rednorte-c4b1e  │   │    • Contenedor Docker: Spring Boot 3.5 / J17 │
│    • Proveedor: Email/Pass   │   │    • Filtro de Seguridad: JwtAuthentication   │
│    • Emisión de ID Token JWT │   │    • Región: us-central1                      │
└──────────────┬───────────────┘   └───────────────────────┬───────────────────────┘
               │                                           │
               │ Token Sincronizado                        │ JDBC TLS / SSL (Puerto 3306)
               └───────────────────────────────────────────┤
                                                           ▼
                                   ┌───────────────────────────────────────────────┐
                                   │ 4. RAILWAY CLOUD DATABASE                     │
                                   │    • Instancia MySQL 8.0 Cloud Gestionada     │
                                   │    • Base de Datos: db_pacientes              │
                                   │    • Conexión: Variable SPRING_DATASOURCE_URL │
                                   └───────────────────────────────────────────────┘
```

---

## 📑 Tabla de Configuración: Archivos y Líneas de Código por Criterio

| Criterio de la Rúbrica | Archivo de Configuración | Líneas | Proveedor / Servicio |
| :--- | :--- | :--- | :--- |
| **1. Instancia API Manager en Nube** | [`firebase.json`](file:///Users/camnr/Documents/GitHub/RedNorte/firebase.json) | L9-L16 | Firebase Hosting + Cloud Run Proxy |
| **2. Enrutamiento hacia el Backend** | [`firebase.json`](file:///Users/camnr/Documents/GitHub/RedNorte/firebase.json) <br> [`application.properties`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/resources/application.properties) | L10-L16 <br> L10-L11 | Google Cloud Run + Spring Boot |
| **3. Frontend Consume vía API Manager** | [`environment.ts`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend/src/environments/environment.ts) <br> [`auth.interceptor.ts`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend/src/app/auth.interceptor.ts) | L6-L8 <br> L1-L25 | Angular 21 (HTTP Client) |
| **4. Validación de JWT (Aceptar/Rechazar)** | [`JwtAuthenticationFilter.java`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/JwtAuthenticationFilter.java) <br> [`JwtTokenProvider.java`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/JwtTokenProvider.java) <br> [`SecurityConfig.java`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/SecurityConfig.java) | L46-L65 <br> L108-L128 <br> L44-L56 | Spring Security 6 (Backend) |
| **5. Tenant IDaaS y Usuarios Registrados** | [`firebase.config.ts`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend/src/app/firebase.config.ts) <br> [`DataInitializer.java`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/config/DataInitializer.java) | L5-L20 <br> L47-L100 | Firebase Auth Tenant `rednorte-c4b1e` |
| **6. Login OAuth 2.0 / OIDC en Frontend** | [`login.ts`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend/src/app/login/login.ts) <br> [`AuthController.java`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/controller/AuthController.java) | L90-L128 <br> L56-L105 | Firebase Auth SDK + Spring Boot Sync |
| **7. Despliegue en la Nube e Integración** | [`Dockerfile` (Backend)](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/Dockerfile) <br> [`application.properties`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/resources/application.properties) | L1-L30 <br> L14-L17 | Google Cloud Run + Railway MySQL |

---

## 🔍 Detalle Paso a Paso de Cada Criterio para la Presentación

---

### 1. El estudiante debe mostrar en la plataforma cloud la creación de la instancia de API Manager en funcionamiento

* **Servicio Cloud Consumido:** **Google Cloud Platform (GCP) & Firebase Hosting Gateway**
* **¿Dónde está configurado en el código?**
  * Archivo: [`firebase.json`](file:///Users/camnr/Documents/GitHub/RedNorte/firebase.json)
  * **Líneas 9 a 16:**
    ```json
    "rewrites": [
      {
        "source": "/api/**",
        "run": {
          "serviceId": "rednorte-backend",
          "region": "us-central1"
        }
      },
      {
        "source": "**",
        "destination": "/index.html"
      }
    ]
    ```
* **Qué mostrar en vivo al docente:**
  1. Ingresar a la consola de **Firebase** o **Google Cloud Console** -> Proyecto `rednorte-c4b1e`.
  2. Ir a **Hosting** y **Cloud Run**.
  3. Mostrar el estado **ACTIVO** del Gateway de reescritura que recibe el tráfico de red de internet y lo enruta hacia la instancia de microservicio en la región `us-central1`.

---

### 2. El estudiante debe mostrar la configuración del API Manager que permite llamar a los endpoints del backend

* **Servicio Cloud Consumido:** **Google Cloud Run + Spring Boot Web Engine**
* **¿Dónde está configurado en el código?**
  * Archivo: [`G-main/Proyecto/Stack/BackEnd/src/main/resources/application.properties`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/resources/application.properties)
  * **Líneas 10 a 11:**
    ```properties
    server.port=${PORT:8080}
    server.forward-headers-strategy=framework
    ```
    * `server.port=${PORT:8080}`: Permite que Cloud Run inyecte dinámicamente la variable de entorno de puerto de escucha.
    * `server.forward-headers-strategy=framework`: Permite que Spring Boot reconozca que las peticiones vienen a través del API Manager/Proxy inverso (cabeceras `X-Forwarded-For`, `X-Forwarded-Proto`).
  * Archivo: [`G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/SecurityConfig.java`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/SecurityConfig.java)
  * **Líneas 47 a 51:**
    ```java
    .authorizeHttpRequests(auth -> auth
        .requestMatchers(org.springframework.http.HttpMethod.OPTIONS, "/**").permitAll()
        .requestMatchers("/api/auth/**").permitAll()
        .anyRequest().authenticated()
    );
    ```
* **Qué mostrar en vivo al docente:**
  * Mostrar cómo los endpoints `/api/auth/**` quedan expuestos para el handshake de autenticación y cómo las rutas de negocio (`/api/pacientes/**`, `/api/triage/**`) quedan custodiadas bajo autorización obligatoria.

---

### 3. El estudiante debe demostrar que el frontend consume los endpoints a través del API Manager correctamente configurado

* **Servicio Cloud Consumido:** **Angular 21 SPA (Frontend) hacia API Gateway**
* **¿Dónde está configurado en el código?**
  * Archivo: [`G-main/Proyecto/Stack/Frontend/src/environments/environment.ts`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend/src/environments/environment.ts)
  * **Líneas 6 a 8:**
    ```typescript
    apiUrl: (typeof window !== 'undefined' && window.location.hostname === 'localhost' && window.location.port === '4200')
      ? 'http://localhost:8080/api'
      : '/api',
    ```
    * En la nube, `apiUrl` pasa a ser relativo `'/api'`, garantizando que toda llamada sale al API Manager en el mismo dominio (Same-Origin), eliminando problemas de CORS.
  * Archivo: [`G-main/Proyecto/Stack/Frontend/src/app/auth.interceptor.ts`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend/src/app/auth.interceptor.ts)
  * **Líneas 9 a 21:**
    ```typescript
    const token = localStorage.getItem('token_clinica');
    if (token) {
      const clonedRequest = req.clone({
        setHeaders: {
          Authorization: `Bearer ${token}`
        }
      });
      return next(clonedRequest);
    }
    ```
* **Qué mostrar en vivo al docente:**
  * Abrir las **DevTools** (`F12`) en `https://rednorte-c4b1e.web.app`, ir a la pestaña **Network (Red)** y mostrar que cualquier consulta (ej. `GET /api/pacientes` o `GET /api/triage/activos`) viaja con la cabecera `Authorization: Bearer eyJhbGciOi...` apuntando al dominio del Gateway.

---

### 4. El estudiante debe mostrar que el API Manager valida JWT, rechazando peticiones inválidas y aceptando las correctas

* **Servicio Cloud Consumido:** **Spring Security Filter Chain en Cloud Run**
* **¿Dónde está configurado en el código?**
  * Archivo: [`G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/JwtAuthenticationFilter.java`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/JwtAuthenticationFilter.java)
  * **Líneas 46 a 64:**
    ```java
    String token = extraerTokenDeRequest(request);

    if (StringUtils.hasText(token) && jwtTokenProvider.validarToken(token)) {
        String email = jwtTokenProvider.getEmailDesdeToken(token);
        UserDetails userDetails = userDetailsService.loadUserByUsername(email);
        ...
        SecurityContextHolder.getContext().setAuthentication(authToken);
    }
    filterChain.doFilter(request, response);
    ```
  * Archivo: [`G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/JwtTokenProvider.java`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/security/JwtTokenProvider.java)
  * **Líneas 108 a 128:**
    ```java
    public boolean validarToken(String token) {
        try {
            Jwts.parser().verifyWith(getSigningKey()).build().parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
    ```
* **Qué mostrar en vivo al docente (Pruebas con cURL o Postman):**
  1. **Prueba Rechazo (Sin Token):**
     ```bash
     curl -i -X GET "https://rednorte-c4b1e.web.app/api/pacientes"
     # Salida esperada: HTTP 401 Unauthorized / 403 Forbidden
     ```
  2. **Prueba Rechazo (Token Falso/Manipulado):**
     ```bash
     curl -i -X GET "https://rednorte-c4b1e.web.app/api/pacientes" \
       -H "Authorization: Bearer token_falso_invalido_xyz123"
     # Salida esperada: HTTP 401 Unauthorized
     ```
  3. **Prueba Aceptación (Token Válido):**
     ```bash
     curl -i -X GET "https://rednorte-c4b1e.web.app/api/pacientes" \
       -H "Authorization: Bearer <TOKEN_OBTENIDO_EN_LOGIN>"
     # Salida esperada: HTTP 200 OK con el listado JSON de pacientes
     ```

---

### 5. El estudiante debe mostrar la creación del tenant en IDaaS y la existencia de usuarios registrados

* **Servicio Cloud Consumido:** **Firebase Authentication (Tenant de Google Cloud Identity)**
* **¿Dónde está configurado en el código?**
  * Archivo: [`G-main/Proyecto/Stack/Frontend/src/app/firebase.config.ts`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend/src/app/firebase.config.ts)
  * **Líneas 5 a 13 y Línea 19:**
    ```typescript
    export const firebaseConfig = {
      apiKey: "AIzaSyCQhSfr3Yjhe6xDfx9sgrssq5IuvE-jwYo",
      authDomain: "rednorte-c4b1e.firebaseapp.com",
      projectId: "rednorte-c4b1e",
      storageBucket: "rednorte-c4b1e.firebasestorage.app",
      messagingSenderId: "517296727801",
      appId: "1:517296727801:web:dbc46bf916e72d33d06428",
      measurementId: "G-4NPCLX41FL"
    };

    export const auth = getAuth(app);
    ```
  * Archivo: [`G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/config/DataInitializer.java`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/config/DataInitializer.java)
  * **Líneas 47 a 100:**
    * Inicialización en base de datos de los usuarios sincronizados con el tenant IDaaS:
      * `admin@rednorte.cl` (Rol: Administrador)
      * `medico@rednorte.cl` (Rol: Médico)
      * `admision@rednorte.cl` (Rol: Admisión)
* **Qué mostrar en vivo al docente:**
  1. Abrir la consola de **Firebase Console** -> Proyecto `rednorte-c4b1e`.
  2. Ir a **Build -> Authentication -> Users**.
  3. Mostrar la tabla de usuarios registrados con sus UIDs, fecha de creación y método de acceso habilitado (Email/Password).

---

### 6. El estudiante debe demostrar que el frontend utiliza OAuth 2.0/OpenID Connect para iniciar sesión y obtener un JWT válido

* **Servicio Cloud Consumido:** **Firebase Auth SDK (OIDC / OAuth 2.0 Client)**
* **¿Dónde está configurado en el código?**
  * Archivo: [`G-main/Proyecto/Stack/Frontend/src/app/login/login.ts`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend/src/app/login/login.ts)
  * **Líneas 8 a 9:**
    ```typescript
    import { auth } from '../firebase.config';
    import { signInWithEmailAndPassword } from 'firebase/auth';
    ```
  * **Líneas 91 a 96:**
    ```typescript
    // 1. Llamada al protocolo de autenticación con IDaaS
    const credencialFirebase = await signInWithEmailAndPassword(auth, emailParaFirebase, this.password);
    const firebaseUser = credencialFirebase.user;

    // 2. Obtención del token JWT OIDC firmado por Google/Firebase
    const idToken = await firebaseUser.getIdToken();
    ```
  * **Líneas 99 a 120:**
    ```typescript
    // 3. Envío al backend para sincronizar permisos y almacenamiento del token
    this.http.post(`${environment.apiUrl}/auth/firebase-login`, { idToken, email: firebaseUser.email }).subscribe({
      next: (respuesta: any) => {
        const tokenFinal = respuesta.token || idToken;
        localStorage.setItem('token_clinica', tokenFinal);
        this.router.navigate(['/dashboard']);
      }
    });
    ```
  * Archivo: [`G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/controller/AuthController.java`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/auth_service/controller/AuthController.java)
  * **Líneas 56 a 75:** Endpoint `/api/auth/firebase-login` que procesa el `idToken`.
* **Qué mostrar en vivo al docente:**
  * En DevTools -> **Application -> Local Storage**: mostrar la variable `token_clinica`.
  * Pegar el token en [jwt.io](https://jwt.io) y mostrar los claims estándar de OIDC:
    * `iss` (Emisor): `https://securetoken.google.com/rednorte-c4b1e`
    * `sub`: Identificador único de usuario (UID de Firebase)
    * `aud`: `rednorte-c4b1e`
    * `exp`: Tiempo de expiración del token.

---

### 7. El estudiante debe mostrar en la nube que el backend y el frontend están desplegados, activos e integrados

* **Servicios Cloud Consumidos:** 
  1. **Frontend:** Firebase Hosting (`https://rednorte-c4b1e.web.app`)
  2. **Backend:** Google Cloud Run (`rednorte-backend` en `us-central1`)
  3. **Base de Datos Cloud:** Railway Cloud Database (MySQL 8.0)
* **¿Dónde está configurado en el código?**
  * **Contenedorización del Backend para Cloud Run:**
    * Archivo: [`G-main/Proyecto/Stack/BackEnd/Dockerfile`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/Dockerfile)
    * **Líneas 1 a 30:** Compilación multi-etapa con Maven y empaquetado en imagen `eclipse-temurin:17-jre-alpine` exponiendo el puerto `8080`.
  * **Conexión Cloud a Railway Database:**
    * Archivo: [`G-main/Proyecto/Stack/BackEnd/src/main/resources/application.properties`](file:///Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd/src/main/resources/application.properties)
    * **Líneas 14 a 17:**
      ```properties
      spring.datasource.url=${SPRING_DATASOURCE_URL:jdbc:mysql://localhost:3306/db_pacientes?useSSL=false&serverTimezone=America/Santiago&allowPublicKeyRetrieval=true&useUnicode=true&characterEncoding=UTF-8}
      spring.datasource.username=${SPRING_DATASOURCE_USERNAME:root}
      spring.datasource.password=${SPRING_DATASOURCE_PASSWORD:}
      spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
      ```
      * En Google Cloud Run se inyectan las variables de entorno de la base de datos de Railway:
        * `SPRING_DATASOURCE_URL=jdbc:mysql://roundhouse.proxy.rlwy.net:PORT/railway`
        * `SPRING_DATASOURCE_USERNAME=root`
        * `SPRING_DATASOURCE_PASSWORD=*****`
* **Qué mostrar en vivo al docente:**
  1. **Consola Railway:** Mostrar el dashboard del proyecto con el servicio **MySQL 8.0** activo, el uso de memoria/CPU y la pestaña *Connect* con las variables de conexión.
  2. **Consola Google Cloud Run:** Mostrar el servicio `rednorte-backend` con estado verde (**Healthy / Ready**), apuntando a las variables de conexión a Railway.
  3. **Demostración de Integración en Tiempo Real:**
     * Abrir `https://rednorte-c4b1e.web.app`.
     * Iniciar sesión como `medico@rednorte.cl`.
     * Registrar un nuevo paciente o actualizar un Triage.
     * Ir a la consola de Railway (o conectarse vía DBeaver/HeidiSQL a la base de datos de Railway) y mostrar que el registro existe físicamente en la tabla `listas_espera` o `pacientes`.
