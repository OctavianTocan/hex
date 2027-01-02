after: 29980937
- Better: dictionary refresh avoids filtering public names through the same language model twice, preserving your private dictionary and spell-check results.
- New: dictionary loading in local analytics and Stats now separates worker wait, personal/import/name setup, vocabulary index retrieval and final bookkeeping. Reports actual pack index reuse by language without recording any dictionary entries.
