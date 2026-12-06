"""External mock server to test the mobile app without the real nodes (issue #2).

Implements the contract in ``docs/mobile_api_contract.md``, extended to two doors
as described in ``docs/integration_proposal.md``:

* ``--mode central`` (Alternative A): a single server; the door travels as
  ``?door=`` in ``GET /presence`` and as ``"door"`` in ``POST /access-requests``.
* ``--mode node --door exterior|interior`` (Alternative B): one instance per door,
  each on its own port, with the endpoints unchanged.

All permission logic lives here, on the server side. The mobile app never decides
permissions. This file is temporary: it is removed when integrating with Teams 2
and 3 (see ``mock_server/README.md``).

Wire values (JSON fields such as ``identificador``/``clave``/``expira`` and the
result codes such as ``autorizado``) stay as in the original contract. The
integration agreement with Team 3 decides them, not this file.

Uses only the Python 3.10+ standard library.
"""
from __future__ import annotations

import argparse
import json
import re
import secrets
import ssl
import threading
import time
import uuid
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Callable
from urllib.parse import parse_qs, urlparse

DOORS = ("exterior", "interior")
RESULTS = (
    "autorizado", "sin_permiso", "no_reconocido", "error_sistema",
    # Physical outcomes of the node: permission was granted, but the door did not open.
    "bloqueado_interbloqueo", "sin_presencia", "falla_apertura",
)
SESSION_DURATION = timedelta(minutes=10)
QUEUE_LIMIT_SECONDS = 10.0
CREDENTIAL_PATTERN = re.compile(r"^[A-Za-z0-9_-]{32}$")


class ApiError(Exception):
    """Contract error response: HTTP status, message and extra headers."""

    def __init__(self, status: int, message: str, headers: dict[str, str] | None = None):
        super().__init__(message)
        self.status = status
        self.message = message
        self.headers = headers or {}


@dataclass(frozen=True)
class MockUser:
    identifier: str
    password: str
    name: str
    allowed_doors: frozenset[str]
    active: bool = True


@dataclass
class MockSession:
    token: str
    user: MockUser
    expires_at: datetime


@dataclass
class MockRequest:
    request_id: str
    token: str
    door: str
    accepted_at: float
    starts_at: float
    ends_at: float
    result: str

    def state(self, now: float) -> str:
        """Contract state machine: busy → pending → complete, or expired."""
        if self.starts_at - self.accepted_at > QUEUE_LIMIT_SECONDS:
            return "expired" if now >= self.accepted_at + QUEUE_LIMIT_SECONDS else "busy"
        if now < self.starts_at:
            return "busy"
        if now < self.ends_at:
            return "pending"
        return "complete"

    def to_json(self, now: float) -> dict:
        state = self.state(now)
        return {
            "request_id": self.request_id,
            "state": state,
            "result": self.result if state == "complete" else None,
        }


def default_users() -> dict[str, MockUser]:
    """Test users. Door permissions are decided by the server."""
    users = [
        MockUser("1111", "123123", "General user", frozenset({"exterior"})),
        MockUser("1112", "112233", "Technician", frozenset(DOORS)),
        MockUser("1113", "332211", "Administrator", frozenset(DOORS)),
        MockUser("1121", "321321", "User without permissions", frozenset()),
        MockUser("1131", "000000", "Inactive account", frozenset(DOORS), active=False),
    ]
    return {u.identifier: u for u in users}


@dataclass
class ForcedFailure:
    status: int
    times: int
    retry_after: int = 1


@dataclass
class MockState:
    """State and rules of the simulated system, independent of HTTP so it can be tested."""

    mode: str = "central"
    node_door: str | None = None
    operation_duration: float = 1.5
    clock: Callable[[], float] = time.monotonic
    utc_clock: Callable[[], datetime] = lambda: datetime.now(timezone.utc)
    users: dict[str, MockUser] = field(default_factory=default_users)
    presence: dict[str, bool] = field(default_factory=lambda: {d: True for d in DOORS})
    # Physical state of each door, to simulate Team 1's interlock.
    open_doors: dict[str, bool] = field(default_factory=lambda: {d: False for d in DOORS})
    sessions: dict[str, MockSession] = field(default_factory=dict)
    requests: dict[str, MockRequest] = field(default_factory=dict)
    challenges: dict[str, float] = field(default_factory=dict)
    failures: dict[str, ForcedFailure] = field(default_factory=dict)
    forced_result: str | None = None
    queue_end: float = 0.0
    lock: threading.Lock = field(default_factory=threading.Lock)

    def __post_init__(self) -> None:
        if self.mode not in ("central", "node"):
            raise ValueError("mode must be 'central' or 'node'")
        if self.mode == "node" and self.node_door not in DOORS:
            raise ValueError("node mode requires --door exterior|interior")

    # --- Doors and forced failures -------------------------------------------------

    def resolve_door(self, door: str | None) -> str:
        """Alternative A requires ``door``; B uses the node's door and validates it if sent."""
        if door is not None:
            door = door.strip().lower()
            if door not in DOORS:
                raise ApiError(422, "door must be 'exterior' or 'interior'")
        if self.mode == "central":
            if door is None:
                raise ApiError(422, "door is required on the central server")
            return door
        if door is not None and door != self.node_door:
            raise ApiError(422, f"this node only serves the {self.node_door} door")
        return self.node_door

    def apply_forced_failure(self, endpoint: str) -> None:
        failure = self.failures.get(endpoint)
        if failure is None or failure.times <= 0:
            return
        failure.times -= 1
        if failure.times == 0:
            del self.failures[endpoint]
        headers = {"Retry-After": str(failure.retry_after)} if failure.status == 429 else {}
        raise ApiError(failure.status, f"simulated failure {failure.status}", headers)

    # --- Sessions -------------------------------------------------------------------

    def _new_session(self, user: MockUser) -> MockSession:
        session = MockSession(
            token=secrets.token_urlsafe(24),
            user=user,
            expires_at=self.utc_clock() + SESSION_DURATION,
        )
        self.sessions[session.token] = session
        return session

    @staticmethod
    def _session_json(session: MockSession, credential: str | None = None) -> dict:
        data = {"token": session.token, "expira": session.expires_at.isoformat().replace("+00:00", "Z")}
        if credential:
            data["biometric_credential_id"] = credential
        return data

    def log_in(self, body: dict) -> dict:
        self.apply_forced_failure("sessions")
        identifier = body.get("identificador")
        password = body.get("clave")
        if not isinstance(identifier, str) or not isinstance(password, str) or not identifier or not password:
            raise ApiError(422, "identificador and clave are required")
        user = self.users.get(identifier)
        if user is None or not secrets.compare_digest(user.password, password) or not user.active:
            raise ApiError(401, "invalid credentials")
        credential = None
        if body.get("biometric_public_key"):
            credential = secrets.token_urlsafe(24)[:32]
        return self._session_json(self._new_session(user), credential)

    def session_from_header(self, authorization: str | None) -> MockSession:
        if not authorization or not authorization.startswith("Bearer "):
            raise ApiError(401, "a Bearer token is required", {"WWW-Authenticate": "Bearer"})
        session = self.sessions.get(authorization[len("Bearer "):].strip())
        if session is None or session.expires_at <= self.utc_clock():
            raise ApiError(401, "invalid or expired session", {"WWW-Authenticate": "Bearer"})
        return session

    def log_out(self, authorization: str | None) -> None:
        if not authorization or not authorization.startswith("Bearer "):
            raise ApiError(401, "a Bearer token is required", {"WWW-Authenticate": "Bearer"})
        self.sessions.pop(authorization[len("Bearer "):].strip(), None)

    def request_biometric_challenge(self, body: dict) -> dict:
        credential = body.get("credential_id")
        if not isinstance(credential, str) or not CREDENTIAL_PATTERN.match(credential):
            raise ApiError(422, "invalid credential_id")
        challenge = secrets.token_urlsafe(24)[:32]
        self.challenges[challenge] = self.clock() + 60
        return {"challenge": challenge}

    def log_in_biometrically(self, body: dict) -> dict:
        # Verifying ECDSA P-256 signatures needs libraries outside the standard library.
        # The mock answers 503 so the app offers login with ID and password instead.
        if not isinstance(body.get("challenge"), str) or not isinstance(body.get("signature"), str):
            raise ApiError(422, "challenge and signature are required")
        raise ApiError(503, "biometrics not available on the mock server; use ID and password")

    # --- Presence and requests --------------------------------------------------------

    def get_presence(self, authorization: str | None, door: str | None) -> dict:
        self.session_from_header(authorization)
        door = self.resolve_door(door)
        self.apply_forced_failure("presence")
        return {"present": self.presence[door]}

    def _validate_uuid(self, value: object) -> str:
        try:
            return str(uuid.UUID(str(value)))
        except ValueError:
            raise ApiError(422, "request_id must be a UUID") from None

    def _decide_result(self, session: MockSession, door: str) -> str:
        if self.forced_result:
            result, self.forced_result = self.forced_result, None
            return result
        if door not in session.user.allowed_doors:
            return "sin_permiso"
        # Interlock: even with permission, the door does not open while the other airlock door is open.
        other = next(d for d in DOORS if d != door)
        return "bloqueado_interbloqueo" if self.open_doors[other] else "autorizado"

    def send_request(self, authorization: str | None, body: dict) -> tuple[int, dict]:
        session = self.session_from_header(authorization)
        request_id = self._validate_uuid(body.get("request_id"))
        door = self.resolve_door(body.get("door"))
        now = self.clock()
        existing = self.requests.get(request_id)
        if existing is not None:
            if existing.token != session.token:
                raise ApiError(403, "the UUID belongs to another session")
            return 409, existing.to_json(now)
        self.apply_forced_failure("access-requests")
        if not self.presence[door]:
            raise ApiError(403, "no presence on the door PIR")
        starts_at = max(now, self.queue_end)
        request = MockRequest(
            request_id=request_id,
            token=session.token,
            door=door,
            accepted_at=now,
            starts_at=starts_at,
            ends_at=starts_at + self.operation_duration,
            result=self._decide_result(session, door),
        )
        if starts_at - now <= QUEUE_LIMIT_SECONDS:
            self.queue_end = request.ends_at
        self.requests[request_id] = request
        return 202, request.to_json(now)

    def get_request(self, authorization: str | None, request_id: str) -> dict:
        session = self.session_from_header(authorization)
        request_id = self._validate_uuid(request_id)
        self.apply_forced_failure("access-requests/{id}")
        request = self.requests.get(request_id)
        if request is None:
            raise ApiError(404, "request not found")
        if request.token != session.token:
            raise ApiError(403, "the UUID belongs to another session")
        return request.to_json(self.clock())

    # --- Operator control (/_sim) -------------------------------------------------------

    def control(self, path: str, body: dict) -> dict:
        if path == "/_sim/presence":
            door = self.resolve_door(body.get("door")) if self.mode == "central" or body.get("door") else self.node_door
            if not isinstance(body.get("present"), bool):
                raise ApiError(422, "present must be true or false")
            self.presence[door] = body["present"]
        elif path == "/_sim/door":
            # Any door is accepted here, also in node mode: the interlock depends on
            # the state of the OTHER door, not on the one the node serves.
            door = str(body.get("door") or self.node_door or "").strip().lower()
            if door not in DOORS:
                raise ApiError(422, "door must be 'exterior' or 'interior'")
            if not isinstance(body.get("open"), bool):
                raise ApiError(422, "open must be true or false")
            self.open_doors[door] = body["open"]
        elif path == "/_sim/result":
            result = body.get("result")
            if result not in RESULTS:
                raise ApiError(422, f"result must be one of {', '.join(RESULTS)}")
            self.forced_result = result
        elif path == "/_sim/failure":
            endpoint = body.get("endpoint")
            status = body.get("status")
            if endpoint not in ("sessions", "presence", "access-requests", "access-requests/{id}"):
                raise ApiError(422, "unknown endpoint")
            if status not in (429, 503):
                raise ApiError(422, "status must be 429 or 503")
            self.failures[endpoint] = ForcedFailure(status, int(body.get("times", 1)), int(body.get("retry_after", 1)))
        elif path != "/_sim/state":
            raise ApiError(404, "unknown control route")
        return {
            "mode": self.mode,
            "node_door": self.node_door,
            "presence": self.presence,
            "open_doors": self.open_doors,
            "forced_result": self.forced_result,
            "failures": {k: v.__dict__ for k, v in self.failures.items()},
        }


def create_handler(state: MockState) -> type[BaseHTTPRequestHandler]:
    """Translates HTTP into calls on ``MockState``."""

    class HttpHandler(BaseHTTPRequestHandler):
        server_version = "Team4MockServer/1.0"

        def log_message(self, format: str, *args) -> None:  # noqa: A002 (name set by http.server)
            print(f"[{self.log_date_time_string()}] {format % args}")

        def _respond(self, code: int, data: dict | None, headers: dict[str, str] | None = None) -> None:
            body = b"" if data is None else json.dumps(data, ensure_ascii=False).encode("utf-8")
            self.send_response(code)
            for name, value in (headers or {}).items():
                self.send_header(name, value)
            if data is not None:
                self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def _read_json(self) -> dict:
            length = int(self.headers.get("Content-Length") or 0)
            if length == 0:
                return {}
            try:
                data = json.loads(self.rfile.read(length).decode("utf-8"))
            except (json.JSONDecodeError, UnicodeDecodeError):
                raise ApiError(422, "the body must be valid JSON") from None
            if not isinstance(data, dict):
                raise ApiError(422, "the body must be a JSON object")
            return data

        def _handle(self, method: str) -> None:
            url = urlparse(self.path)
            path = url.path.rstrip("/") or "/"
            query = parse_qs(url.query)
            auth = self.headers.get("Authorization")
            try:
                with state.lock:
                    if method == "POST" and path == "/sessions":
                        self._respond(200, state.log_in(self._read_json()))
                    elif method == "DELETE" and path == "/sessions":
                        state.log_out(auth)
                        self._respond(204, None)
                    elif method == "POST" and path == "/sessions/biometric/challenge":
                        self._respond(200, state.request_biometric_challenge(self._read_json()))
                    elif method == "POST" and path == "/sessions/biometric":
                        self._respond(200, state.log_in_biometrically(self._read_json()))
                    elif method == "GET" and path == "/presence":
                        door = query.get("door", [None])[0]
                        self._respond(200, state.get_presence(auth, door))
                    elif method == "POST" and path == "/access-requests":
                        code, data = state.send_request(auth, self._read_json())
                        self._respond(code, data)
                    elif method == "GET" and path.startswith("/access-requests/"):
                        self._respond(200, state.get_request(auth, path.rsplit("/", 1)[1]))
                    elif path.startswith("/_sim/") and method in ("GET", "POST"):
                        self._respond(200, state.control(path, self._read_json() if method == "POST" else {}))
                    else:
                        raise ApiError(404, "route not found")
            except ApiError as error:
                self._respond(error.status, {"error": error.message}, error.headers)

        def do_GET(self) -> None:  # noqa: N802 (name set by http.server)
            self._handle("GET")

        def do_POST(self) -> None:  # noqa: N802
            self._handle("POST")

        def do_DELETE(self) -> None:  # noqa: N802
            self._handle("DELETE")

    return HttpHandler


def create_server(state: MockState, host: str, port: int) -> ThreadingHTTPServer:
    return ThreadingHTTPServer((host, port), create_handler(state))


def main(arguments: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="Team 4 mock server (temporary)")
    parser.add_argument("--mode", choices=("central", "node"), default="central",
                        help="central = Alternative A; node = Alternative B")
    parser.add_argument("--door", choices=DOORS, help="door served by the node (only --mode node)")
    parser.add_argument("--host", default="127.0.0.1",
                        help="use 0.0.0.0 so the phone can reach it on the local network")
    parser.add_argument("--port", type=int, default=8000)
    parser.add_argument("--duration", type=float, default=1.5, help="seconds each operation takes")
    parser.add_argument("--cert", help="TLS certificate (PEM) to serve HTTPS")
    parser.add_argument("--key", help="TLS private key (PEM)")
    args = parser.parse_args(arguments)

    state = MockState(mode=args.mode, node_door=args.door, operation_duration=args.duration)
    server = create_server(state, args.host, args.port)
    scheme = "http"
    if args.cert and args.key:
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.minimum_version = ssl.TLSVersion.TLSv1_2
        context.load_cert_chain(args.cert, args.key)
        server.socket = context.wrap_socket(server.socket, server_side=True)
        scheme = "https"
    target = f"{args.door} door" if args.mode == "node" else "both doors (?door=)"
    print(f"Mock server on {scheme}://{args.host}:{args.port}/ — mode {args.mode}, {target}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nServer stopped.")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
