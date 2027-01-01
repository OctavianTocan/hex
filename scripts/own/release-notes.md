after: 29979706
- Better: The built-in dictionary keeps the same ordered word completions but stops checking candidates that cannot reach the first three slots. This speeds up short-prefix scans without changing blocked words, swear preferences, contextual restrictions or user exclusions.
- Better: Next-key prediction reads each adjacent lexicon offset only once and keeps the same exact letter-frequency scores. This reduces repeated work without changing which keys receive a cue or retaining more typing data.
