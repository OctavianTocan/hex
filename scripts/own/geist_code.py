"""Colors the code between two ` in the font that does everything (smart-fonts.py), as Geist Mono Highlight does for whole pages.

It is one more part for the mixer of github.com/blakecyze/smart-fonts, written like the maker's own in source/fonts, and goes right after
Geist Markdown, which turns the letters of a piece of code into copies called a.c. Here those copies change once more:
a.ct and a.cu are text in " and ', a.cr a remark, a.cn a number and a.ck a word that languages keep for themselves."""

from smartfont import geist
from smartfont.drawing import MIDDLE, chip
from smartfont.mix import SANS, Smart
from smartfont.palette import light_and_dark
from smartfont.rules import DIGITS, SKIP_NOTHING, WORD, feature, glyph_class, lookup, stand_ins

COLOURS = {'ct': 'text', 'cu': 'text', 'cr': 'remark', 'cn': 'number', 'ck': 'word'}
QUOTES = {'"': 'ct', "'": 'cu'}
WORDS = '''abstract and as assert async await bool boolean break by byte case catch char class const continue data def default defer del delete do
double elif else enum except export extends extern false final finally float fn for from fun func function global go if impl implements import in
include init instanceof int interface internal is lambda let long loop match mod module mut namespace new nil not null object of open or
override package pass private protected protocol pub public raise range return self short signed static str string struct super suspend switch
template this throw throws trait true try type typedef typeof undefined union unsafe unsigned use using val var virtual void when where while with yield
False None True AND AS BY CREATE DELETE DISTINCT FROM GROUP HAVING IN INNER INSERT INTO IS JOIN LEFT LIMIT NOT NULL ON OR ORDER SELECT SET TABLE UPDATE VALUES WHERE'''.split()


def draw(font):
    mono = geist.whole('GeistMono-Regular')
    spaces = font.glyphs(' \u00a0')
    for glyph in font.all_glyphs():
        for suffix, colour in COLOURS.items():
            name = f'{glyph}.{suffix}'
            ink = [] if glyph in spaces else [(font.shape(('mono', glyph), font.tracing(glyph, mono)), colour)]
            font.copy(glyph, name, mono)
            font.paint(name, (chip(font, font.width(name), MIDDLE), 'pill'), *ink)
    for char, suffix in QUOTES.items():
        glyph = font.glyph(char)
        for end in '12':
            font.copy(glyph, f'{glyph}.{suffix}{end}', mono)
            font.paint(f'{glyph}.{suffix}{end}', (chip(font, font.width(f'{glyph}.{suffix}{end}'), MIDDLE), 'pill'),
                       (font.shape(('mono', glyph), font.tracing(glyph, mono)), 'text'))


def change(glyphs, was, now): return f"{glyph_class(stand_ins(glyphs, was))}' by {glyph_class(stand_ins(glyphs, now))}"


def rules(font):
    letters = font.all_glyphs()
    word = [*font.glyphs(WORD), font.glyph('_')]
    digits = font.glyphs(DIGITS)
    before_word = glyph_class(stand_ins([*word, font.glyph('.')], 'c'))
    after_word = glyph_class(stand_ins(word, 'c'))
    slash, colon, hash_mark, hyphen, space, point = font.glyphs('/:#- .')

    texts = []
    for char, suffix in QUOTES.items():
        quote = font.glyph(char)
        inside = glyph_class([f'{quote}.{suffix}1', *(f'{glyph}.{suffix}' for glyph in letters)])
        texts.append(lookup(f'codeText{suffix}', SKIP_NOTHING,
            f"sub {inside} {quote}.c' by {quote}.{suffix}2;",
            f"sub {inside} {change([glyph for glyph in letters if glyph != quote], 'c', suffix)};",
            f"ignore sub {after_word} {quote}.c';",
            f"sub {quote}.c' by {quote}.{suffix}1;"))

    # What stands in a remark is never text, a number or a word of its own.
    everything = [(f'{glyph}.{was}', f'{glyph}.cr') for was in ('c', 'ct', 'cu') for glyph in letters]
    everything += [(f'{font.glyph(char)}.{suffix}{end}', f'{font.glyph(char)}.cr') for char, suffix in QUOTES.items() for end in '12']
    remark = lookup('codeRemark', SKIP_NOTHING,
        f"sub {glyph_class(stand_ins(letters, 'cr'))} [{' '.join(a for a, _ in everything)}]' by [{' '.join(b for _, b in everything)}];",
        f"ignore sub {colon}.c {slash}.c' {slash}.c;",
        f"sub {slash}.c' {slash}.c by {slash}.cr;",
        f"sub {hash_mark}.c' {space}.c by {hash_mark}.cr;",
        f"sub {hyphen}.c' {hyphen}.c {space}.c by {hyphen}.cr;")

    number = lookup('codeNumber', SKIP_NOTHING,
        f"sub {glyph_class(stand_ins([*word, point], 'cn'))} {change(word, 'c', 'cn')};",
        f"sub {glyph_class(stand_ins(digits, 'cn'))} {point}.c' {glyph_class(stand_ins(digits, 'c'))} by {point}.cn;",
        f"ignore sub {after_word} {glyph_class(stand_ins(digits, 'c'))}';",
        f"sub {change(digits, 'c', 'cn')};")

    paint = lookup('codePaint', f"sub {glyph_class(stand_ins(word, 'c'))} by {glyph_class(stand_ins(word, 'ck'))};")
    kept = []
    for one in sorted(WORDS, key=lambda one: (-len(one), one)):
        glyphs = stand_ins(font.glyphs(one), 'c')
        plain = ' '.join(f"{glyph}'" for glyph in glyphs)
        kept += [f'ignore sub {before_word} {plain};', f'ignore sub {plain} {after_word};', 'sub ' + ' '.join(f"{glyph}' lookup codePaint" for glyph in glyphs) + ';']
    return [paint, feature('calt', *texts, remark, number, lookup('codeWords', SKIP_NOTHING, *kept))]


CODE = Smart(key='code', name='Code', about='Colors the words, texts, numbers and remarks of code.', base=SANS,
             palettes=light_and_dark(pill='pill', word='red', text='green', number='amber', remark='firm'), draw=draw, rules=rules)
