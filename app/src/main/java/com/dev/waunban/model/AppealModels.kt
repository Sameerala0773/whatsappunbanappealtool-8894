package com.dev.waunban.model

enum class SubmissionStatus(val code: String, val labelAr: String) {
    PENDING("PENDING", "قيد الانتظار"),
    UNBANNED("UNBANNED", "تم فك الحظر"),
    STILL_BANNED("STILL_BANNED", "لا يزال محظوراً");

    companion object {
        fun fromCode(code: String): SubmissionStatus {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: PENDING
        }
    }
}

data class SubmissionRecord(
    val phone: String,
    val normalized: String,
    val timestamp: String,
    val status: String = SubmissionStatus.PENDING.code
)

data class QueryResultItem(
    val phone: String,
    val normalized: String,
    val statusLabel: String,
    val isUnbanned: Boolean
)

data class AppealTemplate(
    val id: Int,
    val body: String,
    val isDefault: Boolean = false
)

data class AppConfig(
    val supportEmail: String = "support@support.whatsapp.com",
    val dailyQuotaLimit: Int = 100,
    val defaultSubject: String = "My WhatsApp account was banned by mistake",
    val gasWebAppUrl: String = ""
)
