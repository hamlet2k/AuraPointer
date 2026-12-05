package dev.aurapointer;

import android.content.Context;
import android.graphics.Color;
import android.icu.text.BreakIterator;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** An attached editor hosts the phone IME. The visible trackpad keeps its touch area. */
final class PhoneKeyboard {
    interface Output {
        void type(int backspaces, String insertion, boolean clipboard, boolean enter) throws Exception;
    }
    static final int LIMIT = 1024;
    private final PhonePadActivity page;
    private final FrameLayout surface;
    private final Output peer;
    private final boolean bluetooth;
    private final InputMethodManager ime;
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private Field field;
    private String shadow = "";
    private boolean busy, closed, allowPaste;

    PhoneKeyboard(PhonePadActivity page, FrameLayout surface, Output peer, boolean bluetooth) {
        this.page = page;
        this.surface = surface;
        this.peer = peer;
        this.bluetooth = bluetooth;
        ime = page.getSystemService(InputMethodManager.class);
    }

    void dictate(String finalText) {
        if (closed || finalText.isEmpty()) return;
        if (bluetooth && !page.nativeTyping()) {
            finalText = BluetoothKeyboardLayout.normalize(finalText);
            if (!BluetoothKeyboardLayout.supports(finalText)) {
                Toast.makeText(page, "This phrase contains a character the Bluetooth keyboard cannot send.", Toast.LENGTH_LONG).show();
                return;
            }
        }
        if (field != null) {
            int pos = Math.max(0, field.getSelectionEnd());
            field.getText().insert(pos, finalText);
        } else write(0, finalText, false);
    }

    void allowPaste(boolean value) { allowPaste = value; }
    boolean editing() { return field != null; }

    void show() {
        if (closed) return;
        if (field == null) {
            page.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            attachField();
        }
        Field current = field;
        current.requestFocus();
        current.post(() -> { if (field == current) ime.showSoftInput(current, InputMethodManager.SHOW_IMPLICIT); });
    }

    private void attachField() {
        field = new Field(page);
        surface.addView(field, new FrameLayout.LayoutParams(1, 1));
        field.requestFocus();
    }

    void hide() {
        if (field == null) return;
        ime.hideSoftInputFromWindow(field.getWindowToken(), 0);
        removeField();
        page.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    private void removeField() {
        Field old = field;
        field = null;
        shadow = "";
        old.getText().clear();
        surface.removeView(old);
    }

    // Give each new remote editing target its own InputConnection. Late composing
    // updates from the previous field cannot delete or correct text in the new one.
    void newTarget() {
        if (field == null) return;
        boolean visible = page.imeVisible();
        removeField();
        attachField();
        ime.restartInput(field);
        if (visible) show();
    }

    void close() {
        closed = true;
        hide();
        pending.clear();
        writer.shutdownNow();
    }

    // Preserve click/keyboard order while large edits are still being transmitted.
    void afterTyping(Runnable pointerEvent) {
        if (closed) return;
        pending.add(pointerEvent);
        drain();
    }

    private void drain() {
        while (!closed && !busy && !pending.isEmpty()) pending.remove().run();
    }

    private void write(int remove, String text, boolean enter) {
        if (closed || remove == 0 && text.isEmpty() && !enter) return;
        boolean paste = !bluetooth && needsPaste(text);
        pending.add(() -> {
            busy = true;
            writer.execute(() -> {
                try {
                    peer.type(remove, text, paste, enter);
                    page.runOnUiThread(() -> { busy = false; drain(); });
                } catch (Exception lost) {
                    page.runOnUiThread(() -> {
                        if (closed) return;
                        page.keyboardFailed(this);
                        Toast.makeText(page, "Typing stopped. Reconnect and check the field on the Aura.", Toast.LENGTH_LONG).show();
                    });
                }
            });
        });
        drain();
    }

    private void changed(String text) {
        String next = bluetooth && !page.nativeTyping() ? BluetoothKeyboardLayout.normalize(text) : text;
        int prefix = commonPrefix(shadow, next);
        write(deletions(shadow, prefix), next.substring(prefix), false);
        shadow = next;
    }

    static boolean needsPaste(CharSequence text) {
        for (int i = 0; i < text.length(); i++)
            if (text.charAt(i) < ' ' || text.charAt(i) > '~') return true;
        return false;
    }

    static int commonPrefix(String before, String after) {
        int limit = Math.min(before.length(), after.length()), pos = 0;
        while (pos < limit && before.charAt(pos) == after.charAt(pos)) pos++;
        BreakIterator oldChars = BreakIterator.getCharacterInstance(), newChars = BreakIterator.getCharacterInstance();
        oldChars.setText(before);
        newChars.setText(after);
        while (pos > 0 && (!oldChars.isBoundary(pos) || !newChars.isBoundary(pos))) pos--;
        return pos;
    }

    static int deletions(String text, int prefix) {
        BreakIterator chars = BreakIterator.getCharacterInstance();
        chars.setText(text);
        int count = 0;
        for (int pos = chars.following(prefix); pos != BreakIterator.DONE; pos = chars.next()) count++;
        return count;
    }

    private final class Field extends EditText {
        Field(Context context) {
            super(context);
            setSingleLine(true);
            setInputType(InputType.TYPE_CLASS_TEXT);
            setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                    | EditorInfo.IME_FLAG_NO_FULLSCREEN);
            setImeActionLabel("Enter", EditorInfo.IME_ACTION_GO);
            setContentDescription("Type on the Aura");
            setSaveEnabled(false);
            setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            setTextColor(Color.TRANSPARENT);
            setCursorVisible(false);
            setBackground(null);
            setPadding(0, 0, 0, 0);
            setFilters(new InputFilter[]{(src, start, end, dest, from, to) -> {
                if (field != this || end == start) return null;
                String candidate = dest.subSequence(0, from).toString() + src.subSequence(start, end) + dest.subSequence(to, dest.length());
                String error = null;
                if (candidate.length() > LIMIT) error = "This edit is too long. Hide and reopen the keyboard, or send shorter pieces.";
                else if (bluetooth && !page.nativeTyping() && !BluetoothKeyboardLayout.supports(BluetoothKeyboardLayout.normalize(candidate)))
                    error = "This character is unavailable on the Bluetooth keyboard.";
                else if (!bluetooth && !allowPaste && needsPaste(src.subSequence(start, end)))
                    error = "Enable Unicode paste in Trackpad help to send this character.";
                if (error == null) return null;
                Toast.makeText(page, error, Toast.LENGTH_SHORT).show();
                return dest.length() == 0 && length() > 0 ? getText().toString() : dest.subSequence(from, to);
            }});
            addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
                public void onTextChanged(CharSequence value, int start, int before, int count) {}
                public void afterTextChanged(Editable value) {
                    if (field != Field.this) return;
                    changed(value.toString());
                    // End a long local composition at a word boundary. Keep already
                    // transmitted text on the Aura and let the user continue typing.
                    if (value.length() > LIMIT / 2 && Character.isWhitespace(value.charAt(value.length() - 1))) {
                        post(() -> {
                            if (field == Field.this && length() > LIMIT / 2
                                    && Character.isWhitespace(getText().charAt(length() - 1))
                                    && android.view.inputmethod.BaseInputConnection.getComposingSpanStart(getText()) < 0)
                                newTarget();
                        });
                    }
                }
            });
            setOnEditorActionListener((view, id, event) -> {
                if (field != this || event != null && event.getKeyCode() != KeyEvent.KEYCODE_ENTER) return false;
                if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) {
                    write(0, "", true);
                    newTarget();
                }
                return true;
            });
        }

        private boolean remoteDelete(int before, int after) {
            if (field != this || before != 1 || after != 0 || length() != 0) return false;
            write(1, "", false);
            return true;
        }

        @Override public InputConnection onCreateInputConnection(EditorInfo info) {
            InputConnection base = super.onCreateInputConnection(info);
            if (base == null) return null;
            return new InputConnectionWrapper(base, false) {
                @Override public boolean deleteSurroundingText(int before, int after) {
                    return remoteDelete(before, after) || super.deleteSurroundingText(before, after);
                }
                @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) {
                    return remoteDelete(before, after) || super.deleteSurroundingTextInCodePoints(before, after);
                }
            };
        }

        @Override public boolean onKeyDown(int code, KeyEvent event) {
            if (code == KeyEvent.KEYCODE_DEL && remoteDelete(1, 0)) return true;
            return super.onKeyDown(code, event);
        }
    }
}
