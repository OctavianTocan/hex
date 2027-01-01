; A longest-first replacement window is eligible iff every adjacent
; inter-word gap in its prefix is nonempty ASCII space/tab. If the
; first bad gap occurs before length k, all larger windows are ineligible.
; This bounded instance abstracts word-key and gap predicates; actual
; output replay covers arbitrary text and real substring/case rules.
(set-logic QF_LIA)
(declare-const g1 Bool)
(declare-const g2 Bool)
(declare-const g3 Bool)
(declare-const m1 Bool)
(declare-const m2 Bool)
(declare-const m3 Bool)
(declare-const m4 Bool)
; mN includes exact table value and bounded surrounding token checks.
(define-fun limit () Int (ite g1 (ite g2 (ite g3 4 3) 2) 1))
(define-fun original () Int
  (ite (and g1 g2 g3 m4) 4 (ite (and g1 g2 m3) 3 (ite (and g1 m2) 2 (ite m1 1 0)))))
(define-fun prefixLookup () Int
  (ite (and (>= limit 4) m4) 4 (ite (and (>= limit 3) m3) 3
    (ite (and (>= limit 2) m2) 2 (ite (and (>= limit 1) m1) 1 0)))))
(push)
(assert (distinct original prefixLookup))
(check-sat)
(pop)
; Any extending gap failure invalidates the extension; a successful
; prefix cannot be regained after a failed gap.
(push)
(assert (or (and (not g1) (> limit 1)) (and (not g2) (> limit 2)) (and (not g3) (> limit 3))))
(check-sat)
(pop)
; No-match path: no emitted replacement, direct original text equals the
; previously copied whole source (modeled by identical source endpoints).
(declare-const cursor Int)
(declare-const size Int)
(assert (>= size 0))
(push)
(assert (= cursor 0))
(assert (= original 0))
(assert (distinct (- size cursor) size))
(check-sat)
(pop)
; Negative control: ignoring the first bad gap can take a forbidden longer match.
(push)
(assert (not g1))
(assert m2)
(assert (not m1))
(assert (distinct original 2))
(check-sat)
(pop)
