# Medicine Reminder

An Android app that rings an alarm when it's time to take your medicine. Add a medicine name, dosage and time, and choose the days it repeats. Dose history can optionally be copied to your own Google Sheet.

> **Early release.** Device testing is limited. Try a test alarm on your phone first, and keep a backup reminder for critical medicines. This app is a reminder tool and does not give medical advice.

## Features

- Alarm with sound and vibration, shown full screen on a locked phone
- **Taken** and **Snooze 10 min** buttons
- Missed-dose notification if an alarm isn't answered within 10 minutes
- Repeat on chosen days, or ring once
- Dose history, with the option to correct a missed dose
- Optional copy of each dose to Google Sheets, including doses recorded offline
- Alarms are set again after a restart or time zone change
- Light and dark mode

## Install

Requires Android 7.0 or newer.

1. Download `MedicineReminder.apk` from this repository's **Releases** page and open it on your phone.
2. Allow installing from unknown sources if asked.
3. Add a medicine, then allow notifications so the alarm screen can appear.
4. Set an alarm two minutes ahead, lock the phone, and check that it rings.

## Google Sheets setup (optional)

### In your sheet (on a computer)

1. Open your Google Sheet and go to **Extensions > Apps Script**.
2. Replace what's there with the contents of [`google-sheets/Code.gs`](google-sheets/Code.gs) and save.
3. Reload the sheet and choose **Medicine Reminder > Set up / show key**. Approve the permission request, and choose the menu item again if no key appears. Copy the key.
4. In Apps Script, go to **Deploy > New deployment > Web app**. Set **Execute as** to **Me** and **Who has access** to **Anyone**, then deploy.
5. Copy the web app URL ending in `/exec`.

### In the app

Open **History > Google Sheets**, enter the URL and key, and tap **Connect and test**.

"Anyone" lets the app reach the script without a Google sign-in. The script rejects requests that don't have your key, so keep the key private. If it leaks, choose **Replace key** in the sheet's menu and enter the new key in the app.

### Columns

| Header | Example |
|---|---|
| Date | 2026-12-26 |
| Scheduled Time | 13:00 |
| Medicine | Vitamin C |
| Dosage | 1 tablet, 500 mg |
| Status | Taken or Missed |
| Taken Time | 2026-12-26 13:04 |
| Minutes Late | 4 |
| Snooze Count | 0 |
| Notes | Yours to fill in; the app never changes it |
| Dose ID | Identifies the dose, so resending it never adds a duplicate row |

The script creates a "Dose History" sheet if no sheet has these headers. You can move columns or add your own, but don't rename the app's columns.

## Troubleshooting

| Problem | What to do |
|---|---|
| Alarm doesn't ring | Set the app's battery usage to **Unrestricted**. Don't force stop the app; if you did, open it again. |
| Alarm rings, but no alarm screen appears | Allow notifications and full-screen notifications for the app. |
| Alarm is silent | Raise the phone's alarm volume. |
| Doses don't reach the sheet | Open **History** to see the status, then check the connection under **Google Sheets**. |

## Privacy

Data stays on the phone unless you connect a Google Sheet. If you do, medicine names, dosages and dose times are sent only to that sheet.

## Known limitations

- Each reminder has one time. Add another reminder for each extra daily dose.
- Reminders aren't backed up. Uninstalling the app deletes them and the history on the phone.

## Development

The app is written in Java and has no third-party libraries. It targets Android 14 (API 34), with a minimum of Android 7.0 (API 24).

| Path | Contents |
|---|---|
| `app/src/main/java/app/medicinereminder/Alarms.java` | Changes reminder state and sets system alarms |
| `app/src/main/java/app/medicinereminder/Schedule.java`, `Reminder.java` | Works out when a reminder rings, snoozes or is missed |
| `app/src/main/java/app/medicinereminder/AlarmService.java`, `AlarmActivity.java` | Alarm sound and full-screen alarm |
| `app/src/main/java/app/medicinereminder/Store.java` | SQLite database and its migrations |
| `app/src/main/java/app/medicinereminder/SheetSync.java`, `SheetClient.java` | Google Sheets upload |
| `google-sheets/Code.gs` | Script that writes doses to the sheet |

### Build

Open the project in Android Studio with JDK 17 or newer. The Gradle wrapper isn't included, so Android Studio may ask to set up Gradle; version 8.9 or newer is needed. The released APK was built with Android's command-line tools, and the Gradle build hasn't been verified yet.

A release build needs your own signing key. Create a `release.keystore`, then add a `keystore.properties` file in the project folder:

```properties
storeFile=release.keystore
keyAlias=release
password=YOUR_PASSWORD
```

**Never commit either file.** Keep a private backup, because updates must be signed with the same key.

### Test

The scheduling tests run without a phone:

```
javac -d out app/src/main/java/app/medicinereminder/Schedule.java app/src/main/java/app/medicinereminder/Reminder.java app/src/test/java/app/medicinereminder/ScheduleTest.java
java -cp out app.medicinereminder.ScheduleTest
```
