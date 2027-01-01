after: 29979771
- Better: Learned-word eligibility reuses the normalized spelling, retaining the same language, blocked-word and known-word decisions. Cancelled or resolved autocorrection undo no longer retains an unused editor anchor.
- Better: Sentence boundary detection, previous-word reading and undo-anchor comparison inspect just the needed text suffix instead of copying editor windows. Existing punctuation, Unicode and context behavior is preserved.
- Better: Contextual corrections reuse the same surrounding word IDs for each candidate, avoiding repetitive lookups while retaining candidate costs and ranking.
