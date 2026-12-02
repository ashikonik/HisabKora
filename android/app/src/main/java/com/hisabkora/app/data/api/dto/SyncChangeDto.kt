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

@Serializable(with = SyncChangeSerializer::class)
sealed interface SyncChange {
    val id: String

    data class Upsert(
        override val id: String,
        val kind: String,
        val amountMinor: Long,
        val currency: String,
        val merchant: String,
        val category: String = "UNCATEGORISED",
        val accountTag: String = "CASH",
        val note: String? = null,
        val occurredAt: String,
        val source: String = "MANUAL",
        val txnId: String? = null,
        val feeMinor: Long = 0L,
        val reportedBalanceMinor: Long? = null,
        val needsReview: Boolean = false,
        val updatedAt: String? = null,
    ) : SyncChange

    data class Tombstone(
        override val id: String,
        val updatedAt: String? = null,
    ) : SyncChange
}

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
                    put("category", JsonPrimitive(value.category))
                    put("accountTag", JsonPrimitive(value.accountTag))
                    value.note?.let { put("note", JsonPrimitive(it)) }
                    put("occurredAt", JsonPrimitive(value.occurredAt))
                    put("source", JsonPrimitive(value.source))
                    value.txnId?.let { put("txnId", JsonPrimitive(it)) }
                    put("feeMinor", JsonPrimitive(value.feeMinor))
                    value.reportedBalanceMinor?.let { put("reportedBalanceMinor", JsonPrimitive(it)) }
                    put("needsReview", JsonPrimitive(value.needsReview))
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
            category = obj["category"]?.jsonPrimitive?.content ?: "UNCATEGORISED",
            accountTag = obj["accountTag"]?.jsonPrimitive?.content ?: "CASH",
            note = obj["note"]?.jsonPrimitive?.content,
            occurredAt = obj.getValue("occurredAt").jsonPrimitive.content,
            source = obj["source"]?.jsonPrimitive?.content ?: "MANUAL",
            txnId = obj["txnId"]?.jsonPrimitive?.content,
            feeMinor = obj["feeMinor"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
            reportedBalanceMinor = obj["reportedBalanceMinor"]?.jsonPrimitive?.content?.toLongOrNull(),
            needsReview = obj["needsReview"]?.jsonPrimitive?.content == "true",
            updatedAt = updatedAt,
        )
    }
}
