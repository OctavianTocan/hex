; Hoisted learning task membership uses exactly the same four labels
; and unchanged reverse-distinct and latest-row formatting. This is a
; scoped predicate obligation; actual full report string replay is primary.
(set-logic QF_SLIA)
(declare-const task String)
(define-fun perRow () Bool (or (= task "Typing habits") (= task "Typing dictionary") (= task "Typing learning eligibility") (= task "typing-learning")))
(define-fun hoisted () Bool (or (= task "Typing habits") (= task "Typing dictionary") (= task "Typing learning eligibility") (= task "typing-learning")))
(push)
(assert (distinct perRow hoisted))
(check-sat)
(pop)
; Negative control: omitting one label changes membership.
(push)
(assert (= task "typing-learning"))
(assert (distinct perRow (or (= task "Typing habits") (= task "Typing dictionary") (= task "Typing learning eligibility"))))
(check-sat)
(pop)
