"""Background workers for inspection and downloads.

Every worker reports its result with a *generation token* echoed in the payload.
The bridge compares the token against the current one and drops stale results —
``sender()`` identifies the signals object, never the ``QRunnable``, so an
identity check cannot work.
"""
from __future__ import annotations

import json
import threading

from PySide6.QtCore import QObject, QRunnable, QTimer, Signal, Slot

from src import media_source

from app.thumbnail import cache_thumbnail


class InfoSignal(QObject):
    done = Signal(str)


class DownloadSignal(QObject):
    progress = Signal(str)
    percent = Signal(int)
    done = Signal(str)


class InfoWorker(QRunnable):
    """Inspects a URL for available formats and subtitle tracks."""

    def __init__(self, url: str, token: int = 0) -> None:
        super().__init__()
        self.url = url
        self.token = token
        self.signals = InfoSignal()
        self._canceled = threading.Event()

    def cancel(self) -> None:
        """Stop the probe at its next check; a late answer is never emitted."""
        self._canceled.set()

    def is_canceled(self) -> bool:
        return self._canceled.is_set()

    @Slot()
    def run(self) -> None:
        if self.is_canceled():
            return
        try:
            info = media_source.inspect_video(
                self.url, cancel_check=self.is_canceled)
            if self.is_canceled():
                return
            # QML cannot load remote images in the frozen build, so hand it a
            # cached local file instead ("" when the fetch fails).
            info["thumbnail"] = cache_thumbnail(
                str(info.get("video_id") or ""), str(info.get("thumbnail") or "")
            )
            if self.is_canceled():
                return
            self.signals.done.emit(f"INFO:{self.token}|" + json.dumps(info))
        except Exception as exc:  # noqa: BLE001 - surfaced to the user
            if self.is_canceled():
                return
            self.signals.done.emit(f"INFOERROR:{self.token}|{exc}")


class PlaylistWorker(QRunnable):
    """Enumerates a playlist cheaply with ``--flat-playlist``.

    Emits ``PLAYLIST:<token>|{}`` when the URL turns out not to be a
    playlist, so the bridge can fall back to a plain inspection without
    re-parsing the outcome.
    """

    def __init__(self, url: str, token: int = 0) -> None:
        super().__init__()
        self.url = url
        self.token = token
        self.signals = InfoSignal()
        self._canceled = threading.Event()

    def cancel(self) -> None:
        self._canceled.set()

    def is_canceled(self) -> bool:
        return self._canceled.is_set()

    @Slot()
    def run(self) -> None:
        if self.is_canceled():
            return
        try:
            info = media_source.inspect_playlist(
                self.url, cancel_check=self.is_canceled)
            if self.is_canceled():
                return
            self.signals.done.emit(
                f"PLAYLIST:{self.token}|" + json.dumps(info or {}))
        except Exception as exc:  # noqa: BLE001 - surfaced to the user
            if self.is_canceled():
                return
            self.signals.done.emit(f"PLAYLISTERROR:{self.token}|{exc}")


class UpdateSignal(QObject):
    done = Signal(str)


class UpdateWorker(QRunnable):
    """Check for a newer yt-dlp once and install it without touching the GUI.

    The payload is a JSON status dict from ``src.ytdlp_update``; the bridge owns
    the decision of what to show for it. ``busy`` is polled again just before the
    replace so a binary is never swapped under a download that started meanwhile.
    """

    def __init__(self, settings=None, busy=None, force: bool = False) -> None:
        super().__init__()
        self.settings = settings
        self.busy = busy
        self.force = force
        self.signals = UpdateSignal()
        self._canceled = threading.Event()

    def cancel(self) -> None:
        self._canceled.set()

    @Slot()
    def run(self) -> None:
        try:
            from src import ytdlp_update

            status = ytdlp_update.check_for_update(
                force=self.force,
                settings=self.settings,
                busy=self.busy,
            )
            if self.is_canceled():
                return
            self.signals.done.emit(json.dumps(status))
        except Exception as exc:  # noqa: BLE001 - a failed check must not kill a pool
            if not self.is_canceled():
                self.signals.done.emit(
                    json.dumps({"state": "failed", "detail": str(exc)}))

    def is_canceled(self) -> bool:
        return self._canceled.is_set()


class DownloadWorker(QRunnable):
    """Downloads the video, one subtitle track, or both legs of one operation.

    ``kind`` is ``"video"`` or ``"subtitle"``. The worker owns its yt-dlp
    process handle so the bridge can cancel it from the UI thread.
    """

    def __init__(
        self,
        kind: str,
        url: str,
        *,
        format_selector: str = "",
        out_template: str = "",
        token: int = 0,
        expect: dict | None = None,
        subtitle_lang: str = "",
        subtitle_kind: str = "",
    ) -> None:
        super().__init__()
        self.kind = kind
        self.url = url
        self.format_selector = format_selector
        self.out_template = out_template
        self.token = token
        self.expect = expect or None
        self.subtitle_lang = subtitle_lang
        self.subtitle_kind = subtitle_kind
        self.proc_ref: dict = {}
        self.canceled = False
        self.signals = DownloadSignal()

    def cancel(self) -> None:
        """Ask the child to stop, and make it stop two seconds later.

        ``terminate`` is only a request: a yt-dlp parked in a socket read can
        ignore it, and an orphan keeps writing into the download folder after
        the app has moved on. Waiting for the exit here would freeze the GUI
        thread on every Cancel click, so the escalation is a timer.
        """
        self.canceled = True
        proc = self.proc_ref.get("proc")
        if proc is None:
            return
        try:
            proc.terminate()
        except Exception:  # noqa: BLE001
            return
        QTimer.singleShot(2000, self.kill_child)

    def kill_child(self) -> None:
        """Force the child down if it is still running. Safe to call twice."""
        proc = self.proc_ref.get("proc")
        if proc is None:
            return
        try:
            if proc.poll() is None:
                proc.kill()
        except Exception:  # noqa: BLE001
            pass

    def _verify(self, path: str) -> str:
        """Warn (never fail) when the file differs from the requested format."""
        expect = self.expect
        if not expect or not path:
            return ""
        probe = media_source.probe_video_file(path)
        if not probe:
            return ""
        want_codec = (expect.get("codec") or "").strip().lower()
        want_height = int(expect.get("height") or 0)
        got_codec = (probe.get("codec") or "").strip().lower()
        got_height = int(probe.get("height") or 0)
        any_codec = bool(expect.get("cap")) or want_codec in ("", "best")

        problems = []
        if want_codec and got_codec and not any_codec and want_codec != got_codec:
            problems.append(
                f"codec {media_source._CODEC_LABEL.get(got_codec, got_codec)}"
                f" instead of {media_source._CODEC_LABEL.get(want_codec, want_codec)}"
            )
        if want_height and got_height:
            if expect.get("cap"):
                if got_height > want_height:
                    problems.append(f"{got_height}p instead of \u2264 {want_height}p")
            elif got_height != want_height:
                problems.append(f"{got_height}p instead of {want_height}p")
        if not problems:
            return ""
        return (
            "[warn] The downloaded file is "
            + " and ".join(problems)
            + ". The upstream service sometimes re-maps a stream; re-run the download "
              "or pick another resolution if this is not what you wanted."
        )

    @Slot()
    def run(self) -> None:
        try:
            if self.kind == "video":
                path = media_source.download_video(
                    self.url,
                    self.format_selector,
                    self.out_template,
                    progress_cb=lambda line: self.signals.progress.emit(line + "\n"),
                    percent_cb=self.signals.percent.emit,
                    proc_ref=self.proc_ref,
                    cancel_check=lambda: self.canceled,
                )
                if not path:
                    # yt-dlp exited 0 without naming a file (an output template
                    # that matched nothing on disk). Saying "Saved " and filing
                    # no library row is worse than admitting it failed.
                    raise RuntimeError(
                        "The download finished but no file was found. Nothing "
                        "was saved to the library - check that the download "
                        "folder still exists and try again."
                    )
                warning = self._verify(path)
                if warning:
                    self.signals.progress.emit(warning + "\n")
            else:
                path = media_source.download_subtitle(
                    self.url,
                    self.subtitle_lang,
                    self.out_template,
                    progress_cb=lambda line: self.signals.progress.emit(line + "\n"),
                    proc_ref=self.proc_ref,
                    cancel_check=lambda: self.canceled,
                    kind=self.subtitle_kind,
                )
            self.signals.done.emit(f"DONE:{self.token}|{self.kind}:{path}")
        except Exception as exc:  # noqa: BLE001 - surfaced to the user
            if self.canceled:
                self.signals.done.emit(f"CANCEL:{self.token}|{self.kind}")
            else:
                self.signals.done.emit(f"ERROR:{self.token}|{self.kind}:{exc}")
