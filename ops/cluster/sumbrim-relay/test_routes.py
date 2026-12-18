"""Exercise both Nginx hops against a synthetic servlet and admission service."""

from contextlib import closing
from http.client import HTTPConnection, HTTPSConnection
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import re
import shutil
import socket
import ssl
import subprocess
import tempfile
import threading
import time
import unittest

from prepare_socket import cleanup
from routes import HOOK, ORIGIN, PUBLIC_HOST, SOCKET, TLS, render, routes


class RouteTests(unittest.TestCase):
    def test_only_stale_socket_is_removed(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d).resolve() / "relay.sock"
            cleanup(path)
            with socket.socket(socket.AF_UNIX) as sock:
                sock.bind(str(path))
                sock.listen(1)
                cleanup(path)
                self.assertTrue(path.is_socket())
            cleanup(path)
            self.assertFalse(path.exists())
            path.write_text("preserve me")
            with self.assertRaises(RuntimeError):
                cleanup(path)
            self.assertEqual(path.read_text(), "preserve me")

    def test_only_public_api(self):
        edge = render(1, "192.0.2.2")
        origin = render(2, "192.0.2.1")
        pattern = re.search(r'"~(\^.*)" sumbrim_api_socket;', edge)[1]
        for path in ["/login", "/pageData", "/api/v1/profile", "/operationStatus", "/getExchangeRates"]:
            self.assertIn(path, routes())
            for prefix in ["", "/sumbrim"]:
                self.assertRegex(PUBLIC_HOST + ":" + prefix + path + "?a=b", pattern)
        for path in [
            "/",
            "/api/server",
            "/internal/recovery-ready",
            "/assets/js/app.js",
            "/login;id=x",
            "/login/../register",
        ]:
            self.assertNotRegex(PUBLIC_HOST + ":" + path, pattern)
        self.assertNotRegex("other.example:/login", pattern)
        self.assertIn("ssl_verify_client on;", origin)
        self.assertIn("proxy_ssl_verify on;", edge)
        for text in [edge, origin]:
            self.assertNotRegex(text, r"@[A-Z]+@")
            self.assertIn("proxy_next_upstream off;", text)


def free_port():
    with closing(socket.socket()) as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def identity(path, name, purpose):
    path.mkdir()
    subprocess.run(
        [
            "openssl",
            "req",
            "-new",
            "-newkey",
            "ec",
            "-pkeyopt",
            "ec_paramgen_curve:prime256v1",
            "-nodes",
            "-x509",
            "-days",
            "1",
            "-subj",
            "/CN=" + name,
            "-addext",
            "subjectAltName=DNS:" + name,
            "-addext",
            "basicConstraints=critical,CA:FALSE",
            "-addext",
            "keyUsage=critical,digitalSignature",
            "-addext",
            "extendedKeyUsage=" + purpose,
            "-keyout",
            str(path / "local.key"),
            "-out",
            str(path / "local.crt"),
        ],
        check=True,
        capture_output=True,
        timeout=10,
    )


class Backend(BaseHTTPRequestHandler):
    def do_GET(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        if self.path == "/local-admit/sumbrim":
            self.send_response(204 if self.server.admitted else 403)
        else:
            self.server.seen.append((self.path, body, self.headers))
            if self.path.endswith("/deleteUser"):
                self.connection.close()
                return
            self.send_response(200)
            self.send_header("Set-Cookie", "JSESSIONID=test; Path=/sumbrim; Secure; HttpOnly")
        self.send_header("Content-Length", "0")
        self.end_headers()

    do_POST = do_GET

    def log_message(self, *args):
        pass


@unittest.skipUnless(shutil.which("nginx") and shutil.which("openssl"), "Requires Nginx and OpenSSL")
class NginxTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        root = Path(tmp.name)
        (root / "logs").mkdir()
        identity(root / "edge", "sumbrim-edge.internal", "clientAuth")
        identity(root / "origin", ORIGIN, "serverAuth")
        for here, peer in [("edge", "origin"), ("origin", "edge")]:
            shutil.copy(root / peer / "local.crt", root / here / "peer.crt")
        self.backend = ThreadingHTTPServer(("127.0.0.1", 0), Backend)
        self.backend.seen, self.backend.admitted = [], True
        self.addCleanup(self.backend.server_close)
        threading.Thread(target=self.backend.serve_forever, daemon=True).start()
        self.addCleanup(self.backend.shutdown)
        self.port, self.origin = free_port(), free_port()
        backend = f"127.0.0.1:{self.backend.server_port}"
        edge = (
            render(1, "127.0.0.1")
            .replace(TLS, str(root / "edge"))
            .replace(SOCKET, str(root / "edge.sock"))
            .replace("127.0.0.1:443;", f"127.0.0.1:{self.origin};")
        )
        origin = (
            render(2, "127.0.0.1")
            .replace(TLS, str(root / "origin"))
            .replace("0.0.0.0:443", f"127.0.0.1:{self.origin}")
            .replace("127.0.0.1:944", backend)
        )
        # Match the generated entry's variable lookup order, GET dispatch and
        # header overwrite policy. No external server or credentials are used.
        common = f"""
            proxy_http_version 1.1;
            proxy_next_upstream off;
            proxy_set_header Connection "";
            proxy_set_header Host {PUBLIC_HOST};
            proxy_set_header X-Real-IP $remote_addr;
            proxy_set_header X-Sumbrim-Ingress-Token test-only;
            proxy_cookie_path /sumbrim /;
            {HOOK}
            proxy_pass $four_sumbrim_selected/sumbrim$four_sumbrim_uri;
        """
        conf = f"""
        pid {root}/nginx.pid;
        error_log {root}/error.log notice;
        events {{}}
        http {{
            access_log off;
            map $http_x_test_mobile $four_sumbrim_selected {{ default http://$four_sumbrim_upstream; 1 http://mobile; }}
            map $cookie_JSESSIONID $four_sumbrim_upstream {{ default local; }}
            map $request_uri $four_sumbrim_uri {{ default $request_uri; ~^/sumbrim(?<tail>/.*)$ $tail; }}
            upstream four_sumbrim_any {{ server {backend}; }}
            upstream mobile {{ server {backend}; }}
            server {{
                listen 127.0.0.1:{self.port};
                server_name {PUBLIC_HOST};
                location / {{
                    error_page 418 = @safe_read;
                    if ($request_method = GET) {{ return 418; }}
                    {common}
                }}
                location @safe_read {{ {common} }}
            }}
            {edge}
            {origin}
        }}
        """
        config = root / "nginx.conf"
        config.write_text(conf)
        self.process = subprocess.Popen(
            ["nginx", "-p", str(root), "-c", str(config), "-g", "daemon off;"], stderr=subprocess.PIPE
        )
        self.addCleanup(self.stop)
        for _ in range(100):
            if self.process.poll() is not None:
                self.fail(self.process.stderr.read().decode())
            if (root / "edge.sock").exists():
                break
            time.sleep(0.02)
        self.root = root

    def stop(self):
        self.process.terminate()
        self.process.communicate(timeout=5)

    def request(self, path, body=None, mobile=False):
        with closing(HTTPConnection("127.0.0.1", self.port, timeout=5)) as connection:
            connection.request(
                "GET" if body is None else "POST",
                path,
                body,
                {
                    "Host": PUBLIC_HOST,
                    "Origin": "https://" + PUBLIC_HOST,
                    "Cookie": "JSESSIONID=opaque.n1",
                    "Authorization": "Bearer test-only",
                    "X-Sumbrim-Operation-Id": "test-operation",
                    "X-Real-IP": "untrusted",
                    "X-Sumbrim-Ingress-Node": "untrusted",
                    "X-Sumbrim-Ingress-Token": "untrusted",
                    "X-Test-Mobile": str(int(mobile)),
                },
            )
            response = connection.getresponse()
            response.read()
            return response.status, response.getheader("Set-Cookie")

    def test_relay(self):
        status, cookie = self.request("/sumbrim/login?a=1", b'{"test":true}')
        self.assertEqual(status, 200, (self.root / "error.log").read_text())
        self.assertIn("Path=/; Secure; HttpOnly", cookie)
        self.assertEqual(len(self.backend.seen), 1)
        path, data, headers = self.backend.seen[0]
        self.assertEqual((path, data), ("/sumbrim/login?a=1", b'{"test":true}'))
        for key, value in {
            "Cookie": "JSESSIONID=opaque.n1",
            "X-Real-IP": "127.0.0.1",
            "Authorization": "Bearer test-only",
            "Host": PUBLIC_HOST,
            "Origin": "https://" + PUBLIC_HOST,
            "X-Sumbrim-Operation-Id": "test-operation",
            "X-Sumbrim-Ingress-Node": "1",
            "X-Sumbrim-Ingress-Token": "test-only",
        }.items():
            self.assertEqual(headers.get_all(key), [value])
        self.assertEqual(self.request("/api/v1/assets?x=1")[0], 200)
        self.assertEqual(self.backend.seen[-1][0], "/sumbrim/api/v1/assets?x=1")
        self.assertEqual(self.request("/deleteUser", b"synthetic")[0], 503)
        self.assertEqual(len(self.backend.seen), 3)
        self.backend.admitted = False
        self.assertEqual(self.request("/pageData")[0], 503)
        self.assertEqual(len(self.backend.seen), 3)
        self.assertEqual(self.request("/api/server")[0], 200)
        self.assertEqual(self.request("/pageData", mobile=True)[0], 200)

    def test_missing_client_certificate(self):
        ctx = ssl.create_default_context(cafile=str(self.root / "origin/local.crt"))
        with closing(HTTPSConnection(ORIGIN, self.origin, context=ctx, timeout=5)) as connection:
            connection._create_connection = lambda *a, **kw: socket.create_connection(
                ("127.0.0.1", self.origin), timeout=5
            )
            try:
                connection.request("GET", "/sumbrim/getExchangeRates")
                self.assertIn(connection.getresponse().status, [400, 403])
            except ssl.SSLError as error:
                self.assertNotIsInstance(error, ssl.SSLCertVerificationError)
        self.assertFalse(self.backend.seen)


if __name__ == "__main__":
    unittest.main()
