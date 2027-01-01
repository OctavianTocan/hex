after: 29979736
- Better: Meeting and annotation recordings read long PCM segments in a bounded decode buffer, avoiding a second segment-sized allocation. The same samples, file positions and read failures are preserved.
- Better: Meeting and annotation cuts reuse overlapping quiet-window energy sums. Selected speech segments avoid an extra copy when the whole locally-owned buffer is needed, and short audio pads in one allocation. The same cut points and sample padding are preserved.
- Better: Quiet-input pitch detection reuses and clears centered samples, and ordinary microphone energy uses exact short-frame integer sums before the same threshold calculation. Existing voiced decisions and speech boundaries remain unchanged.
- Better: Dictation cuts also reuse their overlapping squared-energy sums, retaining the existing quietest window and earliest ties without repeated scans.
