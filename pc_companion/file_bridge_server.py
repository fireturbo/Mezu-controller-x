"""
خادم File & Media Bridge الآمن لـ Mezu Controller X.
يعمل محلياً فقط على 127.0.0.1:28904 ليسمح للهاتف عبر نفق USB/ADB بـ:
  - استعراض وحدات التخزين المثبتة والمساحة الحرة/الكاملة
  - تصفح المجلدات والملفات مع الترتيب والتصفية
  - تنزيل وبث الملفات والوسائط مع دعم كامل لـ HTTP Range (206 Partial Content)
  - رفع الملفات من الهاتف إلى الكمبيوتر بالبث المباشر للقرص (دون تحميلها في الذاكرة)
  - إنشاء مجلدات جديدة داخل المسارات المصرح بها

الاعتمادات:
  - يعمل بمكتبة Python القياسية فقط (ThreadingHTTPServer) بدون تثبيت إلزامي لمكتبات خارجية.
  - يستخدم psutil اختيارياً إن كانت مثبّتة لاكتشاف أدق لوحدات التخزين.
"""

from __future__ import annotations

import ctypes
import email.parser
import json
import mimetypes
import os
import posixpath
import re
import shutil
import stat
import sys
import tempfile
import threading
import urllib.parse
from dataclasses import dataclass
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Callable, Dict, Iterable, List, Optional, Tuple

try:
    import psutil  # type: ignore
    HAS_PSUTIL = True
except Exception:
    psutil = None
    HAS_PSUTIL = False

SERVICE_NAME = "Mezu File & Media Bridge"
SERVICE_VERSION = "1.1.1"
DEFAULT_HOST = "127.0.0.1"
DEFAULT_PORT = 28904
DEFAULT_MAX_UPLOAD_BYTES = 2 * 1024 * 1024 * 1024  # 2 GiB
STREAM_CHUNK_SIZE = 64 * 1024  # 64 KiB
MIN_FREE_SPACE_RESERVE = 16 * 1024 * 1024  # 16 MiB safety headroom

# Extra MIME mappings for books and common media
_EXTRA_MIMES = {
    ".epub": "application/epub+zip",
    ".pdf": "application/pdf",
    ".mkv": "video/x-matroska",
    ".webm": "video/webm",
    ".mp4": "video/mp4",
    ".mov": "video/quicktime",
    ".m4a": "audio/mp4",
    ".flac": "audio/flac",
    ".opus": "audio/ogg",
    ".ogg": "audio/ogg",
    ".mp3": "audio/mpeg",
    ".wav": "audio/wav",
    ".webp": "image/webp",
    ".heic": "image/heic",
    ".heif": "image/heif",
    ".txt": "text/plain; charset=utf-8",
    ".md": "text/markdown; charset=utf-8",
    ".log": "text/plain; charset=utf-8",
    ".csv": "text/csv; charset=utf-8",
    ".json": "application/json; charset=utf-8",
}

_WINDOWS_RESERVED_NAMES = {
    "CON", "PRN", "AUX", "NUL",
    *(f"COM{i}" for i in range(1, 10)),
    *(f"LPT{i}" for i in range(1, 10)),
}

# System directories excluded from browsing/writing for safety
_BLOCKED_POSIX_PREFIXES = (
    "/proc",
    "/sys",
    "/dev",
    "/etc",
    "/boot",
    "/root",
    "/sbin",
    "/bin",
    "/lib",
    "/lib64",
    "/usr/bin",
    "/usr/sbin",
    "/usr/lib",
    "/var/log",
    "/var/run",
    "/var/lib",
    "/run",
    "/private/etc",
    "/private/var",
    "/System",
    "/Library",
    "/Applications",
)

_BLOCKED_WINDOWS_DIR_NAMES = (
    "windows",
    "system32",
    "syswow64",
    "program files",
    "program files (x86)",
    "programdata",
    "system volume information",
    "$recycle.bin",
    "recovery",
    "perflogs",
)

_BLOCKED_BASENAMES = {
    ".env",
    ".env.local",
    ".env.production",
    "id_rsa",
    "id_ed25519",
    "id_ecdsa",
    "id_dsa",
    "authorized_keys",
    "known_hosts",
    "passwd",
    "shadow",
    "sam",
    "security",
    "ntuser.dat",
    "settings.json",
    "debug.keystore",
    "my-upload-key.jks",
}

_BLOCKED_EXTENSIONS = {
    ".jks",
    ".keystore",
    ".pem",
    ".key",
    ".p12",
    ".pfx",
}

_BLOCKED_PATH_PARTS = {
    ".ssh",
    ".gnupg",
    ".aws",
    ".kube",
    "credentials",
    "keychains",
}


class PathSecurityError(ValueError):
    """Raised when a requested path violates confinement or safety rules."""


@dataclass
class DriveEntry:
    id: str
    label: str
    mount_path: str
    total_bytes: int
    free_bytes: int
    filesystem: str

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "label": self.label,
            "mount_path": self.mount_path,
            "total_bytes": self.total_bytes,
            "free_bytes": self.free_bytes,
            "filesystem": self.filesystem,
        }


def guess_mime_type(path: str) -> str:
    ext = os.path.splitext(path)[1].lower()
    if ext in _EXTRA_MIMES:
        return _EXTRA_MIMES[ext]
    mime, _ = mimetypes.guess_type(path)
    return mime or "application/octet-stream"


def _windows_volume_label(drive_root: str) -> str:
    if sys.platform != "win32":
        return ""
    try:
        buf = ctypes.create_unicode_buffer(256)
        fs_buf = ctypes.create_unicode_buffer(64)
        ok = ctypes.windll.kernel32.GetVolumeInformationW(
            ctypes.c_wchar_p(drive_root),
            buf,
            len(buf),
            None,
            None,
            None,
            fs_buf,
            len(fs_buf),
        )
        if ok:
            return buf.value.strip()
    except Exception:
        pass
    return ""


def _windows_drive_type(drive_root: str) -> int:
    # 2=Removable, 3=Fixed, 4=Network, 5=CDROM
    if sys.platform != "win32":
        return 0
    try:
        return int(ctypes.windll.kernel32.GetDriveTypeW(ctypes.c_wchar_p(drive_root)))
    except Exception:
        return 0


def _safe_disk_usage(path: str) -> Tuple[int, int]:
    try:
        usage = shutil.disk_usage(path)
        return int(usage.total), int(usage.free)
    except Exception:
        return 0, 0


def discover_drives(explicit_roots: Optional[List[str]] = None) -> List[DriveEntry]:
    """Discovers mounted storage drives safely across Windows, Linux, and macOS."""
    if explicit_roots is not None:
        result: List[DriveEntry] = []
        for idx, raw in enumerate(explicit_roots):
            real = os.path.realpath(raw)
            if not os.path.isdir(real):
                continue
            total, free = _safe_disk_usage(real)
            name = os.path.basename(real.rstrip("\\/")) or real
            result.append(
                DriveEntry(
                    id=f"root_{idx}",
                    label=name,
                    mount_path=real,
                    total_bytes=total,
                    free_bytes=free,
                    filesystem="local",
                )
            )
        return result

    drives: List[DriveEntry] = []
    seen: set[str] = set()

    def add_drive(drive_id: str, label: str, mount_path: str, fs: str) -> None:
        real = os.path.realpath(mount_path)
        norm_key = os.path.normcase(real)
        if norm_key in seen or not os.path.isdir(real):
            return
        total, free = _safe_disk_usage(real)
        if total <= 0:
            return
        seen.add(norm_key)
        drives.append(
            DriveEntry(
                id=drive_id,
                label=label or (os.path.basename(real.rstrip("\\/")) or real),
                mount_path=real,
                total_bytes=total,
                free_bytes=free,
                filesystem=fs or "unknown",
            )
        )

    if sys.platform == "win32":
        if HAS_PSUTIL:
            try:
                for p in psutil.disk_partitions(all=False):
                    opts = (p.opts or "").lower()
                    if "cdrom" in opts or not p.fstype:
                        continue
                    mount = p.mountpoint
                    total, _ = _safe_disk_usage(mount)
                    if total <= 0:
                        continue
                    vol = _windows_volume_label(mount)
                    letter = mount.rstrip("\\/").upper()
                    label = f"{vol} ({letter})" if vol else f"القرص ({letter})"
                    add_drive(letter.replace(":", ""), label, mount, p.fstype)
            except Exception:
                pass
        if not drives:
            try:
                bitmask = ctypes.windll.kernel32.GetLogicalDrives()
                for i in range(26):
                    if bitmask & (1 << i):
                        letter = chr(ord("A") + i)
                        root = f"{letter}:\\"
                        dtype = _windows_drive_type(root)
                        if dtype not in (2, 3, 4):
                            continue
                        total, _ = _safe_disk_usage(root)
                        if total <= 0:
                            continue
                        vol = _windows_volume_label(root)
                        label = f"{vol} ({letter}:)" if vol else f"القرص ({letter}:)"
                        add_drive(letter, label, root, "NTFS/FAT")
            except Exception:
                pass
        return drives

    # Linux & macOS
    # Always include the user's home folder first as the primary safe root
    home = os.path.realpath(os.path.expanduser("~"))
    if os.path.isdir(home):
        add_drive("home", "الملفات الشخصية", home, "home")

    if HAS_PSUTIL:
        skip_fs = {
            "tmpfs", "devtmpfs", "proc", "sysfs", "cgroup", "cgroup2",
            "squashfs", "overlay", "aufs", "debugfs", "tracefs", "securityfs",
            "pstore", "bpf", "ramfs", "autofs", "devpts", "mqueue", "hugetlbfs",
            "fusectl", "configfs", "efivarfs", "binfmt_misc", "nsfs",
        }
        try:
            for p in psutil.disk_partitions(all=False):
                if (p.fstype or "").lower() in skip_fs:
                    continue
                mp = p.mountpoint
                if mp == "/":
                    continue
                if mp.startswith(("/mnt/", "/media/", "/run/media/", "/Volumes/")):
                    lbl = os.path.basename(mp.rstrip("/")) or mp
                    add_drive(re.sub(r"[^a-zA-Z0-9_-]", "_", mp.strip("/")), lbl, mp, p.fstype)
        except Exception:
            pass

    # Fallback discovery for /mnt, /media, /run/media/<user>, /Volumes
    scan_bases = ["/mnt", "/media", "/Volumes"]
    user = os.environ.get("USER") or ""
    if user:
        scan_bases.append(f"/run/media/{user}")
    for base in scan_bases:
        if not os.path.isdir(base):
            continue
        try:
            for name in sorted(os.listdir(base)):
                full = os.path.join(base, name)
                if not os.path.isdir(full):
                    continue
                # On /media/<user>/<drive>, descend one level if empty
                if base == "/media" and user and name == user:
                    try:
                        for sub in sorted(os.listdir(full)):
                            sub_full = os.path.join(full, sub)
                            if os.path.isdir(sub_full):
                                add_drive(f"media_{sub}", sub, sub_full, "mount")
                    except OSError:
                        pass
                else:
                    add_drive(f"mnt_{name}", name, full, "mount")
        except OSError:
            pass

    return drives


def _is_within_root(target: str, root: str) -> bool:
    t = os.path.normcase(os.path.realpath(target))
    r = os.path.normcase(os.path.realpath(root))
    if t == r:
        return True
    r_prefix = r if r.endswith(os.sep) else r + os.sep
    return t.startswith(r_prefix)


def _check_blocked_path(real_path: str, explicit_roots_mode: bool = False) -> None:
    lower = real_path.replace("\\", "/").lower()
    parts = [p for p in lower.split("/") if p]
    if not parts:
        raise PathSecurityError("الوصول إلى الجذر غير مسموح.")

    base = parts[-1]
    if base in _BLOCKED_BASENAMES:
        raise PathSecurityError("الوصول إلى هذا الملف الحساس محظور.")

    _, ext = os.path.splitext(base)
    if ext in _BLOCKED_EXTENSIONS:
        raise PathSecurityError("الوصول إلى ملفات المفاتيح أو الشهادات محظور.")

    for part in parts:
        if part in _BLOCKED_PATH_PARTS:
            raise PathSecurityError("الوصول إلى مجلدات الإعدادات السرية محظور.")

    # When running with custom test roots (e.g. pytest/unittest temp dir), still enforce
    # sensitive basename/ext/part checks above while skipping OS root path prefix blocks.
    if explicit_roots_mode:
        return

    if sys.platform == "win32":
        # Block C:\Windows, C:\Program Files, etc.
        if len(parts) >= 2 and re.match(r"^[a-z]:$", parts[0]):
            top_dir = parts[1]
            if top_dir in _BLOCKED_WINDOWS_DIR_NAMES:
                raise PathSecurityError("الوصول إلى مجلدات النظام محظور.")
    else:
        for prefix in _BLOCKED_POSIX_PREFIXES:
            pref = prefix.lower().rstrip("/")
            if lower == pref or lower.startswith(pref + "/"):
                raise PathSecurityError("الوصول إلى مجلدات النظام محظور.")


def sanitize_filename(raw_name: str) -> str:
    """Strips directory components and unsafe characters from an uploaded filename."""
    # Handle both POSIX and Windows separators
    name = raw_name.replace("\\", "/").split("/")[-1].strip()
    name = name.replace("\x00", "")
    # Remove control characters and reserved punctuation on Windows
    name = re.sub(r'[<>:"|?*\x00-\x1f]', "_", name)
    name = name.rstrip(" .")
    if not name or name in (".", ".."):
        raise PathSecurityError("اسم الملف غير صالح.")
    stem = os.path.splitext(name)[0].upper()
    if stem in _WINDOWS_RESERVED_NAMES:
        name = f"_{name}"
    if len(name) > 200:
        base, ext = os.path.splitext(name)
        name = base[: max(1, 200 - len(ext))] + ext
    if name.lower() in _BLOCKED_BASENAMES:
        raise PathSecurityError("رفع ملف بهذا الاسم الحساس غير مسموح.")
    _, ext = os.path.splitext(name.lower())
    if ext in _BLOCKED_EXTENSIONS:
        raise PathSecurityError("رفع ملفات المفاتيح أو الشهادات غير مسموح.")
    return name


def resolve_safe_path(
    raw_path: str,
    allowed_roots: Iterable[str],
    *,
    must_exist: bool = True,
    explicit_roots_mode: bool = False,
) -> str:
    """
    Canonicalizes raw_path and guarantees:
      - No null bytes or parent traversal segments (`..`)
      - Resolves symlinks via realpath and blocks symlink escape outside allowed roots
      - Blocks sensitive OS directories and credential files
    """
    if not raw_path or "\x00" in raw_path:
        raise PathSecurityError("مسار غير صالح.")

    # Reject explicit traversal segments before normalization
    normalized_slashes = raw_path.replace("\\", "/")
    segments = normalized_slashes.split("/")
    if ".." in segments:
        raise PathSecurityError("تم رفض المسار لمحاولة الخروج عن المجلد المسموح.")

    # Resolve symlinks strictly
    real_target = os.path.realpath(raw_path)

    # Also ensure non-existent child filenames won't escape via symlinked parent
    roots_real = [os.path.realpath(r) for r in allowed_roots if os.path.isdir(r)]
    if not roots_real:
        raise PathSecurityError("لا توجد وحدات تخزين مصرح بها.")

    matched_root: Optional[str] = None
    for root in roots_real:
        if _is_within_root(real_target, root):
            matched_root = root
            break
    if matched_root is None:
        raise PathSecurityError("المسار خارج وحدات التخزين المصرح بها.")

    _check_blocked_path(real_target, explicit_roots_mode=explicit_roots_mode)

    if must_exist and not os.path.exists(real_target):
        raise FileNotFoundError("المسار غير موجود.")

    return real_target


def parse_byte_range(range_header: str, file_size: int) -> Optional[Tuple[int, int]]:
    """
    Parses an HTTP Range header (single byte range).
    Returns (start, end) inclusive, or None if invalid/unsatisfiable.
    """
    if not range_header or not range_header.startswith("bytes="):
        return None
    spec = range_header[6:].strip()
    if "," in spec:
        spec = spec.split(",", 1)[0].strip()
    match = re.fullmatch(r"(\d*)-(\d*)", spec)
    if not match:
        return None
    start_s, end_s = match.groups()
    if not start_s and not end_s:
        return None
    if file_size <= 0:
        return None

    if not start_s:
        # Suffix range: bytes=-N
        length = int(end_s)
        if length <= 0:
            return None
        start = max(0, file_size - length)
        end = file_size - 1
        return start, end

    start = int(start_s)
    if start >= file_size:
        return None
    if not end_s:
        end = file_size - 1
    else:
        end = min(int(end_s), file_size - 1)
    if end < start:
        return None
    return start, end


def _filter_matches(name: str, is_dir: bool, mime: str, filter_key: str) -> bool:
    if not filter_key or filter_key == "all":
        return True
    if is_dir:
        return True
    ext = os.path.splitext(name)[1].lower()
    if filter_key == "images":
        return mime.startswith("image/")
    if filter_key == "video":
        return mime.startswith("video/")
    if filter_key == "audio":
        return mime.startswith("audio/")
    if filter_key == "media":
        return mime.startswith(("image/", "video/", "audio/"))
    if filter_key == "docs":
        return ext in (".pdf", ".epub", ".txt", ".md", ".csv", ".doc", ".docx", ".rtf")
    return True


def _build_item_dict(full_path: str, st: os.stat_result) -> dict:
    is_dir = stat.S_ISDIR(st.st_mode)
    name = os.path.basename(full_path.rstrip("\\/")) or full_path
    ext = "" if is_dir else os.path.splitext(name)[1].lower()
    mime = "inode/directory" if is_dir else guess_mime_type(full_path)
    return {
        "name": name,
        "path": full_path,
        "is_dir": is_dir,
        "size": 0 if is_dir else int(st.st_size),
        "modified": int(st.st_mtime * 1000),  # epoch ms
        "mime_type": mime,
        "extension": ext,
    }


def _stream_multipart_upload(
    rfile,
    content_type: str,
    content_length: int,
    dest_dir: str,
    overwrite: bool,
    max_upload_bytes: int,
) -> Tuple[Optional[dict], Optional[Tuple[int, str]]]:
    """
    Streams multipart/form-data file upload directly to disk in chunks
    without buffering the entire payload in memory.
    Returns (saved_item_dict, None) on success or (None, (http_status, error_ar)).
    """
    if content_length <= 0:
        return None, (HTTPStatus.BAD_REQUEST, "جسم الطلب فارغ.")
    if content_length > max_upload_bytes + (4 * 1024 * 1024):
        return None, (HTTPStatus.REQUEST_ENTITY_TOO_LARGE, "حجم الملف يتجاوز الحد المسموح به.")

    # Extract boundary cleanly
    boundary_match = re.search(r'boundary=(?:"([^"]+)"|([^;\s]+))', content_type, re.IGNORECASE)
    if not boundary_match:
        return None, (HTTPStatus.BAD_REQUEST, "صيغة multipart غير صالحة (لا يوجد boundary).")
    boundary = (boundary_match.group(1) or boundary_match.group(2)).encode("latin-1")
    delimiter = b"--" + boundary
    end_marker = b"\r\n" + delimiter

    # Pre-check available disk space
    _, free_bytes = _safe_disk_usage(dest_dir)
    if free_bytes > 0 and content_length + MIN_FREE_SPACE_RESERVE > free_bytes:
        return None, (HTTPStatus.INSUFFICIENT_STORAGE, "لا توجد مساحة حرة كافية على وحدة التخزين.")

    remaining = content_length
    buf = bytearray()

    def fill_buffer(min_bytes: int) -> None:
        nonlocal remaining
        while remaining > 0 and len(buf) < min_bytes:
            to_read = min(STREAM_CHUNK_SIZE, remaining)
            chunk = rfile.read(to_read)
            if not chunk:
                remaining = 0
                break
            buf.extend(chunk)
            remaining -= len(chunk)

    # Locate first boundary line
    fill_buffer(len(delimiter) + 8)
    start_idx = buf.find(delimiter)
    if start_idx == -1:
        return None, (HTTPStatus.BAD_REQUEST, "بداية multipart غير صالحة.")
    del buf[: start_idx + len(delimiter)]

    saved_path: Optional[str] = None
    tmp_path: Optional[str] = None

    try:
        while True:
            fill_buffer(4)
            if buf.startswith(b"--"):
                break
            if buf.startswith(b"\r\n"):
                del buf[:2]
            elif buf.startswith(b"\n"):
                del buf[:1]

            # Read part headers (bounded to 32 KiB)
            header_end = buf.find(b"\r\n\r\n")
            while header_end == -1 and remaining > 0 and len(buf) < 32768:
                fill_buffer(len(buf) + STREAM_CHUNK_SIZE)
                header_end = buf.find(b"\r\n\r\n")
            if header_end == -1:
                return None, (HTTPStatus.BAD_REQUEST, "ترويسة الملف في multipart غير مكتملة.")

            raw_headers = bytes(buf[:header_end]).decode("utf-8", errors="replace")
            del buf[: header_end + 4]

            parsed = email.parser.HeaderParser().parsestr(raw_headers)
            disposition = parsed.get("Content-Disposition", "")
            fn_match = re.search(r'filename\*=UTF-8\'\'([^;\r\n]+)', disposition, re.IGNORECASE)
            if fn_match:
                raw_filename = urllib.parse.unquote(fn_match.group(1))
            else:
                fn_plain = re.search(r'filename="([^"]*)"', disposition, re.IGNORECASE)
                raw_filename = fn_plain.group(1) if fn_plain else ""

            if not raw_filename:
                # Non-file form field: skip cleanly until next delimiter
                while True:
                    idx = buf.find(end_marker)
                    if idx != -1:
                        del buf[: idx + 2 + len(delimiter)]
                        break
                    if remaining == 0:
                        return None, (HTTPStatus.BAD_REQUEST, "لم يتم العثور على ملف في الطلب.")
                    keep = len(end_marker) + 4
                    if len(buf) > keep:
                        del buf[: len(buf) - keep]
                    fill_buffer(len(buf) + STREAM_CHUNK_SIZE)
                continue

            try:
                safe_name = sanitize_filename(raw_filename)
            except PathSecurityError as exc:
                return None, (HTTPStatus.BAD_REQUEST, str(exc))

            dest_path = os.path.join(dest_dir, safe_name)
            if os.path.islink(dest_path):
                return None, (HTTPStatus.FORBIDDEN, "الكتابة فوق رابط رمزي غير مسموحة.")
            if os.path.exists(dest_path) and not overwrite:
                return None, (HTTPStatus.CONFLICT, "يوجد ملف بنفس الاسم مسبقاً.")

            fd, tmp_path = tempfile.mkstemp(prefix=".mezu_upload_", dir=dest_dir)
            written = 0
            try:
                with os.fdopen(fd, "wb") as out:
                    keep = len(end_marker) + 2
                    while True:
                        idx = buf.find(end_marker)
                        if idx != -1:
                            chunk_to_write = bytes(buf[:idx])
                            written += len(chunk_to_write)
                            if written > max_upload_bytes:
                                return None, (HTTPStatus.REQUEST_ENTITY_TOO_LARGE, "حجم الملف يتجاوز الحد المسموح به.")
                            out.write(chunk_to_write)
                            del buf[: idx + 2 + len(delimiter)]
                            break

                        if len(buf) > keep:
                            flush_len = len(buf) - keep
                            written += flush_len
                            if written > max_upload_bytes:
                                return None, (HTTPStatus.REQUEST_ENTITY_TOO_LARGE, "حجم الملف يتجاوز الحد المسموح به.")
                            out.write(buf[:flush_len])
                            del buf[:flush_len]
                        elif remaining == 0:
                            return None, (HTTPStatus.BAD_REQUEST, "الطلب انتهى قبل اكتمال الملف.")

                        fill_buffer(STREAM_CHUNK_SIZE + keep)
            except OSError:
                return None, (HTTPStatus.INSUFFICIENT_STORAGE, "تعذر حفظ الملف على القرص.")

            if os.path.exists(dest_path) and not overwrite:
                return None, (HTTPStatus.CONFLICT, "يوجد ملف بنفس الاسم مسبقاً.")

            os.replace(tmp_path, dest_path)
            tmp_path = None
            saved_path = dest_path
            break
    finally:
        if tmp_path and os.path.exists(tmp_path):
            try:
                os.unlink(tmp_path)
            except OSError:
                pass

    if saved_path is None:
        return None, (HTTPStatus.BAD_REQUEST, "لم يتم إرسال أي ملف.")

    st = os.stat(saved_path)
    return _build_item_dict(saved_path, st), None


class FileBridgeServer:
    """
    Threaded localhost HTTP server implementing the Mezu Controller X File & Media Bridge API.
    """

    def __init__(
        self,
        host: str = DEFAULT_HOST,
        port: int = DEFAULT_PORT,
        max_upload_bytes: int = DEFAULT_MAX_UPLOAD_BYTES,
        allowed_roots: Optional[List[str]] = None,
        log_fn: Optional[Callable[[str], None]] = None,
    ):
        self.host = host
        self.port = port
        self.max_upload_bytes = max(1024, int(max_upload_bytes))
        self._explicit_roots = [os.path.realpath(r) for r in allowed_roots] if allowed_roots is not None else None
        self._log = log_fn or (lambda _msg: None)
        self._server: Optional[ThreadingHTTPServer] = None
        self._thread: Optional[threading.Thread] = None

    @property
    def is_running(self) -> bool:
        return self._server is not None and self._thread is not None and self._thread.is_alive()

    @property
    def bound_port(self) -> int:
        if self._server is None:
            return self.port
        return int(self._server.server_address[1])

    def _get_drives(self) -> List[DriveEntry]:
        return discover_drives(self._explicit_roots)

    def _allowed_roots(self) -> List[str]:
        return [d.mount_path for d in self._get_drives()]

    def _make_handler(self):
        bridge = self

        class _Handler(BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def log_message(self, format: str, *args) -> None:  # noqa: A002
                # Never log sensitive paths, query strings, or file contents
                return

            def _send_json(self, status: int, payload: dict) -> None:
                body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
                self.send_response(status)
                self.send_header("Content-Type", "application/json; charset=utf-8")
                self.send_header("Content-Length", str(len(body)))
                self.send_header("Cache-Control", "no-store")
                self.send_header("X-Content-Type-Options", "nosniff")
                self.end_headers()
                if self.command != "HEAD":
                    self.wfile.write(body)

            def _send_error_json(self, status: int, message: str) -> None:
                self._send_json(status, {"ok": False, "error": message})

            def _parse_query(self) -> Tuple[str, Dict[str, List[str]]]:
                parsed = urllib.parse.urlsplit(self.path)
                return parsed.path, urllib.parse.parse_qs(parsed.query, keep_blank_values=True)

            def _resolve(self, raw_path: str, must_exist: bool = True) -> str:
                return resolve_safe_path(
                    raw_path,
                    bridge._allowed_roots(),
                    must_exist=must_exist,
                    explicit_roots_mode=bridge._explicit_roots is not None,
                )

            def do_HEAD(self) -> None:  # noqa: N802
                self.do_GET()

            def do_GET(self) -> None:  # noqa: N802
                route, qs = self._parse_query()
                try:
                    if route == "/api/v1/health":
                        drives = bridge._get_drives()
                        self._send_json(
                            HTTPStatus.OK,
                            {
                                "ok": True,
                                "service": SERVICE_NAME,
                                "version": SERVICE_VERSION,
                                "platform": sys.platform,
                                "max_upload_bytes": bridge.max_upload_bytes,
                                "drives_count": len(drives),
                            },
                        )
                        return

                    if route == "/api/v1/drives":
                        drives = [d.to_dict() for d in bridge._get_drives()]
                        self._send_json(HTTPStatus.OK, {"ok": True, "drives": drives})
                        return

                    if route == "/api/v1/list":
                        raw_path = (qs.get("path") or [""])[0]
                        if not raw_path:
                            self._send_error_json(HTTPStatus.BAD_REQUEST, "المسار مطلوب.")
                            return
                        safe_dir = self._resolve(raw_path, must_exist=True)
                        if not os.path.isdir(safe_dir):
                            self._send_error_json(HTTPStatus.BAD_REQUEST, "المسار المحدد ليس مجلداً.")
                            return

                        sort_by = (qs.get("sort") or ["name"])[0].lower()
                        order = (qs.get("order") or ["asc"])[0].lower()
                        filter_key = (qs.get("filter") or ["all"])[0].lower()
                        include_hidden = (qs.get("hidden") or ["false"])[0].lower() == "true"

                        items: List[dict] = []
                        try:
                            with os.scandir(safe_dir) as it:
                                for entry in it:
                                    name = entry.name
                                    if not include_hidden and name.startswith("."):
                                        continue
                                    # Skip symlinks that escape or point to blocked paths
                                    try:
                                        entry_real = os.path.realpath(entry.path)
                                        _check_blocked_path(
                                            entry_real,
                                            explicit_roots_mode=bridge._explicit_roots is not None,
                                        )
                                        if not any(_is_within_root(entry_real, r) for r in bridge._allowed_roots()):
                                            continue
                                        st = os.stat(entry_real)
                                    except (PathSecurityError, OSError):
                                        continue

                                    item = _build_item_dict(entry_real, st)
                                    if _filter_matches(item["name"], item["is_dir"], item["mime_type"], filter_key):
                                        items.append(item)
                        except PermissionError:
                            self._send_error_json(HTTPStatus.FORBIDDEN, "لا توجد صلاحية لقراءة هذا المجلد.")
                            return

                        reverse = order == "desc"
                        if sort_by == "size":
                            items.sort(key=lambda x: (not x["is_dir"], x["size"] if not reverse else -x["size"], x["name"].lower()))
                        elif sort_by == "modified":
                            items.sort(key=lambda x: (not x["is_dir"], -x["modified"] if reverse else x["modified"], x["name"].lower()))
                        else:
                            items.sort(key=lambda x: x["name"].lower(), reverse=reverse)
                            items.sort(key=lambda x: not x["is_dir"])

                        # Compute parent only if still inside allowed roots
                        parent_raw = os.path.dirname(safe_dir.rstrip("\\/"))
                        parent_out: Optional[str] = None
                        if parent_raw and parent_raw != safe_dir:
                            try:
                                parent_out = self._resolve(parent_raw, must_exist=True)
                            except (PathSecurityError, FileNotFoundError):
                                parent_out = None

                        self._send_json(
                            HTTPStatus.OK,
                            {
                                "ok": True,
                                "path": safe_dir,
                                "parent": parent_out,
                                "items": items,
                            },
                        )
                        return

                    if route == "/api/v1/stat":
                        raw_path = (qs.get("path") or [""])[0]
                        if not raw_path:
                            self._send_error_json(HTTPStatus.BAD_REQUEST, "المسار مطلوب.")
                            return
                        safe_target = self._resolve(raw_path, must_exist=True)
                        st = os.stat(safe_target)
                        self._send_json(HTTPStatus.OK, {"ok": True, "item": _build_item_dict(safe_target, st)})
                        return

                    if route == "/api/v1/download":
                        raw_path = (qs.get("path") or [""])[0]
                        if not raw_path:
                            self._send_error_json(HTTPStatus.BAD_REQUEST, "المسار مطلوب.")
                            return
                        safe_file = self._resolve(raw_path, must_exist=True)
                        if not os.path.isfile(safe_file):
                            self._send_error_json(HTTPStatus.BAD_REQUEST, "المسار المحدد ليس ملفاً.")
                            return
                        self._serve_file_with_range(safe_file)
                        return

                    self._send_error_json(HTTPStatus.NOT_FOUND, "نقطة النهاية غير موجودة.")
                except PathSecurityError as exc:
                    bridge._log("[FILES] تم رفض طلب لمسار غير مصرح به.")
                    self._send_error_json(HTTPStatus.FORBIDDEN, str(exc))
                except FileNotFoundError:
                    self._send_error_json(HTTPStatus.NOT_FOUND, "الملف أو المجلد غير موجود.")
                except PermissionError:
                    self._send_error_json(HTTPStatus.FORBIDDEN, "لا توجد صلاحية للوصول إلى هذا العنصر.")
                except (BrokenPipeError, ConnectionResetError):
                    return
                except Exception:
                    bridge._log("[FILES] خطأ داخلي أثناء معالجة طلب GET.")
                    self._send_error_json(HTTPStatus.INTERNAL_SERVER_ERROR, "حدث خطأ غير متوقع.")

            def _serve_file_with_range(self, file_path: str) -> None:
                st = os.stat(file_path)
                file_size = int(st.st_size)
                mime_type = guess_mime_type(file_path)
                filename = os.path.basename(file_path)
                quoted_name = urllib.parse.quote(filename, safe="")
                range_header = self.headers.get("Range")

                start = 0
                end = max(0, file_size - 1)
                status = HTTPStatus.OK

                if range_header:
                    parsed = parse_byte_range(range_header, file_size)
                    if parsed is None:
                        self.send_response(HTTPStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                        self.send_header("Content-Range", f"bytes */{file_size}")
                        self.send_header("Accept-Ranges", "bytes")
                        self.send_header("Content-Length", "0")
                        self.end_headers()
                        return
                    start, end = parsed
                    status = HTTPStatus.PARTIAL_CONTENT

                content_length = 0 if file_size == 0 else (end - start + 1)

                self.send_response(status)
                self.send_header("Content-Type", mime_type)
                self.send_header("Accept-Ranges", "bytes")
                self.send_header("Content-Length", str(content_length))
                self.send_header(
                    "Content-Disposition",
                    f"inline; filename*=UTF-8''{quoted_name}",
                )
                self.send_header("X-Content-Type-Options", "nosniff")
                self.send_header("Cache-Control", "no-store")
                if status == HTTPStatus.PARTIAL_CONTENT:
                    self.send_header("Content-Range", f"bytes {start}-{end}/{file_size}")
                self.end_headers()

                if self.command == "HEAD" or content_length == 0:
                    return

                with open(file_path, "rb") as fh:
                    fh.seek(start)
                    left = content_length
                    while left > 0:
                        chunk = fh.read(min(STREAM_CHUNK_SIZE, left))
                        if not chunk:
                            break
                        self.wfile.write(chunk)
                        left -= len(chunk)

            def do_POST(self) -> None:  # noqa: N802
                route, qs = self._parse_query()
                try:
                    if route == "/api/v1/upload":
                        raw_dir = (qs.get("path") or [""])[0]
                        overwrite = (qs.get("overwrite") or ["false"])[0].lower() == "true"
                        if not raw_dir:
                            self._send_error_json(HTTPStatus.BAD_REQUEST, "مسار المجلد الوجهة مطلوب.")
                            return
                        safe_dir = self._resolve(raw_dir, must_exist=True)
                        if not os.path.isdir(safe_dir):
                            self._send_error_json(HTTPStatus.BAD_REQUEST, "المسار الوجهة ليس مجلداً.")
                            return
                        content_type = self.headers.get("Content-Type", "")
                        if "multipart/form-data" not in content_type.lower():
                            self._send_error_json(HTTPStatus.UNSUPPORTED_MEDIA_TYPE, "يجب أن يكون الرفع بصيغة multipart/form-data.")
                            return
                        try:
                            content_length = int(self.headers.get("Content-Length", "0"))
                        except ValueError:
                            content_length = 0

                        item, err = _stream_multipart_upload(
                            self.rfile,
                            content_type=content_type,
                            content_length=content_length,
                            dest_dir=safe_dir,
                            overwrite=overwrite,
                            max_upload_bytes=bridge.max_upload_bytes,
                        )
                        if err is not None:
                            self._send_error_json(err[0], err[1])
                            return
                        bridge._log("[FILES] اكتمل استقبال ملف مرفوع بنجاح.")
                        self._send_json(HTTPStatus.CREATED, {"ok": True, "item": item})
                        return

                    if route == "/api/v1/mkdir":
                        raw_path = (qs.get("path") or [""])[0]
                        if not raw_path:
                            self._send_error_json(HTTPStatus.BAD_REQUEST, "مسار المجلد الجديد مطلوب.")
                            return
                        # Validate parent directory and sanitize new folder name
                        cleaned = raw_path.replace("\\", "/").rstrip("/")
                        parent_raw = posixpath.dirname(cleaned)
                        new_name_raw = posixpath.basename(cleaned)
                        if not parent_raw or not new_name_raw:
                            self._send_error_json(HTTPStatus.BAD_REQUEST, "مسار المجلد غير صالح.")
                            return
                        if sys.platform == "win32" and re.match(r"^[a-zA-Z]:$", parent_raw):
                            parent_raw += "\\"
                        safe_parent = self._resolve(parent_raw, must_exist=True)
                        if not os.path.isdir(safe_parent):
                            self._send_error_json(HTTPStatus.BAD_REQUEST, "المجلد الأب غير موجود.")
                            return
                        safe_name = sanitize_filename(new_name_raw)
                        target = os.path.join(safe_parent, safe_name)
                        # Re-verify confinement after joining
                        self._resolve(target, must_exist=False)
                        if os.path.exists(target):
                            self._send_error_json(HTTPStatus.CONFLICT, "يوجد ملف أو مجلد بنفس الاسم مسبقاً.")
                            return
                        os.mkdir(target)
                        st = os.stat(target)
                        bridge._log("[FILES] تم إنشاء مجلد جديد.")
                        self._send_json(HTTPStatus.CREATED, {"ok": True, "item": _build_item_dict(target, st)})
                        return

                    self._send_error_json(HTTPStatus.NOT_FOUND, "نقطة النهاية غير موجودة.")
                except PathSecurityError as exc:
                    bridge._log("[FILES] تم رفض عملية كتابة لمسار غير مصرح به.")
                    self._send_error_json(HTTPStatus.FORBIDDEN, str(exc))
                except FileNotFoundError:
                    self._send_error_json(HTTPStatus.NOT_FOUND, "المسار الأب غير موجود.")
                except PermissionError:
                    self._send_error_json(HTTPStatus.FORBIDDEN, "لا توجد صلاحية للكتابة في هذا المجلد.")
                except Exception:
                    bridge._log("[FILES] خطأ داخلي أثناء معالجة طلب POST.")
                    self._send_error_json(HTTPStatus.INTERNAL_SERVER_ERROR, "حدث خطأ غير متوقع.")

        return _Handler

    def start(self) -> bool:
        if self.is_running:
            return True
        try:
            self._server = ThreadingHTTPServer((self.host, self.port), self._make_handler())
            self._server.daemon_threads = True
            self._thread = threading.Thread(target=self._server.serve_forever, daemon=True)
            self._thread.start()
            self._log(f"[FILES] خادم File & Media Bridge يعمل محلياً على http://{self.host}:{self.bound_port} ✓")
            return True
        except OSError as exc:
            self._server = None
            self._thread = None
            self._log(f"[FILES] تعذر تشغيل خادم الملفات على المنفذ {self.port}: {exc}")
            return False

    def stop(self) -> None:
        srv = self._server
        self._server = None
        if srv is not None:
            try:
                srv.shutdown()
                srv.server_close()
            except Exception:
                pass
        self._thread = None
        self._log("[FILES] تم إيقاف خادم File & Media Bridge.")


if __name__ == "__main__":
    import argparse

    parser = argparse.ArgumentParser(description="Mezu Controller X File & Media Bridge")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    parser.add_argument("--max-upload-mb", type=int, default=2048)
    args = parser.parse_args()

    srv = FileBridgeServer(
        host=DEFAULT_HOST,
        port=args.port,
        max_upload_bytes=max(1, args.max_upload_mb) * 1024 * 1024,
        log_fn=lambda m: print(m, flush=True),
    )
    if not srv.start():
        sys.exit(1)
    try:
        while True:
            threading.Event().wait(1.0)
    except KeyboardInterrupt:
        srv.stop()
