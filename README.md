# AmberInstaller

[![build](https://github.com/AmberModding/AmberInstaller/actions/workflows/build.yml/badge.svg)](https://github.com/AmberModding/AmberInstaller/actions/workflows/build.yml)

Android app that installs the mod loader for ARK: Survival Evolved Mobile 2.0.29.

![Screenshot](docs/screenshot.png)

- Installs, updates and removes the loader, online or from a file
- Uses a module on Magisk, KernelSU and APatch with Zygisk
- Patches the game's library on other rooted devices and emulators

Requires Android 7.0+ and root.

## Building

Requires JDK 17 and the Android SDK.

```sh
./gradlew assembleDebug
```

Release builds are signed with the key from `KEYSTORE`, `KEYSTORE_PASSWORD` and `KEY_ALIAS`.

## License

[GPL-3.0](LICENSE). Not affiliated with Studio Wildcard.
