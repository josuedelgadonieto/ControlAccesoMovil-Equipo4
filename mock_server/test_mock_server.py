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
        self.utc = datetime(2026, 12, 6, 12, 0, tzinfo=timezone.utc)

    def advance(self, seconds: float) -> None:
        self.seconds += seconds
        self.utc += timedelta(seconds=seconds)


class MockLogicTests(unittest.TestCase):
    def setUp(self) -> None:
        self.clock = FakeClock()
        self.state = MockState(
            operation_duration=2.0, clock=lambda: self.clock.seconds, utc_clock=lambda: self.clock.utc
        )

    def token(self, identifier: str = "1112") -> str:
        return self.state.log_in({"identifier": identifier})["sessionToken"]

    def access(self, token: str, door: str = "EXTERIOR", request_id: str | None = None) -> dict:
        return self.state.request_access(
            {"sessionToken": token, "door": door, "requestId": request_id or str(uuid.uuid4())}
        )

    def assertApiError(self, status: int, function, *args) -> ApiError:
        with self.assertRaises(ApiError) as context:
            function(*args)
        self.assertEqual(status, context.exception.status)
        return context.exception

    def test_login_with_identifier_only_returns_session_token(self) -> None:
        self.assertTrue(self.state.log_in({"identifier": "1111"})["sessionToken"])

    def test_login_rejects_unknown_inactive_blank_and_missing_identifier(self) -> None:
        self.assertApiError(401, self.state.log_in, {"identifier": "9999"})
        self.assertApiError(401, self.state.log_in, {"identifier": "1131"})
        self.assertApiError(401, self.state.log_in, {"identifier": "  "})
        self.assertApiError(422, self.state.log_in, {})

    def test_session_lasts_8_hours_then_access_returns_401(self) -> None:
        token = self.token()
        self.clock.advance(8 * 3600 + 1)
        self.assertApiError(401, self.access, token)

    def test_logout_ends_the_session(self) -> None:
        token = self.token()
        self.assertEqual({"status": "ok"}, self.state.log_out({"sessionToken": token}))
        self.assertApiError(401, self.access, token)

    def test_presence_per_door_and_invalid_door(self) -> None:
        self.state.control("/_sim/presence", {"door": "INTERIOR", "present": False})
        self.assertEqual({"door": "EXTERIOR", "present": True}, self.state.get_presence("EXTERIOR"))
        self.assertEqual({"door": "INTERIOR", "present": False}, self.state.get_presence("INTERIOR"))
        self.assertApiError(422, self.state.get_presence, "exterior")
        self.assertApiError(422, self.state.get_presence, None)

    def test_authorized_first_then_door_opened_after_the_node_ack(self) -> None:
        request_id = str(uuid.uuid4())
        self.assertEqual("authorized", self.access(self.token(), "INTERIOR", request_id)["result"])
        self.assertEqual("authorized", self.state.get_status(request_id)["result"])
        self.clock.advance(2)
        self.assertEqual(
            {"requestId": request_id, "door": "INTERIOR", "result": "door opened"},
            self.state.get_status(request_id),
        )

    def test_server_decides_permission_per_door(self) -> None:
        general = self.token("1111")
        self.assertEqual("authorized", self.access(general, "EXTERIOR")["result"])
        self.assertEqual("no permission", self.access(general, "INTERIOR")["result"])

    def test_interlock_blocks_while_the_other_door_is_open(self) -> None:
        self.state.control("/_sim/door", {"door": "EXTERIOR", "open": True})
        request_id = str(uuid.uuid4())
        self.access(self.token(), "INTERIOR", request_id)
        self.clock.advance(2)
        self.assertEqual("interlock blocked", self.state.get_status(request_id)["result"])

    def test_interlock_does_not_hide_missing_permission(self) -> None:
        self.state.control("/_sim/door", {"door": "EXTERIOR", "open": True})
        self.assertEqual("no permission", self.access(self.token("1111"), "INTERIOR")["result"])

    def test_node_reports_no_presence_when_nobody_is_at_the_door(self) -> None:
        self.state.control("/_sim/presence", {"door": "EXTERIOR", "present": False})
        request_id = str(uuid.uuid4())
        self.assertEqual("authorized", self.access(self.token(), "EXTERIOR", request_id)["result"])
        self.clock.advance(2)
        self.assertEqual("no presence", self.state.get_status(request_id)["result"])

    def test_offline_node_never_acks_and_presence_fails_closed(self) -> None:
        self.state.control("/_sim/node", {"online": False})
        request_id = str(uuid.uuid4())
        self.access(self.token(), "EXTERIOR", request_id)
        self.clock.advance(60)
        self.assertEqual("authorized", self.state.get_status(request_id)["result"])
        self.assertFalse(self.state.get_presence("EXTERIOR")["present"])

    def test_forced_results_apply_only_to_the_next_request(self) -> None:
        token = self.token()
        self.state.control("/_sim/result", {"result": "not recognized"})
        self.assertEqual("not recognized", self.access(token)["result"])
        self.assertEqual("authorized", self.access(token)["result"])
        self.state.control("/_sim/result", {"result": "opening failed"})
        request_id = str(uuid.uuid4())
        self.assertEqual("authorized", self.access(token, request_id=request_id)["result"])
        self.clock.advance(2)
        self.assertEqual("opening failed", self.state.get_status(request_id)["result"])
        self.state.control("/_sim/result", {"result": "alarm active"})
        request_id = str(uuid.uuid4())
        self.access(token, request_id=request_id)
        self.clock.advance(2)
        self.assertEqual("alarm active", self.state.get_status(request_id)["result"])
        self.assertApiError(422, self.state.control, "/_sim/result", {"result": "authorized"})

    def test_same_request_id_is_idempotent_and_cannot_be_reused(self) -> None:
        token = self.token()
        request_id = str(uuid.uuid4())
        first = self.access(token, "EXTERIOR", request_id)
        self.assertEqual(first, self.access(token, "EXTERIOR", request_id))
        self.assertApiError(400, self.access, token, "INTERIOR", request_id)
        self.assertApiError(400, self.access, self.token("1113"), "EXTERIOR", request_id)

    def test_invalid_access_requests(self) -> None:
        token = self.token()
        self.assertApiError(400, self.access, token, "exterior")
        self.assertApiError(400, self.state.request_access, {"sessionToken": token, "door": "EXTERIOR", "requestId": " "})
        self.assertApiError(422, self.state.request_access, {"sessionToken": token, "door": "EXTERIOR"})
        self.assertApiError(401, self.access, "unknown-token")
        self.assertApiError(404, self.state.get_status, str(uuid.uuid4()))

    def test_forced_503_failures(self) -> None:
        token = self.token()
        self.state.control("/_sim/failure", {"endpoint": "access", "times": 2})
        self.assertApiError(503, self.access, token)
        self.assertApiError(503, self.access, token)
        self.assertEqual("authorized", self.access(token)["result"])
        self.state.control("/_sim/failure", {"endpoint": "login"})
        self.assertApiError(503, self.state.log_in, {"identifier": "1111"})
        self.assertApiError(422, self.state.control, "/_sim/failure", {"endpoint": "unknown"})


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

    def call(self, method: str, path: str, body: dict | None = None):
        data = None if body is None else json.dumps(body).encode()
        request = Request(self.base + path, data=data, method=method)
        if data is not None:
            request.add_header("Content-Type", "application/json")
        try:
            with urlopen(request, timeout=5) as response:
                return response.status, json.loads(response.read().decode())
        except HTTPError as error:
            return error.code, json.loads(error.read().decode() or "null")

    def test_full_access_flow(self) -> None:
        code, login = self.call("POST", "/auth/login", {"identifier": "1112"})
        self.assertEqual(200, code)
        token = login["sessionToken"]
        self.assertEqual((200, {"door": "INTERIOR", "present": True}), self.call("GET", "/presence?door=INTERIOR"))
        request_id = str(uuid.uuid4())
        code, data = self.call("POST", "/access/mobile", {"sessionToken": token, "door": "INTERIOR", "requestId": request_id})
        self.assertEqual((200, "authorized"), (code, data["result"]))
        result = data
        for _ in range(50):
            _, result = self.call("GET", f"/access/mobile/{request_id}")
            if result["result"] != "authorized":
                break
            threading.Event().wait(0.02)
        self.assertEqual("door opened", result["result"])
        self.assertEqual((200, {"status": "ok"}), self.call("POST", "/auth/logout", {"sessionToken": token}))
        code, error = self.call("POST", "/access/mobile", {"sessionToken": token, "door": "INTERIOR", "requestId": str(uuid.uuid4())})
        self.assertEqual(401, code)
        self.assertIn("detail", error)

    def test_http_errors_use_fastapi_detail(self) -> None:
        self.assertEqual(401, self.call("POST", "/auth/login", {"identifier": "9999"})[0])
        self.assertEqual(404, self.call("GET", f"/access/mobile/{uuid.uuid4()}")[0])
        self.assertEqual(404, self.call("GET", "/does-not-exist")[0])
        request = Request(self.base + "/auth/login", data=b"{not json", method="POST")
        with self.assertRaises(HTTPError) as context:
            urlopen(request, timeout=5)
        self.assertEqual(422, context.exception.code)

    def test_operator_control_changes_presence(self) -> None:
        self.call("POST", "/_sim/presence", {"door": "EXTERIOR", "present": False})
        self.assertEqual({"door": "EXTERIOR", "present": False}, self.call("GET", "/presence?door=EXTERIOR")[1])
        self.assertFalse(self.call("GET", "/_sim/state")[1]["presence"]["EXTERIOR"])


if __name__ == "__main__":
    unittest.main()
