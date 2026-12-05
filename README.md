<p align="center">
  <img src="./assets/brand/esper-master.png" alt="Esper app mark" width="160">
</p>

<h1 align="center">Esper</h1>

<p align="center"><strong>Your local library, made cinematic.</strong></p>

<p align="center">
  A focused Android video player for browsing and enjoying the movies and shows you already have.
</p>

<p align="center">
  <img alt="Platform: Android" src="https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white">
  <img alt="Status: In development" src="https://img.shields.io/badge/status-in%20development-8B5CF6">
  <a href="./LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-2563EB"></a>
</p>

---

## Overview

Esper turns selected folders on your Android device into a personal movie and TV library. Find something to watch, pick up where you left off, and keep your viewing history close to home—without moving your media into someone else's catalog.

## Features

| Browse your way | Keep your place |
| --- | --- |
| Explore a home screen, movie library, and TV shows organized by season and episode. Review files Esper can't confidently identify. | Resume local playback with saved position, continue-watching picks, and watched status for movies and episodes. |
| **A player that stays out of the story** | **Artwork when you want it** |
| Choose audio and subtitle tracks, adjust playback speed and screen fit, use playback gestures, capture a video frame, and continue through a local queue. | Add visual polish with movie and show metadata, posters, and backdrops from TMDB. Artwork is cached on your device. |

## Screenshots

In-app screenshots aren't available yet. These spaces are reserved for real previews as Esper develops.

| Home & library | Movies & TV | Player |
| --- | --- | --- |
| *Screenshot coming soon* | *Screenshot coming soon* | *Screenshot coming soon* |

## Private by design

- Your original video files stay where they are. Esper scans only the folders you choose.
- Your library, playback position, and watch status are stored locally on your device.
- TMDB can receive a title and year for metadata matching and provides artwork; Esper does not send video files or folder paths.
- Trakt history is sent only when you start a sync. It covers eligible completed movies; Esper does not sync in the background.

## Integrations

| Service | What it adds | Availability |
| --- | --- | --- |
| **TMDB** | Optional movie and TV metadata, posters, and backdrops. A TMDB account is not required. | Available in builds configured with a TMDB API key. |
| **Trakt** | OAuth account connection and manual watch-history sync for completed, identified movies. | Available; if authorization leaves the browser open, tap **Return to Esper** on the callback page. The current GitHub Pages project site does not provide the host-root `assetlinks.json` required for reliable automatic Android App Links. |
| **Letterboxd** | Export a local movie diary as CSV for review. | Export only; direct Letterboxd sync is not available. |

## Project status

Esper is currently in development. Features and integrations may change as the app gets ready for wider use.

## Credits

Esper is an independently developed Android media player built using modern Android technologies.

### Built with
- [Jetpack Compose](https://developer.android.com/compose) — UI development.
- [Android Media3](https://developer.android.com/media/media3) — Media playback.
- [Room](https://developer.android.com/training/data-storage/room) — Local database management.

### Integrations
- [TMDB](https://www.themoviedb.org/) — Movie and TV metadata and artwork.
- [Trakt](https://trakt.tv/) — Watch-history integration.

This product uses the TMDB API but is not endorsed or certified by TMDB.

Esper is distributed under the [GNU General Public License v3.0](./LICENSE).