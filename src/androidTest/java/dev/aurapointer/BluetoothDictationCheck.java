package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Sends a fixed recognition result to an already paired Bluetooth test receiver with a focused text field. */
final class BluetoothDictationCheck {
    static void run(Instrumentation test, boolean keyboard) {
        PhonePadActivity page = (PhonePadActivity) test.startActivitySync(
                new Intent(test.getTargetContext(), PhonePadActivity.class)
                        .setAction(PhonePadActivity.BLUETOOTH).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Bundle result = new Bundle();
        CountDownLatch written = new CountDownLatch(1);
        PhoneKeyboard[] editor = new PhoneKeyboard[1];
        long deadline = SystemClock.elapsedRealtime() + 30000;
        try {
            while (editor[0] == null && SystemClock.elapsedRealtime() < deadline) {
                test.runOnMainSync(() -> {
                    PhoneKeyboard.Output connection = page.keyboardOutput();
                    if (connection == null || page.nativeTyping()) return;
                    editor[0] = new PhoneKeyboard(page, page.findViewById(android.R.id.content), connection, true);
                    if (keyboard) {
                        editor[0].show();
                        android.view.inputmethod.InputConnection ime = page.getCurrentFocus()
                                .onCreateInputConnection(new android.view.inputmethod.EditorInfo());
                        for (String chunk : new String[]{"book", "keeper", " ", "zzz", "z"})
                            ime.commitText(chunk, 1);
                        editor[0].hide();
                    } else editor[0].dictate("Bluetooth voice check");
                    editor[0].afterTyping(written::countDown);
                });
                if (editor[0] == null) SystemClock.sleep(200);
            }
            result.putBoolean("sent_over_hid", editor[0] != null && written.await(5, TimeUnit.SECONDS));
            // Keep the link alive beyond Android's key-repeat delay with no further input.
            if (keyboard) SystemClock.sleep(1000);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            test.runOnMainSync(() -> {
                if (editor[0] != null) editor[0].close();
                page.finish();
            });
        }
        test.finish(result.getBoolean("sent_over_hid") ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }
}
