after: 29979124
- Fixed: The Select button in the text editing toolbar now extends the actual editor selection with the arrows instead of relying only on Shift key events. You can reverse direction through the anchor and keep selecting, including after routine keyboard status updates.
- Better: Selection moves by whole characters, with hard-line column movement, existing ranges, start/end and appropriate native fallback. Password fields do not read text for selection mode.
