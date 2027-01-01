; Scoped screen placement, local coordinate translation, disjoint click/drag and accessible controls.
(set-logic QF_LIA)
(declare-const areaX Int)(declare-const areaY Int)(declare-const areaW Int)(declare-const areaH Int)
(declare-const boxX Int)(declare-const boxY Int)(declare-const boxW Int)(declare-const boxH Int)
(declare-const winX Int)(declare-const winY Int)(declare-const winW Int)(declare-const winH Int)
(assert (and (>= boxW 48) (>= boxH 48) (>= winX areaX) (>= winY areaY) (<= (+ winX winW) (+ areaX areaW)) (<= (+ winY winH) (+ areaY areaH))))
(assert (and (>= boxX winX) (>= boxY winY) (<= (+ boxX boxW) (+ winX winW)) (<= (+ boxY boxH) (+ winY winH))))
(define-fun localX () Int (- boxX winX))(define-fun localY () Int (- boxY winY))
(push)(assert (or (distinct (+ localX winX) boxX) (distinct (+ localY winY) boxY) (< localX 0) (< localY 0) (> (+ localX boxW) winW) (> (+ localY boxH) winH)))(check-sat)(pop)
; Negative: centering the same bubble in a shifted menu can change absolute anchor.
(push)(assert (distinct (+ winX (div (- winW boxW) 2)) boxX))(check-sat)(pop)
(declare-const activeWidth Int)(declare-const collapse Bool)
(assert (>= activeWidth 144))
(assert (=> collapse (>= activeWidth (+ (* 3 48) 72))))
(define-fun remaining () Int (- activeWidth (ite collapse (* 3 48) (* 2 48))))
(push)(assert (or (< remaining 48) (and collapse (< remaining 72))))(check-sat)(pop)
; Negative: allowing the additional button in a minimum-width active bar removes deliberate drag area.
(push)(assert (and (not collapse) (= activeWidth 144) (< (- activeWidth (* 3 48)) 48)))(check-sat)(pop)
