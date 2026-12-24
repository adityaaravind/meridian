#!/usr/bin/env python3
"""Records the guides of the meditation library: assets/mind/library.txt in, assets/mind/voice/ out.

Every topic has a direction: how fast it is said, how long the silence after a sentence is, and how much
it slows down towards the end. The voices are blends, so they belong to this app and copy nobody.

    uv venv env --python 3.12 && uv pip install --python env/bin/python kokoro soundfile pip
    env/bin/python Tools/mind_voice/render.py            # everything
    env/bin/python Tools/mind_voice/render.py story-train

Needs ffmpeg. The model is Kokoro 82M (Apache 2.0), one of the engines of VoiceStudio.
"""
import re
import subprocess
import sys
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[2] / "android/app/src/main/assets/mind"
RATE = 24_000

# id: (accent, blend)
VOICES = {
    "iris": ("a", {"af_heart": 7, "bf_isabella": 3}),
    "cole": ("a", {"am_fenrir": 6, "am_onyx": 4}),
    "rowan": ("b", {"am_fenrir": 5, "bm_fable": 5}),
}

# topic: (speed, seconds after a sentence, speed at the end as a share of the start, loudness in dBFS)
DIRECTION = {
    "basics": (0.84, 0.75, 1.0, -21),
    "ease": (0.82, 0.85, 0.97, -21),
    "attention": (0.88, 0.60, 1.0, -21),
    "focus": (0.90, 0.55, 1.0, -21),
    "energy": (0.92, 0.50, 1.0, -20),
    "kindness": (0.80, 0.95, 1.0, -21),
    "calm": (0.80, 0.90, 0.96, -21),
    "sos": (0.86, 0.70, 0.92, -20),
    "nights": (0.77, 1.15, 0.91, -23),
    "winddown": (0.78, 1.10, 0.92, -23),
    "story": (0.86, 0.80, 0.88, -22),
}
# Said, then followed: the listener needs the time to do it.
BREATH = re.compile(r"\b(breathe?s? (in|out)|exhale|inhale)\b|^(in|out)\b", re.I)


def sessions():
    """Yields (id, topic, spoken lines). Same reading rules as MindLibrary.parse."""
    head, lines = None, []
    for raw in (ROOT / "library.txt").read_text(encoding="utf8").splitlines():
        row = raw.strip()
        if not row or row[0] == "#" or row.startswith("@course "):
            continue
        if row.startswith("@ "):
            if head:
                yield *head, lines
            f = [x.strip() for x in row[2:].split("|")]
            head, lines = (f[0], f[4]), []
        else:
            lines.append(re.sub(r"^(\+ )?(~\d )?", "", row))
    yield *head, lines


def rests(tokens, rest):
    """Where a sentence ends inside a line, as (from second, to second, extra silence)."""
    out, words = [], []
    for i, t in enumerate(tokens[:-1]):
        if t.text not in (".", "!", "?"):
            words.append(t.text)
            continue
        before = next((x.end_ts for x in reversed(tokens[:i]) if x.end_ts), None)
        after = next((x.start_ts for x in tokens[i + 1:] if x.start_ts and x.phonemes and x.phonemes.strip(".,!?;: ")), None)
        if before and after:
            out.append((before, max(after, before), rest * (2.0 if BREATH.search(" ".join(words)) else 1.0)))
        words = []
    return out


def quietest(a, start, end):
    """The sample with the least sound around it, so a cut never falls into a word."""
    lo, hi = max(0, int((start - 0.08) * RATE)), min(len(a), int((end + 0.08) * RATE))
    size = 480
    if hi - lo <= size:
        return (lo + hi) // 2
    power = np.convolve(a[lo:hi] ** 2, np.ones(size), "valid")
    return lo + int(np.argmin(power)) + size // 2


def trim(a):
    loud = np.flatnonzero(np.abs(a) > 0.004)
    a = a[max(0, loud[0] - 700): loud[-1] + 2_400].copy()
    a[:240] *= np.linspace(0, 1, 240)
    a[-1_800:] *= np.linspace(1, 0, 1_800) ** 2
    return a


def say(pipe, voice, line, speed, rest):
    """One line in one breath of the model, which keeps the melody, with the silences between sentences made longer."""
    parts = []
    for r in pipe(line, voice=voice, speed=speed):
        a, at = r.audio.numpy(), 0
        for start, end, extra in rests(r.tokens, rest):
            cut = quietest(a, start, end)
            if cut <= at:
                continue
            parts += [a[at:cut], np.zeros(int(RATE * extra), np.float32)]
            at = cut
        parts.append(a[at:])
    return trim(np.concatenate(parts))


def record(pipe, voice, topic, lines):
    speed, rest, ending, level = DIRECTION[topic]
    for i, line in enumerate(lines):
        now = speed * (1 - (1 - ending) * i / max(1, len(lines) - 1))
        a = say(pipe, voice, line, now, rest)
        rms = np.sqrt(np.mean(a[np.abs(a) > 0.01] ** 2))
        yield np.clip(a * 10 ** (level / 20) / rms, -0.97, 0.97)


def main(only):
    from kokoro import KPipeline
    pipes = {a: KPipeline(lang_code=a, repo_id="hexgrad/Kokoro-82M") for a in "ab"}
    for name, (accent, blend) in VOICES.items():
        voice = sum(pipes[accent].load_voice(n) * k for n, k in blend.items()) / sum(blend.values())
        for sid, topic, lines in sessions():
            if (topic == "story") != (name == "rowan") or only and sid not in only:
                continue
            out = ROOT / "voice" / name / sid
            out.mkdir(parents=True, exist_ok=True)
            for old in out.iterdir():
                old.unlink()
            ms = []
            for i, a in enumerate(record(pipes[accent], voice, topic, lines)):
                ms.append(round(len(a) * 1000 / RATE))
                subprocess.run(
                    ["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-",
                     "-af", "highpass=f=60,equalizer=f=180:t=q:w=0.9:g=1.5,equalizer=f=6500:t=q:w=1:g=-2",
                     "-c:a", "libopus", "-b:a", "28k", "-application", "voip", "-map_metadata", "-1", str(out / f"{i}.ogg")],
                    input=a.astype("<f4").tobytes(), check=True)
            (out / "ms.txt").write_text(",".join(map(str, ms)))
            print(name, sid, len(lines), "lines", round(sum(ms) / 1000), "s", flush=True)


if __name__ == "__main__":
    assert BREATH.search("Breathe in deeply.") and not BREATH.search("Sit down.")
    main(sys.argv[1:])
