after: 29979747
- Better: Next-key prediction walks only the relevant sorted context row and reuses the known probabilities of unchanged model scores. Context, cancellation, score and cue behavior stay the same.
- Better: Small suggestion lists keep just the requested best candidates while preserving ordering and first-seen ties, instead of sorting every candidate.
- Better: Vocabulary validation compares ASCII spellings directly in the mapped dictionary and stops at the first differing byte. Existing Unicode and exact word-cost behavior are preserved.
