"""Build and exercise an isolated three-service deployment; never use deploy/.env."""

import argparse
import http.cookiejar
import json
import os
import secrets
import shutil
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PASSWORD = "synthetic-only-passphrase"


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--backend-image", help="Use an already built backend image")
    parser.add_argument("--frontend-image", help="Use an already built frontend image")
    parser.add_argument(
        "--check-preview",
        action="store_true",
        help="Validate PowerShell preview guards",
    )
    args = parser.parse_args()
    require(bool(args.backend_image) == bool(args.frontend_image), "Supply both images")
    project = "orbita-split-check-" + secrets.token_hex(6)
    output = ROOT / ".scratch" / "deployment-split" / project
    output.mkdir(parents=True)
    (output / "usb").mkdir()
    (output / "empty.env").write_text("", encoding="utf-8")
    env = {
        k: v for k, v in os.environ.items() if not k.startswith(("ORBITA_", "COMPOSE_"))
    }
    env.update(
        ORBITA_DB_PASSWORD=secrets.token_hex(24),
        ORBITA_DB_ADMIN_PASSWORD=secrets.token_hex(24),
        ORBITA_USB_DIRECTORY=(output / "usb").as_posix(),
        ORBITA_HTTP_PORT="0",
    )
    override = {
        "services": {
            "app": {
                "environment": {
                    "ORBITA_BACKUP_ENABLED": "false",
                    "ORBITA_WORKER_ENABLED": "false",
                    "ORBITA_BROKER_ENABLED": "false",
                    "ORBITA_TELEGRAM_ENABLED": "false",
                }
            }
        }
    }
    if args.backend_image:
        override["services"]["app"]["image"] = args.backend_image
        override["services"]["frontend"] = {"image": args.frontend_image}
    override_path = output / "compose.json"
    override_path.write_text(json.dumps(override), encoding="utf-8")
    compose = [
        "docker",
        "compose",
        "--project-name",
        project,
        "--project-directory",
        str(ROOT / "deploy"),
        "--env-file",
        str(output / "empty.env"),
        "-f",
        str(ROOT / "deploy" / "compose.yaml"),
        "-f",
        str(override_path),
    ]
    checks = []

    def run(command, *, data=None, timeout=180, log=True):
        result = subprocess.run(
            command,
            cwd=ROOT,
            env=env,
            input=data,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=timeout,
            check=False,
        )
        if log:
            text = result.stdout + result.stderr
            for key in ("ORBITA_DB_PASSWORD", "ORBITA_DB_ADMIN_PASSWORD"):
                text = text.replace(env[key], "<redacted>")
            with (output / "docker.log").open("a", encoding="utf-8") as stream:
                stream.write(text)
        require(result.returncode == 0, f"Command failed; see {output / 'docker.log'}")
        return result.stdout.strip()

    def sql(statement):
        return run(
            compose
            + [
                "exec",
                "-T",
                "db",
                "psql",
                "-X",
                "-qAt",
                "-v",
                "ON_ERROR_STOP=1",
                "-U",
                "orbita_admin",
                "-d",
                "orbita",
            ],
            data=statement,
            log=False,
        )

    def passed(name):
        checks.append(name)
        print("PASS " + name, flush=True)

    success = False
    cleanup = False
    try:
        print(f"Isolated project: {project}; artifacts: {output}", flush=True)
        if args.backend_image:
            run(compose + ["build", "db"], timeout=600)
        run(
            compose
            + [
                "up",
                "-d",
                "--no-build" if args.backend_image else "--build",
                "--wait",
                "--wait-timeout",
                "180",
            ],
            timeout=1200,
        )
        port = run(compose + ["port", "frontend", "8080"]).rsplit(":", 1)[1]
        base = "http://127.0.0.1:" + port
        jar = http.cookiejar.CookieJar()
        client = urllib.request.build_opener(
            urllib.request.ProxyHandler({}), urllib.request.HTTPCookieProcessor(jar)
        )

        def request(path, expected=200, *, data=None, headers=None):
            req = urllib.request.Request(base + path, data=data, headers=headers or {})
            try:
                response = client.open(req, timeout=15)
            except urllib.error.HTTPError as error:
                response = error
            with response:
                body = response.read().decode("utf-8")
                require(
                    response.status == expected,
                    f"{path}: expected {expected}, got {response.status}",
                )
                return body, response.headers

        deadline = time.monotonic() + 120
        while True:
            try:
                request("/api/csrf")
                break
            except (OSError, RuntimeError):
                if time.monotonic() >= deadline:
                    raise
                time.sleep(1)

        for service in ("app", "db"):
            container = run(compose + ["ps", "-q", service])
            ports = json.loads(
                run(
                    [
                        "docker",
                        "inspect",
                        "--format",
                        "{{json .HostConfig.PortBindings}}",
                        container,
                    ]
                )
            )
            require(not ports, f"{service} publishes a host port")
        passed("only frontend publishes a host port")

        if args.check_preview:
            shell = shutil.which("pwsh") or shutil.which("powershell")
            require(shell, "PowerShell is required for --check-preview")
            run(
                [
                    shell,
                    "-NoProfile",
                    "-File",
                    str(ROOT / "deploy" / "demo-data.ps1"),
                    "-Action",
                    "Generate",
                    "-Project",
                    project,
                    "-EnvironmentFile",
                    str(output / "empty.env"),
                    "-ComposeOverride",
                    str(override_path),
                    "-ValidateOnly",
                ]
            )
            passed("preview guards accept isolated three-service deployment")

        for path in (
            "/",
            "/index.html",
            "/app.js",
            "/navigation.js",
            "/collection.js",
            "/account-ui.js",
            "/assets.js",
            "/orders.js",
            "/operations.js",
            "/app.css",
        ):
            body, headers = request(path)
            require(
                body and headers.get("Cache-Control") == "no-store",
                path + " cache/content",
            )
            require(
                "frame-ancestors 'none'" in headers.get("Content-Security-Policy", ""),
                path + " CSP",
            )
            if path.endswith(".js"):
                require("javascript" in headers.get("Content-Type", ""), path + " MIME")
        require(
            "Ошибок обязательного пересчёта" in request("/")[0],
            "recalculation indicator",
        )
        require(
            "status.failedAttempts" in request("/app.js")[0], "recalculation binding"
        )
        passed(
            "all frontend modules, MIME, security headers and recalculation indicator"
        )

        for path in (
            "/api/status",
            "/api/account/assets",
            "/actuator/health",
            "/unknown-module.js",
        ):
            request(path, 401)
        request("/api/login", 403, data=b"username=owner&password=invalid")
        passed("anonymous protection and missing-CSRF rejection")

        # Test-only data in the newly created database; no application migration changes.
        # pgcrypto bf hashes use bcrypt 2a, accepted by the existing password encoder.
        sql(
            "CREATE EXTENSION pgcrypto;\n"
            "UPDATE owner_credential SET password_hash=crypt('"
            + PASSWORD
            + "',gen_salt('bf',12)), generation=generation+1 WHERE singleton;\n"
        )

        def login(password=PASSWORD, expected=204):
            token = json.loads(request("/api/csrf")[0])
            request(
                "/api/login",
                expected,
                data=urllib.parse.urlencode(
                    {"username": "owner", "password": password}
                ).encode(),
                headers={
                    token["headerName"]: token["token"],
                    "Content-Type": "application/x-www-form-urlencoded",
                },
            )

        login("wrong-password", 401)
        login()
        cookie = next(cookie for cookie in jar if cookie.name == "JSESSIONID")
        require(
            cookie.path == "/" and cookie.has_nonstandard_attr("HttpOnly"),
            "session cookie",
        )
        require(
            cookie.get_nonstandard_attr("SameSite", "").lower() == "strict", "SameSite"
        )
        for path in (
            "/api/status",
            "/api/positions",
            "/api/instruments",
            "/api/journal?limit=1",
            "/api/account/assets",
            "/api/account/orders",
            "/api/account/operations",
        ):
            json.loads(request(path)[0])
        request("/api/control/stop", 403, data=b"")
        token = json.loads(request("/api/csrf")[0])
        request(
            "/api/control/stop", data=b"", headers={token["headerName"]: token["token"]}
        )
        passed(
            "login, session cookie, read APIs, CSRF and authenticated control command"
        )

        with client.open(base + "/api/access-events", timeout=15) as events:

            def event_until(name):
                for _ in range(20):
                    line = events.readline().decode("utf-8").strip()
                    if line == "event:" + name or line == "event: " + name:
                        return
                    require(bool(line) or not events.closed, "SSE closed")
                raise RuntimeError("Missing SSE event: " + name)

            event_until("ready")
            sql(
                "BEGIN; UPDATE owner_credential SET password_hash=NULL, generation=generation+1 "
                "WHERE singleton; SELECT pg_notify('orbita_access_changed', generation::text) "
                "FROM owner_credential WHERE singleton; COMMIT;"
            )
            event_until("access-revoked")
        request("/api/status", 401)
        passed("SSE streams without buffering and password-lock revokes session")
        sql(
            "UPDATE owner_credential SET password_hash=crypt('"
            + PASSWORD
            + "',gen_salt('bf',12)), generation=generation+1 WHERE singleton;"
        )
        login()
        token = json.loads(request("/api/csrf")[0])
        request(
            "/api/logout", 204, data=b"", headers={token["headerName"]: token["token"]}
        )
        request("/api/status", 401)
        passed("logout invalidates access")

        run(
            compose
            + [
                "exec",
                "-T",
                "app",
                "sh",
                "-ec",
                "! command -v postgres; ! command -v initdb; "
                "pg_dump --version; pg_restore --version; createdb --version; dropdb --version",
            ]
        )
        run(compose + ["cp", "app:/app/orbita.jar", str(output / "orbita.jar")])
        with zipfile.ZipFile(output / "orbita.jar") as archive:
            require(
                not any(
                    n.startswith("BOOT-INF/classes/static/") for n in archive.namelist()
                ),
                "frontend leaked into backend JAR",
            )
        passed(
            "backend has no frontend/server binaries and preserves PostgreSQL clients"
        )

        # A recreated backend must be resolved again without restarting frontend.
        run(
            compose + ["up", "-d", "--no-deps", "--no-build", "--force-recreate", "app"]
        )
        deadline = time.monotonic() + 120
        while True:
            try:
                request("/api/csrf")
                break
            except (OSError, RuntimeError):
                if time.monotonic() >= deadline:
                    raise
                time.sleep(1)
        login()
        request("/api/status")
        passed("backend replacement retains database and proxy connectivity")
        success = True
    finally:
        try:
            run(compose + ["logs", "--no-color"], timeout=30)
        finally:
            try:
                # The project name is generated here; no caller-supplied project or volumes.
                run(compose + ["down", "--volumes", "--remove-orphans"], timeout=120)
                cleanup = True
            finally:
                (output / "summary.json").write_text(
                    json.dumps(
                        {
                            "project": project,
                            "passed": success,
                            "cleanup": cleanup,
                            "checks": checks,
                        },
                        ensure_ascii=False,
                        indent=2,
                    ),
                    encoding="utf-8",
                )
    print(f"PASS isolated deployment; evidence: {output / 'summary.json'}", flush=True)


if __name__ == "__main__":
    main()
