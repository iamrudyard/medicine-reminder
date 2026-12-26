/**
 * Receives doses from the Medicine Reminder app and writes one row per dose.
 * Setup: Medicine Reminder menu > Set up / show key, then Deploy > New deployment > Web app
 * (Execute as: Me, Who has access: Anyone).
 *
 * @OnlyCurrentDoc
 */
const SHEET_NAME = 'Dose History';
const HEADERS = ['Date', 'Scheduled Time', 'Medicine', 'Dosage', 'Status', 'Taken Time',
  'Minutes Late', 'Snooze Count', 'Notes', 'Dose ID'];
// '@' is plain text. Without it a dosage of "1/2" would turn into a date.
const FORMATS = {
  'Date': 'yyyy-mm-dd', 'Scheduled Time': 'hh:mm', 'Medicine': '@', 'Dosage': '@', 'Status': '@',
  'Taken Time': 'yyyy-mm-dd hh:mm', 'Minutes Late': '0', 'Snooze Count': '0', 'Dose ID': '@'
};
const MAX_DOSES = 100;

function onOpen() {
  SpreadsheetApp.getUi().createMenu('Medicine Reminder')
    .addItem('Set up / show key', 'showKey')
    .addItem('Replace key', 'replaceKey')
    .addToUi();
}

/** Creates the sheet and the secret key if needed, then shows the key. */
function showKey() {
  const props = PropertiesService.getScriptProperties();
  if (!props.getProperty('KEY')) props.setProperty('KEY', newKey_());
  findSheet_();
  SpreadsheetApp.getUi().showModalDialog(HtmlService.createHtmlOutput(
    '<p style="font-family:sans-serif">Enter this key in the app. Do not share it.</p>' +
    '<input readonly onclick="this.select()" style="width:95%;font:18px monospace" value="' +
    props.getProperty('KEY') + '">').setWidth(420).setHeight(120), 'Secret key');
}

/** Use this if the key has leaked. The app stops saving until you enter the new key there. */
function replaceKey() {
  PropertiesService.getScriptProperties().deleteProperty('KEY');
  showKey();
}

function newKey_() {
  return Utilities.getUuid().replace(/-/g, '').slice(0, 24);
}

function doPost(e) {
  let request;
  try {
    request = JSON.parse(e.postData.contents);
  } catch (err) {
    return reply_({ ok: false, error: 'bad_request' });
  }
  const key = PropertiesService.getScriptProperties().getProperty('KEY');
  if (!key) return reply_({ ok: false, error: 'not_set_up' });
  if (!request || request.key !== key) return reply_({ ok: false, error: 'bad_key' });
  const doses = request.doses;
  if (!Array.isArray(doses) || doses.length > MAX_DOSES || !doses.every(isValid_)) {
    return reply_({ ok: false, error: 'bad_request' });
  }

  const lock = LockService.getScriptLock();
  if (!lock.tryLock(20000)) return reply_({ ok: false, error: 'busy' });
  try {
    const sheet = findSheet_();
    if (!sheet) return reply_({ ok: false, error: 'bad_headers' });
    write_(sheet, doses);
    SpreadsheetApp.flush();
    return reply_({ ok: true });
  } catch (err) {
    console.error(err);
    return reply_({ ok: false, error: 'server' });
  } finally {
    lock.releaseLock();
  }
}

function isValid_(d) {
  return d && /^[a-z0-9]+-\d+-\d{8}-\d{4}$/.test(d.id) &&
    /^\d{4}-\d{2}-\d{2}$/.test(d.date) && /^\d{2}:\d{2}$/.test(d.time) &&
    typeof d.medicine === 'string' && d.medicine.length <= 200 &&
    typeof d.dosage === 'string' && d.dosage.length <= 200 &&
    (d.status === 'Taken' || d.status === 'Missed') &&
    (d.takenTime === '' || /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}$/.test(d.takenTime)) &&
    (d.minutesLate === '' || Number.isInteger(d.minutesLate)) && Number.isInteger(d.snoozeCount);
}

/** Header name to column index. Columns may be moved, hidden or added, but not renamed. */
function columns_(sheet) {
  const width = sheet.getLastColumn();
  if (width === 0) return null;
  const names = sheet.getRange(1, 1, 1, width).getValues()[0].map(function (v) { return String(v).trim(); });
  const columns = {};
  for (const h of HEADERS) {
    const i = names.indexOf(h);
    // Notes is yours; the app never writes to it, so it may be removed.
    if (i < 0 && h !== 'Notes') return null;
    columns[h] = i;
  }
  columns.width = width;
  return columns;
}

/** The sheet that has the headers, or a new one. Null if "Dose History" exists with other headers. */
function findSheet_() {
  const book = SpreadsheetApp.getActiveSpreadsheet();
  for (const s of book.getSheets()) if (columns_(s)) return s;
  let sheet = book.getSheetByName(SHEET_NAME);
  if (sheet && sheet.getLastRow() > 0) return null;
  if (!sheet) sheet = book.insertSheet(SHEET_NAME);
  sheet.getRange(1, 1, 1, HEADERS.length).setValues([HEADERS]).setFontWeight('bold');
  sheet.setFrozenRows(1);
  return sheet;
}

/** Adds new doses and updates known ones, so a repeated request never creates duplicates. */
function write_(sheet, doses) {
  if (doses.length === 0) return;
  const columns = columns_(sheet);
  const ids = sheet.getRange(1, columns['Dose ID'] + 1, Math.max(sheet.getLastRow(), 1), 1).getValues();
  const rowOf = {};
  let last = 1;
  ids.forEach(function (r, i) {
    if (r[0] !== '') { rowOf[r[0]] = i + 1; last = i + 1; }
  });

  const added = [];
  for (const d of doses) {
    const cells = {
      'Date': d.date, 'Scheduled Time': d.time, 'Medicine': text_(d.medicine), 'Dosage': text_(d.dosage),
      'Status': d.status, 'Taken Time': d.takenTime, 'Minutes Late': d.minutesLate,
      'Snooze Count': d.snoozeCount, 'Dose ID': d.id
    };
    if (rowOf[d.id]) {
      for (const h of ['Status', 'Taken Time', 'Minutes Late', 'Snooze Count']) {
        sheet.getRange(rowOf[d.id], columns[h] + 1).setNumberFormat(FORMATS[h]).setValue(cells[h]);
      }
    } else {
      added.push(cells);
    }
  }
  if (added.length === 0) return;

  const missing = last + added.length - sheet.getMaxRows();
  if (missing > 0) sheet.insertRowsAfter(sheet.getMaxRows(), missing);
  // Only the app's own columns are touched, so extra columns and their formulas are safe.
  for (const h of Object.keys(FORMATS)) {
    sheet.getRange(last + 1, columns[h] + 1, added.length, 1)
      .setNumberFormat(FORMATS[h])
      .setValues(added.map(function (c) { return [c[h]]; }));
  }
}

/** Keeps a name that starts with "=" from being run as a formula. */
function text_(s) {
  return s.charAt(0) === '=' ? ' ' + s : s;
}

function reply_(result) {
  return ContentService.createTextOutput(JSON.stringify(result)).setMimeType(ContentService.MimeType.JSON);
}
