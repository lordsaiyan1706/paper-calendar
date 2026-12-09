package com.papercalendar.data.google

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant

class UnauthorizedException : IOException("Google rejected the access token")
class ApiException(val code: Int, message: String) : IOException("Calendar API error $code: $message")

@Serializable
data class CalendarListResponse(val items: List<CalendarListEntry> = emptyList(), val nextPageToken: String? = null)

@Serializable
data class CalendarListEntry(
    val id: String,
    val summary: String? = null,
    val summaryOverride: String? = null,
    val backgroundColor: String? = null,
    val primary: Boolean = false,
    val selected: Boolean = false,
    val hidden: Boolean = false,
)

@Serializable
data class EventsResponse(val items: List<ApiEvent> = emptyList(), val nextPageToken: String? = null)

@Serializable
data class ApiEvent(
    val id: String,
    val status: String? = null,
    val summary: String? = null,
    val location: String? = null,
    val htmlLink: String? = null,
    val start: ApiTime? = null,
    val end: ApiTime? = null,
)

@Serializable
data class ApiTime(val date: String? = null, val dateTime: String? = null, val timeZone: String? = null)

/** Thin client for the two Calendar API v3 endpoints the widget needs. */
class CalendarApi(private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }
    private val base = "https://www.googleapis.com/calendar/v3/".toHttpUrl()

    suspend fun calendars(token: String): List<CalendarListEntry> {
        val out = ArrayList<CalendarListEntry>()
        var page: String? = null
        do {
            val url = base.newBuilder().addPathSegments("users/me/calendarList")
                .addQueryParameter("minAccessRole", "reader")
                .addQueryParameter("maxResults", "250")
                .apply { page?.let { addQueryParameter("pageToken", it) } }
                .build()
            val res = json.decodeFromString<CalendarListResponse>(get(url, token))
            out += res.items
            page = res.nextPageToken
        } while (page != null)
        return out
    }

    suspend fun events(token: String, calendarId: String, from: Instant, to: Instant): List<ApiEvent> {
        val out = ArrayList<ApiEvent>()
        var page: String? = null
        do {
            val url = base.newBuilder().addPathSegment("calendars").addPathSegment(calendarId).addPathSegment("events")
                .addQueryParameter("timeMin", from.toString())
                .addQueryParameter("timeMax", to.toString())
                .addQueryParameter("singleEvents", "true")
                .addQueryParameter("orderBy", "startTime")
                .addQueryParameter("maxResults", "2500")
                .addQueryParameter("fields", "items(id,status,summary,location,htmlLink,start,end),nextPageToken")
                .apply { page?.let { addQueryParameter("pageToken", it) } }
                .build()
            val res = json.decodeFromString<EventsResponse>(get(url, token))
            out += res.items.filter { it.status != "cancelled" }
            page = res.nextPageToken
        } while (page != null)
        return out
    }

    private suspend fun get(url: HttpUrl, token: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        http.newCall(request).execute().use { res ->
            val body = res.body?.string().orEmpty()
            when {
                res.code == 401 -> throw UnauthorizedException()
                !res.isSuccessful -> throw ApiException(res.code, body.take(200))
                else -> body
            }
        }
    }
}
