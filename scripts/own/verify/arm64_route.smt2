; Induction over the exact flag rows accumulated by ArmFeatures.fast.
; n = rows already inspected, valid = every earlier row had both exact tokens.
; It cannot prove Linux reports its CPU correctly. ELF/actual decoder checks complement it.
(set-logic QF_LIA)
(declare-const n Int)
(declare-const valid Bool)
(declare-const dot Bool)
(declare-const half Bool)
(assert (>= n 0))
(assert (=> (= n 0) valid))
(define-fun fast () Bool (and (> n 0) valid))
(define-fun next-fast () Bool (and (> (+ n 1) 0) valid dot half))
(push) (assert (and (= n 0) fast)) (check-sat) (pop)
(push) (assert (and (not valid) next-fast)) (check-sat) (pop)
(push) (assert (and (not (and dot half)) next-fast)) (check-sat) (pop)
(push) (assert (and valid dot half (not next-fast))) (check-sat) (pop)
; Negative control: choosing the accelerated kernel from just the last core is unsafe on mixed CPUs.
(push) (assert (and (> n 0) (not valid) dot half (not next-fast))) (check-sat) (pop)
