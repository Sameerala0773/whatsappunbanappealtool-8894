package com.dev.waunban

import android.content.Context
import com.dev.waunban.model.AppConfig
import com.dev.waunban.model.QueryResultItem
import com.dev.waunban.model.SubmissionRecord
import com.dev.waunban.model.SubmissionStatus
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

class AppealStorage(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    companion object {
        private const val PREFS_NAME = "wa_unban_prefs"
        private const val KEY_QUOTA = "remaining_quota"
        private const val KEY_LAST_RESET_DATE = "last_reset_date"
        private const val KEY_UNBLOCKED = "unblocked_numbers_json"
        private const val KEY_HISTORY = "submission_history_json"
        private const val KEY_TEMPLATES = "appeal_templates_json"
        private const val KEY_SUBJECT = "email_subject"
        private const val KEY_GAS_URL = "gas_webapp_url"
        const val DEFAULT_DAILY_QUOTA = 100
        const val DEFAULT_SUBJECT = "My WhatsApp account was banned by mistake"

        val DEFAULT_TEMPLATES = listOf(
            "Hello WhatsApp Support Team,\nMy WhatsApp account ({phone}) was banned by mistake. I always follow WhatsApp's Terms of Service. Please review my account and remove the ban as soon as possible.\nThank you.",
            "Dear WhatsApp Support,\nI believe my phone number {phone} was banned incorrectly. I rely on WhatsApp to stay in touch with family and work. Kindly check and reactivate my account.\nBest regards.",
            "Hello,\nMy WhatsApp number {phone} is currently showing as banned. I have not violated any policies. Could you please review and restore access to my account?\nThanks for your help."
        )

        fun normalizeDigits(phone: String): String {
            return phone.replace(Regex("[^0-9]"), "")
        }

        fun uniqueStrings(items: List<String>): List<String> {
            val seen = LinkedHashSet<String>()
            for (item in items) {
                val trimmed = item.trim()
                if (trimmed.isNotEmpty()) {
                    seen.add(trimmed)
                }
            }
            return seen.toList()
        }
    }

    init {
        autoResetDailyQuotaIfNeeded()
    }

    private fun today(): String = dateFormat.format(Date())

    private fun autoResetDailyQuotaIfNeeded() {
        val lastDate = prefs.getString(KEY_LAST_RESET_DATE, null)
        val current = today()
        if (lastDate != current) {
            prefs.edit()
                .putInt(KEY_QUOTA, DEFAULT_DAILY_QUOTA)
                .putString(KEY_LAST_RESET_DATE, current)
                .apply()
        }
    }

    fun getConfig(): AppConfig {
        return AppConfig(
            dailyQuotaLimit = DEFAULT_DAILY_QUOTA,
            defaultSubject = getSubject(),
            gasWebAppUrl = getGasUrl()
        )
    }

    // Matches code.gs: getUsage()
    fun getUsage(): Int {
        autoResetDailyQuotaIfNeeded()
        return prefs.getInt(KEY_QUOTA, DEFAULT_DAILY_QUOTA)
    }

    fun decrementUsage(): Int {
        val next = (getUsage() - 1).coerceAtLeast(0)
        prefs.edit().putInt(KEY_QUOTA, next).apply()
        return next
    }

    fun setQuota(value: Int) {
        prefs.edit()
            .putInt(KEY_QUOTA, value.coerceAtLeast(0))
            .putString(KEY_LAST_RESET_DATE, today())
            .apply()
    }

    // Matches code.gs: resetData()
    fun resetData() {
        prefs.edit()
            .putInt(KEY_QUOTA, DEFAULT_DAILY_QUOTA)
            .putString(KEY_LAST_RESET_DATE, today())
            .apply()
    }

    // Matches code.gs: unblockCount()
    fun unblockCount(): Int = getUnblockedNormalizedSet().size

    fun getUnblockedNormalizedSet(): Set<String> {
        val raw = prefs.getString(KEY_UNBLOCKED, "[]") ?: "[]"
        val arr = JSONArray(raw)
        val set = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val v = arr.optString(i)
            if (v.isNotEmpty()) set.add(v)
        }
        return set
    }

    private fun saveUnblockedNormalizedSet(set: Set<String>) {
        val arr = JSONArray()
        set.forEach { arr.put(it) }
        prefs.edit().putString(KEY_UNBLOCKED, arr.toString()).apply()
    }

    fun markUnblocked(phones: List<String>): Int {
        val existing = getUnblockedNormalizedSet().toMutableSet()
        var added = 0
        for (phone in phones) {
            val digits = normalizeDigits(phone)
            if (digits.length >= 7 && existing.add(digits)) {
                added++
            }
        }
        saveUnblockedNormalizedSet(existing)
        syncHistoryStatuses(existing)
        return added
    }

    // Matches code.gs: successfulUnblock() parsing logic
    fun parseSupportReplyAndImport(emailText: String): List<String> {
        if (!emailText.contains("removed the ban", ignoreCase = true)) {
            return emptyList()
        }
        val cleaned = emailText
            .replace(Regex("request\\s*#\\S+", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]*>"), " ")
            .replace(Regex("\\b\\d+\\s+days\\b", RegexOption.IGNORE_CASE), " ")

        val matches = Regex("\\+?\\d[\\d\\s\\-()]{6,18}\\d").findAll(cleaned)
            .map { it.value.trim() }
            .filter { normalizeDigits(it).length in 7..15 }
            .toList()

        val uniqueDigits = uniqueStrings(matches.map { normalizeDigits(it) })
        markUnblocked(uniqueDigits)
        return uniqueDigits
    }

    // Matches code.gs: queryState(phoneNumArray)
    fun queryState(phoneNumbers: List<String>): List<QueryResultItem> {
        val unblocked = getUnblockedNormalizedSet()
        val submittedSet = getHistory().map { it.normalized }.toSet()
        return phoneNumbers.map { raw ->
            val digits = normalizeDigits(raw)
            val isUnbanned = unblocked.contains(digits)
            val status = when {
                digits.isEmpty() -> "رقم غير صالح"
                isUnbanned -> SubmissionStatus.UNBANNED.labelAr
                submittedSet.contains(digits) -> "لا يزال محظوراً (بانتظار الرد)"
                else -> "لا يزال محظوراً (غير مسجل)"
            }
            QueryResultItem(raw, digits, status, isUnbanned)
        }
    }

    fun recordSubmission(phone: String) {
        val digits = normalizeDigits(phone)
        val unblocked = getUnblockedNormalizedSet()
        val status = if (unblocked.contains(digits)) {
            SubmissionStatus.UNBANNED.code
        } else {
            SubmissionStatus.PENDING.code
        }
        val now = dateTimeFormat.format(Date())

        val current = getHistory().toMutableList()
        current.add(0, SubmissionRecord(phone.trim(), digits, now, status))
        saveHistory(current)
    }

    fun getHistory(): List<SubmissionRecord> {
        val raw = prefs.getString(KEY_HISTORY, "[]") ?: "[]"
        val arr = JSONArray(raw)
        val list = mutableListOf<SubmissionRecord>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            list.add(
                SubmissionRecord(
                    phone = obj.optString("phone"),
                    normalized = obj.optString("normalized"),
                    timestamp = obj.optString("timestamp"),
                    status = obj.optString("status", SubmissionStatus.PENDING.code)
                )
            )
        }
        return list
    }

    private fun saveHistory(items: List<SubmissionRecord>) {
        val arr = JSONArray()
        for (item in items.take(500)) {
            val obj = JSONObject()
                .put("phone", item.phone)
                .put("normalized", item.normalized)
                .put("timestamp", item.timestamp)
                .put("status", item.status)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    private fun syncHistoryStatuses(unblockedDigits: Set<String>) {
        val updated = getHistory().map { record ->
            if (unblockedDigits.contains(record.normalized)) {
                record.copy(status = SubmissionStatus.UNBANNED.code)
            } else {
                record
            }
        }
        saveHistory(updated)
    }

    fun clearHistory() {
        prefs.edit().putString(KEY_HISTORY, "[]").apply()
    }

    fun getTemplates(): List<String> {
        val raw = prefs.getString(KEY_TEMPLATES, null) ?: return DEFAULT_TEMPLATES
        val arr = JSONArray(raw)
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val t = arr.optString(i).trim()
            if (t.isNotEmpty()) list.add(t)
        }
        return if (list.isEmpty()) DEFAULT_TEMPLATES else list
    }

    fun addTemplate(template: String) {
        val list = getTemplates().toMutableList()
        list.add(template.trim())
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString(KEY_TEMPLATES, arr.toString()).apply()
    }

    fun resetTemplates() {
        val arr = JSONArray()
        DEFAULT_TEMPLATES.forEach { arr.put(it) }
        prefs.edit().putString(KEY_TEMPLATES, arr.toString()).apply()
    }

    // Matches code.gs: unBlockTemplate(phone)
    fun pickRandomTemplate(phone: String): String {
        val list = getTemplates()
        val chosen = list[Random.nextInt(list.size)]
        return if (chosen.contains("{phone}")) {
            chosen.replace("{phone}", phone)
        } else {
            "$chosen\nMy WhatsApp number: $phone"
        }
    }

    fun getSubject(): String {
        return prefs.getString(KEY_SUBJECT, DEFAULT_SUBJECT) ?: DEFAULT_SUBJECT
    }

    fun saveSubject(subject: String) {
        val value = subject.trim().ifEmpty { DEFAULT_SUBJECT }
        prefs.edit().putString(KEY_SUBJECT, value).apply()
    }

    fun getGasUrl(): String {
        return prefs.getString(KEY_GAS_URL, "") ?: ""
    }

    fun saveGasUrl(url: String) {
        prefs.edit().putString(KEY_GAS_URL, url.trim()).apply()
    }
}
