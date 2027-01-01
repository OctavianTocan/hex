; The original six-to-one loop permits a candidate only if every internal
; gap is joined. The new contiguous run finds exactly the same lengths;
; actual Android/Kotlin gap and phrase logic are replayed on public fixtures.
(set-logic QF_LIA)
(declare-const g1 Bool)
(declare-const g2 Bool)
(declare-const g3 Bool)
(declare-const g4 Bool)
(declare-const g5 Bool)
(declare-const limit Int)
(declare-const n Int)
(assert (and (>= limit 1) (<= limit 6) (>= n 1) (<= n limit)))
(define-fun unrestrictedRun () Int (ite (not g1) 1 (ite (not g2) 2 (ite (not g3) 3 (ite (not g4) 4 (ite (not g5) 5 6))))))
(define-fun run () Int (ite (< limit unrestrictedRun) limit unrestrictedRun))
(define-fun oldEligible () Bool (and (=> (>= n 2) g1) (=> (>= n 3) g2) (=> (>= n 4) g3) (=> (>= n 5) g4) (=> (>= n 6) g5)))
(push)
(assert (distinct oldEligible (<= n run)))
(check-sat)
(pop)
(push)
; Negative: a failed first gap cannot become eligible because a later gap
; joins. Wrong operation using disjunction rather than conjunction can.
(assert (= n 3))
(assert (not g1))
(assert g2)
(assert (not oldEligible))
(assert (or g1 g2))
(check-sat)
(pop)
