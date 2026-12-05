# Aura Pointer

Aura Pointer turns the XREAL Aura puck into a wrist-controlled system mouse. Aim with the puck and tap its touchpad to click across Android XR windows. Choose **Test pointer settings** to try sensitivity, acceleration and stabilization while aiming at targets.

[Download the latest APK](https://github.com/hamlet2k/AuraPointer/releases/latest/download/AuraPointer.apk) · [Release notes](https://github.com/hamlet2k/AuraPointer/releases/latest)

## Install and use

1. Download the latest APK on the puck, open it from Downloads, and approve installation. The [first-install guide](https://aura-pointer.vercel.app/#install-prompts) explains the browser warning, source permission and Play Protect scan.
2. Connect to Wi-Fi and open **Connection options → Aura puck**. If you see **Enable Developer options**, tap it to open **About this device**, tap **Build number** seven times, and confirm your screen lock if asked. Return to Aura Pointer and choose **Open Wireless debugging**. Turn it on and select **Pair device with pairing code**. Enter the pairing port and six-digit code in Aura Pointer while that dialog is open.
3. Choose **Start pointer**. You can then leave the settings window. After rebooting, enable Wireless debugging if needed and start the pointer again. Android normally retains pairing.

After the first pairing, choose **Add tile** in Android’s Quick Settings prompt. If you skip it, **Add to Quick Settings** remains available in Aura Pointer. Open Quick Settings from any XR window and tap **Aura Pointer** to turn tracking off or on. The second line shows **Wrist control on** or **Wrist control off**. The puck’s touchpad still works while wrist tracking is off. You can also add or move the tile using the Quick Settings editor.

Shake the puck to bring the cursor to the middle of your current view. For small targets, aim with your wrist and slide a finger on the touchpad to fine-tune the same cursor. Tap to click.

Starting in 0.10, **Flip to pause or resume** is on by default. With wrist control running and the touchpad facing up, roll it face down, hold for about a quarter second, then roll it face up within two seconds. Do the same flip to resume. The touchpad works throughout. While paused, **Resume pointer** in the app and the Quick Settings tile can also resume tracking. Switch the gesture off in **Aiming tips** at any time. **Stop pointer** ends the session, including gesture detection.

**Stabilization** controls how much small wrist motion the pointer filters. It starts at **Balanced**. Try **Strong** if tapping nudges the cursor, **Light** for more immediate fine aiming, or **Off** for the original response. Changes take effect while tracking.

The main screen and **Test pointer settings** share the same sliders. For puck control, **Reset to defaults** restores sensitivity to 2.5×, acceleration to 75% and stabilization to Balanced.

From 0.6, opening Aura Pointer checks for a published update at most once every six hours after a successful check. Choose **Check for updates** to check immediately. If an update is available, tap **Download**, then open the downloaded APK and approve the update. For 0.5 and earlier, use the website’s download button. Installing over the existing copy keeps pairing and settings. [Full setup and connection guide](distribution/Standalone.md)

## Use a phone as the controller

Bluetooth is the default phone connection in the 0.23 preview. Install the preview APK on the phone. The Aura receives ordinary Bluetooth mouse and keyboard input. Wireless debugging can stay off on both devices.

1. On the phone, choose **Open Bluetooth trackpad**. Allow **Nearby devices** and turn on Bluetooth if prompted.
2. For the first connection, tap **Make phone discoverable** and approve the Android prompt. On the puck, open **Settings → Connected devices → Pair new device**, choose the phone, and confirm the matching code on both devices.
3. The trackpad connects to the newly paired Aura. On later sessions it reconnects to the last receiver. For an existing Android bond, the app also recognizes a single stock-named Aura. Use **Choose paired Aura** if your receiver was renamed or more than one Aura matches. While connected, open **Trackpad help → Change receiver** to switch. Use **Stop phone pointer** to disconnect.

Aim with your wrist and slide your thumb to fine-tune. Tap to click, hold and slide to drag, or scroll with two fingers. To type, click a field on the Aura and tap the keyboard icon on the phone. Your installed keyboard opens below the trackpad. Click another field to continue typing there. Tap the keyboard icon again to hide it.

For English and Spanish, set the physical keyboard layout **once on the Aura**. While the phone is connected, open **Settings → System → Keyboard → Physical keyboard**, select the phone (Android may label it as a mouse), and under the active input method select **English (US), International style**. This layout covers both languages, including *¿Mañana?*, *¡Sí!* and *pingüino*. Keep using your usual phone keyboard. If the puck also has 0.23 installed, **Phone keyboard layout** in Aura Pointer checks the active mapping for the connected device. Bluetooth typing supports English and Spanish, including uppercase accents, inverted punctuation and straight quotes. The Android International layout cannot produce an exact ASCII caret, grave accent or tilde. The app flags these characters. The advanced Wi-Fi keyboard can send them and offers optional Unicode paste for other scripts and emoji.

The crosshair sends the recenter gesture. The hand pauses input until you tap the trackpad’s resume icon. Launcher, Back and Recent apps use Bluetooth consumer keys, whose handling depends on the receiver. Open Quick Settings directly on the puck. If puck wrist control is already active, pause it before aiming with the phone. Bluetooth sessions work independently of the Wi-Fi controller selector.

### Advanced Wi-Fi connection

For a phone that cannot act as a Bluetooth mouse, install the app on both devices and open **Advanced connections** on the phone. Pair over the same Wi-Fi using the puck’s Wireless debugging details, then choose **Start Wi-Fi pointer**. Existing Wi-Fi pairings are retained. The puck’s **Track with** selector can reach the Wi-Fi phone while its advanced connection screen is open or its Wi-Fi session is running. [Illustrated Wi-Fi pairing guide](https://aura-pointer.vercel.app/#phone)

## Build and release

Use JDK 17, Android SDK Platform 34 and Build Tools 35.0.0. Run `./gradlew assembleStandalone` (on Windows, `.\gradlew.bat assembleStandalone`). The APK is written to `build/outputs/apk/standalone/`. The Gradle wrapper resolves project dependencies from the repositories listed in `settings.gradle`.

For an update to the GitHub beta, increase `versionCode` and `versionName` in `build.gradle`, then build with the same signing keystore used for the previous release. A fresh machine’s Android debug keystore has a different identity. The beta certificate SHA-256 is `98ad31409aa8f40580cc2681697ee9bcc8b241adf20ad8eed54a1de9e00ee843`.

Verify the APK using `apksigner verify --print-certs`. Attach it as **AuraPointer.apk** to a GitHub release tagged with `v` followed by the numeric Android version name (for example, `v0.6`). Mark the published release **Latest**. The website uses the stable latest-download link. The app checks the latest published release, compares the numeric version components, and links to its version-specific APK.

The download page lives in [site/](site/).

## License

Aura Pointer's original code and artwork, including version 0.4, are available under the [Apache License 2.0](LICENSE). Bundled libraries retain their own licenses. The wireless pairing library includes SPAKE2 Android 2.2.1 under the GNU Lesser General Public License v3. See the [dependency notices and source links](src/main/assets/notices/SOURCES.txt).

The release includes a companion archive with license texts and the matching SPAKE2 Java and native source. To rebuild with a modified library, build the Android module in that source tree and substitute the resulting AAR for the SPAKE2 Android dependency in Gradle. Build the standalone app as above and sign your own build for installation on your device.

[Buy me a coffee on Ko-fi](https://ko-fi.com/hamlet2k)
