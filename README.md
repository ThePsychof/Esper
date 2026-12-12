<p align="center">
  <img src="./assets/brand/esper-master.png" alt="Esper app mark" width="160">
</p>

<h1 align="center">Esper</h1>

<p align="center"><strong>Your local library, made cinematic.</strong></p>

<p align="center">
  An Android video player for browsing and enjoying your movies and shows, powered by Media3 and FFmpeg.
</p>

<p align="center">
  <img alt="Platform: Android" src="https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white">
  <a href="https://github.com/ThePsychof/Esper/releases/latest"><img alt="Latest Release" src="https://img.shields.io/github/v/release/ThePsychof/Esper?display_name=tag&color=8B5CF6"></a>
  <a href="./LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-2563EB"></a>
</p>

<p align="center">
  <a href="https://github.com/ThePsychof/Esper/releases/latest"><strong>Download the latest release</strong></a>
</p>

---

## Overview

Esper turns selected folders on your Android device into a personal movie and TV library. Find something to watch, pick up where you left off, and keep your viewing history close to home, without moving your media into someone else's catalog.

## Features

### Library

- Home screen, movie library, and TV shows organized by season and episode.
- Review files Esper can't confidently identify and match them yourself.
- Continue-watching picks and watched status for movies, episodes, seasons, and shows.
- Delete videos from your phone inside the app. Your watch history stays.

### Player

- Bundled FFmpeg engine (a custom [NextLib](https://github.com/anilbeesetti/nextlib) build) alongside your device's own decoders.
- Resume from your saved position.
- Gestures for seeking, brightness, volume, zoom, and temporary 2× speed.
- Playback speed from 0.25× to 4×.
- Audio and subtitle track selection, external subtitle files, and subtitle styling.
- Subtitle delay for external SRT and WebVTT files.
- Audio language, subtitle, and speed choices remembered per title.
- Screen fit, video position, rotation lock, control lock, and picture-in-picture.
- A-B repeat, sleep timer, screenshots, playback queue, and automatic next episode.

### Network stream

Paste an HTTP or HTTPS media link from the menu and play it. When it ends, you can add what you watched to your history.

### Watch party

Watch together with other Esper users on the same Wi-Fi, with chat. No server is involved.

### Updates

Esper checks for new releases and can download and install them from inside the app.

## Private by design

- Your original video files stay where they are. Esper scans only the folders you choose.
- Your library, playback position, and watch status are stored locally on your device.
- TMDB can receive a title and year for metadata matching and provides artwork. Esper does not send video files or folder paths.
- Trakt history is sent only when you start a sync. Esper does not sync in the background.

## Integrations

| Service | What it adds | Availability |
| --- | --- | --- |
| **TMDB** | Optional movie and TV metadata, posters, and backdrops. A TMDB account is not required. | Available in builds configured with a TMDB API key. |
| **Trakt** | Account connection and manual, upload-only sync of completed, identified movies and episodes. | If authorization leaves the browser open, tap **Return to Esper** on the callback page. |
| **Letterboxd** | Export a movie diary as CSV for review. | Export only. Direct sync is not available. |

## Project status

Esper is under active development. Format and device support is still being tested and tuned, so some videos may not play correctly on every phone.

## Credits

Esper is independently developed.

### Built with

- [Jetpack Compose](https://developer.android.com/compose): user interface.
- [Android Media3](https://developer.android.com/media/media3): media playback.
- [Room](https://developer.android.com/training/data-storage/room): local database.
- [NextLib](https://github.com/anilbeesetti/nextlib): FFmpeg extensions for Media3.
- [FFmpeg](https://ffmpeg.org/), [dav1d](https://code.videolan.org/videolan/dav1d), and [libass](https://github.com/libass/libass): native media libraries.

### Integrations

- [TMDB](https://www.themoviedb.org/): movie and TV metadata and artwork.
- [Trakt](https://trakt.tv/): watch-history integration.

This product uses the TMDB API but is not endorsed or certified by TMDB.

Esper is distributed under the [GNU General Public License v3.0](./LICENSE). Third-party license texts are in [`prebuilt/ffmpeg/licenses`](./prebuilt/ffmpeg/licenses).