package org.jellyfin.androidtv.di

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.UserSettingPreferences
import org.jellyfin.androidtv.ui.browsing.MainActivity
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.androidtv.ui.playback.PlaybackLauncher
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.androidtv.ui.playback.rewrite.RewriteMediaManager
import org.jellyfin.androidtv.util.profile.createDeviceProfile
import org.jellyfin.playback.core.playbackManager
import org.jellyfin.playback.jellyfin.jellyfinPlugin
import org.jellyfin.playback.media3.exoplayer.ExoPlayerOptions
import org.jellyfin.playback.media3.exoplayer.exoPlayerPlugin
import org.jellyfin.playback.media3.session.MediaSessionOptions
import org.jellyfin.playback.media3.session.media3SessionPlugin
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.androidtv.auth.model.esElMismoSitio
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder
import org.jellyfin.sdk.api.okhttp.OkHttpFactory
import org.koin.android.ext.koin.androidContext
import kotlin.time.Duration
import org.koin.core.scope.Scope
import org.koin.dsl.module
import kotlin.time.Duration.Companion.milliseconds
import org.jellyfin.androidtv.ui.playback.PlaybackManager as LegacyPlaybackManager

val playbackModule = module {
	single { LegacyPlaybackManager(get()) }
	single { VideoQueueManager() }
	single<MediaManager> { RewriteMediaManager(get(), get()) }

	single { PlaybackLauncher(get(), get(), get(), get()) }

	single<HttpDataSource.Factory> {
		val okHttpFactory = get<OkHttpFactory>()
		val httpClientOptions = get<HttpClientOptions>().copy(
			// Disable request timeout for media playback as this causes issues with Live TV
			requestTimeout = Duration.ZERO
		)

		// **El reproductor no mandaba la sesión, y desde internet eso no abre.**
		// Medido el 31-dic en el Android TV virtual: la reproducción directa se
		// pide con `/Videos/<id>/stream?…&static=true&…` sin credencial ninguna
		// —este cliente es de OkHttp pelado— y el servidor la sirve igual
		// (HTTP 206 sin token). La puerta de la v21 pregunta por la sesión con
		// `forward_auth` contra `/Users/Me` para todo `/Videos*`, `/Audio*` y
		// `/LiveTv/Live*`, así que desde fuera se quedaría en 401.
		//
		// Va aquí y no en quien arma cada dirección porque por este cliente
		// pasan **todas** las peticiones del reproductor —película, música,
		// segmentos—, y porque `ui/playback/` es el camino del VOD que §4.3 no
		// deja tocar.
		//
		// **Sólo al servidor del propio site:** `PlaybackManager` reproduce
		// `source.path` tal cual cuando la fuente es remota, y ahí la
		// credencial del abonado no pinta nada. La decisión vive en
		// `esElMismoSitio`, con pruebas.
		val api = get<ApiClient>()
		val cliente = okHttpFactory.createClient(httpClientOptions)
			.newBuilder()
			.addInterceptor { cadena ->
				val peticion = cadena.request()
				val credencial = api.accessToken
				cadena.proceed(
					if (credencial != null && esElMismoSitio(peticion.url.toString(), api.baseUrl)) {
						peticion.newBuilder()
							.header(
								"Authorization",
								AuthorizationHeaderBuilder.buildHeader(
									clientName = api.clientInfo.name,
									clientVersion = api.clientInfo.version,
									deviceId = api.deviceInfo.id,
									deviceName = api.deviceInfo.name,
									accessToken = credencial,
								),
							)
							.build()
					} else {
						peticion
					}
				)
			}
			.build()

		OkHttpDataSource.Factory(cliente)
	}

	single { createPlaybackManager() }
}

fun Scope.createPlaybackManager() = playbackManager(androidContext()) {
	val activityIntent = Intent(get(), MainActivity::class.java)
	val pendingIntent = PendingIntent.getActivity(get(), 0, activityIntent, PendingIntent.FLAG_IMMUTABLE)

	val notificationChannelId = "session"
	if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
		val channel = NotificationChannel(
			notificationChannelId,
			notificationChannelId,
			NotificationManager.IMPORTANCE_LOW
		)
		channel.setShowBadge(false)
		NotificationManagerCompat.from(get()).createNotificationChannel(channel)
	}

	val userPreferences = get<UserPreferences>()
	val exoPlayerOptions = ExoPlayerOptions(
		preferFfmpeg = userPreferences[UserPreferences.preferExoPlayerFfmpeg],
		enableDebugLogging = userPreferences[UserPreferences.debuggingEnabled],
		baseDataSourceFactory = get<HttpDataSource.Factory>(),
	)
	install(exoPlayerPlugin(get(), exoPlayerOptions))

	val mediaSessionOptions = MediaSessionOptions(
		channelId = notificationChannelId,
		notificationId = 1,
		iconSmall = R.drawable.app_icon_foreground,
		openIntent = pendingIntent,
	)
	install(media3SessionPlugin(get(), mediaSessionOptions))

	val deviceProfileBuilder = { createDeviceProfile(androidContext(), userPreferences, get()) }
	install(jellyfinPlugin(get(), deviceProfileBuilder, ProcessLifecycleOwner.get().lifecycle))

	// Options
	val userSettingPreferences = get<UserSettingPreferences>()
	defaultRewindAmount = { userSettingPreferences[UserSettingPreferences.skipBackLength].milliseconds }
	defaultFastForwardAmount = { userSettingPreferences[UserSettingPreferences.skipForwardLength].milliseconds }
}
