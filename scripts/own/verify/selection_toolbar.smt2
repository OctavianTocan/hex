; Abstract obligations bound to SelectionMotion and EditActions via selection_toolbar_contracts.py.
(set-logic QF_LIA)
(declare-const offset Int)(declare-const len Int)(declare-const anchorLocal Int)(declare-const focusLocal Int)(declare-const target Int)
(assert (and (>= offset 0) (>= len 0) (<= (+ offset len) 2147483647)
             (>= anchorLocal 0) (<= anchorLocal len) (>= focusLocal 0) (<= focusLocal len) (>= target 0) (<= target len)))
(define-fun anchor () Int (+ offset anchorLocal))(define-fun focus () Int (+ offset focusLocal))(define-fun newFocus () Int (+ offset target))
; A valid direct range preserves anchor and both UTF-16 addresses remain bounded by the reported window.
(push)(assert (or (< anchor offset) (> anchor (+ offset len)) (< newFocus offset) (> newFocus (+ offset len))))(check-sat)(pop)
; A release/mode toggle or different editor never carries out a direct selection command.
(declare-const selecting Bool)(declare-const sameOwner Bool)(declare-const connected Bool)(declare-const secure Bool)(declare-const usable Bool)(declare-const explicitExit Bool)
(define-fun direct () Bool (and selecting sameOwner connected (not secure) usable (not explicitExit)))
(push)(assert (and direct (or (not sameOwner) (not connected) secure explicitExit (not selecting) (not usable))))(check-sat)(pop)
; The mode is not defined by whether the current selection happens to be empty. It persists across crossing its anchor.
(define-fun keepMode () Bool (and selecting sameOwner connected (not secure) (not explicitExit)))
(push)(assert (and keepMode (= newFocus anchor) (or explicitExit secure (not sameOwner) (not selecting))))(check-sat)(pop)
(push)(assert (and direct keepMode (< focus anchor) (> newFocus anchor)))(check-sat)(pop)
(push)(assert (and direct keepMode (not (= focus anchor)) (= newFocus anchor)))(check-sat)(pop)
; Negative witness: stale owner is satisfiable even with valid positions, and direct is correctly forbidden.
(push)(assert (and selecting connected usable (not secure) (not sameOwner) (not direct)))(check-sat)(pop)
