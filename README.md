# MesaOverlay

A system app that act as a controller for the Mesa Overlay layer. Made for [BlissOS](https://blissos.org/) first and foremost.

## Inside the repo

- `app/`: The Android system application source code. It provides a native Settings interface to configure the overlay.
- `daemon/`: Source code for `mesa_overlay_daemon`, a lightweight background service handling CPU percentage reading.
- `libs/`: Prebuilt Mesa Overlay libraries (`libVkLayer_MESA_overlay.so`) for x86 and x86_64.

## Features

- **Global Toggle**: Enable or disable Mesa Overlay.
- **Dynamic App Targeting**: Automatically apply the Vulkan layer only to specific apps. This uses `IProcessObserver` to monitor foreground apps and injects the overlay dynamically.
- **HUD Customization**: Toggle individual performance metrics (FPS, CPU, GPU timing, Draw calls, etc.) and configure the HUD's position, width, and scale.
- **Native Integration**: Seamlessly integrates into Android's Developer Options using `Theme.Settings` for a native look and feel.

## Current Limitations

- **91 Character Property Limit**: Android enforces a strict 91-character limit on system properties (`setprop`). Since the overlay configuration is passed via `debug.bliss.vulkan.layer.mesa.overlay.config`, selecting too many options will exceed this limit. The app currently truncates the string and warns the user to prevent system crashes.
- **No Benchmark / Output File Support**: The layer runs directly inside the target application's process. Attempting to write benchmark statistics to a file fails and crashes the target app (`FORTIFY` file error) if the app lacks storage write permissions. This feature is shelved until a permission proxy mechanism is implemented.

## Integration

- Sync this repo to `packages/apps/MesaOverlay`.
- Add the app and daemon to your `PRODUCT_PACKAGES`:
```make
# MesaOverlay
PRODUCT_PACKAGES += \
    mesa_overlay_daemon \
    MesaOverlay
```
- You will need to apply these patches/commits:
  - frameworks/native patch: [vulkan: Dynamic layer injection for custom layers](https://github.com/BlissRoms-x86/frameworks_native/commit/b4adf5e367a29d11cdffb2518f2d56ea1f2d6a02)
  - SEPolicy additions: 
    - [sepolicy: Dynamic layer injection for custom Vulkan layers](https://github.com/BlissRoms-x86/device_bliss_sepolicy/commit/73f2d6a9edb0ff84f30d6c0500e7acedb5fbfc8c)
    - [sepolicy: Allow MesaOverlay app and daemon](https://github.com/BlissRoms-x86/device_bliss_sepolicy/commit/6626d24a287730c0bc64920ea37bd996f06ecc48)
    - [sepolicy: Allow system_app to control mesa_overlay_daemon](https://github.com/BlissRoms-x86/device_bliss_sepolicy/commit/9215553f6c9449b5efc2ff858acff2157f5613d5)

## License

This is an open-source project by BlissLabs (https://blisslabs.org), released and protected under the [Apache License 2.0](http://www.apache.org/licenses/LICENSE-2.0.html).

The prebuilt `libVkLayer_MESA_overlay.so` and the overlay implementation are originally created by the [Mesa3D team](https://mesa3d.org/), with original copyright belonging to Intel Corporation and other Mesa contributors.
