# Release checklist

Private until owner explicitly approves visibility. Before public release: audit all source licences, upstream redistribution permission, asset provenance, dependency versions, CI permissions and logs; choose a project license; verify no private vehicle details, credentials, raw hardware traces, personal media, proprietary firmware or device certificates. Publish only after clearly labeling verified device and feature coverage. Never publish debug builds as production releases.

CI builds a debug APK for sideloading. No signing secrets required, no automated publishing, no self-hosted runner, no hardware compatibility claim from a green build. The installed app's debug signature may differ between CI runners; uninstall before replacing only if Android rejects the signature (this prototype stores no valuable data).
