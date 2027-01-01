after: 29979810
- Better: Dictation learning aligns edited words in a smaller score table and reuses exact normalized fix keys. Existing edit pairs, disabled fixes and contradiction decisions stay the same.
- Better: Learned whole-word replacement avoids repeatedly normalizing the same transcript windows or copying text when nothing matches. Existing punctuation, word boundaries and casing are preserved.
- Better: Normalized phrase keys join the existing exact word scanner directly, with fewer temporary allocations.
