; Nonnegative field width and positive dp; faces are in the field's coordinate system.
; Indices 0..25 are the recording scenes in Scene.kt (Tide=10 and Radiance=25).
; Input bounds are finite real coordinates. No claim about drawable internals or OEM compositor behavior.
(set-logic QF_LIRA)
(declare-const scene Int)
(declare-const width Real)
(declare-const density Real)
(declare-const leftFaceEnd Real)
(declare-const rightFaceStart Real)
(assert (and (>= scene 0) (<= scene 25) (>= width 0) (> density 0)))
(define-fun lo ((a Real) (b Real)) Real (ite (< a b) a b))
(define-fun hi ((a Real) (b Real)) Real (ite (> a b) a b))
(define-fun full () Bool (or (= scene 10) (= scene 25)))
(define-fun gap () Real (* 10.0 density))
(define-fun from () Real (ite full 0.0 (hi 0.0 (lo width (+ leftFaceEnd gap)))))
(define-fun to () Real (ite full width (hi from (lo width (- rightFaceStart gap)))))
; Ordered, within the field, including narrow/crossed/partly-offscreen controls.
(push 1)(assert (not (and (<= 0.0 from) (<= from to) (<= to width))))(check-sat)(pop 1)
; Both approved exceptions fill the bar exactly, independent of geometry.
(push 1)(assert (and full (not (and (= from 0.0) (= to width)))))(check-sat)(pop 1)
; A nonempty confined scene clears *both* actual control faces by the intended margin.
(push 1)(assert (and (not full) (> to from) (or (< from (+ leftFaceEnd gap)) (> to (- rightFaceStart gap)))))(check-sat)(pop 1)
; Moving faces inward cannot create an inverted or spurious visible region.
(push 1)(assert (and (not full) (>= (+ leftFaceEnd gap) (- rightFaceStart gap)) (> to from)))(check-sat)(pop 1)
; Negative control: former Radiance-only implementation can confine Tide.
(define-fun formerFrom () Real (ite (= scene 25) 0.0 (hi 0.0 (lo width (+ leftFaceEnd gap)))))
(push 1)(assert (and (= scene 10) (> width (* 4.0 gap)) (= leftFaceEnd gap) (= rightFaceStart (- width gap)) (not (= formerFrom from))))(check-sat)(pop 1)
; Positive witness: default dots keep an actual nonempty strip with room between the controls.
(push 1)(assert (and (= scene 0) (> from 0.0) (< to width) (> to from)))(check-sat)(pop 1)
