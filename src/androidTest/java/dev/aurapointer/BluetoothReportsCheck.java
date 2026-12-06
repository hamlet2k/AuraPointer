package dev.aurapointer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class BluetoothReportsCheck {
    static void run() {
        require(BluetoothReports.DESCRIPTOR.length + 4 <= 255, "HID descriptor and its four-byte SDP sequence header fit the length field");
        for (boolean spread : new boolean[]{true, false}) {
            List<byte[]> shortcut = new ArrayList<>();
            require(BluetoothReports.zoom((id, data) -> id == BluetoothReports.KEYBOARD && shortcut.add(data), spread)
                    && shortcut.size() == 4 && shortcut.get(1)[0] == 1 && shortcut.get(1)[2] == (spread ? 46 : 45)
                    && Arrays.equals(shortcut.get(3), new byte[8]), "zoom shortcut and modifier release");
        }
        byte[] left = BluetoothReports.contact(1, 700, true), right = BluetoothReports.contact(2, 700, true);
        require(left[0] == 3 && left[6] == 2 && right[0] == 3 && right[6] == 0
                && BluetoothReports.contact(1, 700, false)[0] == 0, "hybrid frame counts and tip release");
        checkNavigation(AuraNavigation.HOME, 2, new int[][]{{8, 0}, {0, 0}});
        checkNavigation(AuraNavigation.QUICK_SETTINGS, 2, new int[][]{{10, 0}, {10, 41}, {10, 0}, {0, 0}});
        checkNavigation(AuraNavigation.RECENTS, 3, new int[][]{{4}, {0}});
        checkNavigation(AuraNavigation.BACK, 3, new int[][]{{2}, {0}});
        require(BluetoothController.knownAura("Android XR Puck") && BluetoothController.knownAura("XREAL AURA")
                && !BluetoothController.knownAura("Aura headphones"), "recognize a stock paired puck");
        require(BluetoothKeyboardLayout.supports("¿Mañana? ¡Sí! ÁÉÍÓÚ pingüino Ñ @"), "Spanish coverage");
        require(!BluetoothKeyboardLayout.supports("🙂"), "unsupported character");
        require(Arrays.equals(BluetoothKeyboardLayout.strokes('ñ', true), new int[]{17 | (66 << 8)}), "caps-lock ñ");
        require(Arrays.equals(BluetoothKeyboardLayout.strokes('ü', false), new int[]{28 | (64 << 8)}), "direct diaeresis");
        require(Arrays.equals(BluetoothKeyboardLayout.strokes('¿', false), new int[]{56 | (64 << 8)}), "inverted question mark");
        require(BluetoothKeyboardLayout.normalize("n\u0303").equals("ñ"), "decomposed phone IME text");
        for (char c = 32; c <= 126; c++) {
            boolean exact = c != '^' && c != '~' && c != '\u0060';
            require((BluetoothKeyboardLayout.strokes(c, false) != null) == exact, "International layout support for " + c);
        }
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
            require(id == BluetoothReports.MOUSE && data.length == 5, "mouse report shape");
            return reports.add(data);
        };
        require(BluetoothReports.mouse(receiver, 1, 383, -257, 3, 0), "send motion");
        List<Integer> pan = new ArrayList<>();
        require(BluetoothReports.mouse((id, bytes) -> {
            require(id == BluetoothReports.MOUSE && bytes.length == 5, "horizontal wheel on the same mouse");
            pan.add((int)bytes[4]);
            return true;
        }, 0, 0, 0, 0, -280) && pan.size() == 3 && pan.stream().mapToInt(Integer::intValue).sum() == -280,
                "horizontal wheel split");
        int x = 0, y = 0, wheel = 0;
        for (byte[] data : reports) {
            require(data[0] == 1 && data[1] >= 0 && data[2] <= 0, "drag direction");
            x += data[1]; y += data[2]; wheel += data[3];
        }
        require(reports.size() == 4 && x == 383 && y == -257 && wheel == 3, "split travel");
        reports.clear();
        BluetoothReports.mouse(receiver, 0, 0, 0, 0, 0);
        require(reports.size() == 1 && Arrays.equals(reports.get(0), new byte[5]), "stationary release");
        require(!BluetoothReports.mouse((id, data) -> false, 1, 128, 0, 0, 0), "transport failure");
        require(BluetoothReports.neutral(true, false, 2).length == 8
                && BluetoothReports.neutral(false, true, 2).length == 1
                && BluetoothReports.neutral(true, false, 9) == null, "initial host report");
    }

    private static void require(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }

    private static void checkNavigation(AuraNavigation action, int reportId, int[][] expected) {
        List<byte[]> reports = new ArrayList<>();
        require(BluetoothReports.navigate((id, data) -> id == reportId && reports.add(data), action), action.name());
        require(reports.size() == expected.length, action + " sequence length");
        for (int i = 0; i < expected.length; i++) {
            byte[] wanted = new byte[reportId == BluetoothReports.KEYBOARD ? 8 : 1];
            wanted[0] = (byte) expected[i][0];
            if (wanted.length == 8) wanted[2] = (byte) expected[i][1];
            require(Arrays.equals(wanted, reports.get(i)), action + " report " + i);
        }
    }
}
