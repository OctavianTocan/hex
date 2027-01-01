; A normalized candidate begins with its first token. A possessive stem
; removes the final suffix, so only single-token candidates can change their
; first token. The production index records all exact rule starts and this
; call's owned phrase starts. Replay binds actual Kotlin phrase matching.
(set-logic QF_LIA)
(declare-const tokens Int)
(declare-const exactStarts Bool)
(declare-const ownedStarts Bool)
(declare-const stemStarts Bool)
(declare-const hasPossessive Bool)
(declare-const exactMatch Bool)
(declare-const ownedMatch Bool)
(declare-const stemMatch Bool)
(assert (and (>= tokens 1) (<= tokens 6)))
(assert (=> exactMatch exactStarts))
(assert (=> ownedMatch ownedStarts))
(assert (=> stemMatch (and hasPossessive (ite (= tokens 1) stemStarts exactStarts))))
(define-fun skip () Bool (and (not exactStarts) (not ownedStarts) (not (and hasPossessive stemStarts))))
(push)
(assert skip)
(assert (or exactMatch ownedMatch stemMatch))
(check-sat)
(pop)
(push)
; An owned phrase may protect its next token even when no pack rule starts
; with the first token. Keeping its start prevents skipping its old consume.
(assert ownedMatch)
(assert skip)
(check-sat)
(pop)
(push)
; A single-token possessive stem must be eligible even without the literal
; first token in the rule starts.
(assert (= tokens 1))
(assert stemMatch)
(assert (not exactStarts))
(assert skip)
(check-sat)
(pop)
(push)
; Wrong rule-only filter would skip an explicitly owned phrase.
(assert ownedMatch)
(assert (not exactStarts))
(assert (not hasPossessive))
(check-sat)
(pop)
(push)
; Wrong exact-start-only filter would skip a possessive single word.
(assert (= tokens 1))
(assert stemMatch)
(assert (not exactStarts))
(check-sat)
(pop)
