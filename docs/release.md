# Release checklist

Repository visibility is public with owner approval. Third-party code is attributed; choose an explicit project-level license before encouraging redistribution of PodBahn's original code. Original source has not yet been relicensed. Do not publish personal device traces, credentials, audio, firmware, private certificates or proprietary assets. No pyPodControl implementation is included.

CI produces debug APKs for sideloading, not production releases. A green build/emulator run does not prove real USB or audio compatibility. No signing secrets or private runners are needed. Android may reject updates signed by a different debug key; uninstall the older debug app if needed.

Before a production release: confirm app license, review dependencies, verify physical device compatibility, signing and release hygiene.
