package com.tagplay.domain.config

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Deterministic JSON deep-merge, dot-path patching, and diff computation
 * for the 3-tier dual-configuration system (ADR-002).
 */
object ConfigMerger {
    fun deepMerge(
        base: JsonObject,
        override: JsonObject,
    ): JsonObject {
        val merged = LinkedHashMap<String, JsonElement>(base)
        for ((key, overrideValue) in override) {
            val baseValue = merged[key]
            merged[key] =
                if (baseValue is JsonObject && overrideValue is JsonObject) {
                    deepMerge(baseValue, overrideValue)
                } else {
                    overrideValue
                }
        }
        return JsonObject(merged)
    }

    fun setByPath(
        root: JsonObject,
        dotPath: String,
        value: JsonElement,
    ): JsonObject {
        val segments = dotPath.split('.').filter { it.isNotBlank() }
        require(segments.isNotEmpty()) { "Config path must not be empty" }
        return setBySegments(root, segments, 0, value)
    }

    fun removeByPath(
        root: JsonObject,
        dotPath: String,
    ): JsonObject {
        val segments = dotPath.split('.').filter { it.isNotBlank() }
        if (segments.isEmpty()) {
            return root
        }
        return removeBySegments(root, segments, 0)
    }

    fun computeDiffPaths(
        base: JsonObject,
        effective: JsonObject,
        prefix: String = "",
    ): Set<String> {
        val diffs = linkedSetOf<String>()
        val allKeys = base.keys + effective.keys
        for (key in allKeys) {
            val path = if (prefix.isEmpty()) key else "$prefix.$key"
            val baseVal = base[key]
            val effVal = effective[key]
            when {
                baseVal is JsonObject && effVal is JsonObject -> {
                    diffs += computeDiffPaths(baseVal, effVal, path)
                }

                baseVal != effVal -> {
                    diffs += path
                }
            }
        }
        return diffs
    }

    private fun setBySegments(
        current: JsonObject,
        segments: List<String>,
        index: Int,
        value: JsonElement,
    ): JsonObject {
        val key = segments[index]
        val updated = LinkedHashMap<String, JsonElement>(current)
        if (index == segments.lastIndex) {
            updated[key] = value
        } else {
            val child = current[key] as? JsonObject ?: JsonObject(emptyMap())
            updated[key] = setBySegments(child, segments, index + 1, value)
        }
        return JsonObject(updated)
    }

    private fun removeBySegments(
        current: JsonObject,
        segments: List<String>,
        index: Int,
    ): JsonObject {
        val key = segments[index]
        val existing = current[key] ?: return current
        val updated = LinkedHashMap<String, JsonElement>(current)
        if (index == segments.lastIndex) {
            updated.remove(key)
        } else if (existing is JsonObject) {
            val nextChild = removeBySegments(existing, segments, index + 1)
            if (nextChild.isEmpty()) {
                updated.remove(key)
            } else {
                updated[key] = nextChild
            }
        }
        return JsonObject(updated)
    }
}
