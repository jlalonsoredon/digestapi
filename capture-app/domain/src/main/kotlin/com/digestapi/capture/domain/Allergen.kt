package com.digestapi.capture.domain

/** Los 14 alérgenos de declaración obligatoria en la UE. */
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
