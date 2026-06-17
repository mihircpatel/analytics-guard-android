package com.privacyvpn.core.privacy.model

data class TransformResult(
    val originalPayload: ByteArray,
    val transformedPayload: ByteArray?,
    val fieldsTransformed: Int = 0,
    val fieldsMasked: Int = 0,
    val fieldsTokenized: Int = 0,
    val fieldsRedacted: Int = 0,
    val fieldsHashed: Int = 0,
    val rawPacketForwarded: Boolean = false,
    val error: String? = null
) {
    val wasTransformed: Boolean get() = transformedPayload != null

    companion object {
        fun passthrough(payload: ByteArray): TransformResult {
            return TransformResult(
                originalPayload = payload,
                transformedPayload = null,
                rawPacketForwarded = true
            )
        }

        fun failure(payload: ByteArray, error: String): TransformResult {
            return TransformResult(
                originalPayload = payload,
                transformedPayload = null,
                rawPacketForwarded = true,
                error = error
            )
        }
    }
}
