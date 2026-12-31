# Optional update offer · 2026-12-31

The full-screen ordinary update offer previously trapped Settings while Ready: Back moved the task to the background, and a temporary `remember(release)` choice was reset by another server response. Deferral now belongs to the exact compatible newer APK identity (version code and advertised SHA); it applies to the automatic offer, its keyboard notice and quiet installation. Explicit Check for updates can reopen it. The automatic preference itself is unchanged.

## Exact checked source and lab package

- Source `3fbf5ab61db4916a9780047e9be4051838cbea8c`; compiled own production classes. Disposable physical QA package 29979226, unsigned 344810937 bytes SHA-256 `4a2834e2beb7cfcb3b1a0f4984349f6b678eeaebfea53a1e722170aad3b8260e`. Only the isolated lab packaging was marked debuggable to seed synthetic preferences with Android run-as; the source remained unchanged and clean afterward. Private test endpoint `https://localhost:7443/` was unavailable; no external update was downloaded or installed and no installer permission was granted.
- Compiled `UpdateCheck`: 1,572,864 actual choice transitions; 4 UNSAT guard-counterexample queries and 3 SAT witnesses. Source bindings check visible dismiss, persistent identity, explicit manual reopen, same-release quiet-install suppression, original minimum SDK, newer-version, SHA/length, Android package-name/install and recording guards. Existing Selection (524,288+247,808), Settings (39,374 values; 2,984 invalid files; 296 presets; 3,520 interrupted writes; 296,519 valid files), Slide (23,617,968 positions, 678,632 texts, 50,480 + 43,902 gesture sequences) and 48 native JNI checks passed. Not a whole-app proof or actual Android install test.

## Actual dedicated S20/API33

Previous completed-onboarding Settings state was simulated solely in the disposable package, without changing device keyboard selection. Synthetic releases below advertised deliberately non-real APK hashes and bytes.

| Scenario | Actual UI / persisted preference |
|---|---|
| Cached compatible A, code 29979227, SHA `a…a`; offline | Full-screen offer has visible Update and Skip for now; Skip opens the actual Settings home; persisted `29979227:a…a`, automatic=true |
| Force-stop and cold-launch same A | Settings home visible, no repeat offer |
| App and support → Updates → Check for updates while offline | Actual Settings page reports No connection, automatic On; Check reopens the cached A offer |
| Explicit Update, return from Android installer-permission page without granting | App shows the actual permission-needed state, Skip for now remains available and returns to Updates. No installation or permission grant; stored A and automatic=true retained |
| Compatible B: same code/name, different SHA `b…b` while A skipped | New offer appears; physical Back returns to Settings and persists exact B |
| Compatible C: code 29979228, same name/hash as B | New offer appears; physical Skip returns to Settings, exact C persists; force-stop and relaunch C does not reopen |
| Older code 29979225 and separately newer but minimum SDK34 (device API33) | No update prompt; Settings accessible |

Captured actual synthetic screenshots show the primary Update and separate visible Skip for now. Exact original default/enabled IMEs and display size/density never changed; isolated QA package removed, fixture absent. No personal device used.
