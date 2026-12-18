package com.dev.waunban

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText

class MainActivity : AppCompatActivity() {

    private lateinit var storage: AppealStorage
    private val gasClient = GasSyncClient()

    private lateinit var tvRemainingQuota: TextView
    private lateinit var tvUnblockedCount: TextView
    private lateinit var tvTotalSubmitted: TextView

    private lateinit var panelSubmit: LinearLayout
    private lateinit var panelQuery: LinearLayout
    private lateinit var panelTemplates: LinearLayout
    private lateinit var panelHistory: LinearLayout
    private lateinit var tabLayout: TabLayout
    private lateinit var btnSendViaGas: MaterialButton
    private lateinit var btnSyncFromGas: MaterialButton
    private lateinit var btnTestGas: MaterialButton

    // Submit tab views
    private lateinit var etBatchNumbers: TextInputEditText
    private lateinit var cardQueue: LinearLayout
    private lateinit var tvQueueStatus: TextView
    private lateinit var tvCurrentPhone: TextView
    private lateinit var tvPreviewAppeal: TextView

    // Query tab views
    private lateinit var etQueryNumbers: TextInputEditText
    private lateinit var tvQueryResults: TextView
    private lateinit var etReplyText: TextInputEditText
    private lateinit var tvParseResult: TextView

    // Templates tab views
    private lateinit var etEmailSubject: TextInputEditText
    private lateinit var etNewTemplate: TextInputEditText
    private lateinit var tvTemplatesList: TextView

    // History tab views
    private lateinit var etGasUrl: TextInputEditText
    private lateinit var tvHistoryList: TextView

    private var queueNumbers: List<String> = emptyList()
    private var queueIndex: Int = 0
    private var currentAppealBody: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        storage = AppealStorage(this)
        bindViews()
        setupTabs()
        setupActions()
        refreshDashboard()
        refreshTemplatesView()
        refreshHistoryView()
    }

    private fun bindViews() {
        tvRemainingQuota = findViewById(R.id.tvRemainingQuota)
        tvUnblockedCount = findViewById(R.id.tvUnblockedCount)
        tvTotalSubmitted = findViewById(R.id.tvTotalSubmitted)

        panelSubmit = findViewById(R.id.panelSubmit)
        panelQuery = findViewById(R.id.panelQuery)
        panelTemplates = findViewById(R.id.panelTemplates)
        panelHistory = findViewById(R.id.panelHistory)

        etBatchNumbers = findViewById(R.id.etBatchNumbers)
        cardQueue = findViewById(R.id.cardQueue)
        tvQueueStatus = findViewById(R.id.tvQueueStatus)
        tvCurrentPhone = findViewById(R.id.tvCurrentPhone)
        tvPreviewAppeal = findViewById(R.id.tvPreviewAppeal)

        etQueryNumbers = findViewById(R.id.etQueryNumbers)
        tvQueryResults = findViewById(R.id.tvQueryResults)
        etReplyText = findViewById(R.id.etReplyText)
        tvParseResult = findViewById(R.id.tvParseResult)

        etEmailSubject = findViewById(R.id.etEmailSubject)
        etNewTemplate = findViewById(R.id.etNewTemplate)
        tvTemplatesList = findViewById(R.id.tvTemplatesList)

        etGasUrl = findViewById(R.id.etGasUrl)
        tvHistoryList = findViewById(R.id.tvHistoryList)

        etEmailSubject.setText(storage.getSubject())
        etGasUrl.setText(storage.getGasUrl())
    }

    private fun setupTabs() {
        tabLayout = findViewById(R.id.tabLayout)
        tabLayout.addTab(tabLayout.newTab().setText(getString(R.string.tab_submit)))
        tabLayout.addTab(tabLayout.newTab().setText(getString(R.string.tab_query)))
        tabLayout.addTab(tabLayout.newTab().setText(getString(R.string.tab_templates)))
        tabLayout.addTab(tabLayout.newTab().setText(getString(R.string.tab_history)))

        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                panelSubmit.visibility = if (tab.position == 0) View.VISIBLE else View.GONE
                panelQuery.visibility = if (tab.position == 1) View.VISIBLE else View.GONE
                panelTemplates.visibility = if (tab.position == 2) View.VISIBLE else View.GONE
                panelHistory.visibility = if (tab.position == 3) View.VISIBLE else View.GONE
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
    }

    private fun setupActions() {
        findViewById<MaterialButton>(R.id.btnPrepareQueue).setOnClickListener {
            prepareQueue()
        }

        btnSendViaGas = findViewById(R.id.btnSendViaGas)
        btnSendViaGas.setOnClickListener {
            sendBatchViaGas()
        }

        findViewById<MaterialButton>(R.id.btnSendNext).setOnClickListener {
            sendNextInQueue()
        }

        findViewById<MaterialButton>(R.id.btnCopyAppeal).setOnClickListener {
            copyCurrentAppeal()
        }

        findViewById<MaterialButton>(R.id.btnQueryState).setOnClickListener {
            performStatusQuery()
        }

        btnSyncFromGas = findViewById(R.id.btnSyncFromGas)
        btnSyncFromGas.setOnClickListener {
            syncFromGas(showQueryHint = true)
        }

        findViewById<MaterialButton>(R.id.btnParseReply).setOnClickListener {
            parseSupportReply()
        }

        findViewById<MaterialButton>(R.id.btnSaveSubject).setOnClickListener {
            storage.saveSubject(etEmailSubject.text?.toString().orEmpty())
            toast("تم حفظ عنوان البريد")
        }

        findViewById<MaterialButton>(R.id.btnAddTemplate).setOnClickListener {
            val text = etNewTemplate.text?.toString()?.trim().orEmpty()
            if (text.isEmpty()) {
                toast("الرجاء كتابة نص القالب أولاً")
                return@setOnClickListener
            }
            storage.addTemplate(text)
            etNewTemplate.text?.clear()
            refreshTemplatesView()
            toast("تمت إضافة القالب بنجاح")
        }

        findViewById<MaterialButton>(R.id.btnResetTemplates).setOnClickListener {
            storage.resetTemplates()
            refreshTemplatesView()
            toast("تمت استعادة القوالب الافتراضية")
        }

        findViewById<MaterialButton>(R.id.btnSaveSettings).setOnClickListener {
            storage.saveGasUrl(etGasUrl.text?.toString().orEmpty())
            toast("تم حفظ الإعدادات")
        }

        findViewById<MaterialButton>(R.id.btnResetQuota).setOnClickListener {
            storage.resetData()
            refreshDashboard()
            toast("تمت إعادة تعيين الرصيد اليومي إلى 100")
        }

        btnTestGas = findViewById(R.id.btnTestGas)
        btnTestGas.setOnClickListener {
            storage.saveGasUrl(etGasUrl.text?.toString().orEmpty())
            syncFromGas(showQueryHint = false)
        }

        findViewById<MaterialButton>(R.id.btnClearHistory).setOnClickListener {
            storage.clearHistory()
            refreshDashboard()
            refreshHistoryView()
            toast("تم مسح السجل")
        }
    }

    private fun parsePhoneLines(input: String): List<String> {
        val rawLines = input.split('\n', ',', ';')
            .map { it.trim() }
            .filter { AppealStorage.normalizeDigits(it).length >= 7 }
        return AppealStorage.uniqueStrings(rawLines)
    }

    private fun prepareQueue() {
        val numbers = parsePhoneLines(etBatchNumbers.text?.toString().orEmpty())
        if (numbers.isEmpty()) {
            toast("أدخل رقماً واحداً على الأقل بالصيغة الدولية")
            return
        }
        queueNumbers = numbers
        queueIndex = 0
        cardQueue.visibility = View.VISIBLE
        showCurrentQueueItem()
    }

    private fun showCurrentQueueItem() {
        if (queueIndex >= queueNumbers.size) {
            tvQueueStatus.text = "اكتملت القائمة (${queueNumbers.size}/${queueNumbers.size})"
            tvCurrentPhone.text = "تم إرسال جميع الطلبات في هذه الدفعة"
            tvPreviewAppeal.text = "يمكنك متابعة الردود من تبويب الاستعلام."
            currentAppealBody = ""
            return
        }
        val phone = queueNumbers[queueIndex]
        currentAppealBody = storage.pickRandomTemplate(phone)
        tvQueueStatus.text = "جاهز للإرسال (${queueIndex + 1} من ${queueNumbers.size})"
        tvCurrentPhone.text = phone
        tvPreviewAppeal.text = currentAppealBody
    }

    private fun sendNextInQueue() {
        if (queueIndex >= queueNumbers.size) {
            toast("لا توجد أرقام متبقية في القائمة")
            return
        }
        if (storage.getUsage() <= 0) {
            toast("انتهى الرصيد اليومي (100 طلب). يمكنك إعادة التعيين من الإعدادات.")
            return
        }

        val phone = queueNumbers[queueIndex]
        val subject = storage.getSubject()
        val body = currentAppealBody.ifEmpty { storage.pickRandomTemplate(phone) }
        val supportEmail = getString(R.string.support_email)

        val uri = Uri.parse(
            "mailto:${Uri.encode(supportEmail)}" +
                "?subject=${Uri.encode(subject)}" +
                "&body=${Uri.encode(body)}"
        )
        val intent = Intent(Intent.ACTION_SENDTO, uri)

        try {
            startActivity(Intent.createChooser(intent, "إرسال طلب فك الحظر عبر البريد"))
            storage.decrementUsage()
            storage.recordSubmission(phone)
            queueIndex++
            refreshDashboard()
            refreshHistoryView()
            showCurrentQueueItem()
        } catch (e: Exception) {
            toast("لم يتم العثور على تطبيق بريد إلكتروني مثبت على الجهاز")
        }
    }

    private fun copyCurrentAppeal() {
        if (currentAppealBody.isEmpty()) {
            toast("لا توجد رسالة جاهزة للنسخ")
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("WhatsApp Appeal", currentAppealBody))
        toast("تم نسخ نص الرسالة")
    }

    private fun performStatusQuery() {
        val numbers = parsePhoneLines(etQueryNumbers.text?.toString().orEmpty())
        if (numbers.isEmpty()) {
            toast("أدخل رقماً واحداً على الأقل للاستعلام")
            return
        }
        val results = storage.queryState(numbers)
        val sb = StringBuilder()
        for (item in results) {
            sb.append("• ").append(item.phone).append("  —  ").append(item.statusLabel).append('\n')
        }
        tvQueryResults.visibility = View.VISIBLE
        tvQueryResults.text = sb.toString().trim()
    }

    private fun parseSupportReply() {
        val text = etReplyText.text?.toString().orEmpty()
        if (text.isBlank()) {
            toast("الصق نص رسالة رد الدعم أولاً")
            return
        }
        val found = storage.parseSupportReplyAndImport(text)
        tvParseResult.visibility = View.VISIBLE
        if (found.isEmpty()) {
            tvParseResult.setTextColor(getColor(R.color.status_banned))
            tvParseResult.text = "لم يتم العثور على عبارة \"removed the ban\" مع أرقام صالحة في النص."
        } else {
            tvParseResult.setTextColor(getColor(R.color.status_unbanned))
            tvParseResult.text = "تم تحديث (${found.size}) رقم كـ مفكوك الحظر:\n" + found.joinToString("\n") { "+$it" }
            refreshDashboard()
            refreshHistoryView()
        }
    }

    private fun refreshDashboard() {
        tvRemainingQuota.text = storage.getUsage().toString()
        tvUnblockedCount.text = storage.unblockCount().toString()
        tvTotalSubmitted.text = storage.getHistory().size.toString()
    }

    private fun refreshTemplatesView() {
        val list = storage.getTemplates()
        val sb = StringBuilder()
        list.forEachIndexed { idx, tpl ->
            sb.append("${idx + 1}. ").append(tpl).append("\n\n")
        }
        tvTemplatesList.text = sb.toString().trim()
    }

    private fun refreshHistoryView() {
        val items = storage.getHistory()
        if (items.isEmpty()) {
            tvHistoryList.text = "لا يوجد سجل حتى الآن"
            return
        }
        val sb = StringBuilder()
        for (item in items) {
            val label = if (item.status == "UNBANNED") "تم فك الحظر" else "قيد الانتظار"
            sb.append("• ").append(item.phone)
                .append("  [").append(label).append("]\n")
                .append("  ").append(item.timestamp).append("\n\n")
        }
        tvHistoryList.text = sb.toString().trim()
    }


    private fun resolveGasUrlOrOpenSettings(): String? {
        val typed = etGasUrl.text?.toString()?.trim().orEmpty()
        if (typed.isNotEmpty()) {
            storage.saveGasUrl(typed)
            return typed
        }
        val saved = storage.getGasUrl()
        if (saved.isNotEmpty()) return saved
        tabLayout.getTabAt(3)?.select()
        etGasUrl.requestFocus()
        toast("أدخل رابط Google Apps Script هنا أولاً ثم احفظه")
        return null
    }

    private fun setNetworkBusy(busy: Boolean) {
        btnSendViaGas.isEnabled = !busy
        btnSyncFromGas.isEnabled = !busy
        btnTestGas.isEnabled = !busy
    }

    private fun sendBatchViaGas() {
        val url = resolveGasUrlOrOpenSettings() ?: return
        val numbers = parsePhoneLines(etBatchNumbers.text?.toString().orEmpty())
        if (numbers.isEmpty()) {
            toast("أدخل رقماً واحداً على الأقل بالصيغة الدولية")
            return
        }
        setNetworkBusy(true)
        toast("جاري الإرسال التلقائي عبر Apps Script...")
        gasClient.sendBatch(
            baseUrl = url,
            phones = numbers,
            subject = storage.getSubject(),
            templates = storage.getTemplates()
        ) { res ->
            runOnUiThread {
                setNetworkBusy(false)
                if (!res.ok) {
                    toast("فشل الإرسال: ${res.error ?: "خطأ غير معروف"}")
                    return@runOnUiThread
                }
                res.remainingQuota?.let { storage.setQuota(it) }
                res.sentPhones.forEach { storage.recordSubmission(it) }
                refreshDashboard()
                refreshHistoryView()
                toast("تم إرسال (${res.sentCount}) طلب بنجاح عبر Gmail!")
            }
        }
    }

    private fun syncFromGas(showQueryHint: Boolean) {
        val url = resolveGasUrlOrOpenSettings() ?: return
        setNetworkBusy(true)
        toast("جاري المزامنة مع Gmail عبر Apps Script...")
        gasClient.syncStats(url) { res ->
            runOnUiThread {
                setNetworkBusy(false)
                if (!res.ok) {
                    toast("تعذّرت المزامنة: ${res.error ?: "خطأ غير معروف"}")
                    return@runOnUiThread
                }
                res.remainingQuota?.let { storage.setQuota(it) }
                val added = storage.markUnblocked(res.unblockedNumbers)
                refreshDashboard()
                refreshHistoryView()
                if (showQueryHint) {
                    tvParseResult.visibility = View.VISIBLE
                    tvParseResult.setTextColor(getColor(R.color.status_unbanned))
                    tvParseResult.text = "تمت المزامنة: إجمالي المفكوكة (${res.unblockedNumbers.size})، المضاف حديثاً ($added)."
                }
                toast("تمت المزامنة بنجاح — الرصيد المتبقي: ${storage.getUsage()}")
            }
        }
    }

    override fun onDestroy() {
        gasClient.shutdown()
        super.onDestroy()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
