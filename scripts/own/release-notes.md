after: 29979820
- Better: Learned dictation fix records serialize and load with fewer temporary allocations while preserving exact stored format and malformed-record handling.
- Better: Custom word replacements validate the first valid normalized occurrence in one pass, so loading a large list takes less work. Existing caps and editing diagnostics remain unchanged.
- Better: Custom symbol-aware dictation replacements reuse matching windows, preserving punctuation, dotted entries, casing and the same exact output.
