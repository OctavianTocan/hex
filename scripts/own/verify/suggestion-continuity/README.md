# Suggestion continuity and compatibility audit

Owner reference: [WMKeyboard suggestion and prediction wiki](https://github.com/wasi-master/wmkeyboard/wiki/Suggestions-&-prediction), read in full for this scope on 2027-01-02. Upstream HEAD 27134bd877074e843522bd6e678c75bf05fda596 has MIT licensing. Implementation below is independent and uses H4X's own engine, not copied upstream code, dictionaries or learned data. Baseline is H4X's live 29981521 (own 70f856f3).

| Relevant behavior | Existing H4X path / disposition |
|---|---|
| Typed, corrected and predicted words; center best; distinct word and correction semantics | Suggestion.place, JointStrip, TypingWord, KeyboardEngine; already exists |
| Stable slots within a word; compact widths; text fitting and motion | SteadyStrip, SuggestionLayout, StripView, WordMotion; already exists, fixed three-slot configuration |
| Carry a displayed next word into its matching typed prefix | Missing from existing SteadyStrip (forget on next strip). This slice adds transient same-editor, same-caret, observed paint continuity and a valid-prefix reserve, never changing Space's intended fix |
| Dictionary/ranked completions, bilingual arbitration, personal vocabulary, domain packs, spelling alternatives | TypingModel, SpatialDecoder, TypingWord, JointStrip, Habits, VocabularyPacks/SpellingChoices; existing |
| Previous-context predictions; sentence openers; optional local sentence models; late results | TypingWord.predictions, Sentence, local ContextModel, Habits; existing; richer adaptive starters and model choices would be distinct slices |
| Correction after subsequent writing, joins/splits, earlier word/caret editing, undo and exclusion | TypingWord.Finished/replacement, KeyboardEngine/MiddleChoices, WordCard; mostly present. Audit exact earlier-occurrence/retype reach and multiple following words for further gap |
| Optional larger/expanded candidate list and adjustable strip density/placement | Existing three slots, suggestion width borrowing and text rendering; actual full candidate chooser or extra slots are a distinct missing path. Preserve existing layout, controls and preview; audit gesture conflicts first |
| Suggestion blacklisting and dictionary inclusion/learning | WordCard/TypingWord blocked and personal/habits path; existing. No importing another app's data or external providers |
| Gappy history, application-specific history, contacts/number memory | Existing contiguous language/habit context. Do not copy upstream personal-history behavior or introduce new data collection/access under UI scope |
| Per-language punctuation/spacing/capitalization, prediction choices | Existing Typed/Spoken/TypingPreferences, anchors and editor behavior; audit specific gaps before adding new controls or changing defaults |
| Other optional trained language models | Existing dictionary and local models, no new training or model acquisition in this slice. A real licensed and measured artifact is required for new ranked languages |

The host replay invokes the actual compiled engine and shipped public EN/ES models with fixed contexts, center contact geometry, actual editor operation and explicit synthetic paint witness. Compare identical fixture source and inputs against baseline and candidate; report both painted and unpainted results, boundary edits and eligibility controls. The baseline interface predates the paint-witness method, so the baseline host adapter uses the same witness method without the override modifier. This is not a physical touch/Android rendering or device performance proof. No private editor history, analytics export, contact/IME data or device action.
