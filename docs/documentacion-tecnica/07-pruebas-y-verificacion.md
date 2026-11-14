# 07 — Pruebas y verificación

Este documento reúne las pruebas que existen en el repositorio, el resultado de ejecutarlas en la fecha de corte (**2026-11-13**) y las brechas de cobertura. Distingue lo que se **ejecutó** de lo que solo se **leyó**.

## 1. Resumen

| Área | Archivos de prueba | Pruebas | Resultado | Ejecutado |
|---|---|---|---|---|
| Backend (Spring Boot) | 1 | 1 (`contextLoads`) | **No ejecutado**: Java no está instalado | No |
| Frontend (Angular + Vitest) | 3 | 3 (una por archivo) | **2 pasan, 1 falla** + 1 error no controlado | Sí |
| Build de producción del frontend | — | — | **Compila** (advertencias de Sass) | Sí |
| Build de la imagen backend | — | — | Omite pruebas (`-DskipTests`) | No ejecutado (Docker no usado) |
| Pruebas de autorización (API) | 0 | 0 | — | — |
| Pruebas de integración / carga | 0 | 0 | — | — |
| Pruebas de la mensajería | 0 | 0 | — | — |

## 2. Backend

### 2.1 Prueba existente

Archivo: `G-main/Proyecto/Stack/BackEnd/src/test/java/cl/duoc/rednorte/auth_service/AuthServiceApplicationTests.java`

```java
@SpringBootTest
@ActiveProfiles("test")
class AuthServiceApplicationTests {
    @Test
    void contextLoads() { }
}
```

Qué comprueba: que el contexto de Spring arranca con el perfil `test`.

Qué **no** comprueba: nada del comportamiento. Una prueba vacía solo detecta errores de configuración de beans.

### 2.2 Configuración de prueba

`src/main/resources/application-test.yml`:

- Base de datos H2 en memoria (`MODE=MySQL`), con `ddl-auto=update` heredado.
- Consola H2 habilitada en `/h2-console`.
- `show-sql: true`.

Advertencia: el contexto completo también carga RabbitMQ (`RabbitAdmin`, listeners), Streams, Firebase y el correo. Sin broker ni `serviceAccountKey.json`, el arranque de la prueba puede fallar. **No se verificó** porque Java no estaba disponible.

### 2.3 Intento de ejecución

```text
./mvnw -B -q test
→ The JAVA_HOME environment variable is not defined correctly...
→ exit=1
```

En el equipo de documentación no hay JDK instalado (`java` no encontrado). Por eso no hay resultados de ejecución del backend.

**Para ejecutar localmente:**

```bash
# Requiere JDK 17
cd G-main/Proyecto/Stack/BackEnd
./mvnw test
```

### 2.4 Brechas en el backend

| Brecha | Impacto |
|---|---|
| No hay pruebas unitarias de `AuthService`, `TriageService`, `FarmaciaController` ni de los consumidores | Cambios de lógica no detectados |
| No hay pruebas de autorización (`@PreAuthorize`, `SecurityConfig`) | **Las fallas H1 y H2 no las detectaría ninguna prueba actual** |
| No hay pruebas del flujo `firebase-login` / OTP | H1 no tiene cobertura |
| No hay pruebas de los consumidores AMQP (ACK/NACK, DLQ) | H7 no tiene cobertura |
| `contextLoads` depende de RabbitMQ y Firebase | Puede fallar en CI sin infraestructura |

**Sugerencia prioritaria** (en este orden):

1. Pruebas de `SecurityConfig` con `MockMvc`: una petición sin token a `/api/admin/queues` debe devolver 401 o 403 (regresión de H2).
2. Prueba de `firebase-login`: un cuerpo con solo `email` debe devolver 401 (regresión de H1).
3. Pruebas de consumidores con `Channel` simulado: verificar `basicNack(requeue=false)` en fallo.
4. Pruebas de la regla de triage: `C1`/`C2` → `critico`, resto → `estandar`.

## 3. Frontend

### 3.1 Ejecución de `ng test`

Comando: `npx ng test --watch=false` (Vitest, sin navegador).

Resultado observado:

```text
Test Files  1 failed | 2 passed (3)
Tests       1 failed | 2 passed (3)
Errors      1 error
```

| Archivo | Prueba | Resultado |
|---|---|---|
| `app.spec.ts` | `App > should create the app` | Pasa |
| `login/login.spec.ts` | `Login > should create` | Pasa |
| `dashboard/dashboard.spec.ts` | `Dashboard > should create` | **Falla** |

### 3.2 Fallo en `dashboard.spec.ts`

Mensaje:

```text
TypeError: this.pacienteService.obtenerMedicos is not a function
```

Causa: el componente `Dashboard` llama a `pacienteService.obtenerMedicos()` (línea 354 de `dashboard.ts`), pero el mock de `PacienteService` en la prueba solo define `listarPacientes`, `actualizarDatosClinicos`, `activarPaciente`, `desactivarPaciente`, `registrarPaciente`, `registrarPersonalAdmin` y `cambiarPassword`. La prueba quedó desactualizada respecto al componente.

Error adicional no controlado:

```text
TypeError: The "event" argument must be an instance of Event. Received an instance of Event
```

Origen: se produce en `undici` (WebSocket de Node 22) durante la prueba del dashboard. Es probable que el componente intente abrir una conexión real (`StreamingHospitalService` a `/api/ws-rednorte`, o `RealtimeSyncService` a Firebase) porque el mock no la sustituye. **No se confirmó la causa exacta.** Se corrige mockeando `StreamingHospitalService` y `RealtimeSyncService`.

**Corrección sugerida (no aplicada):** añadir al mock `obtenerMedicos: () => of([])` y proveer mocks de `StreamingHospitalService` y `RealtimeSyncService`, para que la prueba no abra conexiones reales.

### 3.3 Build de producción

Comando: `npx ng build --configuration production`.

Resultado: **compila correctamente**. Salida en `dist/frontend-clinica/browser`.

Advertencias (no bloquean el build):

- Funciones de color de Sass obsoletas (`darken()`) en `login/login.scss` (línea 454). Se recomienda `color.adjust()` o `color.scale()`.
- Importación `@import` de Sass obsoleta, con enlace a la guía de migración de Sass.

### 3.4 Brechas en el frontend

| Brecha | Impacto |
|---|---|
| Cada archivo tiene una sola prueba `should create` | Solo verifica que el componente se instancia |
| No hay pruebas de servicios HTTP | Rutas y parámetros no verificados |
| No hay pruebas del interceptor `auth.interceptor.ts` | Cabecera `Authorization` no verificada |
| No hay pruebas de guardias de ruta (no existen) | El dashboard es accesible sin login en el cliente (depende de la API) |
| No hay pruebas end-to-end | Flujos de login, triage y farmacia no verificados |

## 4. Pruebas manuales documentadas

La documentación de la evaluación 2 contiene una guía de pruebas con Postman para RabbitMQ (`Guia_de_Pruebas_y_Demostracion_RabbitMQ.md`). Esa carpeta (`G-main/Proyecto/Stack/Documentacion/`) está ignorada por git y no se incluye aquí. Las pruebas manuales no sustituyen a las automatizadas.

## 5. Cómo reproducir esta verificación

```bash
# Frontend
cd G-main/Proyecto/Stack/Frontend
npm ci
npx ng build --configuration production
npx ng test --watch=false

# Backend (requiere JDK 17)
cd G-main/Proyecto/Stack/BackEnd
./mvnw test
```

## 6. Criterio de aceptación sugerido

Antes de considerar cerrada una corrección de seguridad:

- Existe una prueba que falla con el código anterior y pasa con el corregido.
- `./mvnw test` pasa sin depender de servicios externos (RabbitMQ, Firebase, correo), mediante mocks o perfiles.
- `ng test` pasa completo, sin errores no controlados.
- `ng build --configuration production` compila sin errores.
