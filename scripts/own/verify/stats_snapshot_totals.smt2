; Local modular Long accumulation invariant for one metric. The old
; filtered sum and the snapshot map's counter begin at zero and add the
; same row count iff metric keys match. Actual source replay checks
; every queried total, stable ranks and word-excluding export.
(set-logic QF_BV)
(declare-const previousOld (_ BitVec 64))
(declare-const previousNew (_ BitVec 64))
(declare-const rowCount (_ BitVec 64))
(declare-const sameKind Bool)
(assert (= previousOld previousNew))
(define-fun old () (_ BitVec 64) (ite sameKind (bvadd previousOld rowCount) previousOld))
(define-fun new () (_ BitVec 64) (ite sameKind (bvadd previousNew rowCount) previousNew))
(push)
(assert (distinct old new))
(check-sat)
(pop)
(push)
(assert (not sameKind))
(assert (distinct new previousNew))
(check-sat)
(pop)
; Negative control: adding a row belonging to another metric changes the result.
(push)
(assert (not sameKind))
(assert (= rowCount #x0000000000000001))
(assert (distinct old (bvadd previousNew rowCount)))
(check-sat)
(pop)
