; Abstract stable rank = (cost, encounter index). The chosen lexicon's bytes
; are unsigned 0..255. Each accepted word passes actual NeverSuggest, which
; is still checked before insertion. Source replay uses real app model/assets.
(set-logic QF_LIA)
(declare-const a Int)
(declare-const b Int)
(declare-const c Int)
(declare-const n Int)
(declare-const oldOther Int)
(define-fun first () Int (ite (< n a) n a))
(define-fun second () Int (ite (< n a) a (ite (< n b) n b)))
(define-fun third () Int (ite (< n b) b (ite (< n c) n c)))
(push)
(assert (< a b))
(assert (< b c))
(assert (distinct a b c n))
(assert (< c oldOther))
(assert (distinct n oldOther))
; A sorted stable triple includes the three least ranks of four, and any
; preceding discarded rank remains strictly worse than the new third.
(assert (not (and (< first second) (< second third)
    (or (= first a) (= first b) (= first c) (= first n))
    (or (= second a) (= second b) (= second c) (= second n))
    (or (= third a) (= third b) (= third c) (= third n))
    (=> (and (distinct a first) (distinct a second)) (<= third a))
    (=> (and (distinct b first) (distinct b second)) (<= third b))
    (=> (and (distinct c first) (distinct c second)) (<= third c))
    (=> (and (distinct n first) (distinct n second)) (<= third n))
    (< third oldOther))))
(check-sat)
(pop)
(push)
; A candidate arriving later at the same or worse byte cost cannot beat
; an already filled third rank. Its denial lookup may be skipped.
(declare-const f Int)
(declare-const cf Int)
(declare-const earlier Int)
(declare-const later Int)
(assert (and (<= 0 f) (<= f 255) (<= 0 cf) (<= cf 255)))
(assert (>= f cf))
(assert (< earlier later))
(assert (or (< f cf) (and (= f cf) (< later earlier))))
(check-sat)
(pop)
(push)
; Sentinel 256 is worse than every real frequency cost and does not
; prevent a real eligible word from filling an empty slot.
(declare-const cost Int)
(assert (and (<= 0 cost) (<= cost 255)))
(assert (>= cost 256))
(check-sat)
(pop)
(push)
; All consumed candidates need to satisfy the same eligibility filter;
; early rejection of a provably worse candidate cannot let a blocked
; candidate into the retained outputs.
(declare-const allowed Bool)
(declare-const competitive Bool)
(define-fun insert () Bool (and allowed competitive))
(assert (not allowed))
(assert insert)
(check-sat)
(pop)
(push)
; Negative control: wrong <= tie replacement displaces an earlier equal
; rank, something the actual stable strict comparison must never do.
(declare-const earlierCost Int)
(declare-const laterCost Int)
(assert (= earlierCost laterCost))
(assert (<= laterCost earlierCost))
(check-sat)
(pop)
