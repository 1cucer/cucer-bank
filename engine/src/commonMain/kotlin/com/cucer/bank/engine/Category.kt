package com.cucer.bank.engine

import kotlinx.serialization.Serializable

/**
 * What money was used for. The app guesses it from the name on the statement, and the person can correct it.
 *
 * [words] are the beginnings of words that give a payee away, in English, German and Romanian, without accents.
 */
@Serializable
enum class Category(internal vararg val words: String) {
    /**
     * Money put aside. It leaves this account, so the forecast counts it like any payment, but it still belongs to
     * the person and is never called spending.
     */
    Savings("saving", "sparplan", "sparen", "sparkonto", "tagesgeld", "festgeld", "depot", "etf", "economii", "economisire", "investment"),
    Home("rent", "miete", "chirie", "mortgage", "hypothek", "energy", "strom", "stadtwerke", "power", "heating", "heizung", "intretinere", "electrica", "wasser", "furniture", "ikea"),
    Food("market", "supermarket", "supermarkt", "rewe", "edeka", "lidl", "aldi", "kaufland", "penny", "netto", "bakery", "backerei", "grocer", "mega image", "carrefour", "brutarie"),
    GoingOut("restaurant", "cafe", "coffee", "bar", "osteria", "pizzeria", "cinema", "kino", "theater", "delivery", "lieferando", "bistro", "hotel", "flight", "trip", "holiday"),
    Transport("transport", "train", "bahn", "bus", "taxi", "uber", "bolt", "fuel", "tankstelle", "shell", "aral", "petrom", "omv", "parking", "parken", "car", "auto", "kfz", "garage", "bike", "metrorex"),
    Health("pharmacy", "apotheke", "farmacie", "doctor", "arzt", "zahnarzt", "dentist", "clinic", "klinik", "clinica", "gym", "fitness"),
    Contracts("insurance", "versicherung", "asigurare", "phone", "telekom", "vodafone", "orange", "internet", "streaming", "netflix", "spotify", "music", "rundfunk", "broadcast", "loan", "kredit", "credit", "rate", "digi"),
    Shopping("shop", "shopping", "amazon", "zalando", "emag", "clothes", "kleidung", "dm", "rossmann", "drogerie", "presents"),
    Other;

    companion object {
        /**
         * The category the name of a payee suggests, or [Other] when it suggests none.
         *
         * Short words must match a whole word: "bar" is a bar, but a "barber" is not. Longer ones may be the
         * beginning of a word, so that "Versicherungen" is found too.
         */
        fun of(name: String): Category {
            val plain = name.familiar().plain()
            val words = plain.split(Regex("[^a-z0-9]+")).filter(String::isNotEmpty)
            return entries.firstOrNull { category ->
                category.words.any { clue ->
                    if (' ' in clue) clue in plain else words.any { it == clue || clue.length >= WHOLE_WORD_BELOW && it.startsWith(clue) }
                }
            } ?: Other
        }

        /** A clue shorter than this must be the whole word. */
        private const val WHOLE_WORD_BELOW = 6

        /** Letters with accents as their plain ones, because banks write names both ways. */
        private fun String.plain() = map { ACCENTS[it] ?: it }.joinToString("")
        private val ACCENTS = "äăâáàéèîíöóșşțţüú".zip("aaaaaeeiioossttuu").toMap()
    }
}

/**
 * The name of a payee in the form in which two receipts of one shop are equal: "Market 0412" and "MARKET 0977" differ
 * only in numbers and case, so neither tells names apart.
 */
fun String.familiar(): String = withoutNumbers().lowercase()

/** The name as it was written, without the words that contain numbers, such as a receipt or a branch. */
internal fun String.withoutNumbers(): String = split(' ').filter { word -> word.none(Char::isDigit) }.joinToString(" ").ifBlank { this }
