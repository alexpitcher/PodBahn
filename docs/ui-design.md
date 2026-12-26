# PodBahn interaction design

## Principles

The Eonon is ordinary Android, not Android Automotive OS. We use Google's public automotive guidance as a design reference, not as a certification. Test parked; driving-state detection and distraction restrictions are not implemented.

- [Design principles](https://developer.android.com/design/ui/cars/guides/foundations/design-principles): keep common tasks short, readable and resumable.
- [Automotive sizing](https://developers.google.com/cars/design/automotive-os/design-system/sizing): aim for 76 dp touch targets in this 1024×600-oriented UI.
- [Media apps](https://developer.android.com/design/ui/cars/guides/app-types/media-apps): prioritize playback controls and understandable media navigation.

## User flows

- Not playing yet: one screen with what is happening and the one useful action (retry, storage settings, demo).
- Now playing: artwork from the iPod or a plain placeholder, title, artist, album, elapsed and remaining time, previous/play/pause/next. The groove has a knob only when the source can seek; otherwise it is a read-only fill.
- Library: tracks, albums and artists, loaded in pages. Each tab keeps its place. Albums with the same title are listed separately. A track tap plays it and returns to Now playing. The mini player stays.
- Cover Flow: one tap from the header. Browsing never changes what is playing; tap the centre sleeve for its tracks.
- Back: group → category → Now playing. Debug is a separate screen.
- No search, shuffle, repeat or in-app volume (the system volume applies). Demo and control-only states stay labelled.

Every screen uses the aluminium finish from `Aluminium.kt`: graphite title bars, a machined transport panel, light index rows and a blue selection, set in Arimo. These finishes are the reference for any change: match them, don't reinterpret them. The player keeps previous, play/pause and next in one machined panel along the bottom, and the library has the same three under its list. On wide screens the library categories run down the left side. Original artwork and icon assets are untouched; no soundtrack or album cover is shipped.

## Verification

API 26 and 34 in landscape 1024×600 and portrait 600×1024, through the shipping launcher, against the demo and a scripted device. Screenshots are retained for idle, blocked, connecting, playing, library, Cover Flow, index, storage and unplugged. Driver usability and real display density remain hardware-validation items.
