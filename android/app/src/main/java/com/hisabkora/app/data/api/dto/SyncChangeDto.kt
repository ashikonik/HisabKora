package com.hisabkora.app.data.api.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The change the device pushes to the server: either a full transaction
 * body or a deletion.
 *
 * The wire shape has no discriminator — the backend's `SyncChangeSchema`
 * is a structural Zod union, and it picks the tombstone branch on
 * `deleted === true`. So the discriminator here is the same field, read
 * the same way.
 *
 * [SyncChange.Upsert] and [SyncChange.Tombstone] are separate classes on
 * purpose. When they were one class with defaults, a caller that forgot to
 * set `amountMinor` pushed a valid-looking ৳0.00 expense and a caller that
 * forgot `merchant` pushed a row reading "DELETED"; the server stores
 * both as though the user had entered them. Splitting the types makes
 * those mistakes compile errors.
 */
@Serializable(with = SyncChangeSerializer::class)
sealed interface SyncChange {
    val id: String

    /** A transaction body the device is reporting. */
    data class Upsert(
        override val id: String,
        val kind: String,
        val amountMinor: Long,
        val currency: String,
        val merchant: String,
        val note: String? = null,
        val occurredAt: String,
        val updatedAt: String? = null,
    ) : SyncChange

    /** A deletion. The local row is already gone, so there is no body. */
    data class Tombstone(
        override val id: String,
        val updatedAt: String? = null,
    ) : SyncChange
}

/**
 * Serializes [SyncChange] in the backend's structural-union shape.
 *
 * Encoding writes `deleted: true` for a tombstone and omits it for an
 * upsert, matching `TombstoneSchema` / `UpsertSchema`. Decoding picks
 * the branch from `deleted`.
 */
object SyncChangeSerializer : KSerializer<SyncChange> {

    override val descriptor: SerialDescriptor =
        JsonObject.serializer().descriptor

    override fun serialize(encoder: Encoder, value: SyncChange) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: error("SyncChangeSerializer only supports JSON")
        when (value) {
            is SyncChange.Upsert -> jsonEncoder.encodeJsonElement(
                buildJsonObject {
                    put("id", JsonPrimitive(value.id))
                    put("kind", JsonPrimitive(value.kind))
                    put("amountMinor", JsonPrimitive(value.amountMinor))
                    put("currency", JsonPrimitive(value.currency))
                    put("merchant", JsonPrimitive(value.merchant))
                    value.note?.let { put("note", JsonPrimitive(it)) }
                    put("occurredAt", JsonPrimitive(value.occurredAt))
                    value.updatedAt?.let { put("updatedAt", JsonPrimitive(it)) }
                }
            )

            is SyncChange.Tombstone -> jsonEncoder.encodeJsonElement(
                buildJsonObject {
                    put("id", JsonPrimitive(value.id))
                    put("deleted", JsonPrimitive(true))
                    value.updatedAt?.let { put("updatedAt", JsonPrimitive(it)) }
                }
            )
        }
    }

    override fun deserialize(decoder: Decoder): SyncChange {
        val jsonDecoder = decoder as? JsonDecoder
            ?: error("SyncChangeSerializer only supports JSON")
        val obj = jsonDecoder.decodeJsonElement() as JsonObject

        val id = obj.getValue("id").jsonPrimitive.content
        val updatedAt = obj["updatedAt"]?.jsonPrimitive?.content

        val deleted = obj["deleted"]?.jsonPrimitive?.content == "true"
        if (deleted) {
            return SyncChange.Tombstone(id = id, updatedAt = updatedAt)
        }

        return SyncChange.Upsert(
            id = id,
            kind = obj.getValue("kind").jsonPrimitive.content,
            amountMinor = obj.getValue("amountMinor").jsonPrimitive.content.toLong(),
            currency = obj.getValue("currency").jsonPrimitive.content,
            merchant = obj.getValue("merchant").jsonPrimitive.content,
            note = obj["note"]?.jsonPrimitive?.content,
            occurredAt = obj.getValue("occurredAt").jsonPrimitive.content,
            updatedAt = updatedAt,
        )
    }
}
