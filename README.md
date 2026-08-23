# MesaOverlay

A system app that act as a controller for the Mesa Vulkan Overlay layer. Made for [BlissOS](https://blissos.org/) first and foremost.

## What's in the repo

- `app/`: The Android system application source code. It provides a native Settings interface to configure the overlay.
- `daemon/`: Source code for `mesa_overlay_daemon`, a lightweight background service handling CPU percentage reading.
- `libs/`: Prebuilt Mesa Vulkan overlay libraries (`libVkLayer_MESA_overlay.so`) for x86 and x86_64.

## Features

- **Global Toggle**: Enable or disable the Mesa Vulkan overlay.
- **Dynamic App Targeting**: Automatically apply the Vulkan layer only to specific apps. This uses `IProcessObserver` to monitor foreground apps and injects the overlay dynamically.
- **HUD Customization**: Toggle individual performance metrics (FPS, CPU, GPU timing, Draw calls, etc.) and configure the HUD's position, width, and scale.
- **Native Integration**: Seamlessly integrates into Android's Developer Options using `Theme.Settings` for a native look and feel.

## Current Limitations

- **91 Character Property Limit**: Android enforces a strict 91-character limit on system properties (`setprop`). Since the overlay configuration is passed via `debug.bliss.vulkan.layer.mesa.overlay.config`, selecting too many options will exceed this limit. The app currently truncates the string and warns the user to prevent system crashes.
- **No Benchmark / Output File Support**: The Vulkan overlay runs directly inside the target application's process. Attempting to write benchmark statistics to a file fails and crashes the target app (`FORTIFY` file error) if the app lacks storage write permissions. This feature is shelved until a permission proxy mechanism is implemented.

## Integration

- Sync this repo to `packages/apps/MesaOverlay`.
- Add the app and daemon to your `PRODUCT_PACKAGES`:
```make
# MesaOverlay
PRODUCT_PACKAGES += \
    mesa_overlay_daemon \
    MesaOverlay
```
- You will need to apply these patches/commits for SELinux and property parsing to work correctly:
  - Frameworks Native patch: [TODO: Add frameworks/native commit URL here]
  - SEPolicy additions: Requires defining `ctl_mesa_overlay_daemon_prop` for `ctl.start`/`ctl.stop`, and mapping `init.svc.mesa_overlay_daemon` to `init_service_status_prop` (as seen in `device/bliss/sepolicy`).

## License

This is an open-source project by BlissLabs (https://blisslabs.org), released and protected under the [Apache License 2.0](http://www.apache.org/licenses/LICENSE-2.0.html).

The prebuilt `libVkLayer_MESA_overlay.so` and the overlay implementation are originally created by the [Mesa3D team](https://mesa3d.org/), with original copyright belonging to Intel Corporation and other Mesa contributors.
