"""Tries every order of events for Hold and slide to delete, then again without each of its safeguards.

    python3 -I scripts/own/verify/slide_delete.py

A model written by hand from DeleteSlide, DeleteTrack, DeletePress and KeyboardEngine.deleteMarked: it proves the rules below for
these steps, not the Kotlin itself. Two fields with short texts, an editor that reports selections late and in order, an app that
may change the text or the cursor, or bring up the other field, at any moment."""
import sys
from collections import deque, namedtuple

TEXTS = ('abc', 'xy')
# field: which one has the keyboard. sel: (start, end) in each. late: selections not reported yet. track: None or (field, before, mark,
# starts asked for). app: whether the app may still act. done: how the gesture ended. text0: what each field should hold
World = namedtuple('World', 'field texts sel late track app done want')
START = World(0, TEXTS, ((3, 3), (2, 2)), (), None, 2, None, TEXTS)
GUARDS = ('the same field', 'the selection is checked on lifting', 'a foreign selection ends it', 'a second finger restores')


def put(xs, i, x):
    return xs[:i] + (x,) + xs[i + 1:]


def select(w, start, end):
    """The keyboard asks the field in front for a selection."""
    n = len(w.texts[w.field])
    if end > n:
        return w  # an editor refuses this
    return w._replace(sel=put(w.sel, w.field, (start, end)), late=w.late + ((w.field, start, end),))


def restore(w, off):
    f, before, mark, _ = w.track
    if mark and (f == w.field or 'the same field' in off):
        w = select(w, len(before), len(before))
    return w


def lift(w, off):
    f, before, mark, _ = w.track
    start, end = w.sel[w.field]
    text = w.texts[w.field]
    marked = before[len(before) - mark:]
    out = w._replace(track=None, done='lifted')
    if not mark:
        return out
    same = f == w.field or 'the same field' in off
    if same and (text[start:end] == marked or 'the selection is checked on lifting' in off):
        # what may go is the marked characters, in the place where they were marked, and nothing if others stand there now
        a, b = len(before) - mark, len(before)
        want = put(w.want, f, w.want[f][:a] + w.want[f][b:]) if w.want[f][a:b] == marked else w.want
        out = out._replace(texts=put(w.texts, w.field, text[:start] + text[end:]), sel=put(w.sel, w.field, (start, start)), want=want)
    return out


def steps(w, off):
    if w.track is None and w.done is None:
        start, end = w.sel[w.field]
        if start == end and start:
            yield 'held', w._replace(track=(w.field, w.texts[w.field][:start], 0, frozenset({start})))
    if w.track:
        f, before, mark, asked = w.track
        for n in range(len(before) + 1):
            if n != mark:
                at = len(before) - n
                moved = w
                if f == w.field or 'the same field' in off:
                    moved = select(w, at, len(before))._replace(track=(f, before, n, asked | {at}))
                if moved != w:
                    yield f'slid to {n}', moved
        yield 'lifted', lift(w, off)
        yield 'cancelled', restore(w, off)._replace(track=None, done='cancelled')
        second = lift(w, off) if 'a second finger restores' in off else restore(w, off)._replace(track=None)
        yield 'a second finger', second._replace(done='cancelled')
    if w.late:
        (f, start, end), rest = w.late[0], w.late[1:]
        told = w._replace(late=rest)
        t = w.track
        if t and f == w.field and not (t[0] == f and end == len(t[1]) and start in t[3]) and 'a foreign selection ends it' not in off:
            told = told._replace(track=None, done='ended')
        yield f'told of {start}-{end}', told
    if w.app:
        f = w.field
        text = w.texts[f]
        less = w._replace(app=w.app - 1)
        for new in ('q' + text, text[1:], text + 'q'):
            caret = (len(new), len(new))
            yield f'the app writes {new}', less._replace(texts=put(w.texts, f, new), want=put(w.want, f, new), sel=put(w.sel, f, caret), late=w.late + ((f, *caret),))
        yield 'the app moves the cursor', less._replace(sel=put(w.sel, f, (1, 1)), late=w.late + ((f, 1, 1),))
        # the reports of the field before are not for the keyboard any more
        yield 'the other field', less._replace(field=1 - f, late=())


def wrong(w, how, n):
    if n.texts != n.want:
        return 'text went that was not marked'
    if n.texts != w.texts and not how.startswith('the app') and how != 'lifted':
        return 'text went before the finger lifted'
    if w.track and how in ('cancelled', 'a second finger') and w.track[0] == w.field and w.app == START.app and n.sel != START.sel:
        return 'the cursor was not put back'
    if w.track and not how.startswith('the app') and n.sel[1 - w.track[0]] != w.sel[1 - w.track[0]]:
        return 'another field was touched'
    if how == 'lifted' and w.app == START.app and w.track[2] and len(n.texts[0]) != 3 - w.track[2]:
        return 'marked text stayed although nothing had changed'


def explore(off=()):
    seen = {START: None}
    todo = deque([START])
    while todo:
        w = todo.popleft()
        for how, n in steps(w, off):
            why = wrong(w, how, n)
            if why:
                path = [how]
                while seen[w]:
                    w, before = seen[w]
                    path.append(before)
                return len(seen), why, path[::-1]
            if n not in seen and len(n.late) < 4:
                seen[n] = (w, how)
                todo.append(n)
    return len(seen), None, []


if __name__ == '__main__':
    n, why, path = explore()
    print(f'as written: {n} situations,', f'{why}: {" · ".join(path)}' if why else 'every rule holds')
    for guard in GUARDS:
        _, seen, path = explore((guard,))
        print(f'without "{guard}":', f'{seen}: {" · ".join(path)}' if seen else 'nothing breaks')
    sys.exit(bool(why))
