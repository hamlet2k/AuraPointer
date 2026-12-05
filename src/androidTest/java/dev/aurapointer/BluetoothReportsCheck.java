package dev.aurapointer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class BluetoothReportsCheck {
    static void run() {
        require(BluetoothController.knownAura("Android XR Puck") && BluetoothController.knownAura("XREAL AURA")
                && !BluetoothController.knownAura("Aura headphones"), "recognize a stock paired puck");
        BluetoothKeyboardLayout latin = BluetoothKeyboardLayout.LATIN;
        require(latin.supports("¿Mañana? ¡Sí! ÁÉÍÓÚ pingüino Ñ @"), "Latin American Spanish coverage");
        require(!latin.supports("🙂"), "unsupported character");
        require(Arrays.equals(latin.strokes('ñ', true), new int[]{51 | 512}), "caps-lock ñ");
        require(Arrays.equals(latin.strokes('ü', false), new int[]{47 | 512, 24}), "diaeresis");
        require(Arrays.equals(latin.strokes('@', false), new int[]{20 | (64 << 8)}), "AltGr Q");
        require(BluetoothKeyboardLayout.normalize("n\u0303").equals("ñ"), "decomposed phone IME text");
        for (char c = 32; c <= 126; c++) require(latin.strokes(c, false) != null, "Latin layout missing " + c);
        // The receiver must get every printable key exactly once, including shifted punctuation.
        boolean[][] keys = new boolean[2][256];
        for (char c = 32; c <= 126; c++) {
            byte[] data = BluetoothReports.character(c, false);
            int shifted = data[0] == 2 ? 1 : 0;
            int usage = data[2] & 255;
            require(data.length == 8 && usage > 0 && !keys[shifted][usage], "duplicate key " + c);
            keys[shifted][usage] = true;
        }
        require(Arrays.equals(BluetoothReports.character('A', true), BluetoothReports.key(4, false)), "caps lock");
        require(Arrays.equals(BluetoothReports.character('@', false), BluetoothReports.key(31, true)), "at sign");
        require(Arrays.equals(BluetoothReports.character(';', false), BluetoothReports.key(51, false)), "semicolon");
        require(Arrays.equals(BluetoothReports.character('?', false), BluetoothReports.key(56, true)), "question mark");
        try {
            BluetoothReports.character('\u00e9', false);
            throw new AssertionError("unsupported character was accepted");
        } catch (IllegalArgumentException expected) { }

        List<byte[]> reports = new ArrayList<>();
        BluetoothReports.Sender receiver = (id, data) -> {
            require(id == BluetoothReports.MOUSE && data.length == 4, "mouse report shape");
            return reports.add(data);
        };
        require(BluetoothReports.mouse(receiver, 1, 383, -257, 3), "send motion");
        int x = 0, y = 0, wheel = 0;
        for (byte[] data : reports) {
            require(data[0] == 1 && data[1] >= 0 && data[2] <= 0, "drag direction");
            x += data[1]; y += data[2]; wheel += data[3];
        }
        require(reports.size() == 4 && x == 383 && y == -257 && wheel == 3, "split travel");
        reports.clear();
        BluetoothReports.mouse(receiver, 0, 0, 0, 0);
        require(reports.size() == 1 && Arrays.equals(reports.get(0), new byte[4]), "stationary release");
        require(!BluetoothReports.mouse((id, data) -> false, 1, 128, 0, 0), "transport failure");
        require(BluetoothReports.neutral(true, false, 2).length == 8
                && BluetoothReports.neutral(false, true, 2).length == 1
                && BluetoothReports.neutral(true, false, 9) == null, "initial host report");
    }

    private static void require(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }
}
