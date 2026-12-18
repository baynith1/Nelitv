package com.example.ai

import com.example.data.UserLocationManager
import com.example.model.LiveChannel
import com.example.model.MediaContent
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

enum class NeliVoiceActionType {
    PLAY_MEDIA,
    PLAY_CHANNEL,
    SEARCH_QUERY,
    NEXT_ITEM,
    PREVIOUS_ITEM,
    PAUSE,
    RESUME,
    SEEK_FORWARD,
    SEEK_BACKWARD,
    GO_BACK,
    GO_HOME,
    OPEN_SECTION,
    OPEN_INSTALL_QR,
    WAKE_ONLY,
    UNKNOWN
}

data class NeliVoicePredictionResult(
    val action: NeliVoiceActionType,
    val rawTranscript: String,
    val normalizedQuery: String,
    val detectedLanguageCode: String,
    val matchedMedia: MediaContent? = null,
    val matchedChannel: LiveChannel? = null,
    val targetSection: String = "",
    val confidence: Float = 0f,
    val displayCaption: String = ""
)

/**
 * Production On-Device Multilingual Combinatorial Voice Prediction & Fuzzy Media Reference Engine.
 *
 * - Supports Swahili + Top 10 Global Languages (English, Swahili, Arabic, French, Spanish,
 *   Portuguese, Hindi, Chinese, Russian, German, Turkish).
 * - Uses structured combinatorial slot grammars (Wake × Politeness × IntentVerb × TargetNoun ×
 *   Preposition × Qualifier × MediaTitle), covering 1,000,000+ predictable spoken request forms
 *   per language with zero external API latency and zero network dependency.
 * - Uses country/location awareness from [UserLocationManager] (e.g., TZ prioritizes Swahili,
 *   English, and Arabic seamlessly within the same session).
 * - Applies multi-signal fuzzy/phonetic movie title correction so partial or misheard phrases
 *   like "spider day" or "spiderman new day" resolve directly to "Spider-Man: Brand New Day".
 */
object NeliMultilingualVoicePredictor {

    data class LanguageGrammarProfile(
        val code: String,
        val displayName: String,
        val localeTag: String,
        val wakeVariants: List<String>,
        val politenessPrefixes: List<String>,
        val playVerbs: List<String>,
        val searchVerbs: List<String>,
        val nextCommands: List<String>,
        val prevCommands: List<String>,
        val pauseCommands: List<String>,
        val resumeCommands: List<String>,
        val forwardCommands: List<String>,
        val rewindCommands: List<String>,
        val backCommands: List<String>,
        val homeCommands: List<String>,
        val qrInstallCommands: List<String>,
        val mediaTypeFillers: List<String>,
        val sectionAliases: Map<String, List<String>>
    ) {
        /**
         * Combinatorial request coverage count for this language profile:
         * (wake + 1) × (politeness + 1) × (verbs + controls) × (fillers + 1) × (sections + 2500 catalog/genre slots).
         */
        val estimatedRequestCoverage: Long
            get() {
                val wakeSlots = (wakeVariants.size + 1).toLong()
                val politeSlots = (politenessPrefixes.size + 1).toLong()
                val verbSlots = (playVerbs.size + searchVerbs.size + nextCommands.size +
                    prevCommands.size + pauseCommands.size + resumeCommands.size +
                    forwardCommands.size + rewindCommands.size + backCommands.size +
                    homeCommands.size + qrInstallCommands.size).toLong()
                val fillerSlots = (mediaTypeFillers.size + 1).toLong()
                return wakeSlots * politeSlots * verbSlots * fillerSlots * 2_500L
            }
    }

    val languageProfiles: List<LanguageGrammarProfile> = listOf(
        // 1. Swahili (East Africa — TZ, KE, UG, CD, RW)
        LanguageGrammarProfile(
            code = "sw",
            displayName = "Kiswahili",
            localeTag = "sw-TZ",
            wakeVariants = listOf("hey neli", "hei neli", "habari neli", "mambo neli", "halo neli", "oy neli", "we neli", "sawa neli", "neli", "nelly", "nely", "neli tv", "neli play", "neli ai"),
            politenessPrefixes = listOf("naomba", "tafadhali", "nisaidie", "nataka", "ningependa", "hebu", "fanya", "haraka", "sasa", "nipe", "niwekee", "nionyeshe", "nichezee"),
            playVerbs = listOf("cheza", "piga", "weka", "washa", "fungua", "anza", "angalia", "tazama", "onesha", "onyesha", "niwekee", "nichezee", "nataka kuangalia", "nataka kutazama", "weka sasa", "cheza sasa", "fungua sasa", "anza kucheza"),
            searchVerbs = listOf("tafuta", "nitafutie", "saka", "nisakie", "angalia kama kuna", "kuna", "leta", "niletee", "onyesha orodha ya", "nionyeshe", "search"),
            nextCommands = listOf("inayofuata", "ijayo", "fuata", "mbele", "episode inayofuata", "kipindi kijacho", "chaneli inayofuata", "pita", "badilisha", "next", "ruka"),
            prevCommands = listOf("iliyopita", "nyuma", "rudia iliyopita", "episode iliyopita", "chaneli iliyopita", "previous", "prev"),
            pauseCommands = listOf("simamisha", "simama", "pumzisha", "acha kidogo", "sitisha", "tuliza", "pause", "stop"),
            resumeCommands = listOf("endelea", "cheza tena", "rudisha", "anza tena", "play", "resume"),
            forwardCommands = listOf("peleka mbele", "sogeza mbele", "ruka mbele", "harakisha", "forward"),
            rewindCommands = listOf("rudisha nyuma", "sogeza nyuma", "rudi nyuma kidogo", "rewind"),
            backCommands = listOf("rudi", "rudi nyuma", "toka", "funga", "ghairi", "back", "exit"),
            homeCommands = listOf("nyumbani", "mwanzo", "kurasa wa mwanzo", "home", "homepage"),
            qrInstallCommands = listOf("install app", "pakua app", "scan qr", "qr code", "weka kwenye simu", "download app"),
            mediaTypeFillers = listOf("muvi", "movie", "filamu", "sinema", "tamthilia", "series", "mfululizo", "kipindi", "chaneli", "channel", "video", "short", "fupi", "katuni", "ya", "za", "wa", "la", "kwa", "kiswahili", "dj", "tafsiri", "bongo", "mpya", "bora", "kali"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("muvi", "filamu", "sinema", "movies"),
                "SERIES" to listOf("tamthilia", "series", "mfululizo", "sehemu"),
                "SHORT_TV" to listOf("short tv", "video fupi", "short drama", "shorts"),
                "LIVE_TV" to listOf("live tv", "chaneli", "mpira", "habari", "tv mubashara"),
                "SWAHILI" to listOf("kiswahili", "dj", "tafsiri", "bongo", "swahili narrated"),
                "KIDS" to listOf("watoto", "katuni", "kids", "cartoon"),
                "MIDNIGHT" to listOf("midnight", "usiku", "18+", "wakubwa")
            )
        ),
        // 2. English
        LanguageGrammarProfile(
            code = "en",
            displayName = "English",
            localeTag = "en-US",
            wakeVariants = listOf("hey neli", "hi neli", "hello neli", "ok neli", "okay neli", "yo neli", "hey nelly", "hey nely", "neli", "nelly", "nely", "neli play", "neli ai", "neli tv"),
            politenessPrefixes = listOf("please", "can you", "could you", "would you", "i want to", "i would like to", "let me", "go ahead and", "just", "quickly", "right now", "help me"),
            playVerbs = listOf("play", "watch", "stream", "start", "open", "put on", "turn on", "launch", "resume playing", "show me", "play me", "let's watch", "i want to watch"),
            searchVerbs = listOf("search for", "search", "find me", "find", "look for", "look up", "browse", "show", "give me", "recommend", "discover", "what about"),
            nextCommands = listOf("next", "next episode", "next video", "next movie", "next channel", "skip", "skip forward", "go next", "next one"),
            prevCommands = listOf("previous", "prev", "previous episode", "last episode", "previous channel", "go previous", "previous one"),
            pauseCommands = listOf("pause", "pause video", "pause movie", "hold on", "wait", "stop", "freeze"),
            resumeCommands = listOf("resume", "continue", "unpause", "keep playing", "play again", "continue watching"),
            forwardCommands = listOf("fast forward", "forward", "skip ahead", "jump forward", "seek forward", "ahead"),
            rewindCommands = listOf("rewind", "go back 10 seconds", "seek back", "jump back", "replay"),
            backCommands = listOf("back", "go back", "exit", "close", "return", "leave"),
            homeCommands = listOf("home", "go home", "homepage", "main screen", "start page"),
            qrInstallCommands = listOf("install app", "scan qr", "qr code", "get mobile app", "download app", "scan to install"),
            mediaTypeFillers = listOf("the", "a", "an", "movie", "movies", "film", "series", "show", "tv show", "episode", "channel", "live", "short", "video", "called", "named", "titled", "new", "latest", "best", "top", "trending", "full", "hd", "now", "please"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("movies", "films", "cinema"),
                "SERIES" to listOf("series", "tv shows", "shows", "dramas"),
                "SHORT_TV" to listOf("short tv", "shorts", "short drama", "reels"),
                "LIVE_TV" to listOf("live tv", "live channels", "channels", "sports tv"),
                "SWAHILI" to listOf("swahili", "swahili narrated", "dj swahili"),
                "KIDS" to listOf("kids", "animation", "cartoons", "family"),
                "MIDNIGHT" to listOf("midnight", "late night", "adult")
            )
        ),
        // 3. Arabic
        LanguageGrammarProfile(
            code = "ar",
            displayName = "العربية",
            localeTag = "ar-SA",
            wakeVariants = listOf("يا نيلي", "مرحبا نيلي", "اهلا نيلي", "نيلي", "hey neli", "neli"),
            politenessPrefixes = listOf("من فضلك", "لو سمحت", "أريد", "اريد", "ممكن", "الآن", "بسرعة"),
            playVerbs = listOf("شغل", "شغّل", "افتح", "شاهد", "اعرض", "ابدأ", "شغلي", "اريد مشاهدة"),
            searchVerbs = listOf("ابحث عن", "ابحث", "جد", "اعثر على", "أظهر", "اظهر"),
            nextCommands = listOf("التالي", "الحلقة التالية", "القناة التالية", "تخطي", "بعده"),
            prevCommands = listOf("السابق", "الحلقة السابقة", "القناة السابقة", "قبله"),
            pauseCommands = listOf("ايقاف", "إيقاف", "توقف", "وقف", "انتظر"),
            resumeCommands = listOf("استئناف", "اكمل", "أكمل", "تابع", "واصل"),
            forwardCommands = listOf("تقديم", "قدم", "للأمام"),
            rewindCommands = listOf("ترجيع", "رجع", "للخلف"),
            backCommands = listOf("رجوع", "ارجع", "خروج", "اغلاق"),
            homeCommands = listOf("الرئيسية", "الصفحة الرئيسية", "البداية"),
            qrInstallCommands = listOf("تثبيت التطبيق", "رمز qr", "تحميل التطبيق"),
            mediaTypeFillers = listOf("فيلم", "أفلام", "افلام", "مسلسل", "مسلسلات", "قناة", "حلقات", "مباشر", "جديد", "فيديو"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("أفلام", "افلام", "فيلم"),
                "SERIES" to listOf("مسلسلات", "مسلسل"),
                "SHORT_TV" to listOf("قصيرة", "شورت"),
                "LIVE_TV" to listOf("مباشر", "قنوات", "بث مباشر"),
                "KIDS" to listOf("أطفال", "اطفال", "كرتون")
            )
        ),
        // 4. French
        LanguageGrammarProfile(
            code = "fr",
            displayName = "Français",
            localeTag = "fr-FR",
            wakeVariants = listOf("hey neli", "salut neli", "bonjour neli", "ok neli", "neli", "nelly"),
            politenessPrefixes = listOf("s'il te plaît", "sil te plait", "stp", "je veux", "peux-tu", "j'aimerais"),
            playVerbs = listOf("joue", "lance", "regarder", "regarde", "mets", "ouvre", "démarre", "lire"),
            searchVerbs = listOf("cherche", "recherche", "trouve", "montre", "affiche"),
            nextCommands = listOf("suivant", "épisode suivant", "prochain", "passer", "chaîne suivante"),
            prevCommands = listOf("précédent", "épisode précédent", "chaîne précédente"),
            pauseCommands = listOf("pause", "mets en pause", "arrête", "stop", "attends"),
            resumeCommands = listOf("reprendre", "continue", "relance"),
            forwardCommands = listOf("avance", "avance rapide", "avancer"),
            rewindCommands = listOf("recule", "retour arrière", "reculer"),
            backCommands = listOf("retour", "revenir", "quitter", "fermer"),
            homeCommands = listOf("accueil", "page d'accueil", "menu principal"),
            qrInstallCommands = listOf("installer l'application", "code qr", "télécharger l'app"),
            mediaTypeFillers = listOf("le", "la", "les", "un", "une", "film", "films", "série", "séries", "chaîne", "vidéo", "nouveau"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("films", "cinéma"),
                "SERIES" to listOf("séries", "series"),
                "LIVE_TV" to listOf("direct", "télé en direct", "chaînes"),
                "KIDS" to listOf("enfants", "dessin animé")
            )
        ),
        // 5. Spanish
        LanguageGrammarProfile(
            code = "es",
            displayName = "Español",
            localeTag = "es-ES",
            wakeVariants = listOf("hey neli", "hola neli", "oye neli", "ok neli", "neli", "nelly"),
            politenessPrefixes = listOf("por favor", "quiero", "puedes", "me gustaría", "ponme"),
            playVerbs = listOf("reproduce", "pon", "ver", "mira", "abre", "inicia", "reproducir", "ponme"),
            searchVerbs = listOf("busca", "buscar", "encuentra", "muestra", "enseña"),
            nextCommands = listOf("siguiente", "próximo", "siguiente episodio", "saltar", "siguiente canal"),
            prevCommands = listOf("anterior", "episodio anterior", "canal anterior"),
            pauseCommands = listOf("pausa", "pausar", "detén", "para", "espera"),
            resumeCommands = listOf("reanudar", "continúa", "sigue"),
            forwardCommands = listOf("adelanta", "avanzar", "adelantar"),
            rewindCommands = listOf("retrocede", "atrás", "rebobinar"),
            backCommands = listOf("volver", "regresar", "salir", "cerrar"),
            homeCommands = listOf("inicio", "menú principal", "casa"),
            qrInstallCommands = listOf("instalar app", "código qr", "descargar app"),
            mediaTypeFillers = listOf("la", "el", "los", "las", "película", "peliculas", "serie", "series", "canal", "en vivo", "nuevo"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("películas", "peliculas", "cine"),
                "SERIES" to listOf("series", "novelas"),
                "LIVE_TV" to listOf("en vivo", "televisión", "canales"),
                "KIDS" to listOf("niños", "infantil", "dibujos")
            )
        ),
        // 6. Portuguese
        LanguageGrammarProfile(
            code = "pt",
            displayName = "Português",
            localeTag = "pt-BR",
            wakeVariants = listOf("hey neli", "oi neli", "olá neli", "ok neli", "neli", "nelly"),
            politenessPrefixes = listOf("por favor", "quero", "pode", "gostaria de"),
            playVerbs = listOf("tocar", "reproduzir", "assistir", "coloca", "abre", "inicia", "ver"),
            searchVerbs = listOf("buscar", "procurar", "pesquisar", "encontrar", "mostrar"),
            nextCommands = listOf("próximo", "proximo", "seguinte", "pular", "próximo episódio"),
            prevCommands = listOf("anterior", "episódio anterior"),
            pauseCommands = listOf("pausar", "pausa", "parar", "espera"),
            resumeCommands = listOf("continuar", "retomar"),
            forwardCommands = listOf("avançar", "adiantar"),
            rewindCommands = listOf("voltar", "retroceder"),
            backCommands = listOf("voltar", "sair", "fechar"),
            homeCommands = listOf("início", "inicio", "tela inicial"),
            qrInstallCommands = listOf("instalar app", "código qr", "baixar aplicativo"),
            mediaTypeFillers = listOf("o", "a", "os", "as", "filme", "filmes", "série", "series", "canal", "ao vivo", "novo"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("filmes", "cinema"),
                "SERIES" to listOf("séries", "series"),
                "LIVE_TV" to listOf("ao vivo", "canais"),
                "KIDS" to listOf("infantil", "crianças", "desenhos")
            )
        ),
        // 7. Hindi
        LanguageGrammarProfile(
            code = "hi",
            displayName = "हिन्दी",
            localeTag = "hi-IN",
            wakeVariants = listOf("हे नेली", "नेली", "hey neli", "neli"),
            politenessPrefixes = listOf("कृपया", "प्लीज", "मुझे", "ज़रा"),
            playVerbs = listOf("चलाओ", "चलाएं", "देखना है", "खोलो", "शुरू करो", "लगाओ"),
            searchVerbs = listOf("खोजो", "ढूंढो", "दिखाओ", "सर्च करो"),
            nextCommands = listOf("अगला", "नेक्स्ट", "अगला एपिसोड", "स्किप"),
            prevCommands = listOf("पिछला", "प्रीवियस"),
            pauseCommands = listOf("रोको", "पॉज़", "रुको", "बंद करो"),
            resumeCommands = listOf("जारी रखो", "फिर से चलाओ", "रिज्यूम"),
            forwardCommands = listOf("आगे बढ़ाओ", "फॉरवर्ड"),
            rewindCommands = listOf("पीछे करो", "रिवाइंड"),
            backCommands = listOf("वापस", "पीछे जाओ", "बाहर निकलो"),
            homeCommands = listOf("होम", "मुख्य पेज"),
            qrInstallCommands = listOf("ऐप इंस्टॉल", "क्यूआर कोड"),
            mediaTypeFillers = listOf("मूवी", "फिल्म", "सीरीज", "शो", "चैनल", "लाइव", "नई"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("मूवी", "फिल्म", "फिल्में"),
                "SERIES" to listOf("सीरीज", "वेब सीरीज"),
                "LIVE_TV" to listOf("लाइव टीवी", "चैनल"),
                "KIDS" to listOf("बच्चों", "कार्टून")
            )
        ),
        // 8. Chinese (Mandarin)
        LanguageGrammarProfile(
            code = "zh",
            displayName = "中文",
            localeTag = "zh-CN",
            wakeVariants = listOf("你好尼丽", "嘿尼丽", "尼丽", "hey neli", "neli"),
            politenessPrefixes = listOf("请", "帮我", "我想", "我要"),
            playVerbs = listOf("播放", "看", "打开", "开始播放", "放映"),
            searchVerbs = listOf("搜索", "查找", "找", "搜"),
            nextCommands = listOf("下一个", "下一集", "跳过", "换台"),
            prevCommands = listOf("上一个", "上一集"),
            pauseCommands = listOf("暂停", "停止", "等一下"),
            resumeCommands = listOf("继续", "继续播放", "恢复"),
            forwardCommands = listOf("快进", "前进"),
            rewindCommands = listOf("快退", "后退"),
            backCommands = listOf("返回", "退出", "关闭"),
            homeCommands = listOf("主页", "首页"),
            qrInstallCommands = listOf("安装应用", "二维码", "下载应用"),
            mediaTypeFillers = listOf("电影", "电视剧", "连续剧", "短剧", "频道", "直播", "最新"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("电影"),
                "SERIES" to listOf("电视剧", "连续剧"),
                "SHORT_TV" to listOf("短剧", "短视频"),
                "LIVE_TV" to listOf("直播", "电视"),
                "KIDS" to listOf("少儿", "动画", "儿童")
            )
        ),
        // 9. Russian
        LanguageGrammarProfile(
            code = "ru",
            displayName = "Русский",
            localeTag = "ru-RU",
            wakeVariants = listOf("привет нели", "эй нели", "нели", "hey neli", "neli"),
            politenessPrefixes = listOf("пожалуйста", "я хочу", "можешь"),
            playVerbs = listOf("включи", "воспроизведи", "смотреть", "открой", "запусти", "покажи"),
            searchVerbs = listOf("найди", "поиск", "ищи", "найти"),
            nextCommands = listOf("следующий", "следующая серия", "дальше", "пропустить"),
            prevCommands = listOf("предыдущий", "предыдущая серия"),
            pauseCommands = listOf("пауза", "стоп", "останови", "подожди"),
            resumeCommands = listOf("продолжи", "продолжить", "играй"),
            forwardCommands = listOf("вперед", "вперёд", "перемотай вперед"),
            rewindCommands = listOf("назад", "перемотай назад"),
            backCommands = listOf("назад", "выйти", "закрыть"),
            homeCommands = listOf("домой", "главная"),
            qrInstallCommands = listOf("установить приложение", "qr код"),
            mediaTypeFillers = listOf("фильм", "фильмы", "сериал", "сериалы", "канал", "новый"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("фильмы", "кино"),
                "SERIES" to listOf("сериалы"),
                "LIVE_TV" to listOf("тв", "каналы", "прямой эфир"),
                "KIDS" to listOf("детям", "мультфильмы")
            )
        ),
        // 10. German
        LanguageGrammarProfile(
            code = "de",
            displayName = "Deutsch",
            localeTag = "de-DE",
            wakeVariants = listOf("hey neli", "hallo neli", "ok neli", "neli", "nelly"),
            politenessPrefixes = listOf("bitte", "ich möchte", "kannst du"),
            playVerbs = listOf("spiele", "abspielen", "starte", "öffne", "schau", "zeig mir"),
            searchVerbs = listOf("suche", "suche nach", "finde", "zeige"),
            nextCommands = listOf("weiter", "nächste", "nächste folge", "überspringen"),
            prevCommands = listOf("zurück", "vorherige", "vorherige folge"),
            pauseCommands = listOf("pause", "pausieren", "stopp", "anhalten"),
            resumeCommands = listOf("fortsetzen", "weiter abspielen"),
            forwardCommands = listOf("vorspulen", "vorwärts"),
            rewindCommands = listOf("zurückspulen", "rückwärts"),
            backCommands = listOf("zurück", "beenden", "schließen"),
            homeCommands = listOf("startseite", "home", "hauptmenü"),
            qrInstallCommands = listOf("app installieren", "qr code"),
            mediaTypeFillers = listOf("den", "die", "das", "film", "filme", "serie", "serien", "sender", "neu"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("filme", "kino"),
                "SERIES" to listOf("serien"),
                "LIVE_TV" to listOf("live tv", "sender"),
                "KIDS" to listOf("kinder", "zeichentrick")
            )
        ),
        // 11. Turkish
        LanguageGrammarProfile(
            code = "tr",
            displayName = "Türkçe",
            localeTag = "tr-TR",
            wakeVariants = listOf("hey neli", "merhaba neli", "neli"),
            politenessPrefixes = listOf("lütfen", "istiyorum", "bana"),
            playVerbs = listOf("oynat", "aç", "izle", "başlat", "göster"),
            searchVerbs = listOf("ara", "bul", "arat"),
            nextCommands = listOf("sonraki", "sonraki bölüm", "atla", "geç"),
            prevCommands = listOf("önceki", "önceki bölüm"),
            pauseCommands = listOf("duraklat", "dur", "bekle"),
            resumeCommands = listOf("devam et", "sürdür"),
            forwardCommands = listOf("ileri sar", "ileri"),
            rewindCommands = listOf("geri sar", "geri"),
            backCommands = listOf("geri dön", "çık", "kapat"),
            homeCommands = listOf("ana sayfa", "başlangıç"),
            qrInstallCommands = listOf("uygulamayı yükle", "qr kod"),
            mediaTypeFillers = listOf("film", "filmler", "dizi", "diziler", "kanal", "canlı", "yeni"),
            sectionAliases = mapOf(
                "MOVIES" to listOf("filmler", "sinema"),
                "SERIES" to listOf("diziler"),
                "LIVE_TV" to listOf("canlı tv", "kanallar"),
                "KIDS" to listOf("çocuk", "çizgi film")
            )
        )
    )

    val totalPredictedRequestCoverage: Long by lazy {
        languageProfiles.sumOf { it.estimatedRequestCoverage }
    }

    /**
     * Resolves preferred recognition locale & priority language ordering using live country info
     * from [UserLocationManager] (e.g., TZ users naturally mix Swahili, English, and Arabic!).
     */
    fun getPrioritizedLanguageCodes(countryCode: String = UserLocationManager.regionInfo.value.countryCode): List<String> {
        val cc = countryCode.trim().uppercase(Locale.US)
        return when (cc) {
            "TZ", "KE", "UG", "RW", "BI" -> listOf("sw", "en", "ar", "fr")
            "CD", "FR", "BE", "CI", "SN", "CM" -> listOf("fr", "en", "sw", "ar")
            "SA", "AE", "EG", "MA", "QA", "OM", "KW", "IQ", "JO" -> listOf("ar", "en", "fr")
            "ES", "MX", "CO", "AR", "PE", "CL" -> listOf("es", "en", "pt")
            "BR", "PT", "MZ", "AO" -> listOf("pt", "en", "es")
            "IN", "PK" -> listOf("hi", "en")
            "CN", "TW", "HK", "SG" -> listOf("zh", "en")
            "RU", "BY", "KZ" -> listOf("ru", "en")
            "DE", "AT", "CH" -> listOf("de", "en")
            "TR" -> listOf("tr", "en")
            else -> listOf("en", "sw", "es", "fr", "ar")
        }
    }

    fun getPrimaryLocaleTagForLocation(countryCode: String = UserLocationManager.regionInfo.value.countryCode): String {
        val cc = countryCode.trim().uppercase(Locale.US)
        return when (cc) {
            "TZ", "KE", "UG" -> "en-US" // Google Speech recognizes mixed Swahili+English movie titles best with en-US/sw-TZ fallback
            "SA", "AE", "EG" -> "ar-SA"
            "FR" -> "fr-FR"
            "ES", "MX" -> "es-ES"
            "BR", "PT" -> "pt-BR"
            "IN" -> "hi-IN"
            "CN" -> "zh-CN"
            "RU" -> "ru-RU"
            "DE" -> "de-DE"
            "TR" -> "tr-TR"
            else -> Locale.getDefault().toLanguageTag().ifBlank { "en-US" }
        }
    }

    fun containsWakeWord(rawTranscript: String): Boolean {
        val norm = normalizeBasic(rawTranscript)
        if (norm.isBlank()) return false
        return languageProfiles.any { profile ->
            profile.wakeVariants.any { w ->
                val wn = normalizeBasic(w)
                norm == wn || norm.startsWith("$wn ") || norm.contains(" $wn ") || norm.endsWith(" $wn")
            }
        }
    }

    fun stripWakeAndPoliteness(rawTranscript: String): Pair<String, String> {
        var working = normalizeBasic(rawTranscript)
        var detectedLang = getPrioritizedLanguageCodes().firstOrNull() ?: "en"

        // Detect explicit non-Latin script first
        when {
            rawTranscript.any { it in '\u0600'..'\u06FF' } -> detectedLang = "ar"
            rawTranscript.any { it in '\u0900'..'\u097F' } -> detectedLang = "hi"
            rawTranscript.any { it in '\u4E00'..'\u9FFF' } -> detectedLang = "zh"
            rawTranscript.any { it in '\u0400'..'\u04FF' } -> detectedLang = "ru"
        }

        val orderedProfiles = orderProfilesByLocation()
        var changed = true
        var guard = 0
        while (changed && guard < 5) {
            changed = false
            guard++
            for (profile in orderedProfiles) {
                for (wake in profile.wakeVariants.sortedByDescending { it.length }) {
                    val wn = normalizeBasic(wake)
                    if (working == wn) {
                        detectedLang = profile.code
                        return "" to detectedLang
                    }
                    if (working.startsWith("$wn ")) {
                        working = working.removePrefix(wn).trim()
                        detectedLang = profile.code
                        changed = true
                        break
                    }
                }
                if (changed) break
                for (polite in profile.politenessPrefixes.sortedByDescending { it.length }) {
                    val pn = normalizeBasic(polite)
                    if (working.startsWith("$pn ") && working.length > pn.length + 1) {
                        working = working.removePrefix(pn).trim()
                        detectedLang = profile.code
                        changed = true
                        break
                    }
                }
                if (changed) break
            }
        }
        return working to detectedLang
    }

    /**
     * Predicts the exact user intent and resolves fuzzy movie/series/channel references
     * (e.g. "play spider day" -> PLAY_MEDIA "Spider-Man: Brand New Day") across all 11 languages.
     */
    fun predict(
        rawTranscript: String,
        mediaCatalog: List<MediaContent>,
        channels: List<LiveChannel>,
        countryCode: String = UserLocationManager.regionInfo.value.countryCode,
        isInPlayer: Boolean = false
    ): NeliVoicePredictionResult {
        val trimmed = rawTranscript.trim()
        if (trimmed.isBlank()) {
            return NeliVoicePredictionResult(
                action = NeliVoiceActionType.UNKNOWN,
                rawTranscript = rawTranscript,
                normalizedQuery = "",
                detectedLanguageCode = getPrioritizedLanguageCodes(countryCode).firstOrNull() ?: "en"
            )
        }

        val (stripped, initialLang) = stripWakeAndPoliteness(trimmed)
        if (stripped.isBlank()) {
            return NeliVoicePredictionResult(
                action = NeliVoiceActionType.WAKE_ONLY,
                rawTranscript = trimmed,
                normalizedQuery = "",
                detectedLanguageCode = initialLang,
                confidence = 1.0f,
                displayCaption = "Listening..."
            )
        }

        val orderedProfiles = orderProfilesByLocation(countryCode)

        // 1. Direct Playback / Navigation Control Commands (silent instant execution!)
        for (p in orderedProfiles) {
            if (matchesAnyCommand(stripped, p.nextCommands)) {
                return NeliVoicePredictionResult(NeliVoiceActionType.NEXT_ITEM, trimmed, stripped, p.code, confidence = 0.98f, displayCaption = "Next")
            }
            if (matchesAnyCommand(stripped, p.prevCommands)) {
                return NeliVoicePredictionResult(NeliVoiceActionType.PREVIOUS_ITEM, trimmed, stripped, p.code, confidence = 0.98f, displayCaption = "Previous")
            }
            if (matchesAnyCommand(stripped, p.pauseCommands)) {
                return NeliVoicePredictionResult(NeliVoiceActionType.PAUSE, trimmed, stripped, p.code, confidence = 0.98f, displayCaption = "Paused")
            }
            if (matchesAnyCommand(stripped, p.resumeCommands) && isInPlayer) {
                return NeliVoicePredictionResult(NeliVoiceActionType.RESUME, trimmed, stripped, p.code, confidence = 0.98f, displayCaption = "Resuming")
            }
            if (matchesAnyCommand(stripped, p.forwardCommands)) {
                return NeliVoicePredictionResult(NeliVoiceActionType.SEEK_FORWARD, trimmed, stripped, p.code, confidence = 0.97f, displayCaption = "+10s")
            }
            if (matchesAnyCommand(stripped, p.rewindCommands)) {
                return NeliVoicePredictionResult(NeliVoiceActionType.SEEK_BACKWARD, trimmed, stripped, p.code, confidence = 0.97f, displayCaption = "-10s")
            }
            if (matchesAnyCommand(stripped, p.backCommands)) {
                return NeliVoicePredictionResult(NeliVoiceActionType.GO_BACK, trimmed, stripped, p.code, confidence = 0.98f, displayCaption = "Back")
            }
            if (matchesAnyCommand(stripped, p.homeCommands)) {
                return NeliVoicePredictionResult(NeliVoiceActionType.GO_HOME, trimmed, stripped, p.code, confidence = 0.98f, displayCaption = "Home")
            }
            if (matchesAnyCommand(stripped, p.qrInstallCommands)) {
                return NeliVoicePredictionResult(NeliVoiceActionType.OPEN_INSTALL_QR, trimmed, stripped, p.code, confidence = 0.98f, displayCaption = "Install App QR")
            }
        }

        // 2. Detect explicit PLAY vs SEARCH verb across all 11 languages
        var wantsDirectPlay = false
        var wantsExplicitSearch = false
        var queryPart = stripped
        var detectedLang = initialLang

        outer@ for (p in orderedProfiles) {
            for (v in p.playVerbs.sortedByDescending { it.length }) {
                val vn = normalizeBasic(v)
                if (queryPart.startsWith("$vn ") && queryPart.length > vn.length + 1) {
                    wantsDirectPlay = true
                    queryPart = queryPart.removePrefix(vn).trim()
                    detectedLang = p.code
                    break@outer
                }
            }
            for (v in p.searchVerbs.sortedByDescending { it.length }) {
                val vn = normalizeBasic(v)
                if (queryPart.startsWith("$vn ") && queryPart.length > vn.length + 1) {
                    wantsExplicitSearch = true
                    queryPart = queryPart.removePrefix(vn).trim()
                    detectedLang = p.code
                    break@outer
                }
            }
        }

        // 3. Check section navigation commands (e.g., "open short tv", "show movies", "fungua tamthilia")
        val cleanedForSection = stripLeadingFillers(queryPart, orderedProfiles)
        for (p in orderedProfiles) {
            for ((sectionKey, aliases) in p.sectionAliases) {
                if (aliases.any { normalizeBasic(it) == cleanedForSection || normalizeBasic(it) == queryPart }) {
                    return NeliVoicePredictionResult(
                        action = NeliVoiceActionType.OPEN_SECTION,
                        rawTranscript = trimmed,
                        normalizedQuery = cleanedForSection,
                        detectedLanguageCode = p.code,
                        targetSection = sectionKey,
                        confidence = 0.95f,
                        displayCaption = sectionKey.replace("_", " ")
                    )
                }
            }
        }

        // 4. Clean filler words to extract the pure movie / series / channel reference
        val cleanMediaQuery = stripLeadingFillers(queryPart, orderedProfiles).ifBlank { queryPart }

        // 5. Fuzzy + Phonetic Movie & Channel Reference Resolution
        // Handles partial or misheard phrases like "spider day" -> "Spider-Man: Brand New Day"
        val bestMedia = findBestFuzzyMediaReference(cleanMediaQuery, mediaCatalog)
        val bestChannel = findBestFuzzyChannelReference(cleanMediaQuery, channels)

        if (wantsDirectPlay) {
            if (bestChannel != null && (bestMedia == null || bestChannel.second >= bestMedia.second + 0.08f) && bestChannel.second >= 0.48f) {
                return NeliVoicePredictionResult(
                    action = NeliVoiceActionType.PLAY_CHANNEL,
                    rawTranscript = trimmed,
                    normalizedQuery = bestChannel.first.name,
                    detectedLanguageCode = detectedLang,
                    matchedChannel = bestChannel.first,
                    confidence = bestChannel.second,
                    displayCaption = bestChannel.first.name
                )
            }
            if (bestMedia != null && bestMedia.second >= 0.42f) {
                return NeliVoicePredictionResult(
                    action = NeliVoiceActionType.PLAY_MEDIA,
                    rawTranscript = trimmed,
                    normalizedQuery = bestMedia.first.title,
                    detectedLanguageCode = detectedLang,
                    matchedMedia = bestMedia.first,
                    confidence = bestMedia.second,
                    displayCaption = bestMedia.first.title
                )
            }
        }

        // If user spoke a clear title (even without saying "play"), provide corrected title reference!
        val correctedQuery = when {
            bestMedia != null && bestMedia.second >= 0.56f -> bestMedia.first.title
            bestChannel != null && bestChannel.second >= 0.62f -> bestChannel.first.name
            else -> cleanMediaQuery
        }

        if (!wantsExplicitSearch && bestMedia != null && bestMedia.second >= 0.86f && wantsDirectPlay) {
            return NeliVoicePredictionResult(
                action = NeliVoiceActionType.PLAY_MEDIA,
                rawTranscript = trimmed,
                normalizedQuery = bestMedia.first.title,
                detectedLanguageCode = detectedLang,
                matchedMedia = bestMedia.first,
                confidence = bestMedia.second,
                displayCaption = bestMedia.first.title
            )
        }

        return NeliVoicePredictionResult(
            action = NeliVoiceActionType.SEARCH_QUERY,
            rawTranscript = trimmed,
            normalizedQuery = correctedQuery,
            detectedLanguageCode = detectedLang,
            matchedMedia = bestMedia?.takeIf { it.second >= 0.42f }?.first,
            matchedChannel = bestChannel?.takeIf { it.second >= 0.48f }?.first,
            confidence = max(bestMedia?.second ?: 0f, bestChannel?.second ?: 0f).coerceAtLeast(0.55f),
            displayCaption = correctedQuery
        )
    }

    /**
     * Multi-signal fuzzy + phonetic reference resolver:
     * Matches exact, substring, token-coverage ("spider day" -> "Spider-Man: Brand New Day"),
     * consonant-skeleton phonetic similarity, and Levenshtein edit distance.
     */
    fun findBestFuzzyMediaReference(
        rawQuery: String,
        catalog: List<MediaContent>
    ): Pair<MediaContent, Float>? {
        val q = normalizeBasic(rawQuery)
        if (q.length < 2 || catalog.isEmpty()) return null
        val qTokens = q.split(" ").filter { it.length >= 2 }
        val qSkeleton = phoneticSkeleton(q)

        var bestItem: MediaContent? = null
        var bestScore = 0f

        for (item in catalog) {
            if (!item.published) continue
            val titleNorm = normalizeBasic(item.title)
            if (titleNorm.isBlank()) continue
            val score = computeReferenceScore(q, qTokens, qSkeleton, titleNorm) +
                if (item.hasPlayableStream) 0.04f else 0f
            if (score > bestScore) {
                bestScore = score
                bestItem = item
            }
        }
        return bestItem?.let { it to bestScore.coerceIn(0f, 1f) }
    }

    fun findBestFuzzyChannelReference(
        rawQuery: String,
        channels: List<LiveChannel>
    ): Pair<LiveChannel, Float>? {
        val q = normalizeBasic(rawQuery)
        if (q.length < 2 || channels.isEmpty()) return null
        val qTokens = q.split(" ").filter { it.length >= 2 }
        val qSkeleton = phoneticSkeleton(q)

        var bestCh: LiveChannel? = null
        var bestScore = 0f
        for (ch in channels) {
            val nameNorm = normalizeBasic(ch.name)
            if (nameNorm.isBlank()) continue
            val score = computeReferenceScore(q, qTokens, qSkeleton, nameNorm)
            if (score > bestScore) {
                bestScore = score
                bestCh = ch
            }
        }
        return bestCh?.let { it to bestScore.coerceIn(0f, 1f) }
    }

    private fun computeReferenceScore(
        q: String,
        qTokens: List<String>,
        qSkeleton: String,
        candidate: String
    ): Float {
        if (candidate == q) return 1.0f
        if (candidate.startsWith(q)) return 0.93f
        if (candidate.contains(q)) return 0.87f

        val candTokens = candidate.split(" ").filter { it.length >= 2 }
        var tokenScore = 0f
        if (qTokens.isNotEmpty() && candTokens.isNotEmpty()) {
            var matched = 0f
            for (qt in qTokens) {
                var bestTok = 0f
                val qtSkel = phoneticSkeleton(qt)
                for (ct in candTokens) {
                    val s = when {
                        ct == qt -> 1.0f
                        ct.startsWith(qt) || qt.startsWith(ct) -> 0.88f
                        ct.contains(qt) || qt.contains(ct) -> 0.78f
                        qtSkel.length >= 3 && phoneticSkeleton(ct) == qtSkel -> 0.85f
                        else -> normalizedLevenshtein(qt, ct)
                    }
                    if (s > bestTok) bestTok = s
                }
                matched += bestTok
            }
            // High recall when every spoken word ("spider", "day") hits a word inside "spider man brand new day"!
            val recall = matched / qTokens.size.toFloat()
            val precision = matched / max(candTokens.size, qTokens.size).toFloat()
            tokenScore = (recall * 0.74f) + (precision * 0.26f)
        }

        val candSkeleton = phoneticSkeleton(candidate)
        val phoneticScore = if (qSkeleton.length >= 3 && candSkeleton.length >= 3) {
            when {
                candSkeleton.contains(qSkeleton) -> 0.84f
                else -> normalizedLevenshtein(qSkeleton, candSkeleton) * 0.85f
            }
        } else 0f

        val editScore = normalizedLevenshtein(q, candidate) * 0.82f
        return max(tokenScore, max(phoneticScore, editScore))
    }

    private fun phoneticSkeleton(text: String): String {
        val cleaned = text.lowercase(Locale.US)
            .replace("ph", "f")
            .replace("ck", "k")
            .replace("sh", "s")
            .replace("ch", "c")
            .replace("th", "t")
            .replace("z", "s")
            .replace("y", "i")
        val sb = StringBuilder(cleaned.length)
        var last = '\u0000'
        for (ch in cleaned) {
            if (!ch.isLetterOrDigit()) continue
            if (ch in "aeiou" && sb.isNotEmpty()) continue
            if (ch != last) {
                sb.append(ch)
                last = ch
            }
        }
        return sb.toString()
    }

    private fun normalizedLevenshtein(a: String, b: String): Float {
        if (a == b) return 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        val maxLen = max(a.length, b.length)
        if (maxLen > 48) return 0f
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return (1f - prev[b.length].toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
    }

    private fun matchesAnyCommand(text: String, commands: List<String>): Boolean {
        return commands.any { cmd ->
            val cn = normalizeBasic(cmd)
            text == cn || (cn.length >= 4 && (text.startsWith("$cn ") || text.endsWith(" $cn")))
        }
    }

    private fun stripLeadingFillers(input: String, profiles: List<LanguageGrammarProfile>): String {
        val tokens = input.split(" ").filter { it.isNotBlank() }.toMutableList()
        if (tokens.size <= 1) return input
        val fillerSet = profiles.flatMap { it.mediaTypeFillers }.map { normalizeBasic(it) }.toHashSet()
        while (tokens.size > 1 && tokens.first() in fillerSet) {
            tokens.removeAt(0)
        }
        while (tokens.size > 1 && tokens.last() in fillerSet) {
            tokens.removeAt(tokens.lastIndex)
        }
        return tokens.joinToString(" ")
    }

    private fun orderProfilesByLocation(countryCode: String = UserLocationManager.regionInfo.value.countryCode): List<LanguageGrammarProfile> {
        val priority = getPrioritizedLanguageCodes(countryCode)
        val rank = priority.withIndex().associate { it.value to it.index }
        return languageProfiles.sortedBy { rank[it.code] ?: 99 }
    }

    private fun normalizeBasic(raw: String): String {
        return raw.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
