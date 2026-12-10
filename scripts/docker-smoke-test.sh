#!/usr/bin/env bash
set -Eeuo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
temp_dir="$(mktemp -d)"
project="finpilot-smoke-$(python3 -c 'import secrets; print(secrets.token_hex(4))')"
compose_file="$repo_root/docker-compose.yml"
env_file="$temp_dir/smoke.env"

mapfile -t ports < <(python3 - <<'PY'
import socket

for _ in range(7):
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        print(sock.getsockname()[1])
PY
)

if [[ "${#ports[@]}" -ne 7 ]]; then
    echo "Could not allocate temporary ports." >&2
    exit 1
fi

export FINPILOT_SMOKE_IDENTITY_PORT="${ports[0]}"
export FINPILOT_SMOKE_WALLET_PORT="${ports[1]}"
export FINPILOT_SMOKE_AI_PORT="${ports[2]}"
export FINPILOT_SMOKE_FRONTEND_PORT="${ports[3]}"
export FINPILOT_SMOKE_BASE_URL="http://127.0.0.1:${ports[3]}"

umask 077
python3 - "$env_file" "${ports[@]}" <<'PY'
import secrets
import sys
from pathlib import Path

path = Path(sys.argv[1])
postgres_port, redis_port, kafka_port, identity_port, wallet_port, ai_port, frontend_port = sys.argv[2:]
values = {
    "POSTGRES_DB": "finpilot_wallet",
    "POSTGRES_USER": "finpilot",
    "POSTGRES_PASSWORD": secrets.token_urlsafe(32),
    "POSTGRES_PORT": postgres_port,
    "REDIS_PASSWORD": secrets.token_urlsafe(32),
    "REDIS_PORT": redis_port,
    "KAFKA_PORT": kafka_port,
    "IDENTITY_SERVICE_PORT": identity_port,
    "WALLET_SERVICE_PORT": wallet_port,
    "AI_SERVICE_PORT": ai_port,
    "FRONTEND_PORT": frontend_port,
    "JWT_SECRET": secrets.token_urlsafe(48),
    "AI_PROVIDER": "disabled",
    "RAG_INGEST_ON_STARTUP": "false",
}
path.write_text("".join(f"{key}={value}\n" for key, value in values.items()))
PY

compose() {
    docker compose --file "$compose_file" --env-file "$env_file" \
        --project-name "$project" --profile app "$@"
}

cleanup() {
    result=$?
    trap - EXIT
    if [[ "$result" -ne 0 ]]; then
        compose ps --all || true
        compose logs --no-color --tail=100 || true
    fi
    compose down --volumes --remove-orphans >/dev/null 2>&1 || true
    rm -rf "$temp_dir"
    exit "$result"
}
trap cleanup EXIT

compose up --build --detach --wait --wait-timeout "${SMOKE_WAIT_TIMEOUT:-300}"

python3 - <<'PY'
import json
import secrets
import urllib.request

base = __import__("os").environ["FINPILOT_SMOKE_BASE_URL"]

def post(path, body, headers=None):
    request = urllib.request.Request(
        base + path,
        data=json.dumps(body).encode(),
        headers={"Content-Type": "application/json", **(headers or {})},
        method="POST",
    )
    with urllib.request.urlopen(request, timeout=20) as response:
        return response.status, json.loads(response.read())

email = f"smoke-{secrets.token_hex(6)}@example.test"
password = secrets.token_urlsafe(18) + "Aa1!"
status, _ = post("/api/auth/register", {"email": email, "fullName": "Docker Smoke", "password": password})
assert status == 201, f"registration returned HTTP {status}"
status, login = post("/api/auth/login", {"email": email, "password": password})
assert status == 200, f"login returned HTTP {status}"
token = login.get("accessToken") or login.get("token")
assert token, "login response did not contain an access token"

auth = {"Authorization": f"Bearer {token}"}
status, wallet = post("/api/wallet", {"currency": "USD"}, auth)
assert status == 201 and wallet.get("currency") == "USD", "wallet creation failed"
request = urllib.request.Request(base + "/api/wallet", headers=auth)
with urllib.request.urlopen(request, timeout=20) as response:
    current_wallet = json.loads(response.read())
assert current_wallet.get("id") == wallet.get("id"), "wallet read did not return the created wallet"

for name, port in (
    ("identity", __import__("os").environ["FINPILOT_SMOKE_IDENTITY_PORT"]),
    ("wallet", __import__("os").environ["FINPILOT_SMOKE_WALLET_PORT"]),
    ("AI", __import__("os").environ["FINPILOT_SMOKE_AI_PORT"]),
):
    with urllib.request.urlopen(f"http://127.0.0.1:{port}/actuator/health", timeout=20) as response:
        health = json.loads(response.read())
    assert health.get("status") == "UP", f"{name} health check failed"

with urllib.request.urlopen(base + "/", timeout=20) as response:
    assert response.status == 200 and b"FinPilot" in response.read(), "frontend did not serve the app"

print("PASS: clean Compose stack, frontend proxy, registration/login, wallet create/read, and backend health checks")
PY
