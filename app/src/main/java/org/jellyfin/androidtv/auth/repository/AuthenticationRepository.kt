package org.jellyfin.androidtv.auth.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import org.jellyfin.androidtv.auth.model.ApiClientErrorLoginState
import org.jellyfin.androidtv.auth.model.AuthenticateMethod
import org.jellyfin.androidtv.auth.model.AuthenticatedState
import org.jellyfin.androidtv.auth.model.AuthenticatingState
import org.jellyfin.androidtv.auth.model.AuthenticationStoreUser
import org.jellyfin.androidtv.auth.model.AutomaticAuthenticateMethod
import org.jellyfin.androidtv.auth.model.CredentialAuthenticateMethod
import org.jellyfin.androidtv.auth.model.dispositivoDeQuickConnect
import org.jellyfin.androidtv.auth.model.LoginState
import org.jellyfin.androidtv.auth.model.SalidaDeCuenta
import org.jellyfin.androidtv.auth.model.PrivateUser
import org.jellyfin.androidtv.auth.model.QuickConnectAuthenticateMethod
import org.jellyfin.androidtv.auth.model.RequireSignInState
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.model.ServerUnavailableState
import org.jellyfin.androidtv.auth.model.ServerVersionNotSupported
import org.jellyfin.androidtv.auth.model.ServiceSuspendedState
import org.jellyfin.androidtv.auth.model.SessionFailure
import org.jellyfin.androidtv.auth.model.asSessionFailure
import org.jellyfin.androidtv.auth.model.User
import org.jellyfin.androidtv.auth.store.AuthenticationPreferences
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.util.apiclient.JellyfinImage
import org.jellyfin.androidtv.util.apiclient.JellyfinImageSource
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.primaryImage
import org.jellyfin.androidtv.util.sdk.forUser
import org.jellyfin.androidtv.auth.model.sesionQuedoPuesta
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.TimeoutException
import org.jellyfin.sdk.api.client.extensions.authenticateUserByName
import org.jellyfin.sdk.api.client.extensions.authenticateWithQuickConnect
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.model.DeviceInfo
import org.jellyfin.sdk.model.api.AuthenticationResult
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.UserDto
import timber.log.Timber
import java.time.Instant

/**
 * Repository to manage authentication of the user in the app.
 */
interface AuthenticationRepository {
	fun authenticate(server: Server, method: AuthenticateMethod): Flow<LoginState>
	/**
	 * Cierra la sesión de [user] **avisando primero a Jellyfin**.
	 *
	 * Suspende porque el aviso es una llamada de red acotada a
	 * [LiberadorDeTele.ESPERA_MS]. Antes no suspendía y por eso no avisaba: el
	 * token se olvidaba sólo aquí y la sesión seguía ocupando una de las teles
	 * de la cuenta, hasta que esa misma caja no podía reactivarse.
	 */
	suspend fun logout(user: User): Boolean
	fun getUserImageUrl(server: Server, user: User): String?
}

class AuthenticationRepositoryImpl(
	private val jellyfin: Jellyfin,
	private val sessionRepository: SessionRepository,
	private val authenticationStore: AuthenticationStore,
	private val userApiClient: ApiClient,
	private val authenticationPreferences: AuthenticationPreferences,
	private val defaultDeviceInfo: DeviceInfo,
	private val liberadorDeTele: LiberadorDeTele,
) : AuthenticationRepository {
	override fun authenticate(server: Server, method: AuthenticateMethod): Flow<LoginState> {
		return when (method) {
			is AutomaticAuthenticateMethod -> authenticateAutomatic(server, method.user)
			is CredentialAuthenticateMethod -> authenticateCredential(server, method.username, method.password)
			is QuickConnectAuthenticateMethod ->
				authenticateQuickConnect(server, method.secret, method.dispositivo, method.esPerfil)
		}
	}

	private fun authenticateAutomatic(server: Server, user: User): Flow<LoginState> {
		Timber.i("Authenticating user ${user.id}")

		// Automatic logic is disabled when the always authenticate preference is enabled
		if (authenticationPreferences[AuthenticationPreferences.alwaysAuthenticate]) return flowOf(RequireSignInState)

		val authStoreUser = authenticationStore.getUser(server.id, user.id)
		// Try login with access token
		return if (authStoreUser?.accessToken != null) authenticateToken(server, user.withToken(authStoreUser.accessToken))
		// Require login
		else flowOf(RequireSignInState)
	}

	private fun authenticateCredential(server: Server, username: String, password: String) = flow {
		val dispositivo = defaultDeviceInfo.forUser(username)
		val api = jellyfin.createApi(server.address, deviceInfo = dispositivo)
		val result = try {
			val response = api.userApi.authenticateUserByName(username, password)
			response.content
		} catch (err: TimeoutException) {
			Timber.e(err, "Failed to connect to server trying to sign in $username")
			emit(ServerUnavailableState)
			return@flow
		} catch (err: ApiClientException) {
			Timber.e(err, "Unable to sign in as $username")
			// Medido el 28-oct: con el contrato suspendido, `AuthenticateByName`
			// también contesta 403. Sin esto el abonado leería «no se pudo conectar
			// con el servidor», que es falso y le manda a revisar su red.
			if (err.asSessionFailure() == SessionFailure.SUSPENDED) emit(ServiceSuspendedState)
			else emit(ApiClientErrorLoginState(err))
			return@flow
		}

		emitAll(authenticateAuthenticationResult(server, result, dispositivo.id))
	}.flowOn(Dispatchers.IO)

	private fun authenticateQuickConnect(
		server: Server,
		secret: String,
		idDeInicio: String?,
		esPerfil: Boolean,
	) = flow {
		val dispositivo = dispositivoDeQuickConnect(defaultDeviceInfo, idDeInicio)
		val api = jellyfin.createApi(server.address, deviceInfo = dispositivo)
		val result = try {
			val response = api.userApi.authenticateWithQuickConnect(secret)
			response.content
		} catch (err: TimeoutException) {
			Timber.e(err, "Failed to connect to server")
			emit(ServerUnavailableState)
			return@flow
		} catch (err: ApiClientException) {
			Timber.e(err, "Unable to sign in with Quick Connect secret")
			if (err.asSessionFailure() == SessionFailure.SUSPENDED) emit(ServiceSuspendedState)
			else emit(ApiClientErrorLoginState(err))
			return@flow
		}

		emitAll(authenticateAuthenticationResult(server, result, dispositivo.id, esPerfil))
	}.flowOn(Dispatchers.IO)

	/**
	 * @param dispositivo el `DeviceId` con el que se sacó el token: se guarda con
	 *   la cuenta para que la sesión hable con ese mismo ([dispositivoDeSesion]).
	 */
	private fun authenticateAuthenticationResult(
		server: Server,
		result: AuthenticationResult,
		dispositivo: String,
		esPerfil: Boolean = false,
	) = flow {
		val accessToken = result.accessToken ?: return@flow emit(RequireSignInState)
		val userInfo = result.user ?: return@flow emit(RequireSignInState)
		val user = PrivateUser(
			id = userInfo.id,
			serverId = server.id,
			name = userInfo.name!!,
			accessToken = result.accessToken,
			imageTag = userInfo.primaryImage?.tag,
			lastUsed = Instant.now().toEpochMilli(),
		)

		authenticateFinish(server, userInfo, accessToken, dispositivo, esPerfil)
		val outcome = setActiveSession(user, server)
		if (sesionQuedoPuesta(outcome)) {
			emit(AuthenticatedState)
		} else {
			Timber.w("Failed to set active session after authenticating")
			emit(loginStateFor(outcome, server))
		}
	}.flowOn(Dispatchers.IO)

	private fun authenticateToken(server: Server, user: User) = flow {
		emit(AuthenticatingState)

		val outcome = setActiveSession(user, server)
		if (!sesionQuedoPuesta(outcome)) {
			emit(loginStateFor(outcome, server))
		} else try {
			// Update user info
			val userInfo by userApiClient.userApi.getCurrentUser()
			authenticateFinish(server, userInfo, user.accessToken.orEmpty())
			emit(AuthenticatedState)
		} catch (err: TimeoutException) {
			Timber.e(err, "Failed to connect to server")
			emit(ServerUnavailableState)
			return@flow
		} catch (err: ApiClientException) {
			Timber.e(err, "Unable to get current user data")
			emit(ApiClientErrorLoginState(err))
		}
	}.flowOn(Dispatchers.IO)

	/**
	 * @param dispositivo el `DeviceId` del token, cuando se acaba de sacar uno.
	 *   `null` al reutilizar un token guardado: se queda el que ya tenía.
	 */
	private suspend fun authenticateFinish(
		server: Server,
		userInfo: UserDto,
		accessToken: String,
		dispositivo: String? = null,
		esPerfil: Boolean = false,
	) {
		val currentUser = authenticationStore.getUser(server.id, userInfo.id)

		val updatedUser = currentUser?.copy(
			name = userInfo.name!!,
			lastUsed = Instant.now().toEpochMilli(),
			imageTag = userInfo.primaryImage?.tag,
			accessToken = accessToken,
			deviceId = dispositivo ?: currentUser.deviceId,
			// **Una vez perfil, siempre perfil.** Si esta cuenta ya estaba
			// marcada, una autenticación posterior no la devuelve a la lista
			// visible: el nombre interno seguiría siendo el mismo.
			esPerfil = currentUser.esPerfil || esPerfil,
		) ?: AuthenticationStoreUser(
			name = userInfo.name!!,
			imageTag = userInfo.primaryImage?.tag,
			accessToken = accessToken,
			deviceId = dispositivo,
			esPerfil = esPerfil,
		)
		authenticationStore.putUser(server.id, userInfo.id, updatedUser)
	}

	/**
	 * Qué se le enseña al abonado según por qué no sirvió la sesión.
	 *
	 * El caso que obliga a esto es el **403**: hasta hoy caía en
	 * [RequireSignInState] y la caja enseñaba la pantalla del código, así que un
	 * abonado suspendido llamaba a su proveedor a pedir un código en vez de a
	 * pagar — y con uno nuevo entraba con otra sesión, dejando un dispositivo de
	 * más en el panel. Ver [SessionFailure] para lo medido.
	 *
	 * El de [SessionFailure.UNREACHABLE] no lo pidió nadie y es un fallo aparte:
	 * una caja encendida antes que su router perdía la cuenta igual que una dada
	 * de baja. [ServerUnavailableState] ya existía y ya se pinta como toca —un
	 * aviso, sin salir de la lista de usuarios—; lo que faltaba era llegar a él.
	 */
	private fun loginStateFor(outcome: SessionOutcome, server: Server): LoginState = when {
		outcome is SessionOutcome.Rejected && outcome.failure == SessionFailure.SUSPENDED ->
			ServiceSuspendedState

		outcome is SessionOutcome.Rejected && outcome.failure == SessionFailure.UNREACHABLE ->
			ServerUnavailableState

		!server.versionSupported -> ServerVersionNotSupported(server)

		else -> RequireSignInState
	}

	private suspend fun setActiveSession(user: User, server: Server): SessionOutcome {
		val authenticated = sessionRepository.switchCurrentSession(server.id, user.id)

		if (authenticated == SessionOutcome.Ok) {
			// Update last use in store
			authenticationStore.getServer(server.id)?.let { storedServer ->
				authenticationStore.putServer(server.id, storedServer.copy(lastUsed = Instant.now().toEpochMilli()))
			}

			authenticationStore.getUser(server.id, user.id)?.let { storedUser ->
				authenticationStore.putUser(server.id, user.id, storedUser.copy(lastUsed = Instant.now().toEpochMilli()))
			}
		}

		return authenticated
	}

	override suspend fun logout(user: User): Boolean {
		// Se lee el servidor entero y no sólo el usuario porque hace falta su
		// dirección para el aviso, y porque así son una lectura del almacén y
		// no dos.
		val servidor = authenticationStore.getServer(user.serverId)
		val authStoreUser = servidor?.users?.get(user.id)

		// **El aviso va antes de olvidar el token**, y no es un detalle de
		// orden: `POST /Sessions/Logout` se autentica con ese mismo token.
		// Después de borrarlo ya no habría con qué avisar, que es exactamente
		// el hueco que dejaba la versión anterior.
		if (servidor != null) {
			liberadorDeTele.liberar(
				salida = SalidaDeCuenta.CERRAR_SESION,
				direccion = servidor.address,
				usuario = user.id,
				token = authStoreUser?.accessToken,
				dispositivo = authStoreUser?.deviceId,
			)
		}

		val sinToken = authStoreUser?.copy(accessToken = null)

		return if (sinToken != null) authenticationStore.putUser(user.serverId, user.id, sinToken)
		else false
	}

	override fun getUserImageUrl(server: Server, user: User): String? = user.imageTag?.let { primaryImageTag ->
		JellyfinImage(
			item = user.id,
			source = JellyfinImageSource.USER,
			type = ImageType.PRIMARY,
			tag = primaryImageTag,
			blurHash = null,
			aspectRatio = null,
			index = null
		)
	}?.getUrl(jellyfin.createApi(server.address))
}
