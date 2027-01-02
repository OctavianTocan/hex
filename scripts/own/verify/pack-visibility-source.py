#!/usr/bin/env python3
"""Scoped source bindings for pack query, actual draw and privacy; no Android runtime or accuracy proof."""
from pathlib import Path
import re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3]; src=root/'android/app/src/main/java/ly/anoma/hex'; read=lambda n:(src/n).read_text()
p=read('speech/VocabularyPacks.kt');w=read('typing/TypingWord.kt');joint=read('typing/JointStrip.kt');e=read('keyboard/KeyboardEngine.kt');m=read('keyboard/PackStripMeasurement.kt');strip=read('keyboard/StripView.kt');pill=read('own/keyboard/PillMiddle.kt');trace=read('keyboard/CorrectionTrace.kt');stats=read('own/diagnostics/KeyboardStats.kt');daily=read('own/diagnostics/TypingStats.kt');page=read('own/settings/TypingStatsPage.kt');export=read('own/settings/AnalyticsShare.kt')
checks=[
 'if(evidence==null&&entries.isEmpty())return emptyList()' in p,
 'if(!lower.startsWith(p))break' in p and 'if(score==0&&p.length<6)' in p and 'if(++eligible>=96)' in p,
 'contextHits>0' in p and 'prefixLength>=8 -> 1.0' in p and 'personalCompletion -> 0.0' in p,
 'if(kind==Suggestion.Kind.Word)offer?.priority(personalCompletion)' in w and 'rank(slot,carried)-priority' in w,
 'val fix = if (autocorrect && !standIn) replacement()' in w and w.index('val fix = if (autocorrect')<w.index('val packIndex=decoder.packTerms'),
 'if (correction != null && correction !in top) top[top.lastIndex] = correction' in w,
 'firstFix == null && entry.slot.kind == Suggestion.Kind.Fix' in joint and 'result[if (same >= 0) same else result.lastIndex] = fixed' in joint,
 'fun indexEvidence()' in p and 'sourceGroups(term:String)' in p and 'safeTag.matches(id)' in p,
 'KeyboardStats.consent?.takeIf{measureField()}?:return null' in e,
 'if(!measureField()||item==null||lastShown.getOrNull(position-1)!=item)return null' in e,
 'packStrip?.discard();packStrip=null;selectingPack?.owner?.discard()' in e and 'retirePack("field hidden")' in e and 'retirePack("field changed")' in e,
 'now-packSettingsAt in 0L..1000L' in e and 'settingsSampleAgeMs' in m,
 'val changed=lastShown!=next' in e and '?.publish(changed){' in e and 'next.map{item->item?.let(::packAttribution)}' in e and 'if(!eligible()||current.isNotEmpty()&&!changed)return' in m and 'val offered=sources()' in m and 'if(!eligible()||current.isNotEmpty()&&!changed)return\n        publication++' in m and 'current=offered.take(3)' in m and 'groupsForSources(one)' in e and 'groupsForSources(two)' in e and 'groupsForSources(ids)' in w,
 'this@StripView.context' in strip and 'override fun dispatchDraw(canvas:Canvas)' in strip and 'super.dispatchDraw(canvas)' in strip and 'getGlobalVisibleRect(impressionBounds)' in strip and 'action.drawn()' in strip,
 'override fun onDraw(canvas:Canvas)' in pill and 'super.onDraw(canvas)' in pill and 'getGlobalVisibleRect(impressionBounds)' in pill and 'action.drawn()' in pill,
 'ime.engine.bindSuggestion(it, i + 1,shown[i])' in strip and 'ime.engine.bindSuggestion(it.text, i + 1,it)' in pill,
 'if(pendingImpression&&valid()&&canMeasure()){impression?.draw();nextImpression?.drawn(position)}' in e and '},packMark,measured,position,{measureField()})' in e,
 'if(!eligible()||slot.owner!==this||current.getOrNull(slot.position-1)!==slot)return false' in m,
 'if(!drawn&&owner.draw(this))drawn=true' in m and 'if(finished)return' in m and 'finished=true' in m,
 'selectingPack=packMark' in e and 'packMark.owner.pick(packMark,accepted)' in e and 'if(selectingPack?.owner!==old)old.finish(reason)' in e,
 'offerEpisode=linkedOffer' in e and 'offerEpisode=priorPackEpisode' in e and 'put("offerEpisode",it)' in trace,
 'session===currentConsent()' in m and 'if(session!==currentConsent()){discard();return}' in m,
 'details.toMap()' in m and 'counts.toMap()' in m and 'if (session == null || session !== consent) return' in stats,
 'val pack:Boolean,val packIds:List<String>,val groups:List<String>' in m and 'SAFE_ID.matches(id)' in m,
 not re.search(r'val (?:word|text|prefix|context|app|editor|keycode)\b',m,re.I),
 'vocab_drawnPackSlots' in page and 'vocab_acceptedPackSlots' in page and 'vocab_pack_drawn_slot' in page,
 'Legacy visibleOptions and visiblePackOptions count the proposed strip snapshot' in export and 'FIXED_BY_HAND is a successful near-spelling pick' in export,
 'VOCAB_STAGE.matchEntire(key)' in daily and 'wordKind(it.kind)' in daily,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
pack_ids=[line.split('\t')[1] for line in (root/'android/app/src/main/assets/packs/packs.tsv').read_text().splitlines() if line.startswith('P\t')]
assert len(pack_ids)==len(set(pack_ids)) and all(re.fullmatch('[a-z0-9_]{1,48}',x)for x in pack_ids)
locale=[{x.attrib['name'] for x in ET.parse(root/'android/app/src/main/res'/l/'typing_stats.xml').getroot() if x.attrib['name'].startswith('stats_vocab_')} for l in ('values','values-es')];assert locale[0]==locale[1] and len(locale[0])==11
print(f'{len(checks)} scoped source bindings; {len(pack_ids)} immutable built-in IDs, {len(locale[0])} EN/ES labels. Actual draw/quality/performance require compiled/runtime evidence.')
