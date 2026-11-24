# Documentación técnica — RedNorte

Sistema hospitalario de gestión clínica: triage Manchester, fichas clínicas, farmacia, laboratorio, streaming operativo, auditoría y control de acceso basado en roles (RBAC).

Esta carpeta describe la arquitectura, el código fuente, las pruebas y la operación del proyecto a la fecha de **2026-11-13**. Complementa a los [manuales de usuario](../manuales-usuario/README.md) y al `README.md` de la raíz.

## Índice

| Documento | Contenido |
|---|---|
| [01 — Arquitectura](01-arquitectura.md) | Componentes, flujos de datos, autenticación y decisiones de diseño |
| [02 — Backend](02-backend.md) | Módulos Spring Boot, modelo de datos, API REST y reglas de negocio |
| [03 — Frontend](03-frontend.md) | SPA Angular: estructura, servicios, pantallas e interceptor |
| [04 — Mensajería y streaming](04-mensajeria-y-streaming.md) | Topología RabbitMQ (exchanges, colas, DLX), consumidores, RabbitMQ Streams y WebSocket |
| [05 — Seguridad y hallazgos](05-seguridad-y-hallazgos.md) | Modelo de autorización, hallazgos priorizados y acciones recomendadas |
| [06 — Despliegue y operación](06-despliegue-y-operacion.md) | Docker Compose, puertos, variables de entorno, comandos y respaldo |
| [07 — Pruebas y verificación](07-pruebas-y-verificacion.md) | Pruebas existentes, resultados de ejecución y brechas de cobertura |

## Stack en una tabla

| Capa | Tecnología |
|---|---|
| Backend | Java 17, Spring Boot 3.5.0, Spring Security, Spring Data JPA (Hibernate), JJWT 0.12.6, Spring AMQP, spring-rabbit-stream, Spring WebSocket, Firebase Admin SDK 9.2.0, OpenPDF 2.0.3, JavaMail |
| Frontend | Angular 21 (componentes standalone), TypeScript 5.9, SCSS, Firebase Auth, RxJS 7.8, Vitest 4 |
| Datos | MySQL 8.0 (`db_pacientes`), `ddl-auto=update` |
| Mensajería | RabbitMQ 3.13 (clúster de 2 nodos), RabbitMQ Streams |
| Infraestructura | Docker Compose, Nginx (SPA + proxy `/api/**`), Cloudflare Tunnel |

## Convenciones de este documento

- Las rutas de archivo son relativas a la raíz del repositorio (`RedNorte/`). El código Java está bajo `G-main/Proyecto/Stack/BackEnd/src/main/java/cl/duoc/rednorte/` y el Angular bajo `G-main/Proyecto/Stack/Frontend/src/app/`.
- Cada hallazgo indica **cómo se verificó**: *ejecución* (se corrió el comando y se observó el resultado) o *lectura de código* (se confirmó examinando el fuente, sin ejecutar el sistema).
- Los valores de secretos nunca se transcriben. Solo se indica el nombre de la variable de entorno.

## Estado de verificación (resumen)

| Comprobación | Resultado | Cómo se verificó |
|---|---|---|
| Build de producción del frontend (`ng build`) | Compila sin errores (solo advertencias de deprecación de Sass) | Ejecución |
| Pruebas unitarias del frontend (`ng test`) | **2 de 3 archivos pasan. 1 prueba falla** (`Dashboard > should create`) | Ejecución |
| Pruebas del backend (`mvnw test`) | **No ejecutadas**: Java no está instalado en el equipo de documentación | Intento de ejecución |
| Análisis de autenticación y autorización | **H1 Crítico**: login institucional sin verificación. **H2 Mitigado parcialmente**: endpoints de laboratorio y streaming asegurados con autenticación JWT y RBAC (`@PreAuthorize`); resta administración RabbitMQ. | Verificado en ejecución (`curl` devuelve 403 Forbidden sin token) |

Detalle completo en [05 — Seguridad y hallazgos](05-seguridad-y-hallazgos.md) y [07 — Pruebas y verificación](07-pruebas-y-verificacion.md).

## Mantenimiento

Al cambiar entidades, endpoints o topología de RabbitMQ, actualizar el documento correspondiente. La topología vive en `RabbitMQConfig.java` y `RabbitStreamConfig.java`; si esta documentación y el código difieren, el código manda.
