#!/usr/bin/env python3
"""Runs only the Android unit tests that the current change can break.

    python3 Tools/test_changed.py            tests for everything that differs from the last commit
    python3 Tools/test_changed.py main       tests for everything that differs from a branch or commit
    python3 Tools/test_changed.py --list     only prints the test classes

A test belongs to a changed file when it names something that file declares, or the file itself (some tests read
the source). This is a quick check while working: the whole suite still runs once before a release.
"""
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MAIN = "android/app/src/main/"
TESTS = ROOT / "android/app/src/test/java"
DECLARED = re.compile(r"^(?:@\w+(?:\([^)]*\))?\s+)*(?:(?:internal|public|data|sealed|abstract|open|enum|value|annotation|suspend|inline|const)\s+)*"
                      r"(?:class|object|interface|fun|val)\s+(?:<[^>]+>\s*)?(?:[\w.]+\.)?(\w+)", re.M)


def names(path, text):
    """What a test could mention: the file, and what it declares at the top level."""
    return {Path(path).name} | {n for n in DECLARED.findall(text) if len(n) > 3}


def matching(changed, tests):
    """changed: {path: source}, tests: {class name: source}. The classes that mention any changed file."""
    words = set().union(*(names(p, t) for p, t in changed.items())) if changed else set()
    return sorted(c for c, src in tests.items() if words & set(re.findall(r"\w+(?:\.\w+)?", src)) or words & set(re.findall(r"\w+", src)))


def main():
    args = [a for a in sys.argv[1:] if a != "--list"]
    git = lambda *a: subprocess.run(["git", "-C", str(ROOT), *a], capture_output=True, text=True, check=True).stdout.split("\n")
    files = [f for f in git("diff", "--name-only", args[0] if args else "HEAD") + git("ls-files", "-o", "--exclude-standard") if f]
    read = lambda f: (ROOT / f).read_text(encoding="utf-8") if (ROOT / f).is_file() else ""
    tests = {".".join(p.relative_to(TESTS).with_suffix("").parts): p.read_text(encoding="utf-8") for p in TESTS.rglob("*Test.kt")}
    picked = set(matching({f: read(f) for f in files if f.startswith(MAIN) and f.endswith((".kt", ".xml"))}, tests))
    picked |= {c for c in tests if any(f.endswith("/" + c.replace(".", "/") + ".kt") for f in files)}
    print(f"{len(picked)} of {len(tests)} test classes for {len(files)} changed files")
    if "--list" in sys.argv:
        return print("\n".join(sorted(picked)))
    if not picked:
        return
    sys.exit(subprocess.run(["./gradlew", "-q", "testFullDebugUnitTest", *(x for c in sorted(picked) for x in ("--tests", c))], cwd=ROOT / "android", env=os.environ).returncode)


if __name__ == "__main__":
    main()
