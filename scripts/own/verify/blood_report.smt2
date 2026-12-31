; Offset arithmetic after the first newline has been found (Ears.report tests the actual parser).
; n: header UTF-16 length, m: body length. UTF-16 indices apply to both substrings, even for non-ASCII text.
(set-logic QF_LIA)
(declare-const n Int)
(declare-const m Int)
(assert (>= n 0))
(assert (>= m 0))
(define-fun total () Int (+ n 1 m))
(define-fun body-start () Int (+ n 1))
(declare-const i Int)
(declare-const j Int)
; Every recovered body code unit corresponds to one code unit strictly beyond the separator, and inside the payload.
(push) (assert (and (>= i 0) (< i m) (or (<= (+ body-start i) n) (>= (+ body-start i) total)))) (check-sat) (pop)
; No two body positions map to a single input position, and all input positions beyond the separator map back.
(push) (assert (and (not (= i j)) (= (+ body-start i) (+ body-start j)))) (check-sat) (pop)
(push) (assert (and (>= i body-start) (< i total) (or (< (- i body-start) 0) (>= (- i body-start) m)))) (check-sat) (pop)
; A mistaken start at n would leak the separator into the body.
(push) (assert (and (> m 0) (= i n) (< i total))) (check-sat) (pop)
