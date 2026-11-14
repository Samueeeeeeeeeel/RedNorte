# 03 — Frontend

Ruta base: `G-main/Proyecto/Stack/Frontend/`. Aplicación **Angular 21** con componentes *standalone*, SCSS y TypeScript 5.9. Se compila a una SPA estática que sirve Nginx.

## 1. Stack y dependencias

| Paquete | Versión (`package.json`) | Uso |
|---|---|---|
| `@angular/*` (core, router, forms, common, compiler, platform-browser) | `^21.2.0` | Framework |
| `firebase` | `^12.19.0` | Autenticación (Firebase Auth) y Realtime Database |
| `rxjs` | `~7.8.0` | Peticiones HTTP y flujos |
| `vitest` | `^4.0.8` (dev) | Pruebas unitarias (runner de `ng test`) |

Scripts: `npm start` (`ng serve`), `npm run build` (`ng build`), `npm test` (`ng test`).

## 2. Estructura del código

```
src/
├── main.ts                       Arranque de la aplicación
├── index.html / styles.scss      Página base y estilos globales
├── environments/environment.ts   apiUrl y configuración pública de Firebase
└── app/
    ├── app.ts / app.html / app.scss   Componente raíz
    ├── app.config.ts             provideRouter, provideHttpClient + authInterceptor
    ├── app.routes.ts             Tres rutas: '' (Home), 'login', 'dashboard'
    ├── auth.interceptor.ts       Añade Authorization: Bearer <token>
    ├── firebase.config.ts        Inicialización de Firebase en el cliente
    ├── home.ts, login/           Pantallas de entrada
    ├── dashboard/                Shell autenticada: integra las secciones del sistema
    ├── core/
    │   ├── components/universal-clock/   Reloj de cabecera
    │   └── services/             Un servicio HTTP por dominio (10 servicios)
    └── features/                 Pantallas por dominio (10 componentes)
```

El punto de entrada funcional es `Dashboard`: importa las pantallas de cada dominio como componentes standalone (pacientes, triage, reportes, farmacia, auditoría, portal del paciente, laboratorio, saturación). Solo hay tres rutas declaradas; el resto de la navegación ocurre dentro del `Dashboard`.

## 3. Configuración de la aplicación

### 3.1 Rutas (`app.routes.ts`)

| Ruta | Componente | Observación |
|---|---|---|
| `''` | `Home` | Pantalla de inicio (`pathMatch: full`) |
| `login` | `Login` | Inicio de sesión (Firebase + JWT institucional + OTP) |
| `dashboard` | `Dashboard` | Shell principal. **No tiene guardia de ruta** (`canActivate`): la protección depende de la API |

### 3.2 Proveedores (`app.config.ts`)

- `provideBrowserGlobalErrorListeners()`
- `provideRouter(routes)`
- `provideHttpClient(withInterceptors([authInterceptor]))`

### 3.3 Interceptor de autenticación (`auth.interceptor.ts`)

1. Excluye de la cabecera las URL que contienen `/auth/login` y `/auth/firebase-login`.
2. Lee el JWT institucional desde `localStorage` con la clave `token_clinica`.
3. Si existe, clona la petición con `Authorization: Bearer <jwt>`.

El token queda en `localStorage`, accesible para cualquier script que se ejecute en el origen. Ver hallazgo H8 en [05](05-seguridad-y-hallazgos.md).

### 3.4 Entorno (`environments/environment.ts`)

- `apiUrl`: `http://localhost:8080/api` cuando el host es `localhost` o `127.0.0.1`; en cualquier otro caso, `/api` (ruta relativa, mismo origen).
- `firebase`: configuración del proyecto `rednorte-c4b1e` (apiKey, authDomain, projectId, etc.).

> La `apiKey` de Firebase para clientes web **no es un secreto**: identifica el proyecto y la seguridad real depende de las reglas de Firebase y de la verificación en el backend. Los comentarios del archivo mencionan Firebase Hosting y Cloud Run, que ya no son la topología de producción (Nginx + Cloudflare Tunnel); conviene actualizarlos.

## 4. Servicios HTTP (`core/services/`)

| Servicio | Dominio | Responsabilidad |
|---|---|---|
| `PacienteService` | Pacientes | Listado, ficha por RUT, datos clínicos, activación, rectificación |
| `TriageService` | Triage | Ingreso, activos, pendientes, atención, alta, reasignación, reportes |
| `FarmaciaService` | Farmacia | Recetas, entrega, inventario, PDF |
| `AuditoriaService` | Auditoría | Consulta de eventos de auditoría |
| `PortalPacienteService` | Portal del paciente | Atenciones y documentos propios |
| `CatalogoClinicoService` | Laboratorio | Catálogo de exámenes |
| `StreamingHospitalService` | Streaming | Conexión WebSocket a `/api/ws-rednorte` y recepción de métricas |
| `RealtimeSyncService` | Tiempo real | Suscripción a Firebase Realtime Database (`onValue`) para refrescar tableros |
| `FirebaseUserService` | Identidad | Datos del usuario de Firebase |
| `TimeService` | Utilidad | Hora sincronizada para el reloj |

### 4.1 Tiempo real: dos canales

- **Firebase Realtime Database** (`RealtimeSyncService`): señal de cambio que hace refrescar los tableros de triage. Escucha la ruta `notificaciones/triage`, que escribe el backend desde `FirebaseEventPublisher`.
- **WebSocket STOMP** (`StreamingHospitalService`): conecta a `ws://` o `wss://` según el protocolo de la página, en `/api/ws-rednorte`. Recibe `/topic/metricas-urgencia`, `/topic/resultados-laboratorio`, `/topic/alertas-laboratorio` y `/topic/triage-actualizaciones`. En `localhost` apunta a `ws://localhost:8080/api/ws-rednorte`.

## 5. Pantallas (`features/`)

| Dominio | Componente | Función |
|---|---|---|
| Pacientes | `paciente-lista` | Listado y búsqueda |
| Pacientes | `paciente-detalle` | Ficha clínica, edición de datos clínicos |
| Pacientes | `paciente-registro` | Alta de paciente |
| Pacientes | `portal-paciente` | Vista del propio paciente: atenciones y documentos |
| Triage | `triage-tablero` | Tablero de cola y clasificación Manchester |
| Farmacia | `farmacia-tablero` | Recetas pendientes, entrega, inventario |
| Reportes | `reportes-clinicos` | Estadísticas de triage y atención |
| Laboratorio | `laboratorio-emisor` | Emisión de resultados de exámenes |
| Saturación | `dashboard-saturacion` | Métricas de ocupación en vivo |
| Admin | `auditoria-visor` | Visualización del registro de auditoría |

Componente común: `core/components/universal-clock`.

## 6. Build y despliegue

`Dockerfile` del frontend, en dos etapas:

1. `node:20-alpine`: `npm ci`, `npm run build`. La salida está en `dist/frontend-clinica/browser`.
2. `nginx:alpine`: copia la salida a `/usr/share/nginx/html` y usa `nginx.conf` como configuración del sitio.

`nginx.conf` resumen:

- `location /api/` → `proxy_pass http://backend:8080/api/` con cabeceras de WebSocket y timeouts de 3600 s.
- `location /ws-rednorte` → `proxy_pass http://backend:8080/ws-rednorte`.
- Activos estáticos con caché de 6 meses e `immutable`.
- `location /` con `try_files $uri $uri/ /index.html` (fallback de SPA) y `Cache-Control: no-cache` para `index.html`.
- Cabeceras: `X-Frame-Options SAMEORIGIN`, `X-Content-Type-Options nosniff`, `Referrer-Policy strict-origin-when-cross-origin`, `X-XSS-Protection`.
- Gzip activado para texto, CSS, JS y JSON.

No hay cabecera `Content-Security-Policy`, lo que dificulta mitigar un eventual XSS (ver H8).

## 7. Calidad y pruebas

Hay tres archivos de prueba (`app.spec.ts`, `dashboard/dashboard.spec.ts`, `login/login.spec.ts`), ejecutados con Vitest. Resultados y análisis en [07 — Pruebas](07-pruebas-y-verificacion.md#3-frontend).

Advertencias del build de producción (no bloquean): uso de `darken()` y otras funciones de color de Sass obsoletas en `login.scss`.
