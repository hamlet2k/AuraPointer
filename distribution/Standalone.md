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

On the puck, choose **Test pointer settings** to tune all three sliders while aiming at the rings. Your changes apply immediately and carry back to the main screen. **Reset to defaults** on either screen restores the puck’s 2.5× sensitivity, 75% acceleration and Balanced stabilization.

## Experimental phone controller (0.16)

Install the same experimental APK on the Aura puck and an Android phone with a rotation sensor. The app recognizes the puck automatically. Connect both devices to the same Wi-Fi. On the phone, choose **Pair with Aura**. On the puck, **Advanced settings → External phone → Open Wireless debugging** shows where to get the Aura’s IP address and connection port. Copy both to the phone. On the Aura, choose **Pair device with pairing code**. Enter that dialog’s pairing port and six-digit code on the phone and choose **Pair with Aura**. Only the receiving Aura needs Wireless debugging. After pairing, use **Phone connection** on the phone to edit the connection or pair again.

Tap **Start phone pointer** on the phone. The trackpad opens when the connection is ready. Aim with the phone’s top edge, slide one finger for fine movement, tap to click, hold to press, hold and slide to drag, or slide two fingers to scroll. Look where you want the cursor and tap **Recenter** to send the Aura’s shake-to-recenter gesture. The trackpad and Recenter also work while wrist aiming is paused.

Tap **Start menu** to open the launcher on the Aura. Swipe up on the pad with three fingers for **Recent apps**, or down with three fingers for **Quick Settings**. For **Back**, start one finger just inside the left or right edge of the trackpad and swipe toward the middle.

**Thumb speed** adjusts one-finger movement on the phone. The default is 1×. For scrolling, open **Aura system speeds** and choose **Save on Aura**. On the phone this edits the Aura’s mouse scrolling speed, shared with other mice. On the puck the same page edits the system thumb and scroll speeds for the puck’s built-in trackpad.

You can slide your thumb while aiming with your wrist. Both movements add to the same cursor. The phone defaults to **1.5× sensitivity**, **100% acceleration**, and **Strong stabilization**. Choose **Reset to defaults** on the phone to try these values after tuning it yourself.

Tap **Use hands** on the phone trackpad when you want to interact with the glasses using your hands. The phone stays connected and pauses motion, touch and flip gestures until you select **Resume phone pointer**. To pause only wrist aiming and keep the trackpad active, use the usual flip gesture.

The trackpad keeps the phone screen awake while visible. You can lock it yourself. After unlocking, **Open trackpad** returns to the touch surface. If the receiving puck turns Wireless debugging off after locking or restarting, turn it on again on that puck. Your pairing usually survives. During an active session, the phone retries and looks up the current connection port at the saved Aura IP address. It also does this when you start a new session. If the Wi-Fi network blocks discovery, enter the port from the puck’s main Wireless debugging screen under **Phone connection → Save connection** on the phone.

On the Aura’s main screen, **Track with** appears the first time your paired phone connects. Choose **Aura puck** or **Phone** to start tracking with that device. You can also switch while pointing. The selected circle follows the controller that is actually driving the cursor.

A previously paired phone shows **Phone · offline** when it is unavailable. Open Aura Pointer on the phone with both devices on the same Wi-Fi to make it selectable again. A running phone pointer stays selectable in the background. If you already paired with an earlier version, update both devices and open the app on the phone once.

## Update on the puck

From version 0.6, open Aura Pointer to see the installed version and any available update. Select **Check for updates** for an immediate check, then choose **Download** when a newer release appears. Open the APK from Downloads and approve the update over the installed copy. For earlier versions, use the [download page](https://aura-pointer.vercel.app/).

This single-APK sideload beta uses the prototype signing identity. A Windows launcher, a separate motion-helper APK, and timed PC-started sessions are only part of the earlier tester kit.
