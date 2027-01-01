after: 29979800
- Better: Local dictation processing checks ordered-step eligibility without allocating transcript word lists, preserving exact minimum requirements.
- Better: Read-aloud sentence and breath segmentation avoids copying unread text; the same voice text boundaries are preserved.
- Better: Dictation learning counts words without temporary lists and reuses edit-distance rows. Existing privacy guards and decision behavior are unchanged.
