; Ideal integer-pixel fit of the collapsed IME pill. Coordinates have arbitrary origins; the host checks
; its work area is big enough for the fixed height before asking for a placement. Integer rounding stays
; within a closed integer interval. Companion compiled Kotlin replay checks concrete float/raster cases.
(set-logic QF_LIA)
(declare-const ax Int)(declare-const ay Int)(declare-const aw Int)(declare-const ah Int)
(declare-const h Int)(declare-const wantedWidth Int)(declare-const minWidth Int)
(declare-const wantedX Int)(declare-const wantedY Int)
(assert (and (> aw 0) (> minWidth 0) (> h 0) (>= ah h)))
(define-fun clamp ((x Int)(l Int)(r Int)) Int (ite (< x l) l (ite (> x r) r x)))
(define-fun lower () Int (ite (< aw minWidth) aw minWidth))
(define-fun w () Int (clamp wantedWidth lower aw))
(define-fun x () Int (clamp wantedX ax (+ ax (- aw w))))
(define-fun y () Int (clamp wantedY ay (+ ay (- ah h))))
(push 1)(assert (not (and (>= w lower) (<= w aw) (>= x ax) (<= (+ x w) (+ ax aw)) (>= y ay) (<= (+ y h) (+ ay ah)))))(check-sat)(pop 1)
; Resizing never changes the independently fixed height; the minimum cannot force the pill outside a folded screen.
(push 1)(assert (and (< aw minWidth) (not (and (= w aw) (= x ax)))))(check-sat)(pop 1)
; Requested valid coordinates are unchanged (no wandering or snapping while resting).
(push 1)(assert (and (<= lower wantedWidth) (<= wantedWidth aw) (<= ax wantedX) (<= (+ wantedX wantedWidth) (+ ax aw)) (<= ay wantedY) (<= (+ wantedY h) (+ ay ah)) (not (and (= x wantedX) (= y wantedY) (= w wantedWidth)))))(check-sat)(pop 1)
; Negative control: accepting a drag without clamping can lose the entire bar off-screen.
(push 1)(assert (< (+ wantedX w) ax))(check-sat)(pop 1)
