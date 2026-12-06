"""Mock server tests: ``python -m unittest discover -s mock_server -v``."""
from __future__ import annotations

import json
import threading
import unittest
import uuid
from datetime import datetime, timedelta, timezone
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from mock_server import ApiError, MockState, create_server


class FakeClock:
    def __init__(self) -> None:
        self.seconds = 1000.0
        self.utc = datetime(2026, 12, 1, 12, 0, tzinfo=timezone.utc)

    def advance(self, seconds: float) -> None:
        self.seconds += seconds
        self.utc += timedelta(seconds=seconds)


def create_state(clock: FakeClock, **kwargs) -> MockState:
    return MockState(clock=lambda: clock.seconds, utc_clock=lambda: clock.utc, **kwargs)


class MockLogicTests(unittest.TestCase):
    def setUp(self) -> None:
        self.clock = FakeClock()
        self.state = create_state(self.clock, operation_duration=2.0)

    def bearer(self, identifier: str = "1111", password: str = "123123") -> str:
        return "Bearer " + self.state.log_in({"identificador": identifier, "clave": password})["token"]

    def assertApiError(self, status: int, function, *args) -> ApiError:
        with self.assertRaises(ApiError) as context:
            function(*args)
        self.assertEqual(status, context.exception.status)
        return context.exception

    def test_valid_login_returns_token_expiring_in_10_minutes(self) -> None:
        session = self.state.log_in({"identificador": "1111", "clave": "123123"})
        self.assertTrue(session["token"])
        self.assertEqual("2026-12-01T12:10:00Z", session["expira"])

    def test_login_rejects_wrong_password_inactive_account_and_missing_data(self) -> None:
        self.assertApiError(401, self.state.log_in, {"identificador": "1111", "clave": "000000"})
        self.assertApiError(401, self.state.log_in, {"identificador": "1131", "clave": "000000"})
        self.assertApiError(422, self.state.log_in, {"identificador": "1111"})

    def test_login_with_biometric_key_returns_credential(self) -> None:
        session = self.state.log_in(
            {"identificador": "1111", "clave": "123123", "biometric_public_key": "AAAA"}
        )
        self.assertEqual(32, len(session["biometric_credential_id"]))

    def test_expired_session_returns_401_with_www_authenticate(self) -> None:
        auth = self.bearer()
        self.clock.advance(601)
        error = self.assertApiError(401, self.state.get_presence, auth, "exterior")
        self.assertEqual("Bearer", error.headers["WWW-Authenticate"])

    def test_central_requires_valid_door(self) -> None:
        auth = self.bearer()
        self.assertApiError(422, self.state.get_presence, auth, None)
        self.assertApiError(422, self.state.get_presence, auth, "warehouse")
        self.assertEqual({"present": True}, self.state.get_presence(auth, "INTERIOR"))

    def test_presence_is_independent_per_door(self) -> None:
        auth = self.bearer()
        self.state.control("/_sim/presence", {"door": "interior", "present": False})
        self.assertTrue(self.state.get_presence(auth, "exterior")["present"])
        self.assertFalse(self.state.get_presence(auth, "interior")["present"])

    def test_without_presence_the_request_is_rejected_with_403(self) -> None:
        auth = self.bearer()
        self.state.control("/_sim/presence", {"door": "exterior", "present": False})
        self.assertApiError(403, self.state.send_request, auth,
                            {"request_id": str(uuid.uuid4()), "door": "exterior"})

    def test_server_decides_permission_per_door(self) -> None:
        general = self.bearer("1111", "123123")
        exterior = str(uuid.uuid4())
        interior = str(uuid.uuid4())
        self.state.send_request(general, {"request_id": exterior, "door": "exterior"})
        self.state.send_request(general, {"request_id": interior, "door": "interior"})
        self.clock.advance(10)
        self.assertEqual("autorizado", self.state.get_request(general, exterior)["result"])
        self.assertEqual("sin_permiso", self.state.get_request(general, interior)["result"])

    def test_state_cycle_pending_complete_and_busy_while_queued(self) -> None:
        auth = self.bearer("1112", "112233")
        first, second = str(uuid.uuid4()), str(uuid.uuid4())
        code, data = self.state.send_request(auth, {"request_id": first, "door": "exterior"})
        self.assertEqual((202, "pending", None), (code, data["state"], data["result"]))
        _, data = self.state.send_request(auth, {"request_id": second, "door": "interior"})
        self.assertEqual("busy", data["state"])
        self.clock.advance(2.5)
        self.assertEqual("complete", self.state.get_request(auth, first)["state"])
        self.assertEqual("pending", self.state.get_request(auth, second)["state"])
        self.clock.advance(2)
        self.assertEqual("autorizado", self.state.get_request(auth, second)["result"])

    def test_request_waiting_more_than_10_seconds_expires(self) -> None:
        self.state.operation_duration = 11
        auth = self.bearer("1112", "112233")
        self.state.send_request(auth, {"request_id": str(uuid.uuid4()), "door": "exterior"})
        late = str(uuid.uuid4())
        self.state.send_request(auth, {"request_id": late, "door": "exterior"})
        self.clock.advance(10.5)
        self.assertEqual({"request_id": late, "state": "expired", "result": None},
                         self.state.get_request(auth, late))

    def test_repeated_uuid_gives_409_and_from_another_session_403(self) -> None:
        auth, other = self.bearer(), self.bearer("1112", "112233")
        request_id = str(uuid.uuid4())
        self.state.send_request(auth, {"request_id": request_id, "door": "exterior"})
        code, data = self.state.send_request(auth, {"request_id": request_id, "door": "exterior"})
        self.assertEqual((409, request_id), (code, data["request_id"]))
        self.assertApiError(403, self.state.send_request, other, {"request_id": request_id, "door": "exterior"})
        self.assertApiError(403, self.state.get_request, other, request_id)

    def test_invalid_uuid_gives_422_and_unknown_gives_404(self) -> None:
        auth = self.bearer()
        self.assertApiError(422, self.state.send_request, auth, {"request_id": "abc", "door": "exterior"})
        self.assertApiError(404, self.state.get_request, auth, str(uuid.uuid4()))

    def test_forced_failures_429_with_retry_after_and_503(self) -> None:
        auth = self.bearer()
        self.state.control("/_sim/failure", {"endpoint": "presence", "status": 429, "retry_after": 3})
        error = self.assertApiError(429, self.state.get_presence, auth, "exterior")
        self.assertEqual("3", error.headers["Retry-After"])
        self.assertTrue(self.state.get_presence(auth, "exterior")["present"])
        self.state.control("/_sim/failure", {"endpoint": "access-requests", "status": 503})
        self.assertApiError(503, self.state.send_request, auth,
                            {"request_id": str(uuid.uuid4()), "door": "exterior"})

    def test_forced_result_applies_only_to_the_next_request(self) -> None:
        auth = self.bearer()
        self.state.control("/_sim/result", {"result": "no_reconocido"})
        forced, normal = str(uuid.uuid4()), str(uuid.uuid4())
        self.state.send_request(auth, {"request_id": forced, "door": "exterior"})
        self.state.send_request(auth, {"request_id": normal, "door": "exterior"})
        self.clock.advance(10)
        self.assertEqual("no_reconocido", self.state.get_request(auth, forced)["result"])
        self.assertEqual("autorizado", self.state.get_request(auth, normal)["result"])

    def test_interlock_blocks_while_the_other_door_is_open(self) -> None:
        auth = self.bearer("1112", "112233")  # permission on both doors
        self.state.control("/_sim/door", {"door": "exterior", "open": True})
        blocked = str(uuid.uuid4())
        self.state.send_request(auth, {"request_id": blocked, "door": "interior"})
        self.clock.advance(10)
        self.assertEqual("bloqueado_interbloqueo", self.state.get_request(auth, blocked)["result"])

        self.state.control("/_sim/door", {"door": "exterior", "open": False})
        free = str(uuid.uuid4())
        self.state.send_request(auth, {"request_id": free, "door": "interior"})
        self.clock.advance(10)
        self.assertEqual("autorizado", self.state.get_request(auth, free)["result"])

    def test_interlock_does_not_hide_missing_permission(self) -> None:
        auth = self.bearer("1111", "123123")
        self.state.control("/_sim/door", {"door": "exterior", "open": True})
        request_id = str(uuid.uuid4())
        self.state.send_request(auth, {"request_id": request_id, "door": "interior"})
        self.clock.advance(10)
        self.assertEqual("sin_permiso", self.state.get_request(auth, request_id)["result"])

    def test_physical_results_can_be_forced_and_invalid_door_gives_422(self) -> None:
        for result in ("bloqueado_interbloqueo", "sin_presencia", "falla_apertura"):
            self.assertEqual(result, self.state.control("/_sim/result", {"result": result})["forced_result"])
        self.assertApiError(422, self.state.control, "/_sim/door", {"door": "warehouse", "open": True})
        self.assertApiError(422, self.state.control, "/_sim/door", {"door": "exterior", "open": "yes"})

    def test_biometrics_not_available_in_mock_returns_503(self) -> None:
        challenge = self.state.request_biometric_challenge({"credential_id": "A" * 32})["challenge"]
        self.assertApiError(503, self.state.log_in_biometrically, {"challenge": challenge, "signature": "AA=="})
        self.assertApiError(422, self.state.request_biometric_challenge, {"credential_id": "short"})


class NodeModeTests(unittest.TestCase):
    def test_node_uses_its_door_and_rejects_the_other(self) -> None:
        clock = FakeClock()
        state = create_state(clock, mode="node", node_door="interior")
        auth = "Bearer " + state.log_in({"identificador": "1111", "clave": "123123"})["token"]
        self.assertEqual({"present": True}, state.get_presence(auth, None))
        with self.assertRaises(ApiError) as context:
            state.get_presence(auth, "exterior")
        self.assertEqual(422, context.exception.status)
        request_id = str(uuid.uuid4())
        state.send_request(auth, {"request_id": request_id})
        clock.advance(10)
        self.assertEqual("sin_permiso", state.get_request(auth, request_id)["result"])

    def test_node_without_door_does_not_start(self) -> None:
        with self.assertRaises(ValueError):
            MockState(mode="node")


class HttpTests(unittest.TestCase):
    """Full flow over real HTTP, as the app would do it."""

    def setUp(self) -> None:
        self.state = MockState(operation_duration=0.05)
        self.server = create_server(self.state, "127.0.0.1", 0)
        self.base = f"http://127.0.0.1:{self.server.server_address[1]}"
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()

    def tearDown(self) -> None:
        self.server.shutdown()
        self.server.server_close()

    def call(self, method: str, path: str, body: dict | None = None, token: str | None = None):
        data = None if body is None else json.dumps(body).encode()
        request = Request(self.base + path, data=data, method=method)
        if data is not None:
            request.add_header("Content-Type", "application/json")
        if token:
            request.add_header("Authorization", f"Bearer {token}")
        try:
            with urlopen(request, timeout=5) as response:
                text = response.read().decode()
                return response.status, json.loads(text) if text else None, response.headers
        except HTTPError as error:
            return error.code, json.loads(error.read().decode() or "null"), error.headers

    def test_full_access_flow(self) -> None:
        code, session, _ = self.call("POST", "/sessions", {"identificador": "1112", "clave": "112233"})
        self.assertEqual(200, code)
        token = session["token"]
        self.assertEqual((200, {"present": True}), self.call("GET", "/presence?door=interior", token=token)[:2])
        request_id = str(uuid.uuid4())
        code, data, _ = self.call("POST", "/access-requests", {"request_id": request_id, "door": "interior"}, token)
        self.assertEqual(202, code)
        result = data
        for _ in range(50):
            _, result, _ = self.call("GET", f"/access-requests/{request_id}", token=token)
            if result["state"] == "complete":
                break
            threading.Event().wait(0.02)
        self.assertEqual("autorizado", result["result"])
        self.assertEqual(204, self.call("DELETE", "/sessions", token=token)[0])
        self.assertEqual(401, self.call("GET", "/presence?door=interior", token=token)[0])

    def test_contract_http_errors(self) -> None:
        code, data, headers = self.call("GET", "/presence?door=exterior")
        self.assertEqual((401, "Bearer"), (code, headers["WWW-Authenticate"]))
        self.assertIn("error", data)
        self.assertEqual(404, self.call("GET", "/does-not-exist")[0])
        request = Request(self.base + "/sessions", data=b"{not json", method="POST")
        with self.assertRaises(HTTPError) as context:
            urlopen(request, timeout=5)
        self.assertEqual(422, context.exception.code)

    def test_operator_control_changes_presence(self) -> None:
        _, session, _ = self.call("POST", "/sessions", {"identificador": "1111", "clave": "123123"})
        self.call("POST", "/_sim/presence", {"door": "exterior", "present": False})
        self.assertEqual({"present": False}, self.call("GET", "/presence?door=exterior", token=session["token"])[1])
        self.assertFalse(self.call("GET", "/_sim/state")[1]["presence"]["exterior"])


if __name__ == "__main__":
    unittest.main()
