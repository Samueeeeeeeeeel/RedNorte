# 06 — Laboratorio

Este manual explica cómo registrar y enviar resultados de exámenes. Antes de leer, revisa la [guía de acceso](00-acceso-y-navegacion.md).

## 1. Qué puedes hacer

- Ver las órdenes de examen que enfermería solicitó.
- Registrar y validar el resultado de cada examen.
- Enviar el resultado al sistema de urgencias en tiempo real.
- Revisar el historial de resultados emitidos.
- Ver el monitor de saturación.

## 2. Antes de empezar

Solo aparecen en tu lista los pacientes con una **orden de muestra** que enfermería haya solicitado. Si no ves al paciente, confirma con enfermería que la orden esté creada.

## 3. Emitir un resultado

1. Abre el módulo **Laboratorio LIS**.
2. En **Paciente con orden de muestra desde evaluación de enfermería**, elige al paciente. Verás la **orden de enfermería recibida**.
3. Elige el **examen bioquímico o hematológico** en el catálogo (tarjetas de examen).
4. Escribe el **valor analítico medido** en la unidad que indica la pantalla. Revisa que coincida con la muestra.
5. Presiona el botón de transmisión:
   - **📡 Validar Resultado Normal y Transmitir al Stream**, si el valor es normal.
   - **🚨 Validar Valor de Pánico y Transmitir al Stream (Escalar a C1)**, si el valor es de pánico.

Cuando transmites, el resultado queda registrado en el historial y llega a las pantallas de urgencias de inmediato.

> Los botones **🧪 Simular Resultado Normal** y **🚨 Simular Valor de Pánico** completan un valor de ejemplo. Son para pruebas y capacitación. En la operación real escribe el valor medido.

## 4. Valores de pánico

Si el valor es de **pánico** (pone en riesgo la vida), el botón cambia a rojo y, al transmitir, el sistema:

- Reclasifica automáticamente al paciente a **C1**.
- Muestra una alerta en las pantallas de urgencias.
- Activa un aviso sonoro en sala de urgencias.

Avisa de viva voz a enfermería y al médico de turno, sin esperar a que el sistema muestre la alerta.

## 5. Historial y reprocesamiento

- El panel **Log inmutable del stream** guarda todos los resultados emitidos. Los registros no se borran al leerse.
- **⏪ Ejecutar Replay** vuelve a leer el historial desde el inicio. No lo uses por tu cuenta: pide primero al equipo de informática que lo confirme.

## 6. Buenas prácticas

- Valida cada resultado antes de transmitirlo.
- Si la orden no corresponde al paciente, no transmitas. Avisa a enfermería.
- Ante un valor de pánico, avisa de viva voz además del sistema.
