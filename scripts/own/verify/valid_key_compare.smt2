; The binary search requires only comparison sign. Both methods compare
; identical unsigned key bytes until first mismatch, or the end of one
; key. Actual Kotlin replay binds UTF-8/ASCII, delimiter and cost parsing.
(set-logic QF_LIA)
(declare-const keyLen Int)
(declare-const queryLen Int)
(declare-const keyByte Int)
(declare-const queryByte Int)
(assert (and (>= keyLen 0) (>= queryLen 0)))
(assert (and (>= keyByte 0) (<= keyByte 255) (>= queryByte 0) (<= queryByte 255)))
(define-fun sign ((x Int)) Int (ite (< x 0) (- 1) (ite (> x 0) 1 0)))
(push)
; First differing actual key byte compares exactly the same.
(assert (distinct keyByte queryByte))
(assert (distinct (sign (- keyByte queryByte)) (ite (< keyByte queryByte) (- 1) 1)))
(check-sat)
(pop)
(push)
; All overlapping bytes equal: reaching delimiter before query exhausted.
(assert (< keyLen queryLen))
(assert (distinct (sign (- keyLen queryLen)) (- 1)))
(check-sat)
(pop)
(push)
; Query exhausted while actual key still has a byte.
(assert (> keyLen queryLen))
(assert (distinct (sign (- keyLen queryLen)) 1))
(check-sat)
(pop)
(push)
(assert (= keyLen queryLen))
(assert (distinct (sign (- keyLen queryLen)) 0))
(check-sat)
(pop)
(push)
; ASCII character code is its own single UTF-8 byte; this domain is below
; signed-byte reinterpretation threshold.
(declare-const ascii Int)
(assert (and (>= ascii 0) (< ascii 128)))
(assert (distinct ascii (mod ascii 256)))
(check-sat)
(pop)
(push)
; Negative: mistakenly comparing tab-as-byte to a longer query's byte 0
; could reverse the old key-length ordering.
(assert (< keyLen queryLen))
(assert (= keyByte 9))
(assert (= queryByte 0))
(assert (distinct (sign (- keyLen queryLen)) (sign (- keyByte queryByte))))
(check-sat)
(pop)
