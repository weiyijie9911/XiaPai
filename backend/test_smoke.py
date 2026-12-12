import io
import os
from unittest.mock import patch
from urllib.error import URLError
import json
import socket
import threading
import time
import unittest
from urllib.error import HTTPError
from urllib.request import Request, ProxyHandler, build_opener

from PIL import Image
import uvicorn
from app import app, CATALOG, Guidance, demo, normalize_photo


class SceneSmokeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.socket = socket.socket()
        cls.socket.bind(("127.0.0.1", 0))
        cls.base = f"http://127.0.0.1:{cls.socket.getsockname()[1]}"
        cls.server = uvicorn.Server(uvicorn.Config(app, log_level="error"))
        cls.thread = threading.Thread(target=cls.server.run, kwargs={"sockets": [cls.socket]}, daemon=True)
        cls.thread.start()
        for _ in range(100):
            if cls.server.started:
                return
            time.sleep(0.02)
        raise RuntimeError("loopback server did not start")

    @classmethod
    def tearDownClass(cls):
        cls.server.should_exit = True
        cls.thread.join(timeout=3)
        cls.socket.close()

    def setUp(self):
        env = patch.dict(os.environ, {"XIAPAI_VISION_MODE": "mock", "XIAPAI_ACCESS_TOKEN": "",
                                     "XIAPAI_MOCK_DELAY": "0", "XIAPAI_MOCK_ERROR": ""})
        env.start()
        self.addCleanup(env.stop)
        buf = io.BytesIO()
        Image.new("RGB", (96, 64), "white").save(buf, format="JPEG")
        self.jpeg = buf.getvalue()

    def request(self, path, body=None, mime=None, **headers):
        if mime:
            headers["Content-Type"] = mime
        req = Request(self.base + path, data=body, headers=headers)
        with build_opener(ProxyHandler({})).open(req, timeout=3) as result:
            return json.load(result)

    def test_health(self):
        self.assertEqual(self.request("/healthz"), {"status": "ok"})

    def test_png_result_is_explicitly_mock(self):
        buf = io.BytesIO()
        Image.new("RGB", (96, 64), "white").save(buf, format="PNG")
        output = self.request("/v1/scene/analyze", buf.getvalue(), "image/png")
        self.assertEqual(output["source"], "mock")
        self.assertIn(output["recommended_zoom"], [0.6, 1, 2, 3.5])
        self.assertEqual(len(output["subject_box_2d"]), 4)
        self.assertIsInstance(output["distractions"], list)

    def test_v2_and_v1(self):
        legacy = self.request("/v1/scene/analyze", self.jpeg, "image/jpeg")
        self.assertEqual(legacy["subject_box_2d"], [320, 180, 680, 920])
        data = self.request("/v2/scene/analyze", self.jpeg, "image/jpeg")
        self.assertEqual(data["version"], 2)
        self.assertEqual(data["source"], "mock")
        self.assertEqual(data["subject_box_2d"], [.32, .18, .68, .92])
        self.assertEqual(data["distractions"][0]["box_2d"], [.77, .30, .94, .55])
        self.assertEqual(data["action_cue"], CATALOG["hall_turn"]["cue"])
        self.assertEqual(data["matched_pose_id"], "hall_turn")

    def test_orientation_and_exif(self):
        image = Image.new("RGB", (2000, 1000))
        exif = image.getexif()
        exif[274], exif[270] = 6, "private"
        raw = io.BytesIO()
        image.save(raw, "JPEG", exif=exif)
        with Image.open(io.BytesIO(normalize_photo(raw.getvalue()))) as out:
            self.assertEqual(out.size, (800, 1600))
            self.assertFalse(out.getexif())

    def assert_status(self, expected, **headers):
        with self.assertRaises(HTTPError) as err:
            self.request("/v2/scene/analyze", self.jpeg, "image/jpeg", **headers)
        self.assertEqual(err.exception.code, expected)
        self.assertIn("detail", json.load(err.exception))

    def test_mock_controls(self):
        os.environ["XIAPAI_MOCK_DELAY"] = "0.08"
        start = time.monotonic()
        self.request("/v2/scene/analyze", self.jpeg, "image/jpeg")
        self.assertGreaterEqual(time.monotonic() - start, 0.075)
        os.environ["XIAPAI_MOCK_DELAY"] = "0"
        for status in (429, 502, 503, 504):
            os.environ["XIAPAI_MOCK_ERROR"] = str(status)
            self.assert_status(status)

    def test_provider_coordinates_and_non_json(self):
        for invalid in ("<html>", "", "null", "[]"):
            with self.assertRaises(ValueError):
                Guidance.model_validate_json(invalid)
        for box in ((-1, 1, 3, 4), (0, 0, 0, 3), (0, 1, 10, 0), (0, 1, 4000, 10)):
            data = demo().model_dump()
            data["subject_box_2d"] = box
            with self.assertRaises(ValueError):
                Guidance.model_validate(data)
            data = demo().model_dump()
            data["distractions"][0]["box_2d"] = box
            with self.assertRaises(ValueError):
                Guidance.model_validate(data)

    @patch("app.call_qwen")
    def test_real_source_guard_and_invalid_endpoint(self, provider):
        os.environ.update(XIAPAI_VISION_MODE="qwen", XIAPAI_ACCESS_TOKEN="test",
                          DASHSCOPE_BASE_URL="https://example.invalid", DASHSCOPE_API_KEY="dummy")
        self.assert_status(401)
        self.assert_status(409, Authorization="Bearer test")
        self.assert_status(503, Authorization="Bearer test", **{"X-XiaPai-Source": "qwen"})
        provider.assert_not_called()

    @patch("app.call_qwen")
    def test_stubbed_provider_errors(self, provider):
        os.environ.update(XIAPAI_VISION_MODE="qwen", XIAPAI_ACCESS_TOKEN="test",
                          DASHSCOPE_BASE_URL="https://dashscope.aliyuncs.com/compatible-mode/v1",
                          DASHSCOPE_API_KEY="dummy")
        headers = {"X-XiaPai-Source": "qwen", "Authorization": "Bearer test"}
        for bad in ("does_not_exist", None):
            provider.return_value = demo().model_copy(update={"matched_pose_id": bad})
            self.assert_status(502, **headers)
        for error, expected in ((ValueError(), 502), (TimeoutError(), 504),
                                (URLError(TimeoutError()), 504),
                                (HTTPError("", 429, "limit", {}, None), 429)):
            provider.side_effect = error
            self.assert_status(expected, **headers)
        provider.side_effect = None
        provider.return_value = demo()
        data = self.request("/v2/scene/analyze", self.jpeg, "image/jpeg", **headers)
        self.assertEqual(data["source"], "qwen")
        self.assertEqual(data["matched_pose_id"], "hall_turn")

    def test_malformed_image(self):
        with self.assertRaises(HTTPError) as err:
            self.request("/v1/scene/analyze", b"bad", "image/jpeg")
        self.assertEqual(err.exception.code, 422)

    def test_unsupported_image(self):
        with self.assertRaises(HTTPError) as err:
            self.request("/v1/scene/analyze", b"bad", "application/json")
        self.assertEqual(err.exception.code, 415)

    def test_size_limit(self):
        with self.assertRaises(HTTPError) as err:
            self.request("/v1/scene/analyze", b"x" * (8 * 1024 * 1024 + 1), "image/png")
        self.assertEqual(err.exception.code, 413)


if __name__ == "__main__":
    unittest.main()
