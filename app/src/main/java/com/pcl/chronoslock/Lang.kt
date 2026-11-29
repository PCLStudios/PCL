package com.pcl.chronoslock

import java.util.Locale

/**
 * Understands commands spoken in Roman Urdu, Roman Hindi (Hinglish), Hindi/Urdu script and Spanish by turning them into
 * the English command PCL already knows. It is only tried when the English match fails, so English is never affected.
 */
object Lang {
    @Volatile var enabled = true

    private const val NUM = "(\\d+|ek|do|teen|char|chaar|paanch|panch|chhe|chhah|saat|aath|nau|das|gyarah|barah|pandrah|bees|pachees|tees|chalis|pachas|uno|un|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|quince|veinte|treinta|cuarenta|cincuenta|sesenta)"

    private val WORDS = mapOf(
        "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "chhe" to 6, "chhah" to 6, "saat" to 7,
        "aath" to 8, "nau" to 9, "das" to 10, "gyarah" to 11, "barah" to 12, "pandrah" to 15, "bees" to 20, "pachees" to 25, "tees" to 30,
        "chalis" to 40, "pachas" to 50,
        "uno" to 1, "un" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9,
        "diez" to 10, "quince" to 15, "veinte" to 20, "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60
    )

    private fun num(s: String): Int = s.toIntOrNull() ?: WORDS[s] ?: 0

    private fun prep(raw: String): String =
        raw.lowercase(Locale.ROOT).replace("á", "a").replace("é", "e").replace("í", "i").replace("ó", "o").replace("ú", "u").replace("ñ", "n")
            .replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Words that mean "evening / night" (so an alarm is PM). */
    private val PM = listOf("shaam", "sham", "raat", "dopahar", "evening", "noche", "tarde")

    private val RULES: List<Pair<Regex, (MatchResult) -> String>> = listOf(
        Regex("$NUM (?:minute|minat|min|minutos?) (?:ka |ki |ke )?(?:timer|taimar)") to { m -> "set a timer for ${num(m.groupValues[1])} minutes" },
        Regex("(?:timer|temporizador|cronometro) (?:de|for) $NUM (?:minutos?|minute|minat)") to { m -> "set a timer for ${num(m.groupValues[1])} minutes" },
        Regex("$NUM (?:second|sec|sekand|segundos?) (?:ka |ki |ke )?(?:timer|taimar)") to { m -> "set a timer for ${num(m.groupValues[1])} seconds" },
        Regex("(?:timer|temporizador) (?:de|for) $NUM segundos?") to { m -> "set a timer for ${num(m.groupValues[1])} seconds" },
        Regex("$NUM baje (?:ka |ki |ke )?alarm") to { m -> "set an alarm for ${num(m.groupValues[1])} " + (if (PM.any { m.value.contains(it) }) "pm" else "am") },
        Regex("alarma (?:a las|para las) $NUM") to { m -> "set an alarm for ${num(m.groupValues[1])} am" },
        Regex("(?:volume|volumen|awaaz|awaz) (?:ko )?$NUM(?: percent| pratishat| por ciento| pr| par)?(?: karo| kar do| set karo)?") to { m -> "set volume to ${num(m.groupValues[1])} percent" },
        Regex("(?:note likho|note kar lo|note karo|likh lo|toma nota|anota|apunta) (.+)") to { m -> "take a note ${m.groupValues[1]}" },
        Regex("^(?:abre|abrir|abreme|abrime) (?:la |el |las |los )?(.+)$") to { m -> "open ${m.groupValues[1]}" },
        Regex("^(.+?) (?:kholo|khol do|kholiye|open karo|open kar do|start karo)$") to { m -> "open ${m.groupValues[1]}" },
        Regex("^(.+?) ko (?:call|phone|fone) (?:karo|kar do|lagao|laga do)$") to { m -> "call ${m.groupValues[1]}" },
        Regex("^(?:llama a|llamar a) (.+)$") to { m -> "call ${m.groupValues[1]}" },
        Regex("mode (?:1|ek|uno|one) (?:band|off|rok|bandh|apagar|desactivar)") to { _ -> "deactivate mode 1" },
        Regex("mode (?:2|do|dos|two) (?:band|off|rok|bandh|apagar|desactivar)") to { _ -> "deactivate mode 2" },
        Regex("mode (?:1|ek|uno|one)") to { _ -> "mode 1" },
        Regex("mode (?:2|do|dos|two)") to { _ -> "mode 2" },
        Regex("modo (?:1|uno)") to { _ -> "mode 1" },
        Regex("modo (?:2|dos)") to { _ -> "mode 2" }
    )

    private class P(val say: String, vararg val phrases: String)

    private val PHRASES = listOf(
        // time / date / battery
        P("what time is it", "time kya hai", "time kya hua hai", "samay kya hai", "waqt kya hai", "waqt kya hua hai", "kitne baje hain", "kitne baje hai", "kitne baje hue hain",
            "time batao", "samay batao", "waqt batao", "abhi kya time hai", "que hora es", "dime la hora", "hora actual", "que horas son",
            "समय बताओ", "टाइम बताओ", "कितने बजे हैं", "कितने बजे है", "टाइम क्या हुआ है", "समय क्या हुआ है", "وقت بتاؤ", "ٹائم بتاؤ", "کتنے بجے ہیں"),
        P("what is the date", "aaj ki date kya hai", "aaj kya date hai", "aaj kya tarikh hai", "aaj ki tarikh", "tareekh batao", "date batao", "aaj kaun sa din hai",
            "aaj konsa din hai", "que dia es hoy", "que fecha es hoy", "dime la fecha", "आज की तारीख क्या है", "आज कौन सा दिन है"),
        P("battery status", "battery kitni hai", "battery kitni bachi hai", "battery batao", "battery ka level", "bateria kitna", "cuanta bateria", "nivel de bateria",
            "cuanta bateria queda", "बैटरी कितनी है", "बैटरी कितनी बची है", "بیٹری کتنی ہے"),
        // flashlight
        P("flashlight on", "torch jalao", "torch chalu karo", "torch on karo", "torch on kar do", "torch chalao", "flashlight on karo", "flashlight chalu karo",
            "enciende la linterna", "prende la linterna", "encender linterna", "linterna encendida", "टॉर्च जलाओ", "टॉर्च चालू करो", "टॉर्च ऑन करो", "ٹارچ جلاؤ"),
        P("flashlight off", "torch band karo", "torch off karo", "torch band kar do", "torch bujhao", "flashlight band karo", "apaga la linterna", "apagar linterna",
            "टॉर्च बंद करो", "टॉर्च ऑफ करो", "ٹارچ بند کرو"),
        // volume
        P("volume up", "volume badhao", "awaaz badhao", "awaz badhao", "volume zyada karo", "awaaz tez karo", "volume up karo", "sube el volumen", "subir volumen",
            "mas volumen", "आवाज बढ़ाओ", "वॉल्यूम बढ़ाओ", "आवाज़ बढ़ाओ", "آواز بڑھاؤ"),
        P("volume down", "volume kam karo", "awaaz kam karo", "awaz kam karo", "volume ghatao", "awaaz dheemi karo", "baja el volumen", "bajar volumen",
            "menos volumen", "आवाज कम करो", "वॉल्यूम कम करो", "आवाज़ कम करो", "آواز کم کرو"),
        P("mute", "mute karo", "awaaz band karo", "silencio", "silenciar", "म्यूट करो"),
        // music
        P("play music", "gaana chalao", "gana chalao", "gaana laga do", "gana laga do", "song chalao", "music chalao", "music laga do", "pon musica", "reproduce musica",
            "reproducir musica", "pon una cancion", "गाना चलाओ", "गाना बजाओ", "म्यूजिक चलाओ", "گانا چلاؤ"),
        P("pause music", "gaana band karo", "gana band karo", "gaana rok do", "music band karo", "pause karo", "rok do", "pausa", "pausar musica", "pausa la musica",
            "गाना बंद करो", "म्यूजिक बंद करो", "رک جاؤ", "گانا بند کرو"),
        P("next song", "agla gaana", "agla song", "next gaana", "next karo", "siguiente cancion", "salta cancion", "siguiente", "अगला गाना"),
        P("previous song", "pichla gaana", "pichla song", "peeche wala gaana", "cancion anterior", "anterior", "पिछला गाना"),
        // modes and misc
        P("whisper mode", "dheere bolo", "whisper mode chalu karo", "susurro", "modo susurro", "hablame bajito"),
        P("stop whispering", "normal mode karo", "dheere mat bolo", "habla normal"),
        P("quiet", "chup ho jao", "chup karo", "bas karo", "callate", "silencio por favor", "चुप हो जाओ", "चुप करो"),
        P("read my notes", "mere notes padho", "notes padho", "note padho", "lee mis notas", "leer notas", "मेरे नोट्स पढ़ो"),
        P("open chatbot", "chatbot kholo", "chatbot chalu karo", "abre el chatbot", "abrir chatbot"),
        P("who are you", "tum kaun ho", "aap kaun ho", "tu kaun hai", "tera naam kya hai", "tumhara naam kya hai", "quien eres", "तुम कौन हो", "आप कौन हो", "تم کون ہو"),
        P("deactivate", "chronos band karo", "deactivate karo", "desactivar", "desactivate", "band karo chronos", "chronos lock band karo"),
        P("hello", "namaste", "salaam", "assalam o alaikum", "assalamualaikum", "hola", "नमस्ते", "सलाम", "السلام علیکم"),
        P("thank you", "shukriya", "dhanyavaad", "dhanyavad", "gracias", "शुक्रिया", "धन्यवाद", "شکریہ")
    )

    /** @return the English command, or null if this isn't one of the supported languages' phrases. */
    fun toEnglish(raw: String): String? {
        if (!enabled) return null
        val t = prep(raw)
        if (t.length < 3) return null
        val padded = " $t "
        for (p in PHRASES) for (ph in p.phrases) if (padded.contains(" ${prep(ph)} ")) return p.say
        for ((re, f) in RULES) { val m = re.find(t) ?: continue; return f(m) }
        return null
    }
}
