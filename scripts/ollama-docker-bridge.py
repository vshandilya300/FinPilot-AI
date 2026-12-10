#!/usr/bin/env python3
"""Expose a loopback Ollama API only on Docker's host-gateway address."""

import argparse
import socket
import socketserver
import threading


def pump(source: socket.socket, destination: socket.socket) -> None:
    try:
        while data := source.recv(65536):
            destination.sendall(data)
    except OSError:
        pass
    finally:
        try:
            destination.shutdown(socket.SHUT_WR)
        except OSError:
            pass

class Handler(socketserver.BaseRequestHandler):
    def handle(self) -> None:
        try:
            upstream = socket.create_connection(("127.0.0.1", self.server.ollama_port), timeout=5)
        except OSError:
            return
        with upstream:
            self.request.settimeout(300)
            upstream.settimeout(300)
            outbound = threading.Thread(target=pump, args=(self.request, upstream), daemon=True)
            inbound = threading.Thread(target=pump, args=(upstream, self.request), daemon=True)
            outbound.start()
            inbound.start()
            outbound.join()
            inbound.join()


class Bridge(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True

    def __init__(self, address: tuple[str, int], ollama_port: int):
        self.ollama_port = ollama_port
        super().__init__(address, Handler)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--bind", required=True, help="Docker host-gateway address")
    parser.add_argument("--port", type=int, default=11434)
    parser.add_argument("--ollama-port", type=int, default=11434)
    args = parser.parse_args()
    with Bridge((args.bind, args.port), args.ollama_port) as server:
        print(f"Ollama Docker bridge listening on {args.bind}:{args.port}", flush=True)
        server.serve_forever()


if __name__ == "__main__":
    main()
