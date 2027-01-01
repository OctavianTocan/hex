; Incremental StringBuilder joins the same given normalized token sequence.
; Abstract inductive prefix extraction obligation. Production text and
; punctuation joining are verified by actual Kotlin replay, not this model.
(set-logic QF_SLIA)
(declare-const previous String)
(declare-const next String)
(declare-const more String)
(define-fun extended () String (str.++ previous " " next))
(define-fun longest () String (str.++ extended " " more))
(push)
(assert (distinct previous (str.substr extended 0 (str.len previous))))
(check-sat)
(pop)
(push)
(assert (distinct extended (str.substr longest 0 (str.len extended))))
(check-sat)
(pop)
(push)
; Wrong recorded delimiter length introduces a trailing space.
(assert (distinct previous (str.substr extended 0 (+ 1 (str.len previous)))))
(check-sat)
(pop)
