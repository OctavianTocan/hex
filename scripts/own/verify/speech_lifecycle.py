"""Tries every order of events in h4x's speech decoding, for the code as it is and for the planned single engine.

    python3 -I scripts/own/verify/speech_lifecycle.py [today|planned]

It is a model, written by hand from CaptureDecoder.kt, MicCapture.kt, SpeechRecognizerService.kt and Whisper.kt: it proves
things about the rules below, not about the Kotlin or native code, and nothing about whether the words are right.

The engine is only ever used, loaded or freed under one lock, which is taken as given here.

Two callers share one engine behind one lock, as in the app: the keyboard (takes 0 and 1, with previews, one worker) and
Android's speech service (take 2, a worker of its own). A run is any mix of: speak, preview, stop, cancel, decode, fail
and deliver.

`today`: one shared slot holds the last cancelled job, and an empty result with another job in the slot counts as a broken
model file, which is deleted. `planned`: every job has its own cancel mark and the engine says why it ended."""
import sys
from collections import deque, namedtuple

SOUND = (2, 2, 1)  # how much each take can hold; the service has no previews to compare with
OWNER = (0, 0, 1)  # the worker of each take

# take: state, sound so far, prepared preview (its length or -1), cancelled, what it will give, how it ended
Take = namedtuple('Take', 'st sound ready cancelled result ended')
# job: take, kind, sound it reads, stage (wait/run/back), why it ended
Job = namedtuple('Job', 'take kind sound stage why')
# slot: today's last cancelled job. marks: jobs with a cancel of their own. todo: cancels that have not reached the engine
World = namedtuple('World', 'takes jobs slot marks todo faults')

START = World(tuple(Take('idle', 0, -1, False, None, None) for _ in OWNER), (None, None), None, frozenset(), frozenset(), 1)


class Broken(Exception):
    pass


def put(xs, i, x):
    return xs[:i] + (x,) + xs[i + 1:]


def name(j):
    return (j.take, j.kind, j.sound)


def steps(w, planned):
    """Every next world, with what happened. Raises Broken when a rule is broken on the way."""
    def cancelled(j):
        return name(j) in w.marks if planned else w.slot == name(j)

    locked = any(j and j.stage != 'wait' for j in w.jobs)
    recording = [i for i, t in enumerate(w.takes) if t.st == 'recording']
    for i, t in enumerate(w.takes):
        def but(**k):
            return w._replace(takes=put(w.takes, i, t._replace(**k)))
        # one keyboard microphone; the second take only after the first
        if t.st == 'idle' and (i == 2 or not [r for r in recording if r != 2]) and (i != 1 or w.takes[0].st != 'idle'):
            yield f'take {i} starts', but(st='recording', sound=1)
        if t.st == 'recording' and t.sound < SOUND[i]:
            yield f'take {i} goes on', but(sound=t.sound + 1)
        if t.st == 'recording':
            yield f'take {i} stops', but(st='queued')
        if t.st in ('recording', 'queued') and not t.cancelled:
            # two steps, as in the app: the take is marked, then the engine is told, if it is working on it
            yield f'take {i} is cancelled', w._replace(takes=put(w.takes, i, t._replace(cancelled=True)), todo=w.todo | {i})
        if i in w.todo:
            j = w.jobs[OWNER[i]]
            hit = name(j) if j and j.take == i else None
            yield f'the engine hears of cancel {i}', w._replace(todo=w.todo - {i}, slot=hit or w.slot, marks=w.marks | {hit} if hit and planned else w.marks)
        if w.jobs[OWNER[i]] is None and not t.cancelled and t.result is None:
            if t.st == 'recording' and i != 2 and t.ready != t.sound:
                yield f'take {i} is previewed', w._replace(jobs=put(w.jobs, 0, Job(i, 'preview', t.sound, 'wait', None)))
            # one worker, oldest first
            if t.st == 'queued' and not (i == 1 and w.takes[0].st == 'queued' and not w.takes[0].cancelled and w.takes[0].result is None):
                if t.ready == t.sound:
                    yield f'take {i} uses its preview', but(result=('text', t.ready))
                else:
                    yield f'take {i} is decoded', w._replace(jobs=put(w.jobs, OWNER[i], Job(i, 'final', t.sound, 'wait', None)))
        # results go in on the main thread, in the order they were spoken
        if t.st == 'queued' and t.result and not t.cancelled and not (i == 1 and w.takes[0].st in ('recording', 'queued') and not w.takes[0].cancelled):
            if t.ended:
                raise Broken('a take was delivered twice')
            if t.result[0] == 'text' and t.result[1] != t.sound:
                raise Broken('the text does not cover the whole recording')
            if i == 0 and w.takes[1].ended in ('text', 'failed'):
                raise Broken('takes arrived in another order')
            yield f'take {i} is delivered', w._replace(takes=put(w.takes, i, t._replace(st='over', ended=t.result[0])))
        if t.st in ('recording', 'queued') and t.cancelled and i not in w.todo:
            yield f'take {i} is dropped', but(st='over', ended='cancelled')
    for n, j in enumerate(w.jobs):
        if not j:
            continue
        t = w.takes[j.take]

        def job(x, **k):
            return w._replace(jobs=put(w.jobs, n, x), **k)
        if j.stage == 'wait':
            if t.cancelled and name(j) not in w.marks:
                yield f'{name(j)} is not begun', job(None)
            elif not locked:
                if planned and cancelled(j):
                    yield f'{name(j)} is not begun', job(None, marks=w.marks - {name(j)})
                else:
                    yield f'{name(j)} runs', job(j._replace(stage='run'))
        elif j.stage == 'run':
            if cancelled(j):
                yield f'{name(j)} stops', job(j._replace(stage='back', why='cancelled'))
            else:
                yield f'{name(j)} is read', job(j._replace(stage='back', why='text'))
                if w.faults:
                    yield f'{name(j)} fails', job(j._replace(stage='back', why='failed'), faults=0)
        else:
            why = j.why
            if not planned and why != 'text':
                why = 'cancelled' if cancelled(j) else 'failed'
            if why == 'failed':
                if j.why == 'cancelled':
                    raise Broken('a cancelled decode was taken for a broken model, and the download deleted')
            new = t
            if why == 'text' and not t.cancelled:
                new = t._replace(result=('text', j.sound)) if j.kind == 'final' else t._replace(ready=j.sound)
            elif why == 'failed' and j.kind == 'final' and not t.cancelled:
                new = t._replace(result=('failed', 0))
            yield f'{name(j)} is over: {why}', job(None, takes=put(w.takes, j.take, new), marks=w.marks - {name(j)})


def finished(w):
    """Nothing more can happen: everything has to be tidy."""
    for i, t in enumerate(w.takes):
        if t.st in ('recording', 'queued'):
            raise Broken(f'take {i} never ends')
        if t.st == 'over' and t.ended is None:
            raise Broken(f'take {i} ended without text, a reason or a cancel')
    if w.marks:
        raise Broken('a cancel mark was left behind')


def tidy(w):
    """Leaves out what can't matter any more, so that the same situation is looked at once. Every job has a new number in the
    app, so an old cancel never meets a later job."""
    live = {name(j) for j in w.jobs if j}
    return w._replace(slot=w.slot if w.slot in live else None,
                      takes=tuple(Take('over', 0, -1, t.cancelled, None, t.ended) if t.st == 'over' else t for t in w.takes))


def lost(w, planned):
    """A decode whose cancel reached the engine, and that goes on all the same."""
    return any(j and j.stage == 'run' and w.takes[j.take].cancelled and j.take not in w.todo and not (name(j) in w.marks if planned else w.slot == name(j)) for j in w.jobs)


def explore(planned):
    seen = {START: None}
    todo = deque([START])
    broken = {}

    def path(w, last=None):
        out = [last] if last else []
        while seen[w]:
            w, how = seen[w]
            out.append(how)
        return out[::-1]
    while todo:
        w = todo.popleft()
        if lost(w, planned):
            broken.setdefault('a cancelled decode goes on to its end', path(w))
        try:
            nexts = list(steps(w, planned))
            if not [1 for how, _ in nexts if not how.endswith('starts')]:
                finished(w)
        except Broken as e:
            broken.setdefault(str(e), path(w))
            continue
        for how, n in nexts:
            n = tidy(n)
            if n not in seen:
                seen[n] = (w, how)
                todo.append(n)
    return len(seen), broken


if __name__ == '__main__':
    bad = False
    for planned in [w == 'planned' for w in sys.argv[1:] or ('today', 'planned')]:
        n, broken = explore(planned)
        print(f"{'planned' if planned else 'today'}: {n} situations, {len(broken)} rules broken")
        for rule, how in broken.items():
            print('  ' + rule)
            print('    ' + '\n    '.join(how))
        bad |= planned and bool(broken)
    sys.exit(bad)
