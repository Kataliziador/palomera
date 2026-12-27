package org.jellyfin.androidtv.auth.model

sealed class AuthenticateMethod
data class AutomaticAuthenticateMethod(val user: User) : AuthenticateMethod()
data class CredentialAuthenticateMethod(val username: String, val password: String = "") : AuthenticateMethod()
/**
 * @param dispositivo el `DeviceId` con el que se pidió el código (`Initiate`):
 *   es el del token que da Jellyfin ([dispositivoDeQuickConnect]).
 */
data class QuickConnectAuthenticateMethod(
	val secret: String,
	val dispositivo: String? = null,
	/**
	 * La autenticación es **entrar a un perfil**, no un alta de cuenta: se
	 * guarda escondida (`AuthenticationStoreUser.esPerfil`).
	 */
	val esPerfil: Boolean = false,
) : AuthenticateMethod()
