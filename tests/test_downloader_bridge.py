"""The download queue: many jobs committed, two legs each, one at a time.

The behaviour these tests pin down is the whole point of the app:

  * the video leg runs first, then the selected subtitle leg,
  * a *failed* video leg still lets the subtitle leg run,
  * each leg reports its own outcome, and the history records what succeeded,
  * cancelling stops the operation and says so,
  * the subtitle preselection follows the persisted default,
  * a second download waits its turn instead of being refused, and is filed
    under the picks it was queued with rather than the ones on screen now.
"""
from __future__ import annotations

import json
import os
import threading
import time

import pytest

from src import store, media_source


def _matrix() -> tuple[dict, dict]:
    return media_source._build_matrix([
        {"format_id": "401", "ext": "mp4", "height": 1080,
         "vcodec": "av01.0.13M.10", "acodec": "none", "tbr": 5000,
         "filesize": 40_000_000, "fps": 30},
        {"format_id": "140", "ext": "m4a", "height": None,
         "vcodec": "none", "acodec": "mp4a.40.2", "tbr": 128,
         "filesize": 4_000_000},
    ])[2:]


# The queue tests need several distinct videos; the id is what the fakes name
# their saved files after, so one url cannot stand in for another.
URL_A = "https://example.com/video?v=dQw4w9WgXcQ"
URL_B = "https://example.com/video?v=abcdefghijk"
URL_C = "https://example.com/video?v=lmnopqrstuv"


def _vid(url: str) -> str:
    return url.rpartition("=")[2]


def _payload(language="ja", tracks=None, video_id="dQw4w9WgXcQ", title="Test video") -> dict:
    matrix, best = _matrix()
    return {
        "title": title,
        "video_id": video_id,
        "language": language,
        "codecs": ["av1"],
        "resolutions": [1080],
        "matrix": matrix,
        "best": best,
        "codecs_available": {"av1": True, "vp9": False, "h264": False},
        "subtitle_tracks": tracks if tracks is not None else [
            {"code": "ja", "name": "Japanese", "kind": "manual",
             "label": "Japanese · manual", "isOriginal": True},
            {"code": "en", "name": "English", "kind": "manual",
             "label": "English · manual", "isOriginal": False},
        ],
        "default_subtitle_track": "ja" if language == "ja" else "",
    }


def _install(bridge, payload) -> None:
    bridge._info_gen += 1
    bridge._on_info_done(f"INFO:{bridge._info_gen}|" + json.dumps(payload))


def _set_url(bridge, url: str) -> None:
    """Assign the URL without letting the setter start a real inspection.

    ``DownloaderBridge.url`` calls ``inspect()`` for any non-empty value, which
    spawns a worker that reaches the network. Tests feed synthetic ``INFO:``
    payloads instead, so the setter must be bypassed — otherwise a failing live
    request races the assertions (and, once the bridge is gone, aborts the run
    with ``RuntimeError: Signal source has been deleted``).
    """
    bridge._url = url
    bridge._notify_form_changed()


@pytest.fixture()
def ready(bridge, tmp_path, monkeypatch):
    """A bridge with a URL, an inspected video and a writable temp output dir.

    Preselection is opt-in since the shipped default became "none", so the
    combined-download tests ask for it explicitly here.
    """
    _set_url(bridge, URL_A)
    bridge._download_dir = str(tmp_path)
    bridge.defaultSubtitleTrack = "original"
    _install(bridge, _payload())
    monkeypatch.setattr(media_source, "probe_video_file", lambda path: {})
    return bridge


def _job(bridge, **fields):
    """A job holding the bridge's current picks, for tests that seed a result.

    ``_record`` files what the *job* described rather than what the form says
    now, so a test planting a library row has to hand it one. The fields mirror
    what ``_capture_job`` freezes, so a seeded row reads like a real one.
    """
    from app.queue import QueueJob

    job = QueueJob(
        id=1,
        url=bridge._url,
        video_id=bridge._video_id,
        title=bridge._title,
        duration=bridge._duration,
        codec=bridge._selected_codec,
        resolution=str(bridge._selected_resolution),
        format_selector=bridge._selector(),
        format_label=bridge.selectedFormatLabel,
        out_base=bridge._out_template(),
        download_dir=bridge.downloadDir,
        subtitle_lang=bridge._selected_subtitle,
        subtitle_kind=bridge._selected_subtitle_kind(),
        subtitle_label=(
            bridge.selectedSubtitleLabel if bridge._selected_subtitle else ""
        ),
    )
    for name, value in fields.items():
        setattr(job, name, value)
    return job


def _record(bridge, path: str, kind: str = "video") -> None:
    """File one saved path in the library, the way a finished job does."""
    bridge._record(_job(bridge), str(path), kind)


def _wait(predicate, timeout=8.0) -> bool:
    from PySide6.QtWidgets import QApplication

    deadline = time.time() + timeout
    while time.time() < deadline:
        QApplication.processEvents()
        if predicate():
            return True
        time.sleep(0.01)
    QApplication.processEvents()
    return bool(predicate())


FINISHED = ("done", "failed", "cancelled")


def _settled(bridge) -> bool:
    """True once every queued job has reached a final state and the lane is free."""
    rows = bridge.queueRows
    return (
        not bridge.downloadRunning
        and bridge.pendingCount == 0
        and all(row["state"] in FINISHED for row in rows)
    )


def _states(bridge) -> list:
    return [row["state"] for row in bridge.queueRows]


def _blocking_fakes(request, monkeypatch, tmp_path, fail_on: str = ""):
    """Download fakes that leave the first job in flight until told to let go.

    A queue is only really being tested while one download is still running, so
    the legs block on an event instead of returning at once, and honour
    ``cancel_check`` the way the real downloader does. Returns the urls fetched,
    the ``(url, selector)`` pairs the video leg was really handed, and the event
    that lets the legs finish.

    The event is set on teardown as well: a test that fails before releasing it
    would otherwise leave a pool thread spinning, and ``QThreadPool``'s
    destructor waits for its threads, so the whole session would hang.
    """
    calls: list[str] = []
    seen: list[tuple] = []
    release = threading.Event()
    request.addfinalizer(release.set)

    def fake_video(url, selector, out, **kwargs):
        calls.append(url)
        seen.append((url, selector))
        cancel_check = kwargs.get("cancel_check")
        while not release.is_set():
            if cancel_check and cancel_check():
                raise RuntimeError("Download canceled.")
            time.sleep(0.01)
        if fail_on and fail_on in url:
            raise RuntimeError("HTTP Error 403: Forbidden")
        path = tmp_path / f"Video [{_vid(url)}].mp4"
        path.write_bytes(b"v")
        return str(path)

    def fake_sub(url, lang, out, kind="", **kwargs):
        calls.append(url)
        if fail_on and fail_on in url:
            raise RuntimeError("HTTP Error 403: Forbidden")
        path = tmp_path / f"Video [{_vid(url)}].{lang}.srt"
        path.write_text("1\n", encoding="utf-8")
        return str(path)

    monkeypatch.setattr(media_source, "download_video", fake_video)
    monkeypatch.setattr(media_source, "download_subtitle", fake_sub)
    return calls, seen, release


def _inspect_another(bridge, url: str, video_id: str, title: str) -> None:
    """Move the form on to a second video, the way the user does mid-batch."""
    _set_url(bridge, url)
    _install(bridge, _payload(video_id=video_id, title=title))


class TestCombinedDownload:
    def test_video_then_subtitle_and_both_outcomes(self, ready, tmp_path, monkeypatch):
        calls: list[str] = []

        def fake_video(url, selector, out, **kwargs):
            calls.append("video")
            path = tmp_path / "Video [dQw4w9WgXcQ].mp4"
            path.write_bytes(b"v")
            return str(path)

        def fake_sub(url, lang, out, kind="", **kwargs):
            calls.append(f"subtitle:{lang}:{kind}")
            path = tmp_path / "Video [dQw4w9WgXcQ].ja.srt"
            path.write_text("1\n", encoding="utf-8")
            return str(path)

        monkeypatch.setattr(media_source, "download_video", fake_video)
        monkeypatch.setattr(media_source, "download_subtitle", fake_sub)

        ready.download()
        assert _wait(lambda: not ready.downloadRunning), ready.downloadStatus

        assert calls == ["video", "subtitle:ja:manual"], calls
        assert ready.videoOutcome == "ok"
        assert ready.subtitleOutcome == "ok"
        assert ready.downloadedVideo.endswith(".mp4")
        assert ready.downloadedSubtitle.endswith(".ja.srt")
        assert ready.downloadProgress == 100
        assert ready.downloadStage == "done"
        assert ready.statusState == "done"

        rows = ready.history
        assert [row["kind"] for row in rows] == ["subtitle", "video"], rows
        assert all(row["exists"] for row in rows)

    def test_a_failed_video_leg_does_not_suppress_the_subtitle(
        self, ready, tmp_path, monkeypatch
    ):
        calls: list[str] = []

        def fake_video(url, selector, out, **kwargs):
            calls.append("video")
            raise RuntimeError("HTTP Error 403: Forbidden")

        def fake_sub(url, lang, out, kind="", **kwargs):
            calls.append("subtitle")
            path = tmp_path / "Video [dQw4w9WgXcQ].ja.srt"
            path.write_text("1\n", encoding="utf-8")
            return str(path)

        monkeypatch.setattr(media_source, "download_video", fake_video)
        monkeypatch.setattr(media_source, "download_subtitle", fake_sub)

        ready.download()
        assert _wait(lambda: not ready.downloadRunning), ready.downloadStatus

        assert calls == ["video", "subtitle"], calls
        assert ready.videoOutcome == "failed"
        assert ready.subtitleOutcome == "ok"
        assert "403" in ready.downloadError
        # The subtitle still landed, and the status line says what succeeded.
        assert ready.downloadedSubtitle != ""
        assert ready.history and ready.history[0]["kind"] == "subtitle"
        assert "subtitle" in ready.statusMessage.lower()

    def test_a_failed_subtitle_leg_keeps_the_video(
        self, ready, tmp_path, monkeypatch
    ):
        def fake_video(url, selector, out, **kwargs):
            path = tmp_path / "Video.mp4"
            path.write_bytes(b"v")
            return str(path)

        def fake_sub(url, lang, out, kind="", **kwargs):
            raise RuntimeError("The ja subtitle track could not be downloaded.")

        monkeypatch.setattr(media_source, "download_video", fake_video)
        monkeypatch.setattr(media_source, "download_subtitle", fake_sub)

        ready.download()
        assert _wait(lambda: not ready.downloadRunning), ready.downloadStatus

        assert ready.videoOutcome == "ok"
        assert ready.subtitleOutcome == "failed"
        assert ready.history and ready.history[0]["kind"] == "video"
        # A missing subtitle must not be reported as a completed download, and
        # must not retire the primary button the user needs to retry it.
        assert ready.primaryAction == "download"
        assert "subtitle" in ready.statusMessage.lower()
        assert "could not be downloaded" in ready.statusMessage
        row = ready.queueRows[0]
        assert row["videoOutcome"] == "ok"
        assert row["subtitleOutcome"] == "failed"

    def test_no_subtitle_selected_downloads_video_only(
        self, ready, tmp_path, monkeypatch
    ):
        calls: list[str] = []
        monkeypatch.setattr(
            media_source, "download_video",
            lambda url, selector, out, **kw: (
                calls.append("video"),
                str((tmp_path / "v.mp4")),
            )[1],
        )
        monkeypatch.setattr(
            media_source, "download_subtitle",
            lambda *a, **k: pytest.fail("no subtitle leg should run"),
        )
        ready.selectedSubtitleTrack = ""

        ready.download()
        assert _wait(lambda: not ready.downloadRunning), ready.downloadStatus

        assert calls == ["video"]
        assert ready.videoOutcome == "ok"
        assert ready.subtitleOutcome == "skipped"
        assert ready.downloadProgress == 100

    def test_subtitle_only_does_not_touch_the_video(
        self, ready, tmp_path, monkeypatch
    ):
        monkeypatch.setattr(
            media_source, "download_video",
            lambda *a, **k: pytest.fail("video leg should not run"),
        )
        monkeypatch.setattr(
            media_source, "download_subtitle",
            lambda url, lang, out, kind="", **kw: str(tmp_path / "s.srt"),
        )
        ready.downloadSubtitleOnly()
        assert _wait(lambda: not ready.downloadRunning), ready.downloadStatus

        assert ready.videoOutcome == "skipped"
        assert ready.subtitleOutcome == "ok"


class TestProgressBarHonesty:
    def test_new_inspection_drops_the_stale_completion(self, ready, tmp_path, monkeypatch):
        def fake_video(url, selector, out, **kw):
            path = tmp_path / "v.mp4"
            path.write_bytes(b"v")
            return str(path)

        monkeypatch.setattr(media_source, "download_video", fake_video)
        ready.selectedSubtitleTrack = ""
        ready.download()
        assert _wait(lambda: not ready.downloadRunning), ready.downloadStatus
        assert ready.downloadProgress == 100

        _inspect_another(ready, URL_B, "otherid", "Second video")
        assert ready.downloadProgress == 0
        assert ready.downloadStage == ""
        assert ready.videoOutcome == ""

    def test_the_audio_fragment_cannot_rewind_the_bar(self, ready):
        """DASH reports a second 0→100 sweep for the audio stream.

        ``_PROGRESS_RE`` matches every fragment, so without a monotonic clamp
        the bar walks backwards mid-job.
        """
        from app.queue import QueueJob

        job = QueueJob(id=99, url=URL_A)
        ready._active = job
        try:
            ready._on_video_percent(100)
            ready._on_video_percent(20)
            assert job.progress == 100
        finally:
            ready._active = None

    def test_percent_stays_inside_the_leg_it_was_mapped_to(self, ready):
        from app.queue import QueueJob

        job = QueueJob(id=98, url=URL_A, subtitle_leg_wanted=True)
        ready._active = job
        try:
            ready._on_video_percent(60)
            assert job.progress == 51
            ready._on_video_percent(100)
            assert job.progress == 85
            ready._on_video_percent(0)
            assert job.progress == 85
        finally:
            ready._active = None


class TestCancel:
    def test_cancel_stops_the_operation_and_reports_it(
        self, ready, tmp_path, monkeypatch
    ):
        started: list[bool] = []

        def slow_video(url, selector, out, **kwargs):
            started.append(True)
            cancel_check = kwargs.get("cancel_check")
            for _ in range(400):
                if cancel_check and cancel_check():
                    raise RuntimeError("Download canceled.")
                time.sleep(0.01)
            raise RuntimeError("timed out")

        monkeypatch.setattr(media_source, "download_video", slow_video)
        monkeypatch.setattr(
            media_source, "download_subtitle",
            lambda *a, **k: pytest.fail("cancel must not start the subtitle leg"),
        )

        ready.download()
        assert _wait(lambda: started), "the video leg never started"
        ready.cancelDownload()
        assert _wait(lambda: not ready.downloadRunning), ready.downloadStatus

        assert ready.videoOutcome == "cancelled"
        assert ready.statusState == "cancelled"
        assert "cancel" in ready.statusMessage.lower()


class TestSilentSuccess:
    """A run that names no file saved nothing, whatever its exit code said."""

    def test_an_unnamed_output_is_a_failure_not_an_empty_saved_line(
        self, ready, monkeypatch
    ):
        monkeypatch.setattr(
            media_source, "download_video",
            lambda url, selector, out, **kw: "")
        ready.selectedSubtitleTrack = ""

        ready.download()
        assert _wait(lambda: not ready.downloadRunning), ready.downloadStatus
        assert ready.videoOutcome == "failed"
        assert ready.statusState == "failed"
        assert ready.downloadedVideo == ""
        assert ready.historyCount == 0
        assert "no file" in ready.statusMessage.lower(), ready.statusMessage


class TestChildProcessIsStopped:
    """``cancel`` asks; a child that ignores the ask is made to stop."""

    class _Proc:
        def __init__(self, replies: bool) -> None:
            self.replies = replies
            self.terminated = False
            self.killed = False

        def terminate(self) -> None:
            self.terminated = True

        def poll(self):
            return 0 if (self.replies or self.killed) else None

        def kill(self) -> None:
            self.killed = True

    def _worker(self, proc):
        from app.workers import DownloadWorker

        worker = DownloadWorker("video", "https://example.it/watch?v=abc")
        worker.proc_ref["proc"] = proc
        return worker

    def test_asking_stops_a_listening_child_without_killing_it(self):
        worker = self._worker(self._Proc(replies=True))
        worker.cancel()
        assert worker.canceled is True
        assert worker.proc_ref["proc"].terminated is True
        assert worker.proc_ref["proc"].killed is False

    def test_a_child_that_ignored_the_ask_is_forced_down(self):
        proc = self._Proc(replies=False)
        worker = self._worker(proc)
        worker.cancel()
        assert proc.killed is False, "the kill belongs to the follow-up, not now"
        worker.kill_child()
        assert proc.killed is True

    def test_killing_a_finished_child_is_harmless(self):
        proc = self._Proc(replies=True)
        worker = self._worker(proc)
        worker.kill_child()
        assert proc.killed is False

    def test_nothing_is_killed_when_no_child_ran(self):
        worker = self._worker(None)
        worker.cancel()
        worker.kill_child()
        assert worker.canceled is True


class TestQuitDuty:
    """``shutdown`` is the last write and the last chance to stop a child."""

    class _Proc:
        def __init__(self) -> None:
            self.terminated = False
            self.killed = False

        def terminate(self) -> None:
            self.terminated = True

        def poll(self):
            return None if not self.killed else 0

        def kill(self) -> None:
            self.killed = True

    def test_a_pending_inspection_never_fires_after_quit(self, bridge, monkeypatch):
        probed = []
        monkeypatch.setattr(
            bridge, "_start_video_inspection", lambda url: probed.append(url))

        bridge.url = URL_A
        assert bridge._inspect_timer.isActive(), "typing should arm the beat"
        bridge.shutdown()
        assert bridge._inspect_timer.isActive() is False
        # Longer than the debounce: the beat is disarmed, not merely late.
        _wait(lambda: False, timeout=0.8)
        assert probed == []

    def test_a_stubborn_child_is_stopped_on_the_way_out(self, bridge):
        from app.workers import DownloadWorker

        proc = self._Proc()
        worker = DownloadWorker("video", URL_A)
        worker.proc_ref["proc"] = proc
        bridge._video_worker = worker

        bridge.shutdown()

        assert worker.canceled is True
        assert proc.terminated is True
        assert proc.killed is True, "a child that ignored the ask must be forced down"

    def test_quit_leaves_nothing_unwritten(self, bridge, tmp_path, monkeypatch):
        writes = []
        real_sync = bridge._settings.sync
        monkeypatch.setattr(
            bridge._settings, "sync", lambda: (writes.append(1), real_sync())[1])
        path = tmp_path / "a.mp4"
        path.write_bytes(b"x")
        _record(bridge, path)
        assert bridge.dirty is True

        bridge.shutdown()

        assert bridge.dirty is False
        assert writes, "quit is the flush the debounce was counting on"


class TestQueue:
    """Commit several jobs while the first is still running; they go one at a time."""

    def test_a_second_download_waits_its_turn(self, ready, request, tmp_path, monkeypatch):
        calls, _, release = _blocking_fakes(request, monkeypatch, tmp_path)

        ready.download()
        assert _wait(lambda: calls == [URL_A]), "the first job never started"
        _inspect_another(ready, URL_B, "abcdefghijk", "Second video")
        ready.download()

        assert ready.queueCount == 2
        assert _states(ready) == ["running", "queued"]
        assert calls == [URL_A], "the queue put a second download on the wire"
        assert ready.pendingCount == 1

        release.set()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        # Both legs of the first job finish before the second job starts.
        assert calls == [URL_A, URL_A, URL_B, URL_B], calls
        assert _states(ready) == ["done", "done"]
        assert ready.downloadProgress == 100

    def test_a_queued_job_keeps_the_picks_it_was_committed_with(
        self, ready, request, tmp_path, monkeypatch
    ):
        """The form moves on; the job must not.

        Reading the selection at completion time instead of at enqueue time is
        the failure a queue makes possible: the second video would download the
        first one's stream, and both would be filed under the last title.
        """
        calls, seen, release = _blocking_fakes(request, monkeypatch, tmp_path)
        _install(ready, _wide_payload())
        ready.pickFormat("av1", 1080)
        selector_a = ready._selector()

        ready.download()
        assert _wait(lambda: calls == [URL_A]), "the first job never started"

        _set_url(ready, URL_B)
        _install(ready, _wide_payload(video_id="abcdefghijk", title="Second video"))
        ready.pickFormat("vp9", 720)
        selector_b = ready._selector()
        assert selector_a != selector_b, "the two picks are indistinguishable"

        ready.download()
        assert [job.format_selector for job in ready._queue] == [selector_a, selector_b]

        release.set()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert seen == [(URL_A, selector_a), (URL_B, selector_b)], seen

        videos = [row for row in ready.history if row["kind"] == "video"]
        labels = {row["formatLabel"] for row in ready.queueRows}
        assert {row["detail"] for row in videos} == labels
        titles = {e["title"] for e in ready._history if e["kind"] == "video"}
        assert titles == {"Test video", "Second video"}, ready._history

    def test_a_failed_job_does_not_stop_the_batch(self, ready, request, tmp_path, monkeypatch):
        calls, seen, release = _blocking_fakes(request, monkeypatch, tmp_path, fail_on="abcdefghijk")

        ready.download()
        assert _wait(lambda: calls == [URL_A])
        _inspect_another(ready, URL_B, "abcdefghijk", "Second video")
        ready.download()
        _inspect_another(ready, URL_C, "lmnopqrstuv", "Third video")
        ready.download()
        release.set()

        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert _states(ready) == ["done", "failed", "done"]
        assert [u for u, _ in seen] == [URL_A, URL_B, URL_C], seen
        # The dead link costs its own row and nothing else.
        assert ready.queueRows[1]["outcome"] == "failed"
        assert "403" in ready.queueRows[1]["error"]

    def test_the_exact_repeat_is_refused_while_it_is_still_work(
        self, ready, request, tmp_path, monkeypatch
    ):
        calls, _, release = _blocking_fakes(request, monkeypatch, tmp_path)

        ready.download()
        assert _wait(lambda: calls == [URL_A])
        ready.download()

        assert ready.queueCount == 1, "the same stream was queued twice"
        assert "already" in ready.statusMessage.lower()
        assert ready.pendingCount == 0

        release.set()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert _states(ready) == ["done"]

    def test_a_refused_repeat_is_announced_as_an_event(
        self, ready, request, tmp_path, monkeypatch
    ):
        """A refusal changes no count, so the card can only show it as an event."""
        calls, _, release = _blocking_fakes(request, monkeypatch, tmp_path)

        ready.download()
        assert _wait(lambda: calls == [URL_A])
        seen: list[str] = []
        ready.queueRejected.connect(seen.append)
        ready.download()

        assert ready.queueCount == 1
        assert len(seen) == 1, seen
        assert "already" in seen[0].lower()

        release.set()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus

    def test_a_finished_row_does_not_block_queuing_the_same_video_again(
        self, ready, request, tmp_path, monkeypatch
    ):
        """Refusing the repeat protects one file from two writers, no more.

        Once a job has saved, re-committing it is a deliberate re-download, and
        making the user hunt for a way to say so is a dead end.
        """
        _, _, release = _blocking_fakes(request, monkeypatch, tmp_path)
        release.set()

        ready.download()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        ready.download()
        assert _wait(lambda: ready.queueCount == 2), ready.statusMessage
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert _states(ready) == ["done", "done"]

    def test_cancel_stops_one_job_and_starts_the_next(self, ready, request, tmp_path, monkeypatch):
        calls, _, release = _blocking_fakes(request, monkeypatch, tmp_path)

        ready.download()
        assert _wait(lambda: calls == [URL_A])
        _inspect_another(ready, URL_B, "abcdefghijk", "Second video")
        ready.download()

        ready.cancelDownload()
        # Cancelling is about this job: the waiting one is still wanted.
        assert _wait(lambda: ready.queueRows[1]["state"] == "running"), ready.downloadStatus
        assert _states(ready)[0] == "cancelled"
        assert ready.queueRows[0]["outcome"] == "cancelled"
        assert "[canceled]" in ready.queueRows[0]["status"]

        release.set()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert _states(ready) == ["cancelled", "done"]
        assert ready.downloadedVideo.endswith("[abcdefghijk].mp4")

    def test_clear_queue_drops_the_waiting_jobs_only(self, ready, request, tmp_path, monkeypatch):
        calls, seen, release = _blocking_fakes(request, monkeypatch, tmp_path)

        ready.download()
        assert _wait(lambda: calls == [URL_A])
        _inspect_another(ready, URL_B, "abcdefghijk", "Second video")
        ready.download()
        _inspect_another(ready, URL_C, "lmnopqrstuv", "Third video")
        ready.download()
        assert ready.queueCount == 3

        ready.clearQueue()
        assert ready.queueCount == 1
        assert _states(ready) == ["running"]
        assert ready.downloadRunning is True

        release.set()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert [u for u, _ in seen] == [URL_A], "clearing dropped the running job too"

    def test_cancel_job_drops_a_waiting_job_and_leaves_the_running_one(
        self, ready, request, tmp_path, monkeypatch
    ):
        calls, _, release = _blocking_fakes(request, monkeypatch, tmp_path)

        ready.download()
        assert _wait(lambda: calls == [URL_A])
        _inspect_another(ready, URL_B, "abcdefghijk", "Second video")
        ready.download()
        _inspect_another(ready, URL_C, "lmnopqrstuv", "Third video")
        ready.download()

        ready.cancelJob(2)
        assert ready.queueCount == 2
        assert ready.queueRows[1]["videoId"] == "abcdefghijk"
        assert _states(ready) == ["running", "queued"]
        assert ready.downloadRunning is True

        ready.cancelJob(0)
        assert _wait(lambda: ready.queueRows[0]["state"] == "cancelled")
        assert ready.queueCount == 2, "cancelling the running row dropped the queue"

        release.set()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert _states(ready) == ["cancelled", "done"]

    def test_dismissing_a_finished_row_hides_it_without_losing_the_result(
        self, ready, request, tmp_path, monkeypatch
    ):
        _, _, release = _blocking_fakes(request, monkeypatch, tmp_path)
        release.set()

        ready.download()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        saved = ready.downloadedVideo

        ready.cancelJob(0)
        assert ready.queueCount == 0
        assert ready.downloadedVideo == saved, "the panel forgot what was saved"
        assert ready.historyCount == 2
        assert os.path.isfile(saved)

    def test_a_stored_queue_comes_back_waiting_and_stopped(self, bridge, tmp_path):
        """A restart restores the work, and starts none of it."""
        from app.bridge import DownloaderBridge
        from app.queue import QueueJob

        job = QueueJob(
            id=7, url=URL_A, video_id="dQw4w9WgXcQ", title="Test video",
            format_selector="bv[height<=1080]+ba[ext=m4a]", download_dir=str(tmp_path),
        )
        store.save_queue(store.settings(), [job.to_dict()])

        restored = DownloaderBridge()
        assert restored.queueCount == 1
        assert restored.downloadRunning is False
        assert restored.pendingCount == 1
        assert _states(restored) == ["queued"]
        assert restored.primaryAction == "start"
        # Ids keep counting from the restored jobs, or a new one would collide.
        assert restored._job_seq == 7

    def test_a_video_can_be_inspected_while_a_job_runs(self, ready, monkeypatch):
        """The form is not locked to the download any more.

        ``inspect_video`` and the thumbnail cache are the only two places this
        touches the network, so both are replaced; the worker still runs for
        real, which is the point - the inspection has to land behind a job.
        """
        from app import workers

        monkeypatch.setattr(
            media_source, "inspect_video",
            lambda url, **kwargs: _payload(video_id="abcdefghijk", title="Second video"),
        )
        monkeypatch.setattr(workers, "cache_thumbnail", lambda *a, **k: "")
        ready._download_running = True

        ready.inspect()
        assert _wait(lambda: ready.videoId == "abcdefghijk"), ready.statusMessage
        assert ready.videoTitle == "Second video"
        assert ready.selectedSubtitleTrack == "ja"

    def test_the_primary_action_names_what_the_button_means(
        self, ready, request, tmp_path, monkeypatch
    ):
        calls, _, release = _blocking_fakes(request, monkeypatch, tmp_path)

        assert ready.primaryAction == "download"
        ready.download()
        assert _wait(lambda: calls == [URL_A])
        assert ready.primaryAction == "queue"

        release.set()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        # The video on screen is now saved at the format on screen, so the
        # button stops offering to do it again.
        assert ready.primaryAction == "completed"
        ready.runPrimaryAction()
        assert "Already downloaded" in ready.statusMessage
        assert ready.queueCount == 1, "the completed action must not re-queue"

        # A different pick is a different download, so the button means it again.
        ready.pickFormat("av1", 1080)
        assert ready.primaryAction == "download"

    def test_run_primary_action_starts_a_stored_queue(
        self, clean_settings, tmp_path, monkeypatch
    ):
        from app.bridge import DownloaderBridge
        from app.queue import QueueJob

        def fake_video(url, selector, out, **kwargs):
            path = tmp_path / "restored.mp4"
            path.write_bytes(b"v")
            return str(path)

        monkeypatch.setattr(media_source, "download_video", fake_video)
        monkeypatch.setattr(
            media_source, "download_subtitle",
            lambda *a, **k: pytest.fail("no subtitle leg was queued"),
        )
        store.save_queue(store.settings(), [QueueJob(
            id=1, url=URL_A, video_id="dQw4w9WgXcQ", title="Test video",
            format_selector="bv+ba", download_dir=str(tmp_path),
        ).to_dict()])

        restored = DownloaderBridge()
        assert restored.primaryAction == "start"
        restored.runPrimaryAction()
        assert _wait(lambda: _settled(restored)), restored.downloadStatus

        assert _states(restored) == ["done"]
        # Nothing was inspected, so no video is on screen to call "completed" —
        # the button still means "download the URL in the field".
        assert restored.primaryAction == "download"
        assert restored.historyCount == 1


class TestCompletedAction:
    """Once the video on screen is saved at the format on screen, say so."""

    def _complete(self, ready, monkeypatch, tmp_path):
        def fake_video(url, selector, out, **kwargs):
            path = tmp_path / "done.mp4"
            path.write_bytes(b"v")
            return str(path)

        monkeypatch.setattr(media_source, "download_video", fake_video)
        monkeypatch.setattr(
            media_source, "download_subtitle", lambda *a, **k: None
        )
        ready.selectedSubtitleTrack = ""
        ready.download()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus

    def test_a_saved_download_retires_the_button(
        self, ready, monkeypatch, tmp_path
    ):
        self._complete(ready, monkeypatch, tmp_path)
        assert ready.primaryAction == "completed"

    def test_a_second_video_in_the_batch_keeps_it_live(
        self, ready, monkeypatch, tmp_path
    ):
        """Queueing another URL is work waiting, which outranks a finished one."""
        from app.queue import QueueJob

        self._complete(ready, monkeypatch, tmp_path)
        ready._queue.append(QueueJob(
            id=99, url=URL_B, video_id="lmnopqrstuv", title="Next",
            kind="video", format_selector="bv+ba", download_dir=str(tmp_path),
        ))
        ready.queueChanged.emit()
        assert ready.primaryAction == "start"

    def test_a_failed_job_is_not_reported_as_completed(
        self, ready, monkeypatch, tmp_path
    ):
        def boom(url, selector, out, **kwargs):
            raise RuntimeError("no stream")

        monkeypatch.setattr(media_source, "download_video", boom)
        monkeypatch.setattr(
            media_source, "download_subtitle", lambda *a, **k: None
        )
        ready.selectedSubtitleTrack = ""
        ready.download()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert _states(ready) == ["failed"]
        assert ready.primaryAction == "download"

    def test_inspecting_another_video_resets_the_button(
        self, ready, monkeypatch, tmp_path
    ):
        from app import workers

        self._complete(ready, monkeypatch, tmp_path)
        assert ready.primaryAction == "completed"
        monkeypatch.setattr(
            media_source, "inspect_video",
            lambda url, **kwargs: _payload(video_id="zzzzzzzzzzz", title="Third video"),
        )
        monkeypatch.setattr(workers, "cache_thumbnail", lambda *a, **k: "")

        ready.inspect()
        assert _wait(lambda: ready.videoId == "zzzzzzzzzzz"), ready.statusMessage
        assert ready.primaryAction == "download"

    @pytest.mark.parametrize("change", ["subtitle", "folder"])
    def test_anything_the_job_would_reread_wakes_the_button(
        self, ready, monkeypatch, tmp_path, change
    ):
        """"Completed" means nothing is left to do — so a new wish is a job.

        A saved video plus a subtitle track that was never fetched, or the same
        file wanted in another folder, is still work. And the button has to be
        told: ``primaryAction`` announces itself on ``queueChanged`` only.
        """
        from PySide6.QtCore import QUrl

        self._complete(ready, monkeypatch, tmp_path)
        assert ready.primaryAction == "completed"

        fired: list[int] = []
        sink = lambda: fired.append(1)  # noqa: E731 - disconnectable receiver
        ready.queueChanged.connect(sink)
        try:
            if change == "subtitle":
                ready.selectedSubtitleTrack = "en"
            else:
                ready.setDownloadDir(QUrl.fromLocalFile(str(tmp_path / "elsewhere")))
        finally:
            ready.queueChanged.disconnect(sink)

        assert fired, "the button was never asked what it means now"
        assert ready.primaryAction == "download"


class TestQueueRetry:
    """A failed row is a task, not just a record: its picks can be re-run."""

    def test_a_failed_job_is_retried_with_the_same_picks(self, ready, monkeypatch, tmp_path):
        calls: list[tuple] = []

        def video(url, selector, out, **kwargs):
            calls.append((url, selector))
            if len(calls) == 1:
                raise RuntimeError("HTTP Error 403: Forbidden")
            path = tmp_path / "Retried.mp4"
            path.write_bytes(b"v")
            return str(path)

        monkeypatch.setattr(media_source, "download_video", video)
        monkeypatch.setattr(
            media_source, "download_subtitle", lambda *a, **k: None)
        ready.selectedSubtitleTrack = ""
        original = ready._selector()
        ready.download()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert _states(ready) == ["failed"]
        assert ready.queueRows[0]["retryable"] is True

        ready.retryJob(0)
        assert "Downloading" in ready.statusMessage, "the retry starts at once"
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert _states(ready) == ["done"]
        assert len(calls) == 2, "the retry must actually run the video again"
        assert calls[1] == calls[0], "the retry must reuse the committed selector"
        assert ready._queue[0].format_selector == original

    def test_a_missing_subtitle_retries_only_that_leg(self, ready, monkeypatch, tmp_path):
        video_calls: list[str] = []
        sub_calls: list[tuple] = []

        def video(url, selector, out, **kwargs):
            video_calls.append(url)
            path = tmp_path / "Video.mp4"
            path.write_bytes(b"v")
            return str(path)

        def sub(url, lang, out, kind="", **kwargs):
            sub_calls.append((lang, kind, out))
            if len(sub_calls) == 1:
                raise RuntimeError("The ja subtitle track could not be downloaded.")
            path = tmp_path / "Video.ja.srt"
            path.write_text("1\n", encoding="utf-8")
            return str(path)

        monkeypatch.setattr(media_source, "download_video", video)
        monkeypatch.setattr(media_source, "download_subtitle", sub)
        ready.download()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        row = ready.queueRows[0]
        assert row["videoOutcome"] == "ok"
        assert row["subtitleOutcome"] == "failed"
        assert row["retryable"] is True

        ready.retryJob(0)
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert len(video_calls) == 1, "a subtitle retry must not re-fetch the video"
        assert len(sub_calls) == 2
        retried = ready._queue[0]
        assert retried.kind == "subtitle"
        assert retried.subtitle_lang == "ja"
        assert retried.format_selector == ""
        assert ready.queueRows[0]["savedSubtitle"] != ""

    def test_a_failed_video_with_a_saved_subtitle_retries_video_only(
        self, ready, monkeypatch, tmp_path
    ):
        video_calls: list[str] = []
        sub_calls: list[str] = []

        def video(url, selector, out, **kwargs):
            video_calls.append(url)
            if len(video_calls) == 1:
                raise RuntimeError("HTTP Error 403: Forbidden")
            path = tmp_path / "Video.mp4"
            path.write_bytes(b"v")
            return str(path)

        def sub(url, lang, out, kind="", **kwargs):
            sub_calls.append(lang)
            path = tmp_path / "Video.ja.srt"
            path.write_text("1\n", encoding="utf-8")
            return str(path)

        monkeypatch.setattr(media_source, "download_video", video)
        monkeypatch.setattr(media_source, "download_subtitle", sub)
        ready.download()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        row = ready.queueRows[0]
        assert row["videoOutcome"] == "failed"
        assert row["subtitleOutcome"] == "ok"
        assert row["retryable"] is True

        ready.retryJob(0)
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert len(video_calls) == 2
        assert len(sub_calls) == 1, "a video retry must not re-fetch a good subtitle"
        assert ready._queue[0].subtitle_leg_wanted is False

    def test_a_fully_saved_job_is_not_retryable(self, ready, monkeypatch, tmp_path):
        def video(url, selector, out, **kwargs):
            path = tmp_path / "Video.mp4"
            path.write_bytes(b"v")
            return str(path)

        monkeypatch.setattr(media_source, "download_video", video)
        monkeypatch.setattr(media_source, "download_subtitle", lambda *a, **k: None)
        ready.selectedSubtitleTrack = ""
        ready.download()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert ready.queueRows[0]["retryable"] is False
        ready.retryJob(0)
        assert ready.queueCount == 1
        assert _states(ready) == ["done"]


class TestCoalescedNotifications:
    """A line flood must not rebuild the whole form hundreds of times a second.

    The figures stay immediate; it is the *notification* that is throttled, so
    the GUI thread keeps frames free to answer an inspection behind a download.
    """

    def test_progress_lines_notify_once_per_beat_not_once_per_line(self, ready):
        hits = []
        ready.downloadChanged.connect(lambda: hits.append(1))
        try:
            ready._active = _job(ready)
            for percent in range(300):
                ready._on_video_percent(percent % 100)
            assert ready.downloadProgress >= 99, "the value must land at once"
            assert hits == [], "a synchronous flood must not emit per line"
            assert _wait(lambda: hits, 2.0), "the frame beat never fired"
        finally:
            ready.downloadChanged.disconnect()
            ready._active = None

    def test_a_stage_change_still_lands_immediately(self, ready):
        hits = []
        ready.downloadChanged.connect(lambda: hits.append(1))
        try:
            ready._active = _job(ready)
            ready._on_download_line("[download] 40% of 100KiB")
            assert hits == []
            ready._on_download_line("[audio] Extracting audio")
            assert hits == [1], "merging must show up without waiting a beat"
        finally:
            ready.downloadChanged.disconnect()
            ready._active = None

    def test_the_log_grows_without_re_emitting_per_line(self, ready):
        hits = []
        ready.logTextChanged.connect(lambda: hits.append(1))
        try:
            for index in range(300):
                ready._append_log(f"[download] line {index}\n")
            assert "line 299" in ready.logText
            assert hits == []
            assert _wait(lambda: hits, 2.0)
        finally:
            ready.logTextChanged.disconnect()

    def test_lines_faster_than_the_beat_still_get_through(self, ready):
        """The throttle may slow notifications, never starve them.

        A single-shot restarted by every line would never fire while yt-dlp
        writes several lines a second, and the progress bar would freeze at the
        value it held when the download started.
        """
        from PySide6.QtWidgets import QApplication

        hits = []
        ready.downloadChanged.connect(lambda: hits.append(1))
        try:
            ready._active = _job(ready)
            for percent in range(120):
                ready._on_video_percent(percent % 100)
                if percent % 5 == 0:
                    QApplication.processEvents()
                    time.sleep(0.02)
            assert hits, "the throttled notification starved"
            assert len(hits) < 60, f"still notifying per line: {len(hits)}"
        finally:
            ready.downloadChanged.disconnect()
            ready._active = None


class TestInspectionSuperseded:
    """Pasting the next URL while the previous one is still being read."""

    def test_a_new_url_beats_a_stalled_inspection(self, ready, request, monkeypatch):
        from app import workers

        calls: list[str] = []
        stall = threading.Event()
        request.addfinalizer(stall.set)

        def fake_inspect(url: str, **kwargs) -> dict:
            calls.append(url)
            if len(calls) == 1:
                # The first read hangs, the way a slow or retried request does.
                assert stall.wait(10), "the stalled inspection never unblocked"
            return _payload(video_id=_vid(url), title=f"Video {_vid(url)}")

        monkeypatch.setattr(media_source, "inspect_video", fake_inspect)
        monkeypatch.setattr(workers, "cache_thumbnail", lambda *a, **k: "")

        ready.url = URL_B
        assert _wait(lambda: calls == [URL_B]), calls
        assert ready.infoLoading is True

        # The stalled read must not swallow this one: it is the only reason a
        # queue is usable, since the next link is pasted while a job downloads.
        ready.url = URL_C
        assert _wait(lambda: len(calls) == 2), calls
        stall.set()

        assert _wait(lambda: ready.videoId == _vid(URL_C)), ready.statusMessage
        assert ready.videoTitle == "Video lmnopqrstuv"
        assert _wait(lambda: ready.infoLoading is False)

    def test_a_stalled_inspection_cannot_install_its_own_result(
        self, ready, request, monkeypatch
    ):
        """The dropped reply must leave the newer video's form untouched."""
        from app import workers

        release = threading.Event()
        request.addfinalizer(release.set)
        calls: list[str] = []

        def fake_inspect(url: str, **kwargs) -> dict:
            calls.append(url)
            if len(calls) == 1:
                assert release.wait(10), "the stalled inspection never unblocked"
            return _payload(video_id=_vid(url), title=f"Video {_vid(url)}")

        monkeypatch.setattr(media_source, "inspect_video", fake_inspect)
        monkeypatch.setattr(workers, "cache_thumbnail", lambda *a, **k: "")

        ready.url = URL_B
        assert _wait(lambda: calls == [URL_B]), calls
        ready.url = URL_C
        assert _wait(lambda: len(calls) == 2), calls
        release.set()
        assert _wait(lambda: ready.videoId == _vid(URL_C)), ready.statusMessage
        time.sleep(0.4)  # give the stale worker time to deliver, if it were to
        assert ready.videoId == _vid(URL_C)
        assert ready.videoTitle == "Video lmnopqrstuv"


class TestCancelInspection:
    """The Cancel face of the Inspect button: stop the probe, keep the URL."""

    def test_cancel_stops_the_probe_and_clears_the_throbber(
        self, ready, request, monkeypatch
    ):
        from app import workers

        started = threading.Event()
        stopped = threading.Event()
        release = threading.Event()
        request.addfinalizer(release.set)

        def fake_inspect(url: str, cancel_check=None) -> dict:
            started.set()
            while not release.wait(0.01):
                if cancel_check is not None and cancel_check():
                    stopped.set()
                    raise RuntimeError("Inspection canceled.")
            return _payload(video_id="abcdefghijk", title="Second video")

        monkeypatch.setattr(media_source, "inspect_video", fake_inspect)
        monkeypatch.setattr(workers, "cache_thumbnail", lambda *a, **k: "")

        ready._url = URL_B
        ready.inspect()
        assert _wait(started.is_set), "the inspection never started"
        assert ready.infoLoading is True

        ready.cancelInspection()

        assert ready.infoLoading is False
        assert ready.url == URL_B, "cancelling must not throw the URL away"
        assert _wait(stopped.is_set), "the worker was never told to stop"
        assert ready.statusState == "cancelled"
        assert "cancel" in ready.statusMessage.lower()

    def test_a_late_result_cannot_fill_a_cancelled_form(
        self, ready, request, monkeypatch
    ):
        """The worker can win the race; the generation token must still drop it."""
        from app import workers

        started = threading.Event()
        release = threading.Event()
        request.addfinalizer(release.set)

        def fake_inspect(url: str, cancel_check=None) -> dict:
            started.set()
            assert release.wait(10), "the probe never unblocked"
            return _payload(video_id="abcdefghijk", title="Second video")

        monkeypatch.setattr(media_source, "inspect_video", fake_inspect)
        monkeypatch.setattr(workers, "cache_thumbnail", lambda *a, **k: "")

        ready._url = URL_B
        ready.inspect()
        assert _wait(started.is_set)

        ready.cancelInspection()
        release.set()
        time.sleep(0.3)  # give the stale worker time to deliver, if it could

        assert ready.infoLoading is False
        assert ready.videoId == "dQw4w9WgXcQ", "a cancelled probe installed its result"
        assert ready.statusState == "cancelled"


class TestUrlTyping:
    """A whole address is probed once; typing it is not ten probes."""

    def _recorder(self, monkeypatch) -> list:
        from app import workers

        calls: list[str] = []

        def fake_inspect(url: str, **kwargs) -> dict:
            calls.append(url)
            return _payload(video_id=_vid(url), title=f"Video {_vid(url)}")

        monkeypatch.setattr(media_source, "inspect_video", fake_inspect)
        monkeypatch.setattr(workers, "cache_thumbnail", lambda *a, **k: "")
        return calls

    def test_typing_probes_once_when_the_pause_lands(
        self, bridge, tmp_path, monkeypatch
    ):
        from PySide6.QtWidgets import QApplication

        calls = self._recorder(monkeypatch)
        bridge._download_dir = str(tmp_path)
        for size in range(6, len(URL_A), 6):
            bridge.url = URL_A[:size]
            QApplication.processEvents()
            time.sleep(0.02)  # every keystroke restarts the beat
        bridge.url = URL_A
        assert calls == [], f"probed mid-typing: {calls}"
        assert _wait(lambda: calls == [URL_A], 3.0), calls
        time.sleep(0.4)
        assert calls == [URL_A], f"more than one probe for one address: {calls}"
        assert bridge.videoId == _vid(URL_A)

    def test_an_explicit_inspect_skips_the_beat(
        self, bridge, tmp_path, monkeypatch
    ):
        """Enter, Paste and the Inspect button must not wait behind a timer.

        They also must not add a second probe: asking explicitly cancels the
        pending one rather than joining it.
        """
        calls = self._recorder(monkeypatch)
        bridge._download_dir = str(tmp_path)
        bridge.url = URL_A
        bridge.inspect()
        assert _wait(lambda: calls == [URL_A], 3.0), calls
        time.sleep(0.4)
        assert calls == [URL_A], calls

    def test_clearing_the_field_cancels_a_pending_probe(
        self, bridge, tmp_path, monkeypatch
    ):
        calls = self._recorder(monkeypatch)
        bridge._download_dir = str(tmp_path)
        bridge.url = URL_A
        bridge.clearSource()
        assert bridge.url == ""
        time.sleep(0.9)
        assert calls == [], calls


class TestYtdlpUpdateSurface:
    """The silent updater is a readout, not a dialog or a second ready gate."""

    def test_an_update_is_shown_on_the_ytdlp_readiness_row(
        self, bridge, monkeypatch
    ):
        from app import bridge as bridge_module

        monkeypatch.setattr(bridge_module, "yt_dlp_available", lambda: True)
        monkeypatch.setattr(media_source, "_ffmpeg_exe", lambda: "C:/ffmpeg.exe")
        bridge._on_update_done(json.dumps({
            "state": "updated", "version": "2026.11.20",
            "latest": "2026.11.20", "detail": "",
        }))
        assert bridge.ytdlpUpdateState == "updated"
        assert bridge.ytdlpUpdateVersion == "2026.11.20"
        assert bridge.ytdlpUpdateBusy is False
        row = next(r for r in bridge.readinessRows if r["id"] == "ytdlp")
        assert "2026.11.20" in row["detail"]
        assert "just updated" in row["detail"]
        assert row["state"] == "ok"

    def test_a_second_check_is_ignored_while_one_runs(self, bridge):
        bridge._update_busy = True
        bridge.checkYtdlpUpdate()
        assert bridge.ytdlpUpdateState == "idle"


class TestReadinessCost:
    """Readiness is a handful of disk probes, not one per binding."""

    def test_the_tool_probes_are_answered_once(self, bridge, monkeypatch):
        from app import bridge as bridge_module

        hits: list[str] = []

        def counted(name, value):
            def probe(*_a):
                hits.append(name)
                return value
            return probe

        monkeypatch.setattr(bridge_module, "yt_dlp_available",
                            counted("ytdlp", True))
        monkeypatch.setattr(media_source, "_ffmpeg_exe",
                            counted("ffmpeg", "C:/ffmpeg.exe"))
        monkeypatch.setattr(bridge_module, "_is_writable_dir",
                            lambda _p: True)

        for _ in range(5):
            rows = bridge.readinessRows
        assert hits == ["ytdlp", "ffmpeg"], hits
        assert all(row["state"] == "ok" for row in rows), rows

    def test_the_folder_is_probed_again_only_when_it_moves(
        self, bridge, tmp_path, monkeypatch
    ):
        from app import bridge as bridge_module

        seen: list[str] = []

        def probe(path: str) -> bool:
            seen.append(path)
            return True

        monkeypatch.setattr(bridge_module, "_is_writable_dir", probe)
        bridge.readinessRows
        bridge.readinessRows
        assert seen == [bridge.downloadDir], seen
        bridge._download_dir = str(tmp_path)
        bridge.readinessRows
        assert seen == [seen[0], str(tmp_path)], seen


class TestValidation:
    def test_download_without_a_selection_is_refused(self, bridge, tmp_path):
        _set_url(bridge, "https://example.it/video?v=dQw4w9WgXcQ")
        bridge._download_dir = str(tmp_path)
        bridge.download()
        assert bridge.downloadRunning is False
        assert bridge.downloadError != ""

    def test_download_without_a_url_is_refused(self, bridge):
        bridge.download()
        assert bridge.downloadRunning is False
        assert "URL" in bridge.statusMessage

    def test_unknown_subtitle_code_is_rejected(self, ready):
        ready.selectedSubtitleTrack = "en"
        assert ready.selectedSubtitleTrack == "en"
        ready.selectedSubtitleTrack = "not-a-track"
        assert ready.selectedSubtitleTrack == "en"


class TestSubtitlePreselection:
    def test_fresh_default_preselects_nothing(self, bridge, tmp_path):
        bridge._download_dir = str(tmp_path)
        assert bridge.defaultSubtitleTrack == "none"
        _install(bridge, _payload())
        assert bridge.selectedSubtitleTrack == ""
        assert bridge.selectedSubtitleLabel == "None — video only"

    def test_original_language_mode_selects_the_original(self, bridge, tmp_path):
        bridge.defaultSubtitleTrack = "original"
        bridge._download_dir = str(tmp_path)
        _install(bridge, _payload())
        assert bridge.selectedSubtitleTrack == "ja"
        assert bridge.selectedSubtitleLabel == "Japanese · manual"

    def test_none_mode_preselects_nothing(self, bridge, tmp_path):
        bridge.defaultSubtitleTrack = "none"
        bridge._download_dir = str(tmp_path)
        _install(bridge, _payload())
        assert bridge.selectedSubtitleTrack == ""
        assert bridge.selectedSubtitleLabel == "None — video only"

    def test_first_manual_mode(self, bridge, tmp_path):
        bridge.defaultSubtitleTrack = "manual"
        bridge._download_dir = str(tmp_path)
        _install(bridge, _payload(tracks=[
            {"code": "en", "name": "English", "kind": "manual",
             "label": "English · manual", "isOriginal": False},
            {"code": "ja", "name": "Japanese", "kind": "manual",
             "label": "Japanese · manual", "isOriginal": True},
        ]))
        assert bridge.selectedSubtitleTrack == "en"

    def test_unknown_original_language_selects_nothing(self, bridge, tmp_path):
        bridge.defaultSubtitleTrack = "original"
        bridge._download_dir = str(tmp_path)
        _install(bridge, _payload(language="fr"))
        assert bridge.selectedSubtitleTrack == ""


class TestFormatPreselection:
    """The remembered codec/resolution drives the post-Inspect pick.

    An unset preference must not change the historic behaviour; a set one must
    preselect exactly, and say so in the status line and the log's warning
    count when the video cannot serve it.
    """

    def test_unset_preference_keeps_the_historic_default(self, bridge):
        _install(bridge, _wide_payload())
        assert bridge.selectedCodec == "av1"
        assert bridge.selectedResolution == "best"
        assert bridge.logWarnCount == 0

    def test_preference_preselects_both_halves(self, bridge):
        bridge.preferredCodec = "vp9"
        bridge.preferredResolution = "720"
        _install(bridge, _wide_payload())
        assert bridge.selectedCodec == "vp9"
        assert bridge.selectedResolution == "720"
        assert bridge.logWarnCount == 0

    def test_best_preference_selects_the_escape_hatch(self, bridge):
        bridge.preferredCodec = "best"
        _install(bridge, _wide_payload())
        assert bridge.selectedCodec == "best"
        assert bridge.selectedResolution == "best"

    def test_a_missing_codec_falls_back_and_warns(self, bridge):
        bridge.preferredCodec = "h264"
        _install(bridge, _payload())  # av1 only
        assert bridge.selectedCodec == "av1"
        assert bridge.selectedResolution == "best"
        assert "no H264" in bridge.statusMessage
        assert bridge.logWarnCount == 1

    def test_a_missing_resolution_keeps_the_codec(self, bridge):
        bridge.preferredCodec = "vp9"
        bridge.preferredResolution = "1080"
        _install(bridge, _wide_payload())  # vp9 tops out at 720
        assert bridge.selectedCodec == "vp9"
        assert bridge.selectedResolution == "best"
        assert "no VP9 at 1080p" in bridge.statusMessage
        assert bridge.logWarnCount == 1

    def test_the_first_download_saves_the_preference(self, ready, monkeypatch, tmp_path):
        _install(ready, _wide_payload())
        ready.selectedSubtitleTrack = ""
        ready.pickFormat("av1", 1080)
        calls = []

        def fake_video(url, selector, out, **kwargs):
            calls.append(selector)
            path = tmp_path / "v.mp4"
            path.write_bytes(b"v")
            return str(path)

        monkeypatch.setattr(media_source, "download_video", fake_video)
        ready.download()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert ready.preferredCodec == "av1"
        assert ready.preferredResolution == "1080"

        # A later download with different picks must not overwrite it.
        ready.pickFormat("vp9", 720)
        ready.download()
        assert _wait(lambda: _settled(ready)), ready.downloadStatus
        assert ready.preferredCodec == "av1"
        assert ready.preferredResolution == "1080"

    def test_preference_survives_a_restart(self, bridge):
        bridge.preferredCodec = "vp9"
        bridge.preferredResolution = "720"
        bridge.saveSettings()

        from app.bridge import DownloaderBridge

        reopened = DownloaderBridge()
        assert reopened.preferredCodec == "vp9"
        assert reopened.preferredResolution == "720"


PLAYLIST_URL = "https://www.youtube.com/watch?v=plfirst&list=PLtest123"


def _playlist_payload(count: int = 3) -> dict:
    return {
        "title": "My list",
        "uploader": "Some Channel",
        "count": count,
        "entries": [
            {"id": f"v{i}", "title": f"Video {i}",
             "url": f"https://www.youtube.com/watch?v=v{i}",
             "duration": 61 * i, "index": i}
            for i in range(1, count + 1)
        ],
    }


def _probe(bridge, monkeypatch, payload: dict, url: str = PLAYLIST_URL) -> list:
    """Hand the bridge a ``PLAYLIST:`` payload the way the worker would.

    Returns the URLs the representative inspection was asked to start.
    """
    inspected: list[str] = []
    monkeypatch.setattr(
        bridge, "_start_video_inspection", lambda u: inspected.append(u))
    bridge._url = url
    bridge._playlist_gen += 1
    bridge._on_playlist_done(
        f"PLAYLIST:{bridge._playlist_gen}|" + json.dumps(payload))
    return inspected


class TestPlaylist:
    def test_detection_populates_rows_and_the_representative(self, bridge, monkeypatch):
        inspected = _probe(bridge, monkeypatch, _playlist_payload())
        assert bridge.isPlaylistMode is True
        assert bridge.playlistTitle == "My list"
        assert bridge.playlistCount == 3
        assert [r["durationText"] for r in bridge.playlistRows] == ["1:01", "2:02", "3:03"]
        assert bridge.playlistSelectedCount == 0
        # The form now describes the first entry, and it is being inspected.
        assert bridge.url == "https://www.youtube.com/watch?v=v1"
        assert inspected == ["https://www.youtube.com/watch?v=v1"]

    def test_a_probe_that_says_video_is_treated_as_video(self, bridge, monkeypatch):
        inspected = _probe(bridge, monkeypatch, {})
        assert bridge.isPlaylistMode is False
        assert inspected == [PLAYLIST_URL]

    def test_range_replaces_the_ticks(self, bridge, monkeypatch):
        _probe(bridge, monkeypatch, _playlist_payload(6))
        bridge.applyPlaylistRange("1-2,5")
        assert [r["checked"] for r in bridge.playlistRows] == [
            True, True, False, False, True, False]
        assert bridge.playlistSelectedCount == 3
        bridge.applyPlaylistRange("all")
        assert bridge.playlistSelectedCount == 6

    def test_an_unreadable_range_warns_and_keeps_the_ticks(self, bridge, monkeypatch):
        _probe(bridge, monkeypatch, _playlist_payload())
        bridge.applyPlaylistRange("2-")
        bridge.applyPlaylistRange("nonsense")
        assert bridge.logWarnCount >= 1
        assert "could not be read" in bridge.statusMessage
        assert bridge.playlistSelectedCount == 2  # the "2-" selection stands

    def test_toggling_a_row_moves_the_count(self, bridge, monkeypatch):
        _probe(bridge, monkeypatch, _playlist_payload())
        bridge.setPlaylistChecked(1, True)
        bridge.setPlaylistChecked(99, True)  # out of range, ignored
        assert bridge.playlistSelectedCount == 1
        bridge.setPlaylistChecked(1, False)
        assert bridge.playlistSelectedCount == 0

    def test_selection_enqueues_one_capped_job_per_tick(self, bridge, monkeypatch):
        _probe(bridge, monkeypatch, _playlist_payload())
        started: list = []
        monkeypatch.setattr(bridge, "_start_job", lambda job: started.append(job))
        bridge.preferredCodec = "vp9"  # keep the first-download hook inert
        bridge._selected_codec = "vp9"
        bridge._selected_resolution = "1080"
        bridge.applyPlaylistRange("1,3")

        bridge.downloadPlaylistSelection()
        assert len(bridge._queue) == 2
        first, third = bridge._queue
        assert first.url == "https://www.youtube.com/watch?v=v1"
        assert third.video_id == "v3" and third.title == "Video 3"
        assert "vcodec^=vp9" in first.format_selector
        assert "height<=1080" in first.format_selector
        assert first.subtitle_leg_wanted is False
        assert first.kind == "video"
        assert started and started[0] is first  # the pump took the lane at once
        assert "2 playlist videos" in bridge.statusMessage

    def test_an_empty_selection_says_so(self, bridge, monkeypatch):
        _probe(bridge, monkeypatch, _playlist_payload())
        bridge.downloadPlaylistSelection()
        assert bridge.playlistSelectedCount == 0
        assert "Tick at least one" in bridge.statusMessage

    def test_a_new_url_drops_playlist_mode(self, bridge, monkeypatch):
        _probe(bridge, monkeypatch, _playlist_payload())
        assert bridge.isPlaylistMode is True
        bridge.url = URL_C  # the setter resets; no network (patched in _probe)
        assert bridge.isPlaylistMode is False
        assert bridge.playlistRows == []

    def test_a_refused_playlist_add_is_announced_once(self, bridge, monkeypatch):
        """Ten refusals should not become ten toasts for one click."""
        _probe(bridge, monkeypatch, _playlist_payload())
        monkeypatch.setattr(bridge, "_start_job", lambda job: None)
        bridge.applyPlaylistRange("all")
        bridge.downloadPlaylistSelection()
        before = len(bridge._queue)
        seen: list[str] = []
        bridge.queueRejected.connect(seen.append)
        bridge.downloadPlaylistSelection()  # same ticks, same videos
        assert len(bridge._queue) == before
        assert len(seen) == 1, seen
        assert "of" in seen[0], seen[0]

    def test_duplicates_are_refused_like_any_other_job(self, bridge, monkeypatch):
        _probe(bridge, monkeypatch, _playlist_payload())
        monkeypatch.setattr(bridge, "_start_job", lambda job: None)
        bridge.applyPlaylistRange("all")
        bridge.downloadPlaylistSelection()
        before = len(bridge._queue)
        bridge.downloadPlaylistSelection()  # same ticks, same videos
        assert len(bridge._queue) == before


class TestParseIndexRange:
    def test_the_shapes_a_user_can_type(self):
        from src import media_source

        assert media_source.parse_index_range("", 3) == [0, 1, 2]
        assert media_source.parse_index_range("all", 2) == [0, 1]
        assert media_source.parse_index_range("1-3,10", 12) == [0, 1, 2, 9]
        assert media_source.parse_index_range("20-", 25)[-2:] == [23, 24]
        assert media_source.parse_index_range(" 3 , 7 ", 8) == [2, 6]
        assert media_source.parse_index_range("1-999", 10) == list(range(10))
        assert media_source.parse_index_range("nonsense", 10) is None
        assert media_source.parse_index_range("99", 10) is None  # out of range
        assert media_source.parse_index_range("1-x", 5) is None

    def test_format_selector_caps_and_falls_back(self):
        from src import media_source

        s = media_source.playlist_format_selector("vp9", "1080")
        assert "vcodec^=vp9" in s and "height<=1080" in s
        assert media_source.playlist_format_selector("best", "best") == \
            "bestvideo+bestaudio/best"
        # An unset resolution still caps the codec.
        s = media_source.playlist_format_selector("h264", "best")
        assert "vcodec^=avc1" in s and "height<=" not in s


class TestSettingsPersistence:
    def test_download_dir_survives_a_restart(self, bridge, tmp_path):
        target = tmp_path / "downloads"
        target.mkdir()
        from PySide6.QtCore import QUrl

        bridge.setDownloadDir(QUrl.fromLocalFile(str(target)))
        bridge.saveSettings()

        from app.bridge import DownloaderBridge

        reopened = DownloaderBridge()
        assert os.path.normpath(reopened.downloadDir) == os.path.normpath(str(target))

    def test_default_subtitle_mode_survives_a_restart(self, bridge):
        bridge.defaultSubtitleTrack = "auto"
        bridge.saveSettings()

        from app.bridge import DownloaderBridge

        assert DownloaderBridge().defaultSubtitleTrack == "auto"

    def test_a_stale_accent_or_theme_falls_back_to_the_brand_defaults(
        self, clean_settings
    ):
        from app.bridge import DEFAULT_ACCENT, DownloaderBridge

        clean_settings.setValue("ui/accent", "chartreuse")
        clean_settings.setValue("ui/theme", "neon")
        clean_settings.sync()

        reopened = DownloaderBridge()
        assert reopened.accentName == DEFAULT_ACCENT
        assert reopened.themeName == "dark"

    def test_history_survives_a_restart(self, bridge, tmp_path):
        path = tmp_path / "a.mp4"
        path.write_bytes(b"x")
        _record(bridge, path)
        assert len(bridge.history) == 1
        # The write is on a beat, not on the click, so nothing is on disk yet.
        assert bridge.dirty is True

        from app.bridge import DownloaderBridge

        bridge.shutdown()
        reopened = DownloaderBridge()
        assert [row["path"] for row in reopened.history] == [str(path)]

    def test_a_queued_job_survives_a_restart(self, ready, monkeypatch):
        # The lane is closed so the job stays queued; the point is the write,
        # not the download.
        monkeypatch.setattr(ready, "_pump", lambda: None)
        ready.download()
        assert ready.queueCount == 1

        ready.shutdown()

        from app.bridge import DownloaderBridge

        reopened = DownloaderBridge()
        assert [row["url"] for row in reopened.queueRows] == [URL_A]

    def test_organisation_and_application_are_this_app_only(self):
        assert store.ORGANISATION == "Saaaveit"
        assert store.APPLICATION == "Saaaveit"


class TestLibraryRows:
    """A library read builds the rows once; a click must not re-ask the disk."""

    @staticmethod
    def _spy(monkeypatch) -> list:
        """Every ``os.path.isfile`` from here on, recorded rather than hidden."""
        seen = []
        real = os.path.isfile

        def probe(path):
            seen.append(str(path))
            return real(path)

        monkeypatch.setattr(os.path, "isfile", probe)
        return seen

    def test_a_second_read_asks_the_disk_nothing(self, bridge, tmp_path, monkeypatch):
        for name in ("a.mp4", "b.mp4", "c.mp4"):
            path = tmp_path / name
            path.write_bytes(b"x")
            _record(bridge, path)
        assert len(bridge.history) == 3

        seen = self._spy(monkeypatch)
        assert bridge.history == bridge.history
        assert bridge.history
        assert seen == [], "the rows were rebuilt, not read"

    def test_a_click_moves_a_number_not_two_hundred_rows(self, bridge, tmp_path, monkeypatch):
        path = tmp_path / "a.mp4"
        path.write_bytes(b"x")
        _record(bridge, path)
        bridge.history

        seen = self._spy(monkeypatch)
        listed = []
        picked = []
        bridge.historyChanged.connect(lambda: listed.append(1))
        bridge.historySelectionChanged.connect(lambda: picked.append(1))
        bridge.selectHistory(0)

        assert bridge.selectedHistoryIndex == 0
        assert seen == []
        assert listed == [], "the list did not change; saying so rebuilds it"
        assert picked == [1]
        # The highlight is the index; a row that carried its own flag would have
        # to be rebuilt - and re-stat'd - for every click.
        assert "selected" not in bridge.history[0]

    def test_a_new_download_reprices_the_list(self, bridge, tmp_path):
        first = tmp_path / "a.mp4"
        first.write_bytes(b"x")
        _record(bridge, first)
        assert [r["path"] for r in bridge.history] == [str(first)]

        second = tmp_path / "b.mp4"
        second.write_bytes(b"x")
        _record(bridge, second)

        rows = bridge.history
        assert [r["path"] for r in rows] == [str(second), str(first)]
        assert [r["index"] for r in rows] == [0, 1]

    def test_a_removed_row_renumbers_what_is_left(self, bridge, tmp_path):
        for name in ("a.mp4", "b.mp4"):
            path = tmp_path / name
            path.write_bytes(b"x")
            _record(bridge, path)
        bridge.history

        bridge.removeHistory(0)

        rows = bridge.history
        assert [r["index"] for r in rows] == [0]
        assert rows[0]["name"] == "a.mp4"

    def test_a_missing_file_admits_it_when_asked_to_open(self, bridge, tmp_path):
        path = tmp_path / "a.mp4"
        path.write_bytes(b"x")
        _record(bridge, path)
        assert bridge.history[0]["exists"] is True

        path.unlink()
        # The click is the app's proof; the cached row learns from it.
        bridge.launchFile(0)

        assert bridge.history[0]["exists"] is False
        assert "missing" in bridge.statusMessage.lower()


class TestMediaIdentity:
    """T4.1: thumbnail / duration / channel ride along with inspection."""

    def test_properties_follow_the_payload(self, bridge):
        payload = _payload()
        payload.update(
            thumbnail="https://example.com/t.jpg",
            duration=125,
            uploader="Some Channel",
        )
        _install(bridge, payload)
        assert bridge.videoThumbnail == "https://example.com/t.jpg"
        assert bridge.videoDuration == 125
        assert bridge.videoChannel == "Some Channel"

    def test_missing_keys_default_to_empty(self, bridge):
        _install(bridge, _payload())
        assert bridge.videoThumbnail == ""
        assert bridge.videoDuration == 0
        assert bridge.videoChannel == ""

    def test_reset_clears_the_identity(self, bridge):
        payload = _payload()
        payload.update(thumbnail="https://example.com/t.jpg",
                       duration=125, uploader="Some Channel")
        _install(bridge, payload)
        bridge._reset_inspection()
        assert bridge.videoThumbnail == ""
        assert bridge.videoDuration == 0
        assert bridge.videoChannel == ""

    def test_unusable_duration_does_not_abort_inspection(self, bridge):
        """A live stream reports ``Infinity``; the rest of the payload still lands."""
        for bad in (float("inf"), float("nan"), "not-a-number", {"s": 1}):
            payload = _payload()
            payload.update(duration=bad, uploader="Some Channel")
            _install(bridge, payload)
            assert bridge.videoDuration == 0, bad
            assert bridge.videoChannel == "Some Channel", bad
            assert bridge.videoTitle == "Test video", bad


def _wide_payload(**ident) -> dict:
    """Two codecs, two heights: enough for a matrix cell to be wrong."""
    codecs, resolutions, matrix, best = media_source._build_matrix([
        {"format_id": "401", "ext": "mp4", "height": 1080,
         "vcodec": "av01.0.13M.10", "acodec": "none", "tbr": 5000,
         "filesize": 40_000_000, "fps": 30},
        {"format_id": "248", "ext": "webm", "height": 720,
         "vcodec": "vp9", "acodec": "none", "tbr": 2000,
         "filesize": 18_000_000, "fps": 30},
        {"format_id": "137", "ext": "mp4", "height": 1080,
         "vcodec": "avc1.640028", "acodec": "none", "tbr": 4500,
         "filesize": 36_000_000, "fps": 30},
        {"format_id": "140", "ext": "m4a", "height": None,
         "vcodec": "none", "acodec": "mp4a.40.2", "tbr": 128,
         "filesize": 4_000_000},
    ])
    payload = _payload(**ident)
    payload.update(codecs=codecs, resolutions=resolutions, matrix=matrix, best=best)
    return payload


class TestFormatMatrixSelection:
    """``pickFormat``: one cell, both halves, whatever order they arrive in.

    The two setters cannot be driven in sequence from a matrix cell: assigning
    a codec demotes a resolution the new codec does not offer, so the click
    that meant "VP9 at 1080" silently became "VP9 at best" — or, in the other
    order, a selection that does not exist at all.
    """

    @pytest.fixture()
    def wide(self, bridge):
        _set_url(bridge, "https://example.com/video?v=dQw4w9WgXcQ")
        _install(bridge, _wide_payload())
        return bridge

    def test_codec_and_resolution_land_together(self, wide):
        wide.pickFormat("av1", 1080)
        assert wide.selectedCodec == "av1"
        assert wide.selectedResolution == "1080"
        assert wide.selectionError == ""

    def test_int_and_string_forms_of_the_same_cell_agree(self, wide):
        for value in (1080, "1080", 1080.0):
            wide.pickFormat("av1", "best")
            wide.pickFormat("av1", value)
            assert wide.selectedResolution == "1080", value

    def test_a_resolution_the_codec_lacks_falls_back_to_best(self, wide):
        """The matrix would never send this, but a stale binding might."""
        wide.pickFormat("vp9", 1080)
        assert wide.selectedCodec == "vp9"
        assert wide.selectedResolution == "best"
        assert wide.selectionError == ""

    def test_the_best_cell_clears_both_halves(self, wide):
        wide.pickFormat("av1", 720)
        wide.pickFormat("best", "best")
        assert wide.selectedCodec == "best"
        assert wide.selectedResolution == "best"

    def test_picking_the_same_cell_twice_is_not_an_edit(self, wide):
        wide.pickFormat("av1", 1080)
        before = wide.selectedFormatLabel
        wide.pickFormat("av1", 1080)
        assert wide.selectedFormatLabel == before

    def test_every_painted_row_a_selector_actually_serves(self, bridge):
        """The matrix and the primary button may never disagree.

        Whatever cell ``formatRows`` paints as selected must resolve to an
        option with a real selector, otherwise one half of the form offers a
        pair and the other half refuses it — the "preselected yet it says
        pick a format" state.
        """
        matrix, best = media_source._build_matrix([
            {"vcodec": "avc1.42001E", "acodec": "mp4a.40.2",
             "height": 360, "tbr": 600, "ext": "mp4", "filesize": 40_000_000,
             "fps": 30},  # combined, no format_id
            {"format_id": "137", "ext": "mp4", "height": 1080,
             "vcodec": "avc1.640028", "acodec": "none", "tbr": 4500,
             "filesize": 36_000_000, "fps": 30},
            {"format_id": "140", "ext": "m4a", "height": None,
             "vcodec": "none", "acodec": "mp4a.40.2", "tbr": 128,
             "filesize": 4_000_000},
        ])[2:]
        _set_url(bridge, "https://example.com/video?v=missingformatid")
        _install(bridge, {
            "title": "Test video", "video_id": "abcdefghijk",
            "language": "en",
            "codecs": sorted(matrix), "resolutions": [360, 1080],
            "matrix": matrix, "best": best,
            "codecs_available": {"av1": False, "vp9": False, "h264": True},
            "subtitle_tracks": [],
            "default_subtitle_track": "",
        })

        for codec in ("best", "h264"):
            for resolution in ("best", "360", "1080"):
                bridge.pickFormat(codec, resolution)
                selected = [row for row in bridge.formatRows if row["selected"]]
                if selected:
                    assert bridge.selectedOption.get("format_selector"), (
                        f"a painted selection at {selected} offered no selector")


class TestLibraryRowActions:
    """Remove, launch and open-last: the drawer's buttons, minus the UI."""

    def _seed(self, bridge, tmp_path, names):
        made = []
        for name in names:
            path = tmp_path / name
            path.write_bytes(b"x" * 64)
            _record(bridge, path)
            made.append(path)
        return made

    def test_remove_drops_the_entry_and_keeps_the_file(self, bridge, tmp_path):
        (kept,) = self._seed(bridge, tmp_path, ["one.mp4"])
        bridge.removeHistory(0)
        assert bridge.historyCount == 0
        assert kept.exists()
        assert "stays on disk" in bridge.statusMessage

    def test_remove_persists_across_a_restart(self, bridge, tmp_path):
        self._seed(bridge, tmp_path, ["one.mp4", "two.mp4"])
        bridge.removeHistory(1)
        store.save_history(bridge._settings, bridge._history)
        assert [os.path.basename(r["path"]) for r in bridge.history] == ["two.mp4"]

    def test_removing_a_row_above_the_selection_follows_the_file(self, bridge, tmp_path):
        self._seed(bridge, tmp_path, ["one.mp4", "two.mp4"])
        # ``_record`` prepends, so the list is [two, one].
        bridge.selectHistory(1)
        bridge.removeHistory(0)
        assert bridge.selectedHistoryIndex == 0
        assert os.path.basename(bridge.history[0]["path"]) == "one.mp4"

    def test_removing_the_selected_row_closes_the_drawer(self, bridge, tmp_path):
        self._seed(bridge, tmp_path, ["one.mp4"])
        bridge.selectHistory(0)
        bridge.removeHistory(0)
        assert bridge.selectedHistoryIndex == -1

    def test_remove_out_of_range_changes_nothing(self, bridge, tmp_path):
        self._seed(bridge, tmp_path, ["one.mp4"])
        bridge.removeHistory(7)
        bridge.removeHistory(-1)
        assert bridge.historyCount == 1

    def test_launch_opens_the_file_itself(self, bridge, tmp_path, monkeypatch):
        opened = []
        monkeypatch.setattr(os, "startfile", opened.append, raising=False)
        self._seed(bridge, tmp_path, ["one.mp4"])
        bridge.launchFile(0)
        assert opened == [str(tmp_path / "one.mp4")]

    def test_launching_a_missing_file_says_so(self, bridge, tmp_path, monkeypatch):
        opened = []
        monkeypatch.setattr(os, "startfile", opened.append, raising=False)
        self._seed(bridge, tmp_path, ["one.mp4"])
        (tmp_path / "one.mp4").unlink()
        bridge.launchFile(0)
        assert opened == []
        assert "missing from disk" in bridge.statusMessage

    def test_open_last_file_uses_the_newest_entry(self, bridge, tmp_path, monkeypatch):
        opened = []
        monkeypatch.setattr(os, "startfile", opened.append, raising=False)
        self._seed(bridge, tmp_path, ["one.mp4", "two.mp4"])
        bridge.openLastFile()
        # ``_record`` prepends, so the newest row is also the last file written.
        assert opened == [str(tmp_path / "two.mp4")]

    def test_open_last_file_on_an_empty_library(self, bridge):
        bridge.openLastFile()
        assert bridge.statusMessage == "Nothing downloaded yet."


class TestCopyAndPreview:
    def test_copy_video_id_reaches_the_clipboard(self, bridge, gui_app):
        from PySide6.QtGui import QGuiApplication

        _install(bridge, _payload())
        bridge.copyVideoId()
        assert QGuiApplication.clipboard().text() == "dQw4w9WgXcQ"
        assert bridge.statusMessage == "Video ID copied."

    def test_copy_video_id_without_a_video_is_a_no_op(self, bridge, gui_app):
        from PySide6.QtGui import QGuiApplication

        QGuiApplication.clipboard().setText("untouched")
        bridge.copyVideoId()
        assert QGuiApplication.clipboard().text() == "untouched"

    def test_preview_fills_known_fields_and_appends_the_extension(self, bridge):
        assert bridge.filenamePreview == "How Compilers Turn Code into Machines [c0mP1l3r].mp4"

    def test_preview_leaves_an_unknown_field_literal(self, bridge):
        """A typo must not preview as a filename that will never appear."""
        bridge.filenameTemplate = "%(title)s-%(uploader)s"
        assert bridge.filenamePreview == "How Compilers Turn Code into Machines-%(uploader)s.mp4"

    def test_preview_does_not_double_an_explicit_extension(self, bridge):
        bridge.filenameTemplate = "%(id)s.%(ext)s"
        assert bridge.filenamePreview == "c0mP1l3r.mp4"

    def test_an_empty_template_falls_back_to_the_default(self, bridge):
        bridge.filenameTemplate = ""
        assert bridge.filenameTemplate == store.DEFAULT_FILENAME_TEMPLATE
        assert bridge.filenamePreview.endswith(".mp4")


class TestShortcutBinding:
    def test_rows_report_which_ones_are_still_default(self, bridge):
        assert bridge.setShortcut("palette", "Ctrl+Shift+P") == ""
        rows = {row["action"]: row for row in bridge.shortcutRows}
        assert rows["palette"]["isDefault"] is False
        assert rows["inspect"]["isDefault"] is True

    def test_a_bare_key_is_refused(self, bridge):
        assert "Ctrl or Alt" in bridge.setShortcut("palette", "P")
        assert bridge.shortcutFor("palette") == "Ctrl+K"

    def test_a_collision_names_the_other_action(self, bridge):
        message = bridge.setShortcut("palette", "Ctrl+1")
        assert "Ctrl+1" in message and "Go to Download" in message

    def test_restoring_a_default_can_itself_collide(self, bridge):
        # Two rows swapped: putting either one back lands on the other's chord.
        assert bridge.setShortcut("goto_download", "Ctrl+9") == ""
        assert bridge.setShortcut("palette", "Ctrl+1") == ""
        message = bridge.resetShortcut("goto_download")
        assert "Ctrl+1" in message and "Command palette" in message
        assert bridge.shortcutFor("goto_download") == "Ctrl+9"

    def test_reset_all_shortcuts_returns_every_row(self, bridge):
        assert bridge.setShortcut("cancel", "Ctrl+J") == ""
        bridge.resetAllShortcuts()
        assert all(row["isDefault"] for row in bridge.shortcutRows)


class TestEnvironmentRows:
    def test_rows_carry_ids_so_a_page_can_pick_its_own_three(self, bridge):
        rows = bridge.environmentRows
        by_id = {row["id"]: row["label"] for row in rows}
        assert {"settings_store", "log_file", "python"} <= set(by_id)
        assert by_id["python"] == "Python"


class TestRedownload:
    """The drawer's Redownload: hand the URL to Download, then run what was
    recorded once the inspection lands - and never run it twice."""

    def _seed(self, bridge, tmp_path, kind="video"):
        path = tmp_path / ("clip [dQw4w9WgXcQ].mp4" if kind == "video"
                           else "clip [dQw4w9WgXcQ].en.srt")
        path.write_bytes(b"x" * 64)
        _set_url(bridge, "https://example.com/video?v=dQw4w9WgXcQ")
        _install(bridge, _payload())
        if kind == "subtitle":
            # Record with an explicit English track, so ``detail`` is a label
            # the tests below can remove again on purpose.
            bridge.selectedSubtitleTrack = "en"
        _record(bridge, path, kind)
        return bridge

    def test_redownload_navigates_and_arms_the_pending_run(self, bridge, tmp_path, monkeypatch):
        self._seed(bridge, tmp_path)
        inspected = []
        monkeypatch.setattr(bridge, "inspect", lambda: inspected.append("inspect"))
        tabs = []
        bridge.requestTab.connect(tabs.append)
        bridge.redownload(0)
        assert tabs == [0]
        assert inspected == ["inspect"]
        assert bridge._pending_redownload["kind"] == "video"
        # The recorded format label rides along; the video run ignores it.
        assert bridge._pending_redownload["detail"]

    def test_the_landing_inspection_starts_exactly_one_run(self, bridge, tmp_path, monkeypatch):
        self._seed(bridge, tmp_path)
        monkeypatch.setattr(bridge, "inspect", lambda: None)
        runs = []
        monkeypatch.setattr(bridge, "download", lambda: runs.append("download"))
        bridge.redownload(0)
        _install(bridge, _payload())
        assert runs == ["download"]
        assert bridge._pending_redownload is None
        # A second inspection of the same video must not start a second run.
        _install(bridge, _payload())
        assert runs == ["download"]

    def test_a_subtitle_entry_reselects_and_runs_its_track(self, bridge, tmp_path, monkeypatch):
        self._seed(bridge, tmp_path, kind="subtitle")
        monkeypatch.setattr(bridge, "inspect", lambda: None)
        subs = []
        monkeypatch.setattr(bridge, "downloadSubtitleOnly", lambda: subs.append("sub"))
        bridge.redownload(0)
        _install(bridge, _payload())
        assert subs == ["sub"]
        assert bridge.selectedSubtitleTrack == "en"

    def test_a_subtitle_track_that_no_longer_exists_only_says_so(self, bridge, tmp_path, monkeypatch):
        self._seed(bridge, tmp_path, kind="subtitle")
        monkeypatch.setattr(bridge, "inspect", lambda: None)
        subs = []
        monkeypatch.setattr(bridge, "downloadSubtitleOnly", lambda: subs.append("sub"))
        bridge.redownload(0)
        # The new inspection offers no English track any more.
        _install(bridge, _payload(tracks=[
            {"code": "ja", "name": "Japanese", "kind": "manual",
             "label": "Japanese · manual", "isOriginal": True},
        ]))
        assert subs == []
        assert "no longer offered" in bridge.statusMessage

    def test_a_failed_inspection_drops_the_pending_run(self, bridge, tmp_path, monkeypatch):
        self._seed(bridge, tmp_path)
        monkeypatch.setattr(bridge, "inspect", lambda: None)
        runs = []
        monkeypatch.setattr(bridge, "download", lambda: runs.append("download"))
        bridge.redownload(0)
        bridge._info_gen += 1
        bridge._on_info_done(f"INFOERROR:{bridge._info_gen}|Could not reach the page")
        assert bridge._pending_redownload is None
        assert runs == []

    def test_a_redownload_lines_up_behind_a_running_download(
        self, bridge, tmp_path, monkeypatch
    ):
        """A job on the wire no longer refuses the Library's "again" button."""
        self._seed(bridge, tmp_path)
        monkeypatch.setattr(bridge, "inspect", lambda: None)
        bridge._download_running = True
        tabs = []
        bridge.requestTab.connect(tabs.append)

        bridge.redownload(0)
        assert tabs == [0]
        assert bridge._pending_redownload["kind"] == "video"

        # The landing inspection queues the job behind the one already running.
        jobs = []
        monkeypatch.setattr(bridge, "_enqueue", lambda job: jobs.append(job))
        _install(bridge, _payload())
        assert [job.video_id for job in jobs] == ["dQw4w9WgXcQ"]

    def test_an_entry_without_a_source_url_says_so(self, bridge, tmp_path):
        path = tmp_path / "clip [dQw4w9WgXcQ].mp4"
        path.write_bytes(b"x" * 64)
        bridge._history = [{"path": str(path), "kind": "video", "detail": "VP9 · 1080p"}]
        bridge.historyChanged.emit()
        bridge.redownload(0)
        assert bridge._pending_redownload is None
        assert "without a source URL" in bridge.statusMessage


class TestClipboardText:
    def test_clipboardtext_returns_the_first_non_empty_line(self, bridge):
        from PySide6.QtGui import QGuiApplication

        clip = QGuiApplication.clipboard()
        saved = clip.text()
        try:
            clip.setText("  \nhttps://example.com/watch?v=abcd\ntrailing")
            assert bridge.clipboardText() == "https://example.com/watch?v=abcd"
            clip.setText("")
            assert bridge.clipboardText() == ""
        finally:
            clip.setText(saved or "")
