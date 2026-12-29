import { test } from 'e2e'
import { expect } from 'e2e'
import { execFileSync } from 'node:child_process'

// Use the bound session. The default agent-device test IME would replace the subject.
function drive(...args: string[]) {
  return execFileSync(process.env.AD!, args, {stdio:['ignore','pipe','pipe'],encoding:'utf8',timeout:15000})
}
function tap(x:number,y:number) { drive('tap',String(x),String(y)) }
function inspect() {
  const tree = drive('snapshot','--force-full')
  const field = tree.match(/selection [0-9]+ [0-9]+ [a-z]+ \[(.*?)\]/)?.[1]?.replaceAll('·',' ')
  if (field === undefined) throw Error('Missing editor state')
  const range = tree.match(/selection (\d+) (\d+)/)
  if (!range || range[1] !== range[2]) throw Error('Missing collapsed caret')
  return field.slice(0,+range[1])+'|'+field.slice(+range[1])
}
function seed(x:number,y:number) {
  tap(x,y)
  const status = drive('keyboard','status')
  expect(status).toContain('Input method: com.octaviantocan.hex')
  expect(status).toContain('Keyboard visible: yes')
  expect(status).toContain('Focused package: local.h4x.editor')
}
for (const [label,x,before,after] of [
  ['comma before English suffix',405,'hello| next','hello, x| next'],
  ['comma before Spanish suffix',670,'hola| mañana','hola, x| mañana'],
  ['comma at end',150,'hello|','hello, x|'],
] as const) {
  test(label, async () => {
    seed(x,360)
    expect(inspect()).toBe(before)
    tap(216,2170)
    const comma = inspect()
    tap(325,2010)
    const letter = inspect()
    tap(996,2005)
    const erase = inspect()
    console.log({before,comma,letter,erase})
    expect(letter).toBe(after)
    expect(erase).toBe(after.replace('x|','|'))
  })
}

test('middle candidate replaces only the intended span and crosses one space', async () => {
  seed(406,610)
  expect(inspect()).toBe('We can me|t tomorrow.')
  tap(513,1520)
  expect(inspect()).toBe('We can meet |tomorrow.')
})

for (const [label,x,y,base,expected] of [
  ['prose colon',150,360,'hello|','hello: x|'],
  ['numeric colon',670,610,'12|','12:x|'],
] as const) {
  test(label, async () => {
    seed(x,y)
    expect(inspect()).toBe(base)
    tap(75,2162)
    tap(540,2010)
    tap(75,2162)
    tap(325,2010)
    expect(inspect()).toBe(expected)
  })
}
for (const [label,x,before,after] of [
  ['period before English suffix',405,'hello| next','hello. x| next'],
  ['period before Spanish suffix',670,'hola| mañana','hola. x| mañana'],
] as const) {
  test(label, async () => {
    seed(x,360)
    expect(inspect()).toBe(before)
    tap(862,2170)
    tap(325,2010)
    expect(inspect().toLowerCase()).toBe(after)
  })
}
for (const marks of ['?', '!', '?!', '!!', '...']) {
  test('retain one gap after ' + marks, async () => {
    seed(405,360)
    expect(inspect()).toBe('hello| next')
    if (marks !== '...') tap(75,2162)
    for (const mark of marks) {
      if (mark === '.') tap(862,2170)
      else tap(mark === '?' ? 862 : 750,2010)
    }
    if (marks !== '...') tap(75,2162)
    expect(inspect().replace(' |','|')).toBe('hello'+marks+'| next')
    tap(325,2010)
    expect(inspect().toLowerCase()).toBe('hello'+marks+' x| next')
  })
}

for (const [mode,x,y] of [['deny',405,490],['delay',670,490],['reject',150,610],['short',930,490]] as const) {
  test('middle edit with '+mode+' host', async () => {
    seed(x,y)
    expect(inspect()).toBe('We can me|t tomorrow.')
    tap(513,1520)
    const result = inspect()
    console.log({mode,result})
    if (mode === 'short' || mode === 'reject') expect(result).toBe('We can me|t tomorrow.')
    else expect(result).toBe('We can meet |tomorrow.')
  })
}

function typo() {
  seed(930,360)
  tap(486,1660)
  tap(270,1660)
  tap(645,1840)
  expect(inspect()).toBe('Teh|')
}
function twice() { drive('tap','536','2161','--count','2','--interval-ms','170') }

test('a pick and a consumed Space cannot arm a period', async () => {
  typo()
  tap(538,1515)
  expect(inspect()).toBe('The |')
  twice()
  expect(inspect()).toBe('The  |')
})
test('two manual spaces still give a period', async () => {
  seed(150,360)
  expect(inspect()).toBe('hello|')
  twice()
  expect(inspect()).toBe('hello. |')
})
test('punctuation accepts the correction and provides one gap', async () => {
  typo()
  tap(216,2170)
  expect(inspect()).toBe('The, |')
  tap(325,2010)
  expect(inspect()).toBe('The, x|')
})
test('autocorrection followed by a prose colon', async () => {
  typo()
  tap(536,2161)
  expect(inspect()).toBe('The |')
  tap(75,2162)
  tap(540,2010)
  tap(75,2162)
  tap(325,2010)
  expect(inspect()).toBe('The: x|')
})

test('revisit a completed word and cross exactly one existing space', async () => {
  seed(150,490)
  expect(inspect()).toBe('We can mee tomorrow.|')
  tap(512,734)
  expect(inspect()).toBe('We can me|e tomorrow.')
  tap(536,1520)
  expect(inspect()).toBe('We can measure |tomorrow.')
})
test('swiped word and alternate accept a comma without swallowing the next gap', async () => {
  seed(930,360)
  expect(inspect()).toBe('|')
  drive('swipe','479','1669','908','1669')
  expect(inspect()).toBe('To|')
  tap(538,1515)
  expect(inspect()).toBe('Too|')
  tap(216,2170)
  tap(325,2010)
  expect(inspect()).toBe('Too, x|')
})

test('Backspace immediately after a comma preserves the existing separator', async () => {
  seed(670,360)
  expect(inspect()).toBe('hola| mañana')
  tap(216,2170)
  tap(996,2005)
  expect(inspect()).toBe('hola| mañana')
})
