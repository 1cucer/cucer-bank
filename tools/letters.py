"""Adds the letters of Romanian to the display typeface: ă ș ț and their capitals.

Italiana by Santiago Orozco (SIL Open Font License 1.1) has none of them. Its licence allows changes, but a changed
version must not bear the name, so this one is called Cucer Display. Usage: letters.py italiana.ttf cucer_display.ttf
"""
import sys
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont

font = TTFont(sys.argv[1])
glyphs = font.getGlyphSet()


def box(name):
    pen = BoundsPen(glyphs)
    glyphs[name].draw(pen)
    return pen.bounds


def stem():
    """The thick and the thin of the circumflex say how heavy an accent is here."""
    low, high = box("circumflex")[1], box("circumflex")[3]
    return low, high


def breve(pen, centre, low, high, width):
    """A shallow bowl, thin at its ends and full in the middle, like the round strokes of the letters."""
    half, thick, thin = width / 2, (high - low) * 0.30, (high - low) * 0.11
    pen.moveTo((centre - half, high))
    pen.qCurveTo((centre - half * 0.86, low), (centre, low))
    pen.qCurveTo((centre + half * 0.86, low), (centre + half, high))
    pen.lineTo((centre + half - thin, high))
    pen.qCurveTo((centre + half * 0.70, low + thick), (centre, low + thick))
    pen.qCurveTo((centre - half * 0.70, low + thick), (centre - half + thin, high))
    pen.closePath()


def add(code, name, base, accent):
    pen = TTGlyphPen(glyphs)
    glyphs[base].draw(pen)
    left, bottom, right, top = box(base)
    centre = (left + right) / 2
    if accent == "breve":
        low, high = stem()
        # The accent stands as far above a capital as the circumflex does above its small letter.
        lift = top - box("a")[3]
        breve(pen, centre, low + lift, high + lift, (box("circumflex")[2] - box("circumflex")[0]) * 0.95)
    else:
        mark = box("comma")
        size = 0.82
        gap = (box("a")[3]) * 0.10
        glyphs["comma"].draw(TransformPen(pen, (size, 0, 0, size, centre - size * (mark[0] + mark[2]) / 2, bottom - gap - size * mark[3])))
    font["glyf"][name] = pen.glyph()
    font["hmtx"][name] = font["hmtx"][base]
    font["hmtx"][name] = (font["hmtx"][base][0], font["glyf"][name].xMin if hasattr(font["glyf"][name], "xMin") else 0)
    for table in font["cmap"].tables:
        if table.isUnicode():
            table.cmap[code] = name


order = font.getGlyphOrder()
for letter in [(0x103, "abreve", "a", "breve"), (0x102, "Abreve", "A", "breve"), (0x219, "uni0219", "s", "comma"),
               (0x218, "uni0218", "S", "comma"), (0x21B, "uni021B", "t", "comma"), (0x21A, "uni021A", "T", "comma")]:
    add(*letter)
font.setGlyphOrder([name for name in font.getGlyphOrder()])
# Each new letter keeps the distance to its neighbours that its plain form has.
for lookup in font["GPOS"].table.LookupList.Lookup if "GPOS" in font else []:
    for table in lookup.SubTable:
        if table.LookupType == 2 and table.Format == 1:
            for pairs in table.PairSet:
                for new, old in [("abreve", "a"), ("uni0219", "s"), ("uni021B", "t")]:
                    for record in [r for r in pairs.PairValueRecord if r.SecondGlyph == old]:
                        copy = type(record)()
                        copy.SecondGlyph, copy.Value1, copy.Value2 = new, record.Value1, getattr(record, "Value2", None)
                        pairs.PairValueRecord.append(copy)
                pairs.PairValueRecord.sort(key=lambda r: font.getGlyphID(r.SecondGlyph))
                pairs.PairValueCount = len(pairs.PairValueRecord)
for entry in font["name"].names:
    if entry.nameID in (1, 3, 4, 16):
        entry.string = "Cucer Display"
    elif entry.nameID == 6:
        entry.string = "CucerDisplay-Regular"
    elif entry.nameID == 0:
        entry.string = "Copyright (c) 2011 by Santiago Orozco (hi@typemade.mx). Romanian letters added for Cucer Bank."
for table in ("DSIG", "FFTM"):
    if table in font:
        del font[table]
font.save(sys.argv[2])
