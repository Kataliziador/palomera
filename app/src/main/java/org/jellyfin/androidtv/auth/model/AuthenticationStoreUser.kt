package org.jellyfin.androidtv.auth.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * Locally stored user information. New properties require default values or deserialization will fail.
 */
@Serializable
data class AuthenticationStoreUser(
	val name: String,
	@SerialName("last_used") val lastUsed: Long = Instant.now().toEpochMilli(),
	@SerialName("image_tag") val imageTag: String? = null,
	@SerialName("access_token") val accessToken: String? = null,
	/**
	 * El `DeviceId` con el que se sacó [accessToken]. La sesión tiene que hablar
	 * con ese mismo, o Jellyfin ve dos aparatos y la caja ocupa dos teles del
	 * cupo de la cuenta (medido el 05-dic). Ver [dispositivoDeSesion].
	 */
	@SerialName("device_id") val deviceId: String? = null,
)
