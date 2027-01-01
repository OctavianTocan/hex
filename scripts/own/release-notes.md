after: 29979867
- Better: Held delete finds only the nearest word without scanning and allocating every earlier word in the editor window; reversible slide behavior stays the same.
- Better: Editor anchor matching and punctuation/quote decisions avoid intermediate text copies, preserving actual spacing behavior.
- Better: Replacement suggestions retain the same bounded context and insertion decisions with less temporary allocation.
