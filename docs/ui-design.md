# PodBahn interaction design

## Principles

The Eonon is ordinary Android, not Android Automotive OS. We use Google's public automotive guidance as a design reference, not as a certification. Test parked; driving-state detection and distraction restrictions are not implemented.

- [Design principles](https://developer.android.com/design/ui/cars/guides/foundations/design-principles): keep common tasks short, readable and resumable.
- [Automotive sizing](https://developers.google.com/cars/design/automotive-os/design-system/sizing): aim for 76 dp touch targets in this 1024×600-oriented UI.
- [Media apps](https://developer.android.com/design/ui/cars/guides/app-types/media-apps): prioritize playback controls and understandable media navigation.

## User flows

- Now playing: current title, artist, album, elapsed/total time, large previous/play/pause/next controls. Progress is status-only (no seek command wired). The artwork is an original placeholder, not artwork fetched from an iPod.
- Library: one tap from Now playing; tracks, albums and artists; album/artist groups open indexed tracks. A track tap selects that index through the simulated protocol and returns to Now playing. Browse category/group and scroll position survive navigation. Mini player gives play/pause and return to Now playing.
- Back while browsing: group → category → Now playing. USB diagnostics intentionally remains a separate activity.
- No search, shuffle, repeat, volume, seek, artwork download or other control until its behavior is implemented. Demo label remains visible.

The accent follows the existing owner's blue theme, with a tinted selected background rather than orange. Original artwork/icon assets remain untouched. No external soundtrack or album cover is shipped.

The emulator library uses bounded indexed requests against the simulated iAP device and groups its returned metadata, not a hard-coded second library. Real iPod category enumeration, audio and playback semantics remain unverified. Hardware implementation must paginate large libraries and keep transfers off the UI thread; do not use the bounded demo method for physical devices.

## Verification

API 26 and 34 in landscape 1024×600 and portrait 600×1024. Instrumentation exercises playback, album/artist grouping, track selection, preserved browsing context and the mini player. Screenshots retained for each screen. Actual driver usability and display density remain hardware-validation items.
