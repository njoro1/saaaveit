"""Automatic updates for the yt-dlp binary used by a frozen build.

A PyInstaller build cannot run ``yt-dlp --update``: the copy it carries lives
inside the read-only PYZ archive and the executable it would replace is our own
``Saaaveit.exe``. The only way to keep it current is to ship a *second*, small
binary that the app is free to replace.

This module manages that binary in the per-user app-data folder
(``store.app_data_dir()/bin``). On launch the app asks :func:`check_for_update`
to run once a day; it reads the latest release from GitHub, compares it with
``yt-dlp.exe --version``, downloads a newer one to a staging file, checks it and
atomically replaces the old one. Nothing in this path needs the user, a shell or
write access to the folder holding ``Saaaveit.exe``, so it also works when the
app is installed under Program Files.

Deliberately testable without a network: the HTTP fetch, the downloader, the
settings store and the clock are all injectable. Importing this module does not
import :mod:`src.ytdlp`, so the two cannot form a cycle.
"""
from __future__ import annotations

import hashlib
import json
import os
import re
import subprocess
import sys
import time
import urllib.request

from src import store

RELEASES_API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
DOWNLOAD_TIMEOUT = 60
MAX_BINARY_BYTES = 100 * 1024 * 1024
CHECK_INTERVAL = 24 * 60 * 60
LAST_CHECK_KEY = "updates/lastYtdlpCheck"

_VERSION_RE = re.compile(r"(\d{4})\.(\d{1,2})\.(\d{1,2})(?:\.(\d+))?")
_HEADERS = {
    "Accept": "application/vnd.github+json",
    "User-Agent": "Saaaveit/1.0 (yt-dlp self-update)",
    "X-GitHub-Api-Version": "2022-11-28",
}


# --- where the managed binary lives ------------------------------------------
def bin_dir() -> str:
    """The writable folder that holds the app's own copy of yt-dlp."""
    return os.path.join(store.app_data_dir(), "bin")


def binary_name() -> str:
    if os.name == "nt":
        return "yt-dlp.exe"
    return "yt-dlp_macos" if sys.platform == "darwin" else "yt-dlp"


def managed_exe() -> str | None:
    """The managed binary's path when one has actually been installed."""
    exe = os.path.join(bin_dir(), binary_name())
    return exe if os.path.isfile(exe) else None


# --- versions ----------------------------------------------------------------
def _creation_flags() -> int:
    return getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000) if os.name == "nt" else 0


def local_version(exe: str | None = None) -> str:
    """The version a binary reports for ``--version`` ("" when unreadable)."""
    exe = exe or managed_exe()
    if not exe:
        return ""
    try:
        result = subprocess.run(
            [exe, "--version"],
            capture_output=True,
            text=True,
            timeout=15,
            creationflags=_creation_flags(),
        )
    except (OSError, subprocess.SubprocessError):
        return ""
    text = result.stdout if result.returncode == 0 else ""
    match = _VERSION_RE.search(text or "")
    return match.group(0) if match else ""


def parse_version(text: str) -> tuple[int, ...]:
    """yt-dlp's date versions are comparable as tuples of ints."""
    match = _VERSION_RE.search(text or "")
    if not match:
        return ()
    return tuple(int(part or 0) for part in match.groups())


def is_newer(candidate: str, current: str) -> bool:
    """Whether ``candidate`` is a later release than ``current``."""
    new, old = parse_version(candidate), parse_version(current)
    if not new:
        return False
    if not old:
        return True
    return new > old


# --- GitHub release discovery -------------------------------------------------
def _fetch(url: str, **kwargs) -> bytes:
    """A plain HTTPS GET, capped at the binary size limit."""
    headers = dict(_HEADERS)
    headers.update(kwargs.pop("headers", None) or {})
    request = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(request, timeout=DOWNLOAD_TIMEOUT, **kwargs) as response:
        return response.read(MAX_BINARY_BYTES + 1)


def latest_release(fetch=None) -> dict:
    """Return ``{tag, url, checksum_url}`` for the newest release, or ``{}``.

    Any failure — offline, rate-limited, unexpected payload — is answered with
    an empty dict so the caller can keep the binary it already has.
    """
    fetch = fetch or _fetch
    try:
        data = json.loads(fetch(RELEASES_API).decode("utf-8", "replace"))
        tag = str(data.get("tag_name") or "").strip()
        assets = data.get("assets") or []
        wanted = binary_name().lower()
        asset = next(
            (a for a in assets if str(a.get("name") or "").lower() == wanted), None
        )
        sums = next(
            (a for a in assets
             if str(a.get("name") or "").lower() == "sha256sums"), None
        )
        if not tag or not asset or not asset.get("browser_download_url"):
            return {}
        return {
            "tag": tag,
            "url": str(asset["browser_download_url"]),
            "checksum_url": str((sums or {}).get("browser_download_url") or ""),
        }
    except Exception:  # noqa: BLE001 - a probe must never break the app
        return {}


def expected_sha256(release: dict, fetch=None) -> str:
    """The digest for this release's asset from its published SHA256SUMS."""
    url = release.get("checksum_url")
    if not url:
        return ""
    try:
        text = (fetch or _fetch)(url).decode("utf-8", "replace")
    except Exception:  # noqa: BLE001 - checksums are optional, not fatal
        return ""
    # GitHub's browser URL normally ends in the asset name, but a mirror or a
    # redirected URL need not — the platform's canonical name is a safe fallback.
    names = {
        os.path.basename(release.get("url", "")).lower(),
        binary_name().lower(),
    }
    for line in text.splitlines():
        parts = line.split()
        if len(parts) >= 2 and parts[-1].lstrip("*").lower() in names:
            return parts[0].lower()
    return ""


# --- download, verify, install ------------------------------------------------
def _download_to(url: str, dest: str, opener=None) -> str:
    request = urllib.request.Request(url, headers={"User-Agent": "Saaaveit"})
    total = 0
    with (opener or urllib.request.urlopen)(request, timeout=DOWNLOAD_TIMEOUT) as response:
        with open(dest, "wb") as out:
            while True:
                chunk = response.read(1024 * 1024)
                if not chunk:
                    break
                total += len(chunk)
                if total > MAX_BINARY_BYTES:
                    raise ValueError("yt-dlp download is unreasonably large")
                out.write(chunk)
    if total == 0:
        raise ValueError("yt-dlp download was empty")
    return dest


def _sha256(path: str) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def looks_like_binary(path: str) -> bool:
    """Cheap sanity check used when the release has no published checksum."""
    try:
        if os.path.getsize(path) < 1024 * 1024:
            return False
        with open(path, "rb") as handle:
            magic = handle.read(4)
        return magic[:2] in (b"MZ", b"#!") or magic in (
            b"\xcf\xfa\xed\xfe", b"\xfe\xed\xfa\xcf"
        )
    except OSError:
        return False


def install(temp: str, target: str, replace=None) -> None:
    """Replace the old binary, allowing a briefly locked Windows file."""
    replace = replace or os.replace
    last: OSError | None = None
    for attempt in range(4):
        try:
            replace(temp, target)
            return
        except OSError as exc:
            last = exc
            if attempt < 3:
                time.sleep(0.4)
    raise last  # type: ignore[misc]


# --- settings, tolerant of QSettings and of a plain dict in tests -------------
def _read_setting(settings, key: str, default):
    if hasattr(settings, "value"):
        return settings.value(key, default)
    return settings.get(key, default)


def _write_setting(settings, key: str, value) -> None:
    if hasattr(settings, "setValue"):
        settings.setValue(key, value)
        settings.sync()
    else:
        settings[key] = value


def _status(state: str, version: str = "", latest: str = "", detail: str = "") -> dict:
    return {"state": state, "version": version, "latest": latest, "detail": detail}


def check_for_update(
    *,
    force: bool = False,
    settings=None,
    fetch=None,
    downloader=None,
    now: float | None = None,
    frozen: bool | None = None,
    busy=None,
) -> dict:
    """Install a newer yt-dlp when one exists; return a small status dict.

    ``state`` is one of ``updated``, ``installed``, ``up_to_date``, ``busy``,
    ``skipped`` or ``failed``. Source runs are skipped (they use the installed
    package); ``force=True`` is the deliberate escape hatch for tests and for a
    user-triggered re-check.
    """
    if frozen is None:
        frozen = bool(getattr(sys, "frozen", False))
    if not frozen and not force:
        return _status("skipped", detail="Source runs use the installed yt-dlp.")
    if busy is not None and busy():
        return _status("busy", detail="A download is running; retrying after it finishes.")

    settings = store.settings() if settings is None else settings
    now = time.time() if now is None else now
    current = local_version()
    if not force:
        try:
            last = float(_read_setting(settings, LAST_CHECK_KEY, 0) or 0)
        except (TypeError, ValueError):
            last = 0
        if last and 0 <= now - last < CHECK_INTERVAL:
            return _status("up_to_date", version=current, detail="Checked recently.")

    release = latest_release(fetch=fetch)
    if not release:
        return _status("failed", version=current, detail="Could not reach the release list.")
    # Record a successful lookup regardless of what follows, so an offline or
    # rate-limited host is not retried on every launch.
    try:
        _write_setting(settings, LAST_CHECK_KEY, now)
    except Exception:  # noqa: BLE001 - a failed write must not block updates
        pass

    if current and not is_newer(release["tag"], current):
        return _status("up_to_date", version=current, latest=release["tag"])

    expected = expected_sha256(release, fetch=fetch)
    temp = os.path.join(bin_dir(), "yt-dlp.new")
    target = os.path.join(bin_dir(), binary_name())
    try:
        os.makedirs(bin_dir(), exist_ok=True)
        _download_to(release["url"], temp, opener=downloader)
        if expected:
            actual = _sha256(temp)
            if actual != expected:
                raise ValueError("checksum mismatch")
        elif not looks_like_binary(temp):
            raise ValueError("downloaded file is not a yt-dlp binary")
        if busy is not None and busy():
            raise ValueError("a download started while yt-dlp was being installed")
        install(temp, target)
    except Exception as exc:  # noqa: BLE001 - reported, never raised into the GUI
        try:
            os.remove(temp)
        except OSError:
            pass
        return _status("failed", version=current, latest=release["tag"], detail=str(exc))

    installed = local_version(target)
    return _status(
        "installed" if not current else "updated",
        version=installed or release["tag"],
        latest=release["tag"],
    )
