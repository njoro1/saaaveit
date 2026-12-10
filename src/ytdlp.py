"""Locating and running yt-dlp — from source *and* from a frozen executable.

Normally the app shells out to ``yt-dlp`` (falling back to ``python -m yt_dlp``)
and streams its output, which is what :func:`run_ytdlp` does by default.

A PyInstaller one-file executable cannot do that: ``sys.executable`` is the app
itself, so ``python -m yt_dlp`` is impossible, and an external ``yt-dlp.exe``
cannot be assumed to exist on the end user's machine. For that case
:func:`run_ytdlp` calls :func:`yt_dlp.main` *inside* this process and captures
its output by temporarily swapping in a sink object for ``sys.stdout`` /
``sys.stderr``.

That bundled copy is fixed at build time. Once :mod:`src.ytdlp_update` has
installed a replaceable binary in the per-user app-data folder, a frozen build
prefers it and runs it as a child process instead — so a newer yt-dlp can be
installed without rebuilding the whole application. The bundled copy stays as
the fallback for first launch and for offline machines.

Staying on yt-dlp's CLI code path is deliberate: the output is byte-identical to
the subprocess version (the same ``[download] 42%``, ``[info]``, ``Destination:``
and ``Merging formats into`` lines), so all existing parsing keeps working — and
a ``--windowed`` build, where ``sys.stdout`` is ``None``, works too instead of
crashing on the first write.

Deliberately free of intra-package imports so both :mod:`src.fetch_subs` and
:mod:`src.media_source` can use it without an import cycle.
"""
from __future__ import annotations

import json
import os
import shutil
import subprocess
import sys
import threading
import time

# Hide the console window that would otherwise flash up on every call.
_SUBPROCESS_CREATION_FLAGS = 0
if os.name == "nt":
    _SUBPROCESS_CREATION_FLAGS = getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000)

_TRUTHY = ("1", "true", "yes", "on")

# yt-dlp is not re-entrant: ``main()`` flips process-wide globals ("IN_CLI") and
# writes to the redirected ``sys.stdout``. Serialising in-process calls keeps two
# concurrent downloads from interleaving their output into one stream.
_INPROC_LOCK = threading.RLock()


class YtdlpError(RuntimeError):
    """Base class for "yt-dlp could not be run" failures."""

    kind = "unavailable"

    def __init__(self, message: str = "", output: str = "") -> None:
        super().__init__(message or self.kind)
        self.output = output


class YtdlpUnavailable(YtdlpError):
    """yt-dlp is neither installed nor bundled into this build."""

    kind = "unavailable"


class YtdlpTimeout(YtdlpError):
    """yt-dlp did not finish within the allotted time."""

    kind = "timeout"


class YtdlpCancelled(YtdlpError):
    """The caller asked an inspection to stop before it produced a result."""

    kind = "cancelled"


class YtdlpFailed(YtdlpError):
    """yt-dlp ran but exited with a non-zero status."""

    kind = "failed"

    def __init__(self, code: int, output: str = "") -> None:
        super().__init__(f"yt-dlp exited with status {code}", output)
        self.code = code


class _Cancelled(Exception):
    """Internal: raised inside yt-dlp when the caller asked it to stop."""


class _LineSink:
    """Minimal writable stream that forwards yt-dlp's output one line at a time.

    yt-dlp writes through ``write_string()``, which only needs ``write()`` and
    ``flush()`` and degrades gracefully when ``mode``/``buffer`` are absent. It
    is also the cancellation point: without a subprocess there is nothing to
    terminate, so an abort is raised from inside yt-dlp's own write call. That
    unwinds the download (yt-dlp may turn it into an error report, which is
    fine — the caller already knows ``cancel_check()`` is true).
    """

    def __init__(self, on_line=None, cancel_check=None, collector=None) -> None:
        self._on_line = on_line
        self._cancel_check = cancel_check
        self._collector = collector
        self._buf = ""

    def write(self, s) -> int:
        if isinstance(s, bytes):
            s = s.decode("utf-8", "replace")
        if self._cancel_check is not None and self._cancel_check():
            raise _Cancelled()
        self._buf += s
        while "\n" in self._buf:
            line, self._buf = self._buf.split("\n", 1)
            self._emit(line.rstrip("\r"))
        return len(s)

    def _emit(self, line: str) -> None:
        if self._collector is not None:
            self._collector.append(line)
        if self._on_line is not None and self._on_line(line) is False:
            raise _Cancelled()

    def flush(self) -> None:
        return None

    def isatty(self) -> bool:
        """Pretend not to be a terminal so yt-dlp skips ANSI/VT formatting."""
        return False

    def drain(self) -> None:
        """Emit a trailing partial line (yt-dlp's last write may lack ``\\n``)."""
        rest, self._buf = self._buf, ""
        if rest.strip():
            self._emit(rest.rstrip("\r"))


def is_frozen() -> bool:
    """True when running as a PyInstaller (or similar) bundled executable."""
    return bool(getattr(sys, "frozen", False))


def _explicit_exe() -> str | None:
    """A yt-dlp executable pinned by the operator via ``YT_DLP_BIN``."""
    env = os.environ.get("YT_DLP_BIN", "").strip()
    if env and (shutil.which(env) or os.path.exists(env)):
        return env
    return None


def _managed_exe() -> str | None:
    """The replaceable binary installed by :mod:`src.ytdlp_update`, if any.

    Imported lazily so this module keeps its "no intra-package imports" rule
    and can be used by the updater without a cycle.
    """
    try:
        from .ytdlp_update import managed_exe
    except Exception:  # noqa: BLE001 - a missing helper must not break downloads
        return None
    return managed_exe()


def yt_dlp_cmd() -> list[str]:
    """Resolve the yt-dlp command prefix used to *spawn* yt-dlp.

    Order: the ``YT_DLP_BIN`` environment variable (absolute path or command
    name), the updater-managed binary in app data when frozen, ``yt-dlp`` on
    PATH for source runs, then ``python -m yt_dlp``.

    When :func:`use_inprocess` is true this prefix is never executed — the
    in-process runner strips it and calls :func:`yt_dlp.main` directly. In a
    frozen build without a managed binary the last form is only that placeholder.
    """
    exe = _explicit_exe()
    if exe:
        return [exe]
    if is_frozen():
        managed = _managed_exe()
        if managed:
            return [managed]
        return [sys.executable, "-m", "yt_dlp"]
    exe = shutil.which("yt-dlp")
    if exe:
        return [exe]
    return [sys.executable, "-m", "yt_dlp"]


def use_inprocess() -> bool:
    """True when yt-dlp must run inside this process rather than as a child."""
    if os.environ.get("YT_DLP_INPROC", "").strip().lower() in _TRUTHY:
        return True
    # A frozen app has no interpreter to spawn and cannot rely on an external
    # yt-dlp.exe being installed, so its bundled copy is the fallback — unless
    # the operator pinned a binary, or the updater installed one, in which case
    # that child process is used instead.
    if is_frozen():
        return _explicit_exe() is None and _managed_exe() is None
    return False


def yt_dlp_available() -> bool:
    """True when yt-dlp can actually be invoked in this environment."""
    if use_inprocess():
        try:
            from importlib import import_module

            import_module("yt_dlp")
        except Exception:  # noqa: BLE001
            return False
        return True
    cmd = yt_dlp_cmd()
    if len(cmd) > 1 and cmd[1] == "-m":
        try:
            from importlib.util import find_spec

            return find_spec("yt_dlp") is not None
        except Exception:  # noqa: BLE001
            return False
    return bool(cmd and (os.path.exists(cmd[0]) or shutil.which(cmd[0])))


def _strip_launcher(cmd: list[str]) -> list[str]:
    """Drop the executable/"python -m" prefix, leaving yt-dlp's own arguments.

    The caller builds ``yt_dlp_cmd() + [args]``; in-process we need just
    ``[args]``. Matching the launcher tokens (rather than assuming a count) keeps
    this correct for all three resolutions performed by :func:`yt_dlp_cmd`.
    """
    i = 0
    for token in cmd:
        s = str(token)
        base = os.path.basename(s).lower()
        if s in ("-m", "yt_dlp") or (s and s == sys.executable) or base.startswith("yt-dlp"):
            i += 1
            continue
        break
    return list(cmd[i:])


def _exit_code(code) -> int:
    """Normalise ``SystemExit.code`` (None / int / message string) to an int."""
    if code is None:
        return 0
    if isinstance(code, int):
        return code
    try:
        return int(code)
    except (TypeError, ValueError):
        return 1


def _run_inprocess(cmd: list[str], sink: _LineSink, err_sink: _LineSink | None = None) -> int:
    """Run ``yt_dlp.main()`` in this process, streaming output into ``sink``.

    ``err_sink`` keeps yt-dlp's diagnostics out of ``sink``, which matters for a
    caller that parses the machine-readable stream; without it both streams share
    one sink, which is what the line-by-line download reader wants.
    """
    try:
        import yt_dlp
    except Exception as exc:  # noqa: BLE001
        raise YtdlpUnavailable(f"yt-dlp is not available: {exc}") from exc

    argv = _strip_launcher(list(cmd))
    err = err_sink if err_sink is not None else sink
    saved = (sys.stdout, sys.stderr)
    rc = 0
    try:
        with _INPROC_LOCK:
            sys.stdout, sys.stderr = sink, err
            try:
                yt_dlp.main(argv)
            except SystemExit as exc:
                rc = _exit_code(exc.code)
            except _Cancelled:
                rc = 1
            finally:
                sys.stdout, sys.stderr = saved
    finally:
        sys.stdout, sys.stderr = saved
        for stream in (sink, err):
            try:
                stream.drain()
            except _Cancelled:
                pass
    return rc


def _terminate(proc: subprocess.Popen) -> None:
    try:
        proc.terminate()
        proc.wait(timeout=10)
    except Exception:  # noqa: BLE001
        try:
            proc.kill()
        except Exception:  # noqa: BLE001
            pass


def _run_subprocess(
    cmd: list[str],
    on_line=None,
    cancel_check=None,
    proc_ref: dict | None = None,
    env: dict | None = None,
) -> int:
    proc = subprocess.Popen(
        list(cmd),
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        creationflags=_SUBPROCESS_CREATION_FLAGS,
        env=env,
    )
    if proc_ref is not None:
        proc_ref["proc"] = proc
    if proc.stdout is not None:
        for line in proc.stdout:
            if cancel_check is not None and cancel_check():
                _terminate(proc)
                break
            if on_line is not None and on_line(line.rstrip("\r\n")) is False:
                _terminate(proc)
                break
    return proc.wait()


def run_ytdlp(
    cmd: list[str],
    on_line=None,
    cancel_check=None,
    proc_ref: dict | None = None,
    env: dict | None = None,
) -> int:
    """Run yt-dlp, handing each output line to ``on_line``.

    ``on_line(line)`` may return ``False`` to abort. Returns yt-dlp's exit code
    (0 on success). Dispatches to the subprocess or in-process implementation
    depending on :func:`use_inprocess`.
    """
    if use_inprocess():
        return _run_inprocess(cmd, _LineSink(on_line=on_line, cancel_check=cancel_check))
    return _run_subprocess(
        cmd, on_line=on_line, cancel_check=cancel_check, proc_ref=proc_ref, env=env
    )


def _deadline_check(timeout):
    """A ``cancel_check`` that fires once ``timeout`` seconds have elapsed.

    Best effort: it is only consulted when yt-dlp writes something, so it cannot
    interrupt a long silent network wait the way ``subprocess`` can.
    """
    if not timeout:
        return None
    deadline = time.monotonic() + float(timeout)
    return lambda: time.monotonic() > deadline


def run_ytdlp_capture(
    cmd: list[str],
    timeout: float | None = None,
    env: dict | None = None,
    cancel_check=None,
) -> str:
    """Run yt-dlp to completion and return its output as text.

    Used for ``--dump-json`` / ``--print`` style one-shot queries. Raises
    :class:`YtdlpUnavailable`, :class:`YtdlpTimeout`, :class:`YtdlpCancelled`
    or :class:`YtdlpFailed`.

    ``cancel_check`` is polled while the child runs, so cancelling an
    inspection terminates the probe instead of merely ignoring its answer.
    """
    if use_inprocess():
        # ``--dump-json`` is machine-readable output and yt-dlp puts its chatter
        # on stderr; merging the two would make the JSON unparseable. The error
        # text is still wanted, so the streams are kept apart and joined only
        # for a failure message.
        collected: list[str] = []
        errors: list[str] = []
        deadline = _deadline_check(timeout)
        checks = [check for check in (deadline, cancel_check) if check is not None]
        check = (lambda: any(item() for item in checks)) if checks else None
        sink = _LineSink(collector=collected, cancel_check=check)
        err_sink = _LineSink(collector=errors, cancel_check=check)
        rc = _run_inprocess(cmd, sink, err_sink=err_sink)
        out = "\n".join(collected)
        if rc != 0:
            report = "\n".join(errors).strip()
            if cancel_check is not None and cancel_check():
                raise YtdlpCancelled(report or "yt-dlp inspection canceled")
            # The in-process deadline is advisory, so a timeout surfaces here.
            if deadline is not None and deadline():
                raise YtdlpTimeout(report)
            raise YtdlpFailed(rc, report or out)
        return out

    try:
        proc = subprocess.Popen(
            list(cmd),
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            encoding="utf-8",
            errors="replace",
            creationflags=_SUBPROCESS_CREATION_FLAGS,
            env=env,
        )
    except FileNotFoundError as exc:
        raise YtdlpUnavailable(str(exc)) from exc

    deadline = time.monotonic() + float(timeout) if timeout else None
    try:
        while True:
            if cancel_check is not None and cancel_check():
                _terminate(proc)
                raise YtdlpCancelled("yt-dlp inspection canceled")
            slice_timeout = 0.1
            if deadline is not None:
                remaining = deadline - time.monotonic()
                if remaining <= 0:
                    _terminate(proc)
                    raise YtdlpTimeout("yt-dlp timed out")
                slice_timeout = min(slice_timeout, remaining)
            try:
                stdout, stderr = proc.communicate(timeout=slice_timeout)
                break
            except subprocess.TimeoutExpired:
                continue
    finally:
        # ``_terminate`` already reaped the child on the cancellation paths.
        if proc.poll() is None:
            _terminate(proc)

    if proc.returncode != 0:
        if cancel_check is not None and cancel_check():
            raise YtdlpCancelled(stderr or "yt-dlp inspection canceled")
        out = "".join(
            part for part in (stderr, stdout) if part
        ).strip()
        raise YtdlpFailed(proc.returncode, out)
    return stdout or ""


class _CollectingLogger:
    """yt-dlp's messages kept in memory instead of on a stream.

    The library API takes a logger rather than writing to ``sys.stdout``, which is
    what makes a probe concurrent-safe: no process-wide stream is redirected, so
    nothing has to be serialised against a running download.

    It is also the cancellation point for the library route: yt-dlp announces
    its fetch through those methods, so raising here unwinds ``extract_info``
    without waiting for the probe to finish.
    """

    def __init__(self, cancel_check=None) -> None:
        self.messages: list[str] = []
        self._cancel_check = cancel_check

    def _stopped(self) -> None:
        if self._cancel_check is not None and self._cancel_check():
            raise _Cancelled()

    def debug(self, msg) -> None:
        self._stopped()

    def info(self, msg) -> None:
        self._stopped()

    def warning(self, msg) -> None:
        self._stopped()
        self.messages.append(str(msg))

    def error(self, msg) -> None:
        self._stopped()
        self.messages.append(str(msg))


def _probe_opts(flat: bool, timeout: float | None, logger: _CollectingLogger) -> dict:
    opts = {
        "quiet": True,
        "no_warnings": True,
        "ignoreerrors": False,
        "skip_download": True,
        "noprogress": True,
        "logger": logger,
    }
    if timeout:
        opts["socket_timeout"] = float(timeout)
    if flat:
        # Enumerates a playlist without resolving a single entry, which is what
        # ``--flat-playlist`` does on the command line.
        opts["extract_flat"] = "in_playlist"
    else:
        opts["noplaylist"] = True
    return opts


def dump_info_json(
    url: str,
    *,
    flat: bool = False,
    timeout: float | None = None,
    cancel_check=None,
) -> str:
    """Return yt-dlp's info JSON for ``url`` — by whichever route this build can.

    Outside a bundled executable this is a CLI call (``--dump-json``, or
    ``--flat-playlist --dump-single-json`` when ``flat``), whose text is byte for
    byte what the rest of the app already parses.

    Inside one the CLI cannot serve a quick read: :func:`_run_inprocess` holds
    ``_INPROC_LOCK`` for the whole run, because ``yt_dlp.main()`` rewrites
    ``sys.stdout`` and flips process-wide flags. A download holds that lock for
    minutes, so a probe started behind it would simply wait — which is exactly how
    "inspecting the next video is slow while one downloads" feels. The library API
    touches no shared state, so a bundled build reads metadata through it and the
    form answers while a job runs.

    ``cancel_check`` is polled by both routes: the CLI child is terminated, and
    the library route raises out of yt-dlp's own logger.
    """
    if not use_inprocess():
        args = (
            ["--no-warnings", "--flat-playlist", "--dump-single-json"]
            if flat
            else ["--no-warnings", "--no-playlist", "--dump-json"]
        )
        return run_ytdlp_capture(
            yt_dlp_cmd() + args + [url],
            timeout=timeout,
            cancel_check=cancel_check,
        )

    try:
        import yt_dlp
    except Exception as exc:  # noqa: BLE001
        raise YtdlpUnavailable(f"yt-dlp is not available: {exc}") from exc

    logger = _CollectingLogger(cancel_check)
    try:
        if cancel_check is not None and cancel_check():
            raise _Cancelled()
        with yt_dlp.YoutubeDL(_probe_opts(flat, timeout, logger)) as ydl:
            info = ydl.extract_info(url, download=False)
            if cancel_check is not None and cancel_check():
                raise _Cancelled()
            if info is None:
                raise YtdlpFailed(1, "\n".join(logger.messages) or "no information")
            return json.dumps(
                ydl.sanitize_info(info), ensure_ascii=False, default=str
            )
    except _Cancelled as exc:
        raise YtdlpCancelled("yt-dlp inspection canceled") from exc
    except yt_dlp.utils.DownloadError as exc:
        if cancel_check is not None and cancel_check():
            raise YtdlpCancelled("yt-dlp inspection canceled") from exc
        raise YtdlpFailed(1, str(exc) or "\n".join(logger.messages)) from exc
    except YtdlpError:
        raise
    except Exception as exc:  # noqa: BLE001 - yt-dlp raises whatever it likes
        if cancel_check is not None and cancel_check():
            raise YtdlpCancelled("yt-dlp inspection canceled") from exc
        raise YtdlpFailed(1, f"{type(exc).__name__}: {exc}") from exc
