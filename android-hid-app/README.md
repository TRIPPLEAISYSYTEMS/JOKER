# Joker BT — Native Android Bluetooth HID APK

This folder contains the real native Android companion app using **`android.bluetooth.BluetoothHidDevice`** (Android 9 / API 28+). It pairs directly with any Windows, macOS, or Linux laptop as a standard **Bluetooth mouse & keyboard** with zero root and zero software required on your laptop.

## Get the APK without installing Android Studio
1. Push this repository to GitHub.
2. Open the **Actions** tab → select **Build Joker Bluetooth HID APK** → click **Run workflow**.
3. Download the **`Joker-BT-HID-APK`** artifact zip, extract `app-debug.apk`, and install it on your Android phone (Android 9+).

## Build locally (optional)
Open `android-hid-app/` in Android Studio (JDK 17, Android SDK 35) and run **Build → Build APK(s)**.

## Features (100% On-Phone Processing)
- **Paired Bluetooth Device Picker**: Lists every Bluetooth device paired on your phone (laptops/PCs sorted to the top), remembers your selection, and lets you connect, switch, refresh, or disconnect in one tap.
- **On-Phone File Replay to Excel**: Upload `.xlsx`, `.csv`, `.ps1`, `.bat`, or `.txt` files directly on your phone (parsed locally with zero laptop bridge or server), pick the worksheet, set Grid vs Column layout and countdown, click cell `A1` in Excel on your laptop, and watch every cell type out one character at a time over Bluetooth.
- **Trackpad, Modifiers & Unattended Workflows**: Touch trackpad, Left/Double/Right/Drag-Lock, Scroll, WPM slider, optional typo + Backspace fixes, and continuous Excel/PowerShell/Mixed workflows.

## Pair & run
1. Open **Joker BT** on your phone and grant Bluetooth permissions.
2. If your laptop isn't paired yet, tap **Pair New** and pair **Joker Mouse & Keyboard** from your laptop's Bluetooth settings.
3. Tap **Refresh**, tap your laptop in the **Paired Bluetooth devices** list, and tap **Connect Selected**.
4. Upload an `.xlsx`, `.csv`, or `.ps1` file (or use the trackpad / unattended workflows) and run everything straight from your phone.
