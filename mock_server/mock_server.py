"""External mock of Team 3's central server, to test the mobile app without it (issue #40).

It follows the mobile routes of Gowrgie/CentralServerInformationManagement (CSIM-19),
as agreed in ``docs/integration_proposal.md``:

* ``POST /auth/login {identifier}`` → ``{sessionToken}``
* ``POST /auth/logout {sessionToken}`` → ``{status}``
* ``GET /presence?door=EXTERIOR|INTERIOR`` → ``{door, present}``
* ``POST /access/mobile {sessionToken, door, requestId}`` → ``{requestId, door, result}``
* ``GET /access/mobile/{requestId}`` → ``{requestId, door, result}``

The server decides (``authorized``, ``no permission``, ``not recognized``, ``system error``).
After ``authorized`` the mock plays the door node (Team 2): after ``--duration`` seconds it
"acks" the physical outcome (``door opened``, ``interlock blocked``, ``alarm active``,
``opening failed``, ``no presence``) and the status route returns it. Errors use FastAPI's shape: ``{"detail": ...}``.

All permission logic lives here, on the server side. The mobile app never decides
permissions. This file is temporary: it is removed at final integration (see
``mock_server/README.md``).

Uses only the Python 3.10+ standard library.
"""
from __future__ import annotations

import argparse
import json
import secrets
import ssl
import threading
import time
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Callable
from urllib.parse import parse_qs, unquote, urlparse

DOORS = ("EXTERIOR", "INTERIOR")
AUTHORIZED = "authorized"
DECISIONS = (AUTHORIZED, "no permission", "not recognized", "system error")
PHYSICAL_RESULTS = ("door opened", "interlock blocked", "alarm active", "opening failed", "no presence")
SESSION_DURATION = timedelta(hours=8)
FAILURE_ENDPOINTS = ("login", "presence", "access", "status")


class ApiError(Exception):
    """Error response: HTTP status and the ``detail`` message, as FastAPI returns it."""

    def __init__(self, status: int, detail: str):
        super().__init__(detail)
        self.status = status
        self.detail = detail


@dataclass(frozen=True)
class MockUser:
    identifier: str
    name: str
    permissions: frozenset[str]
    active: bool = True


@dataclass
class MockSession:
    identifier: str
    expires_at: datetime


@dataclass
class MockAttempt:
    request_id: str
    identifier: str
    door: str
    decision: str
    outcome: str | None = None   # physical result the node will ack
    ack_at: float | None = None  # None: the node never acks (offline)

    def result(self, now: float) -> str:
        if self.decision == AUTHORIZED and self.ack_at is not None and now >= self.ack_at:
            return self.outcome
        return self.decision

    def to_json(self, now: float) -> dict:
        return {"requestId": self.request_id, "door": self.door, "result": self.result(now)}


def default_users() -> dict[str, MockUser]:
    """Test users. Door permissions are decided by the server."""
    users = [
        MockUser("1111", "General user", frozenset({"EXTERIOR"})),
        MockUser("1112", "Technician", frozenset(DOORS)),
        MockUser("1113", "Administrator", frozenset(DOORS)),
        MockUser("1121", "User without permissions", frozenset()),
        MockUser("1131", "Inactive account", frozenset(DOORS), active=False),
    ]
    return {u.identifier: u for u in users}


def _require_string(body: dict, name: str) -> str:
    """Like FastAPI/pydantic: a missing or non-string field is a 422."""
    value = body.get(name)
    if not isinstance(value, str):
        raise ApiError(422, f"field required: {name}")
    return value


@dataclass
class MockState:
    """State and rules of the simulated system, independent of HTTP so it can be tested."""

    operation_duration: float = 1.5
    clock: Callable[[], float] = time.monotonic
    utc_clock: Callable[[], datetime] = lambda: datetime.now(timezone.utc)
    users: dict[str, MockUser] = field(default_factory=default_users)
    presence: dict[str, bool] = field(default_factory=lambda: {d: True for d in DOORS})
    # Physical state of each door, to simulate Team 1's interlock.
    open_doors: dict[str, bool] = field(default_factory=lambda: {d: False for d in DOORS})
    node_online: bool = True
    sessions: dict[str, MockSession] = field(default_factory=dict)
    attempts: dict[str, MockAttempt] = field(default_factory=dict)
    failures: dict[str, int] = field(default_factory=dict)
    forced_result: str | None = None
    lock: threading.Lock = field(default_factory=threading.Lock)

    # --- Forced failures -------------------------------------------------------------

    def apply_forced_failure(self, endpoint: str) -> None:
        times = self.failures.get(endpoint, 0)
        if times <= 0:
            return
        if times == 1:
            del self.failures[endpoint]
        else:
            self.failures[endpoint] = times - 1
        raise ApiError(503, "The server could not process the request; retry.")

    # --- Sessions --------------------------------------------------------------------

    def log_in(self, body: dict) -> dict:
        identifier = _require_string(body, "identifier")
        self.apply_forced_failure("login")
        if not identifier.strip():
            raise ApiError(401, "identifier is required.")
        user = self.users.get(identifier)
        if user is None:
            raise ApiError(401, "Unknown user.")
        if not user.active:
            raise ApiError(401, "User is deactivated.")
        token = secrets.token_urlsafe(32)
        self.sessions[token] = MockSession(identifier, self.utc_clock() + SESSION_DURATION)
        return {"sessionToken": token}

    def log_out(self, body: dict) -> dict:
        self.sessions.pop(_require_string(body, "sessionToken"), None)
        return {"status": "ok"}

    def _resolve_session(self, token: str) -> MockUser | None:
        session = self.sessions.get(token)
        if session is None:
            return None
        user = self.users.get(session.identifier)
        if session.expires_at <= self.utc_clock() or user is None or not user.active:
            del self.sessions[token]
            return None
        return user

    # --- Presence and access ------------------------------------------------------------

    def get_presence(self, door: str | None) -> dict:
        if door is None:
            raise ApiError(422, "field required: door")
        if door not in DOORS:
            raise ApiError(422, "door debe ser EXTERIOR o INTERIOR.")
        self.apply_forced_failure("presence")
        # Without node reports, Team 3 falls back to false (fails closed).
        return {"door": door, "present": self.node_online and self.presence[door]}

    def _decide(self, user: MockUser, door: str) -> tuple[str, str | None]:
        """Returns (server decision, physical outcome the node will report)."""
        forced, self.forced_result = self.forced_result, None
        if forced in DECISIONS and forced != AUTHORIZED:
            return forced, None
        if forced is None and door not in user.permissions:
            return "no permission", None
        if forced in PHYSICAL_RESULTS:
            return AUTHORIZED, forced
        # What Team 2's node would report after checking Team 1's rules.
        other = next(d for d in DOORS if d != door)
        if self.open_doors[other]:
            return AUTHORIZED, "interlock blocked"
        if not self.presence[door]:
            return AUTHORIZED, "no presence"
        return AUTHORIZED, "door opened"

    def request_access(self, body: dict) -> dict:
        token = _require_string(body, "sessionToken")
        door = _require_string(body, "door")
        request_id = _require_string(body, "requestId")
        if door not in DOORS:
            raise ApiError(400, "door must be EXTERIOR or INTERIOR.")
        if not request_id.strip():
            raise ApiError(400, "requestId is required.")
        if not token.strip():
            raise ApiError(400, "sessionToken is required.")
        user = self._resolve_session(token)
        if user is None:
            raise ApiError(401, "Session is missing, unknown, or expired.")
        self.apply_forced_failure("access")
        now = self.clock()
        existing = self.attempts.get(request_id)
        if existing is not None:
            # The same request retried by the app: same answer, no second open order.
            if existing.identifier != user.identifier or existing.door != door:
                raise ApiError(400, f"requestId {request_id!r} was already used for a different request.")
            return {"requestId": request_id, "door": door, "result": existing.decision}
        decision, outcome = self._decide(user, door)
        attempt = MockAttempt(request_id, user.identifier, door, decision)
        if decision == AUTHORIZED:
            attempt.outcome = outcome
            attempt.ack_at = now + self.operation_duration if self.node_online else None
        self.attempts[request_id] = attempt
        # POST returns only the decision; the physical result comes later by status.
        return {"requestId": request_id, "door": door, "result": decision}

    def get_status(self, request_id: str) -> dict:
        self.apply_forced_failure("status")
        attempt = self.attempts.get(request_id)
        if attempt is None:
            raise ApiError(404, "requestId desconocido.")
        return attempt.to_json(self.clock())

    # --- Operator control (/_sim) -------------------------------------------------------

    @staticmethod
    def _door(body: dict) -> str:
        door = body.get("door")
        if door not in DOORS:
            raise ApiError(422, "door must be EXTERIOR or INTERIOR")
        return door

    @staticmethod
    def _bool(body: dict, name: str) -> bool:
        if not isinstance(body.get(name), bool):
            raise ApiError(422, f"{name} must be true or false")
        return body[name]

    def control(self, path: str, body: dict) -> dict:
        if path == "/_sim/presence":
            door = self._door(body)
            self.presence[door] = self._bool(body, "present")
        elif path == "/_sim/door":
            door = self._door(body)
            self.open_doors[door] = self._bool(body, "open")
        elif path == "/_sim/node":
            self.node_online = self._bool(body, "online")
        elif path == "/_sim/result":
            result = body.get("result")
            if result not in DECISIONS + PHYSICAL_RESULTS or result == AUTHORIZED:
                allowed = ", ".join(r for r in DECISIONS + PHYSICAL_RESULTS if r != AUTHORIZED)
                raise ApiError(422, f"result must be one of {allowed}")
            self.forced_result = result
        elif path == "/_sim/failure":
            endpoint = body.get("endpoint")
            if endpoint not in FAILURE_ENDPOINTS:
                raise ApiError(422, f"endpoint must be one of {', '.join(FAILURE_ENDPOINTS)}")
            self.failures[endpoint] = int(body.get("times", 1))
        elif path != "/_sim/state":
            raise ApiError(404, "unknown control route")
        return {
            "presence": self.presence,
            "open_doors": self.open_doors,
            "node_online": self.node_online,
            "forced_result": self.forced_result,
            "failures": self.failures,
        }


def create_handler(state: MockState) -> type[BaseHTTPRequestHandler]:
    """Translates HTTP into calls on ``MockState``."""

    class HttpHandler(BaseHTTPRequestHandler):
        server_version = "Team4MockServer/2.0"

        def log_message(self, format: str, *args) -> None:  # noqa: A002 (name set by http.server)
            print(f"[{self.log_date_time_string()}] {format % args}")

        def _respond(self, code: int, data: dict) -> None:
            body = json.dumps(data, ensure_ascii=False).encode("utf-8")
            self.send_response(code)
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
            try:
                with state.lock:
                    if method == "POST" and path == "/auth/login":
                        self._respond(200, state.log_in(self._read_json()))
                    elif method == "POST" and path == "/auth/logout":
                        self._respond(200, state.log_out(self._read_json()))
                    elif method == "GET" and path == "/presence":
                        self._respond(200, state.get_presence(query.get("door", [None])[0]))
                    elif method == "POST" and path == "/access/mobile":
                        self._respond(200, state.request_access(self._read_json()))
                    elif method == "GET" and path.startswith("/access/mobile/"):
                        self._respond(200, state.get_status(unquote(path.rsplit("/", 1)[1])))
                    elif path.startswith("/_sim/") and method in ("GET", "POST"):
                        self._respond(200, state.control(path, self._read_json() if method == "POST" else {}))
                    else:
                        raise ApiError(404, "Not Found")
            except ApiError as error:
                self._respond(error.status, {"detail": error.detail})

        def do_GET(self) -> None:  # noqa: N802 (name set by http.server)
            self._handle("GET")

        def do_POST(self) -> None:  # noqa: N802
            self._handle("POST")

    return HttpHandler


def create_server(state: MockState, host: str, port: int) -> ThreadingHTTPServer:
    return ThreadingHTTPServer((host, port), create_handler(state))


def main(arguments: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="Team 4 mock of Team 3's central server (temporary)")
    parser.add_argument("--host", default="127.0.0.1",
                        help="use 0.0.0.0 so the phone can reach it on the local network")
    parser.add_argument("--port", type=int, default=8000)
    parser.add_argument("--duration", type=float, default=1.5,
                        help="seconds the simulated node takes to ack the physical result")
    parser.add_argument("--cert", help="TLS certificate (PEM) to serve HTTPS")
    parser.add_argument("--key", help="TLS private key (PEM)")
    args = parser.parse_args(arguments)

    state = MockState(operation_duration=args.duration)
    server = create_server(state, args.host, args.port)
    scheme = "http"
    if args.cert and args.key:
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.minimum_version = ssl.TLSVersion.TLSv1_2
        context.load_cert_chain(args.cert, args.key)
        server.socket = context.wrap_socket(server.socket, server_side=True)
        scheme = "https"
    print(f"Mock of Team 3's server on {scheme}://{args.host}:{args.port}/")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nServer stopped.")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
