; Shared token sequence is supplied by the same compiled TOKEN matcher and
; normalized(word) in both implementations. Replay checks actual JVM outputs;
; these obligations concern direct set collection, independent of order.
(set-logic QF_AUFLIA)
(declare-sort Word 0)
(declare-const old (Array Word Bool))
(declare-const direct (Array Word Bool))
(declare-const w Word)
(declare-const next Word)
(declare-const empty Word)
(declare-const topic (Array Word Bool))
(push)
; Inductive membership equality survives inserting the next normalized word.
(assert (= old direct))
(assert (distinct (store old next true) (store direct next true)))
(check-sat)
(pop)
(push)
; Duplicates are ignored, as in the former split.toSet result.
(assert (distinct (store (store direct w true) w true) (store direct w true)))
(check-sat)
(pop)
; Empty token sequence previously produced the single empty split member.
(define-fun priorEmpty () (Array Word Bool) (store ((as const (Array Word Bool)) false) empty true))
(define-fun directEmpty () (Array Word Bool) (store ((as const (Array Word Bool)) false) empty true))
(push)
(assert (distinct priorEmpty directEmpty))
(check-sat)
(pop)
(push)
; With identical membership and same pack topic, each word contribution to
; intersection count is identical. Sum over the set is order-independent.
(assert (= old direct))
(assert (distinct (ite (and (select old w) (select topic w)) 1 0)
  (ite (and (select direct w) (select topic w)) 1 0)))
(check-sat)
(pop)
(push)
; Negative control: omitting the previous empty-key behavior is observable
; for a pack topic containing it, even if ordinary packaged topics do not.
(assert (select topic empty))
(assert (not (select ((as const (Array Word Bool)) false) empty)))
(assert (select priorEmpty empty))
(check-sat)
(pop)
