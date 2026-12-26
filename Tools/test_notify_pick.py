"""The daily notification lines: the bank follows its own rules, and the picker never repeats itself early."""
import datetime
import importlib.util
import pathlib
import re
import unittest

HERE = pathlib.Path(__file__).parent
spec = importlib.util.spec_from_file_location("notify_pick", HERE / "notify/pick.py")
pick = importlib.util.module_from_spec(spec)
spec.loader.exec_module(pick)


class NotifyPickTests(unittest.TestCase):
    def setUp(self):
        self.bank = pick.load((HERE / "notify/lines.txt").read_text(encoding="utf-8"))

    def test_a_line_comes_back_only_after_all_the_others(self):
        day = datetime.date(2026, 12, 24)
        for moment, lines in self.bank.items():
            seen = [pick.pick(self.bank, day + datetime.timedelta(n))["fresh"][moment] for n in range(len(lines))]
            self.assertEqual(sorted(seen), sorted(lines))

    def test_old_versions_hear_about_the_update_in_a_line_they_accept(self):
        file = pick.pick(self.bank, datetime.date(2026, 12, 26))
        self.assertEqual(file["lines"]["calm"], pick.OUTDATED)
        self.assertNotIn(pick.OUTDATED, file["fresh"].values())
        self.assertEqual(file["lines"]["bed"], file["fresh"]["bed"])
        self.assertTrue(8 <= len(pick.OUTDATED) <= 42 and not pick.BAD.search(pick.OUTDATED))

    def test_bad_lines_are_refused(self):
        for bad in ("Walk 10,000 steps now.", "Say hi to @someone today.", "See www.example.com today", "Short", "x" * 43):
            with self.assertRaises(ValueError):
                pick.load("[walk]\n" + bad)

    def test_the_moments_are_the_ones_the_app_knows(self):
        source = (HERE.parent / "android/app/src/main/java/com/noop/notif/Wit.kt").read_text(encoding="utf-8")
        self.assertEqual(re.findall(r'^    \w+\("(\w+)", R\.string', source, re.M), pick.MOMENTS)


if __name__ == "__main__":
    unittest.main()
