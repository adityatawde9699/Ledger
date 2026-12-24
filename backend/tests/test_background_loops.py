"""Background loop pacing: each idle poll is a database query, so they must stay infrequent."""
import asyncio

import pytest

import app.workers.imports as worker
import app.workers.maintenance as maintenance
from app.config import settings


class _Stop(Exception):
    pass


def _fake_sleep(record, stop_after):
    async def sleep(seconds):
        record.append(seconds)
        if len(record) >= stop_after:
            raise _Stop
    return sleep


def test_recovery_loop_drains_found_jobs_then_waits_the_configured_interval(monkeypatch):
    found = iter(["job-a", "job-b", None, None])
    processed, sleeps = [], []
    monkeypatch.setattr(worker, "_next_recoverable_import", lambda: next(found))

    async def process(job_id):
        processed.append(job_id)

    monkeypatch.setattr(worker, "_process_import_job", process)
    monkeypatch.setattr(worker.asyncio, "sleep", _fake_sleep(sleeps, stop_after=3))

    with pytest.raises(_Stop):
        asyncio.run(worker._import_recovery_loop())

    assert processed == ["job-a", "job-b"]  # no wait between jobs that are waiting
    assert sleeps == [1, settings.import_recovery_interval_seconds, settings.import_recovery_interval_seconds]


def test_recovery_poll_is_minutes_apart_by_default():
    # It polled every 5 seconds before: 17,280 queries a day on an idle server.
    assert settings.import_recovery_interval_seconds >= 300


def test_maintenance_loop_runs_on_its_configured_interval(monkeypatch):
    cycles, sleeps = [], []
    monkeypatch.setattr(maintenance, "_run_maintenance_cycle", lambda: cycles.append(1))
    monkeypatch.setattr(maintenance.asyncio, "sleep", _fake_sleep(sleeps, stop_after=3))
    monkeypatch.setattr(settings, "maintenance_interval_seconds", 1234)

    with pytest.raises(_Stop):
        asyncio.run(maintenance._maintenance_loop())

    assert len(cycles) == 2
    assert sleeps == [2, 1234, 1234]
