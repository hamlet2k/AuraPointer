package dev.aurapointer;

import java.io.IOException;

/** A two-contact indirect touchpad on the same HID stream as the network mouse. */
final class NetworkPinch {
    interface Writer { void write(String command) throws IOException; }
    private float start;
    private int last;

    static String register() {
        String finger = "5,13,9,34,161,2,9,66,9,71,21,0,37,1,117,1,149,2,129,2,"
                + "117,6,149,1,129,3,9,81,117,8,37,127,129,2,5,1,9,48,21,0,38,255,15,"
                + "53,0,70,232,3,85,14,101,17,117,16,149,1,129,2,9,49,70,88,2,129,2,192,";
        return "{\"id\":2,\"command\":\"register\",\"name\":\"Aura Pointer Zoom Touchpad\","
                + "\"vid\":4617,\"pid\":41,\"bus\":\"usb\",\"descriptor\":[5,13,9,5,161,1,133,4,"
                + finger + finger + "5,13,9,84,21,0,37,2,53,0,69,0,85,0,101,0,117,8,149,1,129,2,"
                + "133,5,9,85,37,2,177,2,192],\"feature_reports\":[{\"id\":5,\"data\":[5,2]}]}\n";
    }

    void send(float span, Writer writer) throws IOException {
        if (span == 0 && start == 0) return;
        boolean down = span > 0;
        if (start == 0) start = span;
        int half = down ? Math.max(1, Math.min(2047, Math.round(700 * span / start))) : last;
        if (down && half == last) return;
        int left = 2048 - half, right = 2048 + half, tip = down ? 3 : 0;
        writer.write("{\"id\":2,\"command\":\"report\",\"report\":[4," + tip + ",1," + (left & 255)
                + "," + (left >> 8) + ",0,8," + tip + ",2," + (right & 255) + "," + (right >> 8)
                + ",0,8," + (down ? 2 : 0) + "]}\n");
        last = down ? half : 0;
        if (!down) start = 0;
    }
}
