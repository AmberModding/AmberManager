# AmberManager

[![build](https://github.com/AmberModding/AmberManager/actions/workflows/build.yml/badge.svg)](https://github.com/AmberModding/AmberManager/actions/workflows/build.yml)

Android app that manages mods for ARK: Survival Evolved Mobile 2.0.29.

![Screenshot](docs/screenshot.png)

- **Mods:** turn on and off, update, remove, install from a zip
- **Catalog:** download mods with their dependencies from an [AmberServer](https://github.com/AmberModding/AmberServer)
- **Loader:** install, update and remove the mod loader

The loader is a module on Magisk, KernelSU and APatch with Zygisk. On other rooted devices and emulators the app patches the game's library.

Requires Android 7.0+ and root.

## Building

Requires JDK 17 and the Android SDK.

```sh
./gradlew assembleDebug
```

Release builds are signed with the key from `KEYSTORE`, `KEYSTORE_PASSWORD` and `KEY_ALIAS`.

## License

[GPL-3.0](LICENSE). Not affiliated with Studio Wildcard.
