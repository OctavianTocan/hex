; Local arithmetic bucket equivalence for actual day offsets (non-wrapping
; epoch range). Outside that range code retains exact old comparisons.
; Actual replay covers all chart periods, malformed hour names and overflow.
(set-logic QF_LIA)
(declare-const offset Int)
(declare-const index Int)
; Daily buckets have step 1 (week/month), yearly use step 31 and full last bucket.
(push)
(assert (and (>= index 0) (< index 30) (>= offset 0) (< offset 30)))
(assert (distinct (= (div offset 1) index) (and (>= offset index) (< offset (+ index 1)))))
(check-sat)
(pop)
(push)
(assert (and (>= index 0) (< index 12) (>= offset 0) (< offset 372)))
(assert (distinct (= (div offset 31) index) (and (>= offset (* 31 index)) (< offset (+ (* 31 index) 31)))))
(check-sat)
(pop)
(push)
(assert (or (< offset 0) (>= offset 372)))
(assert (and (>= index 0) (< index 12)))
(assert (and (>= offset (* 31 index)) (< offset (+ (* 31 index) 31))))
(check-sat)
(pop)
; Negative control: clipping last yearly interval to 365 would change old
; full final bucket for out-of-range synthetic input.
(push)
(assert (= offset 370))
(assert (= index 11))
(assert (and (>= offset (* 31 index)) (< offset (+ (* 31 index) 31))))
(assert (not (< offset 365)))
(check-sat)
(pop)
