"""Copies the sentences the iPhone app uses from Android's nine languages into Meridian.xcstrings.
A Swift file names a sentence with tr("its_android_name"). Run from the repository root."""
import glob, json, re, sys
import xml.etree.ElementTree as ET

LANGS = {"en": "values", "de": "values-de", "es": "values-es", "fr": "values-fr", "it": "values-it", "pl": "values-pl",
         "pt-PT": "values-pt-rPT", "ru": "values-ru", "zh-Hans": "values-zh"}
OUT = "StrandiOS/Resources/Meridian.xcstrings"


def apple(text):
    text = re.sub(r"\\u([0-9a-fA-F]{4})", lambda m: chr(int(m[1], 16)), text or "")
    text = text.replace("\\n", "\n").replace("\\'", "'").replace('\\"', '"').replace("\\@", "@").replace("\\?", "?")
    if text.startswith('"') and text.endswith('"') and len(text) > 1:
        text = text[1:-1]
    text = re.sub(r"%(\d+\$)?s", lambda m: "%" + (m[1] or "") + "@", text)
    return re.sub(r"%(\d+\$)?d", lambda m: "%" + (m[1] or "") + "ld", text)


tables = {}
for lang, folder in LANGS.items():
    t = tables[lang] = {}
    for path in glob.glob(f"android/app/src/main/res/{folder}/*.xml"):
        for node in ET.parse(path).getroot():
            if node.tag == "string":
                t[node.get("name")] = apple("".join(node.itertext()))
            elif node.tag == "plurals":
                t[node.get("name")] = {i.get("quantity"): apple("".join(i.itertext())) for i in node}
extra = json.load(open("Tools/iphone-strings.json"))

# Every tr(...) call: the plain ones, those that choose between two names, and mood_1 to mood_5.
used = {f"mood_{i}" for i in range(1, 6)}
for path in glob.glob("Strand/**/*.swift", recursive=True) + glob.glob("StrandiOS/**/*.swift", recursive=True):
    for line in open(path):
        if re.search(r"\btr\(", line):
            used |= {k for k in re.findall(r'"([a-z]+_\w+)"', line) if k in extra or k in tables["en"]}
            used |= set(re.findall(r'\btr\("([a-z]\w+)"', line))

missing, out = [], {}
for key in sorted(used):
    here = {}
    for lang in LANGS:
        value = extra.get(key, {}).get(lang) or tables[lang].get(key)
        if value is None:
            if lang == "en":
                missing.append(key)
            continue
        if isinstance(value, dict):
            here[lang] = {"variations": {"plural": {q: {"stringUnit": {"state": "translated", "value": v}} for q, v in value.items()}}}
        else:
            here[lang] = {"stringUnit": {"state": "translated", "value": value}}
    out[key] = {"extractionState": "manual", "localizations": here}
json.dump({"sourceLanguage": "en", "strings": out, "version": "1.0"}, open(OUT, "w"), ensure_ascii=False, indent=1)
print(len(out), "sentences")
if missing:
    sys.exit("not found: " + ", ".join(missing))
