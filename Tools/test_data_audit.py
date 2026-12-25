"""The data audit recalculates app numbers from raw rows: correct stored values pass, changed ones are caught."""
import importlib.util
import pathlib
import sqlite3
import tempfile
import unittest
import zipfile

HERE = pathlib.Path(__file__).parent
spec = importlib.util.spec_from_file_location("data_audit", HERE / "data_audit.py")
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)

START = 1800000000  # made-up session start, one local day
SCHEMA = """
create table hrSample (deviceId text, ts integer, bpm integer);
create table rrInterval (deviceId text, ts integer, rrMs integer, seq integer, ord integer, srcChannel integer, tsSuspect integer);
create table sleepSession (deviceId text, startTs integer, endTs integer, efficiency real, restingHr integer, avgHrv real, stagesJSON text);
create table dailyMetric (deviceId text, day text, totalSleepMin real, deepMin real, remMin real, lightMin real, restingHr integer, steps integer);
create table stepSample (deviceId text, ts integer, counter integer, activityClass integer);
create table metricSeries (deviceId text, day text, key text, value real);
"""


def make_db(path, rest_hr=60, hrv=0.0, total=180, steps=236, extra_days=()):
    c = sqlite3.connect(path)
    c.executescript(SCHEMA)
    c.executemany("insert into hrSample values ('d', ?, 60)", [(START + i,) for i in range(1200)])
    c.executemany("insert into rrInterval values ('d', ?, 1000, 0, 0, 5, null)", [(START + i,) for i in range(1200)])
    c.execute("insert into sleepSession values ('d', ?, ?, 90, ?, ?, '[]')", (START, START + 1200, rest_hr, hrv))
    c.execute("insert into dailyMetric values ('d', '2027-01-15', ?, 60, 30, 90, ?, ?)", (total, rest_hr, steps))
    c.executemany("insert into stepSample values ('d', ?, ?, 1)", [(START + i, 4 * i) for i in range(60)])
    for day, hr in extra_days:
        c.execute("insert into dailyMetric (deviceId, day, restingHr) values ('d', ?, ?)", (day, hr))
    c.commit()
    c.close()
    return path


def verdicts(path):
    conn = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
    try:
        return {name: status for name, _app, _mine, status in audit.run_checks(conn)}
    finally:
        conn.close()


class DataAuditTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = pathlib.Path(self.tmp.name)

    def tearDown(self):
        self.tmp.cleanup()

    def test_correct_stored_values_are_ok(self):
        v = verdicts(make_db(str(self.dir / "good.sqlite")))
        self.assertEqual(v[f"resting pulse {audit.local_day(START)}"], audit.OK)
        self.assertEqual(v[f"night HRV {audit.local_day(START)}"], audit.OK)
        self.assertEqual(v["sleep stage minutes 2027-01-15"], audit.OK)
        self.assertEqual(v["steps 2027-01-15"], audit.OK)

    def test_changed_stored_values_differ(self):
        path = make_db(str(self.dir / "bad.sqlite"), rest_hr=70, hrv=25.0, total=200, steps=999)
        v = verdicts(path)
        self.assertEqual(v[f"resting pulse {audit.local_day(START)}"], audit.DIFFERS)
        self.assertEqual(v[f"night HRV {audit.local_day(START)}"], audit.DIFFERS)
        self.assertEqual(v["sleep stage minutes 2027-01-15"], audit.DIFFERS)
        self.assertEqual(v["steps 2027-01-15"], audit.DIFFERS)

    def test_weekly_figure_with_few_nights_differs(self):
        path = str(self.dir / "weekly.sqlite")
        make_db(path, extra_days=[("2027-01-13", 60), ("2027-01-14", 60)])
        c = sqlite3.connect(path)
        c.execute("insert into metricSeries values ('d', '2027-01-15', 'vitality', 50)")
        c.commit()
        c.close()
        self.assertEqual(verdicts(path)["weekly vitality 2027-01-15 (nights of resting pulse)"], audit.DIFFERS)

    def test_empty_database_gives_no_data(self):
        path = str(self.dir / "empty.sqlite")
        sqlite3.connect(path).close()
        v = verdicts(path)
        self.assertTrue(v)
        self.assertTrue(all(status == audit.NO_DATA for status in v.values()))

    def test_zip_with_parent_path_member_is_refused(self):
        zpath = self.dir / "evil.zip"
        with zipfile.ZipFile(zpath, "w") as z:
            z.writestr("../evil.sqlite", b"not a database")
        with self.assertRaises(ValueError):
            audit.unpack(zpath, self.dir)
        self.assertFalse((self.dir.parent / "evil.sqlite").exists())


if __name__ == "__main__":
    unittest.main()
