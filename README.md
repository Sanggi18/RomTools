# RomTools

ROM image unpacker, repacker, patcher, and framework dex/smali editor for Android.
A native Android port of the [Danda420/RomTools](https://github.com/Danda420/RomTools)
desktop workflow: unpack, repack, convert, and patch ROM images directly on the phone,
with root and non-root modes.

- Package: `com.dandatools`
- Version: 1.0.0 (versionCode 1)
- Min SDK: 30 (Android 11), target SDK 36, arm64-v8a only
- UI: Kotlin + Jetpack Compose (Material 3, dynamic color), English and Indonesian

## Features

### Projects
- Project-based workflow: each project keeps its input, work, and output folders
- Home page with folder monitor and free-space info
- Long tasks run in a foreground service with progress, log, and stop support

### Unpack
- Auto unpack (detects the image type)
- `payload.bin`, `.br`, `.dat`, `.img`, `.zstd`, `super.img`, boot/vendor boot images

### Repack
- Repack single partition image, repack `super.img`, repack zstd
- Resize partition image (add space / shrink)
- Boot image repack, disable boot AVB

### Format conversion
- Sparse <-> raw image conversion
- `dat`/`br` conversion
- Merge split images into `super.img`, split `super.img` into parts

### Patch
- Patch vbmeta (disable verity / verification)
- ROM patches: decrypt, read-write, remove oat, priv-app permissions, OTA update, Xiaomi tweaks

### Framework tools
- Pick a framework jar, explore its dex classes as a package tree
- Search by smali text, class, field, method, string, or integer (regex supported)
- Edit classes in a smali editor (sora-editor) with session save/restore and history
- Core Patch and Disable Secure Flag patches
- Build the modified jar back

### Root mode (optional)
- Root client for mounting images and device partition dump
- Everything else works without root

## Native tools

Bundled arm64 binaries in `app/src/main/jniLibs/arm64-v8a/`:
`libmagiskboot.so`, `libmkfs_erofs.so`, `libmkfs_f2fs.so`, `libsload_f2fs.so`,
`libmke2fs.so`, `libe2fsdroid.so`, `libe2fsck.so`, `libresize2fs.so`,
`liblpmake.so`, `libbrotli.so`, `libromfs.so`.

## Project structure

```
app/src/main/java/com/dandatools/
  core/       settings, locale, task runner
  data/       project repository
  engine/     unpack/repack/convert/patch engines (payload, super, sparse,
              dat/br, boot, zstd, image, zip ROM, root mount, ...)
  framework/  dex project, smali parsing, framework patcher, jar writer
  root/       root client and entry point
  service/    foreground task service
  ui/         Compose UI: home, tools, framework, settings, theme
```

## Build

Requirements: JDK 17+, Android SDK platform 36, Gradle wrapper included (9.3.1).
Android Gradle Plugin 9.1.1, Kotlin 2.4.21, Compose BOM 2026.06.01.

```bash
./gradlew assembleDebug
```

Debug builds use `debug.keystore` in the repo root when present, otherwise the
default Android debug key.

Release builds are minified and resource-shrunk. Signing is read from the
environment, falling back to `my-upload-key.jks` in the repo root:

```bash
export KEYSTORE_PATH=/path/to/my-upload-key.jks
export STORE_PASSWORD=...
export KEY_PASSWORD=...
./gradlew assembleRelease
```

Without a keystore the release APK is built unsigned.

## Credits

- Developer: [Sanggi18](https://github.com/Sanggi18)
- Logic: [Danda420/RomTools](https://github.com/Danda420/RomTools)
- References: [ryanistr/RomTools-GUI](https://github.com/ryanistr/RomTools-GUI),
  DNA Android, [MIO-KITCHEN](https://github.com/ColdWindScholar/MIO-KITCHEN-SOURCE),
  UKA by kory-vadim
- Framework patch guides: [Kaorios Toolbox](https://github.com/K30pro123/Kaorios-Toolbox)
- Tools and libraries: Magisk/magiskboot, erofs-utils, e2fsprogs, f2fs-tools,
  AOSP lpmake/e2fsdroid/libsparse, Brotli, Zstandard, zstd-jni, LZ4, XZ Utils,
  libdeflate, bzip2, smali/baksmali/dexlib2, sora-editor, Material Icons,
  Android_boot_image_editor, payload-dumper-rs, Payload_Repack_Tool,
  sdat2img, img2sdat, imgextractor, PySIMG

Full credit list with links is in the app under Settings -> Credits.

## License

GPL-3.0, see [LICENSE](LICENSE).
