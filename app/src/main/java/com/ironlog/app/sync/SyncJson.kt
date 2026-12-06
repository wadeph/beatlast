package com.ironlog.app.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

object SyncJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun <T> encode(serializer: kotlinx.serialization.KSerializer<T>, value: T): JsonObject =
        json.encodeToJsonElement(serializer, value).jsonObject

    fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, payload: JsonObject): T =
        json.decodeFromJsonElement(serializer, payload)
}
