import { test, expect } from 'e2e'
import { execFileSync } from 'node:child_process'

// Use real h4x Space to finish each neutral prompt. Never fill through a test IME.
function drive(...args: string[]) {
  return execFileSync(process.env.AD!, args, {encoding:'utf8',timeout:15000,stdio:['ignore','pipe','pipe']})
}
function inspect() {
  const {nodes} = JSON.parse(drive('snapshot','--force-full','--json')).data
  const labels = nodes.map((node:{label:string,contentDescription:string}) => node.label || node.contentDescription || '')
  return {
    selection: labels.find((label:string) => label.startsWith('selection ')),
    strip: labels.filter((label:string) => label.startsWith('Suggest ')).map((label:string) => label.slice(8))
  }
}
for (const [x,prompt,target] of [
  [150,'Thank you so','much'], [405,'Can you help','me'], [670,'Let me','know']
] as const) {
  test('next word after '+prompt, async () => {
    const status = drive('keyboard','status')
    expect(status).toContain('Focused package: local.h4x.editor')
    expect(status).toContain('Input method: com.octaviantocan.hex')
    drive('tap',String(x),'863')
    drive('tap','540','2160')
    const first = inspect()
    const later = inspect()
    const end = prompt.length + 1
    expect(first.selection).toBe('selection '+end+' '+end+' normal ['+prompt.replaceAll(' ','·')+'·]')
    console.log({prompt,first:first.strip,later:later.strip})
    expect(later.strip).toEqual(first.strip)
    expect(later.strip).toHaveLength(3)
    expect(later.strip[1]).toBe(target)
    drive('tap','540','1515')
    const after = end + target.length + 1
    expect(inspect().selection).toBe('selection '+after+' '+after+' normal ['+prompt.replaceAll(' ','·')+'·'+target+'·]')
  })
}
