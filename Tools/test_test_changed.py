import unittest

from test_changed import matching, names

WALK = 'package a\n\nclass WalkFinder(private val x: Int) {\n    fun inner() {}\n}\ninternal fun noneAsleep() = 1\n'


class TestChanged(unittest.TestCase):
    def test_top_level_names_only(self):
        self.assertEqual(names("ui/Walk.kt", WALK), {"Walk.kt", "WalkFinder", "noneAsleep"})

    def test_picks_by_name_or_by_file(self):
        tests = {"A": "WalkFinder().finish()", "B": 'File("ui/Walk.kt")', "C": "WalkFinderOld()", "D": "noneAsleep()"}
        self.assertEqual(matching({"ui/Walk.kt": WALK}, tests), ["A", "B", "D"])
        self.assertEqual(matching({}, tests), [])


if __name__ == "__main__":
    unittest.main()
