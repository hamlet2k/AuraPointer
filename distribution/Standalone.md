# Aura Pointer for XREAL Aura

Download **AuraPointer.apk** from the [Aura Pointer website](https://aura-pointer.vercel.app/) on the puck. If the browser warns about the APK file type, confirm the filename and choose **Download anyway**. Open it from Downloads. If Android prompts about installing unknown apps, choose **Settings → Allow from this source** for the browser or file manager, then return to the installer. If Google Play Protect offers **Scan app**, let it finish. Proceed with installation if the scan reports no threats, then open **Aura Pointer**.

## Pair on the puck

1. Connect the puck to Wi-Fi and choose **Pair this puck** in Aura Pointer.
2. If Aura Pointer shows **Enable Developer options**, tap it to open **About this device**. Tap **Build number** seven times, confirm your screen lock if asked, and return to Aura Pointer. Choose **Open Wireless debugging** and turn it on.
3. Choose **Pair device with pairing code**. Keep that dialog open alongside Aura Pointer. Enter the six-digit code and the pairing port shown in the dialog. The app fills the port automatically when discovery succeeds.
4. Tap **Pair this puck**. Successful pairing returns you to the main screen. If automatic connection discovery is unavailable, open **Connection options** and enter the port shown on the main Wireless debugging page.

## Point and click

After the first pairing, Android offers to add **Aura Pointer** to Quick Settings. Choose **Add tile** to pin it. To add it later, select **Add to Quick Settings** in Aura Pointer or use the Quick Settings editor. The tile shows **Wrist control on** while tracking. Tap it to stop, then use the puck’s touchpad to tap it again to resume. You can move it closer to the front of Quick Settings using Edit.

Tap **Start pointer**. Hold the puck touchpad-up, turn your wrist to move the system mouse, and tap the touchpad to click. You can use other XR windows while wrist control is running. Return to Aura Pointer to change sensitivity or acceleration or select **Stop pointer**.

The puck's Wireless debugging connection must remain available. If the puck restarts, enable Wireless debugging as needed and start the pointer again. If Android forgets the app, repeat pairing. Each installation creates its own identity in Android Keystore. You can revoke it from the Wireless debugging list of paired devices.

Shake the puck to bring the cursor back to the middle of your current view. For fine movement, slide a finger on the touchpad while wrist tracking is on. Both move the same cursor.

In 0.10, **Flip to pause or resume** is on by default. From touchpad-up, roll the puck face down, hold it there for about a quarter second, and roll it back up within two seconds. A completed flip pauses wrist movement and leaves the touchpad available. A second flip resumes it. The app and the Quick Settings tile show **Wrist control paused** between flips. To disable the gesture, turn off **Flip to pause or resume** under **Aiming tips**. You can still resume from the app or tile. Choosing **Stop pointer** ends gesture detection until you start the pointer again.

If the pointer shifts when you tap, try **Strong** under **Stabilization**. **Balanced** is the default. **Light** follows smaller wrist turns, and **Off** restores the original wrist response. The control affects wrist movement only.

Choose **Test pointer settings** to tune all three sliders while aiming at the rings. Your changes apply immediately and carry back to the main screen. **Reset to defaults** on either screen restores 2.5× sensitivity, 75% acceleration and Balanced stabilization.

## Optional phone controller in 0.11

Install the APK on an Android phone with a rotation sensor and connect the phone and Aura to the same Wi-Fi. On the phone, open **Advanced settings**. On the Aura, open **Wireless debugging** and copy its IP address and connection port into the phone. Next, choose **Pair device with pairing code** on the Aura. Enter that dialog’s separate pairing port and six-digit code on the phone and choose **Pair with Aura**. Developer options are needed on the Aura only.

Tap **Start pointer** on the phone. Hold it screen-up and point its top edge toward the display. Aim with your wrist and use **Advanced settings → Click on Aura** or the puck’s touchpad to click. After a restart, check the connection port on the Aura. You can update it under **Advanced settings → Use this Aura**. If the IP address changes, choose **Pair again or change Aura**.

To switch back, stop the pointer and choose **Advanced settings → Use this device instead**. Each installation remembers its own pairing.

## Update on the puck

From version 0.6, open Aura Pointer to see the installed version and any available update. Select **Check for updates** for an immediate check, then choose **Download** when a newer release appears. Open the APK from Downloads and approve the update over the installed copy. For earlier versions, use the [download page](https://aura-pointer.vercel.app/).

This single-APK sideload beta uses the prototype signing identity. A Windows launcher, a separate motion-helper APK, and timed PC-started sessions are only part of the earlier tester kit.
