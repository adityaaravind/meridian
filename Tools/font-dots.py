"""Doto draws a full stop as a cross of five dots, which reads as a plus in "0.4" and "10:35". This leaves one dot,
with less air around it. Usage: font-dots.py <original doto.ttf> <out.ttf>. Needs fontTools."""
import sys
from fontTools.ttLib import TTFont
from fontTools.ttLib.tables._g_l_y_f import GlyphCoordinates

# character -> the dots that stay, by their centre
DOTS = {".": [(250, 50)], ":": [(250, 50), (250, 450)], ",": [(250, 50), (150, -50)], ";": [(250, 50), (150, -50), (250, 450)]}
SHIFT, WIDTH = -70, 430

font = TTFont(sys.argv[1])
for char, keep in DOTS.items():
    name = font.getBestCmap()[ord(char)]
    glyph = font["glyf"][name]
    variations = font["gvar"].variations[name] if "gvar" in font else []
    points, ends, flags = glyph.getCoordinates(font["glyf"])
    stay, new_ends, start = [], [], 0
    for end in ends:
        dot = points[start:end + 1]
        x, y = (min(p[0] for p in dot) + max(p[0] for p in dot)) / 2, (min(p[1] for p in dot) + max(p[1] for p in dot)) / 2
        if any(abs(x - a) < 20 and abs(y - b) < 20 for a, b in keep):
            stay += range(start, end + 1)
            new_ends.append(len(stay) - 1)
        start = end + 1
    assert len(new_ends) == len(keep), (char, len(new_ends))
    glyph.numberOfContours, glyph.endPtsOfContours = len(new_ends), new_ends
    glyph.coordinates = GlyphCoordinates([(points[i][0] + SHIFT, points[i][1]) for i in stay])
    glyph.flags = type(flags)(flags[i] for i in stay)
    glyph.program.fromBytecode([])
    glyph.recalcBounds(font["glyf"])
    font["hmtx"][name] = (WIDTH, glyph.xMin)
    for tuple_ in variations:
        tuple_.coordinates = [tuple_.coordinates[i] for i in stay] + tuple_.coordinates[-4:]
if "HVAR" in font:
    del font["HVAR"]
font["post"].isFixedPitch = 0
font.save(sys.argv[2])
