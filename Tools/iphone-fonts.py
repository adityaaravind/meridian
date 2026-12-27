# Fixed cuts of Doto for the iPhone app, with the tighter spacing Meridian uses.
import sys
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont
from fontTools.ttLib.tables._g_l_y_f import Glyph, GlyphCoordinates
from fontTools.varLib.instancer import instantiateVariableFont
src, out = sys.argv[1:]

# Doto draws a full stop as a little cross of five dots, which reads as a plus in "0.4" and "10:35".
# One dot each, and less air around it: glyph -> the dots that stay, by their centre.
DOTS = {".": [(250, 50)], ":": [(250, 50), (250, 450)], ",": [(250, 50), (150, -50)], ";": [(250, 50), (150, -50), (250, 450)]}


def tidy(f):
    for char, keep in DOTS.items():
        name = f.getBestCmap()[ord(char)]
        points, ends, flags = f["glyf"][name].getCoordinates(f["glyf"])
        pen, start = TTGlyphPen(None), 0
        for end in ends:
            dot, on = points[start:end + 1], flags[start:end + 1]
            start = end + 1
            xs, ys = [x for x, _ in dot], [y for _, y in dot]
            if any(abs((min(xs) + max(xs)) / 2 - x) < 20 and abs((min(ys) + max(ys)) / 2 - y) < 20 for x, y in keep):
                part = Glyph()
                part.numberOfContours, part.endPtsOfContours = 1, [len(dot) - 1]
                part.coordinates, part.flags = GlyphCoordinates([(x - 70, y) for x, y in dot]), on
                part.draw(pen, None)
        f["glyf"][name] = pen.glyph()
        f["glyf"][name].recalcBounds(f["glyf"])
        f["hmtx"][name] = (395, f["glyf"][name].xMin)
for name, wght, rond, track in [("Regular",800,0,-35),("Medium",850,0,-35),("Bold",900,0,-35),("Round",800,100,-20)]:
    f = instantiateVariableFont(TTFont(src), {"wght":wght,"ROND":rond})
    tidy(f)
    k = round(track * f["head"].unitsPerEm / 1000)
    hm, glyf = f["hmtx"], f["glyf"]
    half = k // 2
    for g in f.getGlyphOrder():
        a, l = hm[g]
        if a > 0: hm[g] = (a + k, l)
    ps = f"MeridianDoto-{name}"; fam = f"Meridian Doto {name}"
    for r in list(f["name"].names):
        if r.nameID in (1,16): r.string = fam
        elif r.nameID in (2,17): r.string = "Regular"
        elif r.nameID in (3,6): r.string = ps
        elif r.nameID == 4: r.string = fam
    if "STAT" in f: del f["STAT"]
    f["OS/2"].usWeightClass = 400
    f["head"].macStyle = 0
    f["OS/2"].fsSelection = (f["OS/2"].fsSelection & ~0x21) | 0x40
    f["post"].isFixedPitch = 0
    f.save(f"{out}/{ps}.ttf")
    print(ps, f["OS/2"].sTypoAscender, f["hhea"].ascent, f["hhea"].descent, f["head"].unitsPerEm)
