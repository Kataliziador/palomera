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
	/**
	 * Esta cuenta es **un perfil del contrato**, no una cuenta que el abonado
	 * haya añadido (`PERFILES_SCHEMA.md` §4).
	 *
	 * **Se guarda igual, y se esconde.** Guardarla hace falta: el token tiene que
	 * sobrevivir a un reinicio o la caja pediría PIN en cada arranque. Lo que no
	 * puede es **salir en la lista de cuentas**, porque ahí el abonado leería el
	 * nombre interno con el que el panel dio de alta ese perfil en Jellyfin
	 * —`prueba.api.oficina.perfil.2`— y podría entrar a él **sin pasar por el
	 * PIN**, que es saltarse la puerta entera.
	 *
	 * **Visto el 22-dic en el Android TV virtual** después de cablear el cambio
	 * de sesión: la pantalla de cuentas pasó de dos entradas a tres, y la nueva
	 * era el perfil infantil.
	 *
	 * Opcional y con valor por defecto, así que lo guardado antes se sigue
	 * leyendo tal cual.
	 */
	@SerialName("es_perfil") val esPerfil: Boolean = false,
)
