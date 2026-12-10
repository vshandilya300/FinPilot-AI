#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STATE_DIR="${XDG_RUNTIME_DIR:-/tmp}/finpilot-ollama"
OLLAMA_BIN="${OLLAMA_BIN:-$HOME/.local/bin/ollama}"
BRIDGE_SCRIPT="$ROOT_DIR/scripts/ollama-docker-bridge.py"
mkdir -p "$STATE_DIR"

running() { [[ -f "$1" ]] && kill -0 "$(cat "$1")" 2>/dev/null; }

case "${1:-status}" in
  start)
    if ! [[ -x "$OLLAMA_BIN" ]]; then
      OLLAMA_BIN="$(command -v ollama || true)"
    fi
    if [[ -z "$OLLAMA_BIN" || ! -x "$OLLAMA_BIN" ]]; then
      echo "Ollama was not found. Install it to ~/.local/bin/ollama first." >&2
      exit 1
    fi
    if ! running "$STATE_DIR/ollama.pid"; then
      OLLAMA_HOST=127.0.0.1:11434 OLLAMA_MAX_LOADED_MODELS=1 OLLAMA_NUM_PARALLEL=1 OLLAMA_KEEP_ALIVE=30s OLLAMA_NO_CLOUD=true \
        nohup "$OLLAMA_BIN" serve >"$STATE_DIR/ollama.log" 2>&1 </dev/null &
      echo $! >"$STATE_DIR/ollama.pid"
    fi
    for _ in {1..60}; do
      if curl --silent --fail http://127.0.0.1:11434/api/tags >/dev/null; then break; fi
      sleep 1
    done
    curl --silent --fail http://127.0.0.1:11434/api/tags >/dev/null || { echo "Ollama did not start; see $STATE_DIR/ollama.log" >&2; exit 1; }
    GATEWAY="${OLLAMA_DOCKER_GATEWAY:-$(docker network inspect bridge --format '{{range .IPAM.Config}}{{.Gateway}}{{end}}')}"
    if ! running "$STATE_DIR/bridge.pid"; then
      nohup python3 "$BRIDGE_SCRIPT" --bind "$GATEWAY" >"$STATE_DIR/bridge.log" 2>&1 </dev/null &
      echo $! >"$STATE_DIR/bridge.pid"
    fi
    for _ in {1..10}; do
      if curl --silent --fail --max-time 1 "http://$GATEWAY:11434/api/tags" >/dev/null; then break; fi
      sleep 1
    done
    if ! running "$STATE_DIR/bridge.pid" || ! curl --silent --fail --max-time 1 "http://$GATEWAY:11434/api/tags" >/dev/null; then
      echo "Docker bridge could not start; see $STATE_DIR/bridge.log" >&2
      exit 1
    fi
    echo "Ollama is ready on localhost:11434; Docker bridge is bound only to $GATEWAY:11434."
    ;;
  stop)
    for name in bridge ollama; do
      pid_file="$STATE_DIR/$name.pid"
      if running "$pid_file"; then kill "$(cat "$pid_file")"; fi
      rm -f "$pid_file"
    done
    echo "FinPilot Ollama processes stopped."
    ;;
  status)
    curl --silent --fail http://127.0.0.1:11434/api/tags >/dev/null && echo "Ollama API: ready" || echo "Ollama API: stopped"
    if running "$STATE_DIR/bridge.pid"; then echo "Docker bridge: running"; else echo "Docker bridge: stopped"; fi
    ;;
  *) echo "Usage: $0 {start|stop|status}" >&2; exit 2 ;;
esac
