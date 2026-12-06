# Aura Pointer

Aura Pointer lets you control XREAL Aura windows with the puck, an Android phone over Bluetooth or Wi-Fi, or a trackpad hosted by the puck and opened in a browser.

[Download the latest APK](https://github.com/hamlet2k/AuraPointer/releases/latest/download/AuraPointer.apk) · [Release notes](https://github.com/hamlet2k/AuraPointer/releases/latest)

## Set up the built-in puck pointer

1. Download the latest APK on the puck, open it from Downloads, and approve installation. The [first-install guide](https://aura-pointer.vercel.app/#install-prompts) explains the browser warning, source permission and Play Protect scan.
2. Connect to Wi-Fi and choose **Pointer → Aura puck → Set up built-in wrist pointer**. If you see **Enable Developer options**, tap it to open **About this device**, tap **Build number** seven times, and confirm your screen lock if asked. Return to Aura Pointer and choose **Open Wireless debugging**. Turn it on and select **Pair device with pairing code**. Enter the pairing port and six-digit code in Aura Pointer while that dialog is open.
3. Choose **Start pointer**. You can then leave the settings window. After rebooting, enable Wireless debugging if needed and start the pointer again. Android normally retains pairing.

After the first pairing, choose **Add tile** in Android’s Quick Settings prompt, or choose **Add to Quick Settings** in Aura Pointer later. On the puck, the tile shows which controller is running, or a count when several sessions are running. Tap the lit tile to stop all Aura Pointer sessions. The puck’s built-in touchpad still works. For Bluetooth status and stop, install 0.40 or later on both devices and allow Nearby devices on the puck.

Shake the puck to bring the cursor to the middle of your current view. For small targets, aim with your wrist and slide a finger on the touchpad to fine-tune the same cursor. Tap to click.

Starting in 0.10, **Flip to pause or resume** is on by default. With wrist control running and the touchpad facing up, roll it face down, hold for about a quarter second, then roll it face up within two seconds. Do the same flip to resume, or choose **Resume pointer** in the app. The touchpad works throughout. Switch the gesture off in **Pointer** at any time. **Stop pointer** ends the session, including gesture detection.

**Stabilization** controls how much small wrist motion the pointer filters. It starts at **Balanced**. Try **Strong** if tapping nudges the cursor, **Light** for more immediate fine aiming, or **Off** for the original response. Changes take effect while tracking.

The main screen and **Test pointer settings** share the same controls. Tap **−** or **+** for one step or drag a slider to preview a value. The pointer keeps its current tuning until you release the slider. For puck control, **Reset to defaults** restores pointer speed to 2.75×, acceleration to 0% and stabilization to Balanced.

From 0.6, opening Aura Pointer checks for a published update at most once every six hours after a successful check. Choose **Check for updates** to check immediately. If an update is available, tap **Download**, then open the downloaded APK and approve the update. For 0.5 and earlier, use the website’s download button. Installing over the existing copy keeps pairing and settings. [Full setup and connection guide](distribution/Standalone.md)

## Use a phone as the controller

Bluetooth is the default phone connection. Install the APK on the phone. The Aura receives Bluetooth mouse, keyboard, and touchpad input. Wireless debugging can stay off on both devices.

1. On the phone, choose **Add connection → Aura puck · Bluetooth**. Allow **Nearby devices** and turn on Bluetooth if prompted.
2. For the first connection, tap **Make phone discoverable** and approve the Android prompt. On the puck, open **Settings → Connected devices → Pair new device**, choose the phone, and confirm the matching code on both devices.
3. After you confirm the code, the app returns to **Pointer**. Choose **Start pointer** to open the trackpad. Next time it reconnects to the same Aura. If the Aura is asleep, wake it and tap **Reconnect**. If several Auras match, choose the one you want. For a renamed Aura previously paired outside the app, or to change receivers, open **Trackpad help → Choose paired Aura**. Tap the top-left arrow to leave the trackpad and stop tracking. The Bluetooth pairing stays saved.

Aim with your wrist and slide your thumb to fine-tune. Tap to click, hold and slide to drag, or scroll with two fingers. To type, click a field on the Aura and tap the keyboard icon on the phone. Your installed keyboard opens below the trackpad. Click another field to continue typing there. Tap the keyboard icon again to hide it.

The phone connects as a Bluetooth mouse and keyboard. **Connections → Add connection → Bluetooth phone** on the puck opens Android’s Bluetooth settings. The puck’s own wrist pointer and optional Wi-Fi controllers use Wireless debugging.

The trackpad microphone uses your phone’s speech recognition service and may ask for microphone access. Bluetooth types the result into the focused Aura field. Key positions follow the physical keyboard layout selected on the Aura. For the supported Spanish letters and punctuation, select **English (US), International style** as the physical keyboard layout for the phone on the Aura.

On both the Bluetooth and Wi-Fi trackpads, tap with two fingers to right-click. Slide both fingers together to scroll. Point at zoomable content, then spread two fingers to zoom in or pinch them together to zoom out. Adjust **Bluetooth scroll speed** beside Thumb speed on the phone. Its default is 1×.

Fresh pairings use native touchpad pinch. An upgrade with a saved receiver starts with **Use keyboard zoom shortcuts for pinch** enabled, so you can zoom in apps such as Chrome using the existing pairing. Switch modes in **Trackpad help** on the phone. To use native pinch with an older pairing, you may need to forget the phone in the Aura’s Bluetooth settings and pair it again once.

The three icons below the trackpad control the Aura. The triangle goes back, the circle opens Home, and the square opens Recent apps. Inside the pad, the bottom controls are Recenter on the left, Keyboard in the middle, and Use hands on the right. Tap the center hand to resume aiming.

Swipe one finger up on either pair of side arrows for Recent apps or down for Quick Settings. Three-finger swipes do the same on phones that pass those gestures to the trackpad.

**Stop pointer** ends tracking and keeps the Bluetooth pairing. Stopping an approved phone from the puck returns the phone to its main screen. The puck’s built-in touchpad stays available.

### Connect a network device over Wi-Fi

Bluetooth is the default on phones. To use an Android device as a Wi-Fi trackpad, install Aura Pointer on it and connect both devices to the same Wi-Fi.

1. On the puck, open **Connections → Add connection → Network device · Wi-Fi → Wireless debugging**. Enable Wireless debugging and note the IP address and connection port on the main Android settings page.
2. On the controller, open **Connections → Add connection → Aura puck · Wi-Fi** and enter those two values. On the puck, tap **Pair device with pairing code**. Keep the dialog open and enter its separate pairing port and six-digit code on the controller. Tap **Pair with Aura**.
3. On **Pointer**, select **Aura puck · Wi-Fi** and tap **Start pointer** to open the trackpad. Use **Connections** to edit or forget a pairing. On the puck, selecting a configured controller previews its settings. Start or switch explicitly.

On the phone, **Pointer settings → Reverse scroll direction** flips both scroll axes for Bluetooth and Wi-Fi. While Wi-Fi tracking is active, you can also change that phone setting from the Wi-Fi pointer panel on the puck. Bluetooth tuning lives on the phone. For the puck’s physical touchpad, use **Pointer → Aura system speeds → Reverse scroll direction**, then **Save on Aura**.

The phone’s pointer speed, acceleration, stabilization and thumb speed apply to both native phone connections. The phone starts at 1.75× pointer speed and 0% acceleration. The settings icon on the trackpad opens the same controls during a session. **Bluetooth scroll speed** applies to the phone’s Bluetooth gestures. **Aura system speeds** over Wi-Fi changes the receiver’s system settings.

### Use a browser as a trackpad

On the puck, the **Pointer** tab shows the status of each controller. Tap a row to view its controls. A green **Active** dot follows the live session even while another row is open. For Bluetooth, install 0.40 or later on both devices and allow **Nearby devices** on the puck. A paired phone appears automatically when its trackpad connects. **Connected** means Android recognizes the phone input and the app is waiting for tracking status.

On an Android phone running Aura Pointer, the connection selector on the **Pointer** tab lists the saved Bluetooth and Wi-Fi controllers and nearby browser trackpads. Choose **Browser trackpad → Open browser trackpad** to open the puck’s address in your browser. The phone can discover a configured trackpad while Aura Pointer is open on the puck or the trackpad is running. Start it on the puck before opening the link. If discovery is unavailable, use **Connections → Add connection → Browser trackpad** and enter the address displayed on the puck. Removing this shortcut on the phone only removes its local entry.

1. On the puck, open **Connections → Add connection → Browser trackpad**. This adds a saved connection and opens its Pointer panel. If you see **Enable cursor control**, follow the Android Wireless debugging step shown there. Completing it starts the trackpad automatically.
2. If the puck already has cursor access, tap **Start trackpad**. After a reboot, you may need to turn Wireless debugging back on. The puck displays a web address and a six-digit **browser code**.
3. Open the address in a browser on the same trusted Wi-Fi and enter the code. Slide one finger to move, tap to click, hold and slide to drag, and tap with two fingers to right-click. Slide two fingers together vertically or horizontally to scroll. Spread or pinch them over a zoomable photo, map, or page to change its scale. **Pointer settings** controls thumb speed (initially 3.5×) and scroll speed (1×). Turn on **Reverse scroll direction** in the same panel to flip both axes. The browser remembers your adjustments for that address.
4. Along the bottom of the pad are Recenter, Keyboard and Use hands. To type, click a field on the Aura and tap Keyboard. For accented characters or emoji, enable **Use the Aura clipboard** in Pointer settings. Tap the hand to pause and tap the center to resume. Back, Home and Recent apps sit below the pad. The side arrows give access to Quick Settings and Recent apps.
5. **Disconnect** releases the browser and generates a new code. **Stop trackpad** on the puck closes the host. A brief interruption can recover automatically. After 45 seconds without contact, enter the current code.

Under **Connections**, each saved controller has a **Remove** action. Removing it also clears its entry from the **Pointer** tab. Add it again to use it in Aura Pointer. Removing Browser trackpad clears its saved HTTPS choice. Shared puck cursor access and Android Bluetooth pairing are managed separately.

You can bookmark the address. The browser trackpad uses port **8765** every time it starts. If the router gives the puck a different IP address, open the new address shown on the puck and update the bookmark. Each session still has its own browser code.

**Optional wrist aiming over HTTPS.** Use a hostname that resolves to the puck on your Wi-Fi and a server certificate for that name. A private CA can also issue a certificate for the puck’s IP if its root is already trusted on your controller. Install the server certificate, chain and private key on the puck as an Android **VPN and app** credential (PKCS#12). In Aura Pointer on the puck, open **Connections → Browser trackpad → Browser HTTPS**, enter the matching hostname or IP, and choose the credential. Restart the trackpad and open the displayed HTTPS address. On a phone with orientation sensors, open **Pointer settings → Enable wrist aiming** and grant motion access if prompted. Select **Use HTTP** in Browser HTTPS to return to touch-only hosting.

If Android asks whether to allow Wireless debugging on your Wi-Fi, confirm on the puck. If the connection port changes and automatic discovery is unavailable, choose **Check connection**, enter the port from the main Wireless debugging screen, and tap **Save and start trackpad**. Your saved authorization works with the new port.

## Build and release

Use JDK 17, Android SDK Platform 34 and Build Tools 35.0.0. Run `./gradlew assembleStandalone` (on Windows, `.\gradlew.bat assembleStandalone`). The APK is written to `build/outputs/apk/standalone/`. The Gradle wrapper resolves project dependencies from the repositories listed in `settings.gradle`.

For an update to the GitHub beta, increase `versionCode` and `versionName` in `build.gradle`, then build with the same signing keystore used for the previous release. A fresh machine’s Android debug keystore has a different identity. The beta certificate SHA-256 is `98ad31409aa8f40580cc2681697ee9bcc8b241adf20ad8eed54a1de9e00ee843`.

Verify the APK using `apksigner verify --print-certs`. Attach it as **AuraPointer.apk** to a GitHub release tagged with `v` followed by the numeric Android version name (for example, `v0.6`). Mark the published release **Latest**. The website uses the stable latest-download link. The app checks the latest published release, compares the numeric version components, and links to its version-specific APK.

The download page lives in [site/](site/).

## License

Aura Pointer's original code and artwork, including version 0.4, are available under the [Apache License 2.0](LICENSE). Bundled libraries retain their own licenses. The wireless pairing library includes SPAKE2 Android 2.2.1 under the GNU Lesser General Public License v3. See the [dependency notices and source links](src/main/assets/notices/SOURCES.txt).

The browser trackpad uses NanoHTTPD 2.3.1. Its redistribution notice is in [distribution/NanoHTTPD-LICENSE.txt](distribution/NanoHTTPD-LICENSE.txt). The release includes a companion archive with license texts and the matching SPAKE2 Java and native source. To rebuild with a modified library, build the Android module in that source tree and substitute the resulting AAR for the SPAKE2 Android dependency in Gradle. Build the standalone app as above and sign your own build for installation on your device.

[Buy me a coffee on Ko-fi](https://ko-fi.com/hamlet2k)
