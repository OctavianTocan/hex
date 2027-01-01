; Shared capture control: explicit visible consent and ownership, independent microphone permission.
; Source-bound to AnnotateService.captureTypes/canListen/micEpoch and AnnotateStills generation.
(set-logic QF_UF)
(declare-const explicit Bool)(declare-const projection-consent Bool)(declare-const permission Bool)(declare-const notification Bool)(declare-const owner Bool)
(declare-const paused Bool)(declare-const stopping Bool)(declare-const scope-confirmed Bool)(declare-const picture-epoch-current Bool)
(declare-const muted Bool)(declare-const microphone-type Bool)(declare-const audio-epoch-current Bool)(declare-const record-current Bool)
(define-fun active () Bool (and explicit projection-consent notification owner (not paused) (not stopping) scope-confirmed))
(define-fun audio () Bool (and active permission (not muted) microphone-type))
(define-fun commit-audio () Bool (and audio audio-epoch-current record-current))
(define-fun pictures () Bool (and active picture-epoch-current))
(push)(assert (and audio (or (not explicit) (not projection-consent) (not permission) (not notification) (not owner) paused stopping (not scope-confirmed) muted (not microphone-type))))(check-sat)(pop)
(push)(assert (and pictures (not picture-epoch-current)))(check-sat)(pop)
(push)(assert (and pictures paused))(check-sat)(pop)
(push)(assert (and pictures (not scope-confirmed)))(check-sat)(pop)
(push)(assert (and explicit projection-consent permission notification owner (not paused) (not stopping) scope-confirmed picture-epoch-current pictures))(check-sat)(pop)
(push)(assert (and owner paused (not audio) (not pictures)))(check-sat)(pop)
; Positive screen-only witness: no microphone permission/type and muted, still pictures.
(push)(assert (and explicit projection-consent notification owner (not paused) (not stopping) scope-confirmed picture-epoch-current muted (not permission) (not microphone-type) pictures (not audio)))(check-sat)(pop)
(push)(assert (and commit-audio (or muted (not audio-epoch-current) (not record-current))))(check-sat)(pop)
; A read returning after mute and unmute is ineligible although the microphone is newly enabled.
(push)(assert (and audio (not audio-epoch-current) commit-audio))(check-sat)(pop)
(push)(assert (and audio audio-epoch-current record-current commit-audio))(check-sat)(pop)
