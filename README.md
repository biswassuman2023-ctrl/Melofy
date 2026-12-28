# Melofy

An Android music player, written in Kotlin with Jetpack Compose. The project, its packages and its Gradle files are called OpenTune.

- Plays music from YouTube Music and from your own OpenSubsonic or Navidrome server.
- Favourites, playlists, a saved queue, lyrics that follow the song, and downloads from your own server.
- Imports a playlist from its YouTube Music link or from the file of your data that Spotify gives you.
- Works without an account. Signing in with Google keeps your library the same on all your phones.

Melofy needs Android 8.0 or later. It is not published in any app store.

## Building

You need Android Studio with the Android 37 SDK. Open the folder and run the `app` configuration, or:

```
gradlew.bat assembleDebug testDebugUnitTest lint
```

Accounts are optional. Without the three settings described in [supabase/README.md](supabase/README.md) the app is built without them.

[CLAUDE.md](CLAUDE.md) describes how the app is built and why.

## Licence

Copyright © 2026 Suman Biswas

Melofy is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, version 3 only. It is distributed in the hope that it will be useful, but without any warranty; without even the implied warranty of merchantability or fitness for a particular purpose. The whole text is in [LICENSE](LICENSE).

SPDX-License-Identifier: `GPL-3.0-only`

Libraries, fonts and symbols made by others keep their own licences. They are listed in the app, under Settings, About, Open-source licences, with their texts in [app/src/main/assets/licences](app/src/main/assets/licences). Google's Play services and sign-in libraries are not open source; they are under the Android Software Development Kit License.

## Other people's names and services

Melofy is not made, sponsored or endorsed by YouTube, Google, Spotify, Navidrome, OpenSubsonic or Supabase. Their names belong to their owners. The licence above covers this software only: it gives no rights to music, and using a service with it is subject to that service's own terms.
