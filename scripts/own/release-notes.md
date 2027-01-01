after: 29979876
- Better: Optional Apple-inspired icons consistently apply to switched toolbars, clipboard tools, menus, capture controls and secondary keyboard actions; native icon defaults remain available.
- Better: Anywhere opens a compact, edge-aware four-action menu around its actual bubble, with a smooth reveal and dismissal. The unrequested Scratchpad shortcut is gone; dictation without an editor retains its private fallback.
- Better: Move the floating microphone or Anywhere bubble more easily, without triggering a tap. Floating dictation matches the normal control order and visual semantics while keeping its thin transcript rail.
- Faster: Reversible delete and spacebar cursor gestures reuse bounded boundary buffers and avoid repeated scans. Undo and replacement retries preserve candidate order with less temporary allocation.
