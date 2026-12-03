# Aura Pointer

Aura Pointer turns the XREAL Aura puck into a wrist-controlled system mouse. Aim with the puck and tap its touchpad to click across Android XR windows. The standalone app runs on the puck and includes sensitivity and acceleration controls and a ring test.

[Download the latest APK](https://github.com/hamlet2k/AuraPointer/releases/latest/download/AuraPointer.apk) · [Release notes](https://github.com/hamlet2k/AuraPointer/releases/latest)

## Install and use

1. Download the latest APK on the puck, open it from Downloads, and approve installation.
2. Connect to Wi-Fi. Open Aura Pointer and choose **Pair this puck**. In Developer options, enable **Wireless debugging** and open **Pair device with pairing code**. Enter the pairing port and six-digit code in Aura Pointer while that dialog is open.
3. Choose **Start pointer**. You can then leave the settings window. After rebooting, enable Wireless debugging if needed and start the pointer again. Android normally retains pairing.

After pairing, choose **Add to Quick Settings** once and confirm in Android. Open Quick Settings from any XR window and tap **Wrist pointer** to turn tracking off or on. The puck’s touchpad still works while wrist tracking is off. You can also add or move the tile using the Quick Settings editor.

To update, install a newer APK over the existing copy. The settings and pairing stay on the puck. The latest-download link follows the current GitHub release. [Full setup and connection guide](distribution/Standalone.md)

## Build and release

Use JDK 17, Android SDK Platform 34 and Build Tools 35.0.0. Run `./gradlew assembleStandalone` (on Windows, `.\gradlew.bat assembleStandalone`). The APK is written to `build/outputs/apk/standalone/`. The Gradle wrapper resolves project dependencies from the repositories listed in `settings.gradle`.

For an update to the GitHub beta, increase `versionCode` and `versionName` in `build.gradle`, then build with the same signing keystore used for the previous release. A fresh machine’s Android debug keystore has a different identity. The beta certificate SHA-256 is `98ad31409aa8f40580cc2681697ee9bcc8b241adf20ad8eed54a1de9e00ee843`.

Verify the APK using `apksigner verify --print-certs`. Attach the verified file as **AuraPointer.apk** to the matching version tag on GitHub and mark the published release **Latest**. That filename is used by both the website and the download link above.

The download page lives in [site/](site/).

## License

Aura Pointer's original code and artwork, including version 0.4, are available under the [Apache License 2.0](LICENSE). Bundled libraries retain their own licenses. The wireless pairing library includes SPAKE2 Android 2.2.1 under the GNU Lesser General Public License v3. See the [dependency notices and source links](src/main/assets/notices/SOURCES.txt).

The release includes a companion archive with license texts and the matching SPAKE2 Java and native source. To rebuild with a modified library, build the Android module in that source tree and substitute the resulting AAR for the SPAKE2 Android dependency in Gradle. Build the standalone app as above and sign your own build for installation on your device.

[Buy me a coffee on Ko-fi](https://ko-fi.com/hamlet2k)
