after: 29979759
- Better: Touch scoring uses a small primitive list in stable cost order, keeping the same letter, accent and space decisions with less work.
- Better: Common Latin letters and accents use the model's directly indexed immutable character codes; all supported language alphabets keep the same mapping.
- Better: Swipe typing reuses its candidate shape frame and ranks the rough and quick shortlist without boxing large candidate lists, retaining the existing ranking order and tie behavior.
