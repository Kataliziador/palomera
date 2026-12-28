package org.jellyfin.androidtv.auth.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jellyfin.livetv.perfiles.PerfilDeLaCaja
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.model.SessionFailure
import org.jellyfin.androidtv.auth.model.asSessionFailure
import org.jellyfin.androidtv.auth.store.AuthenticationPreferences
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.preference.PreferencesRepository
import org.jellyfin.androidtv.preference.TelemetryPreferences
import org.jellyfin.androidtv.preference.constant.UserSelectBehavior.DISABLED
import org.jellyfin.androidtv.preference.constant.UserSelectBehavior.LAST_USER
import org.jellyfin.androidtv.preference.constant.UserSelectBehavior.SPECIFIC_USER
import org.jellyfin.androidtv.auth.model.dispositivoDeSesion
import org.jellyfin.androidtv.auth.model.laSesionYaEsEsa
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.clientLogApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.model.DeviceInfo
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID

data class Session(
	val userId: UUID,
	val serverId: UUID,
	val accessToken: String,
)

/**
 * Cómo acabó el intento de usar una sesión.
 *
 * Antes era un `Boolean`, y ahí se perdía el único dato que distingue a un
 * abonado suspendido de uno dado de baja y de un site que no contesta: el
 * motivo. Quien llama necesita los tres para enseñar cosas distintas.
 */
sealed interface SessionOutcome {
	data object Ok : SessionOutcome

	/** No se llegó a preguntarle al servidor: no existe o su versión no vale. */
	data object NotAttempted : SessionOutcome

	/**
	 * **No hacía falta cambiar: ya era esa la sesión.** Es un éxito, y hasta el
	 * 26-dic compartía valor con [NotAttempted], que es un fallo. Ver
	 * `sesionQuedoPuesta`.
	 */
	data object AlreadyCurrent : SessionOutcome

	/** Se preguntó —o se intentó— y la sesión no sirve. */
	data class Rejected(val failure: SessionFailure) : SessionOutcome
}

enum class SessionRepositoryState {
	READY,
	RESTORING_SESSION,
	SWITCHING_SESSION,
}

interface SessionRepository {
	val currentSession: StateFlow<Session?>

	/**
	 * El `DeviceInfo` con el que la sesión actual habla con Jellyfin, o `null`
	 * si no hay sesión.
	 *
	 * **Existe porque quien lo necesita no puede recalcularlo.** Desde el
	 * 05-dic el id no es el base: es el guardado con la cuenta, o el id por
	 * usuario de siempre ([dispositivoDeSesion]). Eso sale de combinar la
	 * sesión con el almacén de cuentas, que es lo que hace esta clase, y
	 * repetirlo fuera sería dejar dos reglas que se pueden desincronizar.
	 *
	 * Quien lo pedía a Koin como `DeviceInfo` a secas se llevaba un
	 * `NoDefinitionFoundException`, porque la definición existe sólo con el
	 * calificador `defaultDeviceInfo` — y ése es el id base, el que el
	 * arreglo del 05-dic dejó de usar para hablar con el servidor.
	 */
	val dispositivo: StateFlow<DeviceInfo?>
	val state: StateFlow<SessionRepositoryState>

	/**
	 * Por qué se cayó la última sesión, o nulo si no se cayó por el servidor.
	 *
	 * Lo lee [org.jellyfin.androidtv.auth.model.seReintentaLaSesion] al volver
	 * la app al frente. Ver el 28-dic en esa función.
	 */
	val ultimoFallo: StateFlow<SessionFailure?>

	suspend fun restoreSession(destroyOnly: Boolean)
	suspend fun switchCurrentSession(serverId: UUID, userId: UUID): SessionOutcome
	fun destroyCurrentSession()
}

class SessionRepositoryImpl(
	private val authenticationPreferences: AuthenticationPreferences,
	private val authenticationStore: AuthenticationStore,
	private val userApiClient: ApiClient,
	private val preferencesRepository: PreferencesRepository,
	private val defaultDeviceInfo: DeviceInfo,
	private val userRepository: UserRepository,
	private val serverRepository: ServerRepository,
	private val telemetryPreferences: TelemetryPreferences,
	private val perfilDeLaCaja: PerfilDeLaCaja,
) : SessionRepository {
	private val currentSessionMutex = Mutex()
	private val _currentSession = MutableStateFlow<Session?>(null)
	override val currentSession = _currentSession.asStateFlow()

	// Se publica junto a la sesión y en el mismo sitio, para que no puedan
	// contradecirse: una sesión viva con el dispositivo de la anterior daría
	// una cabecera que no corresponde a esta caja.
	private val _dispositivo = MutableStateFlow<DeviceInfo?>(null)
	override val dispositivo = _dispositivo.asStateFlow()
	private val _state = MutableStateFlow(SessionRepositoryState.READY)
	override val state = _state.asStateFlow()
	private val _ultimoFallo = MutableStateFlow<SessionFailure?>(null)
	override val ultimoFallo = _ultimoFallo.asStateFlow()

	override suspend fun restoreSession(destroyOnly: Boolean): Unit = withContext(NonCancellable) {
		currentSessionMutex.withLock {
			Timber.i("Restoring session")

			_state.value = SessionRepositoryState.RESTORING_SESSION

			val alwaysAuthenticate = authenticationPreferences[AuthenticationPreferences.alwaysAuthenticate]
			val autoLoginBehavior = authenticationPreferences[AuthenticationPreferences.autoLoginUserBehavior]

			when {
				alwaysAuthenticate -> destroyCurrentSession()
				autoLoginBehavior == DISABLED -> destroyCurrentSession()
				autoLoginBehavior == LAST_USER && !destroyOnly -> setCurrentSession(createLastUserSession())
				autoLoginBehavior == SPECIFIC_USER && !destroyOnly -> {
					val serverId = authenticationPreferences[AuthenticationPreferences.autoLoginServerId].toUUIDOrNull()
					val userId = authenticationPreferences[AuthenticationPreferences.autoLoginUserId].toUUIDOrNull()
					if (serverId != null && userId != null) setCurrentSession(createUserSession(serverId, userId))
				}
			}

			_state.value = SessionRepositoryState.READY
		}
	}

	override suspend fun switchCurrentSession(serverId: UUID, userId: UUID): SessionOutcome {
		// No change in user - don't switch
		//
		// **Y «el mismo usuario» no basta** (26-dic): entrar a un perfil saca un
		// token nuevo, y saltarse el cambio dejaba a la caja con el viejo. Lo
		// que decide es `laSesionYaEsEsa`, que mira también el token. Cuando de
		// verdad no hay nada que cambiar, eso es un **éxito**: devolviéndolo
		// como `NotAttempted` era indistinguible de «el usuario no existe», y
		// entrar al perfil en el que ya estabas acababa en «No se pudo entrar
		// al perfil».
		if (laSesionYaEsEsa(currentSession.value, createUserSession(serverId, userId), userId)) {
			Timber.d("Current session user is the same as the requested user")
			return SessionOutcome.AlreadyCurrent
		}

		_state.value = SessionRepositoryState.SWITCHING_SESSION
		Timber.i("Switching current session to user $userId")

		val session = createUserSession(serverId, userId)
		if (session == null) {
			Timber.w("Could not switch to non-existing session for user $userId")
			_state.value = SessionRepositoryState.READY
			return SessionOutcome.NotAttempted
		}

		val switched = setCurrentSession(session)
		_state.value = SessionRepositoryState.READY
		return switched
	}

	override fun destroyCurrentSession() {
		Timber.i("Destroying current session")

		// **La caja deja de estar en ningún perfil.** Si la marca sobreviviera a
		// un cierre de sesión, elegir ese mismo perfil después se saltaría el
		// cambio —y el PIN— creyendo que ya se está dentro, con la sesión de
		// otra cuenta. Ver `PerfilDeLaCaja`.
		currentSession.value?.serverId?.let { perfilDeLaCaja.olvida(it.toString()) }

		userRepository.setCurrentUser(null)
		serverRepository.setCurrentServer(null)
		_currentSession.value = null
		_dispositivo.value = null
		_state.value = SessionRepositoryState.READY
	}

	private suspend fun setCurrentSession(session: Session?): SessionOutcome {
		var server: Server? = null

		if (session != null) {
			// No change in session - don't switch
			//
			// **Mirando también el token** (26-dic). Comparando sólo el usuario,
			// este atajo devolvía `Ok` **sin aplicar la sesión**: la caja se
			// quedaba con el token viejo, y el paso que cierra la sesión
			// anterior lo revocaba. Medido en el Android TV virtual: tras
			// entrar al perfil, el inicio pedía `/UserItems/Resume` con el
			// token muerto, Jellyfin contestaba 401 y la app se caía al
			// lanzador. Es el mismo atajo que `switchCurrentSession`, una capa
			// más abajo, y arreglar sólo aquel dejaba éste en pie.
			if (laSesionYaEsEsa(currentSession.value, session, session.userId)) return SessionOutcome.Ok

			// Update last active user
			authenticationPreferences[AuthenticationPreferences.lastServerId] = session.serverId.toString()
			authenticationPreferences[AuthenticationPreferences.lastUserId] = session.userId.toString()

			// Check if server version is supported
			server = serverRepository.getServer(session.serverId, true)
			if (server == null || !server.versionSupported) return SessionOutcome.NotAttempted
		}

		// Update session after binding the apiclient settings
		// El mismo `DeviceId` con el que se sacó el token: con otro, Jellyfin abre
		// una segunda sesión y la caja ocupa dos teles (medido el 05-dic).
		val deviceInfo = session?.let {
			val guardado = authenticationStore.getUser(it.serverId, it.userId)?.deviceId
			dispositivoDeSesion(defaultDeviceInfo, it.userId, guardado)
		} ?: defaultDeviceInfo
		Timber.i("Updating current session. userId=${session?.userId} server=${server?.serverVersion}")

		val applied = userApiClient.applySession(session, deviceInfo)
		if (applied && session != null) {
			try {
				val user = withContext(Dispatchers.IO) {
					userApiClient.userApi.getCurrentUser().content
				}
				userRepository.setCurrentUser(user)
				serverRepository.setCurrentServer(server)
			} catch (err: ApiClientException) {
				// **El motivo no se tira.** Esta llamada es la misma que hace
				// `AuthenticationRepository.authenticateToken`, y como se hacía aquí
				// primero, su `catch` —que sí separa el tiempo de espera— no llegaba a
				// ejecutarse nunca: los tres casos salían por este `return false` y
				// acababan en la pantalla del código.
				val failure = err.asSessionFailure()
				Timber.e(err, "Unable to authenticate: bad response when getting user info ($failure)")
				// Se destruye la sesión en los tres casos, también en el 403: con un
				// token que el servidor rechaza no se puede entrar a nada. Lo que esto
				// **no** hace es borrar el token guardado —sólo «Cerrar sesión» lo
				// borra—, y por eso un abonado reactivado vuelve a entrar sin código.
				destroyCurrentSession()
				// **Se apunta el motivo, que es lo que faltaba.** Sin él, al
				// volver la app al frente no hay forma de distinguir «el
				// servidor me echó y puede que ya no» de «este abonado cerró
				// sesión», y reintentar en el segundo caso le reabriría la
				// suya.
				_ultimoFallo.value = failure
				return SessionOutcome.Rejected(failure)
			}

			// Update crash reporting URL
			val crashReportUrl = userApiClient.clientLogApi.logFileUrl()
			telemetryPreferences[TelemetryPreferences.crashReportUrl] = crashReportUrl
			telemetryPreferences[TelemetryPreferences.crashReportToken] = session.accessToken
		} else {
			userRepository.setCurrentUser(null)
			serverRepository.setCurrentServer(null)
		}
		preferencesRepository.onSessionChanged()
		// **El dispositivo se publica antes que la sesión**, no después. Al
		// revés queda un instante con la sesión ya visible y el dispositivo
		// todavía nulo, y quien mirase justo ahí firmaría sin cabecera y se
		// llevaría la lista común. Es una ventana de microsegundos y da igual
		// lo que cueste cerrarla: invertir dos líneas.
		_dispositivo.value = session?.let { deviceInfo }
		// Una sesión puesta cierra el motivo anterior; una quitada a propósito
		// —cerrar sesión, `destroyOnly`— también, porque eso no es un rechazo.
		_ultimoFallo.value = null
		_currentSession.value = session

		return SessionOutcome.Ok
	}

	private fun createLastUserSession(): Session? {
		val lastUserId = authenticationPreferences[AuthenticationPreferences.lastUserId].toUUIDOrNull()
		val lastServerId = authenticationPreferences[AuthenticationPreferences.lastServerId].toUUIDOrNull()

		return if (lastUserId != null && lastServerId != null) createUserSession(lastServerId, lastUserId)
		else null
	}

	private fun createUserSession(serverId: UUID, userId: UUID): Session? {
		val account = authenticationStore.getUser(serverId, userId)
		if (account?.accessToken == null) return null

		return Session(
			userId = userId,
			serverId = serverId,
			accessToken = account.accessToken
		)
	}

	private fun ApiClient.applySession(session: Session?, newDeviceInfo: DeviceInfo = defaultDeviceInfo): Boolean {
		if (session == null) {
			update(
				baseUrl = null,
				accessToken = null,
				deviceInfo = newDeviceInfo,
			)
		} else {
			val server = authenticationStore.getServer(session.serverId)
				?: return false

			update(
				baseUrl = server.address,
				accessToken = session.accessToken,
				deviceInfo = newDeviceInfo,
			)
		}

		return true
	}
}
