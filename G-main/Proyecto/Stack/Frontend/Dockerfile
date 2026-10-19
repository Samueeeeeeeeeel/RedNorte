# ── Stage 1: Build Angular SPA ───────────────────────
FROM node:20-alpine AS builder
WORKDIR /app

# Instalar dependencias
COPY package*.json ./
RUN npm ci

# Copiar código fuente y compilar para producción
COPY . .
RUN npm run build

# ── Stage 2: Serve with Nginx Alpine ──────────────────
FROM nginx:alpine
WORKDIR /usr/share/nginx/html

# Limpiar archivos por defecto
RUN rm -rf ./*

# Copiar build de Angular
COPY --from=builder /app/dist/frontend-clinica/browser ./

# Copiar configuración de Nginx
COPY nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 80

CMD ["nginx", "-g", "daemon off;"]
