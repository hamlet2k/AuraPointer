package dev.aurapointer;

import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import java.text.Normalizer;

/** Key positions in Android's built-in English (US), International style physical layout. */
final class BluetoothKeyboardLayout {
    static final String NAME = "English (US), International style";
    private static final int SHIFT = 2 << 8, ALT_GR = 64 << 8;
    private static final String LOWER = "áéíóúüñ", UPPER = "ÁÉÍÓÚÜÑ";
    private static final String LETTER_KEYS = "aeiouyn";

    static String normalize(String text) { return Normalizer.normalize(text, Normalizer.Form.NFC); }

    static boolean supports(String text) {
        for (int i = 0; i < text.length(); i++) if (strokes(text.charAt(i), false) == null) return false;
        return true;
    }

    static int[] strokes(char ch, boolean capsLock) {
        int letter = LOWER.indexOf(ch);
        boolean upper = letter < 0;
        if (upper) letter = UPPER.indexOf(ch);
        if (letter >= 0) return new int[]{ALT_GR | (upper != capsLock ? SHIFT : 0) | (4 + LETTER_KEYS.charAt(letter) - 'a')};
        switch (ch) {
            case '¡': return new int[]{ALT_GR | 30};
            case '¿': return new int[]{ALT_GR | 56};
            case '´': return new int[]{ALT_GR | 52};
            case '¨': return new int[]{SHIFT | ALT_GR | 52};
            case '¬': return new int[]{ALT_GR | 49};
        }
        if (ch < ' ' || ch > '~') return null;
        // Android's International map produces spacing modifier letters (U+02C6,
        // U+02CB, U+02DC) for these dead keys. Never substitute those in a URL or code.
        if (ch == '^' || ch == '~' || ch == '\u0060') return null;
        byte[] data = BluetoothReports.character(ch, capsLock);
        int stroke = (data[0] << 8) | (data[2] & 255);
        // Space completes a literal dead key, including quotes in code and email.
        if (ch == '\'' || ch == '"') return new int[]{stroke, 44};
        return new int[]{stroke};
    }

    static boolean international(KeyCharacterMap map) {
        int altGr = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_RIGHT_ON;
        return map.get(KeyEvent.KEYCODE_N, altGr) == 'ñ' && map.get(KeyEvent.KEYCODE_SLASH, altGr) == '¿';
    }

    static String receiverStatus() {
        StringBuilder result = new StringBuilder();
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (device == null || device.isVirtual() || !device.isExternal()
                    || device.getKeyboardType() != InputDevice.KEYBOARD_TYPE_ALPHABETIC) continue;
            if (result.length() != 0) result.append("\n");
            result.append(device.getName()).append(international(device.getKeyCharacterMap())
                    ? " · Ready for English and Spanish" : " · Choose " + NAME + " in Physical keyboard");
        }
        return result.toString();
    }
}
