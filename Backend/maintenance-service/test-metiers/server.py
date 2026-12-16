import http.server
import os
import socketserver
import urllib.error
import urllib.request

PORT = 8090
BACKEND_URL = "http://localhost:8086"
DIRECTORY = os.path.dirname(os.path.abspath(__file__))
NO_PROXY_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))


class ProxyHandler(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=DIRECTORY, **kwargs)

    def _is_proxy_path(self):
        return self.path.startswith("/api/") or self.path.startswith("/actuator")

    def _proxy(self):
        target_url = f"{BACKEND_URL}{self.path}"
        content_length = int(self.headers.get("Content-Length", 0))
        body = self.rfile.read(content_length) if content_length > 0 else None

        headers = {}
        if "Content-Type" in self.headers:
            headers["Content-Type"] = self.headers["Content-Type"]
        if "Accept" in self.headers:
            headers["Accept"] = self.headers["Accept"]

        req = urllib.request.Request(target_url, data=body, headers=headers, method=self.command)
        try:
            with NO_PROXY_OPENER.open(req, timeout=10) as resp:
                resp_body = resp.read()
                self.send_response(resp.status)
                for key, val in resp.getheaders():
                    if key.lower() not in ("transfer-encoding", "connection", "content-length"):
                        self.send_header(key, val)
                self.send_header("Content-Length", str(len(resp_body)))
                self.end_headers()
                if resp_body:
                    self.wfile.write(resp_body)
        except urllib.error.HTTPError as e:
            resp_body = e.read()
            self.send_response(e.code)
            for key, val in e.headers.items():
                if key.lower() not in ("transfer-encoding", "connection", "content-length"):
                    self.send_header(key, val)
            self.send_header("Content-Length", str(len(resp_body)))
            self.end_headers()
            if resp_body:
                self.wfile.write(resp_body)
        except Exception as e:
            err_msg = f'{{"error": "Backend inaccessible sur {BACKEND_URL}", "details": "{str(e)}"}}'.encode("utf-8")
            self.send_response(502)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(err_msg)))
            self.end_headers()
            self.wfile.write(err_msg)

    def do_GET(self):
        if self._is_proxy_path():
            self._proxy()
        else:
            super().do_GET()

    def do_POST(self):
        if self._is_proxy_path():
            self._proxy()
        else:
            self.send_error(405)

    def do_PATCH(self):
        if self._is_proxy_path():
            self._proxy()
        else:
            self.send_error(405)

    def do_PUT(self):
        if self._is_proxy_path():
            self._proxy()
        else:
            self.send_error(405)

    def do_DELETE(self):
        if self._is_proxy_path():
            self._proxy()
        else:
            self.send_error(405)


class ReusableTCPServer(socketserver.ThreadingMixIn, socketserver.TCPServer):
    allow_reuse_address = True


if __name__ == "__main__":
    with ReusableTCPServer(("127.0.0.1", PORT), ProxyHandler) as httpd:
        print(f"Serveur de test actif sur http://localhost:{PORT} (proxy -> {BACKEND_URL})")
        httpd.serve_forever()
