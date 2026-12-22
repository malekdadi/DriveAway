"""Rebuild the locally hosted Angular icon font after adding Material Symbols.
Run from Frontend/DriveAway after npm ci and installing fonttools and brotli.
"""
from pathlib import Path
from fontTools import subset
from fontTools.ttLib import TTFont

icons = set("""
badge build calendar_month call close dark_mode directions_boat directions_car
event_available flight groups hotel light_mode location_city location_on logout
menu monitor_heart my_location notifications person receipt_long schedule settings train
""".split())

font = TTFont("node_modules/material-symbols/material-symbols-outlined.woff2")
cmap = font.getBestCmap()
glyphs = {cmap[ord(c)] for icon in icons for c in icon}
letters = {cmap[ord(c)]: c for icon in icons for c in icon}
for lookup in font["GSUB"].table.LookupList.Lookup:
    for table in lookup.SubTable:
        sub = getattr(table, "ExtSubTable", table)
        for first, records in getattr(sub, "ligatures", {}).items():
            for record in records:
                name = "".join(letters.get(g, "?") for g in [first, *record.Component])
                if name in icons:
                    glyphs.add(record.LigGlyph)
                    icons.remove(name)
if icons:
    raise ValueError(f"Unresolved icon ligatures: {icons}")
options = subset.Options()
options.layout_closure = False
subsetter = subset.Subsetter(options)
subsetter.populate(glyphs=glyphs)
subsetter.subset(font)
font.flavor = "woff2"
font.save(Path("src/driveaway-symbols.woff2"))
