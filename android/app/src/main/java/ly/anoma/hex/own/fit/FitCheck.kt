package ly.anoma.hex.own

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.*
import ly.anoma.hex.BuildConfig
import ly.anoma.hex.R
import ly.anoma.hex.typing.*

/** Exists only while the guided Settings screen is open. No preferences, event
 * history, or connection to ordinary editors. Only the unfinished decoder word
 * and fixed totals survive a tap. */
internal class FitCheck(context: Context, profiles: ThumbProfiles, val spanish: Boolean, val keyLayout: ThumbLayout) {
    private val strings=context.applicationContext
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
            "lento","rueda","nuevo","llave","huevo","mundo","vasos","pared","rocas","hojas","manos","solar","grano","nubes",
            "niño","niña","caña","leña","sueño","otoño","piña","daño","baño","uñas","araña","moño",
            "pequeño","mañana","cumple","yegua","chico","zanja","puzzle","pollo","duque","juego","buzos","plumas",
            "jardines","caracoles","desayuno","compañero","ventanas","campanas","montaña","cuaderno","golondrina")
    }
    enum class Mode(val label: String, val fit: Boolean, val refined: Boolean, val adaptive: Boolean) {
        Standard("Standard",false,false,false), Centers("Standard + Adaptive",false,false,true),
        Saved("Practice",true,false,false), Both("Practice + Adaptive",true,false,true),
        Refined("Refined",true,true,false), All("Refined + Adaptive",true,true,true)
    }
    private fun modeTitle(mode:Mode)=strings.getString(when(mode){
        Mode.Standard->R.string.fit_mode_standard;Mode.Centers->R.string.fit_mode_centers
        Mode.Saved->R.string.fit_mode_saved;Mode.Both->R.string.fit_mode_both
        Mode.Refined->R.string.fit_mode_refined;Mode.All->R.string.fit_mode_all
    })
    private class Counts {
        var taps = 0
        var hits = 0
        var rawHits = 0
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
        val rawMisses = IntArray(3)
        val left = IntArray(3)
        val right = IntArray(3)
        fun summary(context:Context) = buildString {
            if (unavailable.isNotEmpty()) append("$unavailable. ")
            if (taps == 0) { append(context.getString(R.string.fit_result_no_taps)); return@buildString }
            append(context.getString(R.string.fit_result_raw,rawHits,taps)).append(' ')
            append(context.getString(R.string.fit_result_exact,hits,taps,before,words,after)).append(' ')
            append(context.getString(R.string.fit_result_rescues,rescued,regressed,words-after-regressed)).append(' ')
            append(context.getString(R.string.fit_result_retries,deletes,100*deletes/taps,retries,skipped)).append(' ')
            if (compared > 0) {
                append(context.getString(R.string.fit_result_compare,compared,drawnHits,savedHits,refinedHits)).append(' ')
                append(context.getString(R.string.fit_result_compare_effect,helped,hurt))
            }
            for (r in 0..2) {
                val label = context.getString(listOf(R.string.fit_region_left,R.string.fit_region_middle,R.string.fit_region_right)[r])
                if (samples[r] >= 20) append('\n').append(context.getString(R.string.fit_check_raw_region,label,rawMisses[r],misses[r],samples[r],left[r],right[r]))
                else append('\n').append(context.getString(R.string.fit_check_minimum,label))
            }
        }
    }
    val revision = profiles.revision
    val profile = profiles.remembered
    val fit = profiles.load(profile,keyLayout)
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
    private val pool = (if (spanish) spanishWords else english).distinct()
        .filter { word -> word.all { it in keyLayout.letters } }.shuffled()
    // Direct Spanish keys include Ñ. The secondary Spanish dictionary on an
    // English board can use only its actual unheld letters. Choose enough
    // direct positions for each reach zone, with a bounded exercise length.
    private val comparison = if (spanish || keyLayout == ThumbLayout.Spanish) balanced(pool) else pool.take(6)
    private fun balanced(words: List<String>): List<String> {
        val remaining = words.toMutableList()
        val totals = IntArray(3)
        val chosen = mutableListOf<String>()
        if (spanish && keyLayout == ThumbLayout.Spanish) {
            remaining.firstOrNull { 'ñ' in it }?.let { word ->
                chosen.add(word)
                remaining.remove(word)
                for (c in word) totals[keyLayout.region(c)]++
            }
        }
        while (remaining.isNotEmpty() && chosen.size < 18 && (chosen.size < 6 || totals.any { it < 20 })) {
            val word = remaining.maxByOrNull { candidate ->
                val counts = IntArray(3)
                for (c in candidate) counts[keyLayout.region(c)]++
                (0..2).sumOf { minOf(counts[it],(20-totals[it]).coerceAtLeast(0)) }
            } ?: break
            chosen.add(word)
            remaining.remove(word)
            for (c in word) totals[keyLayout.region(c)]++
        }
        return chosen
    }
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
    val progress get() = if (extra) strings.getString(R.string.fit_exercise_extra) else strings.getString(R.string.fit_exercise_block,block+1,modes.size,modeTitle(mode))
    private val score get() = if (extra) extraCounts else counts.getValue(mode)
    var word: TypingWord? = null
        private set
    var explanation by mutableStateOf(strings.getString(R.string.fit_exercise_boundary))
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
            explanation = strings.getString(R.string.fit_exercise_size)
            return
        }
        if (mode.fit) layout = plane.key else standardLayout = plane.key
        if (mode.fit) {
            val shape = geometry ?: return unavailable(strings.getString(R.string.fit_exercise_unavailable))
            if (evidence == null) {
                frozenGeometry = shape
                evidence = ly.anoma.hex.own.FitEvidence.snapshot(context,profileId,shape,keyLayout)
            }
            if (frozenGeometry != shape) return
            if (!exploring && mode.refined && evidence?.hasApplied != true)
                return unavailable(strings.getString(R.string.fit_exercise_no_refine))
        }
        if (word != null) return
        val w = createWord() ?: run {
            explanation = strings.getString(R.string.fit_exercise_wait_model)
            return
        }
        val language = if (spanish) "es" else "en"
        if (w.decoder.model.language != language && w.twin?.decoder?.model?.language != language) {
            explanation = strings.getString(R.string.fit_exercise_wrong_language)
            return
        }
        if (mode.adaptive) {
            if (model?.personal(grid) == null)
                return unavailable(strings.getString(R.string.fit_exercise_no_centers))
            w.adaptive = model
        }
        word = w
    }

    fun start() {
        word?.reset(); word = null
        exploring = false
        began = SystemClock.elapsedRealtime()
        explanation = strings.getString(R.string.fit_exercise_type)
        refresh?.invoke()
    }
    fun ignore(reason: String) {
        if (done) return
        if (!exploring) score.retries++
        explanation = reason
    }
    private fun region(c: Char): Int = keyLayout.region(c)
    fun letter(raw: Char, saved: Char?, applied: Char?, winner: Char, grid: KeyGrid, x: Double, y: Double, redirected: Boolean) {
        val w = word ?: return
        val drawn = if (mode.fit && fit.hasManualLayout) strings.getString(R.string.fit_exercise_manual) else strings.getString(R.string.fit_exercise_key_drawn)
        fun name(c: Char?) = when (c) { null -> strings.getString(R.string.fit_exercise_na); ' ' -> strings.getString(R.string.fit_exercise_space); else -> c.toString() }
        val reason = when {
            winner != raw && !redirected -> strings.getString(R.string.fit_exercise_neighbor)
            redirected -> strings.getString(R.string.fit_exercise_reach_neighbor)
            saved == null -> strings.getString(R.string.fit_exercise_standard)
            else -> strings.getString(R.string.fit_exercise_drawn)
        }
        explanation = strings.getString(R.string.fit_exercise_choice,drawn,raw.toString(),name(saved),name(applied),name(winner),reason)
        if (exploring) return
        val expected = prompt.getOrNull(position) ?: return ignore(strings.getString(R.string.fit_exercise_space_undo))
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
            if (drawnHit) s.rawHits += delta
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
            if (!drawnHit) s.rawMisses[r] += delta
            if (direction < 0) s.left[r] += delta
            if (direction > 0) s.right[r] += delta
        }
        if (first) { count(1); firstCorrect = firstCorrect && hit; scoredThrough++ }
        if (winner == ' ') {
            undo = { if (first) { count(-1); firstCorrect = prior; scoredThrough-- }; s.retries++ }
            explanation = strings.getString(R.string.fit_exercise_hit_space)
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
        explanation = strings.getString(R.string.fit_exercise_retype)
    }
    fun retry() {
        if (undo == null && lastSkip == null) {
            explanation = strings.getString(R.string.fit_exercise_no_undo)
            return
        }
        (undo ?: lastSkip)?.invoke()
        undo = null
        lastSkip = null
        explanation = strings.getString(R.string.fit_exercise_retry)
    }
    fun finish(final: String) {
        if (exploring || done) return
        if (position != prompt.length) return ignore(strings.getString(R.string.fit_exercise_finish_word))
        val s = score
        s.taps += pendingScore.taps
        s.hits += pendingScore.hits
        s.rawHits += pendingScore.rawHits
        s.compared += pendingScore.compared
        s.drawnHits += pendingScore.drawnHits
        s.savedHits += pendingScore.savedHits
        s.refinedHits += pendingScore.refinedHits
        s.helped += pendingScore.helped
        s.hurt += pendingScore.hurt
        for (r in 0..2) {
            s.samples[r] += pendingScore.samples[r]
            s.misses[r] += pendingScore.misses[r]
            s.rawMisses[r] += pendingScore.rawMisses[r]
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
            !before && after -> strings.getString(R.string.fit_exercise_rescued)
            before && !after -> strings.getString(R.string.fit_exercise_regressed)
            !firstCorrect && before -> strings.getString(R.string.fit_exercise_manual_repaired)
            after -> strings.getString(R.string.fit_exercise_correct)
            else -> strings.getString(R.string.fit_exercise_wrong)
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
        prompts = pool.filterNot { it in comparison }.sortedByDescending { word -> word.count { region(it) == r } }.take(3)
        extraMode = m
        index = 0
        extra = true
        lastSkip = null
        explanation = strings.getString(R.string.fit_exercise_more_region,strings.getString(listOf(R.string.fit_region_left,R.string.fit_region_middle,R.string.fit_region_right)[r]))
    }
    // Pool coarse reach counts only for a descriptive picture, never a setting recommendation.
    fun regions() = (0..2).map { r ->
        val n = modes.sumOf { counts.getValue(it).samples[r] }
        val misses = modes.sumOf { counts.getValue(it).misses[r] }
        val rawMisses = modes.sumOf { counts.getValue(it).rawMisses[r] }
        val left = modes.sumOf { counts.getValue(it).left[r] }
        val right = modes.sumOf { counts.getValue(it).right[r] }
        if (n < 20) null else Reach(n, misses, left, right, rawMisses)
    }
    data class Reach(val total: Int, val misses: Int, val left: Int, val right: Int, val rawMisses: Int)

    fun summary() = buildString {
        append(strings.getString(R.string.fit_result_note,seconds)).append('\n')
        append(strings.getString(R.string.fit_result_method)).append('\n')
        for (m in modes) append("\n${modeTitle(m)}\n${counts.getValue(m).summary(strings)}\n")
        if (extra) append("\n${strings.getString(R.string.fit_exercise_extra)} · ${modeTitle(extraMode)}\n${extraCounts.summary(strings)}")
    }
    fun report() = buildString {
        appendLine("h4x guided fit v1 · build ${BuildConfig.VERSION_CODE}")
        appendLine("${if (spanish) "Spanish" else "English"} prompts · ${keyLayout.fingerprint}")
        appendLine("One session. Uncertainty unknown. Cells under 20 and complementary totals omitted.")
        for (m in modes) {
            val s = counts.getValue(m)
            if (s.taps >= 20) appendLine("${m.label} · ${s.taps} scored positions")
            if (s.rawHits >= 20 && s.taps-s.rawHits >= 20) appendLine("${m.label} · physical keys ${s.rawHits}/${s.taps}")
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
