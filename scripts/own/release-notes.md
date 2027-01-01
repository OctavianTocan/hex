after: 29979783
- Better: The suggestion strip keeps only its two or three distinct best entries, using the same stable score order and the actual Space correction independently. Less candidate sorting and allocation.
- Better: Suggestion-only spelling search reuses the same letter substitution costs and keeps its stable capped search beam using bounded integer ranks. Existing results, output restrictions, cancellation and search budget stay the same.
