package com.auraos.tahir.brain

import android.content.Context
import android.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Direct Native Google Ecosystem REST API Client (AURA OS v18.7.0).
 * Reuses the user's single Google OAuth2 token from DirectDriveBrainClient to directly execute
 * Gmail, Google Drive, Docs, Sheets, Slides, Forms, Calendar, Tasks, Contacts, and YouTube Data API v3
 * with zero paid middleware or third-party servers.
 */
object GoogleEcosystemClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    val ALL_ECOSYSTEM_SCOPES = listOf(
        "https://www.googleapis.com/auth/userinfo.email",
        "https://www.googleapis.com/auth/drive",
        "https://www.googleapis.com/auth/gmail.modify",
        "https://www.googleapis.com/auth/documents",
        "https://www.googleapis.com/auth/spreadsheets",
        "https://www.googleapis.com/auth/presentations",
        "https://www.googleapis.com/auth/forms.body",
        "https://www.googleapis.com/auth/calendar",
        "https://www.googleapis.com/auth/tasks",
        "https://www.googleapis.com/auth/contacts",
        "https://www.googleapis.com/auth/youtube"
    )

    fun isApiBackedService(service: String, action: String): Boolean {
        val svc = service.trim().lowercase()
        val act = action.trim().lowercase()
        if (svc == "youtube" && (act.contains("play") || act.contains("short") || act == "open")) {
            return false
        }
        return svc in setOf(
            "gmail", "mail", "email",
            "drive", "google_drive",
            "docs", "doc", "google_docs",
            "sheets", "sheet", "google_sheets",
            "slides", "slide", "google_slides",
            "forms", "form", "google_forms",
            "calendar", "google_calendar",
            "tasks", "task", "google_tasks",
            "contacts", "contact", "google_contacts",
            "youtube", "yt"
        )
    }

    suspend fun execute(
        context: Context,
        serviceRaw: String,
        actionRaw: String,
        target: String = "",
        content: String = "",
        subject: String = ""
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!DirectDriveBrainClient.isConnected(context)) {
            return@withContext false to "Google account is not connected yet. Open Settings > Google Ecosystem & Drive Brain and tap Connect Google."
        }
        val token = DirectDriveBrainClient.getValidAccessToken(context)
            ?: return@withContext false to "Google OAuth token expired. Please reconnect Google in Settings."

        val service = serviceRaw.trim().lowercase()
        val action = actionRaw.trim().lowercase()

        try {
            when (service) {
                "gmail", "mail", "email" -> handleGmail(token, action, target, content, subject)
                "drive", "google_drive" -> handleDrive(token, action, target, content)
                "docs", "doc", "google_docs" -> handleDocs(token, action, target, content)
                "sheets", "sheet", "google_sheets" -> handleSheets(token, action, target, content, subject)
                "slides", "slide", "google_slides" -> handleSlides(token, action, target, content, subject)
                "forms", "form", "google_forms" -> handleForms(token, action, target, content)
                "calendar", "google_calendar" -> handleCalendar(token, action, target, content, subject)
                "tasks", "task", "google_tasks" -> handleTasks(token, action, target, content)
                "contacts", "contact", "google_contacts" -> handleContacts(token, action, target, content, subject)
                "youtube", "yt" -> handleYouTube(token, action, target, content, subject)
                else -> false to "Unsupported Google API service: $service"
            }
        } catch (e: Exception) {
            false to "Google $service error: ${e.message ?: "network error"}"
        }
    }

    // ==================== GMAIL ====================
    private fun handleGmail(
        token: String,
        action: String,
        target: String,
        content: String,
        subject: String
    ): Pair<Boolean, String> {
        return when {
            action.contains("send") || action.contains("reply") -> {
                val to = target.trim()
                if (to.isBlank() || !to.contains("@")) {
                    return false to "Please provide a valid recipient email address in target."
                }
                val subj = subject.ifBlank { "Message from AURA OS" }
                val body = content.ifBlank { target }
                val rawMime = buildString {
                    append("To: ").append(to).append("\r\n")
                    append("Subject: ").append(subj).append("\r\n")
                    append("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
                    append(body)
                }
                val encoded = Base64.encodeToString(
                    rawMime.toByteArray(Charsets.UTF_8),
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
                )
                val payload = JsonObject().apply { addProperty("raw", encoded) }
                val (code, resp) = apiPost(token, "https://gmail.googleapis.com/gmail/v1/users/me/messages/send", payload)
                if (code in 200..299) {
                    true to "Email sent to $to (Subject: $subj)."
                } else {
                    false to formatApiError("Gmail API", code, resp)
                }
            }
            action.contains("draft") -> {
                val to = target.trim()
                val subj = subject.ifBlank { "Draft from AURA OS" }
                val rawMime = buildString {
                    if (to.isNotBlank()) append("To: ").append(to).append("\r\n")
                    append("Subject: ").append(subj).append("\r\n")
                    append("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
                    append(content)
                }
                val encoded = Base64.encodeToString(
                    rawMime.toByteArray(Charsets.UTF_8),
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
                )
                val payload = JsonObject().apply {
                    add("message", JsonObject().apply { addProperty("raw", encoded) })
                }
                val (code, resp) = apiPost(token, "https://gmail.googleapis.com/gmail/v1/users/me/drafts", payload)
                if (code in 200..299) {
                    true to "Gmail draft created (Subject: $subj)."
                } else {
                    false to formatApiError("Gmail API", code, resp)
                }
            }
            action.contains("trash") || action.contains("delete") -> {
                val q = target.ifBlank { content }.trim()
                if (q.isBlank()) return false to "Specify a subject or sender query to trash."
                val msgId = findFirstGmailMessageId(token, q)
                    ?: return false to "No email found matching '$q'."
                val (code, resp) = apiPost(token, "https://gmail.googleapis.com/gmail/v1/users/me/messages/$msgId/trash", JsonObject())
                if (code in 200..299) true to "Moved matching email ('$q') to Gmail Trash."
                else false to formatApiError("Gmail API", code, resp)
            }
            action.contains("mark_read") -> {
                val q = target.ifBlank { "is:unread" }.trim()
                val msgId = findFirstGmailMessageId(token, q)
                    ?: return false to "No unread email found matching '$q'."
                val payload = JsonObject().apply {
                    add("removeLabelIds", JsonArray().apply { add("UNREAD") })
                }
                val (code, resp) = apiPost(token, "https://gmail.googleapis.com/gmail/v1/users/me/messages/$msgId/modify", payload)
                if (code in 200..299) true to "Marked email ('$q') as read."
                else false to formatApiError("Gmail API", code, resp)
            }
            else -> {
                val query = target.ifBlank { content }.trim()
                val qParam = if (query.isNotBlank()) "&q=${enc(query)}" else ""
                val (code, resp) = apiGet(token, "https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=5$qParam")
                if (code !in 200..299) return false to formatApiError("Gmail API", code, resp)
                val msgs = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("messages")
                if (msgs == null || msgs.size() == 0) {
                    return true to if (query.isBlank()) "Your Gmail inbox is empty." else "No emails found matching '$query'."
                }
                val lines = mutableListOf<String>()
                for (i in 0 until minOf(msgs.size(), 5)) {
                    val id = msgs[i].asJsonObject.get("id")?.asString ?: continue
                    val (mc, mResp) = apiGet(
                        token,
                        "https://gmail.googleapis.com/gmail/v1/users/me/messages/$id?format=metadata&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date"
                    )
                    if (mc in 200..299) {
                        val mObj = JsonParser.parseString(mResp).asJsonObject
                        val snippet = mObj.get("snippet")?.asString.orEmpty().take(90)
                        val headers = mObj.getAsJsonObject("payload")?.getAsJsonArray("headers")
                        var from = ""
                        var subj = "(No Subject)"
                        headers?.forEach { h ->
                            val ho = h.asJsonObject
                            when (ho.get("name")?.asString?.lowercase()) {
                                "from" -> from = ho.get("value")?.asString.orEmpty().substringBefore("<").trim()
                                "subject" -> subj = ho.get("value")?.asString.orEmpty()
                            }
                        }
                        lines.add("${i + 1}. From: $from | Subject: $subj | $snippet")
                    }
                }
                true to "Gmail results:\n${lines.joinToString("\n")}"
            }
        }
    }

    private fun findFirstGmailMessageId(token: String, query: String): String? {
        val (code, resp) = apiGet(token, "https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=1&q=${enc(query)}")
        if (code !in 200..299) return null
        val arr = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("messages") ?: return null
        return if (arr.size() > 0) arr[0].asJsonObject.get("id")?.asString else null
    }

    // ==================== GOOGLE DRIVE ====================
    private fun handleDrive(token: String, action: String, target: String, content: String): Pair<Boolean, String> {
        return when {
            action.contains("folder") -> {
                val name = target.ifBlank { "AURA_Folder" }
                val meta = JsonObject().apply {
                    addProperty("name", name)
                    addProperty("mimeType", "application/vnd.google-apps.folder")
                }
                val (code, resp) = apiPost(token, "https://www.googleapis.com/drive/v3/files?fields=id,name,webViewLink", meta)
                if (code in 200..299) {
                    val obj = JsonParser.parseString(resp).asJsonObject
                    val link = obj.get("webViewLink")?.asString.orEmpty()
                    true to "Created Google Drive folder '$name'. $link".trim()
                } else false to formatApiError("Google Drive API", code, resp)
            }
            action.contains("create_file") -> {
                val name = target.ifBlank { "AURA_Note.txt" }
                val boundary = "aura_drive_${System.currentTimeMillis()}"
                val metaJson = JsonObject().apply { addProperty("name", name) }.toString()
                val multipart = buildString {
                    append("--$boundary\r\n")
                    append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                    append(metaJson).append("\r\n")
                    append("--$boundary\r\n")
                    append("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
                    append(content).append("\r\n")
                    append("--$boundary--")
                }
                val req = Request.Builder()
                    .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,webViewLink")
                    .header("Authorization", "Bearer $token")
                    .post(multipart.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
                    .build()
                http.newCall(req).execute().use { r ->
                    val body = r.body?.string().orEmpty()
                    if (r.isSuccessful) {
                        val link = JsonParser.parseString(body).asJsonObject.get("webViewLink")?.asString.orEmpty()
                        true to "Created Drive file '$name'. $link".trim()
                    } else false to formatApiError("Google Drive API", r.code, body)
                }
            }
            action.contains("read") -> {
                val file = findDriveFile(token, target.ifBlank { content }, null)
                    ?: return false to "Could not find Drive file matching '$target'."
                val id = file.first
                val mime = file.third
                val url = if (mime == "application/vnd.google-apps.document") {
                    "https://www.googleapis.com/drive/v3/files/$id/export?mimeType=text/plain"
                } else {
                    "https://www.googleapis.com/drive/v3/files/$id?alt=media"
                }
                val (code, resp) = apiGet(token, url)
                if (code in 200..299) {
                    true to "Content of '${file.second}':\n${resp.take(1600)}"
                } else false to formatApiError("Google Drive API", code, resp)
            }
            action.contains("delete") || action.contains("trash") -> {
                val file = findDriveFile(token, target.ifBlank { content }, null)
                    ?: return false to "Could not find Drive file matching '$target'."
                val payload = JsonObject().apply { addProperty("trashed", true) }
                val (code, resp) = apiPatch(token, "https://www.googleapis.com/drive/v3/files/${file.first}", payload)
                if (code in 200..299) true to "Moved Drive file '${file.second}' to Trash."
                else false to formatApiError("Google Drive API", code, resp)
            }
            else -> {
                val qText = target.ifBlank { content }.trim()
                val driveQ = if (qText.isNotBlank()) {
                    "name contains '${qText.replace("'", "\\'")}' and trashed=false"
                } else {
                    "trashed=false"
                }
                val url = "https://www.googleapis.com/drive/v3/files?q=${enc(driveQ)}&orderBy=modifiedTime%20desc&pageSize=8&fields=files(id,name,mimeType,webViewLink)"
                val (code, resp) = apiGet(token, url)
                if (code !in 200..299) return false to formatApiError("Google Drive API", code, resp)
                val files = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("files")
                if (files == null || files.size() == 0) {
                    return true to "No Drive files found."
                }
                val lines = (0 until files.size()).map { i ->
                    val f = files[i].asJsonObject
                    val n = f.get("name")?.asString.orEmpty()
                    val t = f.get("mimeType")?.asString.orEmpty().substringAfterLast(".")
                    "${i + 1}. $n ($t)"
                }
                true to "Google Drive files:\n${lines.joinToString("\n")}"
            }
        }
    }

    private fun findDriveFile(token: String, query: String, mimeFilter: String?): Triple<String, String, String>? {
        val clean = query.trim()
        if (clean.isBlank()) return null
        val parts = mutableListOf("trashed=false")
        if (!mimeFilter.isNullOrBlank()) parts.add("mimeType='$mimeFilter'")
        parts.add("name contains '${clean.replace("'", "\\'")}'")
        val url = "https://www.googleapis.com/drive/v3/files?q=${enc(parts.joinToString(" and "))}&orderBy=modifiedTime%20desc&pageSize=1&fields=files(id,name,mimeType)"
        val (code, resp) = apiGet(token, url)
        if (code !in 200..299) return null
        val files = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("files") ?: return null
        if (files.size() == 0) return null
        val f = files[0].asJsonObject
        return Triple(
            f.get("id")?.asString.orEmpty(),
            f.get("name")?.asString.orEmpty(),
            f.get("mimeType")?.asString.orEmpty()
        )
    }

    // ==================== GOOGLE DOCS ====================
    private fun handleDocs(token: String, action: String, target: String, content: String): Pair<Boolean, String> {
        return when {
            action.contains("read") -> {
                val doc = findDriveFile(token, target.ifBlank { content }, "application/vnd.google-apps.document")
                    ?: return false to "Google Doc '$target' not found."
                val (code, resp) = apiGet(token, "https://www.googleapis.com/drive/v3/files/${doc.first}/export?mimeType=text/plain")
                if (code in 200..299) true to "Google Doc '${doc.second}':\n${resp.take(1800)}"
                else false to formatApiError("Google Docs API", code, resp)
            }
            action.contains("append") -> {
                val doc = findDriveFile(token, target, "application/vnd.google-apps.document")
                    ?: return false to "Google Doc '$target' not found to append."
                val batch = JsonObject().apply {
                    add("requests", JsonArray().apply {
                        add(JsonObject().apply {
                            add("insertText", JsonObject().apply {
                                add("endOfSegmentLocation", JsonObject())
                                addProperty("text", "\n$content")
                            })
                        })
                    })
                }
                val (code, resp) = apiPost(token, "https://docs.googleapis.com/v1/documents/${doc.first}:batchUpdate", batch)
                if (code in 200..299) true to "Appended text to Google Doc '${doc.second}'."
                else false to formatApiError("Google Docs API", code, resp)
            }
            else -> {
                val title = target.ifBlank { "AURA Document" }
                val createBody = JsonObject().apply { addProperty("title", title) }
                val (code, resp) = apiPost(token, "https://docs.googleapis.com/v1/documents", createBody)
                if (code !in 200..299) return false to formatApiError("Google Docs API", code, resp)
                val docId = JsonParser.parseString(resp).asJsonObject.get("documentId")?.asString.orEmpty()
                if (docId.isNotBlank() && content.isNotBlank()) {
                    val batch = JsonObject().apply {
                        add("requests", JsonArray().apply {
                            add(JsonObject().apply {
                                add("insertText", JsonObject().apply {
                                    add("location", JsonObject().apply { addProperty("index", 1) })
                                    addProperty("text", content)
                                })
                            })
                        })
                    }
                    apiPost(token, "https://docs.googleapis.com/v1/documents/$docId:batchUpdate", batch)
                }
                true to "Created Google Doc '$title' (https://docs.google.com/document/d/$docId/edit)."
            }
        }
    }

    // ==================== GOOGLE SHEETS ====================
    private fun handleSheets(
        token: String,
        action: String,
        target: String,
        content: String,
        subject: String
    ): Pair<Boolean, String> {
        return when {
            action.contains("create") -> {
                val title = target.ifBlank { "AURA Sheet" }
                val body = JsonObject().apply {
                    add("properties", JsonObject().apply { addProperty("title", title) })
                }
                val (code, resp) = apiPost(token, "https://sheets.googleapis.com/v4/spreadsheets", body)
                if (code !in 200..299) return false to formatApiError("Google Sheets API", code, resp)
                val sheetId = JsonParser.parseString(resp).asJsonObject.get("spreadsheetId")?.asString.orEmpty()
                if (sheetId.isNotBlank() && content.isNotBlank()) {
                    appendSheetRows(token, sheetId, content)
                }
                true to "Created Google Sheet '$title' (https://docs.google.com/spreadsheets/d/$sheetId/edit)."
            }
            action.contains("read") -> {
                val sheet = findDriveFile(token, target.ifBlank { content }, "application/vnd.google-apps.spreadsheet")
                    ?: return false to "Google Sheet '$target' not found."
                val range = subject.ifBlank { "A1:Z25" }
                val (code, resp) = apiGet(token, "https://sheets.googleapis.com/v4/spreadsheets/${sheet.first}/values/${enc(range)}")
                if (code !in 200..299) return false to formatApiError("Google Sheets API", code, resp)
                val values = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("values")
                if (values == null || values.size() == 0) return true to "Sheet '${sheet.second}' is empty."
                val rows = (0 until minOf(values.size(), 15)).map { r ->
                    values[r].asJsonArray.joinToString(" | ") { it.asString }
                }
                true to "Google Sheet '${sheet.second}':\n${rows.joinToString("\n")}"
            }
            else -> {
                val sheet = findDriveFile(token, target, "application/vnd.google-apps.spreadsheet")
                    ?: return false to "Google Sheet '$target' not found. Use create_sheet first."
                val (ok, msg) = appendSheetRows(token, sheet.first, content)
                if (ok) true to "Added row to Google Sheet '${sheet.second}': $content"
                else false to msg
            }
        }
    }

    private fun appendSheetRows(token: String, sheetId: String, rawRows: String): Pair<Boolean, String> {
        val valuesArr = JsonArray()
        rawRows.lines().filter { it.isNotBlank() }.forEach { line ->
            val rowArr = JsonArray()
            line.split(",").forEach { cell -> rowArr.add(cell.trim()) }
            valuesArr.add(rowArr)
        }
        val body = JsonObject().apply { add("values", valuesArr) }
        val (code, resp) = apiPost(
            token,
            "https://sheets.googleapis.com/v4/spreadsheets/$sheetId/values/A1:append?valueInputOption=USER_ENTERED",
            body
        )
        return if (code in 200..299) true to "Appended" else false to formatApiError("Google Sheets API", code, resp)
    }

    // ==================== GOOGLE SLIDES ====================
    private fun handleSlides(
        token: String,
        action: String,
        target: String,
        content: String,
        subject: String
    ): Pair<Boolean, String> {
        val title = target.ifBlank { "AURA Presentation" }
        val body = JsonObject().apply { addProperty("title", title) }
        val (code, resp) = apiPost(token, "https://slides.googleapis.com/v1/presentations", body)
        if (code !in 200..299) return false to formatApiError("Google Slides API", code, resp)
        val presId = JsonParser.parseString(resp).asJsonObject.get("presentationId")?.asString.orEmpty()
        if (presId.isNotBlank() && (content.isNotBlank() || subject.isNotBlank())) {
            val slideId = "aura_slide_${System.currentTimeMillis()}"
            val titleId = "${slideId}_t"
            val bodyId = "${slideId}_b"
            val batch = JsonObject().apply {
                add("requests", JsonArray().apply {
                    add(JsonObject().apply {
                        add("createSlide", JsonObject().apply {
                            addProperty("objectId", slideId)
                            add("slideLayoutReference", JsonObject().apply { addProperty("predefinedLayout", "TITLE_AND_BODY") })
                            add("placeholderIdMappings", JsonArray().apply {
                                add(JsonObject().apply {
                                    add("layoutPlaceholder", JsonObject().apply { addProperty("type", "TITLE"); addProperty("index", 0) })
                                    addProperty("objectId", titleId)
                                })
                                add(JsonObject().apply {
                                    add("layoutPlaceholder", JsonObject().apply { addProperty("type", "BODY"); addProperty("index", 0) })
                                    addProperty("objectId", bodyId)
                                })
                            })
                        })
                    })
                    if (subject.isNotBlank()) {
                        add(JsonObject().apply {
                            add("insertText", JsonObject().apply {
                                addProperty("objectId", titleId)
                                addProperty("text", subject)
                            })
                        })
                    }
                    if (content.isNotBlank()) {
                        add(JsonObject().apply {
                            add("insertText", JsonObject().apply {
                                addProperty("objectId", bodyId)
                                addProperty("text", content)
                            })
                        })
                    }
                })
            }
            apiPost(token, "https://slides.googleapis.com/v1/presentations/$presId:batchUpdate", batch)
        }
        return true to "Created Google Slides presentation '$title' (https://docs.google.com/presentation/d/$presId/edit)."
    }

    // ==================== GOOGLE FORMS ====================
    private fun handleForms(token: String, action: String, target: String, content: String): Pair<Boolean, String> {
        val title = target.ifBlank { "AURA Form" }
        val body = JsonObject().apply {
            add("info", JsonObject().apply {
                addProperty("title", title)
                addProperty("documentTitle", title)
            })
        }
        val (code, resp) = apiPost(token, "https://forms.googleapis.com/v1/forms", body)
        if (code !in 200..299) return false to formatApiError("Google Forms API", code, resp)
        val obj = JsonParser.parseString(resp).asJsonObject
        val formId = obj.get("formId")?.asString.orEmpty()
        val uri = obj.get("responderUri")?.asString.orEmpty()
        if (formId.isNotBlank() && content.isNotBlank()) {
            val qs = content.split(",", "\n").map { it.trim() }.filter { it.isNotBlank() }
            if (qs.isNotEmpty()) {
                val reqs = JsonArray()
                qs.forEachIndexed { idx, q ->
                    reqs.add(JsonObject().apply {
                        add("createItem", JsonObject().apply {
                            add("item", JsonObject().apply {
                                addProperty("title", q)
                                add("questionItem", JsonObject().apply {
                                    add("question", JsonObject().apply {
                                        addProperty("required", false)
                                        add("textQuestion", JsonObject().apply { addProperty("paragraph", false) })
                                    })
                                })
                            })
                            add("location", JsonObject().apply { addProperty("index", idx) })
                        })
                    })
                }
                apiPost(token, "https://forms.googleapis.com/v1/forms/$formId:batchUpdate", JsonObject().apply { add("requests", reqs) })
            }
        }
        return true to "Created Google Form '$title'. $uri".trim()
    }

    // ==================== GOOGLE CALENDAR ====================
    private fun handleCalendar(
        token: String,
        action: String,
        target: String,
        content: String,
        subject: String
    ): Pair<Boolean, String> {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return when {
            action.contains("create") -> {
                val summary = target.ifBlank { content.ifBlank { "AURA Meeting" } }
                val startMs = System.currentTimeMillis() + 3_600_000L
                val startIso = subject.takeIf { it.contains("T") && it.length >= 16 } ?: isoFmt.format(Date(startMs))
                val endIso = isoFmt.format(Date(startMs + 3_600_000L))
                val body = JsonObject().apply {
                    addProperty("summary", summary)
                    if (content.isNotBlank()) addProperty("description", content)
                    add("start", JsonObject().apply { addProperty("dateTime", startIso) })
                    add("end", JsonObject().apply { addProperty("dateTime", endIso) })
                }
                val (code, resp) = apiPost(token, "https://www.googleapis.com/calendar/v3/calendars/primary/events", body)
                if (code in 200..299) true to "Scheduled Calendar event '$summary' ($startIso)."
                else false to formatApiError("Google Calendar API", code, resp)
            }
            action.contains("delete") -> {
                val nowIso = isoFmt.format(Date())
                val (code, resp) = apiGet(
                    token,
                    "https://www.googleapis.com/calendar/v3/calendars/primary/events?singleEvents=true&orderBy=startTime&timeMin=${enc(nowIso)}&q=${enc(target)}&maxResults=1"
                )
                if (code !in 200..299) return false to formatApiError("Google Calendar API", code, resp)
                val items = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("items")
                if (items == null || items.size() == 0) return false to "No upcoming event found matching '$target'."
                val evId = items[0].asJsonObject.get("id")?.asString.orEmpty()
                val evTitle = items[0].asJsonObject.get("summary")?.asString.orEmpty()
                val (dc, dResp) = apiDelete(token, "https://www.googleapis.com/calendar/v3/calendars/primary/events/$evId")
                if (dc in 200..299) true to "Deleted Calendar event '$evTitle'."
                else false to formatApiError("Google Calendar API", dc, dResp)
            }
            else -> {
                val nowIso = isoFmt.format(Date())
                val (code, resp) = apiGet(
                    token,
                    "https://www.googleapis.com/calendar/v3/calendars/primary/events?singleEvents=true&orderBy=startTime&timeMin=${enc(nowIso)}&maxResults=8"
                )
                if (code !in 200..299) return false to formatApiError("Google Calendar API", code, resp)
                val items = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("items")
                if (items == null || items.size() == 0) return true to "No upcoming Google Calendar events."
                val lines = (0 until items.size()).map { i ->
                    val ev = items[i].asJsonObject
                    val title = ev.get("summary")?.asString.orEmpty().ifBlank { "(No Title)" }
                    val st = ev.getAsJsonObject("start")
                    val whenStr = st?.get("dateTime")?.asString ?: st?.get("date")?.asString.orEmpty()
                    "${i + 1}. $title — $whenStr"
                }
                true to "Upcoming Calendar events:\n${lines.joinToString("\n")}"
            }
        }
    }

    // ==================== GOOGLE TASKS ====================
    private fun handleTasks(token: String, action: String, target: String, content: String): Pair<Boolean, String> {
        return when {
            action.contains("create") || action.contains("add") -> {
                val title = target.ifBlank { content.ifBlank { "AURA Task" } }
                val body = JsonObject().apply {
                    addProperty("title", title)
                    if (content.isNotBlank() && content != title) addProperty("notes", content)
                }
                val (code, resp) = apiPost(token, "https://tasks.googleapis.com/tasks/v1/lists/@default/tasks", body)
                if (code in 200..299) true to "Added Google Task: '$title'."
                else false to formatApiError("Google Tasks API", code, resp)
            }
            action.contains("complete") || action.contains("done") -> {
                val (code, resp) = apiGet(token, "https://tasks.googleapis.com/tasks/v1/lists/@default/tasks?showCompleted=false&maxResults=20")
                if (code !in 200..299) return false to formatApiError("Google Tasks API", code, resp)
                val items = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("items")
                val match = items?.firstOrNull {
                    it.asJsonObject.get("title")?.asString.orEmpty().contains(target, ignoreCase = true)
                }?.asJsonObject ?: return false to "No open Google Task found matching '$target'."
                val id = match.get("id")?.asString.orEmpty()
                val title = match.get("title")?.asString.orEmpty()
                val patch = JsonObject().apply { addProperty("status", "completed") }
                val (pc, pResp) = apiPatch(token, "https://tasks.googleapis.com/tasks/v1/lists/@default/tasks/$id", patch)
                if (pc in 200..299) true to "Completed Google Task '$title'."
                else false to formatApiError("Google Tasks API", pc, pResp)
            }
            else -> {
                val (code, resp) = apiGet(token, "https://tasks.googleapis.com/tasks/v1/lists/@default/tasks?showCompleted=false&maxResults=15")
                if (code !in 200..299) return false to formatApiError("Google Tasks API", code, resp)
                val items = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("items")
                if (items == null || items.size() == 0) return true to "You have no pending Google Tasks."
                val lines = (0 until items.size()).map { i ->
                    "${i + 1}. ${items[i].asJsonObject.get("title")?.asString.orEmpty()}"
                }
                true to "Google Tasks:\n${lines.joinToString("\n")}"
            }
        }
    }

    // ==================== GOOGLE CONTACTS (PEOPLE API) ====================
    private fun handleContacts(
        token: String,
        action: String,
        target: String,
        content: String,
        subject: String
    ): Pair<Boolean, String> {
        return when {
            action.contains("create") || action.contains("add") -> {
                val name = target.ifBlank { "New Contact" }
                val body = JsonObject().apply {
                    add("names", JsonArray().apply {
                        add(JsonObject().apply { addProperty("givenName", name) })
                    })
                    if (content.isNotBlank()) {
                        add("phoneNumbers", JsonArray().apply {
                            add(JsonObject().apply { addProperty("value", content) })
                        })
                    }
                    if (subject.contains("@")) {
                        add("emailAddresses", JsonArray().apply {
                            add(JsonObject().apply { addProperty("value", subject) })
                        })
                    }
                }
                val (code, resp) = apiPost(token, "https://people.googleapis.com/v1/people:createContact", body)
                if (code in 200..299) true to "Saved Google Contact '$name'."
                else false to formatApiError("Google People API", code, resp)
            }
            else -> {
                val q = target.ifBlank { content }.trim()
                val url = "https://people.googleapis.com/v1/people:searchContacts?query=${enc(q)}&readMask=names,phoneNumbers,emailAddresses&pageSize=8"
                val (code, resp) = apiGet(token, url)
                if (code !in 200..299) return false to formatApiError("Google People API", code, resp)
                val results = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("results")
                if (results == null || results.size() == 0) return true to "No Google Contacts matched '$q'."
                val lines = (0 until results.size()).map { i ->
                    val p = results[i].asJsonObject.getAsJsonObject("person")
                    val n = p?.getAsJsonArray("names")?.firstOrNull()?.asJsonObject?.get("displayName")?.asString.orEmpty()
                    val ph = p?.getAsJsonArray("phoneNumbers")?.firstOrNull()?.asJsonObject?.get("value")?.asString.orEmpty()
                    val em = p?.getAsJsonArray("emailAddresses")?.firstOrNull()?.asJsonObject?.get("value")?.asString.orEmpty()
                    "${i + 1}. $n ${if (ph.isNotBlank()) "| $ph" else ""} ${if (em.isNotBlank()) "| $em" else ""}".trim()
                }
                true to "Google Contacts:\n${lines.joinToString("\n")}"
            }
        }
    }

    // ==================== YOUTUBE DATA API v3 ====================
    private fun handleYouTube(
        token: String,
        action: String,
        target: String,
        content: String,
        subject: String
    ): Pair<Boolean, String> {
        return when {
            action.contains("channel") || action.contains("stat") -> {
                val (code, resp) = apiGet(token, "https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics&mine=true")
                if (code !in 200..299) return false to formatApiError("YouTube Data API v3", code, resp)
                val items = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("items")
                if (items == null || items.size() == 0) return true to "No YouTube channel found on this Google account."
                val ch = items[0].asJsonObject
                val title = ch.getAsJsonObject("snippet")?.get("title")?.asString.orEmpty()
                val st = ch.getAsJsonObject("statistics")
                val subs = st?.get("subscriberCount")?.asString.orEmpty()
                val views = st?.get("viewCount")?.asString.orEmpty()
                val vids = st?.get("videoCount")?.asString.orEmpty()
                true to "YouTube Channel '$title': $subs subscribers, $views total views, $vids videos."
            }
            action.contains("create_playlist") -> {
                val title = target.ifBlank { "AURA Playlist" }
                val body = JsonObject().apply {
                    add("snippet", JsonObject().apply {
                        addProperty("title", title)
                        addProperty("description", content.ifBlank { "Created by AURA OS" })
                    })
                    add("status", JsonObject().apply { addProperty("privacyStatus", "private") })
                }
                val (code, resp) = apiPost(token, "https://www.googleapis.com/youtube/v3/playlists?part=snippet,status", body)
                if (code in 200..299) true to "Created YouTube playlist '$title'."
                else false to formatApiError("YouTube Data API v3", code, resp)
            }
            action.contains("playlist") -> {
                val (code, resp) = apiGet(token, "https://www.googleapis.com/youtube/v3/playlists?part=snippet,contentDetails&mine=true&maxResults=10")
                if (code !in 200..299) return false to formatApiError("YouTube Data API v3", code, resp)
                val items = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("items")
                if (items == null || items.size() == 0) return true to "No YouTube playlists found."
                val lines = (0 until items.size()).map { i ->
                    val pl = items[i].asJsonObject
                    val t = pl.getAsJsonObject("snippet")?.get("title")?.asString.orEmpty()
                    val cnt = pl.getAsJsonObject("contentDetails")?.get("itemCount")?.asInt ?: 0
                    "${i + 1}. $t ($cnt videos)"
                }
                true to "Your YouTube playlists:\n${lines.joinToString("\n")}"
            }
            action.contains("like") -> {
                val videoId = resolveYouTubeVideoId(token, target)
                    ?: return false to "Could not find YouTube video for '$target'."
                val req = Request.Builder()
                    .url("https://www.googleapis.com/youtube/v3/videos/rate?id=${enc(videoId)}&rating=like")
                    .header("Authorization", "Bearer $token")
                    .post("".toRequestBody(JSON_MEDIA))
                    .build()
                http.newCall(req).execute().use { r ->
                    if (r.isSuccessful) true to "Liked YouTube video ($videoId)."
                    else false to formatApiError("YouTube Data API v3", r.code, r.body?.string().orEmpty())
                }
            }
            action.contains("comment") -> {
                val videoId = resolveYouTubeVideoId(token, target)
                    ?: return false to "Could not find YouTube video for '$target'."
                val commentText = content.ifBlank { subject }
                if (commentText.isBlank()) return false to "Provide comment text in content."
                val body = JsonObject().apply {
                    add("snippet", JsonObject().apply {
                        addProperty("videoId", videoId)
                        add("topLevelComment", JsonObject().apply {
                            add("snippet", JsonObject().apply { addProperty("textOriginal", commentText) })
                        })
                    })
                }
                val (code, resp) = apiPost(token, "https://www.googleapis.com/youtube/v3/commentThreads?part=snippet", body)
                if (code in 200..299) true to "Posted comment on YouTube video ($videoId)."
                else false to formatApiError("YouTube Data API v3", code, resp)
            }
            else -> {
                val q = target.ifBlank { content }.trim()
                val (code, resp) = apiGet(
                    token,
                    "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=5&q=${enc(q)}"
                )
                if (code !in 200..299) return false to formatApiError("YouTube Data API v3", code, resp)
                val items = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("items")
                if (items == null || items.size() == 0) return true to "No YouTube videos found for '$q'."
                val lines = (0 until items.size()).map { i ->
                    val it = items[i].asJsonObject
                    val vid = it.getAsJsonObject("id")?.get("videoId")?.asString.orEmpty()
                    val sn = it.getAsJsonObject("snippet")
                    val title = sn?.get("title")?.asString.orEmpty()
                    val ch = sn?.get("channelTitle")?.asString.orEmpty()
                    "${i + 1}. $title — $ch (https://youtu.be/$vid)"
                }
                true to "YouTube results for '$q':\n${lines.joinToString("\n")}"
            }
        }
    }

    private fun resolveYouTubeVideoId(token: String, targetOrUrl: String): String? {
        val t = targetOrUrl.trim()
        if (t.isBlank()) return null
        if (t.contains("v=")) return t.substringAfter("v=").substringBefore("&")
        if (t.contains("youtu.be/")) return t.substringAfter("youtu.be/").substringBefore("?")
        if (t.length == 11 && !t.contains(" ")) return t
        val (code, resp) = apiGet(
            token,
            "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=1&q=${enc(t)}"
        )
        if (code !in 200..299) return null
        val items = JsonParser.parseString(resp).asJsonObject.getAsJsonArray("items") ?: return null
        return if (items.size() > 0) items[0].asJsonObject.getAsJsonObject("id")?.get("videoId")?.asString else null
    }

    // ==================== HTTP HELPERS ====================
    private fun apiGet(token: String, url: String): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return http.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
    }

    private fun apiPost(token: String, url: String, payload: JsonObject): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        return http.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
    }

    private fun apiPatch(token: String, url: String, payload: JsonObject): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .patch(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        return http.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
    }

    private fun apiDelete(token: String, url: String): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .delete()
            .build()
        return http.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun formatApiError(apiName: String, code: Int, body: String): String {
        return when (code) {
            401 -> "$apiName authorization expired. Please Disconnect and Connect Google again in Settings."
            403 -> "$apiName permission needed (HTTP 403). Enable $apiName in Google Cloud Console and Sign Out + Sign In once in AURA OS Settings."
            else -> "$apiName error (HTTP $code): ${body.take(160)}"
        }
    }
}
