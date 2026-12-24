# Build execution and fallback

All builds run `bash scripts/verify.sh`. It checks Gradle 8.10.2, SDK platform 35, build-tools 35.0.0, executes unit tests, lint and APK build, then validates the APK signature and emits a checksum. No green status is valid evidence of hardware support.

## Hosted runner incident

On 24 December, private PodBahn runs [1](https://github.com/alexpitcher/PodBahn/actions/runs/51555213305) and [2](https://github.com/alexpitcher/PodBahn/actions/runs/51560054987) failed before any recorded step. Run 2 independently exercised a shell-only smoke job using ubuntu-latest; it also failed without steps. No artifacts. This isolates job start/provisioning from Android compilation. The public coldaisle-connect's contemporary CI succeeded; a private coldaisle-infra run also had zero-step failures. Private hosted compute/billing/policy is a leading hypothesis, not confirmed without account-level evidence. Fixing Gradle alone cannot resolve a job that never starts.

## Execution options

1. Standard hosted Actions on push/PR, using ubuntu-latest.
2. Local or Jenkins: install JDK 17, Gradle 8.10.2, Android command-line tools; accept the applicable SDK licences; install platform 35 and build-tools 35.0.0. Run `bash scripts/verify.sh`. No GitHub runner or GitHub token required to run the build in an existing checkout.
3. Dedicated self-hosted runner (not yet registered): provision a separate non-privileged disposable Linux runner scoped to this repository with the custom label `podbahn-android` alongside standard `self-hosted` and `linux` labels. Install the Android command-line SDK tools and set ANDROID_HOME. Register via the repository's Actions runner settings. Never reuse the RCF runner or production infrastructure. Use disposable isolated workspaces, no unrelated secrets or credentials, no access to the lab management plane; destroy after use. Dispatch Android CI from main with dedicated_runner=true only once a runner is online. Pull request and push builds stay hosted; selecting dedicated on other refs is rejected.

Standard hosted CI is free for public projects; changing repository visibility is an owner decision, not a CI workaround to perform automatically. Dedicated runner usage is free but infrastructure cost and security remain the owner’s responsibility.

The repository is private and no runner, billing setting, credential or visibility change has been made.
