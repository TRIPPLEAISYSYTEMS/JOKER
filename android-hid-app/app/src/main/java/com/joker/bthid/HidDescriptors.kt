package com.joker.bthid

/**
 * Combined USB/Bluetooth HID Report Descriptor:
 *   Report ID 1: Standard 8-byte Boot-compatible Keyboard
 *   Report ID 2: 3-button Mouse with X, Y relative deltas and vertical Wheel
 *   Report ID 3: Consumer Control (16-bit media, volume, brightness & browser keys)
 */
object HidDescriptors {
    const val REPORT_ID_KEYBOARD: Int = 1
    const val REPORT_ID_MOUSE: Int = 2
    const val REPORT_ID_CONSUMER: Int = 3

    const val MOD_LEFT_CTRL: Byte = 0x01
    const val MOD_LEFT_SHIFT: Byte = 0x02
    const val MOD_LEFT_ALT: Byte = 0x04
    const val MOD_LEFT_GUI: Byte = 0x08

    // Special HID key codes
    const val KEY_ENTER: Byte = 0x28
    const val KEY_ESC: Byte = 0x29
    const val KEY_BACKSPACE: Byte = 0x2A
    const val KEY_TAB: Byte = 0x2B
    const val KEY_SPACE: Byte = 0x2C
    const val KEY_F2: Byte = 0x3B
    const val KEY_F5: Byte = 0x3E
    const val KEY_F9: Byte = 0x42
    const val KEY_F15: Byte = 0x6A
    const val KEY_RIGHT: Byte = 0x4F
    const val KEY_LEFT: Byte = 0x50
    const val KEY_DOWN: Byte = 0x51
    const val KEY_UP: Byte = 0x52
    const val KEY_PAGE_UP: Byte = 0x4B
    const val KEY_PAGE_DOWN: Byte = 0x4E
    const val KEY_HOME: Byte = 0x4A
    const val KEY_END: Byte = 0x4D
    const val KEY_DELETE: Byte = 0x4C
    const val KEY_A: Byte = 0x04
    const val KEY_C: Byte = 0x06
    const val KEY_D: Byte = 0x07
    const val KEY_F: Byte = 0x09
    const val KEY_J: Byte = 0x0D
    const val KEY_K: Byte = 0x0E
    const val KEY_L: Byte = 0x0F
    const val KEY_M: Byte = 0x10
    const val KEY_R: Byte = 0x15
    const val KEY_S: Byte = 0x16
    const val KEY_T: Byte = 0x17
    const val KEY_V: Byte = 0x19
    const val KEY_W: Byte = 0x1A
    const val KEY_X: Byte = 0x1B
    const val KEY_1: Byte = 0x1E
    const val KEY_2: Byte = 0x1F
    const val KEY_CAPS_LOCK: Byte = 0x39

    // Standard HID Consumer Control Usage IDs (Usage Page 0x0C, 16-bit LE)
    const val CC_PLAY_PAUSE: Int = 0x00CD
    const val CC_NEXT_TRACK: Int = 0x00B5
    const val CC_PREV_TRACK: Int = 0x00B6
    const val CC_STOP: Int = 0x00B7
    const val CC_FAST_FORWARD: Int = 0x00B3
    const val CC_REWIND: Int = 0x00B4
    const val CC_MUTE: Int = 0x00E2
    const val CC_VOL_UP: Int = 0x00E9
    const val CC_VOL_DOWN: Int = 0x00EA
    const val CC_BRIGHT_UP: Int = 0x006F
    const val CC_BRIGHT_DOWN: Int = 0x0070
    const val CC_AC_SEARCH: Int = 0x0221
    const val CC_AC_HOME: Int = 0x0223
    const val CC_AC_BACK: Int = 0x0224
    const val CC_AC_FORWARD: Int = 0x0225
    const val CC_AC_REFRESH: Int = 0x0227

    val KEYBOARD_MOUSE_DESCRIPTOR: ByteArray = byteArrayOf(
        // ---------------- Keyboard (Report ID 1) ----------------
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x06,       // Usage (Keyboard)
        0xA1.toByte(), 0x01, // Collection (Application)
        0x85.toByte(), 0x01, // Report ID (1)
        0x05, 0x07,       // Usage Page (Key Codes)
        0x19, 0xE0.toByte(), // Usage Minimum (224 - Left Control)
        0x29, 0xE7.toByte(), // Usage Maximum (231 - Right GUI)
        0x15, 0x00,       // Logical Minimum (0)
        0x25, 0x01,       // Logical Maximum (1)
        0x75, 0x01,       // Report Size (1)
        0x95.toByte(), 0x08, // Report Count (8)
        0x81.toByte(), 0x02, // Input (Data, Variable, Absolute) - Modifier byte
        0x95.toByte(), 0x01, // Report Count (1)
        0x75, 0x08,       // Report Size (8)
        0x81.toByte(), 0x01, // Input (Constant) - Reserved byte
        0x95.toByte(), 0x06, // Report Count (6)
        0x75, 0x08,       // Report Size (8)
        0x15, 0x00,       // Logical Minimum (0)
        0x25, 0x6F,       // Logical Maximum (111 - includes F13..F15)
        0x05, 0x07,       // Usage Page (Key Codes)
        0x19, 0x00,       // Usage Minimum (0)
        0x29, 0x6F,       // Usage Maximum (111)
        0x81.toByte(), 0x00, // Input (Data, Array)
        0x05, 0x08,       // Usage Page (LEDs)
        0x19, 0x01,       // Usage Minimum (Num Lock)
        0x29, 0x05,       // Usage Maximum (Kana)
        0x95.toByte(), 0x05, // Report Count (5)
        0x75, 0x01,       // Report Size (1)
        0x91.toByte(), 0x02, // Output (Data, Variable, Absolute) - LEDs
        0x95.toByte(), 0x01, // Report Count (1)
        0x75, 0x03,       // Report Size (3)
        0x91.toByte(), 0x01, // Output (Constant) - LED Padding
        0xC0.toByte(),    // End Collection

        // ---------------- Mouse (Report ID 2) ----------------
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x02,       // Usage (Mouse)
        0xA1.toByte(), 0x01, // Collection (Application)
        0x85.toByte(), 0x02, // Report ID (2)
        0x09, 0x01,       // Usage (Pointer)
        0xA1.toByte(), 0x00, // Collection (Physical)
        0x05, 0x09,       // Usage Page (Button)
        0x19, 0x01,       // Usage Minimum (1)
        0x29, 0x03,       // Usage Maximum (3)
        0x15, 0x00,       // Logical Minimum (0)
        0x25, 0x01,       // Logical Maximum (1)
        0x95.toByte(), 0x03, // Report Count (3)
        0x75, 0x01,       // Report Size (1)
        0x81.toByte(), 0x02, // Input (Data, Variable, Absolute)
        0x95.toByte(), 0x01, // Report Count (1)
        0x75, 0x05,       // Report Size (5)
        0x81.toByte(), 0x01, // Input (Constant) - Padding
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x30,       // Usage (X)
        0x09, 0x31,       // Usage (Y)
        0x09, 0x38,       // Usage (Wheel)
        0x15, 0x81.toByte(), // Logical Minimum (-127)
        0x25, 0x7F,       // Logical Maximum (127)
        0x75, 0x08,       // Report Size (8)
        0x95.toByte(), 0x03, // Report Count (3)
        0x81.toByte(), 0x06, // Input (Data, Variable, Relative)
        0xC0.toByte(),    // End Collection
        0xC0.toByte(),    // End Collection

        // ---------------- Consumer Control (Report ID 3) ----------------
        0x05, 0x0C,          // Usage Page (Consumer Devices)
        0x09, 0x01,          // Usage (Consumer Control)
        0xA1.toByte(), 0x01, // Collection (Application)
        0x85.toByte(), 0x03, //   Report ID (3)
        0x15, 0x00,          //   Logical Minimum (0)
        0x26, 0xFF.toByte(), 0x03, // Logical Maximum (0x03FF)
        0x19, 0x00,          //   Usage Minimum (0x0000)
        0x2A, 0xFF.toByte(), 0x03, // Usage Maximum (0x03FF)
        0x75, 0x10,          //   Report Size (16)
        0x95.toByte(), 0x01, //   Report Count (1)
        0x81.toByte(), 0x00, //   Input (Data, Array, Absolute)
        0xC0.toByte()        // End Collection
    )

    data class KeyMapping(val code: Byte, val shift: Boolean = false)

    fun mapChar(ch: Char): KeyMapping? {
        return when (ch) {
            in 'a'..'z' -> KeyMapping((0x04 + (ch - 'a')).toByte(), false)
            in 'A'..'Z' -> KeyMapping((0x04 + (ch - 'A')).toByte(), true)
            '1' -> KeyMapping(0x1E, false)
            '!' -> KeyMapping(0x1E, true)
            '2' -> KeyMapping(0x1F, false)
            '@' -> KeyMapping(0x1F, true)
            '3' -> KeyMapping(0x20, false)
            '#' -> KeyMapping(0x20, true)
            '4' -> KeyMapping(0x21, false)
            '$' -> KeyMapping(0x21, true)
            '5' -> KeyMapping(0x22, false)
            '%' -> KeyMapping(0x22, true)
            '6' -> KeyMapping(0x23, false)
            '^' -> KeyMapping(0x23, true)
            '7' -> KeyMapping(0x24, false)
            '&' -> KeyMapping(0x24, true)
            '8' -> KeyMapping(0x25, false)
            '*' -> KeyMapping(0x25, true)
            '9' -> KeyMapping(0x26, false)
            '(' -> KeyMapping(0x26, true)
            '0' -> KeyMapping(0x27, false)
            ')' -> KeyMapping(0x27, true)
            ' ' -> KeyMapping(KEY_SPACE, false)
            '\n' -> KeyMapping(KEY_ENTER, false)
            '\t' -> KeyMapping(KEY_TAB, false)
            '-' -> KeyMapping(0x2D, false)
            '_' -> KeyMapping(0x2D, true)
            '=' -> KeyMapping(0x2E, false)
            '+' -> KeyMapping(0x2E, true)
            '[' -> KeyMapping(0x2F, false)
            '{' -> KeyMapping(0x2F, true)
            ']' -> KeyMapping(0x30, false)
            '}' -> KeyMapping(0x30, true)
            '\\' -> KeyMapping(0x31, false)
            '|' -> KeyMapping(0x31, true)
            ';' -> KeyMapping(0x33, false)
            ':' -> KeyMapping(0x33, true)
            '\'' -> KeyMapping(0x34, false)
            '"' -> KeyMapping(0x34, true)
            '`' -> KeyMapping(0x35, false)
            '~' -> KeyMapping(0x35, true)
            ',' -> KeyMapping(0x36, false)
            '<' -> KeyMapping(0x36, true)
            '.' -> KeyMapping(0x37, false)
            '>' -> KeyMapping(0x37, true)
            '/' -> KeyMapping(0x38, false)
            '?' -> KeyMapping(0x38, true)
            else -> null
        }
    }
}
