package com.perol.asdpl.pixivez.data.backup

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal sealed class PreferenceValue {
    abstract val value: Any

    @Serializable
    @SerialName("string")
    data class Text(
        override val value: String,
    ) : PreferenceValue()

    @Serializable
    @SerialName("int")
    data class Integer(
        override val value: Int,
    ) : PreferenceValue()

    @Serializable
    @SerialName("long")
    data class LongInteger(
        override val value: Long,
    ) : PreferenceValue()

    @Serializable
    @SerialName("float")
    data class Decimal(
        val bits: Int,
    ) : PreferenceValue() {
        // Preserve every Float value while keeping the backup valid JSON.
        override val value: Float get() = Float.fromBits(bits)
    }

    @Serializable
    @SerialName("boolean")
    data class Flag(
        override val value: Boolean,
    ) : PreferenceValue()

    @Serializable
    @SerialName("stringSet")
    data class TextSet(
        override val value: Set<String>,
    ) : PreferenceValue()

    companion object {
        fun fromPreferences(values: Map<String, *>): Map<String, PreferenceValue> =
            values.mapValues { (key, value) ->
                when (value) {
                    is String -> Text(value)
                    is Int -> Integer(value)
                    is Long -> LongInteger(value)
                    is Float -> Decimal(value.toRawBits())
                    is Boolean -> Flag(value)
                    is Set<*> -> TextSet(value.map { it as String }.toSet())
                    else -> error("Unsupported preference value for $key")
                }
            }
    }
}
