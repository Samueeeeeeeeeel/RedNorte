# RedNorte

Sistema de gestión clínica y autenticación para administración de pacientes, perfiles de acceso y datos clínicos sensibles.

## Descripción

RedNorte es una solución web compuesta por un backend en Spring Boot y un frontend en Angular, orientada a la administración de pacientes y su información clínica. El proyecto incluye autenticación con JWT, control de roles, sistema de login, registro de pacientes y gestión de datos clínicos.

## Stack tecnológico

- Backend: Java 17 + Spring Boot 3.5
- Frontend: Angular 21
- Base de datos: MySQL (entorno local) / H2 para pruebas
- Seguridad: Spring Security + JWT
- Build: Maven + npm

## Estructura del proyecto

```text
G-main/
├── README.md
├── G-main/
│   └── Proyecto/
│       └── Stack/
│           ├── BackEnd/
│           │   ├── src/
│           │   ├── pom.xml
│           │   ├── docker-compose.yml
│           │   └── mvnw
│           ├── Frontend/
│           │   ├── src/
│           │   ├── package.json
│           │   └── angular.json
│           ├── Contenedores_RedNorte/
│           └── Documento/
```

## Requisitos

- Java 17+
- Maven
- Node.js 18+
- npm
- MySQL (para entorno local)
- Laragon recomendado para Windows

## Configuración local

### Base de datos

Crear la base de datos:

```sql
CREATE DATABASE db_pacientes;
```

La aplicación usa la siguiente configuración por defecto:

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/db_pacientes
spring.datasource.username=root
spring.datasource.password=
```

## Arranque del backend

Desde la carpeta del backend:

```bash
cd "c:/Users/SamuelIgna/Documents/Devops/G-main/G-main/G-main/Proyecto/Stack/BackEnd"
./mvnw spring-boot:run
```

## Arranque del frontend

Desde la carpeta del frontend:

```bash
cd "c:/Users/SamuelIgna/Documents/Devops/G-main/G-main/G-main/Proyecto/Stack/Frontend"
npm install
npm start
```

## Credenciales por defecto

El sistema inicializa usuarios de prueba al arrancar:

- Administrador: `admin@rednorte.cl` / `Admin1234!`
- Médico: `medico@rednorte.cl` / `Medico1234!`

## Funcionalidades principales

- Login con JWT
- Registro de pacientes
- Gestión de datos clínicos
- Diferenciación de roles por permisos
- Panel administrativo y médico
- Autenticación segura con Spring Security

## Validaciones realizadas

Se verificó que:

- el backend pasa pruebas de contexto con Maven
- el frontend compila correctamente con Angular

## Nota

El proyecto incluye configuraciones de Docker y docker-compose como alternativa de entorno, pero el desarrollo local recomendado es con MySQL + Maven + Angular.

## Licencia

Este proyecto es de uso académico/desarrollo interno y está destinado a la presentación y validación del sistema.

