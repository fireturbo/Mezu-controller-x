"""
مدقق ومثبّت التحديثات الهوائية (GitHub Releases) لبرنامج الكمبيوتر — Mezu Controller X
يتحقق عبر HTTPS من آخر إصدار في مستودع GitHub (Windows / Linux / macOS)،
يقارن أرقام الإصدارات بدقة (SemVer)، يحمّل التحديث بأمان، ويثبّته ويعيد تشغيل البرنامج تلقائياً.
"""

from __future__ import annotations

import json
import os
import re
import shutil
import ssl
import subprocess
import sys
import tarfile
import tempfile
import urllib.error
import urllib.parse
import urllib.request
import webbrowser
import zipfile
from dataclasses import dataclass
from pathlib import Path
from typing import Callable, Optional, Tuple

APP_NAME = "Mezu Controller X"
APP_VERSION = "1.1.0"
DEFAULT_UPDATE_OWNER = "fireturbo"
DEFAULT_UPDATE_REPO = "Mezu-controller-x"

ALLOWED_HOSTS = {
    "github.com",
    "www.github.com",
    "api.github.com",
    "codeload.github.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com",
}

ALLOWED_UPDATE_EXTS = (".exe", ".msi", ".zip", ".tar.gz", ".tgz", ".appimage", ".deb", ".dmg", ".pkg")
MAX_DOWNLOAD_BYTES = 250 * 1024 * 1024  # 250 MB safety cap
PROTECTED_NAMES = {"settings.json", "driver_bootstrapper.log", "driver_bootstrapper.lock"}
PROTECTED_DIRS = {"drivers", "__pycache__", "updates", ".git"}


@dataclass(frozen=True)
class UpdateInfo:
    has_update: bool
    current_version: str
    latest_version: str = ""
    tag_name: str = ""
    title: str = ""
    notes: str = ""
    html_url: str = ""
    asset_name: str = ""
    asset_url: str = ""
    zipball_url: str = ""
    error: str = ""

    @property
    def best_download_url(self) -> str:
        return self.asset_url or self.zipball_url

    @property
    def best_download_name(self) -> str:
        if self.asset_name:
            return self.asset_name
        safe_tag = re.sub(r"[^A-Za-z0-9._-]", "_", self.tag_name or self.latest_version or "latest")
        return f"mezu-controller-x-{safe_tag}.zip"


def _validate_safe_github_url(url: str) -> str:
    if not url:
        return ""
    try:
        parsed = urllib.parse.urlparse(url.strip())
    except Exception:
        return ""
    if parsed.scheme != "https":
        return ""
    host = (parsed.hostname or "").lower()
    if host not in ALLOWED_HOSTS:
        return ""
    return parsed.geturl()


class _SafeGitHubRedirectHandler(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not _validate_safe_github_url(newurl):
            raise urllib.error.URLError("تم حظر إعادة التوجيه إلى رابط غير موثوق.")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _build_safe_opener():
    ctx = ssl.create_default_context()
    return urllib.request.build_opener(
        urllib.request.HTTPSHandler(context=ctx),
        _SafeGitHubRedirectHandler(),
    )


def parse_version(raw: str) -> Tuple[int, ...]:
    """Extracts numeric version components from tags like 'v1.2.3-beta.1' -> (1, 2, 3)."""
    cleaned = (raw or "").strip()
    if cleaned.lower().startswith("v"):
        cleaned = cleaned[1:]
    core = re.split(r"[-+]", cleaned, maxsplit=1)[0]
    nums = [int(p) for p in re.findall(r"\d+", core)]
    return tuple(nums) if nums else (0,)


def is_newer_version(current: str, candidate: str) -> bool:
    """Returns True when candidate represents a strictly newer core version than current."""
    cur_parts = list(parse_version(current))
    cand_parts = list(parse_version(candidate))
    max_len = max(len(cur_parts), len(cand_parts), 3)
    cur_parts.extend([0] * (max_len - len(cur_parts)))
    cand_parts.extend([0] * (max_len - len(cand_parts)))
    return tuple(cand_parts) > tuple(cur_parts)


def _pick_asset_for_platform(assets: list) -> Tuple[str, str]:
    """Selects the best desktop release asset matching the current OS (ignoring Android APKs)."""
    if not isinstance(assets, list):
        return "", ""

    if sys.platform == "win32":
        preferred_exts = (".exe", ".msi", ".zip")
        os_keywords = ("win", "windows", "pc")
    elif sys.platform == "darwin":
        preferred_exts = (".dmg", ".pkg", ".zip")
        os_keywords = ("mac", "macos", "darwin", "osx")
    else:
        preferred_exts = (".appimage", ".deb", ".tar.gz", ".zip")
        os_keywords = ("linux", "ubuntu", "debian", "pc")

    candidates = []
    for item in assets:
        if not isinstance(item, dict):
            continue
        name = str(item.get("name") or "")
        url = _validate_safe_github_url(str(item.get("browser_download_url") or ""))
        if not name or not url:
            continue
        lower = name.lower()
        if lower.endswith((".apk", ".aab", ".sha256", ".sig")):
            continue
        score = 0
        for idx, ext in enumerate(preferred_exts):
            if lower.endswith(ext):
                score += (len(preferred_exts) - idx) * 10
                break
        if any(kw in lower for kw in os_keywords):
            score += 25
        if score > 0:
            candidates.append((score, name, url))

    if not candidates:
        return "", ""
    candidates.sort(key=lambda c: c[0], reverse=True)
    _, best_name, best_url = candidates[0]
    return best_name, best_url


def check_for_update(
    owner: str = DEFAULT_UPDATE_OWNER,
    repo: str = DEFAULT_UPDATE_REPO,
    current_version: str = APP_VERSION,
    timeout: float = 10.0,
) -> UpdateInfo:
    """Queries GitHub Releases API over HTTPS and compares latest tag against current_version."""
    clean_owner = re.sub(r"[^A-Za-z0-9._-]", "", (owner or "").strip())
    clean_repo = re.sub(r"[^A-Za-z0-9._-]", "", (repo or "").strip())
    if not clean_owner or not clean_repo:
        return UpdateInfo(
            has_update=False,
            current_version=current_version,
            error="اسم مستودع التحديثات غير مكتمل.",
        )

    api_url = f"https://api.github.com/repos/{clean_owner}/{clean_repo}/releases/latest"
    req = urllib.request.Request(
        api_url,
        headers={
            "Accept": "application/vnd.github+json",
            "User-Agent": f"MezuControllerX-PC/{current_version}",
        },
        method="GET",
    )

    try:
        opener = _build_safe_opener()
        with opener.open(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
        data = json.loads(raw)
        if not isinstance(data, dict):
            return UpdateInfo(
                has_update=False,
                current_version=current_version,
                error="استجابة غير متوقعة من خادم التحديثات.",
            )
    except urllib.error.HTTPError as exc:
        if exc.code == 404:
            return UpdateInfo(
                has_update=False,
                current_version=current_version,
                error="لا توجد إصدارات منشورة في مستودع GitHub حتى الآن.",
            )
        if exc.code == 403:
            return UpdateInfo(
                has_update=False,
                current_version=current_version,
                error="تم تجاوز حد طلبات GitHub مؤقتاً. حاول لاحقاً.",
            )
        return UpdateInfo(
            has_update=False,
            current_version=current_version,
            error=f"تعذر التحقق من التحديثات (HTTP {exc.code}).",
        )
    except Exception:
        return UpdateInfo(
            has_update=False,
            current_version=current_version,
            error="تعذر الاتصال بالإنترنت للتحقق من التحديثات.",
        )

    tag_name = str(data.get("tag_name") or "").strip()
    latest_version = tag_name.lstrip("vV").strip() or tag_name
    title = str(data.get("name") or tag_name or APP_NAME).strip()
    notes = str(data.get("body") or "").strip()
    html_url = _validate_safe_github_url(str(data.get("html_url") or ""))
    if not html_url:
        html_url = f"https://github.com/{clean_owner}/{clean_repo}/releases"
    zipball_url = _validate_safe_github_url(str(data.get("zipball_url") or ""))
    asset_name, asset_url = _pick_asset_for_platform(data.get("assets") or [])

    has_update = bool(tag_name) and is_newer_version(current_version, tag_name)
    return UpdateInfo(
        has_update=has_update,
        current_version=current_version,
        latest_version=latest_version,
        tag_name=tag_name or f"v{latest_version}",
        title=title,
        notes=notes,
        html_url=html_url,
        asset_name=asset_name,
        asset_url=asset_url,
        zipball_url=zipball_url,
    )


def _sanitize_filename(name: str) -> str:
    base = Path(name).name
    clean = re.sub(r"[^A-Za-z0-9._-]", "_", base).strip("._")
    if not clean:
        return "mezu_update.zip"
    return clean


def _has_allowed_ext(filename: str) -> bool:
    lower = filename.lower()
    return any(lower.endswith(ext) for ext in ALLOWED_UPDATE_EXTS)


def get_updates_cache_dir() -> Path:
    if sys.platform == "win32":
        base = os.environ.get("LOCALAPPDATA") or os.path.expanduser("~")
        path = Path(base) / "USBHubControl" / "updates"
    else:
        path = Path.home() / ".local" / "share" / "usb-hub-control" / "updates"
    path.mkdir(parents=True, exist_ok=True)
    return path


def download_update_file(
    info: UpdateInfo,
    dest_dir: Optional[Path] = None,
    on_progress: Optional[Callable[[int, int], None]] = None,
    timeout: float = 30.0,
) -> Tuple[Optional[Path], str]:
    """Downloads the validated HTTPS release package with streaming progress."""
    url = _validate_safe_github_url(info.best_download_url)
    if not url:
        return None, "لا يوجد رابط تنزيل آمن متاح لهذا الإصدار."

    filename = _sanitize_filename(info.best_download_name)
    if not _has_allowed_ext(filename):
        return None, f"صيغة ملف التحديث غير مدعومة: {filename}"

    target_dir = dest_dir or get_updates_cache_dir()
    target_dir.mkdir(parents=True, exist_ok=True)
    final_path = target_dir / filename
    part_path = target_dir / f"{filename}.part"

    req = urllib.request.Request(
        url,
        headers={"User-Agent": f"MezuControllerX-PC/{info.current_version}"},
        method="GET",
    )

    try:
        opener = _build_safe_opener()
        with opener.open(req, timeout=timeout) as resp:
            total = int(resp.headers.get("Content-Length") or 0)
            if total > MAX_DOWNLOAD_BYTES:
                return None, "حجم ملف التحديث أكبر من الحد المسموح به."
            downloaded = 0
            with open(part_path, "wb") as out:
                while True:
                    chunk = resp.read(65536)
                    if not chunk:
                        break
                    downloaded += len(chunk)
                    if downloaded > MAX_DOWNLOAD_BYTES:
                        raise ValueError("تجاوز حجم التنزيل الحد الأقصى الآمن.")
                    out.write(chunk)
                    if on_progress is not None:
                        on_progress(downloaded, total)
        if downloaded == 0:
            raise ValueError("تم تنزيل ملف فارغ.")
        os.replace(part_path, final_path)
        return final_path, ""
    except Exception as exc:
        try:
            if part_path.exists():
                part_path.unlink()
        except Exception:
            pass
        return None, f"تعذر تنزيل التحديث: {exc}"


def _safe_extract_zip(archive_path: Path, dest_dir: Path) -> None:
    root = dest_dir.resolve()
    with zipfile.ZipFile(archive_path, "r") as zf:
        for member in zf.infolist():
            name = member.filename.replace("\\", "/")
            if not name or name.startswith("/") or ".." in Path(name).parts:
                raise ValueError("تم رفض أرشيف تحديث يحتوي على مسار غير آمن.")
            target = (root / name).resolve()
            if root != target and root not in target.parents:
                raise ValueError("تم رفض ملف خارج مجلد الاستخراج.")
            if member.is_dir():
                target.mkdir(parents=True, exist_ok=True)
            else:
                target.parent.mkdir(parents=True, exist_ok=True)
                with zf.open(member, "r") as src, open(target, "wb") as dst:
                    shutil.copyfileobj(src, dst)


def _safe_extract_tar(archive_path: Path, dest_dir: Path) -> None:
    root = dest_dir.resolve()
    with tarfile.open(archive_path, "r:*") as tf:
        for member in tf.getmembers():
            if member.issym() or member.islnk() or member.isdev():
                continue
            name = member.name.replace("\\", "/")
            if not name or name.startswith("/") or ".." in Path(name).parts:
                raise ValueError("تم رفض أرشيف تحديث يحتوي على مسار غير آمن.")
            target = (root / name).resolve()
            if root != target and root not in target.parents:
                raise ValueError("تم رفض ملف خارج مجلد الاستخراج.")
            if member.isdir():
                target.mkdir(parents=True, exist_ok=True)
            elif member.isfile():
                extracted = tf.extractfile(member)
                if extracted is None:
                    continue
                target.parent.mkdir(parents=True, exist_ok=True)
                with extracted, open(target, "wb") as dst:
                    shutil.copyfileobj(extracted, dst)


def _find_companion_source_root(extracted_dir: Path) -> Optional[Path]:
    direct = extracted_dir / "usb_hub_pc.py"
    if direct.is_file():
        return extracted_dir
    matches = sorted(extracted_dir.rglob("usb_hub_pc.py"), key=lambda p: len(p.parts))
    return matches[0].parent if matches else None


def _install_python_tree(source_root: Path, install_dir: Path, log_fn: Optional[Callable[[str], None]] = None) -> int:
    install_dir.mkdir(parents=True, exist_ok=True)
    copied = 0
    for src in source_root.iterdir():
        if src.name in PROTECTED_NAMES or src.name in PROTECTED_DIRS:
            continue
        if src.name.endswith((".log", ".lock", ".part")):
            continue
        if src.is_file():
            dst = install_dir / src.name
            tmp = install_dir / f".{src.name}.update.tmp"
            shutil.copy2(src, tmp)
            os.replace(tmp, dst)
            copied += 1
        elif src.is_dir():
            dst_dir = install_dir / src.name
            dst_dir.mkdir(parents=True, exist_ok=True)
            copied += _install_python_tree(src, dst_dir, log_fn)
    if log_fn:
        log_fn(f"[UPDATE] تم تحديث {copied} ملفاً داخل {install_dir}")
    return copied


def install_update_package(
    package_path: Path,
    install_dir: Optional[Path] = None,
    log_fn: Optional[Callable[[str], None]] = None,
) -> Tuple[bool, bool, str]:
    """
    Installs a downloaded update package automatically.
    Returns (success, should_restart_python, message_ar).
    """
    if not package_path.is_file():
        return False, False, "ملف التحديث غير موجود."

    lower = package_path.name.lower()
    target_dir = install_dir or Path(__file__).resolve().parent

    # Case 1: Archive containing Python companion files (automatic in-place replace + restart)
    if lower.endswith((".zip", ".tar.gz", ".tgz")):
        tmp_dir = Path(tempfile.mkdtemp(prefix="mezu_update_"))
        try:
            if lower.endswith(".zip"):
                _safe_extract_zip(package_path, tmp_dir)
            else:
                _safe_extract_tar(package_path, tmp_dir)
            src_root = _find_companion_source_root(tmp_dir)
            if src_root is None:
                return False, False, "الحزمة المحمّلة لا تحتوي على ملفات برنامج الكمبيوتر."
            count = _install_python_tree(src_root, target_dir, log_fn)
            if count == 0:
                return False, False, "لم يتم العثور على ملفات صالحة للتحديث."
            return True, True, f"تم تثبيت التحديث بنجاح ({count} ملف). جاري إعادة التشغيل تلقائياً..."
        except Exception as exc:
            return False, False, f"فشل تثبيت حزمة التحديث: {exc}"
        finally:
            shutil.rmtree(tmp_dir, ignore_errors=True)

    # Case 2: Platform native installer / app bundle
    try:
        if sys.platform == "win32":
            if lower.endswith(".msi"):
                subprocess.Popen(["msiexec", "/i", str(package_path)], close_fds=True)
                return True, False, "تم تشغيل مثبّت التحديث (MSI) تلقائياً."
            if lower.endswith(".exe"):
                subprocess.Popen([str(package_path)], close_fds=True)
                return True, False, "تم تشغيل مثبّت التحديث (EXE) تلقائياً."
        elif sys.platform == "darwin":
            if lower.endswith((".dmg", ".pkg")):
                subprocess.Popen(["open", str(package_path)], close_fds=True)
                return True, False, "تم فتح حزمة التحديث تلقائياً."
        else:
            if lower.endswith(".appimage"):
                os.chmod(package_path, 0o755)
                subprocess.Popen([str(package_path)], start_new_session=True, close_fds=True)
                return True, False, "تم تشغيل الإصدار الجديد (AppImage) تلقائياً."
            if lower.endswith(".deb"):
                subprocess.Popen(["xdg-open", str(package_path)], start_new_session=True, close_fds=True)
                return True, False, "تم فتح حزمة التحديث (DEB) تلقائياً."
    except Exception as exc:
        return False, False, f"تعذر تشغيل مثبّت التحديث: {exc}"

    return False, False, f"صيغة التحديث غير مدعومة للتثبيت التلقائي على هذا النظام: {package_path.name}"


def restart_current_app(extra_args: Optional[list] = None) -> None:
    """Spawns a fresh detached process of usb_hub_pc.py after an in-place update."""
    script = Path(__file__).resolve().parent / "usb_hub_pc.py"
    exe = Path(sys.executable)
    if sys.platform == "win32" and exe.name.lower() == "python.exe":
        pw = exe.with_name("pythonw.exe")
        if pw.exists():
            exe = pw
    args = [str(exe), str(script)]
    if extra_args:
        args.extend(extra_args)
    else:
        for flag in ("--background", "--minimized", "--cli"):
            if flag in sys.argv:
                args.append(flag)
    kwargs = {"cwd": str(script.parent), "close_fds": True}
    if sys.platform == "win32":
        kwargs["creationflags"] = 0x00000008 | 0x00000200  # DETACHED_PROCESS | CREATE_NEW_PROCESS_GROUP
    else:
        kwargs["start_new_session"] = True
    subprocess.Popen(args, **kwargs)


def open_update_download(info: UpdateInfo, prefer_asset: bool = True) -> bool:
    """Opens the validated HTTPS release asset or GitHub release page in the default browser."""
    target = ""
    if prefer_asset and info.asset_url:
        target = _validate_safe_github_url(info.asset_url)
    if not target:
        target = _validate_safe_github_url(info.html_url)
    if not target:
        return False
    return bool(webbrowser.open(target))
