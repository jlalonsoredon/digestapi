package com.digestapi.capture.sync

import android.graphics.Bitmap
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.IngredientList
import com.digestapi.capture.domain.OutgoingChange
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.RemoteDoubt
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.ServerProduct
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.VersionPhoto
import com.digestapi.capture.domain.Withdrawal
import com.digestapi.capture.storage.VersionContent
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred

/** Servidor inventado. Contesta con [results], en orden, y después acepta todo. */
internal class FakeServer : Server {
    val sent = mutableListOf<OutgoingChange>()
    val contents = mutableListOf<VersionContent>()
    val photoHashes = mutableListOf<String>()
    val results = ArrayDeque<SendResult>()
    var keyReply: Reply<Unit> = Reply.Ok(Unit)

    override suspend fun checkKey(key: ServerKey) = keyReply

    override suspend fun send(key: ServerKey, item: OutgoingChange, content: VersionContent?, photo: (VersionPhoto) -> ByteArray): SendResult {
        sent += item
        content?.let { found ->
            contents += found
            photoHashes += found.version.photos.map { MessageDigest.getInstance("SHA-256").digest(photo(it)).joinToString("") { b -> "%02x".format(b) } }
        }
        return results.removeFirstOrNull() ?: SendResult.Applied
    }

    /** Lo que hay en la base. Con [lookupReply], contesta siempre eso. */
    val products = mutableMapOf<Barcode, ServerProduct>()
    val stored = mutableMapOf<String, ByteArray>()
    val asked = mutableListOf<String>()
    var lookupReply: Reply<ServerProduct?>? = null
    var hold: CompletableDeferred<Unit>? = null

    override suspend fun lookup(key: ServerKey, barcode: Barcode): Reply<ServerProduct?> {
        asked += barcode.value
        hold?.await()
        return lookupReply ?: Reply.Ok(products[barcode])
    }

    var tableReply: Reply<TableDownload?> = Reply.Ok(null)
    val etags = mutableListOf<String?>()

    /** Nulos: no contesta. */
    var synonyms: List<Synonym>? = null
    var doubts: List<RemoteDoubt>? = null
    var whileAsking: suspend () -> Unit = {}

    override suspend fun table(etag: String?): Reply<TableDownload?> {
        etags += etag
        return tableReply
    }

    override suspend fun synonyms(key: ServerKey): Reply<List<Synonym>> {
        whileAsking()
        return synonyms?.let { Reply.Ok(it) } ?: Reply.Failed(ProblemKind.NETWORK)
    }

    override suspend fun doubts(key: ServerKey): Reply<List<RemoteDoubt>> = doubts?.let { Reply.Ok(it) } ?: Reply.Failed(ProblemKind.NETWORK)

    override suspend fun photo(key: ServerKey, sha256: String): Reply<ByteArray> =
        stored[sha256]?.let { Reply.Ok(it) } ?: Reply.Failed(ProblemKind.NETWORK)
}

/** Producto inventado que solo está en el servidor, con una foto por versión. */
internal fun FakeServer.add(barcode: Barcode, vararg texts: String, withdrawal: Withdrawal? = null, name: String = "Sopa"): ServerProduct {
    val versions = texts.mapIndexed { index, text ->
        val image = ByteArrayOutputStream().also { out ->
            Bitmap.createBitmap(40 + index, 60, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, out)
        }.toByteArray()
        val sha256 = MessageDigest.getInstance("SHA-256").digest(image).joinToString("") { "%02x".format(it) }
        stored[sha256] = image
        Version(
            barcode, index + 1, name, "", text, IngredientList.parse(text), AllergenAnswer.Listed(setOf(Allergen.FISH)), AllergenAnswer.Unchecked,
            listOf(VersionPhoto("", sha256)), if (index == 0) Reason.FIRST else Reason.LABEL_CHANGED, "Bea", Instant.parse("2026-11-12T10:00:00Z"), "t",
        )
    }
    return ServerProduct(Product(versions, withdrawal), emptyList()).also { products[barcode] = it }
}
