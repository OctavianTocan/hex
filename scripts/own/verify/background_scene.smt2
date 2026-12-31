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
