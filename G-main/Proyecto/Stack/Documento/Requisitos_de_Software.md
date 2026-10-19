# Especificación de Requisitos de Software — RedNorte

**Sistema:** RedNorte - Sistema de Gestión de Listas de Espera y Triage Hospitalario  
**Institución / Proyecto:** Red Hospitalaria RedNorte  
**Equipo de Desarrollo:** Joaquín Gaete, Matías Concha, Samuel Villanueva, Víctor Pinilla  
**Versión del Documento:** 2.0  
**Fecha de Actualización:** Agosto 2026  

---

## 1. Introducción y Alcance del Sistema

El sistema **RedNorte** es una plataforma web integral diseñada para digitalizar, optimizar y transparentar la gestión de pacientes y listas de espera hospitalarias. Su propósito principal es priorizar la atención clínica mediante un proceso de **Triage protocolizado**, registrar y mantener el historial clínico y administrativo de los pacientes (CRUD), y proporcionar visualización estadística en tiempo real de la demanda hospitalaria según especialidad, previsión y nivel de criticidad.

El sistema contempla **tres portales institucionales de acceso diferenciado**:
1. 🩺 **Portal Médico:** Atención en box, diagnóstico clínico, actualización de ficha y alta médica.
2. 📋 **Portal Admisión / Recepción:** Registro administrativo de pacientes, categorización de triage e ingreso a listas de espera.
3. ⚙️ **Portal Administrador:** Gestión central del sistema, cuentas de usuario, asignación de roles, auditoría y desactivación/reactivación lógica de pacientes.

---

## 2. Requisitos Funcionales (RF)

Los requisitos funcionales definen los servicios, procesos de negocio y comportamientos que el sistema debe ejecutar.

### 2.1 Módulo de Seguridad, Autenticación y Control de Acceso (RBAC)

| Código | Nombre del Requisito | Descripción Detallada | Roles Autorizados |
| :--- | :--- | :--- | :--- |
| **RF-01** | **Autenticación con JWT** | El sistema debe autenticar usuarios mediante correo electrónico institucional y contraseña encriptada con BCrypt, generando un token JWT firmado (HS256) con vigencia de 24 horas. | Todos |
| **RF-02** | **Cierre de Sesión Seguro** | El sistema debe permitir al usuario cerrar sesión, eliminando los tokens y estados almacenados en el cliente y redirigiendo al portal de inicio. | Todos |
| **RF-03** | **Control de Acceso Basado en Roles (RBAC)** | El sistema debe validar autorizaciones tanto en la navegación frontend como a nivel de endpoints backend utilizando anotaciones `@PreAuthorize` según roles (`ROLE_ADMIN`, `ROLE_MEDICO`, `ROLE_ADMISION`). | Sistema |
| **RF-04** | **Selección de Portal Institucional** | La pantalla de inicio (Home) debe presentar accesos visuales diferenciados para Médico, Admisión y Administrador con información contextual de sus permisos. | Público / Todos |

---

### 2.2 Módulo Mantenedor de Pacientes (CRUD Completo)

| Código | Nombre del Requisito | Descripción Detallada | Roles Autorizados |
| :--- | :--- | :--- | :--- |
| **RF-05** | **Registro de Filiación Administrativa (Create)** | Conforme a la Ley N° 19.628, Ley N° 20.584 y estándares MINSAL/DEIS, el personal de admisión/administración registra datos de contacto, previsión y sexo registral/biológico (RUT, nombre, email, previsión, sexo). Los antecedentes clínicos sensibles son delegados a la anamnesis médica en box. | Admin / Admisión |
| **RF-06** | **Validación de RUT Chileno** | El sistema debe formatear automáticamente el RUT con guión y verificar la validez matemática del dígito verificador mediante el algoritmo Módulo 11 en tiempo real. | Admin / Admisión |
| **RF-07** | **Directorio General y Búsqueda (Read)** | El sistema debe listar los pacientes registrados en una tabla moderna, permitiendo filtrado instantáneo por nombre o RUT y visualizando badges de previsión, sexo y estado. | Todos |
| **RF-08** | **Consulta Detallada de Ficha Clínica (Read)** | El sistema debe desplegar la ficha completa del paciente, incluyendo datos personales, sexo biológico, indicadores antropométricos (peso, altura, IMC) y antecedentes médicos relevantes. | Todos |
| **RF-09** | **Edición de Antecedentes Clínicos (Update)** | El médico debe poder actualizar peso, altura, grupo sanguíneo y gestionar dinámicamente listas de alergias y enfermedades crónicas de la ficha médica. | Médico |
| **RF-10** | **Edición de Datos Administrativos (Update)** | El personal administrativo y de admisión debe poder corregir el correo electrónico y la previsión de salud del paciente. | Admin / Admisión |
| **RF-11** | **Desactivación / Reactivación Lógica (Delete/Toggle)** | El administrador debe poder suspender o reactivar el estado de un paciente en el sistema (`activo = true/false`) sin eliminar físicamente sus registros clínicos históricos. | Administrador |

---

### 2.3 Módulo del Proceso de Negocio: Triage y Lista de Espera Hospitalaria

| Código | Nombre del Requisito | Descripción Detallada | Roles Autorizados |
| :--- | :--- | :--- | :--- |
| **RF-12** | **Categorización e Ingreso a Triage** | El sistema debe permitir derivar o ingresar pacientes activos a la lista de espera, seleccionando la especialidad médica, nivel de urgencia (`ALTA`, `MEDIA`, `BAJA`) y motivo de consulta. | Médico / Admisión / Admin |
| **RF-13** | **Priorización Automática de Espera** | El sistema debe ordenar automáticamente la lista de espera priorizando criticidad clínica (`ALTA` > `MEDIA` > `BAJA`) y antigüedad de ingreso (`fechaIngreso ASC`). | Sistema |
| **RF-14** | **Cálculo en Tiempo Real del Tiempo de Espera** | El sistema debe calcular y mostrar dinámicamente los minutos transcurridos de espera de cada paciente en sala. | Todos |
| **RF-15** | **Filtros y Búsqueda en Tablero de Triage** | El usuario debe poder filtrar la lista de espera por nivel de urgencia (Todas, Alta, Media, Baja) o buscar por nombre, RUT o especialidad requerida. | Todos |
| **RF-16** | **Inicio de Atención Médica en Box** | El médico debe poder tomar un paciente en estado `PENDIENTE` e iniciar su atención en box, cambiando el estado a `EN_ATENCION` y registrando el profesional y box asignado. | Médico |
| **RF-17** | **Finalización de Atención y Alta Médica** | El médico debe poder dar el alta al paciente, registrando el diagnóstico definitivo y tratamiento, marcando el proceso como `ATENDIDO` y registrando fecha de egreso. | Médico |

---

### 2.4 Módulo de Consultas, Reportes y Estadísticas por Pantalla

| Código | Nombre del Requisito | Descripción Detallada | Roles Autorizados |
| :--- | :--- | :--- | :--- |
| **RF-18** | **Métricas Operacionales en Pantalla (KPIs)** | El sistema debe calcular y presentar en tiempo real: total de pacientes en lista de espera, total en atención actual, total de altas médicas y tiempo promedio histórico de espera en minutos. | Todos |
| **RF-19** | **Distribución Gráfica por Nivel de Urgencia** | El sistema debe mostrar barras de distribución visual de pacientes clasificados según urgencia Alta (C1/C2), Media (C3) y Baja (C4/C5). | Todos |
| **RF-20** | **Distribución de Pacientes por Previsión** | El sistema debe calcular y desglosar la cantidad de pacientes atendidos según su cobertura de salud (FONASA, ISAPRE, PARTICULAR). | Todos |
| **RF-21** | **Distribución Demográfica por Sexo Biológico** | El sistema debe calcular y presentar el desglose demográfico de pacientes según sexo registral / biológico (Femenino, Masculino, Otro) para fines epidemiológicos. | Todos |
| **RF-22** | **Historial Consolidado de Atenciones** | El sistema debe desplegar una tabla histórica con el registro de todas las atenciones médicas realizadas, fecha, paciente, especialidad, urgencia y diagnósticos emitidos. | Todos |

---

## 3. Requisitos No Funcionales (RNF)

Los requisitos no funcionales definen los atributos de calidad, rendimiento, seguridad, arquitectura y usabilidad del sistema.

### 3.1 Seguridad y Privacidad (RNF-SEG)

| Código | Requisito No Funcional | Criterio de Aceptación / Estándar |
| :--- | :--- | :--- |
| **RNF-01** | **Cifrado de Contraseñas** | Todas las contraseñas de usuarios deben ser cifradas en la base de datos utilizando el algoritmo criptográfico **BCrypt** con factor de costo 10 antes de ser persistidas. |
| **RNF-02** | **Protección de Datos Clínicos Sensibles** | Los antecedentes médicos sensibles (alergias y enfermedades crónicas) deben ser persistidos en formato JSON estructurado mediante Hibernate `@JdbcTypeCode(SqlTypes.JSON)`. |
| **RNF-03** | **Seguridad Stateless con Tokens JWT** | El backend no debe almacenar sesiones en memoria del servidor (Stateless); cada solicitud HTTP protegida debe validarse mediante token `Bearer JWT` con firma criptográfica HMAC-SHA256. |
| **RNF-04** | **Protección contra Inyecciones SQL** | Toda consulta a base de datos debe implementarse a través de Spring Data JPA con consultas parametrizadas o métodos derivados de repositorio. |
| **RNF-14** | **Privacidad y Redacción de Datos Clínicos por Rol** | Conforme a la Ley N° 20.584 y secreto médico, los antecedentes de salud, diagnósticos, indicadores físicos y el sexo biológico solo deben ser visibles para el rol Médico (`ROLE_MEDICO`), siendo redactados o protegidos para roles administrativos y de admisión. |
| **RNF-15** | **Principio de Minimización y Resguardo de Identidad** | Conforme a la Ley N° 19.628 (Art. 2 y 10), Ley N° 20.584 (Art. 5 y 12), Ley N° 21.120 (Identidad de Género) y Circular N° 21 MINSAL, el personal de admisión recolecta el Sexo Registral (Cédula) con fines de cobertura previsional, manteniéndolo oculto de pantallas públicas y de sala de espera para resguardar la intimidad y no discriminación del paciente. |

---

### 3.2 Rendimiento y Eficiencia (RNF-REND)

| Código | Requisito No Funcional | Criterio de Aceptación / Estándar |
| :--- | :--- | :--- |
| **RNF-05** | **Tiempo de Respuesta de la API** | Las consultas de directorios, lista de triage y reportes no deben superar los **500 ms** bajo condiciones normales de red local. |
| **RNF-06** | **Cálculo Optimizado de Métricas** | El cálculo de estadísticas y tiempos promedio de espera debe ejecutarse a nivel de consultas agregadas en base de datos para no sobrecargar el navegador. |
| **RNF-07** | **Optimización de Carga del Frontend** | El bundle compilado del frontend no debe superar los 400 kB transferidos, permitiendo un renderizado inicial inferior a 1.5 segundos. |

---

### 3.3 Usabilidad y Experiencia de Usuario (RNF-USA)

| Código | Requisito No Funcional | Criterio de Aceptación / Estándar |
| :--- | :--- | :--- |
| **RNF-08** | **Diseño de Alto Contraste para Triage** | Las prioridades de urgencia clínica deben ser fácilmente identificables mediante código de colores estándar hospitalario: Rojo (Alta), Amarillo (Media) y Verde (Baja). |
| **RNF-09** | **Diseño 100% Adaptativo y Mobile-First** | La interfaz debe adaptarse fluidamente a pantallas de escritorio, tablets y smartphones mediante CSS Grid, Flexbox, menú hamburguesa táctil y Drawer lateral con overlay en resoluciones inferiores a 900px. |
| **RNF-10** | **Feedback Visual Inmediato** | Toda acción de guardado, actualización o error debe notificar al usuario mediante banners informativos (Toast alerts) con tiempo de autocierre. |

---

### 3.4 Arquitectura, Modularidad y Mantenibilidad (RNF-ARQ)

| Código | Requisito No Funcional | Criterio de Aceptación / Estándar |
| :--- | :--- | :--- |
| **RNF-11** | **Arquitectura Desacoplada en Capas** | Separación estricta entre Frontend (Single Page Application en Angular 21) y Backend (API RESTful en Spring Boot 3.5 con arquitectura Controller-Service-Repository). |
| **RNF-12** | **Modularidad por Features en Frontend** | El código del cliente debe organizarse en módulos autónomos (`pacientes`, `triage`, `reportes`, `core/services`) utilizando componentes Standalone. |
| **RNF-13** | **Portabilidad y Contenerización** | La base de datos debe ser ejecutable mediante contenedores Docker (MySQL 8.0), permitiendo despliegue rápido y consistente en cualquier entorno. |

---

## 4. Matriz de Trazabilidad de Requisitos

| Requisito | Componente Frontend | Controlador / Servicio Backend | Entidad BD |
| :--- | :--- | :--- | :--- |
| **RF-01 a RF-04** | `HomeComponent`, `LoginComponent`, `AuthInterceptor` | `AuthController`, `JwtService`, `SecurityConfig` | `Usuario`, `Rol` |
| **RF-05 a RF-11** | `PacienteListaComponent`, `PacienteDetalleComponent`, `PacienteRegistroComponent` | `PacienteController`, `PacienteService` | `Paciente` |
| **RF-12 a RF-17** | `TriageTableroComponent` | `TriageController`, `TriageService` | `ListaEspera`, `Paciente` |
| **RF-18 a RF-21** | `ReportesClinicosComponent` | `TriageController.obtenerReportes()` | `ListaEspera`, `Paciente` |
