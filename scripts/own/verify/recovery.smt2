; Z3, unbounded integer versions/counts and uninterpreted installation paths.
; 0 identifies a bundled warm handle, -1 no handle or no file. Paths are positive.
(set-logic QF_LIA)
(declare-const current Int) (declare-const marked Int) (declare-const count Int)
(define-fun ends () Int (ite (= current marked) (ite (< count 0) 0 (ite (> count 2) 2 count)) 0))
(push) (assert (or (< ends 0) (> ends 2))) (check-sat) (pop)
(push) (assert (xor (>= ends 2) (and (= current marked) (>= count 2)))) (check-sat) (pop)
(push) (assert (and (not (= current marked)) (not (= ends 0)))) (check-sat) (pop)
(declare-const warm Int) (declare-const installed Int) (declare-const failed Int)
(assert (and (>= warm -1) (or (= installed -1) (> installed 0)) (or (= failed -1) (> failed 0))))
(define-fun reuse () Bool (or (= warm (ite (= installed -1) 0 installed))
                               (and (= warm 0) (> installed 0) (= installed failed))))
(push) (assert (and (= warm -1) reuse)) (check-sat) (pop)
(push) (assert (and (= warm 0) (> installed 0) (not (= failed installed)) reuse)) (check-sat) (pop)
(push) (assert (and (= warm 0) (> installed 0) (= failed installed) (not reuse))) (check-sat) (pop)
; Witnesses: the old unversioned count would suppress a fixed version; dropping the retry memo reloads every time.
(push) (assert (and (not (= current marked)) (>= count 2) (= ends 0))) (check-sat) (pop)
(push) (assert (and (= warm 0) (> installed 0) (= failed installed) reuse)) (check-sat) (pop)
