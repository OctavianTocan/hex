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
        accept add agree allow answer appear arrive ask believe belong call care change check clean clear close
        collect compare consider contain continue cook count create cry dance decide deliver depend describe
        develop die discover discuss enjoy enter explain expect fail finish fix follow happen hate help hope
        imagine improve include increase invite join jump kill kiss laugh like listen live look love manage
        matter miss move need notice offer open order own pass play point practice prefer prepare press promise
        provide push reach realize receive remember repeat reply report require return save seem share smile
        sound start stay stop study suggest support talk touch try turn type use visit wait walk want wash watch
        wish work worry achieve act admire admit advise afford apologize apply appreciate argue arrange assume
        attach avoid blame borrow breathe brush cancel cause celebrate chat climb complain complete concern
        connect contact control cover crash cross damage deny design destroy disappear disagree download drop
        earn edit email encourage end escape estimate evaluate examine exist experience face fill focus force
        form gather guess handle hurry ignore import inform insist introduce invent involve land learn lift
        limit link locate lower maintain mark marry measure mention occur organize owe paint plan prevent print
        produce protect pull raise record reduce refuse relax release remain remove repair replace request
        respond review search select separate serve sign solve store surprise thank travel trust upload vote
        warn waste welcome wonder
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
        word in setOf("stop", "prefer", "admit", "chat", "control", "drop", "occur", "plan") -> word + word.last() + "ed"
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
        .associate { past(it[0]) to it[1] } - setOf("payed", "lighted", "speeded", "shined", "lied", "flied", "leaded", "singed", "seed", "wined", "teared")
    val plurals = mapOf("childs" to "children", "childrens" to "children", "peoples" to "people",
        "mens" to "men", "womens" to "women", "tooths" to "teeth", "foots" to "feet", "mouses" to "mice",
        "sheeps" to "sheep", "persons" to "people", "geeses" to "geese", "oxes" to "oxen", "mices" to "mice",
        "womans" to "women", "mans" to "men", "gooses" to "geese")
    val singularToPlural = mapOf("person" to "people", "child" to "children", "man" to "men", "woman" to "women",
        "country" to "countries", "company" to "companies", "city" to "cities", "family" to "families",
        "study" to "studies", "story" to "stories", "activity" to "activities", "class" to "classes",
        "box" to "boxes", "life" to "lives", "leaf" to "leaves", "knife" to "knives", "foot" to "feet",
        "opportunity" to "opportunities", "ability" to "abilities", "party" to "parties", "beach" to "beaches",
        "mouse" to "mice", "tooth" to "teeth", "university" to "universities") +
        """
        problem student teacher friend book car question job year day week month hour minute second idea event
        word message mistake subject risk example language reason thing room phone keyboard animal issue
        employee parent way chair name song test letter page paragraph member system sentence kind type form
        road garden building school lesson hospital meeting result error decision service relationship payment
        button device computer machine picture photo app screen program website document article file report
        change plan project detail comment answer game team group hotel restaurant park tree mountain river town
        village part amount number course goal effect advantage disadvantage benefit rule exam worker doctor
        customer user fact point skill airport ticket bag desk station door train table window
    """.trim()
            .split(Regex("\\s+")).associateWith { it + "s" }
    val singular = singularToPlural.entries.associate { it.value to it.key }
    val pluralSubjects = singularToPlural.values.toSet() + setOf("children", "students", "people", "men", "women")
    val massNouns = setOf("informations", "equipments", "furnitures", "homeworks", "luggages", "knowledges", "feedbacks")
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

    // Keep spelling checks conservative. Never derive new words by fuzzy matching a name.
    val spelling = ly.anoma.hex.typing.englishFixes.filterKeys { it.length >= 3 } + """
        accommodation accomodation acommodation
        achieve acheive acheeve
        across accross
        actually actualy actaully
        address adress addres
        aggressive agressive
        almost allmost
        although althought
        always alwayes allways
        answer anwser anwer
        apparently apparantly aparently
        argument arguement
        attention atention
        available avalable avaiable availible avaliable availiable
        beautiful beautifull beatiful beutiful
        because becuase becouse becuse becasue becaus
        beginning begining beggining
        believe beleive belive
        business buisness bussiness busines buisiness bussines
        change chnage chage
        children childern
        choose chooose
        colleague collegue
        comfortable comforable
        coming comming
        communication comunication communciation
        community comunity
        company compnay
        completely completly
        conclusion conclution
        conscious concious
        convenient convienient convient
        correction corection
        country contry
        definitely definitly definately definetly
        description discription
        detailed datailed
        development developement devlopment
        difference diference diffrence
        different diffrent diferent differnt
        difficult dificult diffcult
        disappear dissapear disapear
        disappointed dissapointed disapointed
        education educaton
        efficient efficiant
        embarrass embarass embarras
        environment enviroment enviornment enviromentt
        especially especialy especally especailly
        example exapmle exampl
        excellent excelent exellent
        exercise excercise exersize exersice
        experience experiance experince
        explanation explaination
        familiar familar
        family familly
        favorite favortie
        finally finaly finnaly
        foreign foriegn
        forty fourty
        forward foward
        friend freind frend
        government goverment governement
        grammar grammer gramar
        great graet
        guarantee guarentee garantee
        happened happend
        helpful helpfull
        immediately imediately immediatly
        important importent imporant importat
        independent independant
        information infomation informaton imformation
        interesting intresting intersting interresting
        internet interent
        invitation invitaion
        knowledge knowlege knowledege knowladge knowledg knowleage knowedge
        language langauge languge
        learning lerning
        length lenght
        library libary
        life lfie
        literature litterature literatuer
        little litle littel
        maintenance maintainance maintenence
        message mesage messege
        necessary neccessary necesary neccesary neccessery neccesery
        nowadays nowdays nowadayes
        occasion occassion ocasion
        occurred occured
        opinion oppinion
        opportunity oportunity oppertunity
        organization orginization
        original orginal
        other ohter
        particular particuler
        people peple peole poeple pepole peopel poepel
        performance performence
        perhaps prehaps
        possible posible possiable
        preparation preperation
        probably probaly proably probabaly
        process proccess
        professional proffesional profesional
        pronunciation pronounciation
        public pubilc
        quite qutie
        reading readding
        really reallly
        receive recieve receve
        received recieved receved
        receiving recieving receving
        receives recieves
        believed beleived
        believing beleiving
        achieved acheived
        achieving acheiving
        occurring occuring
        referred refered
        referring refering
        recommended reccomended recomended
        getting geting
        running runing
        stopped stoped
        tried tryed
        written writen
        happening happenning
        needed neded
        decided desided
        recommend recomend reccommend reccomend
        relevant relevent
        remember remeber rember
        responsible responsable
        restaurant restaraunt resturant
        schedule schedual
        science scince sceince
        sentence sentance sentense
        separate seperate
        should shoud shuold
        similar similiar simular
        society socity
        something somthing sometihng
        sometimes somtimes
        special speical
        student studnet studen
        studying studing
        successful successfull succesful succesfull
        surprise suprise
        surprised suprised
        technology tecnology techonology
        therefore therfore
        things thigns
        think tihnk thnik
        though thogh
        thought thougt thoght
        throughout throuhout
        together toghether togehter
        tomorrow tommorrow tommorow tomorow
        truly truely
        understand understad undestand
        unfortunately unfortunatly unfortuntly unfortunetly
        university univeristy unversity universty
        until untill
        usually usualy usally
        vegetable vegtable
        which whitch wich
        without wihtout withuot
        world wolrd wrold
        would woud wuold
        writing writting writeing
        years yaers
        you yuo
    """.trimIndent().lines().flatMap { row ->
        val parts = row.split(' ')
        parts.drop(1).map { it to parts.first() }
    }.toMap()
}
