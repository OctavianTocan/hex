; Scoped abstract obligations for PlaybackRules/PlaybackWatch and ReadAloud callers.
; Actual Kotlin enumeration and source bindings are separate; this is not Android refinement.
(set-logic QF_LIA)
(declare-const ticket Int)
(declare-const event Int)
(declare-const phase Int) ; 0 empty, 1 opening, 2 ready
(assert (and (>= ticket 0) (>= event 0) (<= 0 phase) (<= phase 2) (= (= ticket 0) (= phase 0))))
(define-fun owns () Bool (and (not (= event 0)) (= ticket event) (not (= phase 0))))
(define-fun ready () Bool (and owns (= phase 1)))
(define-fun nextPhase () Int (ite ready 2 phase))
(define-fun closeTicket () Int (ite owns 0 ticket))
(define-fun closePhase () Int (ite owns 0 phase))
(push)
(assert (and (not (= ticket event)) (not (= nextPhase phase))))
(check-sat) ; unsat stale ready cannot authorize
(pop)
(push)
(assert (and (not owns) (or (not (= closeTicket ticket)) (not (= closePhase phase)))))
(check-sat) ; unsat stale notification stop cannot retire current reader
(pop)
(push)
(assert (and ready (= ticket event) (= nextPhase 2)))
(check-sat) ; sat exact opening can become ready
(pop)
(declare-const trial Bool)
(declare-const serviceReady Bool)
(declare-const focusGranted Bool)
(declare-const begun Bool)
(declare-const headMoved Bool)
(declare-const phoneStarted Bool)
(define-fun mayGo () Bool (and (or trial serviceReady) focusGranted))
(define-fun reading () Bool (and mayGo begun (or headMoved phoneStarted)))
(push)
(assert (and reading (not (or trial serviceReady))))
(check-sat) ; unsat an IME cannot display playback without its ready lease
(pop)
(push)
(assert (and reading (not focusGranted)))
(check-sat) ; unsat denied focus is not ordinary reading
(pop)
(push)
(assert (and reading (not headMoved) (not phoneStarted)))
(check-sat) ; unsat no actual player acknowledgement cannot display reading
(pop)
(push)
(assert (and reading (not trial) serviceReady headMoved))
(check-sat) ; sat natural reader with actual frames
(pop)
(declare-const waiting Bool)
(declare-const paused Bool)
(declare-const changed Bool)
(declare-const since Int)
(declare-const now Int)
(define-fun stalled () Bool (and waiting (not paused) (not changed) (>= since 0) (>= now since) (>= (- now since) 4000)))
(push)
(assert (and stalled (or paused (not waiting) changed (< (- now since) 4000))))
(check-sat) ; unsat pause, synthesis gap, fresh progress and short intervals don't expire
(pop)
(push)
(assert (and stalled (= since 200) (= now 4200)))
(check-sat) ; sat no queued progress for deadline
(pop)
