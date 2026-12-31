; Source SceneContrast uses channel composition and min/max intervals; lifecycle gate is explicit.
(set-logic QF_NIA)
(declare-const foreground Int)(declare-const under Int)(declare-const alpha Int)
(assert (and (>= foreground 0) (<= foreground 255) (>= under 0) (<= under 255) (>= alpha 0) (<= alpha 255)))
(define-fun mixed () Int (div (+ (* foreground alpha) (* under (- 255 alpha))) 255))
(define-fun low () Int (div (* foreground alpha) 255))
(define-fun high () Int (div (+ (* foreground alpha) (* 255 (- 255 alpha))) 255))
; A channel composited over any actual backing is bounded by the extreme black and white backings.
(push)(assert (or (< mixed low) (> mixed high)))(check-sat)(pop)
(declare-const chosen Bool)(declare-const paused Bool)(declare-const visible Bool)(declare-const animations Bool)(declare-const saving Bool)
(define-fun tick () Bool (and chosen (not paused) visible animations (not saving)))
(push)(assert (and tick (or (not chosen) paused (not visible) (not animations) saving)))(check-sat)(pop)
; Negative witness: a scheduler checking only the user selection can continue while hidden.
(push)(assert (and chosen (not visible) (not tick)))(check-sat)(pop)
; Clock and recording cache: only an identical revision, local size and plane is reusable.
(declare-const frame Int)(declare-const savedFrame Int)
(declare-const width Int)(declare-const height Int)(declare-const savedWidth Int)(declare-const savedHeight Int)
(declare-const plane Bool)(declare-const savedPlane Bool)(declare-const valid Bool)
(define-fun reuse () Bool (and valid (= frame savedFrame) (= width savedWidth) (= height savedHeight) (= plane savedPlane)))
(push)(assert (and reuse (or (not valid) (not (= frame savedFrame)) (not (= width savedWidth)) (not (= height savedHeight)) (not (= plane savedPlane)))))(check-sat)(pop)
; A key pulse does not revise an existing scene; a new frame or transition to still invalidates it.
(declare-const advance Bool)(declare-const stopMoving Bool)
(define-fun afterFrame () Int (+ frame (ite (or advance stopMoving) 1 0)))
(push)(assert (and (not advance) (not stopMoving) (not (= afterFrame frame))))(check-sat)(pop)
(push)(assert (and (or advance stopMoving) (= afterFrame frame)))(check-sat)(pop)
(declare-const now Int)(declare-const lastTouch Int)
(define-fun recent () Bool (and (>= lastTouch 0) (>= (- now lastTouch) 0) (<= (- now lastTouch) 220)))
(define-fun delay () Int (ite recent 68 34))
(push)(assert (or (<= delay 0) (> delay 68) (and recent (not (= delay 68))) (and (not recent) (not (= delay 34)))))(check-sat)(pop)
; Positive witness: a valid unchanged frame may be reused while typing, not held still forever.
(push)(assert (and reuse recent (= delay 68) tick))(check-sat)(pop)
