after: 29979830
- Better: Vocabulary validation and NFC cleaning avoid temporary stream and string copies while preserving exact Unicode and whitespace rules.
- Better: Words-file imports use local indexes in file order instead of repeatedly scanning the saved lists. Existing choices, clashes, skip reasons, summaries and caps stay the same.
- Better: Import Undo decodes its exact stored rows with fewer temporary allocations and still rejects malformed snapshots in full.
