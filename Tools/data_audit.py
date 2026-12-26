#!/usr/bin/env python3
"""Recalculate the app's numbers from the raw strap rows in a backup and compare them with the stored values.

usage: python3 Tools/data_audit.py <backup.noopbak.zip or .sqlite> [--day YYYY-MM-DD]

Prints one line per check: name, app value, recalculated value, OK / DIFFERS / NO DATA.
Exit code 1 if any check DIFFERS. Standard library only. The database is opened read-only.
"""
import argparse
import datetime as dt
import pathlib
import shutil
import sqlite3
import statistics as st
import sys
import tempfile
import zipfile

OK, DIFFERS, NO_DATA = "OK", "DIFFERS", "NO DATA"

TOL_MIN = 1.0      # minutes, stage sum vs stored total
TOL_HRV = 1.0      # ms, night HRV
TOL_BPM = 1.0      # bpm, resting pulse
WEEK_MIN_NIGHTS = 4
WEEKLY_KEYS = ("vitality", "body_age")


def unpack(src, dest_dir):
    """Copy the single .sqlite member of a backup zip into dest_dir. Refuses unsafe member names."""
    with zipfile.ZipFile(src) as z:
        infos = [i for i in z.infolist() if not i.is_dir()]
        for i in infos:
            name = i.filename
            if name.startswith(("/", "\\")) or "\\" in name or ".." in pathlib.PurePosixPath(name).parts:
                raise ValueError(f"unsafe member name in backup: {name!r}")
        sq = [i for i in infos if pathlib.PurePosixPath(i.filename).name.endswith(".sqlite")]
        if not sq:
            raise ValueError("no .sqlite member in backup")
        out = pathlib.Path(dest_dir) / "backup.sqlite"
        with z.open(sq[0]) as zin, open(out, "wb") as zout:
            shutil.copyfileobj(zin, zout)
        return out


def connect_ro(path):
    uri = pathlib.Path(path).resolve().as_uri() + "?mode=ro"
    return sqlite3.connect(uri, uri=True)


def local_day(ts):
    """The day in this computer's time zone. Set TZ when the phone was in another one."""
    return dt.datetime.fromtimestamp(ts).date().isoformat()


def in_day(ts, day):
    return day is None or local_day(ts) == day


def clean_rr(v):
    """Keep 300-2000 ms beats within 20% of the median of their neighbours."""
    a = [(i, x) for i, x in enumerate(v) if 300 <= x <= 2000]
    keep = []
    for n, (i, x) in enumerate(a):
        nb = [a[m][1] for m in range(max(0, n - 2), min(len(a), n + 3)) if m != n]
        if len(nb) < 2 or abs(x - st.median(nb)) / st.median(nb) <= 0.2:
            keep.append((i, x))
    return keep


def rmssd(v):
    """Successive differences of adjacent kept beats, needs at least 20 kept beats."""
    k = clean_rr(v)
    if len(k) < 20:
        return None
    d = [(b[1] - a[1]) ** 2 for a, b in zip(k, k[1:]) if b[0] == a[0] + 1]
    return (sum(d) / len(d)) ** 0.5 if d else None


def walking_steps(rows):
    """Counter deltas (16-bit) that happen while walking/running at a plausible rate. Yields (ts, steps)."""
    for a, b in zip(rows, rows[1:]):
        d = (b[1] - a[1]) & 0xFFFF
        dt_s = b[0] - a[0]
        if 1 <= d < 512 and b[2] in (1, 2) and d <= dt_s * 4:
            yield b[0], d


def check_pulse(q, day):
    rows = [r for r in q("select ts,bpm from hrSample order by ts") if in_day(r[0], day)]
    if not rows:
        return []
    ts = [r[0] for r in rows]
    outside = sum(not 25 <= b <= 230 for _, b in rows)
    gaps = sum(b - a > 60 for a, b in zip(ts, ts[1:]))
    beats = sum(b for _, b in {r[0]: r for r in rows}.values()) / 60  # each second counted once
    return [
        ("pulse readings", None, len(rows), None),
        ("pulse outside 25-230 bpm", None, outside, None),
        ("pulse seconds covered", None, len(set(ts)), None),
        ("pulse gaps over 60 s", None, gaps, None),
        ("heartbeats sum(bpm)/60", None, round(beats, 1), None),
    ]


def check_sleep_stages(q, day):
    out = []
    for d, total, deep, rem, light in q(
        "select day,totalSleepMin,deepMin,remMin,lightMin from dailyMetric order by day"
    ):
        if (day and d != day) or total is None:
            continue
        s = (deep or 0) + (rem or 0) + (light or 0)
        out.append((f"sleep stage minutes {d}", round(total, 1), round(s, 1), abs(s - total) <= TOL_MIN))
    return out


def check_night_hrv(q, day):
    rr = q("select ts,rrMs from rrInterval where srcChannel=5 and tsSuspect is null order by ts,ord")
    out = []
    for start, end, stored in q("select startTs,endTs,avgHrv from sleepSession order by startTs"):
        if not in_day(start, day) or stored is None:
            continue
        seg = [r for r in rr if start <= r[0] <= end]
        vals = [rmssd([r for t, r in seg if s <= t < s + 300]) for s in range(start, end, 300)]
        vals = [v for v in vals if v is not None]
        if not vals:
            out.append((f"night HRV {local_day(start)}", round(stored, 1), None, None))
            continue
        mine = st.mean(vals)
        out.append((f"night HRV {local_day(start)}", round(stored, 1), round(mine, 1), abs(mine - stored) <= TOL_HRV))
    return out


def check_resting_pulse(q, day):
    hr = dict(q("select ts,bpm from hrSample"))
    out = []
    for start, end, stored in q("select startTs,endTs,restingHr from sleepSession order by startTs"):
        if not in_day(start, day) or stored is None:
            continue
        w = [st.mean([v for t, v in hr.items() if s <= t < s + 300]) for s in range(start, end - 300, 300)
             if any(s <= t < s + 300 for t in hr)]
        if not w:
            out.append((f"resting pulse {local_day(start)}", stored, None, None))
            continue
        mine = min(w)
        out.append((f"resting pulse {local_day(start)}", stored, round(mine, 1), abs(mine - stored) <= TOL_BPM))
    return out


def check_steps(q, day):
    """A day runs from falling asleep to the next time, or from midnight without a night. The stored count may be some
    minutes old, and in bed the app keeps only real walking bouts, so it lies between two bounds."""
    nights = q("select startTs,endTs from sleepSession")
    onsets = sorted((v, d) for d, v in q("select day,value from metricSeries where key='day_cycle_onset_ts'"))
    last = (q("select max(ts) from stepSample") or [(0,)])[0][0] or 0

    def cycle_day(ts):
        return next((d for v, d in reversed(onsets) if v <= ts < v + 36 * 3600), local_day(ts))

    outside, every = {}, {}
    for ts, n in walking_steps(q("select ts,counter,activityClass from stepSample order by ts")):
        d = cycle_day(ts)
        every[d] = every.get(d, 0) + n
        if ts < last - 3600 and not any(a <= ts <= b for a, b in nights):
            outside[d] = outside.get(d, 0) + n
    out = []
    for d, stored in q("select day,steps from dailyMetric order by day"):
        if (day and d != day) or stored is None:
            continue
        low, high = outside.get(d, 0), every.get(d, 0)
        out.append((f"steps {d}", stored, f"{low} to {high}", low <= stored <= high))
    return out


def check_weekly_needs_nights(q, day):
    rest = {}
    for dev, d, rhr in q("select deviceId,day,restingHr from dailyMetric where restingHr is not null"):
        rest.setdefault(dev, set()).add(d)
    out = []
    for dev, d, key, value in q("select deviceId,day,key,value from metricSeries where key in (?,?)", *WEEKLY_KEYS):
        if day and d != day:
            continue
        end = dt.date.fromisoformat(d)
        nights = sum((end - dt.timedelta(n)).isoformat() in rest.get(dev, ()) for n in range(7))
        out.append((f"weekly {key} {d} (nights of resting pulse)", round(value, 1), nights, nights >= WEEK_MIN_NIGHTS))
    return out


CHECKS = [
    check_pulse,
    check_sleep_stages,
    check_night_hrv,
    check_resting_pulse,
    check_steps,
    check_weekly_needs_nights,
]


def run_checks(conn, day=None):
    q = lambda sql, *a: conn.execute(sql, a).fetchall()
    lines = []
    for check in CHECKS:
        try:
            rows = check(q, day)
        except sqlite3.OperationalError:
            rows = []
        if not rows:
            lines.append((check.__name__, None, None, NO_DATA))
            continue
        for name, app, mine, verdict in rows:
            if verdict is None:
                status = NO_DATA
            elif verdict is True:
                status = OK
            elif verdict is False:
                status = DIFFERS
            else:
                status = OK if verdict == OK else DIFFERS
            lines.append((name, app, mine, status))
    return lines


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("backup")
    ap.add_argument("--day", type=lambda s: dt.date.fromisoformat(s).isoformat())
    args = ap.parse_args(argv)
    tmp = tempfile.mkdtemp(prefix="noop-audit-")
    try:
        db = unpack(args.backup, tmp) if args.backup.endswith(".zip") else pathlib.Path(args.backup)
        conn = connect_ro(db)
        try:
            lines = run_checks(conn, args.day)
        finally:
            conn.close()
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    for name, app, mine, status in lines:
        print(f"{name}: app={app if app is not None else '-'} recalc={mine if mine is not None else '-'} {status}")
    return 1 if any(s == DIFFERS for *_, s in lines) else 0


if __name__ == "__main__":
    sys.exit(main())
