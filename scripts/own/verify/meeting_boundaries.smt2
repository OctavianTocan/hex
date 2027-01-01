; Bounded decision obligations corresponding to MeetingRules.Control + MeetingBoundary and persistence/UI bindings.
(set-logic QF_LIA)
(declare-const manual Bool)
(declare-const dictates Bool)
(declare-const unknown Bool)
(declare-const stopped Bool)
(declare-const ticket Int)
(declare-const epoch Int)
(declare-const seenManual Bool)
(declare-const seenDictation Bool)
(declare-const newManual Bool)
(declare-const newDictation Bool)
(define-fun open () Bool (and (not manual) (not dictates) (not unknown) (not stopped)))
(define-fun accepted () Bool (and open (= ticket epoch)))
(define-fun afterManualResume () Bool (and (not dictates) (not unknown) (not stopped)))
(define-fun afterDictationEnd () Bool (and (not manual) (not unknown) (not stopped)))
(define-fun pendingManual () Bool (or seenManual newManual))
(define-fun pendingDictation () Bool (or seenDictation newDictation))
; A hold, unknown or stop forbids acceptance, even for an apparently current ticket.
(push)(assert (or manual dictates unknown stopped))(assert accepted)(check-sat)(pop)
; A stale block cannot be committed after resume.
(push)(assert (not (= ticket epoch)))(assert accepted)(check-sat)(pop)
; Manual resume cannot override dictation or unknown, and dictation ends cannot override manual/unknown.
(push)(assert (or dictates unknown stopped))(assert afterManualResume)(check-sat)(pop)
(push)(assert (or manual unknown stopped))(assert afterDictationEnd)(check-sat)(pop)
; A prior observed reason cannot vanish from the same boundary before the accepted block.
(push)(assert seenManual)(assert (not pendingManual))(check-sat)(pop)
(push)(assert seenDictation)(assert (not pendingDictation))(check-sat)(pop)
; Positive witnesses: two independent reasons retained; an eligible current read is accepted; removing one hold can reopen only when the other is gone.
(push)(assert seenManual)(assert newDictation)(assert pendingManual)(assert pendingDictation)(check-sat)(pop)
(push)(assert open)(assert (= ticket epoch))(assert accepted)(check-sat)(pop)
(push)(assert manual)(assert (not dictates))(assert (not unknown))(assert (not stopped))(assert afterManualResume)(check-sat)(pop)
