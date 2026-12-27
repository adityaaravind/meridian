"""Draws the iPhone app icons from the Android launcher art, so both phones carry the same mark.
Run from the repository root: python3 Tools/iphone-icon.py  (needs rsvg-convert)"""
import re, subprocess

RES = "android/app/src/main/res/drawable/"
ALPHA = re.compile(r"#([0-9A-Fa-f]{2})([0-9A-Fa-f]{6})$")


def colour(value):
    m = ALPHA.match(value)
    return ("#" + m[2], int(m[1], 16) / 255) if m else (value, 1)


def svg(name, prefix):
    xml = open(RES + name + ".xml").read()
    defs, body = [], []
    for i, tag in enumerate(re.findall(r"<path\b[^>]*/>|<path\b[^>]*[^/]>.*?</path>", xml, re.S)):
        a = dict(re.findall(r'android:(\w+)="([^"]*)"', tag))
        shape = f'<path d="{a["pathData"]}"'
        if "<gradient" in tag:
            stops = "".join(
                '<stop offset="{}" stop-color="{}" stop-opacity="{:.3f}"/>'.format(o, *colour(c))
                for o, c in re.findall(r'android:offset="([^"]*)" android:color="([^"]*)"', tag))
            gid = f"{prefix}{i}"
            defs.append(f'<radialGradient id="{gid}" gradientUnits="userSpaceOnUse" cx="{a["centerX"]}" cy="{a["centerY"]}" r="{a["gradientRadius"]}">{stops}</radialGradient>')
            shape += f' fill="url(#{gid})"'
        elif "strokeColor" in a:
            c, o = colour(a["strokeColor"])
            shape += f' fill="none" stroke="{c}" stroke-opacity="{o:.3f}" stroke-width="{a["strokeWidth"]}" stroke-linecap="round"'
        else:
            c, o = colour(a["fillColor"])
            shape += f' fill="{c}" fill-opacity="{o:.3f}"'
        body.append(shape + "/>")
    return "".join(defs), "".join(body)


for background, target in [
    ("ic_launcher_background", ["StrandiOS/Resources/Assets.xcassets/AppIcon.appiconset/icon_1024.png"]),
    ("ic_launcher_background_night", ["StrandiOS/Resources/Assets.xcassets/AppIcon-Navy.appiconset/icon_1024.png"]),
]:
    (d1, b1), (d2, b2) = svg(background, "b"), svg("ic_launcher_foreground", "f")
    art = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="1024" height="1024"><defs>{d1}{d2}</defs>{b1}{b2}</svg>'
    for path in target:
        subprocess.run(["rsvg-convert", "-w", "1024", "-h", "1024", "-b", "#000000", "-o", path], input=art.encode(), check=True)
        subprocess.run(["magick", path, "-alpha", "off", path], check=True)
