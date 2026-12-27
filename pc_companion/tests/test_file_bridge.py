"""اختبارات وحدة لخادم File & Media Bridge (pc_companion/file_bridge_server.py)."""

from __future__ import annotations

import json
import os
import sys
import tempfile
import unittest
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

PC_DIR = str(Path(__file__).resolve().parent.parent)
if PC_DIR not in sys.path:
    sys.path.insert(0, PC_DIR)

from file_bridge_server import (  # noqa: E402
    FileBridgeServer,
    PathSecurityError,
    parse_byte_range,
    resolve_safe_path,
    sanitize_filename,
)


def _build_multipart(field_name: str, filename: str, content: bytes, boundary: str = "----MezuTestBoundary") -> tuple[bytes, str]:
    parts = [
        f"--{boundary}\r\n".encode("utf-8"),
        f'Content-Disposition: form-data; name="{field_name}"; filename="{filename}"\r\n'.encode("utf-8"),
        b"Content-Type: application/octet-stream\r\n\r\n",
        content,
        f"\r\n--{boundary}--\r\n".encode("utf-8"),
    ]
    return b"".join(parts), f"multipart/form-data; boundary={boundary}"


class TestPathAndRangeHelpers(unittest.TestCase):
    def test_sanitize_filename_strips_traversal(self):
        self.assertEqual(sanitize_filename("../../evil.txt"), "evil.txt")
        self.assertEqual(sanitize_filename(r"C:\Windows\System32\cmd.exe"), "cmd.exe")
        with self.assertRaises(PathSecurityError):
            sanitize_filename("..")
        with self.assertRaises(PathSecurityError):
            sanitize_filename(".env")
        with self.assertRaises(PathSecurityError):
            sanitize_filename("upload.jks")

    def test_resolve_safe_path_blocks_traversal_and_symlink_escape(self):
        with tempfile.TemporaryDirectory() as root, tempfile.TemporaryDirectory() as outside:
            secret = os.path.join(outside, "secret.txt")
            with open(secret, "w", encoding="utf-8") as f:
                f.write("top secret")

            safe_file = os.path.join(root, "hello.txt")
            with open(safe_file, "w", encoding="utf-8") as f:
                f.write("ok")

            # Valid file
            self.assertEqual(
                resolve_safe_path(safe_file, [root], explicit_roots_mode=True),
                os.path.realpath(safe_file),
            )
            # Parent traversal
            with self.assertRaises(PathSecurityError):
                resolve_safe_path(os.path.join(root, "..", "etc", "passwd"), [root], explicit_roots_mode=True)
            # Outside root
            with self.assertRaises(PathSecurityError):
                resolve_safe_path(secret, [root], explicit_roots_mode=True)
            # Blocked sensitive filename inside root
            env_file = os.path.join(root, ".env")
            with open(env_file, "w", encoding="utf-8") as f:
                f.write("KEY=123")
            with self.assertRaises(PathSecurityError):
                resolve_safe_path(env_file, [root], explicit_roots_mode=True)
            # Symlink escape (on OSes supporting symlinks)
            try:
                link_path = os.path.join(root, "escape_link")
                os.symlink(secret, link_path)
                with self.assertRaises(PathSecurityError):
                    resolve_safe_path(link_path, [root], explicit_roots_mode=True)
            except (OSError, NotImplementedError):
                pass

    def test_parse_byte_range(self):
        self.assertEqual(parse_byte_range("bytes=0-9", 100), (0, 9))
        self.assertEqual(parse_byte_range("bytes=10-", 100), (10, 99))
        self.assertEqual(parse_byte_range("bytes=-10", 100), (90, 99))
        self.assertEqual(parse_byte_range("bytes=50-500", 100), (50, 99))
        self.assertIsNone(parse_byte_range("bytes=100-120", 100))
        self.assertIsNone(parse_byte_range("bytes=20-10", 100))
        self.assertIsNone(parse_byte_range("items=0-5", 100))


class TestFileBridgeServerEndpoints(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = os.path.realpath(self.tmp.name)
        self.sub = os.path.join(self.root, "Docs")
        os.makedirs(self.sub, exist_ok=True)
        self.sample_path = os.path.join(self.root, "sample.txt")
        self.sample_data = b"0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        with open(self.sample_path, "wb") as f:
            f.write(self.sample_data)

        self.server = FileBridgeServer(
            host="127.0.0.1",
            port=0,  # ephemeral free port
            max_upload_bytes=1024 * 1024,
            allowed_roots=[self.root],
        )
        self.assertTrue(self.server.start())
        self.base = f"http://127.0.0.1:{self.server.bound_port}"

    def tearDown(self):
        self.server.stop()
        self.tmp.cleanup()

    def _get_json(self, path: str) -> tuple[int, dict]:
        try:
            with urllib.request.urlopen(self.base + path, timeout=5) as resp:
                return resp.status, json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as err:
            return err.code, json.loads(err.read().decode("utf-8"))

    def test_health_and_drives(self):
        code, data = self._get_json("/api/v1/health")
        self.assertEqual(code, 200)
        self.assertTrue(data["ok"])
        self.assertEqual(data["drives_count"], 1)

        code, drives_data = self._get_json("/api/v1/drives")
        self.assertEqual(code, 200)
        self.assertEqual(len(drives_data["drives"]), 1)
        d = drives_data["drives"][0]
        for key in ("id", "label", "mount_path", "total_bytes", "free_bytes", "filesystem"):
            self.assertIn(key, d)
        self.assertEqual(d["mount_path"], self.root)

    def test_list_and_stat_and_traversal_blocked(self):
        q = urllib.parse.urlencode({"path": self.root, "sort": "name", "order": "asc"})
        code, data = self._get_json(f"/api/v1/list?{q}")
        self.assertEqual(code, 200)
        names = [x["name"] for x in data["items"]]
        self.assertIn("Docs", names)
        self.assertIn("sample.txt", names)
        # Directory comes first
        self.assertTrue(data["items"][0]["is_dir"])

        qs = urllib.parse.urlencode({"path": self.sample_path})
        code, st = self._get_json(f"/api/v1/stat?{qs}")
        self.assertEqual(code, 200)
        self.assertEqual(st["item"]["size"], len(self.sample_data))

        qt = urllib.parse.urlencode({"path": f"{self.root}/../../etc/passwd"})
        code, err = self._get_json(f"/api/v1/list?{qt}")
        self.assertEqual(code, 403)
        self.assertFalse(err["ok"])

    def test_download_range_requests(self):
        q = urllib.parse.urlencode({"path": self.sample_path})
        url = f"{self.base}/api/v1/download?{q}"

        # Full download
        with urllib.request.urlopen(url, timeout=5) as resp:
            self.assertEqual(resp.status, 200)
            self.assertEqual(resp.headers.get("Accept-Ranges"), "bytes")
            self.assertEqual(resp.read(), self.sample_data)

        # Partial content 206 (middle)
        req = urllib.request.Request(url, headers={"Range": "bytes=10-15"})
        with urllib.request.urlopen(req, timeout=5) as resp:
            self.assertEqual(resp.status, 206)
            self.assertEqual(resp.headers.get("Content-Range"), f"bytes 10-15/{len(self.sample_data)}")
            self.assertEqual(resp.read(), self.sample_data[10:16])

        # Suffix range
        req = urllib.request.Request(url, headers={"Range": "bytes=-6"})
        with urllib.request.urlopen(req, timeout=5) as resp:
            self.assertEqual(resp.status, 206)
            self.assertEqual(resp.read(), self.sample_data[-6:])

        # Out-of-bounds range -> 416
        req = urllib.request.Request(url, headers={"Range": "bytes=999-1200"})
        with self.assertRaises(urllib.error.HTTPError) as ctx:
            urllib.request.urlopen(req, timeout=5)
        self.assertEqual(ctx.exception.code, 416)

    def test_upload_conflict_and_overwrite_and_mkdir(self):
        payload = b"hello from android phone!" * 500
        body, ctype = _build_multipart("file", "uploaded.bin", payload)
        q = urllib.parse.urlencode({"path": self.sub, "overwrite": "false"})
        req = urllib.request.Request(
            f"{self.base}/api/v1/upload?{q}",
            data=body,
            headers={"Content-Type": ctype, "Content-Length": str(len(body))},
            method="POST",
        )
        with urllib.request.urlopen(req, timeout=5) as resp:
            self.assertEqual(resp.status, 201)
            res = json.loads(resp.read().decode("utf-8"))
            self.assertEqual(res["item"]["name"], "uploaded.bin")
            self.assertEqual(res["item"]["size"], len(payload))

        # Second upload with overwrite=false -> 409 Conflict
        req2 = urllib.request.Request(
            f"{self.base}/api/v1/upload?{q}",
            data=body,
            headers={"Content-Type": ctype, "Content-Length": str(len(body))},
            method="POST",
        )
        with self.assertRaises(urllib.error.HTTPError) as ctx:
            urllib.request.urlopen(req2, timeout=5)
        self.assertEqual(ctx.exception.code, 409)

        # Upload with overwrite=true -> 201
        payload2 = b"overwritten content"
        body2, ctype2 = _build_multipart("file", "uploaded.bin", payload2)
        q_ow = urllib.parse.urlencode({"path": self.sub, "overwrite": "true"})
        req3 = urllib.request.Request(
            f"{self.base}/api/v1/upload?{q_ow}",
            data=body2,
            headers={"Content-Type": ctype2, "Content-Length": str(len(body2))},
            method="POST",
        )
        with urllib.request.urlopen(req3, timeout=5) as resp:
            self.assertEqual(resp.status, 201)
        with open(os.path.join(self.sub, "uploaded.bin"), "rb") as f:
            self.assertEqual(f.read(), payload2)

        # mkdir
        qm = urllib.parse.urlencode({"path": os.path.join(self.root, "NewFolder")})
        req_mk = urllib.request.Request(f"{self.base}/api/v1/mkdir?{qm}", data=b"", method="POST")
        with urllib.request.urlopen(req_mk, timeout=5) as resp:
            self.assertEqual(resp.status, 201)
        self.assertTrue(os.path.isdir(os.path.join(self.root, "NewFolder")))

        # Malicious upload filename gets sanitized safely into dest_dir
        body3, ctype3 = _build_multipart("file", "../../escaped.txt", b"safe")
        req4 = urllib.request.Request(
            f"{self.base}/api/v1/upload?{q}",
            data=body3,
            headers={"Content-Type": ctype3, "Content-Length": str(len(body3))},
            method="POST",
        )
        with urllib.request.urlopen(req4, timeout=5) as resp:
            self.assertEqual(resp.status, 201)
            res = json.loads(resp.read().decode("utf-8"))
            self.assertEqual(res["item"]["name"], "escaped.txt")
        self.assertTrue(os.path.isfile(os.path.join(self.sub, "escaped.txt")))


if __name__ == "__main__":
    unittest.main()
