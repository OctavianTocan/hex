after: 29979716
- Better: Dictation vocabulary correction searches only phrase starts that have an applicable pack rule or an explicitly protected phrase, while keeping existing language, topic, possessive, URL and user-owned-word behavior.
- Better: Dictation phrase matching reuses the same normalized keys and scans each joining gap once rather than rebuilding the same candidates repeatedly. The previous corrected text stays identical, with less temporary allocation.
- Better: Local correction analytics labels single missing, extra, wrong or swapped letters without constructing a new trial spelling for every position. The reported categories are unchanged and this does not change automatic corrections or privacy settings.
