package dev.aurapointer;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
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
import android.widget.CheckBox;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.Spinner;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A normal phone text field drives the focused Aura field through the current paired session. */
final class PhoneKeyboard {
    interface Output {
        void type(int backspaces, String insertion, boolean clipboard, boolean enter, BluetoothKeyboardLayout layout) throws Exception;
    }
    static final int LIMIT = 1024;
    private final PhonePadActivity page;
    private final Output peer;
    private final AlertDialog dialog;
    private final CheckBox unicode;
    private final Field field;
    private final Spinner layoutChoice;
    private final BluetoothKeyboardLayout reportedLayout;
    private final ArrayDeque<Edit> pending = new ArrayDeque<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private String delivered = "";
    private boolean busy, clearing, closing, failed;

    private static final class Edit {
        final String text;
        final boolean backspace, enter, allowPaste;
        final BluetoothKeyboardLayout layout;
        Edit(String text, boolean backspace, boolean enter, boolean allowPaste, BluetoothKeyboardLayout layout) {
            this.text = text;
            this.backspace = backspace;
            this.enter = enter;
            this.allowPaste = allowPaste;
            this.layout = layout;
        }
    }

    PhoneKeyboard(PhonePadActivity page, Output peer, boolean allowClipboard) {
        this.page = page;
        this.peer = peer;
        reportedLayout = allowClipboard ? null : BluetoothKeyboardLayout.phoneLanguage(page);
        SharedPreferences savedLayouts = page.getSharedPreferences("bluetooth_pointer", 0);
        String layoutKey = "keyboard_layout_" + savedLayouts.getString("receiver", "");
        LinearLayout body = new LinearLayout(page);
        body.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(24 * page.getResources().getDisplayMetrics().density);
        body.setPadding(inset, 0, inset, 0);
        if (allowClipboard) layoutChoice = null;
        else {
            TextView label = new TextView(page);
            label.setText("Physical keyboard layout on the Aura");
            body.addView(label);
            layoutChoice = new Spinner(page);
            layoutChoice.setContentDescription(label.getText());
            String auto = reportedLayout == null ? "Choose the Aura’s layout…" : "Phone keyboard language (" + reportedLayout.label + ")";
            ArrayAdapter<String> choices = new ArrayAdapter<>(page, android.R.layout.simple_spinner_item,
                    new String[]{auto, BluetoothKeyboardLayout.US.label, BluetoothKeyboardLayout.LATIN.label});
            choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            layoutChoice.setAdapter(choices);
            String saved = savedLayouts.getString(layoutKey, "");
            layoutChoice.setSelection("LATIN".equals(saved) ? 2 : "US".equals(saved) ? 1 : 0);
            body.addView(layoutChoice);
            TextView receiverHelp = new TextView(page);
            receiverHelp.setText("On the Aura, select the same layout in Settings → System → Keyboard → Physical keyboard.");
            body.addView(receiverHelp);
        }
        unicode = new CheckBox(page);
        unicode.setText("Allow Unicode paste (replaces the Aura clipboard)");
        unicode.setVisibility(allowClipboard ? View.VISIBLE : View.GONE);
        TextView hint = new TextView(page);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        hint.setVisibility(View.GONE);
        unicode.setOnCheckedChangeListener((button, checked) -> hint.setVisibility(View.GONE));
        field = new Field(page);
        field.setHint("Type in the selected Aura field");
        if (layoutChoice != null) {
            field.setEnabled(layout() != null);
            if (layout() == null) field.setHint("Choose the physical keyboard layout above");
            layoutChoice.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onNothingSelected(AdapterView<?> parent) {}
                @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    savedLayouts.edit().putString(layoutKey, position == 1 ? "US" : position == 2 ? "LATIN" : "").apply();
                    boolean enabled = layout() != null;
                    field.setHint(enabled ? "Type in the selected Aura field" : "Choose the physical keyboard layout above");
                    if (enabled && !field.isEnabled()) {
                        field.setEnabled(true);
                        field.requestFocus();
                        field.post(() -> page.getSystemService(InputMethodManager.class).showSoftInput(field, InputMethodManager.SHOW_IMPLICIT));
                    } else if (!enabled) field.setEnabled(false);
                    hint.setVisibility(View.GONE);
                }
            });
        }
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT);
        field.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setImeActionLabel("Enter", EditorInfo.IME_ACTION_GO);
        field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setFilters(new InputFilter[]{(src, start, end, dest, from, to) -> {
            String error = null;
            if (dest.length() - (to - from) + (end - start) > LIMIT) {
                error = "This entry is full. Tap Done and reopen Keyboard to keep typing.";
            } else if (layoutChoice != null && end > start) {
                BluetoothKeyboardLayout layout = layout();
                String old = BluetoothKeyboardLayout.normalize(dest.toString());
                String edited = BluetoothKeyboardLayout.normalize(dest.subSequence(0, from).toString()
                        + src.subSequence(start, end) + dest.subSequence(to, dest.length()));
                if (layout == null) error = "Choose the physical keyboard layout above.";
                else if (!layout.supports(edited.substring(commonPrefix(old, edited))))
                    error = "This character has no key in " + layout.label + ". Check the physical keyboard layout.";
            } else if (allowClipboard && !unicode.isChecked() && needsPaste(src.subSequence(start, end))) {
                error = "Turn on Unicode paste for this character, then type it again.";
            }
            if (error == null) return null;
            hint.setText(error);
            hint.setVisibility(View.VISIBLE);
            // A full-field replacement (for example from accessibility) filters against an
            // empty destination. Keep the existing entry so rejecting it cannot erase Aura text.
            return dest.length() == 0 && field.length() > 0 ? field.getText().toString() : dest.subSequence(from, to);
        }});
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable value) {
                if (!clearing) queue(false, false);
            }
        });
        field.setOnEditorActionListener((v, id, event) -> {
            if (event != null && event.getKeyCode() != KeyEvent.KEYCODE_ENTER) return false;
            if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) enter();
            return true;
        });
        body.addView(field);
        body.addView(unicode);
        body.addView(hint);
        dialog = new AlertDialog.Builder(page).setTitle("Aura keyboard").setView(body)
                .setPositiveButton("Done", null).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnDismissListener(d -> {
            pending.clear();
            io.shutdownNow();
            clearing = true;
            field.getText().clear();
            delivered = "";
        });
    }

    void show() {
        if (field.isEnabled()) field.requestFocus();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.getWindow().setSoftInputMode(field.isEnabled() ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            closing = true;
            if (!busy) dialog.dismiss();
            else { field.setEnabled(false); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false); }
        });
        if (field.isEnabled()) field.post(() -> field.getContext().getSystemService(InputMethodManager.class)
                .showSoftInput(field, InputMethodManager.SHOW_IMPLICIT));
    }

    void dismiss() { dialog.dismiss(); }

    private BluetoothKeyboardLayout layout() {
        if (layoutChoice == null) return null;
        switch (layoutChoice.getSelectedItemPosition()) {
            case 1: return BluetoothKeyboardLayout.US;
            case 2: return BluetoothKeyboardLayout.LATIN;
            default: return reportedLayout;
        }
    }

    private void enter() {
        queue(false, true);
        clearing = true;
        field.getText().clear();
        clearing = false;
    }

    private void queue(boolean backspace, boolean enter) {
        if (closing || failed || !dialog.isShowing()) return;
        BluetoothKeyboardLayout layout = layout();
        if (layoutChoice != null && layout == null) return;
        String text = field.getText().toString();
        if (layout != null) text = BluetoothKeyboardLayout.normalize(text);
        Edit last = pending.peekLast();
        if (!backspace && last != null && !last.backspace && !last.enter && last.allowPaste == unicode.isChecked()
                && layout == last.layout)
            pending.removeLast();
        pending.add(new Edit(text, backspace, enter, unicode.isChecked(), layout));
        if (!busy) sendNext();
    }

    static boolean needsPaste(CharSequence text) {
        for (int i = 0; i < text.length(); i++)
            if (text.charAt(i) < ' ' || text.charAt(i) > '~') return true;
        return false;
    }

    // A correction can change an earlier word. Rewrite only the suffix of this typing session,
    // at whole grapheme boundaries so an emoji or combining mark is deleted as one keystroke.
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

    private void sendNext() {
        Edit edit = pending.poll();
        busy = edit != null;
        if (!busy) {
            if (closing) dialog.dismiss();
            return;
        }
        String previous = delivered;
        io.execute(() -> {
            try {
                int prefix = commonPrefix(previous, edit.text);
                String insert = edit.text.substring(prefix);
                boolean paste = edit.layout == null && needsPaste(insert);
                if (paste && !edit.allowPaste) throw new IllegalStateException();
                int remove = deletions(previous, prefix) + (edit.backspace ? 1 : 0);
                if (remove != 0 || !insert.isEmpty() || edit.enter) peer.type(remove, insert, paste, edit.enter, edit.layout);
                page.runOnUiThread(() -> {
                    if (!dialog.isShowing()) return;
                    delivered = edit.enter ? "" : edit.text;
                    sendNext();
                });
            } catch (Exception interrupted) {
                page.runOnUiThread(() -> {
                    if (!dialog.isShowing()) return;
                    busy = false;
                    failed = true;
                    pending.clear();
                    field.setKeyListener(null);
                    field.setError("Typing stopped. Check the field on the Aura, then reopen Keyboard.");
                    field.requestFocus();
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                });
            }
        });
    }

    private final class Field extends EditText {
        Field(Context context) { super(context); }

        @Override public InputConnection onCreateInputConnection(EditorInfo info) {
            InputConnection base = super.onCreateInputConnection(info);
            if (base == null) return null;
            return new InputConnectionWrapper(base, false) {
                @Override public boolean deleteSurroundingText(int before, int after) {
                    if (before == 1 && after == 0 && length() == 0) { queue(true, false); return true; }
                    return super.deleteSurroundingText(before, after);
                }
                @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) {
                    if (before == 1 && after == 0 && length() == 0) { queue(true, false); return true; }
                    return super.deleteSurroundingTextInCodePoints(before, after);
                }
            };
        }

        @Override public boolean onKeyDown(int code, KeyEvent event) {
            if (code == KeyEvent.KEYCODE_DEL && length() == 0) { queue(true, false); return true; }
            return super.onKeyDown(code, event);
        }
    }
}
