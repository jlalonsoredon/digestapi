package com.digestapi.capture.domain

/** Si el producto ya está en nuestra base. */
enum class BaseStatus { UNCHECKED, ABSENT, PRESENT }

enum class ScanStep { IN_OFF, IN_BASE, CAPTURE }

/** Qué se hace con un código que no está en el móvil. Lo que no se ha podido comprobar no impide capturarlo. */
fun scanStep(off: OffStatus, base: BaseStatus) = when {
    off == OffStatus.PRESENT -> ScanStep.IN_OFF
    base == BaseStatus.PRESENT -> ScanStep.IN_BASE
    else -> ScanStep.CAPTURE
}

/** Un producto tal como está en el servidor. Las fotos no tienen fichero hasta que se traen. [checks] son las dudas ya miradas. */
data class ServerProduct(val product: Product, val checks: List<AllergenCheck>)

/** Producto por revisar en la base. Solo se usa si no está en el móvil. */
data class RemoteDoubt(val barcode: Barcode, val name: String, val allergens: Set<Allergen>)

/** Cómo queda el producto en el móvil y qué hay que enviar de él. [moved] dice qué versiones han cambiado de número. */
data class Resolution(val product: Product, val changes: List<Change>, val moved: Map<Int, Int>)

/** El servidor tiene algo que el móvil no conoce. [waiting] es lo que falta por enviar de este producto, en orden. */
class Conflict(val server: Product, private val local: Product, private val waiting: List<Change>) {
    /** Las versiones que nunca llegaron al servidor. */
    val mine: List<Version>

    init {
        val unsent = waiting.filterIsInstance<Change.VersionAdded>().map { it.number }
        mine = local.versions.filter { it.number in unsent }
    }

    /** Las del móvil van detrás de las del servidor. [reason] es el de la primera; las demás conservan el suyo. */
    fun sendAsNew(reason: Reason): Resolution {
        require(reason != Reason.FIRST) { "El servidor ya tiene la primera versión" }
        if (mine.isEmpty()) return Resolution(server, waiting, emptyMap())
        val first = server.versions.size + 1
        val moved = mine.withIndex().associate { (index, version) -> version.number to first + index }
        val added = mine.mapIndexed { index, version -> version.renumbered(first + index, if (index == 0) reason else version.reason) }
        val changes = waiting.map { change ->
            when (change) {
                is Change.VersionAdded -> change.copy(number = moved.getValue(change.number))
                is Change.Checked -> Change.Checked(change.check.copy(version = moved[change.check.version] ?: change.check.version))
                else -> change
            }
        }
        val recovering = server.withdrawal != null && changes.firstOrNull() !is Change.Recovered
        return Resolution(
            Product(server.versions + added, local.withdrawal), if (recovering) listOf(Change.Recovered(server.barcode)) + changes else changes, moved,
        )
    }

    fun keepServer() = Resolution(server, emptyList(), emptyMap())
}

/** Lugares de [text] con palabras que [other] no lleva en el mismo orden. Las seguidas van juntas y sin los signos de los lados. */
fun wordsOnlyIn(text: String, other: String): List<IntRange> {
    val words = WORD.findAll(text).toList()
    val others = WORD.findAll(other).map { it.value.trimSigns() }.toList()
    val keys = words.map { it.value.trimSigns() }
    // Cuántas palabras comunes quedan, como mucho, desde cada pareja de lugares.
    val common = Array(keys.size + 1) { IntArray(others.size + 1) }
    for (i in keys.indices.reversed()) {
        for (j in others.indices.reversed()) {
            common[i][j] = if (keys[i] == others[j]) common[i + 1][j + 1] + 1 else maxOf(common[i + 1][j], common[i][j + 1])
        }
    }
    val changed = mutableListOf<IntRange>()
    var j = 0
    var joining = false
    for (i in keys.indices) {
        while (j < others.size && keys[i] != others[j] && common[i][j + 1] == common[i][j]) j++
        if (j < others.size && keys[i] == others[j]) {
            j++
            joining = false
        } else {
            val range = words[i].range
            changed += if (joining) changed.removeLast().first..range.last else range
            joining = true
        }
    }
    return changed.map { range ->
        val found = text.substring(range)
        range.first..range.last - (found.length - found.trimEnd(*SIGNS).length)
    }.filter { !it.isEmpty() }
}

/** Un porcentaje entre paréntesis cuenta como una sola. */
private val WORD = Regex("""\([\d.,]+\s*%\)\S*|\S+""")
private val SIGNS = charArrayOf(',', ';', ':', '.')

private fun String.trimSigns() = trimEnd(*SIGNS)
