package com.cehome.app.spotify

import android.content.Context
import com.cehome.app.auth.BrowserSignIn

/** Signing in to Spotify. Its redirect must be listed as a Redirect URI of the app in Spotify's developer dashboard. */
open class SpotifyAuth(context: Context, clientId: String) : BrowserSignIn(
    context, clientId,
    Service(
        name = "Spotify", tag = "Music",
        authorize = "https://accounts.spotify.com/authorize", token = "https://accounts.spotify.com/api/token",
        redirect = "com.cehome.app://spotify",
        key = "cehome_spotify", store = "spotify_tokens", account = "spotify",
        scopes = "user-read-playback-state user-modify-playback-state user-read-currently-playing playlist-read-private user-library-read user-read-recently-played",
    ),
)
