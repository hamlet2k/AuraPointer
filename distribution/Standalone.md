# Aura Pointer for XREAL Aura

Download **AuraPointer.apk** from the [Aura Pointer website](https://aura-pointer.vercel.app/) on the puck. If the browser warns about the APK file type, confirm the filename and choose **Download anyway**. Open it from Downloads. If Android prompts about installing unknown apps, choose **Settings → Allow from this source** for the browser or file manager, then return to the installer. If Google Play Protect offers **Scan app**, let it finish. Proceed with installation if the scan reports no threats, then open **Aura Pointer**.

## Pair on the puck

1. Connect the puck to Wi-Fi. Choose **Pointers → Aura puck → Set up built-in wrist pointer**.
2. If Aura Pointer shows **Enable Developer options**, tap it to open **About this device**. Tap **Build number** seven times, confirm your screen lock if asked, and return to Aura Pointer. Choose **Open Wireless debugging** and turn it on.
3. Choose **Pair device with pairing code** and keep the **Pair with device** dialog open alongside Aura Pointer. For **Pairing port**, copy the digits after the colon in the dialog’s **IP address & Port** line. For **Six-digit pairing code**, copy the dialog’s **Wi-Fi pairing code**. The port on the main Wireless debugging screen is the **connection port**, used after pairing.

   ![Example pairing dialog highlighting the six-digit code 123456 and the pairing port 37123 after the colon. Use the values on your own puck.](../site/media/pairing-dialog-example.webp)
4. Tap **Pair this puck**. Successful pairing returns you to the main screen. If automatic connection discovery is unavailable, open **Connections** and enter the port shown on the main Wireless debugging page.

**Connections** shows the connection-port example beside a saved puck connection. **Pair again** adds the example for the pairing dialog. On the phone, the examples sit above the matching fields. Read both screens on the receiving puck.

To remove a saved connection, choose **Unpair this puck** on the puck or **Unpair this Aura** on the phone and confirm. To remove a specific phone from Android’s trusted devices, open **Wireless debugging → Paired devices** on the receiving puck, select that phone, and tap **Forget**. This last step also revokes older phone pairings made with a shared key.

## Point and click

After the first pairing, Android offers to add **Aura Pointer** to Quick Settings. Choose **Add tile** to pin it, or select **Add to Quick Settings** in Aura Pointer later. On the puck the tile names the running controller or shows a count when several are running. Tap it to stop all Aura Pointer sessions. A paused session stays listed until you stop it. To use Bluetooth status and stop, update both devices and allow Nearby devices on the puck.

Tap **Start pointer**. Hold the puck touchpad-up, turn your wrist to move the system mouse, and tap the touchpad to click. You can use other XR windows while wrist control is running. Return to Aura Pointer to change sensitivity or acceleration or select **Stop pointer**.

The puck's Wireless debugging connection must remain available. In 0.42, **Paired** means the puck remembers Aura Pointer. If Wireless debugging is off, tap **Open Wireless debugging** on the Pointer screen. After a failed start, the same screen offers **Retry connection**. Repeat pairing if Android has forgotten the app. Each installation creates its own identity in Android Keystore. You can revoke it from the Wireless debugging list of paired devices.

Shake the puck to bring the cursor back to the middle of your current view. For fine movement, slide a finger on the touchpad while wrist tracking is on. Both move the same cursor.

In 0.10, **Flip to pause or resume** is on by default. From touchpad-up, roll the puck face down, hold it there for about a quarter second, and roll it back up within two seconds. A completed flip pauses wrist movement and leaves the touchpad available. A second flip resumes it. The app and the Quick Settings tile show **Wrist control paused** between flips. To disable the gesture, turn off **Flip to pause or resume** under **Aiming tips**. You can also resume from the app. Choosing **Stop pointer** ends gesture detection until you start the pointer again.

If the pointer shifts when you tap, try **Strong** under **Stabilization**. **Balanced** is the default. **Light** follows smaller wrist turns, and **Off** restores the original wrist response. The control affects wrist movement only.

On the puck, choose **Test pointer settings** to tune all three settings while aiming at the rings. In 0.41, tap **−** or **+** for a single step, or drag a slider and release it to apply the value. Both screens share your saved settings. **Reset to defaults** in 0.42 restores the puck’s 2.75× pointer speed, 0% acceleration and Balanced stabilization. System speed changes still require **Save on Aura**.

If the pointer moves farther on the outward turn than on the return, try **Acceleration** at **0%** and repeat the same motion. Acceleration gives faster turns more distance. To keep a window under the pointer while scrolling its contents, flip to pause wrist movement and use the puck’s touchpad. Flip again when you want to aim.

## Use another controller

- **Android phone over Bluetooth.** On the phone, add **Aura puck · Bluetooth** in **Connections**, allow Nearby devices and make the phone discoverable. Pair it from **Settings → Connected devices → Pair new device** on the puck. Choose **Start pointer** on the phone. Wireless debugging can stay off. To see live status and stop the phone from the puck’s Quick Settings tile, update both devices and grant Nearby devices on the puck. [Bluetooth setup and controls](https://aura-pointer.vercel.app/#phone)
- **Android device over Wi-Fi.** Add **Network device · Wi-Fi** on the puck and **Aura puck · Wi-Fi** on the Android controller. Copy the puck’s address and connection port from the main Wireless debugging screen. Get the pairing port and six-digit code from **Pair device with pairing code**. Start the saved Wi-Fi pointer on the controller. [Illustrated pairing guide](https://aura-pointer.vercel.app/#phone)
- **Browser trackpad.** On the puck add **Browser trackpad**, enable cursor control if prompted, and start the trackpad. Open the address shown on the puck from a browser on the same trusted Wi-Fi and enter the browser code. The puck hosts the page on port 8765. Touch and keyboard input work over HTTP. For wrist aiming on a motion-capable device, set up trusted HTTPS. [Browser setup](https://aura-pointer.vercel.app/#browser)

On the phone, tap with two fingers to right-click, slide them together to scroll, or pinch over zoomable content. Select a text field on the Aura and tap the keyboard icon on the trackpad to type. Use the arrow at the top to leave the Bluetooth trackpad and stop the session.

Change Bluetooth tuning on the phone, browser tuning in the browser, and built-in touchpad settings on the puck. While a Wi-Fi controller is tracking, its wrist tuning, thumb speed and reverse-scroll setting can also be edited on the puck. [Settings by controller](https://aura-pointer.vercel.app/#controls)

In 0.42 the phone defaults to **1.75× pointer speed**, **0% acceleration**, **Strong stabilization** and **2.5× thumb speed**. Slide your thumb while aiming to fine-tune the same cursor. Use the hand icon to pause for hand tracking and tap the center of the pad to resume. Swipe up on a side arrow for Recent apps and down for Quick Settings, including on phones that reserve three-finger swipes for their own gestures.

If the puck turns Wireless debugging off after locking or restarting, turn it on again for Wi-Fi control. The phone looks up the current connection port for the saved Aura address. If discovery is unavailable, enter the connection port from the puck’s main Wireless debugging screen in the saved Wi-Fi connection details.

## Update on the puck

From version 0.6, open Aura Pointer to see the installed version and any available update. Select **Check for updates** for an immediate check, then choose **Download** when a newer release appears. Open the APK from Downloads and approve the update over the installed copy. For earlier versions, use the [download page](https://aura-pointer.vercel.app/).

This single-APK sideload beta uses the prototype signing identity. A Windows launcher, a separate motion-helper APK, and timed PC-started sessions are only part of the earlier tester kit.
