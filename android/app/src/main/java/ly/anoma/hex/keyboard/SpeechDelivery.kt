package ly.anoma.hex.keyboard

/** Ordered final callbacks only. A refused write already saved its own recovery copy. */
internal class SpeechDelivery {
    enum class Result { Deferred, Refused, Inserted }

    private var recoveryField: Int? = null
    fun reset() { recoveryField = null }

    fun finish(field: Int, accepts: () -> Boolean, retirePreview: () -> Boolean,
               recover: () -> Unit, insert: () -> Boolean): Result {
        if (field == recoveryField || !accepts()) {
            recover()
            return Result.Deferred
        }
        if (!retirePreview()) {
            recoveryField = field
            recover()
            return Result.Deferred
        }
        if (insert()) return Result.Inserted
        recoveryField = field
        return Result.Refused
    }
}
