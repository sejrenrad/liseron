"""Builds the library shown in the screenshots: nine classics in the public domain, with covers drawn here.

Only "Le Tour du monde en quatre-vingts jours" has its full text, the others are never opened.
The result has the layout of the app's private folder, so it can be copied there as is.
Needs rsvg-convert (librsvg2-bin) and the EB Garamond font.
"""
import datetime, hashlib, html, io, json, math, re, shutil, subprocess, zipfile
from pathlib import Path

HERE = Path(__file__).parent
ADDED = 1790000000000  # a fixed date, so that the pictures do not change from one day to the next
TOUR = "Le Tour du monde en quatre-vingts jours"


def rays(n, r1, r2, **attrs):
    a = " ".join(f'{k.replace("_", "-")}="{v}"' for k, v in attrs.items())
    pts = [(math.cos(2 * math.pi * i / n), math.sin(2 * math.pi * i / n)) for i in range(n)]
    return "".join(f'<path d="M{300 + r1 * x:.1f},{590 + r1 * y:.1f} L{300 + r2 * x:.1f},{590 + r2 * y:.1f}" {a}/>' for x, y in pts)


def petals(n, r, rx, ry, fill):
    return "".join(f'<ellipse cx="300" cy="{590 - r}" rx="{rx}" ry="{ry}" fill="{fill}" transform="rotate({360 * i / n} 300 590)"/>' for i in range(n))


# title lines, author, series number, (background, ink, accent), drawing around the point 300,590
BOOKS = [
    (TOUR, ["Le Tour du monde", "en quatre-vingts", "jours"], "Jules Verne", 11, ("#1F5C5A", "#F6EBD3", "#E8A33D"),
     '<g fill="none" stroke="#F6EBD3" stroke-width="5"><circle cx="300" cy="590" r="185"/><ellipse cx="300" cy="590" rx="80" ry="185"/><path d="M115,590 H485 M140,495 H460 M140,685 H460 M300,405 V775"/></g>'
     '<path d="M70,700 C190,520 400,480 530,540" fill="none" stroke="#E8A33D" stroke-width="12" stroke-dasharray="4 26" stroke-linecap="round"/><circle cx="530" cy="540" r="20" fill="#E8A33D"/>'),
    ("Vingt mille lieues sous les mers", ["Vingt mille lieues", "sous les mers"], "Jules Verne", 6, ("#12304A", "#E4F0F2", "#F2C14E"),
     '<path d="M0,470 Q75,430 150,470 T300,470 T450,470 T600,470 V900 H0 Z" fill="#1B4A6B"/><path d="M0,560 Q75,520 150,560 T300,560 T450,560 T600,560 V900 H0 Z" fill="#23648A"/>'
     '<path d="M120,680 Q300,590 480,680 Q300,770 120,680 Z" fill="#0C2236"/><path d="M120,680 L70,640 V720 Z" fill="#0C2236"/><circle cx="350" cy="680" r="24" fill="#F2C14E"/><path d="M285,640 h60 v-30 h-60 z" fill="#0C2236"/>'),
    ("Voyage au centre de la Terre", ["Voyage au centre", "de la Terre"], "Jules Verne", 3, ("#F0DFC0", "#3A2218", "#C8442B"),
     '<path d="M0,900 L235,430 H365 L600,900 Z" fill="#6B3E2A"/><path d="M95,900 L262,500 H338 L505,900 Z" fill="#94482C"/><path d="M185,900 L280,570 H320 L415,900 Z" fill="#C8442B"/><path d="M250,900 L294,650 H306 L350,900 Z" fill="#F0A33D"/>'),
    ("Madame Bovary", ["Madame", "Bovary"], "Gustave Flaubert", None, ("#E9D5D0", "#5A1F33", "#A63A50"),
     '<path d="M300,850 C290,740 300,700 300,600 M300,760 C240,730 215,690 205,640 M300,730 C360,700 385,660 395,610" fill="none" stroke="#5F6B45" stroke-width="10"/>'
     '<g fill="#A63A50"><circle cx="300" cy="540" r="78"/><circle cx="195" cy="600" r="52"/><circle cx="405" cy="570" r="58"/></g><g fill="none" stroke="#E9D5D0" stroke-width="6"><path d="M300,540 m-42,0 a42,42 0 1 1 42,42 a26,26 0 1 1 20,-44"/><path d="M195,600 m-26,0 a26,26 0 1 1 26,26"/><path d="M405,570 m-30,0 a30,30 0 1 1 30,30"/></g>'),
    ("Les Trois Mousquetaires", ["Les Trois", "Mousquetaires"], "Alexandre Dumas", None, ("#8C2F2B", "#F7E7CE", "#F0B94A"),
     "".join(f'<g transform="rotate({a} 300 600)"><path d="M300,370 L308,730 H292 Z" fill="#F7E7CE"/><path d="M245,730 H355" stroke="#F0B94A" stroke-width="14" stroke-linecap="round"/><path d="M300,735 V800" stroke="#F0B94A" stroke-width="16" stroke-linecap="round"/></g>' for a in (-38, 0, 38))),
    ("Le Horla", ["Le Horla"], "Guy de Maupassant", None, ("#20202B", "#E7E3F1", "#8E7CC3"),
     '<circle cx="300" cy="560" r="190" fill="#8E7CC3"/><circle cx="345" cy="530" r="172" fill="#20202B"/><path d="M0,790 Q150,760 300,790 T600,790 V900 H0 Z" fill="#33304A"/>'),
    ("Notre-Dame de Paris", ["Notre-Dame", "de Paris"], "Victor Hugo", None, ("#2F3E63", "#F3EBDD", "#D9A441"),
     '<circle cx="300" cy="590" r="205" fill="#1E2945"/>' + petals(12, 145, 27, 52, "#D9A441") + petals(12, 72, 12, 32, "#C2574B") + '<circle cx="300" cy="590" r="30" fill="#F3EBDD"/>' + rays(12, 205, 225, stroke="#F3EBDD", stroke_width=8)),
    ("Arsène Lupin, gentleman-cambrioleur", ["Arsène Lupin,", "gentleman-", "cambrioleur"], "Maurice Leblanc", None, ("#E5B93C", "#1D1B1A", "#FFFFFF"),
     '<path d="M195,470 H405 V680 H195 Z M130,680 H470 V715 H130 Z" fill="#1D1B1A"/><path d="M195,625 H405 V655 H195 Z" fill="#B3372F"/><circle cx="370" cy="790" r="42" fill="none" stroke="#1D1B1A" stroke-width="9"/><path d="M412,790 C450,810 455,850 440,900" fill="none" stroke="#1D1B1A" stroke-width="5"/>'),
    ("Alice au pays des merveilles", ["Alice au pays", "des merveilles"], "Lewis Carroll", None, ("#CFE3DA", "#23443B", "#C8433E"),
     "".join(f'<rect x="{300 - s}" y="{610 - s}" width="{2 * s}" height="{2 * s}" fill="{c}" transform="rotate({r} 300 610)"/>' for s, r, c in ((190, 45, "#23443B"), (152, 57, "#F7F3E8"), (118, 70, "#C8433E"), (84, 84, "#F7F3E8"), (52, 100, "#23443B")))),
]


def cover(lines, author, colours, drawing):
    bg, ink, accent = colours
    size = 62 if max(map(len, lines)) > 14 else 74
    title = "".join(f'<text x="300" y="{185 + i * size * 1.08:.0f}" font-size="{size}">{html.escape(l)}</text>' for i, l in enumerate(lines))
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 600 900" width="600" height="900"><rect width="600" height="900" fill="{bg}"/>{drawing}'
           f'<g fill="{ink}" text-anchor="middle" font-family="EB Garamond, Garamond, serif"><text x="300" y="92" font-size="38" letter-spacing="1">{html.escape(author)}</text>{title}</g>'
           f'<path d="M270,112 H330" stroke="{accent}" stroke-width="4"/></svg>')
    return subprocess.run(["rsvg-convert", "-f", "png"], input=svg.encode(), stdout=subprocess.PIPE, check=True).stdout


def chapters():
    """[(title, [paragraphs])] of the only book that is really opened."""
    out = []
    for block in (HERE / "demo/tour-du-monde.txt").read_text(encoding="utf-8").strip().split("\n\n"):
        if block.startswith("# "):
            out.append((block[2:], []))
        else:
            out[-1][1].append(block)
    return out


def paragraph(p):
    return "<p>" + re.sub(r"_(.+?)_", r"<em>\1</em>", html.escape(p, quote=False)) + "</p>"


def epub(title, author, number, png, chaps):
    x = html.escape
    items = "".join(f'<item id="c{i}" href="c{i}.xhtml" media-type="application/xhtml+xml"/>' for i in range(len(chaps)))
    refs = "".join(f'<itemref idref="c{i}"/>' for i in range(len(chaps)))
    page = '<?xml version="1.0" encoding="utf-8"?><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="fr" lang="fr"><head><title>{}</title><style>h1{{font-size:1.25em;font-weight:normal;text-align:center;line-height:1.35;margin:1.2em 0 1.4em}}p{{margin:0;text-indent:1.4em}}</style></head><body>{}</body></html>'
    files = {
        "META-INF/container.xml": '<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>',
        "book.opf": f'<?xml version="1.0" encoding="utf-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">demo-{x(title)}</dc:identifier><dc:title>{x(title)}</dc:title><dc:creator>{x(author)}</dc:creator><dc:language>fr</dc:language></metadata>'
                    f'<manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="cover" href="cover.png" media-type="image/png" properties="cover-image"/>{items}</manifest><spine>{refs}</spine></package>',
        "nav.xhtml": page.format(x(title), '<nav epub:type="toc"><ol>' + "".join(f'<li><a href="c{i}.xhtml">{x(t)}</a></li>' for i, (t, _) in enumerate(chaps)) + "</ol></nav>"),
        "cover.png": png,
        # No space between the tags: the app counts every character of the body to place a highlight.
        **{f"c{i}.xhtml": page.format(x(t), f"<h1>{x(t, quote=False)}</h1>" + "".join(map(paragraph, ps))) for i, (t, ps) in enumerate(chaps)},
    }
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as z:
        for name, data in {"mimetype": "application/epub+zip", **files}.items():
            info = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_STORED if name == "mimetype" else zipfile.ZIP_DEFLATED
            z.writestr(info, data)
    return buf.getvalue()


def last_week(books):
    """Reading times of the whole last week (the current one may have just begun), in minutes by book and day."""
    today = datetime.date.today()
    monday = today - datetime.timedelta(days=today.weekday() + 7)
    minutes = {0: (40, 0, 25, 55, 0, 95, 70), 1: (75, 50, 90, 0, 0, 0, 0), 3: (0, 0, 0, 35, 45, 60, 0), 7: (0, 0, 0, 0, 20, 0, 40)}
    days = {}
    for d in range(7):
        day = {books[i]["id"]: m[d] * 60_000 for i, m in minutes.items() if m[d]}
        days[str(monday + datetime.timedelta(days=d))] = day
    # The second book was read from Monday to Wednesday.
    noon = lambda d: int(datetime.datetime.combine(monday + datetime.timedelta(days=d), datetime.time(12)).timestamp() * 1000)
    books[1].update(startedAt=noon(0), finishedAt=noon(2))
    return dict(days=days)


def build(out: Path, theme="DAY", rule=None):
    """Writes files/ and shared_prefs/ in [out]. [rule] is a (find, replace) pair for the opened book."""
    shutil.rmtree(out, ignore_errors=True)
    for d in ("files/books", "files/covers", "files/annotations", "shared_prefs"):
        (out / d).mkdir(parents=True)
    progress = {0: .34, 1: 1, 3: .62, 5: 1, 7: .08}
    books = []
    for i, (title, lines, author, number, colours, drawing) in enumerate(BOOKS):
        chaps = chapters() if title == TOUR else [(title, ["Livre de démonstration."])]
        png = cover(lines, author, colours, drawing)
        data = epub(title, author, number, png, chaps)
        id_ = hashlib.sha256(data).hexdigest()[:24]
        (out / f"files/books/{id_}.epub").write_bytes(data)
        (out / f"files/covers/{id_}.png").write_bytes(png)
        p = progress.get(i, 0)
        book = dict(id=id_, title=title, authors=[author], language="fr", fileName=f"{id_}.epub", coverFile=f"{id_}.png", fileSize=len(data),
                    addedAt=ADDED - i * 86_400_000, lastReadAt=ADDED - i * 3_600_000, progress=p,
                    status="FINISHED" if p == 1 else "READING" if p else "UNREAD", favorite=i in (0, 6))
        if number:
            book.update(series="Voyages extraordinaires", seriesIndex=number)
        if title == TOUR:
            book.update(position=dict(chapter=0, offset=0), description="Phileas Fogg parie vingt mille livres qu’il fera le tour du monde en quatre-vingts jours ou moins. Il part le soir même, avec Passepartout, le domestique qu’il vient d’engager.")
            if rule:
                book["replacements"] = [dict(id="demo", find=rule[0], replace=rule[1])]
            else:
                body = chaps[0][0] + "".join(p.replace("_", "") for p in chaps[0][1])
                text = "personnage énigmatique, dont on ne savait rien"
                start = body.index(text)
                note = dict(id="demo", chapter=0, start=start, end=start + len(text), text=text, color=0, chapterTitle=chaps[0][0])
                (out / f"files/annotations/{id_}.json").write_text(json.dumps(dict(highlights=[note])), encoding="utf-8")
        books.append(book)
    (out / "files/stats.json").write_text(json.dumps(last_week(books)), encoding="utf-8")
    (out / "files/library.json").write_text(json.dumps(dict(books=books), ensure_ascii=False), encoding="utf-8")
    prefs = dict(app=dict(appTheme="LIGHT", scanOnStart=False), reader=dict(theme=theme, font="SERIF", textAlign="JUSTIFY", textSize=110))
    (out / "shared_prefs/settings.xml").write_text("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>" + "".join(
        f'<string name="{k}">{html.escape(json.dumps(v))}</string>' for k, v in prefs.items()) + "</map>", encoding="utf-8")


if __name__ == "__main__":
    build(HERE.parent / "_demo")
    print("_demo/ is ready")
