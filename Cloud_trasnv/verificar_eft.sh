#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://127.0.0.1:8080}"
FRONT_URL="${FRONT_URL:-http://127.0.0.1:8081}"
ADMIN_EMAIL="${ADMIN_EMAIL:-admin@rednorte.cl}"
ADMIN_PASS="${ADMIN_PASS:-Admin1234!}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

PASS_COUNT=0
FAIL_COUNT=0

log_ok() {
  echo "[PASS] $1"
  PASS_COUNT=$((PASS_COUNT + 1))
}

log_fail() {
  echo "[FAIL] $1"
  FAIL_COUNT=$((FAIL_COUNT + 1))
}

assert_status() {
  local desc="$1"
  local actual="$2"
  local expected_regex="$3"
  if [[ "$actual" =~ ^($expected_regex)$ ]]; then
    log_ok "$desc (HTTP $actual)"
  else
    log_fail "$desc (esperado $expected_regex, recibido HTTP $actual)"
  fi
}

echo "========================================================================"
echo " EFT DSY1107 — Verificación Integral en Vivo (Proyecto RedNorte)"
echo " Fecha: $(date '+%Y-%m-%d %H:%M:%S')"
echo "========================================================================"

# 1. Verificar Frontend Ingress Nginx
FRONT_CODE=$(curl -s -o /dev/null -w "%{http_code}" "$FRONT_URL/")
assert_status "Frontend SPA disponible en $FRONT_URL" "$FRONT_CODE" "200"

# 2. Verificar protección JWT (sin token debe rechazar 401/403)
UNAUTH_CODE=$(curl -s -o /dev/null -w "%{http_code}" "$BASE_URL/api/pacientes")
assert_status "Endpoint protegido /api/pacientes rechaza petición sin JWT" "$UNAUTH_CODE" "401|403"

# 3. Autenticación y obtención de JWT
LOGIN_RESP=$(curl -s -w "\n%{http_code}" -X POST "$BASE_URL/api/auth/login" \
  -H "Content-Type: application/json" \
  -d "{\"email\":\"$ADMIN_EMAIL\",\"contrasena\":\"$ADMIN_PASS\"}")
LOGIN_CODE=$(echo "$LOGIN_RESP" | tail -n1)
LOGIN_BODY=$(echo "$LOGIN_RESP" | sed '$d')
assert_status "Login administrador obtiene JWT" "$LOGIN_CODE" "200"

JWT_TOKEN=$(python3 -c "import sys, json; data=json.loads(sys.argv[1]); print(data.get('token', ''))" "$LOGIN_BODY")
if [[ -n "$JWT_TOKEN" ]]; then
  log_ok "JWT institucional extraído correctamente (${#JWT_TOKEN} chars)"
else
  log_fail "No se pudo extraer JWT de /api/auth/login"
  exit 1
fi

# 4. Verificar BD Cloud CRUD (MySQL + JPA)
PAC_CODE=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $JWT_TOKEN" "$BASE_URL/api/pacientes")
assert_status "Lectura CRUD MySQL /api/pacientes con JWT válido" "$PAC_CODE" "200"

# 5. Verificar Clúster RabbitMQ HA (2 nodos) + plugin rabbitmq_stream
CLUSTER_OUT=$(docker exec rednorte-rabbitmq-node1 rabbitmqctl cluster_status --formatter json 2>/dev/null || true)
if echo "$CLUSTER_OUT" | python3 -c "
import sys, json
d = json.load(sys.stdin)
nodes = set(d.get('running_nodes', []))
listeners = d.get('listeners', {})
has_stream = any(l.get('protocol') == 'stream' and l.get('port') == 5552 for nl in listeners.values() for l in nl)
assert 'rabbit@rabbitmq1' in nodes and 'rabbit@rabbitmq2' in nodes, f'running_nodes={nodes}'
assert has_stream, 'stream port 5552 missing'
print('Cluster OK:', sorted(nodes))
"; then
  log_ok "Clúster RabbitMQ HA de 2 nodos + protocolo Stream (5552) activos"
else
  log_fail "Fallo verificando clúster RabbitMQ HA o puerto 5552"
fi

# 6. Verificar Consumidor DLQ activo
QUEUES_OUT=$(docker exec rednorte-rabbitmq-node1 rabbitmqctl list_queues name type messages consumers 2>/dev/null || true)
if echo "$QUEUES_OUT" | grep -qE "queue\.notificaciones\.email\.dlq\s+classic\s+[0-9]+\s+[1-9][0-9]*"; then
  log_ok "Consumidor DLQ activo en queue.notificaciones.email.dlq"
else
  log_fail "queue.notificaciones.email.dlq no tiene consumidor activo"
fi

DLQ_LOGS_CODE=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $JWT_TOKEN" "$BASE_URL/api/admin/queues/dlq/logs")
assert_status "Consulta auditoría DLQ (/api/admin/queues/dlq/logs)" "$DLQ_LOGS_CODE" "200"

# 7. Ciclo completo Microservicio Admin RabbitMQ (Exchange + Queue + Binding + Delete)
TMP_EX="ex.eft.verify"
TMP_Q="q.eft.verify"
TMP_RK="eft.verify.*"

EX_CREATE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$BASE_URL/api/admin/exchanges" \
  -H "Authorization: Bearer $JWT_TOKEN" -H "Content-Type: application/json" \
  -d "{\"name\":\"$TMP_EX\",\"type\":\"topic\",\"durable\":true}")
assert_status "Admin RabbitMQ: POST /api/admin/exchanges" "$EX_CREATE" "201"

Q_CREATE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$BASE_URL/api/admin/queues" \
  -H "Authorization: Bearer $JWT_TOKEN" -H "Content-Type: application/json" \
  -d "{\"name\":\"$TMP_Q\",\"durable\":true,\"ttl\":60000,\"deadLetterExchange\":\"rednorte.dlx.exchange\",\"deadLetterRoutingKey\":\"dlq.email\"}")
assert_status "Admin RabbitMQ: POST /api/admin/queues" "$Q_CREATE" "201"

Q_BAD=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$BASE_URL/api/admin/queues" \
  -H "Authorization: Bearer $JWT_TOKEN" -H "Content-Type: application/json" \
  -d '{"name":"bad name!","ttl":-10}')
assert_status "Admin RabbitMQ: Validación DTO rechaza parámetros inválidos" "$Q_BAD" "400"

B_CREATE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$BASE_URL/api/admin/bindings" \
  -H "Authorization: Bearer $JWT_TOKEN" -H "Content-Type: application/json" \
  -d "{\"queueName\":\"$TMP_Q\",\"exchangeName\":\"$TMP_EX\",\"routingKey\":\"$TMP_RK\"}")
assert_status "Admin RabbitMQ: POST /api/admin/bindings" "$B_CREATE" "201"

Q_GET=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $JWT_TOKEN" "$BASE_URL/api/admin/queues/$TMP_Q")
assert_status "Admin RabbitMQ: GET /api/admin/queues/$TMP_Q" "$Q_GET" "200"

B_DEL=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE_URL/api/admin/bindings" \
  -H "Authorization: Bearer $JWT_TOKEN" -H "Content-Type: application/json" \
  -d "{\"queueName\":\"$TMP_Q\",\"exchangeName\":\"$TMP_EX\",\"routingKey\":\"$TMP_RK\"}")
assert_status "Admin RabbitMQ: DELETE /api/admin/bindings" "$B_DEL" "200"

Q_DEL=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE_URL/api/admin/queues/$TMP_Q" \
  -H "Authorization: Bearer $JWT_TOKEN")
assert_status "Admin RabbitMQ: DELETE /api/admin/queues/$TMP_Q" "$Q_DEL" "200"

EX_DEL=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE_URL/api/admin/exchanges/$TMP_EX" \
  -H "Authorization: Bearer $JWT_TOKEN")
assert_status "Admin RabbitMQ: DELETE /api/admin/exchanges/$TMP_EX" "$EX_DEL" "200"

# 8. Ciclo completo Microservicio Admin Streams (List + Create + Get + Put Config + Delete)
TMP_STREAM="eft.test.stream"

S_LIST=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $JWT_TOKEN" "$BASE_URL/api/admin/streams")
assert_status "Admin Streams: GET /api/admin/streams" "$S_LIST" "200"

S_CREATE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$BASE_URL/api/admin/streams" \
  -H "Authorization: Bearer $JWT_TOKEN" -H "Content-Type: application/json" \
  -d "{\"name\":\"$TMP_STREAM\",\"maxLengthBytes\":104857600,\"maxAgeSeconds\":604800}")
assert_status "Admin Streams: POST /api/admin/streams" "$S_CREATE" "201"

S_GET=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $JWT_TOKEN" "$BASE_URL/api/admin/streams/$TMP_STREAM")
assert_status "Admin Streams: GET /api/admin/streams/$TMP_STREAM" "$S_GET" "200"

S_PUT=$(curl -s -o /dev/null -w "%{http_code}" -X PUT "$BASE_URL/api/admin/streams/$TMP_STREAM/config" \
  -H "Authorization: Bearer $JWT_TOKEN" -H "Content-Type: application/json" \
  -d '{"maxLengthBytes":209715200,"maxAgeSeconds":86400}')
assert_status "Admin Streams: PUT /api/admin/streams/$TMP_STREAM/config" "$S_PUT" "200"

S_DEL=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE_URL/api/admin/streams/$TMP_STREAM" \
  -H "Authorization: Bearer $JWT_TOKEN")
assert_status "Admin Streams: DELETE /api/admin/streams/$TMP_STREAM" "$S_DEL" "200"

# 9. Verificar Endpoints de Streaming Operativo + Replay
SNAP_CODE=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $JWT_TOKEN" "$BASE_URL/api/streaming/saturacion/snapshot")
assert_status "Streaming Snapshot (/api/streaming/saturacion/snapshot)" "$SNAP_CODE" "200"

HIST_CODE=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $JWT_TOKEN" "$BASE_URL/api/laboratorio/historial")
assert_status "Streaming Historial (/api/laboratorio/historial)" "$HIST_CODE" "200"

# 10. Validar docker-compose autocontenido de Clúster RabbitMQ Streams
if docker compose -f "$SCRIPT_DIR/infra/docker-compose.rabbitmq-streams-cluster.yml" config -q; then
  log_ok "Docker Compose RabbitMQ Streams Cluster validado sin errores"
else
  log_fail "Docker Compose RabbitMQ Streams Cluster inválido"
fi

echo "========================================================================"
echo " RESUMEN: $PASS_COUNT PASSED | $FAIL_COUNT FAILED"
echo "========================================================================"

if [[ "$FAIL_COUNT" -gt 0 ]]; then
  exit 1
fi
