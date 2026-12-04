#!/usr/bin/env python3
"""Loopback-only TCP <-> stdio bridge for the official agy acp process.

The bridge is local to the Android phone. It does not relay traffic to a server.
A one-time token is required before the ACP byte stream is exposed.
"""
import argparse
import os
import secrets
import socket
import subprocess
import sys
import threading

def pump_socket_to_process(conn, proc):
    try:
        while True:
            data = conn.recv(65536)
            if not data:
                break
            proc.stdin.write(data)
            proc.stdin.flush()
    except (OSError, BrokenPipeError):
        pass
    finally:
        try:
            proc.stdin.close()
        except Exception:
            pass

def pump_process_to_socket(conn, proc):
    try:
        while True:
            data = proc.stdout.read(65536)
            if not data:
                break
            conn.sendall(data)
    except OSError:
        pass
    finally:
        try:
            conn.shutdown(socket.SHUT_WR)
        except OSError:
            pass

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--cwd", default=os.path.expanduser("~"))
    args = parser.parse_args()

    cwd = os.path.abspath(os.path.expanduser(args.cwd))
    if not os.path.isdir(cwd):
        print("Workspace directory does not exist: " + cwd, file=sys.stderr)
        raise SystemExit(2)

    token = secrets.token_urlsafe(24)
    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind(("127.0.0.1", args.port))
    server.listen(1)
    print("Gravity Pocket local ACP bridge")
    print("Listening only on 127.0.0.1:" + str(args.port))
    print("One-time app token: " + token)
    print("Waiting for Gravity Pocket. Keep Termux open.", flush=True)

    conn, address = server.accept()
    try:
        conn.settimeout(15)
        received = bytearray()
        while not received.endswith(b"\n") and len(received) < 512:
            chunk = conn.recv(1)
            if not chunk:
                raise RuntimeError("App disconnected before authentication")
            received.extend(chunk)
        if received.decode("utf-8", "replace").strip() != "TOKEN " + token:
            conn.sendall(b"AUTH_FAILED\n")
            raise RuntimeError("Rejected local client: invalid token")
        conn.sendall(b"OK\n")
        conn.settimeout(None)

        env = os.environ.copy()
        env["PATH"] = os.path.expanduser("~/.local/bin") + os.pathsep + env.get("PATH", "")
        proc = subprocess.Popen(
            ["agy", "acp"],
            cwd=cwd,
            env=env,
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=None,
            bufsize=0,
        )
        upstream = threading.Thread(target=pump_socket_to_process, args=(conn, proc), daemon=True)
        downstream = threading.Thread(target=pump_process_to_socket, args=(conn, proc), daemon=True)
        upstream.start()
        downstream.start()
        upstream.join()
        try:
            conn.shutdown(socket.SHUT_RDWR)
        except OSError:
            pass
        downstream.join(timeout=3)
        if proc.poll() is None:
            proc.terminate()
            try:
                proc.wait(timeout=3)
            except subprocess.TimeoutExpired:
                proc.kill()
    finally:
        conn.close()
        server.close()

if __name__ == "__main__":
    main()
