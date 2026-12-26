package org.jellyfin.androidtv.ui.perfiles

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.androidtv.auth.model.sePuedeReintentarElInicio
import org.jellyfin.androidtv.auth.model.AuthenticatedState
import org.jellyfin.androidtv.auth.model.AuthenticatingState
import org.jellyfin.androidtv.auth.model.QuickConnectAuthenticateMethod
import org.jellyfin.androidtv.auth.model.SalidaDeCuenta
import org.jellyfin.androidtv.auth.model.dispositivoDePerfil
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.LiberadorDeTele
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.ui.livetv.LiveTvCatalog
import org.jellyfin.livetv.diagnostics.LiveLog
import org.jellyfin.livetv.perfiles.CambioDePerfil
import org.jellyfin.livetv.perfiles.PerfilDeLaCaja
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.quickConnectApi
import org.jellyfin.sdk.model.DeviceInfo
import java.util.UUID

/**
 * Entrar a otro perfil **cambiando la sesión de verdad**
 * (`PERFILES_SCHEMA.md` §4).
 *
 * **Qué arregla.** Hasta el 22-dic la app validaba el PIN contra el panel y
 * después **seguía usando la sesión anterior**: elegir «Peques» no cambiaba
 * nada: la caja seguía siendo «Oficina» para Jellyfin. **Medido ese día en el
 * panel con la app de Samsung**, que tiene el mismo defecto: aceptó un cambio de
 * avatar de Oficina cinco segundos después de haber entrado a Peques.
 *
 * Con eso, el perfil infantil es una pantalla y no un control: el contenido que
 * llega, los favoritos y lo que el panel deja administrar son los del perfil
 * viejo.
 *
 * **Esto toca el camino compartido con las películas** (`CLAUDE.md` §4.7), y lo
 * autorizó Edgar expresamente el 22-dic. Lo que cambia para el VOD es real: tras
 * entrar a otro perfil, las bibliotecas que se ven son las de ese perfil, porque
 * es **otro usuario de Jellyfin**. Eso es lo que se pidió.
 *
 * **El orden no es negociable y vive en [CambioDePerfil]**, con sus pruebas: la
 * parte delicada es que hasta recoger el token cualquier fallo deshace, y
 * después ninguno. Aquí sólo se ejecutan los pasos y se le pregunta a la tabla
 * qué sigue.
 */
class EntradaAPerfil(
	private val jellyfin: Jellyfin,
	private val servidores: ServerRepository,
	private val sesiones: SessionRepository,
	private val autenticacion: AuthenticationRepository,
	private val liberador: LiberadorDeTele,
	private val catalogo: LiveTvCatalog,
	private val perfilDeLaCaja: PerfilDeLaCaja,
) {

	/**
	 * @param perfilId el perfil al que se entra.
	 * @param pin sólo si ese perfil `tienePin`.
	 *
	 * **El `DeviceId` se deriva del id del perfil, no del usuario de Jellyfin**,
	 * y no es una comodidad: el contrato **no le dice a la app** qué usuario hay
	 * detrás de cada perfil —«ni usuario, ni contraseña, ni el `userId`», §3—,
	 * precisamente para que la caja no pueda hablar como otro perfil sin pasar
	 * por el panel. Quien conoce esa correspondencia es el panel, que es quien
	 * autoriza el código para ese usuario (§4, paso 5).
	 *
	 * El id del perfil sirve igual de bien: es estable entre reinicios y distinto
	 * por perfil, que es lo único que §5 pide para que «quitar tele» no eche a
	 * dos perfiles a la vez (medido el 20-dic).
	 */
	suspend fun entrar(
		perfilId: String,
		pin: String?,
	): CambioDePerfil.Cambio {
		var cambio = CambioDePerfil.empieza()

		val servidor = servidores.currentServer.value
			?: return CambioDePerfil.falloAlIniciar(cambio)

		// **El `DeviceId` del perfil va ya en `Initiate`, no sólo al recoger.**
		// Jellyfin liga el token al de la cabecera con la que se recoge, así que
		// iniciar con el de la caja reproduce la expulsión doble del 20-dic.
		// Lo encontró la revisión de Roku del 21-dic.
		val base = sesiones.dispositivo.value ?: return CambioDePerfil.falloAlIniciar(cambio)
		val dispositivo = dispositivoDePerfil(base, perfilId)

		// **El token viejo se guarda antes de nada.** Después de autenticar ya no
		// está, y sin él no se puede cerrar la sesión anterior: §4 dice «antes de
		// olvidar el token viejo, porque después no habría con qué autenticar».
		val sesionVieja = sesiones.currentSession.value
		val tokenViejo = sesionVieja?.accessToken
		val usuarioViejo = sesionVieja?.userId

		val api = jellyfin.createApi(baseUrl = servidor.address, deviceInfo = dispositivo)

		val secreto = pideElCodigo(api) ?: return CambioDePerfil.falloAlIniciar(cambio)

		cambio = CambioDePerfil.iniciado(cambio, secreto)

		val respuesta = catalogo.entrarAPerfil(
			perfilId = perfilId,
			pin = pin,
			secreto = secreto,
			deviceId = dispositivo.id,
		)
		cambio = CambioDePerfil.respuestaDelPanel(
			cambio,
			respuesta.codigo,
			intentosRestantes = respuesta.intentosRestantes,
			reintentarEnS = respuesta.reintentarEnS,
		)
		if (cambio.paso == CambioDePerfil.Paso.ABANDONADO) {
			LiveLog.info(
				"perfiles.cambioAbandonado",
				"perfil" to perfilId,
				"codigo" to respuesta.codigo,
				"fallo" to cambio.fallo?.name,
			)
			return cambio
		}

		// Paso 3. **Aquí está el punto de no retorno**: en cuanto esto devuelve
		// un token, la sesión anterior deja de ser la de la caja.
		val entro = autenticar(servidor.id, secreto, dispositivo.id)
		if (!entro) {
			LiveLog.warn("perfiles.cambioNoRecogio", "perfil" to perfilId)
			return CambioDePerfil.falloAlRecoger(cambio)
		}
		cambio = CambioDePerfil.recogido(cambio, token = "recogido")

		// **Se apunta en cuanto el token es nuestro**, no al final: desde aquí
		// la caja ya está en este perfil, aunque el paso 4 —cerrar la sesión
		// anterior— falle. Es el mismo punto de no retorno que marca
		// `CambioDePerfil.recogido`.
		perfilDeLaCaja.recuerda(servidor.id.toString(), perfilId)

		// Paso 4. **Si falla, se entra igual.** Una caja que no deja cambiar de
		// perfil no la desbloquea nadie; un cupo atascado sí lo desbloquea el
		// proveedor desde el panel (`LiberadorDeTele`, 09-nov).
		val cerrada = usuarioViejo != null && runCatching {
			liberador.liberar(
				salida = SalidaDeCuenta.CAMBIO_DE_PERFIL,
				direccion = servidor.address,
				usuario = usuarioViejo,
				token = tokenViejo,
				dispositivo = base.id,
			)
		}.isSuccess

		cambio = CambioDePerfil.cerradaLaAnterior(cambio, logrado = cerrada)
		LiveLog.info(
			"perfiles.cambioHecho",
			"perfil" to perfilId,
			"cupoPendiente" to cambio.cupoPendiente,
		)
		return cambio
	}

	/**
	 * Espera a que la autenticación termine, con tope.
	 *
	 * **El tope existe porque el flujo puede no terminar nunca**: es el mismo
	 * fallo que el 19-dic dejaba la pantalla del código colgada. Pasado el plazo
	 * se da por no recogido, que es el lado seguro — la sesión anterior sigue en
	 * pie y el abonado se queda donde estaba.
	 */
	private suspend fun autenticar(servidorId: UUID, secreto: String, dispositivo: String): Boolean {
		val servidor = servidores.getServer(servidorId) ?: return false
		return withTimeoutOrNull(PLAZO_DE_ENTRADA_MS) {
			autenticacion
				.authenticate(servidor, QuickConnectAuthenticateMethod(secreto, dispositivo, esPerfil = true))
				.first { it !is AuthenticatingState } is AuthenticatedState
		} ?: false
	}

	/**
	 * El `DeviceId` propio de un perfil, derivado de forma estable para que
	 * sobreviva a los reinicios (§5).
	 *
	 * Se apoya en la pieza que ya existe para Quick Connect y le da el id del
	 * perfil como semilla, que es lo que distingue un perfil de otro dentro de la
	 * misma caja.
	 */

	/**
	 * Paso 1: pedirle a Jellyfin un código de Quick Connect, fuera del hilo
	 * principal y aguantando un bache de red.
	 *
	 * **Nada de lo que pase aquí puede parecer un PIN equivocado.** Este paso va antes
	 * de que el panel vea el PIN, así que rendirse al primer fallo dejaba al
	 * abonado con «no se pudo entrar al perfil» y un intento que nunca llegó a
	 * existir — medido el 26-dic en la Skyworth, dos seguidos entre dos
	 * intentos que el panel sí contestó. La regla y sus pruebas están en
	 * `InicioDeQuickConnect`.
	 *
	 * @return el secreto, o `null` si no hay forma.
	 */
	private suspend fun pideElCodigo(api: ApiClient): String? {
		var intentos = 0
		while (true) {
			intentos++
			// **Fuera del hilo principal, como el paso 2.** Sin esto Android
			// tira `NetworkOnMainThreadException` —cuyo mensaje es nulo, que es
			// por lo que el registro del 26-dic decía «sin mensaje»— y el
			// abonado veía «no se pudo entrar al perfil» con el PIN bien.
			// `AccionesDePerfil` ya lo hacía para la llamada al panel; esta se
			// había quedado sin ello.
			val r = withContext(Dispatchers.IO) {
				runCatching { api.quickConnectApi.initiateQuickConnect().content.secret }
			}
			r.getOrNull()?.let { return it }
			val fallo = r.exceptionOrNull() ?: return null
			val seReintenta = sePuedeReintentarElInicio(fallo, intentos)
			LiveLog.warn(
				"perfiles.cambioNoInicio",
				// **La clase, no sólo el mensaje**: el 26-dic el registro decía
				// «sin mensaje», y con eso no se sabe si fue la red.
				"tipo" to (fallo::class.simpleName ?: "desconocido"),
				"fallo" to (fallo.message ?: "sin mensaje"),
				"intento" to intentos,
				"reintenta" to seReintenta,
			)
			if (!seReintenta) return null
			delay(ESPERA_ENTRE_INICIOS_MS)
		}
	}

	private companion object {
		/** Lo que se espera a Jellyfin antes de dar la entrada por no recogida. */
		const val PLAZO_DE_ENTRADA_MS = 20_000L

		/**
		 * Lo que se espera entre dos intentos de pedir el código.
		 *
		 * **Corto a propósito**: el abonado está mirando una rueda con el PIN ya
		 * tecleado, y tres intentos con esta espera caben de sobra dentro de
		 * [PLAZO_DE_ENTRADA_MS], que es quien manda al final.
		 */
		const val ESPERA_ENTRE_INICIOS_MS = 700L
	}
}
