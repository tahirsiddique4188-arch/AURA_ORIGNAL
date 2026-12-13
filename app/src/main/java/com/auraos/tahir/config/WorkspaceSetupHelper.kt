package com.auraos.tahir.config

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.UUID

/**
 * AURA OS v10.0 FINAL — Complete Google Ecosystem A-to-Z Apps Script Bridge Setup Helper.
 * Unlocks 12 full Google Cloud Services in 1 paste:
 * Gmail, Drive, Docs, Sheets, Slides, Forms, Calendar, Contacts, Tasks, Translate, Maps & YouTube.
 */
object WorkspaceSetupHelper {

    const val APPS_SCRIPT_CREATE_URL = "https://script.google.com/home/projects/create"

    fun ensureToken(existing: String): String {
        val clean = existing.trim()
        if (clean.isNotEmpty()) return clean
        return "aura_" + UUID.randomUUID().toString().replace("-", "").take(12)
    }

    fun buildReadyScript(token: String): String {
        val safeToken = ensureToken(token)
        return """
const SECRET_TOKEN = "$safeToken";

function doPost(e) {
  try {
    const req = JSON.parse((e && e.postData && e.postData.contents) ? e.postData.contents : "{}");
    const token = String(req.token || "").trim();
    if (token !== SECRET_TOKEN) {
      return jsonOut({ ok: false, error: "Unauthorized token." });
    }
    const service = String(req.service || "").toLowerCase();
    const action = String(req.action || "").toLowerCase();
    const payload = req.payload || {};

    if (service === "system" && action === "ping") {
      return jsonOut({ ok: true, message: "AURA OS v10.0 Full Google A-to-Z Bridge Online (12 Services)!" });
    }
    if (service === "gmail") return handleGmail(action, payload);
    if (service === "drive") return handleDrive(action, payload);
    if (service === "docs") return handleDocs(action, payload);
    if (service === "sheets") return handleSheets(action, payload);
    if (service === "slides") return handleSlides(action, payload);
    if (service === "forms") return handleForms(action, payload);
    if (service === "calendar") return handleCalendar(action, payload);
    if (service === "contacts") return handleContacts(action, payload);
    if (service === "tasks") return handleTasks(action, payload);
    if (service === "translate") return handleTranslate(action, payload);
    if (service === "maps") return handleMaps(action, payload);
    if (service === "youtube") return handleYouTube(action, payload);

    return jsonOut({ ok: false, error: "Unsupported service: " + service });
  } catch (err) {
    return jsonOut({ ok: false, error: "Bridge error: " + err.message });
  }
}

function handleGmail(action, p) {
  if (action === "read_inbox" || action === "search_emails") {
    const query = p.query ? String(p.query) : "in:inbox";
    const limit = Math.min(Number(p.limit || 6), 12);
    const threads = GmailApp.search(query, 0, limit);
    const items = threads.map(function (t) {
      const m = t.getMessages()[t.getMessageCount() - 1];
      return {
        from: m.getFrom(),
        subject: m.getSubject(),
        date: String(m.getDate()),
        snippet: m.getPlainBody().slice(0, 180).replace(/\s+/g, " ")
      };
    });
    return jsonOut({ ok: true, count: items.length, emails: items, summary: "Found " + items.length + " email(s)." });
  }
  if (action === "send_email") {
    const to = String(p.to || "").trim();
    const subject = String(p.subject || "Message from AURA OS").trim();
    const body = String(p.body || "").trim();
    if (!to || !body) return jsonOut({ ok: false, error: "Missing to or body." });
    GmailApp.sendEmail(to, subject, body);
    return jsonOut({ ok: true, summary: "Email sent to " + to + "." });
  }
  if (action === "reply_email") {
    const q = String(p.query || p.to || "").trim();
    const body = String(p.body || "").trim();
    const threads = GmailApp.search(q || "in:inbox", 0, 1);
    if (!threads.length) return jsonOut({ ok: false, error: "No matching email thread found." });
    threads[0].reply(body);
    return jsonOut({ ok: true, summary: "Replied to '" + threads[0].getFirstMessageSubject() + "'." });
  }
  if (action === "create_draft") {
    GmailApp.createDraft(String(p.to || ""), String(p.subject || "Draft"), String(p.body || ""));
    return jsonOut({ ok: true, summary: "Gmail draft saved." });
  }
  if (action === "mark_read" || action === "trash_email") {
    const q = String(p.query || p.to || "in:inbox").trim();
    const threads = GmailApp.search(q, 0, 3);
    threads.forEach(function (t) {
      if (action === "trash_email") t.moveToTrash();
      else t.markRead();
    });
    return jsonOut({ ok: true, summary: "Updated " + threads.length + " email thread(s)." });
  }
  return jsonOut({ ok: false, error: "Unknown Gmail action: " + action });
}

function handleDrive(action, p) {
  if (action === "search_drive" || action === "list_recent") {
    const q = String(p.query || "").trim().split("'").join("");
    const files = (action === "search_drive" && q)
      ? DriveApp.searchFiles("title contains '" + q + "' and trashed = false")
      : DriveApp.getFiles();
    const list = [];
    while (files.hasNext() && list.length < 10) {
      const f = files.next();
      list.push({ name: f.getName(), url: f.getUrl(), mime: f.getMimeType() });
    }
    return jsonOut({ ok: true, files: list, summary: "Found " + list.length + " Drive file(s)." });
  }
  if (action === "create_folder") {
    const name = String(p.title || p.query || "AURA Folder").trim();
    const folder = DriveApp.createFolder(name);
    return jsonOut({ ok: true, url: folder.getUrl(), summary: "Created Drive folder '" + name + "'." });
  }
  if (action === "create_file") {
    const name = String(p.title || "AURA_Note.txt").trim();
    const content = String(p.content || "").trim();
    const file = DriveApp.createFile(name, content, MimeType.PLAIN_TEXT);
    return jsonOut({ ok: true, url: file.getUrl(), summary: "Created Drive file '" + name + "'." });
  }
  if (action === "read_file") {
    const q = String(p.query || p.title || "").trim();
    const it = DriveApp.getFilesByName(q);
    if (!it.hasNext()) return jsonOut({ ok: false, error: "File not found: " + q });
    const f = it.next();
    const txt = f.getBlob().getDataAsString().slice(0, 2000);
    return jsonOut({ ok: true, content: txt, url: f.getUrl(), summary: "Read '" + f.getName() + "'." });
  }
  if (action === "share_file") {
    const q = String(p.title || p.query || "").trim();
    const email = String(p.email || p.to || "").trim();
    const it = DriveApp.getFilesByName(q);
    if (!it.hasNext()) return jsonOut({ ok: false, error: "File not found: " + q });
    const f = it.next();
    if (email) f.addEditor(email);
    else f.setSharing(DriveApp.Access.ANYONE_WITH_LINK, DriveApp.Permission.VIEW);
    return jsonOut({ ok: true, url: f.getUrl(), summary: "Shared '" + f.getName() + "'." });
  }
  if (action === "delete_file") {
    const q = String(p.query || p.title || "").trim();
    const it = DriveApp.getFilesByName(q);
    if (!it.hasNext()) return jsonOut({ ok: false, error: "File not found: " + q });
    it.next().setTrashed(true);
    return jsonOut({ ok: true, summary: "Moved '" + q + "' to Trash." });
  }
  if (action === "save_brain") {
    const fileName = "AURA_OS_Master_Brain.json";
    const content = String(p.content || "{}");
    const existing = DriveApp.getFilesByName(fileName);
    let file;
    if (existing.hasNext()) {
      file = existing.next();
      file.setContent(content);
    } else {
      file = DriveApp.createFile(fileName, content, MimeType.PLAIN_TEXT);
    }
    return jsonOut({ ok: true, url: file.getUrl(), summary: "Saved AURA Master Brain to Google Drive." });
  }
  if (action === "load_brain") {
    const existing = DriveApp.getFilesByName("AURA_OS_Master_Brain.json");
    if (!existing.hasNext()) {
      return jsonOut({ ok: false, error: "No AURA_OS_Master_Brain.json found in Drive yet." });
    }
    const content = existing.next().getBlob().getDataAsString();
    return jsonOut({ ok: true, content: content, summary: "Loaded AURA Master Brain from Google Drive." });
  }
  return jsonOut({ ok: false, error: "Unknown Drive action: " + action });
}

function handleDocs(action, p) {
  if (action === "create_doc") {
    const title = String(p.title || ("AURA Note " + new Date().toLocaleDateString())).trim();
    const doc = DocumentApp.create(title);
    doc.getBody().setText(String(p.content || "").trim());
    doc.saveAndClose();
    return jsonOut({ ok: true, url: doc.getUrl(), summary: "Created Google Doc '" + title + "'." });
  }
  if (action === "append_doc" || action === "read_doc") {
    const title = String(p.title || p.query || "").trim();
    const it = DriveApp.getFilesByName(title);
    if (!it.hasNext()) return jsonOut({ ok: false, error: "Google Doc not found: " + title });
    const doc = DocumentApp.openById(it.next().getId());
    if (action === "append_doc") {
      doc.getBody().appendParagraph(String(p.content || "").trim());
      doc.saveAndClose();
      return jsonOut({ ok: true, url: doc.getUrl(), summary: "Appended text to Doc '" + title + "'." });
    }
    return jsonOut({ ok: true, url: doc.getUrl(), content: doc.getBody().getText().slice(0, 2000), summary: "Read Google Doc '" + title + "'." });
  }
  return jsonOut({ ok: false, error: "Unknown Docs action: " + action });
}

function handleSheets(action, p) {
  const sheetName = String(p.sheet_name || p.title || "AURA_OS_Tracker").trim();
  const ss = findOrCreateSpreadsheet(sheetName);
  const sheet = ss.getActiveSheet();
  if (action === "create_sheet") {
    return jsonOut({ ok: true, url: ss.getUrl(), summary: "Ready Google Sheet '" + sheetName + "'." });
  }
  if (action === "append_row") {
    const values = Array.isArray(p.values) ? p.values : [new Date().toISOString(), String(p.text || p.content || "")];
    sheet.appendRow(values);
    return jsonOut({ ok: true, url: ss.getUrl(), summary: "Saved row to Sheet '" + sheetName + "'." });
  }
  if (action === "read_sheet") {
    const lastRow = Math.min(sheet.getLastRow(), 15);
    const lastCol = Math.min(sheet.getLastColumn(), 8);
    const data = (lastRow > 0 && lastCol > 0) ? sheet.getRange(1, 1, lastRow, lastCol).getValues() : [];
    return jsonOut({ ok: true, url: ss.getUrl(), rows: data, summary: "Read " + data.length + " rows." });
  }
  if (action === "clear_sheet") {
    sheet.clear();
    return jsonOut({ ok: true, url: ss.getUrl(), summary: "Cleared Sheet '" + sheetName + "'." });
  }
  return jsonOut({ ok: false, error: "Unknown Sheets action: " + action });
}

function handleSlides(action, p) {
  const title = String(p.title || "AURA OS Presentation").trim();
  if (action === "create_presentation") {
    const pres = SlidesApp.create(title);
    const slide = pres.getSlides()[0];
    if (p.content) {
      slide.insertTextBox(String(p.content), 60, 140, 580, 200);
    }
    return jsonOut({ ok: true, url: pres.getUrl(), summary: "Created Google Slides '" + title + "'." });
  }
  if (action === "add_slide") {
    const it = DriveApp.getFilesByName(title);
    if (!it.hasNext()) return jsonOut({ ok: false, error: "Presentation not found: " + title });
    const pres = SlidesApp.openById(it.next().getId());
    const slide = pres.appendSlide(SlidesApp.PredefinedLayout.TITLE_AND_BODY);
    const shapes = slide.getShapes();
    if (shapes[0]) shapes[0].getText().setText(String(p.subject || "New Slide"));
    if (shapes[1]) shapes[1].getText().setText(String(p.content || ""));
    return jsonOut({ ok: true, url: pres.getUrl(), summary: "Added slide to '" + title + "'." });
  }
  return jsonOut({ ok: false, error: "Unknown Slides action: " + action });
}

function handleForms(action, p) {
  const title = String(p.title || "AURA OS Form").trim();
  if (action === "create_form") {
    const form = FormApp.create(title);
    if (p.content) {
      String(p.content).split(",").forEach(function (q) {
        if (q.trim()) form.addTextItem().setTitle(q.trim());
      });
    }
    return jsonOut({ ok: true, url: form.getPublishedUrl(), summary: "Created Google Form '" + title + "'." });
  }
  return jsonOut({ ok: false, error: "Unknown Forms action: " + action });
}

function handleCalendar(action, p) {
  const cal = CalendarApp.getDefaultCalendar();
  if (action === "list_today" || action === "list_upcoming") {
    const now = new Date();
    const start = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 0, 0, 0);
    const days = action === "list_upcoming" ? 7 : 1;
    const end = new Date(start.getTime() + days * 86400000 - 1000);
    const events = cal.getEvents(start, end).map(function (ev) {
      return { title: ev.getTitle(), start: ev.getStartTime().toLocaleString(), end: ev.getEndTime().toLocaleTimeString() };
    });
    return jsonOut({ ok: true, events: events, summary: "Found " + events.length + " calendar event(s)." });
  }
  if (action === "create_event") {
    const title = String(p.title || "AURA Event").trim();
    const startTime = p.start_iso ? new Date(p.start_iso) : new Date(Date.now() + 3600000);
    const endTime = p.end_iso ? new Date(p.end_iso) : new Date(startTime.getTime() + 3600000);
    const ev = cal.createEvent(title, startTime, endTime);
    return jsonOut({ ok: true, summary: "Scheduled '" + ev.getTitle() + "' on Google Calendar." });
  }
  if (action === "delete_event") {
    const q = String(p.title || p.query || "").toLowerCase();
    const now = new Date();
    const end = new Date(now.getTime() + 14 * 86400000);
    const evs = cal.getEvents(now, end).filter(function (e) { return e.getTitle().toLowerCase().indexOf(q) >= 0; });
    if (!evs.length) return jsonOut({ ok: false, error: "No matching upcoming event found." });
    evs[0].deleteEvent();
    return jsonOut({ ok: true, summary: "Deleted calendar event '" + evs[0].getTitle() + "'." });
  }
  return jsonOut({ ok: false, error: "Unknown Calendar action: " + action });
}

function handleContacts(action, p) {
  if (typeof People === "undefined") {
    return jsonOut({ ok: false, error: "Enable 'People API' under Services (+) in Apps Script for Cloud Google Contacts." });
  }
  if (action === "search_contacts") {
    const res = People.People.searchContacts({ query: String(p.query || ""), readMask: "names,emailAddresses,phoneNumbers" });
    const items = (res.results || []).slice(0, 6).map(function (r) {
      const person = r.person || {};
      return {
        name: (person.names && person.names[0]) ? person.names[0].displayName : "",
        email: (person.emailAddresses && person.emailAddresses[0]) ? person.emailAddresses[0].value : "",
        phone: (person.phoneNumbers && person.phoneNumbers[0]) ? person.phoneNumbers[0].value : ""
      };
    });
    return jsonOut({ ok: true, contacts: items, summary: "Found " + items.length + " Google Contact(s)." });
  }
  return jsonOut({ ok: false, error: "Unknown Contacts action: " + action });
}

function handleTasks(action, p) {
  if (typeof Tasks === "undefined") {
    return jsonOut({ ok: false, error: "Enable 'Tasks API' under Services (+) in Apps Script for Cloud Google Tasks." });
  }
  if (action === "list_tasks") {
    const res = Tasks.Tasks.list("@default", { showCompleted: false, maxResults: 10 });
    const items = (res.items || []).map(function (t) { return { id: t.id, title: t.title }; });
    return jsonOut({ ok: true, tasks: items, summary: "You have " + items.length + " Google Task(s)." });
  }
  if (action === "create_task") {
    const title = String(p.title || p.content || "AURA Task").trim();
    const created = Tasks.Tasks.insert({ title: title }, "@default");
    return jsonOut({ ok: true, id: created.id, summary: "Added Google Task '" + title + "'." });
  }
  return jsonOut({ ok: false, error: "Unknown Tasks action: " + action });
}

function handleTranslate(action, p) {
  const text = String(p.content || p.query || "").trim();
  const targetLang = String(p.subject || "bn").trim();
  if (!text) return jsonOut({ ok: false, error: "Missing text to translate." });
  const translated = LanguageApp.translate(text, "", targetLang);
  return jsonOut({ ok: true, translated: translated, summary: "Translated (" + targetLang + "): " + translated });
}

function handleMaps(action, p) {
  const dest = String(p.query || p.title || "").trim();
  if (action === "geocode") {
    const geo = Maps.newGeocoder().geocode(dest);
    const first = (geo.results && geo.results[0]) ? geo.results[0] : null;
    if (!first) return jsonOut({ ok: false, error: "Location not found: " + dest });
    return jsonOut({ ok: true, address: first.formatted_address, location: first.geometry.location, summary: first.formatted_address });
  }
  const origin = String(p.subject || "Kolkata").trim();
  const dir = Maps.newDirectionFinder().setOrigin(origin).setDestination(dest).getDirections();
  const leg = (dir.routes && dir.routes[0] && dir.routes[0].legs && dir.routes[0].legs[0]) ? dir.routes[0].legs[0] : null;
  if (!leg) return jsonOut({ ok: false, error: "No directions found to " + dest });
  return jsonOut({ ok: true, distance: leg.distance.text, duration: leg.duration.text, summary: leg.distance.text + " (" + leg.duration.text + ") to " + leg.end_address });
}

function handleYouTube(action, p) {
  if (typeof YouTube === "undefined") {
    return jsonOut({
      ok: false,
      error: "Enable 'YouTube Data API v3' under Services (+) in Google Apps Script to use YouTube channel actions."
    });
  }
  if (action === "my_channel") {
    const res = YouTube.Channels.list("snippet,statistics", { mine: true });
    const ch = (res.items && res.items[0]) ? res.items[0] : null;
    if (!ch) return jsonOut({ ok: false, error: "No YouTube channel found on this account." });
    return jsonOut({
      ok: true,
      title: ch.snippet.title,
      subscribers: ch.statistics.subscriberCount,
      views: ch.statistics.viewCount,
      videos: ch.statistics.videoCount,
      summary: ch.snippet.title + ": " + ch.statistics.subscriberCount + " subscribers, " + ch.statistics.viewCount + " views, " + ch.statistics.videoCount + " videos."
    });
  }
  if (action === "search" || action === "recent_videos") {
    const q = String(p.query || "").trim();
    const opts = q ? { q: q, type: "video", maxResults: 5 } : { forMine: true, type: "video", maxResults: 5, order: "date" };
    const res = YouTube.Search.list("snippet", opts);
    const items = (res.items || []).map(function (v) {
      return { title: v.snippet.title, videoId: v.id.videoId, channel: v.snippet.channelTitle };
    });
    return jsonOut({ ok: true, videos: items, summary: "Found " + items.length + " YouTube video(s)." });
  }
  return jsonOut({ ok: false, error: "Unknown YouTube action: " + action });
}

function findOrCreateSpreadsheet(name) {
  const files = DriveApp.getFilesByName(name);
  if (files.hasNext()) return SpreadsheetApp.open(files.next());
  return SpreadsheetApp.create(name);
}

function jsonOut(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}
""".trimIndent()
    }

    fun copyReadyScriptToClipboard(context: Context, token: String): String {
        val ensured = ensureToken(token)
        val script = buildReadyScript(ensured)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("AURA_Workspace_Bridge_GS", script))
        return ensured
    }

    fun openAppsScriptCreatePage(context: Context) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(APPS_SCRIPT_CREATE_URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun grabWebAppUrlFromClipboard(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val raw = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        val match = Regex("""https://script\.google\.com/macros/s/[A-Za-z0-9_-]+/exec""").find(raw)
        return match?.value
    }
}
