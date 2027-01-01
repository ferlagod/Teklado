// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.engine

data class Issue(val start: Int, val length: Int, val fixes: List<String>)

/** Reglas gramaticales de alta precisión. No es un analizador: solo errores muy frecuentes y sin ambigüedad. */
object Grammar {
    private class Rule(re: String, val group: Int, val fix: (MatchResult) -> String) { val re = Regex("(?iu)$re") }
    private const val B = "(?<![\\p{L}])"; private const val E = "(?![\\p{L}])"
    private val ES = listOf(
        Rule("${B}haber (si|que pasa|cuando)$E", 0) { "a ver " + it.groupValues[1] },
        Rule("$B(?:voy|vas|va|vamos|van|fui|fue|iba|iban) (ha)$E", 1) { "a" },
        Rule("$B(?:voy|vas|va|vamos|vais|van) (haber) (?:a|al|la|el|los|las|un|una)$E", 1) { "a ver" },
        Rule("$B(a) (?:sido|hecho|dicho|visto|estado|tenido|podido|llegado|venido|puesto|escrito)$E", 1) { "ha" },
        Rule("$B(as) (?:sido|hecho|dicho|visto|estado|tenido|podido|llegado|venido|puesto|escrito)$E", 1) { "has" },
        Rule("$B(?:yo|tú|él|ella|se|lo|te|me) (e) (?:\\p{L}+(?:ado|ido)|hecho|dicho|visto|puesto)$E", 1) { "he" },
        Rule("$B(?:hubieron|habían|habrán) (?:muchos|muchas|varios|varias|problemas)$E", 0) { m -> m.value.replace(Regex("(?i)hubieron"), "hubo").replace(Regex("(?i)habían"), "había").replace(Regex("(?i)habrán"), "habrá") },
        Rule("$B(?:más|mas) (mejor|peor|mayor)$E", 0) { it.groupValues[1] },
        Rule("$B(?:delante|detrás|encima|debajo|cerca|enfrente) (mío|mía|tuyo|tuya|suyo|suya)$E", 1) { when (it.groupValues[1].lowercase().take(2)) { "mí" -> "de mí"; "tu" -> "de ti"; else -> "de él" } },
        Rule("$B(el) (?:casa|mesa|gente|semana|noche|tarde|mañana pasada|persona|cosa|vida|ciudad|calle|empresa)$E", 1) { "la" },
        Rule("$B(la) (?:problema|día|tema|sistema|programa|mapa|coche|tiempo|mundo|año|trabajo|libro|teléfono)$E", 1) { "el" },
    )
    private val EN = listOf(
        Rule("$B(?:could|should|would|must|might) (of)$E", 1) { "have" },
        // «your right», «your going» o «your wrong» pueden ser correctos (on your right, your going rate).
        Rule("$B(your) (?:welcome|the)$E", 1) { "you're" },
        Rule("$B(?:better|worse|more|less|bigger|smaller|rather) (then)$E", 1) { "than" },
        Rule("$B(?:he|she|it) (don't)$E", 1) { "doesn't" },
        Rule("$B(a) (?!(?:one|once|eu|uni|use|usu|uro)\\p{L}*)[aeio]\\p{L}+$E", 1) { "an" },
    )
    private val TWICE = Rule("$B(\\p{L}{2,}) \\1$E", 0) { it.groupValues[1] }
    private val ALLOWED = setOf("bla", "ja", "no", "muy", "sí", "ha", "that", "had", "very", "nos", "ya", "je")

    fun check(text: String, lang: String): List<Issue> = buildList {
        for (r in when (lang) { "en" -> EN; "es" -> ES; else -> return emptyList() }) for (m in r.re.findAll(text)) {
            val g = m.groups[r.group]!!; val f = r.fix(m)
            add(Issue(g.range.first, g.value.length, listOf(if (g.value[0].isUpperCase()) f.replaceFirstChar { it.uppercaseChar() } else f)))
        }
        for (m in TWICE.re.findAll(text)) if (m.groupValues[1].lowercase() !in ALLOWED) add(Issue(m.range.first, m.value.length, listOf(m.groupValues[1])))
    }.distinctBy { it.start }
}
