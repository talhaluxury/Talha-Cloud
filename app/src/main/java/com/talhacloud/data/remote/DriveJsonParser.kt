package com.talhacloud.data.remote

import org.json.JSONException
import org.json.JSONObject

/** Pure parsing of Drive v3 JSON bodies. Kept separate from HTTP so it can be unit tested. */
object DriveJsonParser {

    fun parseAbout(body: String): DriveAboutResponse {
        val json = JSONObject(body)
        val user = json.optJSONObject("user")
        val quota = json.optJSONObject("storageQuota")
        return DriveAboutResponse(
            userEmail = user?.optStringOrNull("emailAddress"),
            userDisplayName = user?.optStringOrNull("displayName"),
            storageQuota = quota?.let {
                StorageQuotaResponse(
                    limit = it.optStringOrNull("limit")?.toLongOrNull(),
                    usage = it.optStringOrNull("usage")?.toLongOrNull(),
                )
            },
        )
    }

    fun parseFile(body: String): DriveFileResponse = fileFrom(JSONObject(body))

    fun parseFileList(body: String): List<DriveFileResponse> {
        val files = JSONObject(body).optJSONArray("files") ?: return emptyList()
        return (0 until files.length()).mapNotNull { index ->
            try {
                fileFrom(files.getJSONObject(index))
            } catch (e: JSONException) {
                null
            }
        }
    }

    /** Returns the first `error.errors[].reason` of a Drive error body, or null. */
    fun parseErrorReason(body: String?): String? {
        if (body.isNullOrBlank()) return null
        return try {
            JSONObject(body).optJSONObject("error")?.optJSONArray("errors")
                ?.optJSONObject(0)?.optStringOrNull("reason")
        } catch (e: JSONException) {
            null
        }
    }

    private fun fileFrom(json: JSONObject) = DriveFileResponse(
        id = json.getString("id"),
        name = json.optString("name", ""),
        mimeType = json.optStringOrNull("mimeType"),
        trashed = json.optBoolean("trashed", false),
    )

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null
}
