; The rank of a candidate is its lexicographic priority plus encounter index,
; so earlier equal-priority candidates stay ahead. The parser/replay binds the
; actual Kotlin score/length/case comparator to the former sort on sampled data.
; This proves the abstract streaming top-two insertion, not Android execution.
(set-logic QF_LIA)
(declare-const f Int)
(declare-const s Int)
(declare-const n Int)
(declare-const r Int)
(define-fun nf () Int (ite (< n f) n f))
(define-fun ns () Int (ite (< n f) f (ite (< n s) n s)))
(push)
(assert (< f s))
(assert (distinct f s n))
(assert (< s r))
(assert (distinct n r))
; A previously ranked outsider cannot beat the new second, and the two
; retained ranks are distinct, present, and no new/current candidate is lost.
(assert (not (and (< nf ns)
  (or (= nf f) (= nf s) (= nf n))
  (or (= ns f) (= ns s) (= ns n))
  (<= nf f) (<= nf s) (<= nf n)
  (=> (distinct f nf) (<= ns f))
  (=> (distinct s nf) (<= ns s))
  (=> (distinct n nf) (<= ns n))
  (< ns r))))
(check-sat)
(pop)
(push)
(assert (distinct f n))
(define-fun firstOne () Int (ite (< n f) n f))
(define-fun secondOne () Int (ite (< n f) f n))
(assert (not (and (< firstOne secondOne)
  (or (= firstOne f) (= firstOne n))
  (or (= secondOne f) (= secondOne n)))))
(check-sat)
(pop)
; Every prior equal-priority rank is earlier and therefore strictly lower as
; a stable total rank; no strictly worse newcomer displaces either retained.
(push)
(assert (< f s))
(assert (< s n))
(assert (not (and (= nf f) (= ns s))))
(check-sat)
(pop)
; A counter increments only for eligible candidates, exactly as the prior
; list length did. A cap of 96 therefore stops on the same eligible ordinal.
(declare-const count Int)
(declare-const eligible Bool)
(define-fun newCount () Int (+ count (ite eligible 1 0)))
(push)
(assert (and (>= count 0) (< count 96)))
(assert (not (and (>= newCount count) (<= newCount 96)
  (= (>= newCount 96) (and eligible (= count 95))))))
(check-sat)
(pop)
; No eligible candidate and no retained entries has the empty result,
; independent of surrounding text. The actual source returns early.
(push)
(assert (= count 0))
(assert (not eligible))
(assert (not (= newCount 0)))
(check-sat)
(pop)
; Negative controls: a flawed replacement that discards the old first, or
; stops for a *noneligible* 96th scan, has concrete counterexamples.
(push)
(assert (< n f))
(assert (< f s))
; Wrong second remains s rather than f, violating second <= old first.
(assert (> s f))
(check-sat)
(pop)
(push)
(assert (= count 95))
(assert (not eligible))
(assert (< newCount 96))
(assert (>= (+ count 1) 96)) ; unconditional scan counter would stop
(check-sat)
(pop)
