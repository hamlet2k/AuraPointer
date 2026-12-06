package dev.aurapointer;

/** Report IDs are sent separately from their payload by Android's Bluetooth HID API. */
final class BluetoothReports {
    static final int MOUSE = 1, KEYBOARD = 2, NAVIGATION = 3, TOUCHPAD = 4, CONTACT_MAX = 5;
    static final byte[] DESCRIPTOR = {
            // A keyboard with a physical pointer. The Android multitouch driver ignores
            // a separate legacy Mouse collection when the same device has a touchpad.
            0x05, 0x01, 0x09, 0x06, (byte)0xa1, 0x01, (byte)0x85, MOUSE,
            0x09, 0x01, (byte)0xa1, 0x00, 0x05, 0x09, 0x19, 0x01, 0x29, 0x03,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte)0x95, 0x03, (byte)0x81, 0x02,
            0x75, 0x05, (byte)0x95, 0x01, (byte)0x81, 0x03, 0x05, 0x01,
            0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, (byte)0x81, 0x25, 0x7f,
            0x75, 0x08, (byte)0x95, 0x03, (byte)0x81, 0x06,
            // Keep AC Pan in the pointer report so Android attaches both wheels to the same mouse.
            0x05, 0x0c, 0x0a, 0x38, 0x02, (byte)0x95, 1, (byte)0x81, 6, (byte)0xc0,
            // Keyboard: eight modifiers, reserved byte, six key slots and five LED bits.
            (byte)0x85, KEYBOARD,
            0x05, 0x07, 0x19, (byte)0xe0, 0x29, (byte)0xe7, 0x15, 0x00, 0x25, 0x01,
            0x75, 0x01, (byte)0x95, 0x08, (byte)0x81, 0x02,
            0x75, 0x08, (byte)0x95, 0x01, (byte)0x81, 0x03,
            0x19, 0x00, 0x29, 0x65, 0x25, 0x65, (byte)0x95, 0x06, (byte)0x81, 0x00,
            0x05, 0x08, 0x19, 0x01, 0x29, 0x05, 0x25, 0x01, 0x75, 0x01,
            (byte)0x95, 0x05, (byte)0x91, 0x02, 0x75, 0x03, (byte)0x95, 0x01,
            (byte)0x91, 0x03, (byte)0xc0,
            // Consumer controls: application launcher, AC Back, recent applications.
            0x05, 0x0c, 0x09, 0x01, (byte)0xa1, 0x01, (byte)0x85, NAVIGATION,
            0x0a, (byte)0xa2, 0x01, 0x0a, 0x24, 0x02, 0x0a, (byte)0x9f, 0x02,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte)0x95, 0x03, (byte)0x81, 0x02,
            0x75, 0x05, (byte)0x95, 0x01, (byte)0x81, 0x03, (byte)0xc0,
            // Indirect multitouch surface. One contact per report keeps the SDP record small.
            5, 13, 9, 5, (byte)0xa1, 1, (byte)0x85, TOUCHPAD,
            9, 0x22, (byte)0xa1, 2, // Finger logical collection
            9, 0x42, 9, 0x47, 0x15, 0, 0x25, 1, 0x75, 1, (byte)0x95, 2, (byte)0x81, 2, // tip, confidence
            0x75, 6, (byte)0x95, 1, (byte)0x81, 3, // padding
            9, 0x51, 0x75, 8, 0x25, 0x7f, (byte)0x81, 2, // contact ID
            5, 1, 9, 0x30, 9, 0x31, 0x26, (byte)0xff, 15, 0x46, (byte)0xe8, 3,
            0x55, 0x0e, 0x65, 0x11, 0x75, 16, (byte)0x95, 2, (byte)0x81, 2, (byte)0xc0, // X/Y, 100 mm
            5, 13, 9, 0x54, 0x25, 2, 0x45, 0, 0x55, 0, 0x65, 0,
            0x75, 8, (byte)0x95, 1, (byte)0x81, 2, // contact count
            (byte)0x85, CONTACT_MAX, 9, 0x55, 0x25, 2, (byte)0xb1, 2, (byte)0xc0
    };
    static byte[] contact(int id, int halfSpan, boolean down) {
        int x = 2048 + (id == 1 ? -halfSpan : halfSpan);
        return new byte[]{(byte)(down ? 3 : 0), (byte)id, (byte)x, (byte)(x >> 8), 0, 8, (byte)(id == 1 ? 2 : 0)};
    }

    interface Sender { boolean send(int id, byte[] data); }

    static boolean zoom(Sender sender, boolean in) {
        return chord(sender, 1, in ? 0x2e : 0x2d); // Ctrl+= / Ctrl+-
    }

    static boolean navigate(Sender sender, AuraNavigation action) {
        final int meta = 0x08, shift = 0x02;
        switch (action) {
            case HOME:           return chord(sender, meta, 0);           // Tapping Meta toggles the XR launcher.
            case QUICK_SETTINGS: return chord(sender, meta | shift, 0x29); // XR Quick Settings: Meta+Shift+Escape
            case RECENTS:        return consumerKey(sender, 4);            // AC Desktop Show All Windows
            case BACK:           return consumerKey(sender, 2);            // AC Back
            default:             return false;
        }
    }

    private static boolean chord(Sender sender, int modifiers, int usage) {
        byte[] modifierKeys = key(0, false);
        modifierKeys[0] = (byte) modifiers;
        boolean ok = sender.send(KEYBOARD, modifierKeys);
        if (ok && usage != 0) {
            byte[] pressed = modifierKeys.clone();
            pressed[2] = (byte) usage;
            ok = sender.send(KEYBOARD, pressed) && sender.send(KEYBOARD, modifierKeys);
        }
        return sender.send(KEYBOARD, new byte[8]) && ok;
    }

    private static boolean consumerKey(Sender sender, int mask) {
        boolean ok = sender.send(NAVIGATION, new byte[]{(byte) mask});
        return sender.send(NAVIGATION, new byte[1]) && ok;
    }

    static byte[] neutral(boolean input, boolean output, int id) {
        if (output && id == KEYBOARD) return new byte[1];
        if (!input) return null;
        switch (id) {
            case MOUSE: return new byte[5];
            case KEYBOARD: return new byte[8];
            case NAVIGATION: return new byte[1];
            case TOUCHPAD: return new byte[7];
            default: return null;
        }
    }

    static boolean mouse(Sender sender, int buttons, int x, int y, int wheel, int pan) {
        // Preserve direction and total travel. A stationary click still needs one report.
        int largest = Math.max(Math.max(Math.abs(x), Math.abs(y)), Math.max(Math.abs(wheel), Math.abs(pan)));
        int count = Math.max(1, (largest + 126) / 127);
        while (count > 0) {
            int dx = x / count, dy = y / count, scroll = wheel / count;
            int horizontal = pan / count;
            if (!sender.send(MOUSE, new byte[]{(byte)(buttons & 7), (byte)dx, (byte)dy, (byte)scroll, (byte)horizontal}))
                return false;
            pan -= horizontal;
            x -= dx;
            y -= dy;
            wheel -= scroll;
            count--;
        }
        return true;
    }

    static byte[] key(int usage, boolean shift) {
        return new byte[]{(byte)(shift ? 2 : 0), 0, (byte)usage, 0, 0, 0, 0, 0};
    }

    static byte[] character(char ch, boolean capsLock) {
        if (ch >= 'a' && ch <= 'z') return key(4 + ch - 'a', capsLock);
        if (ch >= 'A' && ch <= 'Z') return key(4 + ch - 'A', !capsLock);
        String plain = "1234567890-=[]\\;'\u0060,./";
        String shifted = "!@#$%^&*()_+{}|:\"~<>?";
        int pos = plain.indexOf(ch);
        boolean shift = pos < 0;
        if (shift) pos = shifted.indexOf(ch);
        if (pos < 0) {
            if (ch == ' ') return key(44, false);
            throw new IllegalArgumentException("Unsupported Bluetooth keyboard character");
        }
        // Usage 50 is the non-US key between backslash and semicolon.
        int usage = pos < 10 ? 30 + pos : 45 + pos - 10 + (pos >= 15 ? 1 : 0);
        return key(usage, shift);
    }
}
