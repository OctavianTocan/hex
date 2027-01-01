package ly.anoma.hex.keyboard

// Only the reason enum is needed for compiling the unused diagnostic route.
// Actual TypingStats, consent fields, bounded tally and key path are compiled.
internal object CorrectionTrace {
    enum class Reason {
        PICK_ADVANCE,PICK_INSERT,PICK_HOLD,PICK_UNVERIFIED,PICK_OPPORTUNITY,PICK_ACCEPTED,
        ACCEPTED_SPACE_CONSUMED,MANUAL_PERIOD,MARK_HOLD,MARK_PAD,MARK_UNCHANGED,DECODER_OPPORTUNITY,DECODER_CANDIDATE,PACK_PICK,
        CORRECTION_ON_SPACE,CORRECTION_ON_MARK,CORRECTION_UNDONE,TYPED_KEPT,FIXED_BY_HAND,SENTENCE_CORRECTED,SENTENCE_UNDONE,SWIPE_TAKEN_BACK
    }
}
