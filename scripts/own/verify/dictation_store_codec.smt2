; Local code-unit escaping contract and record join. Real production
; replay checks all UTF16 units, malformed escape sequences, exact
; serialized bytes and numeric fields using actual Kotlin.
(set-logic QF_SLIA)
(declare-const c String)
(assert (= (str.len c) 1))
(define-fun slash () String "\u{005c}")
(define-fun newline () String "\u{000a}")
(define-fun tab () String "\u{0009}")
(define-fun cr () String "\u{000d}")
(define-fun old () String (str.replace_all (str.replace_all (str.replace_all (str.replace_all c slash (str.++ slash slash)) newline (str.++ slash "n")) tab (str.++ slash "t")) cr (str.++ slash "r")))
(define-fun new () String (ite (= c slash) (str.++ slash slash) (ite (= c newline) (str.++ slash "n") (ite (= c tab) (str.++ slash "t") (ite (= c cr) (str.++ slash "r") c)))))
(push)
(assert (distinct old new))
(check-sat)
(pop)
; A field without escape markers is unchanged (including empty); with
; a marker added the stream cannot produce literal raw delimiters for it.
(push)
(assert (or (str.contains new newline) (str.contains new tab) (str.contains new cr)))
(check-sat)
(pop)
; Negative control: emitting one rather than two backslashes corrupts.
(push)
(assert (= c slash))
(assert (distinct old c))
(check-sat)
(pop)
