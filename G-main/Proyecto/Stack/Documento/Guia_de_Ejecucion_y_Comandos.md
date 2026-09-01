# 🚀 Guía de Ejecución e Inicio de RedNorte

Este documento describe paso a paso cómo iniciar y ejecutar el ecosistema completo de **RedNorte** (Base de Datos MySQL, Backend en Spring Boot y Frontend en Angular) desde la terminal de comandos.

---

## 📋 1. Prerrequisitos del Sistema

Asegúrate de tener instalados los siguientes componentes en tu máquina:
* **Java Development Kit (JDK):** Versión 21 o superior (`java -version`).
* **Node.js:** Versión 18.x o 20.x y **npm** (`node -v`, `npm -v`).
* **Docker:** Motor de contenedores activo para la base de datos MySQL 8.0 (`docker -v`).

---

## 🗄️ 2. Paso 1: Iniciar la Base de Datos (MySQL en Docker)

El sistema utiliza un contenedor MySQL 8.0 en el puerto estándar `3306`.

### Iniciar contenedor Docker:
```bash
docker run --name rednorte-mysql -e MYSQL_ROOT_PASSWORD=root -e MYSQL_DATABASE=rednorte_db -p 3306:3306 -d mysql:8.0
```

> **Nota:** Si el contenedor ya fue creado anteriormente, solo debes iniciarlo con:
```bash
docker start rednorte-mysql
```

### Verificar que MySQL esté corriendo:
```bash
docker ps
```

---

## ⚙️ 3. Paso 2: Iniciar el Backend (Spring Boot 3.5 API REST)

Abre una **nueva pestaña o ventana de la terminal** y sigue estos pasos:

### 1. Navegar al directorio del Backend:
```bash
cd /Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd
```

### 2. Iniciar el servidor Spring Boot:

* **En macOS / Linux:**
  ```bash
  ./mvnw spring-boot:run
  ```

* **En Windows (CMD / PowerShell):**
  ```cmd
  mvnw.cmd spring-boot:run
  ```

### 3. Salida esperada en terminal:
```text
Started RedNorteApplication in X.XXX seconds
Iniciando Datos — auth-service
  [USUARIO YA EXISTE / CREADO] admin@rednorte.cl
  [USUARIO YA EXISTE / CREADO] medico@rednorte.cl
  [USUARIO YA EXISTE / CREADO] admision@rednorte.cl
Tomcat started on port 8080 (http) with context path '/'
```
* 🌐 **URL del Backend:** `http://localhost:8080`

---

## 💻 4. Paso 3: Iniciar el Frontend (Angular 21 SPA)

Abre otra **nueva pestaña o ventana de la terminal** y sigue estos pasos:

### 1. Navegar al directorio del Frontend:
```bash
cd /Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend
```

### 2. Instalar dependencias (solo la primera vez o si se clona el proyecto):
```bash
npm install
```

### 3. Iniciar el servidor de desarrollo:
```bash
npm start
```
*(O de manera equivalente: `npx ng serve`)*

### 4. Salida esperada en terminal:
```text
✔ Browser application bundle generation complete.
Initial chunk files | Names   | Raw size
main.js             | main    | 398.87 kB
styles.css          | styles  | 0 bytes

Application bundle generation complete.
** Angular Live Development Server is listening on localhost:4200 **
```
* 🌐 **URL de la Aplicación:** [http://localhost:4200/](http://localhost:4200/)

---

## 🔑 5. Credenciales de Prueba por Rol

Una vez que la aplicación cargue en el navegador (`http://localhost:4200/`), puedes seleccionar el portal correspondiente e ingresar con:

| Rol | Portal en Home | Correo Electrónico | Contraseña |
| :--- | :--- | :--- | :--- |
| **🩺 Médico** | Portal Médico | `medico@rednorte.cl` | `Medico1234!` |
| **📋 Admisión** | Portal Admisión | `admision@rednorte.cl` | `Admision1234!` |
| **⚙️ Administrador** | Portal Administrador | `admin@rednorte.cl` | `Admin1234!` |
| **👤 Paciente** | Directorio / Registro | `paciente@rednorte.cl` | `Paciente1234!` |

---

## 🛠️ 6. Comandos Adicionales de Utilidad

### Compilar el Frontend para Producción:
```bash
cd /Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend
npm run build
```

### Compilar y empaquetar el Backend (.jar):
```bash
cd /Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd
./mvnw clean package -DskipTests
java -jar target/auth-service.jar
```
*(El archivo ejecutable quedará generado en `target/auth-service-0.0.1-SNAPSHOT.jar`)*

---

## 🚀 7. Despliegue y Actualización en Firebase Hosting

Cada vez que realices cambios en el Frontend y quieras publicar la última versión en internet:

### Opción Rápida (En un solo comando desde la raíz del proyecto):
```bash
npm --prefix G-main/Proyecto/Stack/Frontend run build && firebase deploy --only hosting
```

### O paso a paso:

1. **Compilar el Frontend para producción:**
   ```bash
   cd /Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend
   npm run build
   ```

2. **Publicar en Firebase Hosting:**
   ```bash
   cd /Users/camnr/Documents/GitHub/RedNorte
   firebase deploy --only hosting
   ```

