package dev.aurapointer;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Locale;

/** Explicit microphone action for keyboards that disable their own dictation in an inline editor. */
final class PhoneDictation {
    static final int PERMISSION = 86;
    private final PhonePadActivity page;
    private PhoneKeyboard target;
    private SpeechRecognizer recognizer;
    private int generation;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable timeout = () -> { cancel(); message("Dictation finished. Tap the microphone to try again."); };

    PhoneDictation(PhonePadActivity page) { this.page = page; }

    void start(PhoneKeyboard keyboard) {
        cancel();
        target = keyboard;
        if (page.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            page.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION);
        } else listen();
    }

    void permissionResult(int[] grants) {
        if (target == null) return;
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) listen();
        else { cancel(); message("Microphone permission is needed for dictation."); }
    }

    void cancel() {
        generation++;
        main.removeCallbacks(timeout);
        target = null;
        if (recognizer != null) { recognizer.destroy(); recognizer = null; }
    }

    private void message(String value) { Toast.makeText(page, value, Toast.LENGTH_SHORT).show(); }

    private void listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(page)) {
            cancel();
            message("This phone has no enabled speech recognition service.");
            return;
        }
        int ticket = generation;
        recognizer = SpeechRecognizer.createSpeechRecognizer(page);
        recognizer.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle params) { if (ticket == generation) message("Listening on the phone…"); }
            public void onResults(Bundle results) {
                if (ticket != generation) return;
                ArrayList<String> lines = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                PhoneKeyboard editor = target;
                cancel();
                if (editor != null && lines != null && !lines.isEmpty()) editor.dictate(lines.get(0));
            }
            public void onError(int error) {
                if (ticket != generation) return;
                cancel();
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
                    message("Allow microphone access for Aura Pointer and your phone’s speech service.");
                else if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    message("No speech recognized. Tap the microphone to try again.");
                else message("Dictation unavailable. Check the voice typing service on your phone.");
            }
            public void onBeginningOfSpeech() {}
            public void onRmsChanged(float level) {}
            public void onBufferReceived(byte[] buffer) {}
            public void onEndOfSpeech() {}
            public void onPartialResults(Bundle partial) {}
            public void onEvent(int event, Bundle params) {}
        });
        InputMethodSubtype subtype = page.getSystemService(InputMethodManager.class).getCurrentInputMethodSubtype();
        String language = subtype == null ? "" : subtype.getLanguageTag();
        if (language.isEmpty() && subtype != null) language = subtype.getLocale().replace('_', '-');
        Intent request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.isEmpty() ? Locale.getDefault().toLanguageTag() : language);
        main.postDelayed(timeout, 25000);
        recognizer.startListening(request);
    }
}
