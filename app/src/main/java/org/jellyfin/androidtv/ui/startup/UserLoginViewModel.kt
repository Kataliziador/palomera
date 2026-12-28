package org.jellyfin.androidtv.ui.startup

import org.jellyfin.androidtv.auth.model.FALLOS_SEGUIDOS_TOLERADOS
import org.jellyfin.androidtv.auth.model.SondeoDelCodigo
import org.jellyfin.androidtv.auth.model.SondeoDelCodigo.Fallido
import org.jellyfin.androidtv.auth.model.SondeoDelCodigo.Terminado
import org.jellyfin.androidtv.auth.model.seguirSondeando
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.auth.model.AuthenticatingState
import org.jellyfin.androidtv.auth.model.AutomaticAuthenticateMethod
import org.jellyfin.androidtv.auth.model.CaducadoQuickConnectState
import org.jellyfin.androidtv.auth.model.ConnectedQuickConnectState
import org.jellyfin.androidtv.auth.model.CredentialAuthenticateMethod
import org.jellyfin.androidtv.auth.model.LoginState
import org.jellyfin.androidtv.auth.model.PendingQuickConnectState
import org.jellyfin.androidtv.auth.model.QuickConnectAuthenticateMethod
import org.jellyfin.androidtv.auth.model.QuickConnectState
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.model.UnavailableQuickConnectState
import org.jellyfin.androidtv.auth.model.UnknownQuickConnectState
import org.jellyfin.androidtv.auth.model.User
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.util.sdk.forUser
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.quickConnectApi
import org.jellyfin.sdk.model.DeviceInfo
import timber.log.Timber
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

class UserLoginViewModel(
	jellyfin: Jellyfin,
	private val serverRepository: ServerRepository,
	private val authenticationRepository: AuthenticationRepository,
	private val defaultDeviceInfo: DeviceInfo,
) : ViewModel() {
	private val _loginState = MutableStateFlow<LoginState?>(null)
	val loginState = _loginState.asStateFlow()

	var forcedUsername: String? = null

	private val _server = MutableStateFlow<Server?>(null)
	val server = _server.asStateFlow()

	private val quickConnectApi = jellyfin.createApi()
	private var quickConnectSecret: String? = null
	// El `DeviceId` con el que se pidió el código: Jellyfin saca el token con
	// ese, así que la sesión tiene que usar el mismo (medido el 05-dic).
	private var quickConnectDispositivo: String? = null
	private val _quickConnectState = MutableStateFlow<QuickConnectState>(UnknownQuickConnectState)
	val quickConnectState = _quickConnectState.asStateFlow()
	fun authenticate(server: Server, user: User): Flow<LoginState> =
		authenticationRepository.authenticate(server, AutomaticAuthenticateMethod(user))

	fun login(username: String, password: String) {
		val server = server.value ?: return
		_loginState.value = AuthenticatingState
		authenticationRepository.authenticate(server, CredentialAuthenticateMethod(username, password)).onEach {
			_loginState.value = it
		}.launchIn(viewModelScope)
	}

	fun clearLoginState() {
		_loginState.value = null
		_quickConnectState.value = UnknownQuickConnectState
	}

	/**
	 * Start a new Quick Connect flow. Does nothing when already active.
	 */
	suspend fun initiateQuickconnect() {
		// Already initialized
		if (quickConnectState.value != UnknownQuickConnectState) return

		val server = server.value ?: return
		_quickConnectState.emit(UnknownQuickConnectState)
		quickConnectSecret = null
		quickConnectDispositivo = null

		try {
			val dispositivo = defaultDeviceInfo.forUser(UUID.randomUUID())
			val response = withContext(Dispatchers.IO) {
				quickConnectApi.update(
					baseUrl = server.address,
					deviceInfo = dispositivo,
				)

				quickConnectApi.quickConnectApi.initiateQuickConnect().content
			}

			quickConnectSecret = response.secret
			quickConnectDispositivo = dispositivo.id
			_quickConnectState.emit(PendingQuickConnectState(response.code))
		} catch (err: ApiClientException) {
			Timber.e(err, "Unable to initiate QuickConnect")
			_quickConnectState.emit(UnavailableQuickConnectState)
		}

		// Update every 5 seconds until QuickConnect is inactive or the view model is cancelled
		viewModelScope.launch {
			// **Los fallos seguidos se cuentan, y ahí estaba el defecto**
			// (19-dic): el bucle rompía al primer `ApiClientException`, así que
			// un bache de red de una sola petición mataba la pantalla del
			// código y la caja caía al formulario de contraseña. Ver
			// [seguirSondeando].
			var fallosSeguidos = 0
			while (isActive) {
				delay(5.seconds)
				when (val r = updateQuickConnectState()) {
					is SondeoDelCodigo.Vivo -> fallosSeguidos = 0
					is SondeoDelCodigo.Terminado -> break
					is SondeoDelCodigo.Fallido -> {
						fallosSeguidos++
						if (!seguirSondeando(r.err, fallosSeguidos)) {
							// **Caducado, no «no disponible»** (23-dic). Aquí ya
							// se enseñó un código, así que este servidor **sí**
							// hace Quick Connect: lo que se acabó es el secreto.
							//
							// Decirlo mal apagaba «Activar con código» y mandaba
							// al formulario de contraseña, o sea que la app
							// apagaba el único botón que pediría otro código, y
							// la pantalla sólo se destrababa reiniciando. Lo vio
							// Panel-Abonados y se reprodujo en el virtual.
							//
							// `Unavailable` se queda para lo que de verdad lo
							// es: que `initiateQuickConnect` no dé un código.
							_quickConnectState.emit(CaducadoQuickConnectState)
							break
						}
						Timber.w(
							r.err,
							"Sondeo de Quick Connect fallido ($fallosSeguidos de ${FALLOS_SEGUIDOS_TOLERADOS + 1}), se reintenta",
						)
					}
				}
			}
		}
	}

	/**
	 * Update the Quick Connect state.
	 *
	 * **Devuelve el porqué y no un booleano**, que es lo que permite distinguir
	 * «no llegó una petición» de «esto se acabó»: con un `Boolean` las dos
	 * cosas valían `false` y el bucle las trataba igual.
	 */
	private suspend fun updateQuickConnectState(): SondeoDelCodigo {
		val server = server.value ?: return SondeoDelCodigo.Terminado
		val secret = quickConnectSecret ?: return SondeoDelCodigo.Terminado

		try {
			val state = withContext(Dispatchers.IO) {
				quickConnectApi.quickConnectApi.getQuickConnectState(secret = secret).content
			}

			if (state.authenticated) {
				_quickConnectState.emit(ConnectedQuickConnectState)

				authenticationRepository.authenticate(
					server,
					QuickConnectAuthenticateMethod(state.secret, quickConnectDispositivo),
				).collect {
					_loginState.emit(it)
				}

				return SondeoDelCodigo.Terminado
			} else {
				_quickConnectState.emit(PendingQuickConnectState(state.code))
				return SondeoDelCodigo.Vivo
			}
		} catch (err: ApiClientException) {
			// **No se emite `Unavailable` aquí.** Lo decide el bucle, que es
			// quien sabe cuántos fallos seguidos van: emitirlo en este punto
			// era lo que borraba el código de la pantalla al primer bache.
			return SondeoDelCodigo.Fallido(err)
		}
	}

	fun setServer(id: UUID?) {
		_server.value = serverRepository.storedServers.value
			.firstOrNull { it.id == id }
	}
}
