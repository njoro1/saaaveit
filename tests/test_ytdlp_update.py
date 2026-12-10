"""Tests for the silent yt-dlp self-updater.

Everything that touches the network, the clock, the registry or a real exe is
faked here: a release lookup is a dict, a download is a bytes object and a
"version" is whatever the patched ``local_version`` says. That keeps the suite
offline while still exercising the whole check → verify → replace path.
"""
import hashlib
import json
import os
import time
import types

import pytest

from src import store, ytdlp_update as updater


@pytest.fixture(autouse=True)
def isolated_app_data(monkeypatch, tmp_path):
    """Never let a test create a binary in the developer's real app data."""
    monkeypatch.setattr(store, "app_data_dir", lambda: str(tmp_path))


def _release(tag="2026.11.20", with_sums=True):
    assets = [{
        "name": updater.binary_name(),
        "browser_download_url": "https://dl.example/yt-dlp-asset",
    }]
    if with_sums:
        assets.append({
            "name": "SHA256SUMS",
            "browser_download_url": "https://dl.example/SHA256SUMS",
        })
    return json.dumps({"tag_name": tag, "assets": assets}).encode("utf-8")


def _fetch(release_bytes, checksums=b""):
    def fetch(url, **_kwargs):
        if url.endswith("releases/latest"):
            return release_bytes
        if url.endswith("SHA256SUMS"):
            return checksums
        raise AssertionError(f"unexpected URL {url}")
    return fetch


class _Response:
    def __init__(self, data):
        self.data = data

    def __enter__(self):
        return self

    def __exit__(self, *_exc):
        return False

    def read(self, _size=-1):
        data, self.data = self.data, b""
        return data


def _downloader(data):
    def opener(_request, timeout=None):
        assert timeout, "downloads must have a timeout"
        return _Response(data)
    return opener


def _wire_versions(monkeypatch, current="", downloaded="2026.11.20"):
    """Patch version reads and installs to a path→version dict in this test."""
    versions = {}
    exe = os.path.join(updater.bin_dir(), updater.binary_name())
    if current:
        os.makedirs(os.path.dirname(exe), exist_ok=True)
        with open(exe, "wb") as handle:
            handle.write(b"old binary")
        versions[exe] = current

    real_install = updater.install

    def install(temp, target, replace=None):
        real_install(temp, target, replace=replace)
        versions[target] = downloaded

    monkeypatch.setattr(updater, "install", install)
    monkeypatch.setattr(
        updater, "local_version",
        lambda exe=None: versions.get(exe or updater.managed_exe() or "", ""),
    )
    return versions, exe


# --- versions ----------------------------------------------------------------
class TestVersions:
    def test_parse_and_compare_date_versions(self):
        assert updater.parse_version("2026.11.20") == (2026, 11, 20, 0)
        assert updater.is_newer("2026.11.20", "2025.12.31") is True
        assert updater.is_newer("2026.2.1", "2026.1.31") is True
        assert updater.is_newer("2026.11.20", "2026.11.20") is False
        assert updater.is_newer("2026.11.20", "2027.1.1") is False
        assert updater.is_newer("garbage", "2025.1.1") is False
        assert updater.is_newer("2026.1.1", "garbage") is True

    def test_local_version_reads_the_exe(self, monkeypatch, tmp_path):
        exe = tmp_path / updater.binary_name()
        exe.write_bytes(b"x")
        monkeypatch.setattr(updater, "managed_exe", lambda: str(exe))
        result = types.SimpleNamespace(stdout="yt-dlp 2026.11.20\n", returncode=0)
        monkeypatch.setattr(
            updater.subprocess, "run", lambda *a, **k: result
        )
        assert updater.local_version() == "2026.11.20"

    def test_local_version_is_empty_when_the_exe_fails(self, monkeypatch, tmp_path):
        exe = tmp_path / updater.binary_name()
        exe.write_bytes(b"x")
        monkeypatch.setattr(updater, "managed_exe", lambda: str(exe))
        result = types.SimpleNamespace(stdout="", returncode=1)
        monkeypatch.setattr(updater.subprocess, "run", lambda *a, **k: result)
        assert updater.local_version() == ""


# --- discovery and verification ----------------------------------------------
class TestReleaseLookup:
    def test_picks_the_binary_asset_and_checksum_file(self):
        release = updater.latest_release(fetch=_fetch(_release()))
        assert release["tag"] == "2026.11.20"
        assert release["url"] == "https://dl.example/yt-dlp-asset"
        assert release["checksum_url"] == "https://dl.example/SHA256SUMS"

    def test_a_bad_payload_is_not_fatal(self):
        assert updater.latest_release(fetch=_fetch(b"not json")) == {}

    def test_checksum_is_read_from_the_published_sums(self):
        digest = "a" * 64
        sums = f"{digest}  {updater.binary_name()}\n".encode()
        release = {"url": "https://dl.example/yt-dlp-asset",
                   "checksum_url": "https://dl.example/SHA256SUMS"}
        assert updater.expected_sha256(release, fetch=_fetch(_release(), sums)) == digest

    def test_a_magic_and_size_check_works_without_checksums(self, tmp_path):
        binary = tmp_path / "yt-dlp.exe"
        binary.write_bytes(b"MZ" + b"x" * (1024 * 1024))
        assert updater.looks_like_binary(str(binary)) is True
        tiny = tmp_path / "tiny.exe"
        tiny.write_bytes(b"MZ")
        assert updater.looks_like_binary(str(tiny)) is False


# --- the full check -----------------------------------------------------------
class TestCheckForUpdate:
    def test_installs_a_binary_on_first_launch(self, monkeypatch):
        versions, exe = _wire_versions(monkeypatch)
        payload = b"new binary bytes"
        release = _release()
        status = updater.check_for_update(
            frozen=True,
            settings={},
            fetch=_fetch(
                release,
                f"{hashlib.sha256(payload).hexdigest()}  {updater.binary_name()}\n".encode(),
            ),
            downloader=_downloader(payload),
        )
        assert status["state"] == "installed", status
        assert status["version"] == "2026.11.20"
        assert os.path.isfile(exe)
        assert versions[exe] == "2026.11.20"

    def test_updates_only_when_the_release_is_newer(self, monkeypatch):
        versions, exe = _wire_versions(monkeypatch, current="2025.1.1")
        status = updater.check_for_update(
            frozen=True,
            settings={},
            fetch=_fetch(_release(), b""),   # no sums: MZ/size check used
            downloader=_downloader(b"MZ" + b"x" * (1024 * 1024)),
        )
        assert status["state"] == "updated"
        assert versions[exe] == "2026.11.20"

    def test_a_current_binary_is_left_alone(self, monkeypatch):
        versions, exe = _wire_versions(monkeypatch, current="2027.1.1")
        status = updater.check_for_update(
            frozen=True,
            settings={},
            fetch=_fetch(_release()),
            downloader=_downloader(b"unused"),
        )
        assert status["state"] == "up_to_date"
        assert status["version"] == "2027.1.1"
        assert versions[exe] == "2027.1.1"  # original bytes still there

    def test_a_checksum_mismatch_discards_the_download(self, monkeypatch):
        versions, exe = _wire_versions(monkeypatch, current="2025.1.1")
        status = updater.check_for_update(
            frozen=True,
            settings={},
            fetch=_fetch(
                _release(),
                f'{"0" * 64}  {updater.binary_name()}\n'.encode(),
            ),
            downloader=_downloader(b"MZ" + b"x" * (1024 * 1024)),
        )
        assert status["state"] == "failed"
        assert "checksum" in status["detail"]
        assert versions[exe] == "2025.1.1"
        assert not os.path.exists(os.path.join(updater.bin_dir(), "yt-dlp.new")), \
            "staging file must be removed"

    def test_the_daily_limit_prevents_a_second_check(self, monkeypatch):
        _wire_versions(monkeypatch, current="2026.11.20")
        settings = {updater.LAST_CHECK_KEY: time.time()}

        def forbidden(_url, **_kwargs):
            raise AssertionError("a recent check must not touch the network")

        status = updater.check_for_update(
            frozen=True, settings=settings, fetch=forbidden
        )
        assert status["state"] == "up_to_date"

    def test_force_bypasses_the_daily_limit(self, monkeypatch):
        _wire_versions(monkeypatch, current="2026.11.20")
        status = updater.check_for_update(
            force=True,
            frozen=True,
            settings={updater.LAST_CHECK_KEY: time.time()},
            fetch=_fetch(_release()),
            downloader=_downloader(b"unused"),
        )
        assert status["state"] == "up_to_date"

    def test_source_runs_are_skipped_without_network(self, monkeypatch):
        def forbidden(_url, **_kwargs):
            raise AssertionError("source runs must not download anything")

        status = updater.check_for_update(frozen=False, settings={}, fetch=forbidden)
        assert status["state"] == "skipped"

    def test_a_busy_queue_defers_the_check(self, monkeypatch):
        _wire_versions(monkeypatch)
        status = updater.check_for_update(
            frozen=True, settings={}, busy=lambda: True,
        )
        assert status["state"] == "busy"
