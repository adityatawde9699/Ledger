# Ledger for Android

A native Kotlin / Jetpack Compose app for Ledger. It talks to the same FastAPI
backend as the web app, with every web screen plus automatic SMS import.

## Build

Requirements: JDK 17, Android SDK with platform 37.2 (`platforms;android-37.2`).

```sh
cd android
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:assembleDebug     # emulator, local backend
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:assembleRelease   # signed APK for a phone
```

`local.properties` (not committed):

| key | purpose |
| --- | --- |
| `sdk.dir` | Android SDK path |
| `ledger.googleWebClientId` | the **web** OAuth client id, same value as `GOOGLE_CLIENT_ID` in `backend/.env` |
| `ledger.apiBase` | optional; release backend, default `https://leger-node.onrender.com` |
| `ledger.debug.apiBase` / `ledger.debug.authMode` | optional; debug defaults `http://10.0.2.2:8000` and `dev` |

Debug builds (`app.ledger.debug`) sign in with dev auth against a local backend started with
`AUTH_PROVIDER=dev`. Release builds (`app.ledger`) use Google sign-in.

### Release signing

`keystore.properties` (not committed) points at a keystore kept outside the repo:

```
storeFile=/home/<you>/.android/ledger-release.jks
storePassword=…
keyAlias=ledger
keyPassword=…
```

Back up the keystore and its password. Without them you can't ship an update that
installs over the existing app; you would have to uninstall it first, losing local data.

## Google sign-in setup (once)

1. Google Cloud console → APIs & Services → Credentials, in the project that owns the
   web client id.
2. Create credentials → OAuth client ID → **Android**.
   Package name `app.ledger`, SHA-1 of the release key:
   `keytool -list -v -keystore ~/.android/ledger-release.jks -alias ledger`
3. Nothing else changes: the app asks Google for an ID token for the web client id,
   so the backend verifies it exactly as it does for the website.

The backend must include `POST /auth/native/session` (commit `0e59764`). The app keeps
the returned session token encrypted with an Android Keystore key and sends it as
`Authorization: Bearer`; it is never stored as a cookie.

## Install on a phone

Enable Developer options → USB debugging, then:

```sh
adb install -r app/build/outputs/apk/release/app-release.apk
```

Or copy the APK to the phone and open it (allow "Install unknown apps" for the file manager).

## SMS import

More → SMS import. Turning on "Watch for new bank messages" asks for SMS and notification
permissions. Bank and UPI messages are recognised on the phone (OTPs, offers and personal
messages are ignored) and queued for review; nothing leaves the phone until you press
Import, unless "Import automatically" is on. "Scan inbox" finds past messages.

Samsung One UI: if new-message notifications stop arriving, set Ledger's battery usage to
"Unrestricted" (Settings → Apps → Ledger → Battery).
