# Fixed cuts of Doto for the iPhone app, with the tighter spacing Meridian uses.
import sys
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
src, out = sys.argv[1:]
for name, wght, rond, track in [("Regular",800,0,-35),("Medium",850,0,-35),("Bold",900,0,-35),("Round",800,100,-20)]:
    f = instantiateVariableFont(TTFont(src), {"wght":wght,"ROND":rond})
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
