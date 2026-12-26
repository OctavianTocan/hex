package ly.anoma.hex.own

/** An explicit lexicon keeps uncommon names out of inflection rules. Each triple is
 * plain form, simple past and past participle. Ambiguous forms are excluded below. */
internal object EnglishForms {
    private val irregular = """
        arise arose arisen
        awake awoke awoken
        be was been
        bear bore borne
        beat beat beaten
        become became become
        begin began begun
        bend bent bent
        bet bet bet
        bind bound bound
        bite bit bitten
        blow blew blown
        break broke broken
        bring brought brought
        build built built
        buy bought bought
        catch caught caught
        choose chose chosen
        come came come
        cost cost cost
        cut cut cut
        deal dealt dealt
        dig dug dug
        do did done
        draw drew drawn
        drink drank drunk
        drive drove driven
        eat ate eaten
        fall fell fallen
        feed fed fed
        feel felt felt
        fight fought fought
        find found found
        fly flew flown
        forget forgot forgotten
        forgive forgave forgiven
        freeze froze frozen
        get got got
        give gave given
        go went gone
        grow grew grown
        have had had
        hear heard heard
        hide hid hidden
        hit hit hit
        hold held held
        hurt hurt hurt
        keep kept kept
        know knew known
        lead led led
        leave left left
        lend lent lent
        let let let
        lose lost lost
        make made made
        mean meant meant
        meet met met
        mistake mistook mistaken
        pay paid paid
        put put put
        read read read
        ride rode ridden
        ring rang rung
        rise rose risen
        run ran run
        say said said
        see saw seen
        sell sold sold
        send sent sent
        set set set
        shake shook shaken
        shine shone shone
        shoot shot shot
        show showed shown
        shut shut shut
        sing sang sung
        sink sank sunk
        sit sat sat
        sleep slept slept
        speak spoke spoken
        spend spent spent
        stand stood stood
        steal stole stolen
        stick stuck stuck
        swim swam swum
        take took taken
        teach taught taught
        tear tore torn
        tell told told
        think thought thought
        throw threw thrown
        understand understood understood
        wake woke woken
        wear wore worn
        win won won
        write wrote written
    """.trimIndent().lines().map { it.split(' ') }

    private val regular = """
        accept add agree allow answer appear arrive ask believe belong call care change check clean clear close collect
        compare consider contain continue cook count create cry dance decide deliver depend describe develop die discover
        discuss enjoy enter explain expect fail finish fix follow happen hate help hope imagine improve include increase
        invite join jump kill kiss laugh like listen live look love manage matter miss move need notice offer open order
        own pass play point practice prefer prepare press promise provide push reach realize receive remember repeat
        reply report require return save seem share smile sound start stay stop study suggest support talk touch try turn
        type use visit wait walk want wash watch wish work worry
    """.trim().split(Regex("\\s+"))

    private fun third(word: String) = when {
        word == "have" -> "has"
        word == "be" -> "is"
        word.endsWith('y') && word[word.lastIndex - 1] !in "aeiou" -> word.dropLast(1) + "ies"
        word.endsWith("ch") || word.endsWith("sh") || word.last() in "xso" -> word + "es"
        else -> word + "s"
    }
    private fun past(word: String) = when {
        word.endsWith('e') -> word + "d"
        word.endsWith('y') && word[word.lastIndex - 1] !in "aeiou" -> word.dropLast(1) + "ied"
        word == "stop" || word == "prefer" -> word + word.last() + "ed"
        else -> word + "ed"
    }
    val present = (regular + irregular.map { it.first() } - "be").associateWith(::third)
    val plain = present.entries.associate { it.value to it.key }
    val participle = irregular.filter { it[1] != it[2] && it[0] != it[1] && it[1] !in setOf("bore", "showed", "bit") }
        .associate { it[1] to it[2] } + ("were" to "been")
    val infinitive = buildMap {
        putAll(plain)
        for ((word, past, participle) in irregular) {
            if (past != word) put(past, word)
            if (participle != word) put(participle, word)
        }
        for (word in regular) put(past(word), word)
        put("is", "be"); put("are", "be"); put("were", "be")
        // Valid bare verbs or nouns in their own right.
        for (word in listOf("will", "found", "left", "saw", "set", "read", "work", "lost", "bore", "felt", "better")) remove(word)
    }
    val regularized = irregular.filter { it[0] !in setOf("be","get","bear","cost","shine","show","wake","awake","ring","hang","fly","rise","stick") }
        .associate { past(it[0]) to it[1] } - setOf("payed", "lighted", "speeded", "shined", "lied", "flied", "leaded", "singed")
    val plurals = mapOf("childs" to "children", "childrens" to "children", "peoples" to "people",
        "mens" to "men", "womens" to "women", "tooths" to "teeth", "foots" to "feet", "mouses" to "mice",
        "sheeps" to "sheep", "persons" to "people", "geeses" to "geese", "oxes" to "oxen", "mices" to "mice",
        "womans" to "women", "mans" to "men", "gooses" to "geese")
    val comparisons = setOf("better","worse","faster","slower","easier","harder","cheaper","larger","smaller","taller",
        "shorter","longer","older","younger","stronger","weaker","quicker","simpler","safer","happier","higher","lower",
        "wider","closer","nearer","bigger","deeper","hotter","cooler","richer","poorer","newer","sooner","later","healthier")
    val uncountable = setOf("advice","information","equipment","furniture","homework","luggage","research","traffic",
        "weather","evidence","money","music","knowledge","progress","patience","work","water","news","time","bread")
    val countable = setOf("people","students","children","friends","books","cars","hours","minutes","days","years",
        "jobs","questions","problems","things","ideas","messages","times","countries","companies","words","mistakes")
    val prepositions = mapOf("depends of" to "on","depend of" to "on","depending of" to "on","interested on" to "in",
        "responsible of" to "for","similar with" to "to",
        "according with" to "to","afraid from" to "of","instead off" to "of",
        "accused for" to "of",
        "concerned of" to "about","suffer of" to "from","suffers of" to "from")
    val phrases = mapOf("alot" to "a lot", "aswell" to "as well", "atleast" to "at least", "incase" to "in case",
        "eachother" to "each other", "infact" to "in fact", "infront" to "in front", "noone" to "no one",
        "ofcourse" to "of course", "thankyou" to "thank you", "upto" to "up to",
        "inorder" to "in order","everytime" to "every time","abit" to "a bit","alittle" to "a little")
}
