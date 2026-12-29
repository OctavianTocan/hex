import { execFileSync } from 'node:child_process'
import type { E2EConfig } from 'e2e'

const device = process.env.ANDROID_SERIAL ?? ''
if (!/^emulator-\d+$/.test(device) ||
    execFileSync('adb', ['-s', device, 'emu', 'avd', 'name'], {encoding:'utf8'}).split('\n')[0].trim() !== 'h4xLab29975082') {
  throw Error('Requires the isolated h4xLab29975082 emulator')
}
export default {
  tests: 'keyboard.e2e.ts',
  workers: 1,
  targets: [{name:'h4x',platform:'custom'}],
} satisfies E2EConfig
