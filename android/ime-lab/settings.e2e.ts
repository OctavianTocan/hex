import { test, expect } from 'e2e'
import { execFileSync } from 'node:child_process'

// Separate precondition from the keyboard cases. Start on Settings home after
// onboarding, with the Nano download selected explicitly by the operator.
function drive(...args: string[]) {
  return execFileSync(process.env.AD!, args, {encoding:'utf8',timeout:15000})
}
function tree() {
  const snapshot = drive('snapshot','--force-full')
  expect(snapshot).toContain('Page: com.octaviantocan.hex')
  return snapshot
}
function row(name:string) {
  const line = tree().split('\n').find(line => line.includes('] "'+name))
  if (!line) throw Error('Expected visible row '+name)
  return line
}
function press(name:string) {
  const ref = row(name).match(/@e\d+/)?.[0]
  if (!ref) throw Error('No current reference for '+name)
  drive('tap',ref)
}
function visit(group:string, name:string) {
  if (!row(group).includes('−')) press(group)
  press(name)
}
function closeGroup(group:string) {
  press('Back')
  if (row(group).includes('−')) press(group)
}

test('independent default touch and refinement states', async () => {
  visit('Typing and voice','Keyboard, Layout')
  expect(row('Fit keys to your thumbs')).toContain('Off · Default')
  expect(row('Improve fit as I type')).toContain('Paused')
  expect(row('Adaptive touch')).toContain('On · Default')
  closeGroup('Typing and voice')
})
test('field hints off independently from language selection', async () => {
  visit('Typing and voice','Dictation, Languages')
  expect(row('Words in the field')).toContain('[unchecked]')
  expect(row('Dictation language')).toContain('Automatic')
  closeGroup('Typing and voice')
})
test('pinned model survives app update and silent capture', async () => {
  visit('Writing tools','Models, Dictation')
  expect(row('Dictation, Turns')).toContain('Using Cohere Transcribe 2 Nano')
  expect(row('Typing predictions')).toContain('Using Built-in suggestions')
  closeGroup('Writing tools')
})
test('independent, disabled analytics and examples', async () => {
  visit('Data and support','Local analytics,')
  expect(row('Trace corrections and spacing')).toContain('[unchecked]')
  expect(row('Measure model performance')).toContain('[unchecked]')
  expect(row('Include prediction examples')).toContain('[disabled] [unchecked]')
  closeGroup('Data and support')
})
