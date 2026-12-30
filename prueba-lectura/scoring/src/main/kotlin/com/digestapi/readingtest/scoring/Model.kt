package com.digestapi.readingtest.scoring

enum class Allergen(val label: String) {
    GLUTEN("gluten"),
    CRUSTACEANS("crustáceos"),
    EGG("huevo"),
    FISH("pescado"),
    PEANUT("cacahuete"),
    SOY("soja"),
    MILK("leche"),
    NUTS("frutos de cáscara"),
    CELERY("apio"),
    MUSTARD("mostaza"),
    SESAME("sésamo"),
    SULPHITES("sulfitos"),
    LUPIN("altramuces"),
    MOLLUSCS("moluscos"),
}

enum class Place(val label: String) { INGREDIENTS("ingredientes"), TRACES("trazas") }

typealias AllergenWords = Map<Allergen, List<String>>

/** Texto correcto de una etiqueta y palabras impresas que delatan cada alérgeno. */
data class LabelReference(
    val id: String,
    val ingredientsText: String,
    val words: Map<Place, AllergenWords>,
)

/** Texto literal devuelto por un lector. Es nulo si no hubo lectura. */
data class Reading(val labelId: String, val reader: String, val text: String?)
