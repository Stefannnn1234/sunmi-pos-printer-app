# Sunmi POS Printer App

A small Android app for Sunmi POS terminals (tested on a **Sunmi V2**, Android 7.1.1 / API 25) that uses the device's **built-in 58mm thermal printer** to:

- Take a photo or pick one from the gallery and print it, properly scaled to the printer's max width with no cropping.
- Print a label with a title, an optional subtitle/price line, and an optional **CODE128 barcode** — either typed in manually or auto-generated from the title text.
- Control print **darkness** and **text size** from the UI.

It talks to the printer through Sunmi's own AIDL service (`woyou.aidlservice.jiuiv5`), the same interface Sunmi's official demo apps use — not through the OS print framework, which doesn't exist on this ROM.

## Requirements

- A Sunmi device with the `woyou.aidlservice.jiuiv5` printer service installed (this is Sunmi's stock firmware service, present on V1/V2/T-series terminals with a built-in printer). It will not work on a non-Sunmi device.
- Android 5.0+ (API 21+). Camera is optional — the gallery picker works without one.

## Known limitation: HEIC/HEIF photos

Android didn't add native HEIF decoding until API 28. This device runs API 25, so `.heic`/`.heif` photos can't be opened by the picker as-is. Convert them to JPEG before transferring them to the device (e.g. `sips -s format jpeg photo.HEIC --out photo.jpg` on a Mac) — the app handles JPEG/PNG normally.

## Installing

Grab the latest built APK from [`build-output/app-debug.apk`](build-output/app-debug.apk) (rebuilt automatically by GitHub Actions on every push — see below), then:

```
adb install -g build-output/app-debug.apk
```

If you're updating from a version built before this repo existed (different signing key), uninstall first:

```
adb uninstall com.stefan.posprinter
adb install -g build-output/app-debug.apk
```

## Building

No local Android SDK needed. Pushing to `main` runs [`.github/workflows/build.yml`](.github/workflows/build.yml), which builds the debug APK on GitHub's runner and commits it back to `build-output/app-debug.apk`. All builds are signed with the fixed debug key in `keystore/debug.keystore`, so updates always install cleanly over the previous version.

## Project layout

- `app/src/main/java/com/stefan/posprinter/PrinterHelper.java` — wraps the Sunmi AIDL printer service: photo scaling/printing, darkness (raw ESC/POS), text + barcode label printing.
- `app/src/main/java/com/stefan/posprinter/MainActivity.java` — UI: camera/gallery pickers, label form, darkness/text-size sliders, auto-barcode checkbox.
- `app/src/main/aidl/woyou/aidlservice/jiuiv5/` — Sunmi's official `IWoyouService`/`ICallback` AIDL interface, copied from [Sunmi's public demo repo](https://github.com/shangmisunmi/SunmiPrinterDemo-Eclipse-).
