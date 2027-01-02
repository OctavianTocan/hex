package ly.anoma.hex.speech

import android.content.Context
import java.text.Normalizer
import java.util.Locale
import ly.anoma.hex.typing.TypingPreferences

/** Ready-made word lists somebody can switch on, as many at once as they like (assets/packs/packs.tsv, made and checked by
 * scripts/own/packs.py). A pack spells its words as they are written and knows what a speech model makes of them. The
 * person's own words, replacements and learned fixes always win, and a word that is ordinary speech too is only changed
 * where its pack's subject is being talked about. */
internal object VocabularyPacks {
    private const val MOST = 6
    private const val REACH = 25
    private const val KEY = "packs"
    private val TOKEN = Regex("[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}]*(?:['’][\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}]*)*")

    /** Web and mail addresses, which stay as they are. */
    private val ADDRESS = Regex("\\S*(?:://|@)\\S*|www\\.\\S+", RegexOption.IGNORE_CASE)

    /** [asks]: how many of the pack's [near] words have to be around, 0 for none. */
    class Rule(val key: String, val written: String, val asks: Int)
    class Pack(val id: String, val lang: String, val group: String, val name: String, val near: Set<String>, val terms: List<String>, val rules: List<Rule>) {
        fun speaks(language: String) = lang == "*" || lang == language
    }

    fun parse(lines: Sequence<String>): List<Pack> {
        val out = ArrayList<Pack>()
        var head: List<String>? = null
        var near = emptySet<String>(); var terms = emptyList<String>(); var rules = ArrayList<Rule>()
        fun close() { head?.let { out += Pack(it[1], it[2], it[3], it[4], near, terms, rules) } }
        for (line in lines) {
            val part = line.split('\t')
            when {
                line.startsWith("#") || line.isBlank() -> Unit
                part[0] == "P" -> { close(); head = part; near = emptySet(); terms = emptyList(); rules = ArrayList() }
                part[0] == "N" -> near = part[1].split(' ').toSet()
                part[0] == "T" -> terms = part.drop(1)
                else -> rules += Rule(part[0], part[1], part[2].toInt())
            }
        }
        close()
        return out
    }

    @Volatile private var read: List<Pack>? = null
    /** Half a megabyte of text, read the first time somebody needs it. */
    fun all(context: Context): List<Pack> = read ?: synchronized(this) {
        read ?: context.applicationContext.assets.open("packs/packs.tsv").bufferedReader().useLines(::parse).also { read = it }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("speech", Context.MODE_PRIVATE)
    /** Ids only. One that a later version no longer has is kept and does nothing. */
    fun chosen(context: Context): Set<String> = prefs(context).getString(KEY, null)?.split(',')?.filter { it.isNotEmpty() }?.toSet().orEmpty()
    fun choose(context: Context, ids: Set<String>) {
        prefs(context).edit().putString(KEY, ids.sorted().joinToString(",")).apply()
        // The keyboard reads its extra words again when this changes, as after an import.
        val typing = context.getSharedPreferences("typing", Context.MODE_PRIVATE)
        typing.edit().putInt(TypingPreferences.IMPORTED_WORDS, typing.getInt(TypingPreferences.IMPORTED_WORDS, 0) + 1).apply()
    }

    /** Merge already-distinct per-index attribution, preserving primary order
     * and the original twelve-ID/group boundary. No word text is retained. */
    fun mergeSources(primary:List<String>,secondary:List<String>):List<String> {
        if(secondary.isEmpty()||primary.size>=12)return primary
        if(primary.isEmpty())return secondary
        var combined:ArrayList<String>?=null
        for(id in secondary){
            if(id in (combined?:primary))continue
            val out=combined?:ArrayList<String>(12).also{it.addAll(primary);combined=it}
            out.add(id)
            if(out.size==12)break
        }
        return combined?:primary
    }

    /** A separate, language-specific suggestion index, never the trusted personal dictionary. A multi-word technical
     * term does not make every one of its fragments a protected spelling. Build on the dictionary worker. */
    class TypingLookup(val terms:TypingTerms,val cacheHit:Boolean)
    /** Same selection/language cache, now returning whether the actual index
     * was retrieved or built. No personal word or editor identity is a key. */
    class TypingIndexCache {
        private var choice:Set<String> = emptySet()
        private val indexes=HashMap<String,TypingTerms>()
        fun lookup(selected:Set<String>,language:String,build:()->TypingTerms):TypingLookup {
            if(selected!=choice){indexes.clear();choice=selected}
            indexes[language]?.let{return TypingLookup(it,true)}
            val terms=build();indexes[language]=terms
            return TypingLookup(terms,false)
        }
    }
    private val typingIndexes=TypingIndexCache()
    @Synchronized fun typing(context: Context, language: String, known: (String)->Boolean): TypingLookup {
        val selected=chosen(context)
        // Reloading after one personally learned word must not rebuild thousands of unrelated pack entries.
        // The known predicate is the bundled (immutable) language model, never the personal dictionary.
        return typingIndexes.lookup(selected,language){TypingTerms(if(selected.isEmpty())emptyList()else all(context).filter { it.id in selected && it.speaks(language) }, known)}
    }

    /** Ordinary corrections do not compete with thousands of effectively user-owned pack entries. A specific prefix
     * can offer a technical term, more strongly when the preceding text names that subject. No pack term is made
     * an automatic typing replacement; an explicitly saved personal word still takes precedence. */
    class TypingTerms(packs: List<Pack>, known: (String)->Boolean = { false }) {
        private class Term(val text:String,val near:Set<String>,val packId:String)
        /** Only immutable shipped pack IDs/categories; term text and surrounding text never enter evidence. */
        data class PrefixEvidence(val counts: Map<String,Long>)
        data class Offer(val text:String,val contextHits:Int,val prefixLength:Int) {
            /** A relevant exact completion may compete in the strip, never as an autocorrection.
             * Long literal prefixes provide weaker evidence without subject context. Personal completions
             * and the chosen decoder fix retain their existing priority. */
            fun priority(personalCompletion:Boolean):Double = when {
                personalCompletion -> 0.0
                contextHits>0 -> (2.5+contextHits.coerceAtMost(3)*.75 + if(prefixLength>=6) .5 else 0.0).coerceAtMost(5.25)
                prefixLength>=8 -> 1.0
                else -> 0.0
            }
        }
        private val shippedIds=packs.associate { it.id to Normalizer.normalize(it.group.lowercase(Locale.ROOT),Normalizer.Form.NFD).replace(Regex("\\p{M}+"),"").replace(Regex("[^a-z0-9_]+"),"_").trim('_') }
        private val entries = java.util.TreeMap<String,MutableList<Term>>()
        private val indexedPacks=HashMap<String,Int>()
        init {
            for(pack in packs.sortedBy { it.id }) for(term in pack.terms){
                // Do not split technical phrases, identifiers with punctuation, or hyphenated words into unrelated words.
                if(term.length !in 3..32 || !term.first().isLetter() || !term.last().isLetter() ||
                    term.any { !it.isLetter() && it!='\'' }) continue
                val lower=key(term)
                if(known(lower))continue
                val list=entries.getOrPut(lower){ArrayList()}
                if(list.none{it.packId==pack.id})indexedPacks[pack.id]=(indexedPacks[pack.id]?:0)+1
                list.add(Term(term,pack.near,pack.id))
            }
        }
        val size get()=entries.size
        private val safeTag=Regex("[a-z0-9_]{1,48}")
        fun sourceGroups(term:String):List<String> = groupsForSources(sourcePacks(term))
        /** Reuse already resolved per-index membership. Group attribution must
         * still be based on that index's first twelve distinct source IDs. */
        fun groupsForSources(ids:List<String>):List<String> {
            if(ids.isEmpty())return emptyList()
            var groups:ArrayList<String>?=null
            for(id in ids){
                val group=shippedIds[id]?:continue
                if(!safeTag.matches(group))continue
                val out=groups?:ArrayList<String>(ids.size).also{groups=it}
                if(group !in out)out.add(group)
            }
            return groups?:emptyList()
        }
        fun indexEvidence():Map<String,Long> = buildMap {
            put("compatiblePacks",shippedIds.size.toLong());put("indexedPacks",indexedPacks.size.toLong())
            for((id,count)in indexedPacks)if(safeTag.matches(id))put("pack_${id}_indexed",count.toLong())
        }
        /** Fixed pack IDs for an actually displayed pack term. Multiple packs can contain it;
         * attribution is membership, never a guess at which subject caused a correction. */
        fun sourcePacks(term:String):List<String> {
            val matching=entries[key(term)]?:return emptyList()
            var sources:ArrayList<String>?=null
            for(entry in matching){
                if(!entry.text.equals(term,true))continue
                val out=sources?:ArrayList<String>(minOf(12,matching.size)).also{sources=it}
                if(entry.packId in out)continue
                out.add(entry.packId)
                if(out.size==12)break
            }
            return sources?:emptyList()
        }
        private fun around(context:String):Set<String>{
            // Same normalized words, without making a joined string only to
            // split it apart again. Preserve the empty-key case of split.
            val words=HashSet<String>()
            val matcher=TOKEN.toPattern().matcher(context.takeLast(250))
            while(matcher.find())words.add(normalized(matcher.group()))
            if(words.isEmpty())words.add("")
            return words
        }
        /** The old sort order, strictly better only; equal ranks retain the
         * earlier entry from the same ordered index. */
        private fun better(text:String,score:Int,other:String?,otherScore:Int):Boolean=when{
            other==null -> true
            score!=otherScore -> score>otherScore
            text.length!=other.length -> text.length<other.length
            else -> text.lowercase(Locale.ROOT)<other.lowercase(Locale.ROOT)
        }
        fun completions(prefix:String,context:String):List<String> = offers(prefix,context).map { it.text }
        fun offers(prefix:String,context:String,evidence:((PrefixEvidence)->Unit)?=null):List<Offer>{
            if(evidence==null&&entries.isEmpty())return emptyList()
            val p=key(prefix)
            val observed=if(evidence!=null)LinkedHashMap<String,Long>()else null
            fun count(name:String,n:Long=1){if(observed!=null)observed[name]=(observed[name]?:0)+n}
            fun grouped(id:String,stage:String){
                if(observed==null||!safeTag.matches(id))return
                count("pack_${id}_$stage")
                shippedIds[id]?.takeIf(safeTag::matches)?.let{count("group_${it}_$stage")}
            }
            fun done(result:List<Offer>):List<Offer>{
                if(observed!=null){
                    count("indexedTerms",entries.size.toLong());count("compatiblePacks",shippedIds.size.toLong())
                    count("indexedPacks",indexedPacks.size.toLong());count("prefixLengthBucket",p.length.coerceAtMost(8).toLong())
                    count("queryEligible",if(entries.isNotEmpty()&&p.length>=4&&!p.contains(' '))1 else 0)
                    count("offered",result.size.toLong())
                    for(offer in result)for(id in sourcePacks(offer.text))grouped(id,"offered")
                    evidence?.invoke(PrefixEvidence(observed))
                }
                return result
            }
            if(entries.isEmpty()||p.length<4||p.contains(' '))return done(emptyList())
            var contextWords:Set<String>?=null
            var first:String?=null;var firstScore=0
            var second:String?=null;var secondScore=0
            var eligible=0
            // No match means no surrounding-text tokenization. Never cache the
            // editor's context in this shared, language-specific index.
            for((lower,terms) in entries.tailMap(p,false)){
                if(!lower.startsWith(p))break
                if(observed!=null) { count("prefixMatches");for(id in terms.map{it.packId}.distinct())grouped(id,"matched") }
                val near=contextWords?:around(context).also{contextWords=it}
                var text:String?=null;var score=-1
                // Membership evidence counts the actual per-pack context qualification, separately from the winning spelling.
                val qualified=if(observed!=null)HashSet<String>()else null
                for(one in terms){
                    val hit=near.count{it in one.near}
                    if(qualified!=null&&(hit>0||p.length>=6))qualified.add(one.packId)
                    val previous=text
                    if(hit>score||hit==score&&(previous==null||one.text<previous)){
                        text=one.text;score=hit
                    }
                }
                val best=text?:continue
                if(score==0&&p.length<6){count("contextRejected");continue}
                if(observed!=null){count("qualified");if(score>0)count("contextSupported");qualified?.forEach{grouped(it,"qualified")}}
                if(better(best,score,first,firstScore)){
                    second=first;secondScore=firstScore
                    first=best;firstScore=score
                }else if(better(best,score,second,secondScore)){
                    second=best;secondScore=score
                }
                if(++eligible>=96){count("scanCapped");break}
            }
            if(first==null)return done(emptyList())
            return done(listOfNotNull(first?.let{Offer(it,firstScore,p.length)},second?.let{Offer(it,secondScore,p.length)}))
        }
    }

    private var made: Index? = null
    private var madeOf: Set<String> = emptySet()
    /** The chosen packs ready to be used, or null when there is none. The same one until the choice changes. */
    @Synchronized fun index(context: Context): Index? {
        val chosen = chosen(context)
        if (chosen.isEmpty()) return null
        if (made == null || chosen != madeOf) { made = Index(all(context).filter { it.id in chosen }); madeOf = chosen }
        return made
    }

    private class Need(val near: Set<String>, val least: Int)
    private class Token(val start: Int, val end: Int, val key: String)
    private fun normalized(word: String) = Normalizer.normalize(word.lowercase(Locale.ROOT), Normalizer.Form.NFC).replace('’', '\'')
    private fun tokens(text:String):List<Token>{
        val matcher=TOKEN.toPattern().matcher(text)
        val out=ArrayList<Token>()
        while(matcher.find())out.add(Token(matcher.start(),matcher.end(),normalized(matcher.group())))
        return out
    }
    fun key(text: String):String {
        // A key needs words only, not the ranges used by the dictation rewrite.
        val matcher=TOKEN.toPattern().matcher(text)
        if(!matcher.find())return ""
        val first=normalized(matcher.group())
        if(!matcher.find())return first
        val out=StringBuilder(first)
        do { out.append(' ').append(normalized(matcher.group())) } while(matcher.find())
        return out.toString()
    }

    /** Packs merged. Several may want the same words: the one whose subject is around wins, and where that doesn't settle it
     * nothing is changed. */
    class Index(packs: List<Pack>) {
        private class Rules(val entries:Map<String,Map<String,List<Need>>>,val starts:Set<String>)
        private val byLanguage = HashMap<String, Rules>()
        private val packs = packs.toList()

        private fun rules(language: String) = synchronized(byLanguage) {
            byLanguage.getOrPut(language) {
                val out = HashMap<String, HashMap<String, ArrayList<Need>>>()
                // As a pack for just this language writes a word, one for all of them leaves it: "omeprazol" is right in Spanish.
                val right = packs.filter { it.lang == language }.flatMapTo(HashSet()) { pack -> pack.terms.map(::key) + pack.rules.map { key(it.written) } }
                for (pack in packs) if (pack.speaks(language)) for (rule in pack.rules) if (pack.lang == language || rule.key !in right)
                    out.getOrPut(rule.key) { HashMap() }.getOrPut(rule.written) { ArrayList() } += Need(pack.near, rule.asks)
                Rules(out,out.keys.mapTo(HashSet()){it.substringBefore(' ')})
            }
        }

        private fun pick(found: Map<String, List<Need>>?, around: Set<String>): String? {
            if (found == null) return null
            var best = 0; var close: String? = null; var tied = false
            var sure: String? = null; var several = false
            for ((written, needs) in found) {
                // Never combine unrelated topic words from several packs to satisfy one pack's requirement.
                // Every rule must independently see its own minimum contextual evidence.
                val score=needs.maxOfOrNull { need -> around.count { it in need.near }.let{if(it>=need.least)it else 0} }?:0
                if (score > 0) {
                    if (score > best) { best = score; close = written; tied = false } else if (score == best) tied = true
                } else if (needs.any { it.least == 0 }) { several = sure != null; if (sure == null) sure = written }
            }
            return if (close != null) close.takeUnless { tied } else sure.takeUnless { several }
        }

        /** [own]: keys ([key]) of what the person listed or wrote as a replacement. Nothing in a pack touches those. A word that was put right
         * can be the subject another one asks for, so it goes on until nothing changes. */
        fun apply(text: String, language: String, own: Set<String> = emptySet()): String {
            var now = text
            // Protection can itself consume a longer phrase even when it
            // has no pack rule. Keep those starting tokens for this call.
            val ownStarts=if(own.isEmpty())emptySet()else own.mapTo(HashSet()){it.substringBefore(' ')}
            repeat(MOST) { val next = once(now, language, own, ownStarts); if (next == now) return now; now = next }
            return now
        }
        private fun once(text: String, language: String, own: Set<String>, ownStarts:Set<String>): String {
            val languageRules=rules(language)
            val rules=languageRules.entries
            if (rules.isEmpty() || text.isBlank()) return text
            val tokens = tokens(text)
            val addresses = ADDRESS.findAll(text).map { it.range }.toList()
            val out = StringBuilder(text.length)
            val phrase=StringBuilder()
            val lengths=IntArray(MOST+1)
            var copied = 0
            var i = 0
            while (i < tokens.size) {
                // No exact rule or explicitly owned phrase can begin here.
                // A single possessive token may still match the old stem
                // rule, so include its stem when checking the first word.
                val first=tokens[i].key
                if(first !in languageRules.starts&&first !in ownStarts&&
                    !(first.endsWith("'s")&&first.removeSuffix("'s") in languageRules.starts)){
                    i++;continue
                }
                var taken = 1
                // A failed gap makes every longer candidate ineligible. Walk
                // the contiguous joining run once, and build the same space-
                // joined keys in a reusable buffer instead of rejoining them.
                val limit=minOf(MOST,tokens.size-i)
                var run=1
                while(run<limit&&joined(text,tokens[i+run-1].end,tokens[i+run].start))run++
                if(run>1){
                    phrase.setLength(0)
                    for(k in 0 until run){
                        if(k>0)phrase.append(' ')
                        phrase.append(tokens[i+k].key);lengths[k+1]=phrase.length
                    }
                }
                for(n in run downTo 1){
                    if (addresses.any { tokens[i].start <= it.last && tokens[i + n - 1].end > it.first }) continue
                    val said=if(n==1)first else phrase.substring(0,lengths[n])
                    if (own.isNotEmpty() && said in own) { taken = n; break }
                    val stem = said.removeSuffix("'s").takeIf { it.length < said.length }
                    val exact = rules[said]
                    val other = if (stem != null) rules[stem] else null
                    if (exact == null && other == null) continue
                    val around = HashSet<String>()
                    for (k in maxOf(0, i - REACH) until i) around += tokens[k].key
                    for (k in i + n until minOf(tokens.size, i + n + REACH)) around += tokens[k].key
                    val whole = pick(exact, around)
                    val written = whole ?: pick(other, around) ?: continue
                    if (own.isNotEmpty() && key(written) in own) { taken = n; break }
                    val start = tokens[i].start; val end = tokens[i + n - 1].end
                    val tail = if (whole == null) text.substring(end - 2, end) else ""
                    taken = n
                    if (text.substring(start, end).replace('’', '\'') == written + tail.replace('’', '\'')) break
                    // A small word at the start of a sentence keeps its capital; "iPhone" and "npm install" stay as they are written.
                    val shown = if (text[start].isUpperCase() && written[0].isLowerCase() && written.drop(1).none { it.isUpperCase() })
                        written.replaceFirstChar { it.titlecase(Locale.ROOT) } else written
                    out.append(text, copied, start).append(shown).append(tail)
                    copied = end
                    break
                }
                i += taken
            }
            return if (copied == 0) text else out.append(text, copied, text.length).toString()
        }
        private fun joined(text: String, from: Int, to: Int): Boolean {
            if(to==from+1&&text[from]=='.')return true
            var a=from;var b=to
            while(a<b&&(text[a]==' '||text[a]=='\t'))a++
            while(b>a&&(text[b-1]==' '||text[b-1]=='\t'))b--
            return a==b||b==a+1&&text[a]=='-'
        }
    }

    /** What the person decided themselves, as [Index.apply] wants it. */
    fun own(terms: List<String>, replacements: List<WordReplacement>, fixes: List<DictationFix>): Set<String> = buildSet {
        terms.forEach { add(key(it)) }
        replacements.forEach { add(key(it.heard)); add(key(it.write)) }
        fixes.forEach { add(key(it.heard)); add(key(it.meant)) }
        remove("")
    }
}
