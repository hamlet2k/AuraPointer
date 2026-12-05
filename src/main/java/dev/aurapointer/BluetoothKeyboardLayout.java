package dev.aurapointer;

import android.content.Context;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import java.text.Normalizer;
import java.util.Locale;

/** Android physical keyboard mappings. Each stroke packs the modifier above the HID usage. */
enum BluetoothKeyboardLayout {
    US("English (US)"), LATIN("Español (Latinoamérica)");

    final String label;
    private static final int SHIFT = 2 << 8, ALT_GR = 64 << 8;
    private static final String LATIN_PLAIN = "1234567890'¿+{},.-|<";
    private static final String LATIN_SHIFTED = "!\"#$%&/()=?¡*[];:_º>";
    private static final int[] LATIN_KEYS = {30,31,32,33,34,35,36,37,38,39,45,46,48,52,49,54,55,56,53,100};
    BluetoothKeyboardLayout(String label) { this.label = label; }

    @SuppressWarnings("deprecation")
    static BluetoothKeyboardLayout phoneLanguage(Context context) {
        InputMethodSubtype subtype = context.getSystemService(InputMethodManager.class).getCurrentInputMethodSubtype();
        String tag = subtype == null ? "" : subtype.getLanguageTag();
        if (tag.isEmpty() && subtype != null) tag = subtype.getLocale().replace('_', '-');
        Locale locale = Locale.forLanguageTag(tag);
        if ("es".equals(locale.getLanguage()) && !"ES".equals(locale.getCountry())) return LATIN;
        if ("en".equals(locale.getLanguage()) && (locale.getCountry().isEmpty() || "US".equals(locale.getCountry()))) return US;
        return null;
    }

    static String normalize(String text) { return Normalizer.normalize(text, Normalizer.Form.NFC); }

    boolean supports(String text) {
        for (int i = 0; i < text.length(); i++) if (strokes(text.charAt(i), false) == null) return false;
        return true;
    }

    int[] strokes(char ch, boolean capsLock) {
        if (this == US) {
            if (ch < ' ' || ch > '~') return null;
            byte[] key = BluetoothReports.character(ch, capsLock);
            return new int[]{(key[0] << 8) | (key[2] & 255)};
        }
        // Android 14 InputDevices/res/raw/keyboard_layout_spanish_latin.kcm.
        if (ch >= 'a' && ch <= 'z') return new int[]{(capsLock ? SHIFT : 0) | (4 + ch - 'a')};
        if (ch >= 'A' && ch <= 'Z') return new int[]{(capsLock ? 0 : SHIFT) | (4 + ch - 'A')};
        if (ch == 'ñ' || ch == 'Ñ') return new int[]{51 | ((ch == 'Ñ') != capsLock ? SHIFT : 0)};
        int accent = "áéíóúüÁÉÍÓÚÜ".indexOf(ch);
        if (accent >= 0) {
            int vowel = "aeiouu".charAt(accent % 6) - 'a' + 4;
            return new int[]{47 | (accent % 6 == 5 ? SHIFT : 0), vowel | ((accent >= 6) != capsLock ? SHIFT : 0)};
        }
        int index = LATIN_PLAIN.indexOf(ch);
        if (index >= 0) return new int[]{LATIN_KEYS[index]};
        index = LATIN_SHIFTED.indexOf(ch);
        if (index >= 0) return new int[]{LATIN_KEYS[index] | SHIFT};
        switch (ch) {
            case ' ': return new int[]{44};
            case '@': return new int[]{20 | ALT_GR};
            case '\\': return new int[]{45 | ALT_GR};
            case '¬': return new int[]{53 | ALT_GR};
            // A dead key followed by Space emits the accent itself.
            case '~': return new int[]{48 | ALT_GR, 44};
            case '^': return new int[]{52 | ALT_GR, 44};
            case '\u0060': return new int[]{49 | ALT_GR, 44};
            case '´': return new int[]{47, 44};
            case '¨': return new int[]{47 | SHIFT, 44};
            default: return null;
        }
    }
}
