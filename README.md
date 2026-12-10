# MeTube share

Send links from your Android phone straight to your [MeTube](https://github.com/alexta69/metube) server with the Share button.

> **New:** MeTube share is brand new and still being tested, so expect a few rough edges. Bug reports, ideas and feedback are very welcome: please [open an issue](../../issues).

## What it does

- Adds **Send to MeTube** to Android's Share menu. Share a video link from YouTube, X or any other app and it's sent to MeTube in the background.
- Opening the app sends the link on your clipboard, so you can copy a link and tap the icon. It skips links it has already sent.
- **Away from home?** Links that can't reach MeTube are kept in a queue and sent automatically when you're back on Wi-Fi.
- Tidies links before sending: X/Twitter links lose their tracking bits, other sites keep what they need.
- Shows the queue and the last 30 links sent.
- **Server page:** see what MeTube is downloading right now (progress, speed, time left), which downloads failed and why, with **Retry**, **Remove** and **Retry all**, plus recently finished downloads. Refreshes every few seconds while open.
- **Check for updates** on the About page asks GitHub for the newest release and offers a Download button. Once a week it checks by itself and sends a notification when there is a new version (switch it off on the About page).

## Install

1. Download the latest `MeTube-share-*.apk` from [Releases](../../releases) and open it on your phone.
2. Allow installing from your browser or file manager when asked.
3. Open MeTube share, type your MeTube address (for example `http://192.168.1.20:8081`) and tap **Save address**.

Needs Android 8 or later.

## Privacy

MeTube share only talks to the MeTube address you type in, plus GitHub to look for a new version of the app. No ads, analytics or tracking. MeTube is usually plain `http://` on a home network, so the app allows unencrypted connections.

## Build

```sh
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`.

The build is signed with the debug key unless you add your own. To use your own key, create `keystore.properties` next to `settings.gradle.kts`. Git ignores this file.

```properties
storeFile=/path/to/your.jks
alias=your-key-alias
password=your-password
```

MeTube share is not affiliated with the MeTube project.

## License

[MIT](LICENSE)
