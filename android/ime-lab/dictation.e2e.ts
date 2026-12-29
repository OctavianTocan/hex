import { test, expect } from 'e2e'
import { execFileSync } from 'node:child_process'
import { setTimeout as wait } from 'node:timers/promises'

type Rect = {x:number, y:number, width:number, height:number}
type Node = {ref:string, label:string, enabled:boolean, rect:Rect, visibleToUser:boolean, bundleId:string}

function drive(...args: string[]) {
  return execFileSync(process.env.AD!, args, {encoding:'utf8', timeout:20000, stdio:['ignore','pipe','pipe']})
}
function mic(...args:string[]) {
  execFileSync(process.env.H4X_PYTHON!, ['speech-input.py', ...args], {timeout:16000})
}
function tap(r:Rect) {
  drive('tap', String(Math.floor(r.x + r.width/2)), String(Math.floor(r.y + r.height/2)))
}
function inspect() {
  const tree:Node[] = JSON.parse(drive('snapshot','--force-full','--json')).data.nodes
  const keys = tree.filter(n => n.bundleId === 'com.octaviantocan.hex' && n.visibleToUser)
  const field = tree.find(n => n.bundleId === 'local.h4x.editor' && n.label?.startsWith('selection '))
  const match = field?.label.match(/^selection (\d+) (\d+) (normal|refuse|refused) \[(.*)\]$/)
  if (!match) throw Error('Missing disposable editor or selection')
  const undo = keys.find(n => n.label === 'Undo dictation')
  const cancel = keys.find(n => n.label === 'Cancel dictation')
  const busy = keys.find(n => !n.enabled && /Transcribing/.test(n.label))
  const finish = keys.find(n => n.label === 'Finish dictation')
  const start = keys.find(n => n.label === 'h4x dictation')
  const text = match[4]
  if (undo && (!text || busy || finish || cancel)) throw Error('Premature or overlapping Undo')
  return {text, undo, cancel, busy, finish, start, mode:match[3],
          toolbar:keys.some(n => n.label === 'h4x menu'), caret:+match[1], end:+match[2],
          silent:keys.some(n => n.label === 'No speech heard')}
}

async function begin(refuse = false) {
  const status = drive('keyboard','status')
  expect(status).toContain('Input method: com.octaviantocan.hex')
  expect(status).toContain('Focused package: local.h4x.editor')
  mic() // Refuse to start a take if the emulator uses a host microphone.
  drive('press',refuse ? 'Refuse dictation' : 'empty')
  const seed = inspect()
  if (!seed.start || seed.text) throw Error('Expected idle microphone and empty field')
  tap(seed.start.rect)
  const live = inspect()
  if (!live.finish || !live.cancel) throw Error('Recording never began')
  expect(live.cancel.rect.x + live.cancel.rect.width).toBeLessThanOrEqual(live.finish.rect.x)
  expect(live.cancel.rect.x).toBeLessThan(140)
  expect(live.finish.rect.x).toBeGreaterThan(900)
  expect(live.undo).toBeUndefined()
  return {finish:live.finish.rect,cancel:live.cancel.rect,ref:live.finish.ref}
}

async function idle() {
  const end = Date.now()+60000
  do {
    const state = inspect()
    if (state.start && (state.toolbar || state.silent || state.undo || state.mode === 'refused')) return state
    await wait(120)
  } while (Date.now()<end)
  throw Error('IME failed to return to idle')
}

test('cancel while listening returns to an empty editor', async () => {
  const live = await begin()
  tap(live.cancel)
  const result = await idle()
  expect(result.text).toBe('')
  expect(result.undo).toBeUndefined()
})

test('silent take produces no Undo', async () => {
  const live = await begin()
  await wait(1000)
  tap(live.finish)
  const result = await idle()
  expect(result.silent).toBe(true)
  expect(result.text).toBe('')
  expect(result.undo).toBeUndefined()
})

for (const cancel of [true,false]) {
  test(cancel ? 'cancel pending transcription' : 'repeated Finish inserts once and Undo restores the field', async () => {
    const live = await begin()
    mic(process.env.H4X_SPEECH!)
    // Send both releases in one driver command to exercise the fast double tap.
    if (cancel) tap(live.finish)
    else drive('press', '@'+live.ref+',@'+live.ref)
    const pending = inspect()
    if (!pending.busy || !pending.cancel) throw Error('Need a slower local model to observe pending transcription')
    expect(pending.busy.rect).toEqual(live.finish)
    expect(pending.cancel.rect).toEqual(live.cancel)
    expect(pending.undo).toBeUndefined()
    if (cancel) tap(live.cancel)
    const result = await idle()
    if (cancel) {
      expect(result.text).toBe('')
      expect(result.undo).toBeUndefined()
      await wait(2000)
      const late = inspect()
      expect(late.text).toBe('')
      expect(late.undo).toBeUndefined()
      return
    }
    if (!result.undo || !result.text) throw Error('No confirmed insert and Undo')
    expect(result.caret).toBe(result.text.length)
    expect(result.end).toBe(result.caret)
    tap(result.undo.rect)
    const restored = inspect()
    expect(restored.text).toBe('')
    expect(restored.caret).toBe(0)
    expect(restored.undo).toBeUndefined()
  })
}

test('a refused editor write cannot advertise Undo', async () => {
  const live = await begin(true)
  mic(process.env.H4X_SPEECH!)
  tap(live.finish)
  const result = await idle()
  expect(result.mode).toBe('refused')
  expect(result.text).toBe('')
  expect(result.undo).toBeUndefined()
})
