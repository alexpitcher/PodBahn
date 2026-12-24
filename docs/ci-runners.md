# CI

Public GitHub-hosted Ubuntu 24.04 runners are used for all builds. The SDK is provisioned explicitly (the runner-start smoke test succeeded after the repo became public, but its image did not include sdkmanager). No private runners or credentials are needed. The build uses JDK 17, Gradle 8.10.2, SDK 35; runs unit tests, lint, debug assembly, APK signature and hash checks. Emulator matrix API 26 and 34 verifies the offline demo in landscape and portrait and uploads screenshots, XML and logs. Physical USB and audio cannot be exercised by those emulators.

Use Actions → Android CI → latest run → artifacts for the APK and evidence. For local builds use scripts/verify.sh. Emulator smoke can also be run locally with an emulator attached and the APK copied to apk/app-debug.apk.
