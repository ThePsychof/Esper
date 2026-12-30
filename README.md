<p align="center">
  <img src="./assets/brand/esper-master.png" alt="Esper app mark" width="160">
</p>

<h1 align="center">Esper</h1>

<p align="center"><strong>Your local library, made cinematic.</strong></p>

<p align="center">
  An Android video player for browsing and enjoying your movies and TV shows, powered by Media3 and FFmpeg.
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

Esper turns selected folders on your Android device into a personal movie and TV library. Browse your collection, find something to watch, and pick up where you left off. Your media stays on your device, while optional integrations help organize your library and keep track of what you watch.

## Features

### Library

- Browse movies and TV shows in a dedicated library.
- Organize shows by season and episode.
- Manually match files that Esper can't confidently identify, with TMDB search to pick the right title.
- Continue watching from where you left off.
- Track watched status for movies, episodes, seasons, and shows.
- Delete video files from your device without losing their watch history.
- Scan and refresh only the folders you choose.
- Add network folders from a NAS or home server alongside local ones (see Network library below).
- Add stream links to your library as titles (see Network playback below).
- Rate movies and episodes, and sync ratings to your connected services.
- Review titles Esper couldn't identify and match them later.

### Network library

Add folders from a NAS or home server alongside your local folders. Esper scans them the same way it scans local storage and keeps the files in your library.

- Supported protocols: SMB, NFS, SFTP, FTP, FTPS, WebDAV (HTTP and HTTPS), and DLNA.
- Discover servers automatically — Esper listens for mDNS announcements and DLNA/SSDP on your local network.
- Credentials are stored encrypted on your device and are never sent beyond the server you configure.
- NAS subtitles load inline; the player streams files the same way it handles local ones.

### Player

- Media3 playback with a bundled FFmpeg engine through a custom [NextLib](https://github.com/anilbeesetti/nextlib) build, alongside Android's platform decoders.
- Resume playback from your saved position.
- Gesture controls for seeking, brightness, volume, and zoom.
- Temporary 2× playback and adjustable playback speed from 0.25× to 4×.
- Audio and subtitle track selection, including external subtitle files.
- Subtitle styling and delay controls for external SRT and WebVTT subtitles.
- Remember audio language, subtitle, and playback-speed preferences per title.
- Screen fit, video positioning, rotation lock, playback control lock, and picture-in-picture.
- A–B repeat, sleep timer, screenshots, playback queue, and automatic next episode.
- Optional volume boost beyond 100%.
- Swap the brightness and volume gesture sides.

### Network playback

Paste an HTTP or HTTPS media link to stream it in Esper, or add it to your library. You can add the title to your viewing history after playback.

- Add several links at once.
- Linked titles are streamed, never downloaded.
- Update a link when it changes. Links with a readable expiry are greyed out once they expire.

### Screen mirroring

Mirror to a TV with Samsung Smart View / Miracast on supported devices. Show the video on the TV only, or on both the TV and your phone.

### Themes

Choose the default Cyberpunk look or the Legacy theme.

### Watch party

Watch together with other Esper users on the same Wi-Fi network, with built-in chat. Watch parties do not require a central server.

### Online subtitles

Search for and load subtitles through SubDL without having to find and import subtitle files manually.

### Updates

Check for new Esper releases and download and install updates from inside the app.

## Privacy

- Your original video files stay where they are. Esper scans only the folders you select.
- Your library data, playback positions, and watch status are stored locally on your device.
- For metadata matching, Esper can send a title and year to TMDB and retrieve metadata and artwork. It does not send your video files or folder paths.
- Trakt, Simkl, and FlickList synchronization is manual and upload-only. Your viewing history is sent when you choose to sync; Esper does not sync it in the background.
- Watch parties operate on your local Wi-Fi network and do not use an Esper-hosted server.
- NAS credentials (username and password) are stored encrypted on your device and are never included in playback links or sent to any server.

## Integrations

| Service | What it provides | Availability |
| --- | --- | --- |
| **TMDB** | Movie and TV metadata, posters, and backdrops. A TMDB account is not required. | Available in builds configured with a TMDB API key. |
| **Trakt** | Account connection and manual, upload-only synchronization of watch history and ratings for identified movies and episodes. | Connect your account in Esper. If authorization leaves the browser open, tap **Return to Esper** on the callback page. |
| **Simkl** | Account connection and manual, upload-only synchronization of watch history and ratings for identified movies and episodes. | Connect your account in Esper. |
| **FlickList** | Account connection and manual, upload-only synchronization of watch history and ratings for identified movies, episodes, and shows. | Connect your account in Esper. |
| **Letterboxd** | CSV export of your movie diary for review or import elsewhere. | Export only; direct synchronization is not available. |
| **SubDL** | Online subtitle search and downloads. | Available through the online subtitles feature. |

## Compatibility

Esper supports a broad range of media formats through Android's platform decoders and its bundled FFmpeg-based playback extension. Actual format and codec support can still vary by Android device, hardware decoder, and media file.

## Credits

Esper is independently developed.

### Built with

- [Jetpack Compose](https://developer.android.com/compose) — user interface.
- [Android Media3](https://developer.android.com/media/media3) — media playback framework.
- [Room](https://developer.android.com/training/data-storage/room) — local database.
- [NextLib](https://github.com/anilbeesetti/nextlib) — FFmpeg extensions for Media3.
- [FFmpeg](https://ffmpeg.org/), [dav1d](https://code.videolan.org/videolan/dav1d), and [libass](https://github.com/libass/libass) — native media libraries.

### Integrations

- [TMDB](https://www.themoviedb.org/) — movie and TV metadata and artwork.
- [Trakt](https://trakt.tv/) — watch-history and ratings integration.
- [Simkl](https://simkl.com/) — watch-history and ratings integration.
- [FlickList](https://flicklist.tv/) — watch-history and ratings integration.
- [Letterboxd](https://letterboxd.com/) — movie diary export.
- [SubDL](https://subdl.com/) — online subtitles.

This product uses the TMDB API, Trakt, Simkl, FlickList, and SubDL services.

Esper uses Trakt but is not endorsed or certified by Trakt.

Esper is not endorsed or certified by TMDB, Simkl, FlickList, or SubDL.

Esper is distributed under the [GNU General Public License v3.0](./LICENSE). Third-party license texts are available in [`prebuilt/ffmpeg/licenses`](./prebuilt/ffmpeg/licenses).
