#!/usr/bin/env python3
"""Makes the smart fonts in assets/smart from their makers' own files, each pinned by commit or by its SHA-256.

    uv run --with fonttools==4.60.1 --with brotli==1.1.0 --with uharfbuzz==0.51.6 python scripts/own/smart-fonts.py

Android shapes text one word at a time: Minikin's LayoutSplitter cuts it at every space, so a rule that reads across words never
matches there. It doesn't cut at a no-break space. So each font's no-break space becomes its ordinary one, the app draws its lines
with those, and the rules see the whole line. Nothing else about the letters or rules changes, and the end of this script proves it.
No font's code is run: they hold ordinary OpenType tables only, which is checked too.

The last one is all the Geist ones in one. No such file exists, but the maker of five of them has a mixer. It runs here from the same commit,
with geist_code.py as a sixth part, for the colors that Geist Mono Highlight gives code."""
import hashlib, io, pathlib, re, shutil, sys, tarfile, tempfile, urllib.request
import uharfbuzz as hb
from fontTools import subset
from fontTools.ttLib import TTFont

CYZE = 'https://raw.githubusercontent.com/blakecyze/smart-fonts/e411a337237bb3b5b87166998970bffef927ca0d/fonts/ttf/'
SLOP = 'https://raw.githubusercontent.com/context-dot-dev/slopsans/af4222c3fc2cca9315d18497eb586ce90ff28d8c/dist/'
FONTS = {  # name: (from, its SHA-256, lines that have to shape as in the original)
    'slop_sans': (SLOP + 'SlopSans.ttf', 'e3059e0199f52e0670ff825659f0f8f0d87e417cb6b5d7344b1a7864952dd122',
        ['Let that sink in.', 'Let that sink into the sand.', 'It is a testament to the power of teamwork.', 'We need to delve into the details.']),
    # The page has no version to pin, only this file. Its woff2 has COLR v0, which Android 12 draws; its ttf has v1, for 13 and later.
    'geist_mono_highlight': ('https://geist-mono-highlight.vercel.app/GeistMonoHighlight.woff2', '2fcf2ab476212331a9695e88a32bf18e4c73184e68dd4d70835510b15a797cb4',
        ['const answer = "forty two"; // the answer', 'def add(a, b): return a + b', 'SELECT name FROM users WHERE id = 7']),
    'geist_markdown': (CYZE + 'GeistMarkdown.ttf', '9523d7af819b5aff8ba3b1e2749adea42def333559539d627a1e505ac99abe14',
        ['# Shopping list', '- [x] milk and **good** bread', 'some *soft* words and `code`']),
    'geist_subtext': (CYZE + 'GeistSubtext.ttf', 'ddefd85e6699da9101f884d4843d50b94a66d6b794672005b98a01449556f012',
        ['Sorry to bother you, just checking in.', 'Per my last email, as already stated.']),
    'geist_charts': (CYZE + 'GeistCharts.ttf', 'e888293b1be618330eac915803ff4c214aeee147e527dde22e96ce5dba98623f',
        ['Steps [2,4,3,6,8,9] are +38% and 85% done', 'Steps [2, 4, 3, 6, 8, 9]']),
    'geist_hex': (CYZE + 'GeistHex.ttf', '9130e79692f85bf5b8e1ca8ddaa479481fd8bf033e5e0da4275e054daea101b2',
        ['The button is #FF4F00, the link #2A6FDB.']),
    'geist_shortcuts': (CYZE + 'GeistShortcuts.ttf', '5983047854e038b6cf494b58dc385258632e106591eca6fccd552dd779fbeecd',
        ['Press Ctrl+Shift+P, then [Enter]']),
}
MIXER = 'https://codeload.github.com/blakecyze/smart-fonts/tar.gz/e411a337237bb3b5b87166998970bffef927ca0d', '88fa75b404d3244813dd33f39eb742b0ac58a57d2e51bbc68cddd4a164402ccb'
MIXED = ['geist_markdown', 'geist_hex', 'geist_shortcuts', 'geist_charts', 'geist_subtext']
CODE = ['`const name = "h4x"; // ok`', '`for x in range(10): return None`', "`it's 'text' # note`", '`SELECT id FROM users WHERE age > 21`', 'plain for text, "said" 21 times // so']
TABLES = set('GlyphOrder head hhea maxp OS/2 hmtx cmap fpgm prep cvt loca glyf name post gasp GDEF GPOS GSUB COLR CPAL fvar gvar avar HVAR MVAR STAT vhea vmtx meta DSIG'.split())


def shape(data, text):
    """Every glyph's name, place in the text and advance."""
    face = hb.Face(data); font = hb.Font(face); buffer = hb.Buffer(); buffer.add_str(text); buffer.guess_segment_properties(); hb.shape(font, buffer, {})
    return [(font.glyph_to_string(i.codepoint), i.cluster, p.x_advance, p.x_offset, p.y_offset) for i, p in zip(buffer.glyph_infos, buffer.glyph_positions)]


def coloured(data, text):
    """The places in the text that get colors."""
    layers = TTFont(io.BytesIO(data))['COLR'].ColorLayers
    face = hb.Face(data); font = hb.Font(face); buffer = hb.Buffer(); buffer.add_str(text); buffer.guess_segment_properties(); hb.shape(font, buffer, {})
    names = TTFont(io.BytesIO(data)).getGlyphOrder()
    return {i.cluster for i in buffer.glyph_infos if names[i.codepoint] in layers}


def fetch(name, url, pin):
    source = urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'}), timeout=60).read()
    found = hashlib.sha256(source).hexdigest()
    if found != pin: sys.exit(f'{name}: the file has changed, {found}')
    return source


def mix():
    """All of them in one, by the maker's own program."""
    with tempfile.TemporaryDirectory() as work:
        tarfile.open(fileobj=io.BytesIO(fetch('mixer', *MIXER))).extractall(work, filter='data')
        source = next(pathlib.Path(work).iterdir()) / 'source'
        shutil.copy(pathlib.Path(__file__).with_name('geist_code.py'), source / 'fonts/code.py')
        sys.path.insert(0, str(source))
        from fonts import CHARTS, HEX, MARKDOWN, SHORTCUTS, SUBTEXT
        from fonts.code import CODE as colours
        from smartfont.mix import SANS, build
        return build([MARKDOWN, colours, HEX, SHORTCUTS, CHARTS, SUBTEXT], 'Geist Everything', SANS).save(pathlib.Path(work) / 'mix')[0].read_bytes()


def make(name, source):
    font = TTFont(io.BytesIO(source), recalcTimestamp=False)
    odd = {t.strip() for t in font.keys()} - TABLES
    if odd: sys.exit(f'{name}: unexpected tables {odd}')
    if font['OS/2'].fsType: sys.exit(f'{name}: may not be embedded')
    if font['COLR'].version != 0: sys.exit(f'{name}: COLR v{font["COLR"].version}')
    font.flavor = None
    before = io.BytesIO(); font.save(before)
    if name == 'slop_sans':
        # ss01 to ss03 add up a hidden score for whole passages. It says nothing reliable about who wrote a text: left out.
        options = subset.Options(layout_features=['calt', 'kern', 'mark', 'mkmk'], name_IDs=['*'], name_languages=['*'], glyph_names=True, notdef_outline=True, hinting=True, recalc_timestamp=False)
        cut = subset.Subsetter(options); cut.populate(unicodes=font.getBestCmap().keys()); cut.subset(font)
    for table in font['cmap'].tables:
        if 32 in table.cmap: table.cmap[160] = table.cmap[32]
    after = io.BytesIO(); font.save(after)
    return before.getvalue(), after.getvalue()


out = pathlib.Path(__file__).resolve().parents[2] / 'android/app/src/main/assets/smart'
out.mkdir(exist_ok=True)
sources = {name: fetch(name, url, pin) for name, (url, pin, _) in FONTS.items()}
sources['geist_everything'] = mix()
lines_of = {name: lines for name, (_, _, lines) in FONTS.items()}
lines_of['geist_everything'] = [line for name in MIXED for line in lines_of[name]] + CODE
for name in MIXED:
    for line in lines_of[name]:
        own, all_in_one = (coloured(sources[one], line) for one in (name, 'geist_everything'))
        if not own <= all_in_one: sys.exit(f'geist_everything: colors less than {name}: {line}')
for name, source in sources.items():
    if sys.argv[1:] and name not in sys.argv[1:]: continue
    lines = lines_of[name]
    before, after = make(name, source)
    for line in lines:
        whole = shape(before, line)
        if shape(after, line.replace(' ', '\u00a0')) != whole: sys.exit(f'{name}: shapes otherwise: {line}')
        words = [g[0] for part in re.findall(r' |[^ ]+', line) for g in shape(before, part)]
        print(f'{name}: same; word by word {"the same" if words == [g[0] for g in whole] else "it would fail"}: {line}')
    (out / f'{name}.ttf').write_bytes(after)
    print(f'{name}: {len(before)} to {len(after)} bytes, SHA-256 {hashlib.sha256(after).hexdigest()}')
