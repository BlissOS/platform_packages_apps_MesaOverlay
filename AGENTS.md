# AI Agent Guidelines for MesaOverlay

Welcome! If you are an AI agent contributing to the `MesaOverlay` project, please adhere to the following guidelines for development and repository management.

## Project Context
- **MesaOverlay** is an Android system application (and accompanying daemon/libraries) built for BlissOS. 
- It configures the Mesa Vulkan layer (`libVkLayer_MESA_overlay.so`) dynamically using Android System Properties.
- The UI is designed to feel natively integrated into Android's Developer Options. Avoid using external UI libraries (like Material Components) or custom launcher intents. Stick to `Theme.Settings` and standard `PreferenceFragmentCompat`.
- Be acutely aware of Android's **91-character system property limit** when dealing with configuration strings.
- Be aware that Vulkan layers execute within the target application's process. The overlay inherits the target app's permissions and SELinux context.

## Git Committing Rules
When creating or modifying commits for this repository, **you MUST strictly follow the Linux Kernel commit style**.

1. **Commit Message Format**:
   - The first line must be a short summary prefixed with the subsystem/component (e.g., `MesaOverlay: Fix layout inflation crash`).
   - Leave a blank line after the summary.
   - Write a detailed explanation of the problem, why the change is necessary, and how it was implemented.
   - Wrap the body text at **72 characters**.
   - Leave a blank line after the body.
   - If an AI agent assisted with the commit, add an `Assisted-by: <Agent Name>` trailer.
   - End with a `Signed-off-by: Your Name <email>` line at the very bottom.

2. **Commit History**:
   - Keep the git history clean. 
   - Avoid creating multiple small "fix typo" or "revert UI" commits. Squash intermediate steps and logical changes into single, cohesive commits before finalizing.

Example:
```text
MesaOverlay: Implement dynamic property truncation

The Android property service enforces a strict 91-character limit on
system properties. If the Mesa overlay configuration string exceeds
this limit, the system property write fails and the overlay breaks.

This patch introduces a length-check before writing the property. If
the configuration exceeds 91 characters, it safely truncates the
string and posts a Toast warning to the user.

Signed-off-by: hmtheboy154 <buingoc67@gmail.com>
```
