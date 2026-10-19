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

## ☁️ 7. Servicios en la Nube (Cloud Computing)

El proyecto cuenta con una arquitectura híbrida y serverless completamente desplegada en la nube:

| Componente | Proveedor Cloud | Servicio / Recurso | Identificador / URL |
| :--- | :--- | :--- | :--- |
| **Frontend SPA** | **Firebase** | Firebase Hosting (CDN) | `https://rednorte-c4b1e.web.app` |
| **Autenticación (IDaaS)** | **Firebase** | Firebase Authentication (OIDC) | Tenant: `rednorte-c4b1e` |
| **API Gateway / Proxy** | **Firebase / GCP** | Hosting Rewrites (`/api/**`) | Proxy hacia Google Cloud Run |
| **Backend REST API** | **Google Cloud (GCP)** | Cloud Run (Contenedores Serverless) | Servicio: `rednorte-backend` (Región: `us-central1`) |
| **Base de Datos Cloud** | **Railway** | Railway Cloud Database | MySQL 8.0 Gestionada (`db_pacientes` / `roundhouse.proxy.rlwy.net`) |

---

## 🚀 8. Comandos de Despliegue y Gestión Cloud

### A. Firebase (Hosting y Autenticación)

Firebase aloja la Single Page Application (SPA) y actúa como API Gateway enrutando peticiones `/api/**` a Cloud Run.

#### 1. Despliegue rápido de Frontend a Firebase Hosting (desde la raíz del proyecto):
```bash
npm --prefix G-main/Proyecto/Stack/Frontend run build && firebase deploy --only hosting
```

#### 2. Despliegue paso a paso:
```bash
# 1. Compilar aplicación Angular para producción
cd /Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/Frontend
npm run build

# 2. Desplegar en Firebase Hosting
cd /Users/camnr/Documents/GitHub/RedNorte
firebase deploy --only hosting
```

#### 3. Comandos útiles de Firebase CLI:
```bash
# Iniciar sesión en Firebase CLI
firebase login

# Listar proyectos activos
firebase projects:list

# Verificar configuración del hosting / rewrites
cat firebase.json
```

---

### B. Google Cloud Platform (Cloud Run — Backend API)

El backend Spring Boot se ejecuta como un contenedor Docker en Google Cloud Run bajo demanda.

#### 1. Construcción y despliegue del contenedor con Google Cloud Build y Cloud Run:
```bash
cd /Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd

# Construir la imagen con Google Cloud Build
gcloud builds submit --tag gcr.io/rednorte-c4b1e/rednorte-backend

# Desplegar en Cloud Run con variables conectadas a Railway
gcloud run deploy rednorte-backend \
  --image gcr.io/rednorte-c4b1e/rednorte-backend \
  --platform managed \
  --region us-central1 \
  --allow-unauthenticated \
  --set-env-vars SPRING_DATASOURCE_URL="jdbc:mysql://roundhouse.proxy.rlwy.net:PORT/railway",SPRING_DATASOURCE_USERNAME="root",SPRING_DATASOURCE_PASSWORD="TU_PASSWORD"
```

#### 2. Comandos de monitoreo y logs de Cloud Run:
```bash
# Ver estado del servicio
gcloud run services describe rednorte-backend --region us-central1

# Ver logs en vivo del backend en Cloud Run
gcloud run services logs tail rednorte-backend --region us-central1
```

---

### C. Railway (Base de Datos MySQL en la Nube)

Railway gestiona la instancia de MySQL 8.0 en la nube con persistencia y backups automáticos.

#### 1. Variables inyectadas en el entorno:
* `SPRING_DATASOURCE_URL`: Cadena JDBC provista por Railway (ej. `jdbc:mysql://roundhouse.proxy.rlwy.net:<PORT>/railway` o `db_pacientes`).
* `SPRING_DATASOURCE_USERNAME`: Usuario de la base de datos (por defecto `root`).
* `SPRING_DATASOURCE_PASSWORD`: Contraseña autogenerada por Railway.

#### 2. Comandos con Railway CLI (Opcional):
```bash
# Instalar Railway CLI (si se desea administrar por terminal)
npm i -g @railway/cli

# Iniciar sesión y vincular el proyecto
railway login
railway link

# Ver logs del contenedor MySQL en Railway
railway logs

# Abrir consola interactiva MySQL en Railway
railway connect
```

---

## 🔄 9. Modo Híbrido (Desarrollo Local conectado a Base de Datos Cloud en Railway)

Si deseas ejecutar el Backend Spring Boot localmente pero conectado directamente a la base de datos de Railway (sin levantar Docker local):

```bash
cd /Users/camnr/Documents/GitHub/RedNorte/G-main/Proyecto/Stack/BackEnd

# Ejecutar con variables de entorno de Railway
SPRING_DATASOURCE_URL="jdbc:mysql://roundhouse.proxy.rlwy.net:PORT/railway" \
SPRING_DATASOURCE_USERNAME="root" \
SPRING_DATASOURCE_PASSWORD="TU_PASSWORD_RAILWAY" \
./mvnw spring-boot:run
```

