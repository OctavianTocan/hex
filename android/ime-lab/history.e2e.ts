import { test, expect } from 'e2e'
import { execFileSync } from 'node:child_process'

// Each phase starts at a visible checkpoint in the bound lab. The operator owns
// consent, process restart, elapsed time, the document picker and deletion.
function drive(...args: string[]) {
  return execFileSync(process.env.AD!, args, {encoding:'utf8',timeout:15000})
}
function editor() {
  const status = drive('keyboard','status')
  expect(status).toContain('Focused package: local.h4x.editor')
  expect(status).toContain('Input method: com.octaviantocan.hex')
  expect(status).toContain('Keyboard visible: yes')
}
function settings() {
  const tree = drive('snapshot','--force-full')
  expect(tree).toContain('Page: com.octaviantocan.hex')
  return tree
}
function press(name: string) {
  const ref = settings().split('\n').find(line => line.includes('] "' + name))?.match(/@e\d+/)?.[0]
  if (!ref) throw Error('Missing visible control ' + name)
  drive('tap',ref)
}
const phase = process.env.H4X_HISTORY
if (phase === 'ordinary' || phase === 'restricted') {
  // Repeat ordinary in batches to keep individual runner timeouts bounded.
  for (let i=0; i<10; i++) test(phase + ' punctuation ' + i, async () => {
    editor()
    drive('tap',phase === 'ordinary' ? '150' : '925','863')
    drive('tap','216','2170')
    expect(drive('snapshot','--force-full')).toContain('[Thank·you·so,')
  })
}
if (phase === 'review' || phase === 'restart' || phase === 'deleted') {
  test('spacing history ' + phase, async () => {
    const tree = settings()
    const toggle = tree.split('\n').find(line => line.includes('Trace corrections and spacing'))
    expect(toggle).toContain('[unchecked]')
    const count = Number(tree.match(/(\d+) events\b/)?.[1])
    if (phase === 'deleted') {
      expect(count).toBe(0)
      expect(tree).not.toContain('Review decisions')
      return
    }
    expect(count).toBeGreaterThan(128)
    if (phase === 'restart') expect(count).toBe(Number(process.env.H4X_EXPECTED_COUNT))
    press('Review decisions')
    expect(settings()).toContain('Save all ' + count + ' events')
    press('Show older events')
    const preview = settings()
    expect(preview).toContain('MARK_')
    expect(preview).not.toContain('Thank you so')
    expect(preview).not.toContain('local.h4x.editor')
    expect(preview).not.toContain('"id":')
  })
}
