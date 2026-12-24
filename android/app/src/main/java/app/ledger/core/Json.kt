package app.ledger.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.math.BigDecimal

val LedgerJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
    coerceInputValues = true
    isLenient = true
}

/** The API sends money as decimal strings ("123.40") and sometimes as JSON numbers. */
object BigDecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor = PrimitiveSerialDescriptor("BigDecimal", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): BigDecimal {
        if (decoder is JsonDecoder) {
            val element = decoder.decodeJsonElement()
            return (element as? JsonPrimitive)?.contentOrNull?.toBigDecimalOrNull() ?: BigDecimal.ZERO
        }
        return decoder.decodeString().toBigDecimalOrNull() ?: BigDecimal.ZERO
    }

    override fun serialize(encoder: Encoder, value: BigDecimal) {
        // Send as a JSON string: pydantic parses it exactly, with no float rounding.
        if (encoder is JsonEncoder) encoder.encodeJsonElement(JsonPrimitive(value.toPlainString()))
        else encoder.encodeString(value.toPlainString())
    }
}

typealias Money = @kotlinx.serialization.Serializable(with = BigDecimalSerializer::class) BigDecimal

// ── Tolerant readers for the large analytics payloads ────────────────────────
fun JsonElement?.obj(): JsonObject? = this as? JsonObject
fun JsonElement?.arr(): JsonArray = (this as? JsonArray) ?: JsonArray(emptyList())
fun JsonObject?.o(key: String): JsonObject? = this?.get(key) as? JsonObject
fun JsonObject?.a(key: String): JsonArray = (this?.get(key) as? JsonArray) ?: JsonArray(emptyList())
fun JsonObject?.s(key: String): String? = (this?.get(key) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
fun JsonObject?.n(key: String): BigDecimal? = s(key)?.toBigDecimalOrNull()
fun JsonObject?.d(key: String): Double? = s(key)?.toDoubleOrNull()
fun JsonObject?.i(key: String): Int? = s(key)?.toDoubleOrNull()?.toInt()
fun JsonObject?.b(key: String): Boolean? = (this?.get(key) as? JsonPrimitive)?.booleanOrNull
fun JsonArray.strings(): List<String> = mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
fun JsonArray.objects(): List<JsonObject> = mapNotNull { it as? JsonObject }
fun JsonElement.asNumber(): BigDecimal? = (this as? JsonPrimitive)?.contentOrNull?.toBigDecimalOrNull()
