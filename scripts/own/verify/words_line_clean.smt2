; Local completed-run invariant for the NFC text cleaner.
; Both algorithms consume identical code points and whitespace predicate.
; Lazy builder, if present, represents emitted prefix; otherwise original
; prefix is already canonical. Actual Kotlin replay handles NFC/Unicode.
(set-logic QF_SLIA)
(declare-const emitted String)
(declare-const originalPrefix String)
(declare-const builder String)
(declare-const token String)
(declare-const hasBuilder Bool)
(declare-const hadGap Bool)
(declare-const canonicalGap Bool)
(assert (= emitted (ite hasBuilder builder originalPrefix)))
(assert (=> canonicalGap (and hadGap (distinct emitted ""))))
(define-fun oldSeparator () String (ite (and hadGap (distinct emitted "")) " " ""))
(define-fun oldNext () String (str.++ emitted oldSeparator token))
(define-fun needsBuilder () Bool (or hasBuilder (and hadGap (not canonicalGap))))
(define-fun newBase () String (ite hasBuilder builder originalPrefix))
(define-fun builderValue () String (str.++ newBase (ite (and hadGap (distinct newBase "")) " " "") token))
(define-fun originalValue () String (str.++ originalPrefix (ite canonicalGap " " "") token))
(define-fun newNext () String (ite needsBuilder builderValue originalValue))
(push)
(assert (distinct oldNext newNext))
(check-sat)
(pop)
; A pending trailing whitespace run is excluded in both representations;
; no further token means the already-emitted prefix is the whole output.
(push)
(assert (distinct emitted newBase))
(check-sat)
(pop)
; Negative control: emitting a separator for a leading run is wrong.
(push)
(assert (= emitted ""))
(assert hadGap)
(assert (= token "x"))
(assert (distinct oldNext (str.++ " " token)))
(check-sat)
(pop)
