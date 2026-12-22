package id.botolarus.app.core

import org.json.JSONObject

data class MediaAttachment(
    val mime: String,
    val dataB64: String,
    val durationMs: Int? = null,
)

data class ComposeRequest(
    val channelType: ChannelType,
    val category: String = "KOMUNITAS",
    val priorityTier: Int = 2,
    val title: String = "",
    val text: String = "",
    val action: String = "",
    val recipientCode: String? = null,
    val media: MediaAttachment? = null,
)

/** Membentuk plaintext JSON yang nanti dienkripsi menjadi ciphertext bundle. */
object PayloadBuilder {
    fun mediaKind(media: MediaAttachment?): String = when {
        media == null -> "text"
        media.mime.startsWith("audio/") -> "audio"
        media.mime.startsWith("image/") -> "photo"
        else -> "text"
    }

    private fun mediaJson(media: MediaAttachment): JSONObject {
        val obj = JSONObject()
        obj.put("mime", media.mime)
        obj.put("data_b64", media.dataB64)
        if (media.durationMs != null) obj.put("duration_ms", media.durationMs)
        return obj
    }

    fun buildJson(request: ComposeRequest, alias: String, replyToCode: String?): String {
        val payload = JSONObject()
        if (request.channelType == ChannelType.PRIVATE) {
            payload.put("kind", mediaKind(request.media))
            if (request.title.isNotBlank()) payload.put("title", request.title.trim())
            if (request.text.isNotBlank()) payload.put("text", request.text.trim())
            payload.put("alias", alias)
            if (!replyToCode.isNullOrBlank()) payload.put("reply_to", replyToCode)
            if (request.media != null) payload.put("media", mediaJson(request.media))
        } else {
            payload.put("kind", "report")
            payload.put("category", request.category)
            payload.put("title", request.title.trim())
            payload.put("text", request.text.trim())
            payload.put("action", request.action.trim())
            payload.put("alias", alias)
            if (request.media != null) payload.put("media", mediaJson(request.media))
        }
        return payload.toString()
    }

    fun buildBytes(request: ComposeRequest, alias: String, replyToCode: String?): ByteArray =
        buildJson(request, alias, replyToCode).toByteArray(Charsets.UTF_8)

    fun summary(request: ComposeRequest): String {
        val title = request.title.trim()
        if (title.isNotEmpty()) return title.take(80)
        val text = request.text.trim()
        if (text.isNotEmpty()) return text.take(64)
        return when (mediaKind(request.media)) {
            "audio" -> "Pesan suara"
            "photo" -> "Foto"
            else -> "Botol tanpa judul"
        }
    }

    fun estimatedBytes(request: ComposeRequest, alias: String = "Warga Nusantara", replyToCode: String? = null): Int =
        buildBytes(request, alias, replyToCode).size
}
