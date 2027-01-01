# Optional contextual prediction assets — source stage, all bundled files retained

The owner wants a lightweight default APK and selected-only language assets, without degrading existing languages. Current Android prediction source lazily reads seven files per actual language. This narrowly stages the three non-default contextual prediction groups, not full typing dictionaries/swipe/default recognition or EN/ES.

| Group | Seven-file exact raw total |
| --- | ---: |
| German | 24,580,441 B |
| French | 30,873,571 B |
| Portuguese | 15,240,888 B |
| Total | 70,694,900 B |

Actual previously signed APK central-directory compressed total for these groups was 69,773,466 B. Source index `assets/nets/optional-packs.tsv` 1,861B SHA-256 `203e5fac87caa1c63754449e51ceaff299f7ce32874440a42ed2e84a3d78220b`, all 21 actual files exact size/full SHA verified, individual file below 25MiB. This is potential size savings, not a smaller built APK.

Actual Sentence uses the exact current bundled AssetManager read and file-descriptor offset mmap path while the group is bundled, same existing model/weights, one lazy source per actual language model. If future slim package omits that optional group, use only a complete seven-file private hash-verified group, with file-specific mmap at offset zero instead of copying tables into heap. Incomplete/missing group falls through to existing basic prediction; no mixed generations, no hidden network, no automatic group download, no EN/ES changes. Explicit preparation reads only the currently effective primary and secondary typing language from existing preferences, locally copies exact selected optional files into private content-addressed paths using bounded streaming+atomic move, checks selected language before install and rechecks the full selected identity/readiness. Existing update route does not call it yet. All optional bundle files still intact.

## Redistribution audit and gate

Actual source trainer `scripts/own/phrases.py` states public text only; builds filtered/normalized phrase tables from Tatoeba and reviewed OpenAssistant public messages, excludes deleted/synthetic and labeled PII/inappropriate rows; actual model trainer files use those prepared language train/dev partitions. Existing app attribution `licenses/credits.txt` cites phrase sources, exact contributor document and FUTO-derived nets. Official primary sources:
- [FUTO Model Weights License 1.0](https://huggingface.co/futo-org/futo-swipe/blob/main/LICENSE.md): distribution/modified weights permitted subject to visible Powered by FUTO Swipe acknowledgement, complete license and prominent derivative/modified notice. Existing visible `TypingPages.kt` entry already does the acknowledgement. Exact locally shipped license 5,826B SHA `ef6b4f6437efa0a2929de351b10c16a8c870b32e1c23054ac76af61531f5db21`.
- [Tatoeba terms](https://tatoeba.org/en/terms_of_use) and [corpus guidance](https://en.wiki.tatoeba.org/articles/show/using-the-tatoeba-corpus): default textual corpus CC BY 2.0 France, attribution to contributors and modifications needed. Existing exact phrase-sources contributor/source/change attribution 106,571B SHA `4671df9abe226e7f75791938f56ff617e0556ee0b756923a199d3873bfbc1b1b`.
- [OpenAssistant OASST2 primary card](https://huggingface.co/datasets/OpenAssistant/oasst2/tree/main): Apache 2.0. Locally shipped full Apache license 11,358B SHA `cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30`.

Conservative distribution: each future immutable group manifest must identify sources/modified derivative notice and exact full FUTO/Apache/CC terms/attribution alongside the files, make the notices visible in the actual app group picker/licences, preserve existing app acknowledgements and verified source output lineage. No new corpus, private records, user learning data or training transfer. No new hosting/destination/access/charges approved in this source stage. Root must review that specific public asset destination and license bundle before any external publication. Existing picker/selected-language setup and local inference must be validated on actual Android before an optional group is removed; future explicit download arrival must invalidate its actual previously absent Sentence lifetime safely before use. Current bundled loader remains the default. Neither this source stage nor Tonette verified hosting changes the existing signed APK.

Source verification: all 21 exact actual file SHA/size, three exact license/attribution file pins, 18 actual source bindings, 256 finite complete/partial group cases. These are source obligations, not Android execution/quality/speed or a release. Actual mmap/language switch/offline first-install/old→slim upgrade, ordinary model/runtime and signed APK gates pending.
