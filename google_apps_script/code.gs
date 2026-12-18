/**
 * WhatsApp Batch Unban Appeal Tool - Google Apps Script Backend
 * متوافق مباشرة مع تطبيق الأندرويد WhatsAppUnbanAppealTool
 *
 * خطوات الإعداد:
 * 1. أنشئ Google Sheet جديداً وأضف ورقتين باسم: Data و Result
 * 2. افتح Extensions -> Apps Script والصق هذا الكود
 * 3. استبدل YOUR_SHEET_ID بمعرّف الجدول
 * 4. اضغط Deploy -> New deployment -> Web app
 *    - Execute as: Me
 *    - Who has access: Anyone
 * 5. انسخ رابط Web App والصقه في تبويب "السجل / الإعدادات" داخل التطبيق
 */

const SHEET_ID = 'YOUR_SHEET_ID';
const SUPPORT_EMAIL = 'support@support.whatsapp.com';
const DEFAULT_SUBJECT = 'My WhatsApp account was banned by mistake';

function getSpreadsheet_() {
  return SpreadsheetApp.openById(SHEET_ID);
}

function getDataCell_() {
  const ss = getSpreadsheet_();
  let sh = ss.getSheetByName('Data');
  if (!sh) sh = ss.insertSheet('Data');
  return sh.getRange('A1');
}

function getResultSheet_() {
  const ss = getSpreadsheet_();
  let sh = ss.getSheetByName('Result');
  if (!sh) sh = ss.insertSheet('Result');
  return sh;
}

function jsonOut_(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

function getUsage_() {
  const quota = MailApp.getRemainingDailyQuota();
  getDataCell_().setValue(quota);
  return quota;
}

function normalizeDigits_(phone) {
  return String(phone || '').replace(/[^0-9]/g, '');
}

function unique_(arr) {
  const seen = {};
  const out = [];
  for (let i = 0; i < arr.length; i++) {
    const val = String(arr[i] || '').trim();
    if (val && !seen[val]) {
      seen[val] = true;
      out.push(val);
    }
  }
  return out;
}

function getUnblockedList_() {
  const sh = getResultSheet_();
  const lastRow = sh.getLastRow();
  if (lastRow < 1) return [];
  const values = sh.getRange(1, 1, lastRow, 1).getValues();
  return unique_(values.map(r => normalizeDigits_(r[0])));
}

function successfulUnblock_() {
  const threads = GmailApp.search('"removed the ban"', 0, 100);
  const found = [];

  for (const thread of threads) {
    const messages = thread.getMessages();
    for (const msg of messages) {
      const body = msg.getPlainBody() || msg.getBody() || '';
      if (body.toLowerCase().indexOf('removed the ban') > -1) {
        const cleaned = body
          .replace(/request\s*#\S+/gi, ' ')
          .replace(/<[^>]*>/g, ' ')
          .replace(/\b\d+\s+days\b/gi, ' ');
        const matches = cleaned.match(/\+?\d[\d\s\-()]{6,18}\d/g) || [];
        for (const m of matches) {
          const digits = normalizeDigits_(m);
          if (digits.length >= 7 && digits.length <= 15) {
            found.push(digits);
          }
        }
      }
    }
  }

  const merged = unique_(getUnblockedList_().concat(found));
  const sh = getResultSheet_();
  sh.clearContents();
  if (merged.length > 0) {
    sh.getRange(1, 1, merged.length, 1).setValues(merged.map(n => [n]));
  }
  return merged;
}

function pickTemplate_(phone, customTemplates) {
  const defaults = [
    'Hello WhatsApp Support Team,\nMy WhatsApp account (' + phone + ') was banned by mistake. Please review and remove the ban.\nThank you.',
    'Dear WhatsApp Support,\nI believe my phone number ' + phone + ' was banned incorrectly. Kindly check and reactivate my account.\nBest regards.'
  ];
  const pool = (Array.isArray(customTemplates) && customTemplates.length > 0) ? customTemplates : defaults;
  const tpl = String(pool[Math.floor(Math.random() * pool.length)]);
  return tpl.indexOf('{phone}') > -1 ? tpl.replace(/\{phone\}/g, phone) : (tpl + '\nMy WhatsApp number: ' + phone);
}

function doGet(e) {
  try {
    const action = (e && e.parameter && e.parameter.action) ? String(e.parameter.action) : 'stats';
    if (action === 'sync') {
      const unblocked = successfulUnblock_();
      const quota = getUsage_();
      return jsonOut_({
        ok: true,
        remainingQuota: quota,
        unblockedCount: unblocked.length,
        unblockedNumbers: unblocked
      });
    }
    const unblocked = getUnblockedList_();
    const quota = getUsage_();
    return jsonOut_({
      ok: true,
      remainingQuota: quota,
      unblockedCount: unblocked.length,
      unblockedNumbers: unblocked
    });
  } catch (err) {
    return jsonOut_({ ok: false, error: String(err) });
  }
}

function doPost(e) {
  try {
    const payload = JSON.parse((e && e.postData && e.postData.contents) ? e.postData.contents : '{}');
    const action = String(payload.action || 'sync');

    if (action === 'sendBatch') {
      const phones = unique_(payload.phones || []);
      const subject = String(payload.subject || DEFAULT_SUBJECT).trim() || DEFAULT_SUBJECT;
      const templates = payload.templates || [];
      let quota = MailApp.getRemainingDailyQuota();
      const sent = [];

      for (const phone of phones) {
        if (quota <= 0) break;
        const body = pickTemplate_(phone, templates);
        MailApp.sendEmail(SUPPORT_EMAIL, subject, body);
        sent.push(phone);
        quota--;
      }

      getDataCell_().setValue(quota);
      return jsonOut_({
        ok: true,
        sentCount: sent.length,
        sentPhones: sent,
        remainingQuota: quota
      });
    }

    if (action === 'query') {
      const unblocked = successfulUnblock_();
      const unblockedSet = {};
      unblocked.forEach(n => unblockedSet[n] = true);
      const phones = unique_(payload.phones || []);
      const results = phones.map(p => ({
        phone: p,
        unbanned: !!unblockedSet[normalizeDigits_(p)]
      }));
      return jsonOut_({
        ok: true,
        remainingQuota: getUsage_(),
        unblockedCount: unblocked.length,
        unblockedNumbers: unblocked,
        results: results
      });
    }

    // Default: sync
    const unblocked = successfulUnblock_();
    const quota = getUsage_();
    return jsonOut_({
      ok: true,
      remainingQuota: quota,
      unblockedCount: unblocked.length,
      unblockedNumbers: unblocked
    });
  } catch (err) {
    return jsonOut_({ ok: false, error: String(err) });
  }
}
