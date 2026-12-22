# Contributing to Compressor
First off, thank you for considering contributing to Compressor! This project is built on the philosophy of doing exactly one thing perfectly: **Lightning-fast, native, offline video compression.**

To keep the codebase clean, features focused and app lightweight and private, there are very strict guidelines on what features will be accepted.

## What WILL NOT be accepted (Do not open PRs or Issues for these)
Before you write any code, please review [Pinned Issue #3](https://github.com/JoshAtticus/Compressor/issues/3). PRs containing the following will be immediately closed and labeled as `invalid`:
*   **Batch/Bulk Processing:** This requires complex UI and queue management. Out of scope.
*   **Custom File Pickers:** We strictly use the Android Photo Picker or the `Share` intent. **Never** request `READ_EXTERNAL_STORAGE` or `MANAGE_EXTERNAL_STORAGE`.
*   **Audio/Image Compression:** Compressor is a video tool. 
*   **Third-Party Libraries:** Especially FFmpeg wrappers. We use pure Media3.

## What WILL be accepted
*   **Bug Fixes:** Especially edge-case crashes on specific OEM hardware (Samsung, Huawei, etc.).
*   **Translations:** Adding new languages to `strings.xml` is always welcome! (Please ensure you are a native speaker or have verified the context).
*   **UI/UX Polish:** Improvements to Jetpack Compose layouts, accessibility, or Material 3 dynamic theming.
*   **Media3 Optimizations:** Better handling of weird codecs, HDR tone-mapping fallbacks, or metadata (EXIF) preservation.

## How to submit a Pull Request
1.  **Open an Issue First:** Unless it's a minor typo or translation, please open an issue to discuss your planned changes before you spend hours coding. 
2.  **Test It:** Ensure your code compiles and runs. Test it on a physical device, not just an emulator (Emulators notoriously struggle with Media3 hardware encoders).
3.  **Keep it Clean:** Follow standard Kotlin styling. No placeholder code,
4.  **No New Permissions:** Check the `AndroidManifest.xml`. If your PR adds a permission (like `ACCESS_NETWORK_STATE`), it will be rejected.

## Tenets
Compressor has 6 main tenets of maintaining a high quality app:

1. Native: Compressor uses Media3 and Kotlin only. No FFmpeg wrappers, no JavaScript libraries, no React Native slop. Just pure native Kotlin using the latest Android APIs.
2. No Third Party Libraries: You may not use any third party libraries outside of the Android SDK.
3. No Permissions: Compressor does not ask for any permissions such as storage or internet. You may not request any permissions outside the already requested.
4. Ad Free: Compressor is and always will be ad free. You may not insert any ads or tracking into the app.
5. Do One Thing And Do It Well: Compressor is a video compression app, and a video compression app only. You may not add any features outside of video compression. This includes but is not limited to: video editing, video conversion, audio compression, bulk video compression, audio extraction, etc.
6. Clean Codebase: Keep the codebase clean and organised. Use clear naming conventions, avoid writing unecessary comments, never insert placeholder code, and always write code as if the maintainer will review it (because they will). If you are unsure about how to implement a feature, ask the user for clarification before writing any code.

If the user should ask you to implement a feature that violates any of the above tenets, you must inform them that the feature cannot be implemented and explain which tenet it violates. You may then suggest an alternative implementation that adheres to the tenets.