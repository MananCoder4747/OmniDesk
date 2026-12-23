# OmniDesk

Offline utility app for Android: Khata and trips in rupees, notes, PDF reader, PDF studio with
document scanner and auto-capture camera, photo/PDF size reducer, sheets and documents,
backup/restore, app lock and due-date reminders.

## 📥 Download APK
Download the latest Android APK directly from [GitHub Releases](https://github.com/MananCoder4747/OmniDesk/releases).

## Get the APK with GitHub (no Android Studio needed)
1. Create a **private** repository and upload everything in this folder, including the hidden `.github` folder.
2. Open the **Actions** tab, choose **Build APK**, then **Run workflow** if it has not started by itself.
3. When it turns green, download **OmniDesk-apk** from the run page and unzip it.

## Keep your data across updates
Android only updates an app signed with the same key. Create one once and keep it safe:

    keytool -genkeypair -v -keystore omnidesk.jks -alias omnidesk -keyalg RSA -keysize 4096 -validity 10000

Add these repository secrets (Settings > Secrets and variables > Actions):
`KEYSTORE_BASE64` (the file, base64 encoded), `KEYSTORE_PASSWORD`, `KEY_ALIAS` (`omnidesk`).
Never commit the key file.
