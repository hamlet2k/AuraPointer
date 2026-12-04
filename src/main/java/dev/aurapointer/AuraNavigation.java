package dev.aurapointer;

enum AuraNavigation {
    HOME("input keyevent KEYCODE_ALL_APPS"),
    RECENTS("input keyevent KEYCODE_APP_SWITCH"),
    QUICK_SETTINGS("cmd statusbar expand-settings"),
    BACK("input keyevent KEYCODE_BACK");

    final String command;

    AuraNavigation(String command) { this.command = command; }
}
