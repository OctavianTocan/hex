from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/own/java/ly/anoma/hex/updates'
choice=(src/'UpdateChoice.kt').read_text();server=(src/'Server.kt').read_text();updates=(src/'Updates.kt').read_text();page=(src/'UpdatePage.kt').read_text()
assert 'val key: String get() = "$code:$hash"' in server
assert 'choice.value = UpdateChoice(skipped = kept(c).getString("skipped", null))' in updates
assert 'choice.value = choice.value.skip(release.key)' in updates and 'putString("skipped", release.key)' in updates
assert 'if (offer.value?.key != release.key) return' in updates
assert 'choice.show(release.key)' in page and 'Updates.skip(activity, release)' in page
assert 'Action(leave, back)' in page and 'own_update_later' in page and 'moveTaskToBack' not in page
assert 'if (manual) choice.value = choice.value.reopen()' in updates and 'Updates.look(c, manual = true)' in page
assert '!choice.value.automatic(r.key)' in updates and 'put(c, permitted = { idle() && allowed(c) && notSkipped() })' in updates
assert 'it.code > installed(c) && it.minSdk <= Build.VERSION.SDK_INT' in updates
assert 'file.length() == release.size && hash() == release.hash' in server and 'if (!here(release)) { clear(); throw IOException("damaged") }' in server
assert 'setAppPackageName(c.packageName)' in updates and 'new.commit(' in updates
assert 'if (recording(c))' in updates and '&& !recording(c)' in updates
assert 'putBoolean("automatic"' not in updates[updates.index('fun skip('):updates.index('fun seen(')]
assert 'fun show(key: String) = skipped != key || requested' in choice and 'fun automatic(key: String) = skipped != key' in choice
print('Update source bindings: visible dismiss, exact APK identity, stored deferral, manual override, quiet-install gate, existing version/SDK/hash/package/recording guards.')
