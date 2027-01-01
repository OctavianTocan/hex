; Relative unread substring offsets versus original-text window in TTS breath splitting.
; Abstract trim bounds preserve the same substring and remaining window; concrete
; actual old/new output strings/ranges checked on synthetic Unicode and long text.
(set-logic QF_LIA)
(declare-const start Int)
(declare-const end Int)
(declare-const stop Int)
(declare-const fromTrim Int)
(declare-const toTrim Int)
(declare-const leftRemain Int)
(declare-const rightRemain Int)
(assert (and (>= start 0) (> (- end start) 80) (>= stop 0) (<= stop 80)))
(define-fun cut () Int (+ start stop 1))
(assert (and (>= fromTrim 0) (>= toTrim fromTrim) (<= toTrim (+ stop 1))))
(assert (and (>= leftRemain 0) (>= rightRemain leftRemain) (<= rightRemain (- end cut))))
; Relative stop and absolute boundary both progress and stay inside prior window.
(push)
(assert (or (<= cut start) (> cut end)))
(check-sat)
(pop)
; The piece's relative trim translates to the same contiguous original-text interval.
(push)
(assert (or (< (+ start fromTrim) start) (> (+ start toTrim) cut) (> (+ start fromTrim) (+ start toTrim))))
(check-sat)
(pop)
; The unread remainder retains exactly its post-trim length and stays within prior bounds.
(push)
(assert (or (< (+ cut leftRemain) cut) (> (+ cut rightRemain) end)
 (distinct (- (+ cut rightRemain) (+ cut leftRemain)) (- rightRemain leftRemain))))
(check-sat)
(pop)
; A character scanned inside a sentence range is the same code unit as in a substring.
(declare-const i Int)
(assert (and (>= i 0) (< i (- end start))))
(push)
(assert (or (< (+ start i) start) (>= (+ start i) end) (distinct (- (+ start i) start) i)))
(check-sat)
(pop)
; Negative: stopping before the selected character drops one code unit relative to old cut.
(push)
(assert (distinct (+ start stop) cut))
(check-sat)
(pop)
