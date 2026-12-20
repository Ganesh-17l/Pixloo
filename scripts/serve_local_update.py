#!/usr/bin/env python3
"""
Serve the latest Pixloo APK and dynamically generated version.json over local Wi-Fi.

Usage:
    python scripts/serve_local_update.py
    python scripts/serve_local_update.py --port 8080 --changelog "Phase 3 OTA build"
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import socket
from functools import partial
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path


def detect_lan_ip() -> str:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
            sock.connect(("8.8.8.8", 80))
            return sock.getsockname()[0]
    except OSError:
        return "127.0.0.1"


def read_gradle_version(build_gradle: Path) -> tuple[int, str]:
    text = build_gradle.read_text(encoding="utf-8")
    code_match = re.search(r"versionCode\s*=\s*(\d+)", text)
    name_match = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    version_code = int(code_match.group(1)) if code_match else 1
    version_name = name_match.group(1) if name_match else "0.3.0"
    return version_code, version_name


def compute_sha256(file_path: Path) -> str:
    digest = hashlib.sha256()
    with file_path.open("rb") as fh:
        while chunk := fh.read(65536):
            digest.update(chunk)
    return digest.hexdigest()


class LocalOtaHandler(BaseHTTPRequestHandler):
    def __init__(
        self,
        *args,
        apk_path: Path,
        base_url: str,
        version_code: int,
        version_name: str,
        changelog: str,
        **kwargs,
    ) -> None:
        self.apk_path = apk_path
        self.base_url = base_url
        self.version_code = version_code
        self.version_name = version_name
        self.changelog = changelog
        super().__init__(*args, **kwargs)

    def do_GET(self) -> None:
        path = self.path.split("?", 1)[0]
        if path == "/version.json":
            if not self.apk_path.exists():
                self.send_error(HTTPStatus.NOT_FOUND, f"APK not found at {self.apk_path}")
                return
            payload = {
                "versionCode": self.version_code,
                "versionName": self.version_name,
                "apkUrl": f"{self.base_url}/pixloo-update.apk",
                "sha256": compute_sha256(self.apk_path),
                "changelog": self.changelog,
            }
            data = json.dumps(payload, indent=2).encode("utf-8")
            self.send_response(HTTPStatus.OK)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return

        if path == "/pixloo-update.apk":
            if not self.apk_path.exists():
                self.send_error(HTTPStatus.NOT_FOUND, f"APK not found at {self.apk_path}")
                return
            size = self.apk_path.stat().st_size
            self.send_response(HTTPStatus.OK)
            self.send_header("Content-Type", "application/vnd.android.package-archive")
            self.send_header("Content-Length", str(size))
            self.end_headers()
            with self.apk_path.open("rb") as fh:
                while chunk := fh.read(65536):
                    self.wfile.write(chunk)
            return

        self.send_error(HTTPStatus.NOT_FOUND, "Use /version.json or /pixloo-update.apk")


def resolve_default_apk(repo_root: Path, force_debug: bool) -> Path:
    debug_apk = repo_root / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
    release_apk = repo_root / "app" / "build" / "outputs" / "apk" / "release" / "app-release.apk"
    if force_debug:
        return debug_apk
    return release_apk if release_apk.exists() else debug_apk


def main() -> None:
    repo_root = Path(__file__).resolve().parent.parent
    default_gradle = repo_root / "app" / "build.gradle.kts"
    gradle_code, gradle_name = read_gradle_version(default_gradle)

    parser = argparse.ArgumentParser(description="Serve Pixloo OTA updates over local Wi-Fi.")
    parser.add_argument("--apk", type=Path, default=None, help="Path to APK file.")
    parser.add_argument(
        "--debug",
        action="store_true",
        help="Serve debug APK instead of release APK even when release APK exists.",
    )
    parser.add_argument("--port", type=int, default=8080, help="HTTP listen port.")
    parser.add_argument("--host", type=str, default="", help="Override advertised LAN IP/host.")
    parser.add_argument("--version-code", type=int, default=gradle_code)
    parser.add_argument("--version-name", type=str, default=gradle_name)
    parser.add_argument(
        "--changelog",
        type=str,
        default="Pixloo OTA update",
    )
    args = parser.parse_args()

    apk_path = args.apk if args.apk is not None else resolve_default_apk(repo_root, args.debug)
    lan_ip = args.host.strip() or detect_lan_ip()
    base_url = f"http://{lan_ip}:{args.port}"

    handler = partial(
        LocalOtaHandler,
        apk_path=apk_path,
        base_url=base_url,
        version_code=args.version_code,
        version_name=args.version_name,
        changelog=args.changelog,
    )
    server = ThreadingHTTPServer(("0.0.0.0", args.port), handler)
    print(f"Serving Pixloo APK: {apk_path}")
    print(f"Version: {args.version_name} ({args.version_code})")
    print(f"Paste into Pixloo -> Live App Update:")
    print(f"  {base_url}/version.json")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nStopping local OTA server.")
        server.server_close()


if __name__ == "__main__":
    main()
