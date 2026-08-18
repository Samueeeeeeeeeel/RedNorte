# 📋 Plan de Implementación Integral — Plataforma "RedNorte"

## 1. Identificación del Proyecto
* **Nombre del Sistema:** RedNorte - Sistema de Gestión de Listas de Espera Hospitalaria
* **Área de Aplicación:** Sector Salud / Gestión Clínica y Hospitalaria
* **Equipo de Trabajo:** Joaquín Gaete, Matías Concha, Samuel Villanueva, Víctor Pinilla.
* **Stack Tecnológico:**
  * **Backend:** Java 21 + Spring Boot 3.5 (Spring Security, Spring Data JPA, JJWT 0.12.6)
  * **Frontend:** Angular 21 (Componentes Standalone, RxJS, SCSS)
  * **Base de Datos:** MySQL 8.0 / PostgreSQL (Dockerizado)
  * **Arquitectura:** Arquitectura en Capas desacoplada con API RESTful y JWT

---

## 2. Matriz de Requisitos de Software (20 Requisitos Formales)

### 2.1 Requisitos Funcionales (RF)

| ID | Nombre | Descripción | Rol Autorizado |
| :--- | :--- | :--- | :--- |
| **RF-01** | **Autenticación con JWT** | El sistema debe validar credenciales (email y contraseña) y emitir un token JWT firmado de 24 horas. | Todos |
| **RF-02** | **Cierre de Sesión** | El sistema debe invalidar la sesión del cliente, eliminar el token del almacenamiento local y redirigir a la vista de login. | Todos |
| **RF-03** | **Control de Acceso por Roles (RBAC)** | El sistema debe restringir rutas en frontend y endpoints en backend mediante anotaciones `@PreAuthorize` según roles (`ROLE_ADMIN`, `ROLE_MEDICO`). | Sistema |
| **RF-04** | **Registro de Pacientes (CRUD - Create)** | El administrador debe poder crear nuevos pacientes con RUT, nombre, email, previsión y ficha clínica inicial. | Administrador |
| **RF-05** | **Directorio y Búsqueda (CRUD - Read)** | El personal debe poder listar y consultar pacientes registrados, con filtrado en tiempo real por RUT o Nombre. | Admin / Médico |
| **RF-06** | **Consulta Detallada de Ficha (CRUD - Read)** | Visualización de indicadores físicos (peso, altura, IMC, grupo sanguíneo), alergias y enfermedades crónicas. | Admin / Médico |
| **RF-07** | **Edición de Datos Administrativos (CRUD - Update)** | El administrador debe poder actualizar email y previsión médica (FONASA, ISAPRE, PARTICULAR). | Administrador |
| **RF-08** | **Edición de Datos Clínicos (CRUD - Update)** | El médico debe poder actualizar peso, altura, lista dinámica de alergias y enfermedades crónicas. | Médico |
| **RF-09** | **Desactivación/Reactivación Lógica (CRUD - Delete)** | El administrador debe poder bloquear o reactivar un paciente en el sistema sin eliminar su historial clínico. | Administrador |
| **RF-10** | **Proceso: Ingreso y Triage a Lista de Espera** | El médico debe poder ingresar a un paciente a la lista de espera asignando especialidad y nivel de urgencia (ALTA, MEDIA, BAJA / C1-C4). | Médico |
| **RF-11** | **Proceso: Priorización Automática de Espera** | El sistema debe ordenar la lista de espera priorizando pacientes según severidad clínica, tiempo de espera acumulado y condición de riesgo. | Sistema |
| **RF-12** | **Proceso: Iniciar Atención Clínica** | El médico debe poder tomar a un paciente en espera, pasando su estado a `EN_ATENCION` para registrar diagnóstico y tratamiento. | Médico |
| **RF-13** | **Proceso: Alta y Cierre de Atención** | El médico debe poder finalizar la atención, registrando observaciones médicas y pasando el estado a `ATENDIDO`. | Médico |
| **RF-14** | **Consulta y Filtros en Pantalla de Lista de Espera** | Visualización interactiva tipo tablero/catálogo con tarjetas de alto contraste, filtrables por especialidad y urgencia. | Admin / Médico |
| **RF-15** | **Reporte Estadístico por Pantalla** | Módulo de reportes que calcula tiempos promedio de espera, desglose de pacientes por previsión y nivel de criticidad. | Admin / Médico |
| **RF-16** | **Validación de RUT y Formato Chileno** | El sistema debe formatear y verificar el algoritmo módulo 11 del RUT chileno en cliente y servidor. | Sistema |

### 2.2 Requisitos No Funcionales (RNF)

| ID | Nombre | Descripción |
| :--- | :--- | :--- |
| **RNF-01** | **Seguridad y Criptografía** | Contraseñas protegidas con algoritmo BCrypt (costo 10) y comunicaciones autenticadas vía Bearer Tokens en headers HTTP. |
| **RNF-02** | **Rendimiento y Tiempo de Respuesta** | Consultas a listas de espera y directorios con tiempos de respuesta menores a 1.2 segundos para hasta 1,000 registros simultáneos. |
| **RNF-03** | **Usabilidad y Triage Visual** | Interfaz basada en colores de alerta clínica (Rojo: Alta, Amarillo: Media, Verde: Baja) con soporte responsivo para tablets y desktop. |
| **RNF-04** | **Arquitectura Escalable y Persistencia** | Backend modular desacoplado en capas (Controller, Service, Repository, DTO, Entity) con soporte para MySQL / PostgreSQL en contenedores Docker. |

---

## 3. Arquitectura y Componentes del Sistema

```
┌─────────────────────────────────────────────────────────────┐
│                    FRONTEND (Angular 21)                    │
│  ┌──────────────┐ ┌───────────────┐ ┌────────────────────┐  │
│  │    Login     │ │   Dashboard   │ │   Lista de Espera  │  │
│  │  (Auth JWT)  │ │ (Directorio)  │ │ (Triage & Atención)│  │
│  └──────────────┘ └───────────────┘ └────────────────────┘  │
│  ┌───────────────────────────┐ ┌─────────────────────────┐  │
│  │   Reportes & Estadísticas │ │   Auth HTTP Interceptor │  │
│  └───────────────────────────┘ └─────────────────────────┘  │
└──────────────────────────────┬──────────────────────────────┘
                               │ HTTP REST (JSON / Bearer Token)
┌──────────────────────────────▼──────────────────────────────┐
│                  BACKEND (Spring Boot 3.5)                  │
│  ┌───────────────────────┐ ┌─────────────────────────────┐  │
│  │ Security & JWT Filter │ │ Controllers (Auth, Paciente)│  │
│  └───────────────────────┘ └─────────────────────────────┘  │
│  ┌───────────────────────────────────────────────────────┐  │
│  │ Controller: ListaEsperaController (Proceso & Triage)   │  │
│  │ Controller: ReporteController (Consultas Agregadas)   │  │
│  └───────────────────────────────────────────────────────┘  │
│  ┌───────────────────────────────────────────────────────┐  │
│  │ Services & Repositories (JPA Hibernate)               │  │
│  └───────────────────────────────────────────────────────┘  │
└──────────────────────────────┬──────────────────────────────┘
                               │ JDBC (Port 3306)
┌──────────────────────────────▼──────────────────────────────┐
│            BASE DE DATOS RELACIONAL (MySQL 8.0)             │
│  • usuarios     • roles          • usuarios_roles           │
│  • pacientes    • datos_clinicos • listas_espera            │
└─────────────────────────────────────────────────────────────┘
```

---

## 4. Estructura del Menú Principal y Navegación

1. **Directorio Médico (CRUD Pacientes):**
   * Listado general de pacientes activos e inactivos.
   * Filtro rápido por RUT o Nombre.
   * Botón Ver Ficha Clínica (Modo visualización y edición según rol).
   * Botón de Bloqueo/Desbloqueo lógico (exclusivo Administrador).
2. **Triage y Lista de Espera (Proceso de Negocio):**
   * Grilla visual de tarjetas de pacientes en espera ordenados por urgencia.
   * Formulario "Ingresar Paciente a Espera" (Especialidad, Urgencia, Motivo).
   * Acciones del Proceso: "Tomar Atención" ➔ "Registrar Diagnóstico" ➔ "Dar de Alta".
3. **Reportes y Estadísticas (Reporte por Pantalla):**
   * Tarjetas KPI: Pacientes en espera, Pacientes atendidos, Tiempo promedio.
   * Gráficos interactivos de distribución por nivel de urgencia y por previsión médica.
   * Tabla resumen consolidada con filtros avanzados.
4. **Nuevo Paciente (Solo Administrador):**
   * Formulario de alta con validación de RUT chileno y ficha clínica inicial.

---

## 5. Plan de Ejecución Faseada

### Fase 1: Finalización del Mantenedor CRUD Pacientes
* **Backend:** Verificar endpoints de activación/desactivación en `PacienteController`.
* **Frontend:** Integrar llamada HTTP a `/api/pacientes/rut/{rut}/desactivar` y `/activar` con confirmación visual.

### Fase 2: Implementación del Proceso de Triage y Lista de Espera
* **Backend:**
  * Crear entidad `ListaEspera` (`id`, `paciente`, `especialidad`, `urgencia`, `estado`, `fechaIngreso`, `fechaAtencion`, `diagnostico`, `observaciones`).
  * Crear `ListaEsperaRepository`, `ListaEsperaService` y `ListaEsperaController` con endpoints:
    * `POST /api/triage/ingreso` (Ingresar a espera)
    * `GET /api/triage/pendientes` (Listar ordenados por criticidad)
    * `PUT /api/triage/{id}/atender` (Cambiar a EN_ATENCION)
    * `PUT /api/triage/{id}/alta` (Finalizar y dar de alta)
* **Frontend:**
  * Crear vista de Tablero de Triage con tarjetas de urgencia (Rojo, Amarillo, Verde).
  * Modal de ingreso a lista de espera y modal de atención médica / alta.

### Fase 3: Módulo de Reportes y Consultas Consolidadas por Pantalla
* **Backend:**
  * Endpoint `GET /api/reportes/resumen` con estadísticas agregadas (conteo por urgencia, previsión, estados).
* **Frontend:**
  * Vista interactiva con KPIs en tiempo real, barras de progreso y filtros combinados.

### Fase 4: Pruebas y Validación Integral
* Ejecución de pruebas unitarias y de integración en Spring Boot (`./mvnw test`).
* Verificación de build y compilación en Angular (`npm run build`).
* Comprobación end-to-end de los 20 requisitos de software.
