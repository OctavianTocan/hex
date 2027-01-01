; Local bounded active-day array representation. In-range days map
; injectively to a bounded index; outside dates remain a disjoint set.
; Sparse/malformed snapshots use the original set; repeated queries cache
; the same numeric cardinality for the immutable snapshot.
(set-logic QF_LIA)
(declare-const from Int)
(declare-const through Int)
(declare-const d0 Int)
(declare-const d1 Int)
(assert (and (<= from through) (<= through (+ from 364))))
(push)
(assert (and (>= d0 from) (<= d0 through) (>= d1 from) (<= d1 through)))
(assert (or (distinct (= d0 d1) (= (- d0 from) (- d1 from))) (< (- d0 from) 0) (> (- d0 from) (- through from))))
(check-sat)
(pop)
(push)
(assert (and (>= d0 from) (<= d0 through) (or (< d1 from) (> d1 through))))
(assert (= d0 d1))
(check-sat)
(pop)
; Negative control: discarding out-of-range dates changes old set count.
(push)
(assert (> d1 through))
(assert (not (and (>= d1 from) (<= d1 through))))
(check-sat)
(pop)
