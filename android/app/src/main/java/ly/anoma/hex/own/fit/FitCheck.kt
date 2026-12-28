package ly.anoma.hex.own

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.*
import ly.anoma.hex.BuildConfig
import ly.anoma.hex.typing.*

/** Exists only while the guided Settings screen is open. No preferences, event
 * history, or connection to ordinary editors. Only the unfinished decoder word
 * and fixed totals survive a tap. */
internal class FitCheck(context: Context, profiles: ThumbProfiles, val spanish: Boolean) {
    companion object {
        const val OPTION = "h4x.fit.exercise"
        var active: FitCheck? = null
        private val english = listOf("quick","brown","jumps","fuzzy","vivid","clock","water","plank","brick","mixed",
            "quiet","fresh","stone","glass","ocean","trail","river","beach","light","green","shade","drink","frame",
            "plant","apple","north","south","shelf","wheel","cloud","tools","night","paper","lemon","grape","bread",
            "music","smile","train","horse","pearl","windy","cabin","storm","shoes","sandy","clean","table","sugar","grass")
        private val spanishWords = listOf("barco","silla","perro","verde","noche","leche","papel","fruta","libro","plato",
            "reloj","dulce","cielo","campo","tarde","lugar","queso","playa","arena","flores","monte","negro","salto",
            "viaje","puerta","carta","tierra","lunes","plaza","ramas","casas","verde","fuego","calle","bolsa","coche",
            "lento","rueda","nuevo","llave","huevo","mundo","vasos","pared","rocas","hojas","manos","solar","grano","nubes")
    }
    enum class Mode(val label: String, val fit: Boolean, val refined: Boolean, val adaptive: Boolean) {
        Standard("Standard",false,false,false), Centers("Standard + Adaptive",false,false,true),
        Saved("Practice",true,false,false), Both("Practice + Adaptive",true,false,true),
        Refined("Refined",true,true,false), All("Refined + Adaptive",true,true,true)
    }
    private class Counts {
        var taps = 0
        var hits = 0
        var words = 0
        var before = 0
        var after = 0
        var rescued = 0
        var regressed = 0
        var deletes = 0
        var skipped = 0
        var retries = 0
        var savedHits = 0
        var refinedHits = 0
        var drawnHits = 0
        var compared = 0
        var helped = 0
        var hurt = 0
        var unavailable = ""
        val samples = IntArray(3)
        val misses = IntArray(3)
        val left = IntArray(3)
        val right = IntArray(3)
        fun summary() = buildString {
            if (unavailable.isNotEmpty()) append("$unavailable. ")
            if (taps == 0) { append("No scored taps."); return@buildString }
            append("First choices $hits/$taps. Exact words before Space $before/$words, after $after/$words. ")
            append("Rescued $rescued, regressed $regressed, still wrong ${words-after-regressed}. ")
            append("$deletes Backspaces (${100*deletes/taps} per 100 taps), $retries retries, $skipped skipped. ")
            if (compared > 0) {
                append("On the same $compared taps, drawn keys got $drawnHits right, practice $savedHits, applied targets $refinedHits. ")
                append("Compared with drawn keys on this board, fit helped $helped and hurt $hurt.")
            }
            for (r in 0..2) if (samples[r] >= 20) {
                append("\n${listOf("Left","Middle","Right")[r]} · ${misses[r]}/${samples[r]} misses")
                append(" · ← ${left[r]} left, → ${right[r]} right")
            }
        }
    }
    val revision = profiles.revision
    val profile = profiles.remembered
    val fit = profiles.load(profile)
    val profileId = profiles.id(profile)
    val trained = profile.isNotEmpty() && fit.mode == 0 && fit.trained
    val model = AdaptiveTouchModel.from(AdaptiveTouchStore.get(context).model.serialized())?.let {
        AdaptiveTouch(it).apply { this.mode = AdaptiveTouch.Mode.Frozen }
    }
    private val counts = Mode.entries.associateWith { Counts() }
    private val modes = Mode.entries.filter { !it.fit || trained }.let {
        val offset = it.indices.random()
        (it.drop(offset)+it.take(offset)).let { order -> if (kotlin.random.Random.nextBoolean()) order else order.reversed() }
    }
    private val pool = (if (spanish) spanishWords else english).distinct().shuffled()
    private val comparison = pool.take(6)
    private var prompts = comparison
    private var block by mutableIntStateOf(0)
    private var index by mutableIntStateOf(0)
    private var extra by mutableStateOf(false)
    private val extraCounts = Counts()
    private var extraMode = Mode.Standard
    val mode get() = when {
        exploring -> if (trained) Mode.Refined else Mode.Standard
        extra -> extraMode
        else -> modes[block.coerceAtMost(modes.lastIndex)]
    }
    val done get() = if (extra) index >= prompts.size else block >= modes.size
    val prompt get() = prompts.getOrNull(index).orEmpty()
    val progress get() = if (extra) "Extra practice" else "Block ${block+1}/${modes.size} · ${mode.label}"
    private val score get() = if (extra) extraCounts else counts.getValue(mode)
    var word: TypingWord? = null
        private set
    var explanation by mutableStateOf("Tap a boundary to see how this board reads it.")
    var exploring by mutableStateOf(true)
    var position by mutableIntStateOf(0)
    var refresh: (() -> Unit)? = null
    var evidence: FitEvidence? = null
        private set
    private var frozenGeometry: String? = null
    private var layout: Long? = null
    private var standardLayout: Long? = null
    private var began = SystemClock.elapsedRealtime()
    private var seconds = 0L
    private var pendingScore = Counts()
    private var firstCorrect = true
    private var scoredThrough = 0
    private var undo: (() -> Unit)? = null
    private var lastSkip: (() -> Unit)? = null
    val currentLayout get() = if (mode.fit) layout else standardLayout

    fun prepare(context: Context, grid: KeyGrid, profileId: Long, geometry: String?, createWord: () -> TypingWord?) {
        val plane = grid.plane ?: return
        val previous = currentLayout
        if (previous != null && previous != plane.key) {
            explanation = "Keyboard size changed. Cancel and start a separate check."
            return
        }
        if (mode.fit) layout = plane.key else standardLayout = plane.key
        if (mode.fit) {
            val shape = geometry ?: return unavailable("Practice unavailable on this board")
            if (evidence == null) {
                frozenGeometry = shape
                evidence = ly.anoma.hex.own.FitEvidence.snapshot(context,profileId,shape)
            }
            if (frozenGeometry != shape) return
            if (!exploring && mode.refined && evidence?.hasApplied != true)
                return unavailable("No promoted refinement for this size")
        }
        if (word != null) return
        val w = createWord() ?: run {
            explanation = "Waiting for the typing model. Tap a key when it is ready."
            return
        }
        val language = if (spanish) "es" else "en"
        if (w.decoder.model.language != language && w.twin?.decoder?.model?.language != language) {
            explanation = "This prompt language needs its typing dictionary. Choose a matching keyboard language first."
            return
        }
        if (mode.adaptive) {
            if (model?.personal(grid) == null)
                return unavailable("No active Adaptive touch centers for this layout")
            w.adaptive = model
        }
        word = w
    }

    fun start() {
        word?.reset(); word = null
        exploring = false
        began = SystemClock.elapsedRealtime()
        explanation = "Type with both thumbs at your usual speed. Press Space after each word."
        refresh?.invoke()
    }
    fun ignore(reason: String) {
        if (done) return
        if (!exploring) score.retries++
        explanation = reason
    }
    private fun region(c: Char): Int = when (c) {
        in "qweasdzx" -> 0
        in "iopklm" -> 2
        else -> 1
    }
    fun letter(raw: Char, saved: Char?, applied: Char?, winner: Char, grid: KeyGrid, x: Double, y: Double, redirected: Boolean) {
        val w = word ?: return
        val drawn = if (mode.fit && fit.hasManualLayout) "Manual" else "Drawn"
        fun name(c: Char?) = when (c) { null -> "unavailable"; ' ' -> "Space"; else -> c.toString() }
        val reason = when {
            winner != raw && !redirected -> "The word so far favored a neighbor."
            redirected -> "The touch target reached a neighbor."
            saved == null -> "This block uses Standard."
            else -> "The drawn key kept the tap."
        }
        explanation = "$drawn $raw · practice ${name(saved)} · refined ${name(applied)} · first choice ${name(winner)}. $reason"
        if (exploring) return
        val expected = prompt.getOrNull(position) ?: return ignore("Press Space or undo the last letter.")
        lastSkip = null
        val s = pendingScore
        val r = region(expected)
        val first = position == scoredThrough
        val prior = firstCorrect
        val hit = winner == expected
        val hasPair = saved != null && applied != null
        val drawnHit = raw == expected
        val savedHit = saved == expected
        val appliedHit = applied == expected
        val helped = raw != expected && (if (mode.refined) applied else saved) == expected
        val hurt = raw == expected && (if (mode.refined) applied else saved)?.let { it != expected } == true
        val direction = if (!hit) (grid.centres[winner]?.x ?: x).compareTo(grid.centres[expected]?.x ?: x) else 0
        fun count(delta: Int) {
            s.taps += delta
            if (hit) s.hits += delta
            if (hasPair) {
                s.compared += delta
                if (drawnHit) s.drawnHits += delta
                if (savedHit) s.savedHits += delta
                if (appliedHit) s.refinedHits += delta
            }
            if (helped) s.helped += delta
            if (hurt) s.hurt += delta
            s.samples[r] += delta
            if (!hit) s.misses[r] += delta
            if (direction < 0) s.left[r] += delta
            if (direction > 0) s.right[r] += delta
        }
        if (first) { count(1); firstCorrect = firstCorrect && hit; scoredThrough++ }
        if (winner == ' ') {
            undo = { if (first) { count(-1); firstCorrect = prior; scoredThrough-- }; s.retries++ }
            explanation = "That tap reached Space. Try the letter again."
            return
        }
        w.letter(winner.toString(),x,y,grid,calibrated = redirected)
        position++
        undo = {
            if (first) { count(-1); firstCorrect = prior; scoredThrough-- }
            w.pop()
            position--
            score.retries++
        }
    }
    fun backspace() {
        if (exploring || done || position == 0) return
        score.deletes++
        word?.pop()
        position--
        undo = null
        explanation = "Retype this letter. The first choice still counts."
    }
    fun retry() {
        if (undo == null && lastSkip == null) {
            explanation = "Tap this letter again. No previous tap to undo."
            return
        }
        (undo ?: lastSkip)?.invoke()
        undo = null
        lastSkip = null
        explanation = "Try that position again."
    }
    fun finish(final: String) {
        if (exploring || done) return
        if (position != prompt.length) return ignore("Finish the word, or skip it if you lost your place.")
        val s = score
        s.taps += pendingScore.taps
        s.hits += pendingScore.hits
        s.compared += pendingScore.compared
        s.drawnHits += pendingScore.drawnHits
        s.savedHits += pendingScore.savedHits
        s.refinedHits += pendingScore.refinedHits
        s.helped += pendingScore.helped
        s.hurt += pendingScore.hurt
        for (r in 0..2) {
            s.samples[r] += pendingScore.samples[r]
            s.misses[r] += pendingScore.misses[r]
            s.left[r] += pendingScore.left[r]
            s.right[r] += pendingScore.right[r]
        }
        val before = word?.token == prompt
        val after = final.equals(prompt, ignoreCase = true)
        s.words++
        if (before) s.before++
        if (after) s.after++
        if (!before && after) s.rescued++
        if (before && !after) s.regressed++
        explanation = when {
            !before && after -> "Space repaired that word."
            before && !after -> "Space changed a correct word."
            !firstCorrect && before -> "You repaired that word before Space."
            after -> "Correct on the first try."
            else -> "That word was still different after Space."
        }
        lastSkip = null
        advance()
    }
    fun unavailable(reason: String) {
        if (done) return
        if (exploring) { explanation = reason; return }
        lastSkip = null
        score.unavailable = reason
        index = prompts.lastIndex
        advance()
    }
    fun skip() {
        if (done || exploring) return
        if (position != 0 || scoredThrough != 0) {
            // An interrupted word has no reliable position alignment.
            word?.reset()
        }
        val old = index
        val oldBlock = block
        val oldPrompts = prompts
        val s = score
        s.skipped++
        lastSkip = {
            s.skipped--
            word?.reset()
            word = null
            block = oldBlock
            index = old
            prompts = oldPrompts
            refresh?.invoke()
        }
        advance()
    }
    private fun advance() {
        word?.reset()
        word = null
        pendingScore = Counts()
        position = 0
        scoredThrough = 0
        firstCorrect = true
        undo = null
        index++
        if (index >= prompts.size && !extra) {
            block++
            if (!done) { prompts = comparison.drop(block) + comparison.take(block); index = 0 }
        }
        if (done) seconds = (SystemClock.elapsedRealtime()-began)/1000
        else refresh?.invoke()
    }
    private fun uncertain() = modes.flatMap { m -> (0..2).map { m to it } }
        .filter { (m,r) -> counts.getValue(m).misses[r] > 0 }
        .maxByOrNull { (m,r) -> counts.getValue(m).misses[r] }
    val canRepeat get() = !extra && uncertain() != null
    fun repeatRegion() {
        val (m,r) = uncertain() ?: return
        prompts = pool.drop(comparison.size).sortedByDescending { word -> word.count { region(it) == r } }.take(3)
        extraMode = m
        index = 0
        extra = true
        lastSkip = null
        explanation = "More ${listOf("left","middle","right")[r]} reaches. These stay separate from the comparison."
    }
    // Pool coarse reach counts only for a descriptive picture, never a setting recommendation.
    fun regions() = (0..2).map { r ->
        val n = modes.sumOf { counts.getValue(it).samples[r] }
        val misses = modes.sumOf { counts.getValue(it).misses[r] }
        val left = modes.sumOf { counts.getValue(it).left[r] }
        val right = modes.sumOf { counts.getValue(it).right[r] }
        if (n < 20) null else Reach(n, misses, left, right)
    }
    data class Reach(val total: Int, val misses: Int, val left: Int, val right: Int)

    fun summary() = buildString {
        append("Need more examples. One session cannot support a change. $seconds seconds.\n")
        append("Only completed prompts count toward accuracy. First choices count each prompted position once. A rescue is a wrong word corrected by Space. A regression is the reverse.\n")
        for (m in modes) append("\n${m.label}\n${counts.getValue(m).summary()}\n")
        if (extra) append("\nExtra practice · ${extraMode.label}\n${extraCounts.summary()}")
    }
    fun report() = buildString {
        appendLine("h4x guided fit v1 · build ${BuildConfig.VERSION_CODE}")
        appendLine(if (spanish) "Spanish prompts · English QWERTY" else "English prompts · English QWERTY")
        appendLine("One session. Uncertainty unknown. Cells under 20 and complementary totals omitted.")
        for (m in modes) {
            val s = counts.getValue(m)
            if (s.taps >= 20) appendLine("${m.label} · ${s.taps} scored positions")
            if (s.hits >= 20 && s.taps-s.hits >= 20) appendLine("${m.label} · first choices ${s.hits}/${s.taps}")
        }
    }
    fun stop() {
        if (active === this) active = null
        word?.reset()
        word = null
        refresh = null
        undo = null
        lastSkip = null
    }
}
