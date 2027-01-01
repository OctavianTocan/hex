after: 29979839
- Better: Words-file exports write the same exact JSON with fewer temporary strings and one-pass entry validation, preserving metadata, skip reasons, order and learned entries.
- Better: Custom word replacement and import Undo preference encoding reuse the same escaped-field writer, keeping the exact persisted format.
- Better: Loading custom replacements validates rows directly, keeping the first valid normalized occurrence and existing caps, without allocating temporary split lists.
