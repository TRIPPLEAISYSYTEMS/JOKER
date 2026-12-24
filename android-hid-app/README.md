# KeyGlide BT — Native Android Bluetooth HID APK

This folder contains the real native Android companion app using **`android.bluetooth.BluetoothHidDevice`** (Android 9 / API 28+). It pairs directly with any Windows, macOS, or Linux laptop as a standard **Bluetooth mouse & keyboard** with zero root and zero software required on your laptop.

## Get the APK without installing Android Studio
1. Push this repository to GitHub.
2. Open the **Actions** tab → select **Build KeyGlide Bluetooth HID APK** → click **Run workflow**.
3. Download the **`KeyGlide-BT-HID-APK`** artifact zip, extract `app-debug.apk`, and install it on your Android phone (Android 9+).

## Build locally (optional)
Open `android-hid-app/` in Android Studio (JDK 17, Android SDK 35) and run **Build → Build APK(s)**.

## Pair & run
1. Open **KeyGlide BT** on your phone and grant Bluetooth permissions.
2. Tap **Pair Laptop (Discoverable)** and pair **KeyGlide Mouse & Keyboard** from your laptop's Bluetooth settings.
3. Open **Excel** or **PowerShell** on your laptop, then tap **Run Excel Live Edit & Row Builder**, **Run PowerShell / CMD Char-by-Char**, or use the trackpad and **Type One-by-One** box directly.
