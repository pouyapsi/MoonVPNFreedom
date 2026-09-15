# libXray Android dependency

MoonGate uses the official `libXray v26.7.28` Android release. The downloaded
asset was verified against the SHA-256 published by GitHub/XTLS, then repacked
without changing `classes.jar` or `libgojni.so`; only non-ARM64 ABI folders
were omitted to keep the phone APK smaller.

- Upstream: https://github.com/XTLS/libXray/releases/tag/v26.7.28
- Asset SHA-256: `28b7dc9d6cc8455fcca5cbd56e387003a7bfb558128651a64899dc3a8ccff666`
- Local ARM64 AAR SHA-256: `44dc113eeb4b17f9f459fb5b5b8843e47ece55390ca6c88e4d3ac4d0f8e476b3`
- Packaged file: `app/libs/libXray-v26.7.28-arm64.aar`

License copies are packaged under `app/src/main/assets/licenses/`.
