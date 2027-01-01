package org.jellyfin.androidtv.ui.livetv

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.livetv.config.AccesoAlConfig
import org.jellyfin.livetv.config.cabeceraDeSesion
import org.jellyfin.livetv.config.MotivoDeRecarga
import org.jellyfin.livetv.config.claveDeLista
import org.jellyfin.livetv.config.porQueRecargar
import org.jellyfin.livetv.config.valeLaListaDeArranque
import org.jellyfin.livetv.config.Brand
import org.jellyfin.livetv.config.ChannelGroup
import org.jellyfin.livetv.config.Acceso
import org.jellyfin.livetv.config.DecisorDeAcceso
import org.jellyfin.livetv.config.RegistryRepository
import org.jellyfin.livetv.config.SiteAuthorization
import org.jellyfin.livetv.config.ConfigOrigin
import org.jellyfin.livetv.config.ConfigRepository
import org.jellyfin.livetv.config.SitiosConPanel
import org.jellyfin.livetv.config.seMandaLaSesion
import org.jellyfin.livetv.config.OperatorMessage
import org.jellyfin.livetv.config.EpgPointer
import org.jellyfin.livetv.config.ServiceUrl
import org.jellyfin.livetv.perfiles.AccesoAPerfiles
import org.jellyfin.livetv.perfiles.AccionesDePerfil
import org.jellyfin.livetv.perfiles.ListaDeTeles
import org.jellyfin.livetv.perfiles.RespuestaDelPanel
import org.jellyfin.livetv.perfiles.PerfilesRepository
import org.jellyfin.livetv.perfiles.SitiosConPerfiles
import org.jellyfin.livetv.perfiles.ResultadoDePerfiles
import org.jellyfin.livetv.epg.EpgRepository
import org.jellyfin.livetv.epg.Guia
import org.jellyfin.livetv.diagnostics.DevOptions
import org.jellyfin.livetv.diagnostics.LiveLog
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.diagnostics.ServerDeviceSettings
import org.jellyfin.livetv.source.ChannelExtra
import org.jellyfin.livetv.source.ChannelProfile
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Lo que la sección enseña: canales, grupos y de dónde salieron.
 *
 * `origin` no es decorativo. Una caja que lleva días con una lista vieja porque
 * el servidor no responde se comporta igual que una al día, y sin este dato
 * nadie puede distinguirlas cuando un suscriptor llama.
 */
data class LiveCatalog(
	val channels: List<ChannelProfile>,
	val groups: List<ChannelGroup>,
	val origin: ConfigOrigin,
	val loading: Boolean = false,
	/** Aviso del operador, si lo hay y sigue vigente. */
	val message: OperatorMessage? = null,
	/** `id` del canal que abre una caja recién instalada. */
	val defaultChannel: String? = null,
	/** La marca del proveedor. Nunca nula: la neutra es una marca. */
	val brand: Brand = Brand.NEUTRA,
	/** Texto libre del ISP para la sección entera, ya acotado por el parser. */
	val extras: List<ChannelExtra> = emptyList(),
	/**
	 * Si este site **declara** guía en su `config.json`, que no es lo mismo que
	 * si la guía ya llegó.
	 *
	 * **La distinción arregla un salto de 17 dp**, y la pregunta la tenían que
	 * hacer las fichas: reservan la línea del programa solo en un site con
	 * guía, así que miden 162 dp o 145. Hasta el 04-nov eso se decidía con
	 * `epg.canales > 0` —o sea, con la guía **ya descargada**—, y la guía viaja
	 * en un flujo aparte y pesa megas a propósito: lo normal es que los canales
	 * aparezcan antes. Las fichas se dibujaban a 145, llegaba la guía y
	 * crecían todas de golpe.
	 *
	 * El puntero del EPG viene en el mismo `config.json` que los canales, así
	 * que con él la altura se acierta en el primer dibujado y no cambia nunca.
	 * Que de la guía descargada salgan cero canales —un XMLTV que no cubre a
	 * nadie— es otra cosa, y entonces las fichas dicen «Sin guía», que ahí sí
	 * es información.
	 */
	val publicaGuia: Boolean = false,
	/**
	 * Si se entra a la sección, según el registro de sites.
	 *
	 * Permitido mientras no se demuestre lo contrario: la sección nunca se
	 * cierra por no haber preguntado todavía.
	 */
	val acceso: Acceso = Acceso.Permitido(motivo = "sin comprobar"),
)

/**
 * El catálogo de canales de la sección, con su respaldo.
 *
 * Une el cliente del servidor de configuración con la pantalla, y garantiza lo
 * único que no es negociable: **la sección nunca se queda vacía**. Si el
 * servidor no responde y tampoco hay caché, se cae a la lista de arranque del
 * `BuildConfig`, que es la que ha venido sosteniendo las fases de motor.
 *
 * Instancia única, como [org.jellyfin.livetv.diagnostics.DevOptions]: la lista
 * y el reproductor tienen que ver exactamente los mismos canales, o abrir un
 * canal desde la lista llevaría a otro.
 */
class LiveTvCatalog private constructor(context: Context) : KoinComponent {

	private val repository = ConfigRepository(context)
	private val panelDelSite = SitiosConPanel(context)
	private val epgRepository = EpgRepository(context)
	private val perfiles = PerfilesRepository(context)
	private val sitios = SitiosConPerfiles(context)
	private val acciones = AccionesDePerfil(context)
	private val registro = RegistryRepository(context).apply {
		appVersion = BuildConfig.VERSION_NAME
	}

	/** Lo último que el registro dijo de este host. Decide URL, marca y acceso. */
	@Volatile
	private var autorizacion: SiteAuthorization? = null
	private val dev = DevOptions.of(context)

	/**
	 * La cabecera `Authorization` para el servidor de canales, o `null`.
	 *
	 * **Esto vive en `app/` y no en el módulo porque el módulo no puede leer la
	 * sesión** (§4.1): `livetv` no depende de `app`, recibe la cabecera ya
	 * hecha y no sabe de dónde salió — igual que con la URL del servicio.
	 *
	 * Devuelve `null` con el interruptor apagado, que es el valor de fábrica
	 * (`LiveTuning.AUTHORIZATION_DEFAULT`), y también mientras no haya sesión.
	 * En los dos casos el servidor sirve la lista común, que es la fila del
	 * contrato que sostiene a la `rc.8` y a las 1.0.0 de Roku y Samsung.
	 */
	/**
	 * Pide la lista de perfiles del contrato (`PERFILES_SCHEMA.md` §3).
	 *
	 * Vive aquí y no en la pantalla por una razón concreta: **reusa la misma
	 * `cabeceraDeAutorizacion` que el `config.json`**, que es la que Edgar validó
	 * en pantalla el 21-dic con el PR #9. Construirla otra vez en otro sitio es
	 * exactamente cómo el nombre del cliente acabó mal en tres archivos durante un
	 * mes.
	 *
	 * No cambia nada por sí sola: hoy sólo la llama el menú de desarrollador.
	 */
	suspend fun cargarPerfiles(): ResultadoDePerfiles {
		// **Primero hay que saber si este site tiene panel, y esto corre antes
		// que nada.** La pantalla de perfiles es el destino de arranque, así
		// que en una instalación limpia pregunta antes de que nadie haya
		// cargado el `config.json` — que es justo quien declara
		// `listaPorAbonado`. Sin esto, la caja no podría pedir perfiles en su
		// primer arranque por mucho que el site los sirva, y los enseñaría a
		// partir del segundo: medido el 28-dic en la tele virtual, con el
		// registro `perfiles.sinCabecera`.
		//
		// La respuesta se guarda en la caché del `config.json`, así que la
		// carga del catálogo que venga después no vuelve a pedirla.
		aseguraSaberSiHayPanel()

		val resultado = perfiles.cargar(
			direccionJellyfin = servidores.currentServer.value?.address,
			cabecera = cabeceraDeAutorizacion(),
			baseDelServicio = baseDelServicio(),
		)

		// Apunta si este site sirve perfiles, para que la pantalla de cuentas
		// pueda saberlo **antes** de que haya sesión con la que preguntarlo
		// (`ElectorDeCuentas`, y el porqué de la circularidad está ahí).
		//
		// Sólo con una respuesta que se entendió: `NO_SE_SUPO` es «no
		// contesta», no «no hay perfiles», y confundirlos devolvería la
		// pantalla cada vez que la red tosiera.
		// **Y con la cuenta**, porque la respuesta es suya y no del site: el
		// panel contesta `404 esta cuenta no tiene perfiles` (medido el 26-dic
		// en la oficina). Ver [ClaveDePerfiles].
		val servidorId = servidores.currentServer.value?.id?.toString()
		val usuarioId = sesiones.currentSession.value?.userId?.toString()
		when (resultado.acceso) {
			AccesoAPerfiles.OK -> sitios.recuerda(servidorId, usuarioId, true)
			AccesoAPerfiles.SIN_PERFILES -> sitios.recuerda(servidorId, usuarioId, false)
			else -> Unit
		}

		return resultado
	}

	/**
	 * De dónde salen **las demás rutas** del servicio de canales.
	 *
	 * Es la base de la URL de la que salió la lista, con la misma precedencia que
	 * [destino]: override del menú, luego el registro, y si no hay ninguno se
	 * deja que cada ruta derive por convención.
	 *
	 * **Existe porque las dos derivaciones se pueden separar sin que nada avise.**
	 * Medido el 22-dic en la oficina: `/config.json` lo contestan el 8095 y el
	 * 8097, pero `/v1/perfiles` **sólo el 8095** —el otro da 404—. Una caja
	 * apuntada a mano al 8095 pedía la lista ahí y los perfiles al 8097, y leía
	 * «este site no sirve perfiles» teniéndolos. Y es el peor síntoma posible,
	 * porque la respuesta del puerto equivocado **es una respuesta válida del
	 * contrato**: nada parece roto.
	 */
	private fun baseDelServicio(): String? = ServiceUrl.baseDeUrl(
		dev.configUrlOverride ?: autorizacion?.takeIf { it.authorized }?.channelsUrl
	)

	/**
	 * Desbloquea la biblioteca de adultos con el PIN del contrato (§7).
	 *
	 * Va por aquí y no por la pantalla porque la dirección y la cabecera salen
	 * del mismo sitio que las de la lista, y duplicar esa derivación es como se
	 * acaba preguntando a dos servidores distintos sin que nadie se entere.
	 */
	suspend fun desbloquearAdultos(pin: String): RespuestaDelPanel =
		acciones.desbloquearAdultos(
			direccionJellyfin = servidores.currentServer.value?.address,
			cabecera = cabeceraDeAutorizacion(),
			pin = pin,
			baseDelServicio = baseDelServicio(),
		)

	/** Vuelve a quitarla. Sin cuerpo (§7). */
	suspend fun bloquearAdultos(): RespuestaDelPanel =
		acciones.bloquearAdultos(
			direccionJellyfin = servidores.currentServer.value?.address,
			cabecera = cabeceraDeAutorizacion(),
			baseDelServicio = baseDelServicio(),
		)

	/**
	 * Crea un perfil (§7.bis).
	 *
	 * **El tope lo hace cumplir el panel**, con su 409: la pantalla esconde el
	 * botón cuando `puedeCrear` es falso, pero esconder no es impedir — dos teles
	 * a la vez ven las dos el mismo hueco libre y las dos lo piden.
	 */
	suspend fun crearPerfil(nombre: String, infantil: Boolean): RespuestaDelPanel =
		acciones.crear(
			direccionJellyfin = servidores.currentServer.value?.address,
			cabecera = cabeceraDeAutorizacion(),
			nombre = nombre,
			avatar = null,
			infantil = infantil,
			baseDelServicio = baseDelServicio(),
		)

	/**
	 * Cambia lo que cambie de un perfil (§7.bis).
	 *
	 * El cuerpo lo arma [CuerpoDeEdicion] y puede ser nulo: una pantalla de la
	 * que se sale sin tocar nada **no manda una petición** que dejaría en el
	 * registro del site una línea con aspecto de cambio.
	 */
	suspend fun editarPerfil(perfilId: String, cuerpo: String?): RespuestaDelPanel =
		acciones.editar(
			direccionJellyfin = servidores.currentServer.value?.address,
			cabecera = cabeceraDeAutorizacion(),
			perfilId = perfilId,
			cuerpo = cuerpo,
			baseDelServicio = baseDelServicio(),
		)

	/**
	 * Borra un perfil, **con todo lo suyo** (§7.bis).
	 *
	 * Favoritos y «seguir viendo» incluidos, y no se deshace desde ninguna de las
	 * cuatro apps. Quien llame a esto tiene que haber enseñado antes un aviso que
	 * **nombre al perfil**: un «¿seguro?» sin nombre se contesta que sí por
	 * costumbre, y el que lo lee ya no sabe cuál eligió.
	 */
	suspend fun borrarPerfil(perfilId: String): RespuestaDelPanel =
		acciones.borrar(
			direccionJellyfin = servidores.currentServer.value?.address,
			cabecera = cabeceraDeAutorizacion(),
			perfilId = perfilId,
			baseDelServicio = baseDelServicio(),
		)

	/**
	 * Las teles del contrato (§9.bis), para ofrecer quitar una cuando el cupo
	 * está lleno.
	 */
	suspend fun teles(): ListaDeTeles = acciones.teles(
		direccionJellyfin = servidores.currentServer.value?.address,
		cabecera = cabeceraDeAutorizacion(),
		baseDelServicio = baseDelServicio(),
	)

	/** Libera una tele. Cierra sus sesiones en todos los perfiles (§9.bis). */
	suspend fun quitarTele(caja: String): RespuestaDelPanel = acciones.quitarTele(
		direccionJellyfin = servidores.currentServer.value?.address,
		cabecera = cabeceraDeAutorizacion(),
		caja = caja,
		baseDelServicio = baseDelServicio(),
	)

	/** Pone, cambia o quita el PIN de adultos. Uno por contrato (§6). */
	suspend fun pinDeAdultos(nuevo: String?, actual: String?): RespuestaDelPanel =
		acciones.pinDeAdultos(
			direccionJellyfin = servidores.currentServer.value?.address,
			cabecera = cabeceraDeAutorizacion(),
			nuevo = nuevo,
			actual = actual,
			baseDelServicio = baseDelServicio(),
		)

	/**
	 * Le pide al panel que autorice el perfil elegido (§4).
	 *
	 * **No completa la entrada**: recoger el token nuevo y cerrar la sesión
	 * anterior es el camino compartido con el VOD y va por su propio sitio, con
	 * su propia validación en pantalla. Lo que sí hace ya es **validar el PIN**,
	 * porque el panel lo comprueba en su paso 3, antes de usar el `secret` en el
	 * paso 5.
	 */
	suspend fun entrarAPerfil(
		perfilId: String,
		pin: String?,
		secreto: String,
		deviceId: String? = null,
	): RespuestaDelPanel {
		// **La caja no es el dispositivo de la sesión**, y confundirlos costó el
		// 409 del 23-dic. §5 cuenta teles **por caja, nunca por `DeviceId` ni por
		// sesión**, y desde que hay un dispositivo por perfil el de la sesión
		// lleva el sufijo del perfil: mandarlo como `caja` hacía que el panel
		// viera una caja distinta por cada perfil.
		//
		// Medido: el contrato 2 en 5 de 5 teles con seis dispositivos, dos del
		// mismo Android TV virtual, y `entrar` contestando 409 — o sea un
		// contrato en su límite que **no puede cambiar de perfil**, aunque
		// cambiar no añada ninguna tele. El panel obedecía el contrato; quien lo
		// rompía era esto.
		// **La caja es la instalación, no la sesión ni el aparato de Jellyfin.**
		// §5 lo dice entero: el panel cuenta teles **por `caja`, nunca por
		// `DeviceId` ni por sesión**.
		//
		// Medido el 23-dic, y es lo que tiraba el cupo: el `DeviceId` base del
		// mismo Android TV virtual cambió **tres veces en un día**
		// —`f8cea107…`, `e561effe…`, `7b28427b…`—, una por activación, porque
		// cada alta por código se autentica con el id con el que pidió el
		// código (arreglo del 05-dic). Mandando eso como `caja`, **una caja que
		// se reactiva cuenta como una tele más**, y el contrato acaba en su
		// límite sin que nadie haya enchufado nada.
		//
		// `installId` es un UUID guardado en la propia caja: sobrevive a
		// reactivaciones, a cambios de perfil y a cerrar sesión. Es lo único de
		// aquí que de verdad identifica el aparato.
		val caja = registro.installId

		return acciones.entrar(
			direccionJellyfin = servidores.currentServer.value?.address,
			cabecera = cabeceraDeAutorizacion(),
			secreto = secreto,
			perfil = perfilId,
			pin = pin,
			// **Desde el 22-dic el `deviceId` es el del perfil y la `caja` sigue
			// siendo la de la caja**, que es lo que §5 pide: Jellyfin cierra
			// sesiones por `DeviceId` —con uno compartido, «quitar tele» echa a
			// los dos perfiles, medido el 20-dic— y las teles se cuentan por
			// `caja`, que si no daría cinco teles para un solo aparato.
			deviceId = deviceId ?: sesiones.dispositivo.value?.id ?: caja,
			caja = caja,
			baseDelServicio = baseDelServicio(),
		)
	}

	/**
	 * **Quién decide esto cambió el 28-dic**, y es lo único que hay que saber
	 * para leerlo: antes lo decidía un interruptor de esta caja, apagado de
	 * fábrica, así que la lista por abonado y los perfiles sólo funcionaban
	 * donde alguien lo hubiera encendido a mano. Ahora lo declara el site en su
	 * `config.json` y el interruptor queda como anulación. El porqué, y por qué
	 * no se encendió de fábrica y ya, está en [seMandaLaSesion].
	 */
	/**
	 * Se entera de si este site declara panel, si todavía no se sabía.
	 *
	 * Pide el `config.json` **sin firmar**, que es lo único que se puede hacer
	 * sin saberlo: a un site sin panel, pedirlo firmado da 401 y eso manda al
	 * abonado a la pantalla del código.
	 *
	 * No toca el estado de la sección: su único efecto es apuntar lo que el
	 * site declaró, y llenar la caché de paso. Si falla, no pasa nada — se
	 * sigue sin saberlo, que es como se estaba.
	 */
	private suspend fun aseguraSaberSiHayPanel() {
		val (url, clave) = destino()
		if (panelDelSite.declarado(clave) != null) return
		val r = runCatching { repository.load(url, clave, null) }.getOrNull() ?: return
		panelDelSite.recuerda(clave, r.config?.listaPorAbonado)
	}

	private fun cabeceraDeAutorizacion(): String? {
		// **La misma clave con la que se apuntó**, que es la del destino y no
		// la del servidor de Jellyfin: con un `configUrlOverride` puesto el
		// destino es «manual» y el servidor sigue siendo el suyo, así que
		// usando una aquí y otra allá nunca coincidían y lo aprendido no se
		// encontraba. Medido el 28-dic en la tele virtual: el site declaraba
		// el panel, se apuntaba, y la petición seguía saliendo sin firmar.
		if (!seMandaLaSesion(panelDelSite.declarado(destino().second), dev.modoDeSesion)) return null
		val sesion = sesiones.currentSession.value ?: return null
		// **Sin dispositivo no se firma nada**, en vez de firmar con el id
		// equivocado: la cabecera dice qué caja es, y una que no corresponde
		// da un permiso que no es suyo. Sin ella el servicio sirve la lista
		// común, que es el camino de siempre.
		val dispositivo = sesiones.dispositivo.value ?: return null
		return cabeceraDeSesion(
			token = sesion.accessToken,
			// **El mismo `DeviceId` con el que se sacó el token** (05-dic):
			// entra en la firma del permiso junto con `MaxActiveSessions`, así
			// que uno distinto daría un permiso que no corresponde a esta caja.
			deviceId = dispositivo.id,
			cliente = BuildConfig.CLIENT_NAME,
			aparato = dispositivo.name,
			version = BuildConfig.VERSION_NAME,
		)
	}
	private val servidores by inject<ServerRepository>()
	private val sesiones by inject<SessionRepository>()
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

	private val _state = MutableStateFlow(
		LiveCatalog(
			channels = BootstrapChannels.all,
			groups = emptyList(),
			origin = ConfigOrigin.NINGUNO,
			brand = Brand.NEUTRA,
		)
	)
	val state: StateFlow<LiveCatalog> get() = _state

	init {
		// **El simulador de denegación tiene que notarse sin esperar.**
		// `refreshSiHaceFalta()` solo rehace el catálogo si cambió de servidor
		// o si pasaron quince minutos, así que encender el interruptor del menú
		// no hacía nada visible: medido el 09-oct en la caja, Edgar lo activó y
		// la sección siguió abriendo. No es un refresco completo —no hace
		// falta red para contestar una pregunta del menú—: se recalcula el
		// acceso y se emite.
		scope.launch {
			var anterior = dev.simularDenegacion
			dev.revision.collect {
				val ahora = dev.simularDenegacion
				if (ahora == anterior) return@collect
				anterior = ahora
				_state.value = _state.value.copy(acceso = comprobarAcceso())
			}
		}
	}

	/**
	 * La última URL servida, para no repetir la descarga en cada entrada a la
	 * sección **pero sí** rehacerla si la caja cambia de servidor.
	 */
	@Volatile
	private var urlCargada: String? = null

	/**
	 * Quién firmaba cuando se cargó la lista que hay. `null` mientras la
	 * lista sea la común de un site sin panel.
	 */
	@Volatile
	private var abonadoCargado: String? = null

	/** Cuándo se bajó por última vez, para no dejar la lista congelada. */
	@Volatile
	private var ultimaCargaMs: Long = 0L

	/**
	 * La guía, **en un flujo aparte del catálogo**.
	 *
	 * No es organización: es evitar un fallo concreto. `LiveCatalog` se compara
	 * consigo mismo para no reemitir cuando nada cambió, porque reemitirlo
	 * rehace las tarjetas de la guía y al rehacerlas el foco salta al canal
	 * inicial. Meter la programación dentro obligaría a que [Guia] participara
	 * en esa comparación, y una guía nueva cada pocas horas haría saltar el
	 * foco de quien estuviera mirando.
	 *
	 * Van por caminos distintos además porque tienen urgencias distintas: la
	 * lista tiene que aparecer ya y pesa 40 kB; la guía puede tardar y pesa
	 * megas. Quien espera a la segunda para enseñar la primera ha elegido mal.
	 */
	/**
	 * Lo último que el servidor de canales dijo sobre **este abonado**.
	 *
	 * Separado del catálogo a propósito: con un 401 o un 403 no hay lista que
	 * enseñar, pero sí hay algo que decir, y mezclarlo con «la lista está
	 * vacía» perdería la diferencia entre «no tienes derecho» y «el servidor no
	 * contestó» — que es la que decide si el abonado llama a pagar, pide un
	 * código, o no hace nada porque se arregla solo.
	 */
	private val _acceso = MutableStateFlow(AccesoAlConfig.OK)
	val acceso: StateFlow<AccesoAlConfig> get() = _acceso

	private val _guia = MutableStateFlow(Guia.VACIA)
	val guia: StateFlow<Guia> get() = _guia

	/** Lo último que dijo el `config.json` sobre dónde está la guía. */
	@Volatile
	private var punteroEpg: EpgPointer? = null

	@Volatile
	private var claveEpg: String? = null

	@Volatile
	private var canalesParaEpg: Set<String> = emptySet()

	@Volatile
	private var cargandoGuia = false

	/**
	 * Baja la lista si hace falta: porque la caja cambió de servidor, o porque
	 * la que tiene ya tiene sus buenos minutos.
	 *
	 * **Lo segundo no estaba y era un defecto de verdad.** Esto se pedía una
	 * vez por proceso, y una caja de salón puede tener la app abierta días: el
	 * operador quitaba un canal, o ponía un aviso con su caducidad, y no
	 * llegaba a nadie que no reiniciara la app. El aviso podía caducar antes de
	 * que alguien lo viera.
	 */
	fun refreshSiHaceFalta() {
		val (url, _) = destino()
		val motivo = porQueRecargar(
			urlCargada = urlCargada,
			url = url,
			abonadoCargado = abonadoCargado,
			// **Quién pregunta es parte de qué lista es ésta** desde que
			// existe la lista por abonado: entrar a un perfil no cambia la
			// dirección ni el reloj, y antes de esto no recargaba nada.
			abonado = abonadoActual(),
			msDesdeLaCarga = System.currentTimeMillis() - ultimaCargaMs,
			intervaloMs = LiveTuning.CONFIG_REFRESH_INTERVAL_MS,
		)
		if (motivo == MotivoDeRecarga.NINGUNO) return
		refresh(motivo)
	}

	/**
	 * Quién firma las peticiones de este site, o `null` si no se firman.
	 *
	 * Mismas condiciones que [cabeceraDeAutorizacion] y a propósito: si no se
	 * manda la sesión, el site sirve la lista común y el abonado no decide
	 * nada, así que meterlo aquí obligaría a recargar —y a vaciar la
	 * pantalla— en sites sin panel, que son la mayoría.
	 */
	private fun abonadoActual(): String? {
		if (!seMandaLaSesion(panelDelSite.declarado(destino().second), dev.modoDeSesion)) return null
		return sesiones.currentSession.value?.userId?.toString()
	}

	/**
	 * A qué servidor de canales toca mirar, y bajo qué clave guardarlo.
	 *
	 * La URL **se deriva del host de Jellyfin** (`CLAUDE.md` §6): el servicio
	 * de canales vive en la misma máquina, en su propio puerto. El menú puede
	 * sustituirla para apuntar a un servidor de pruebas, y el `BuildConfig`
	 * queda como último recurso para builds de desarrollo sin sesión.
	 *
	 * La clave de caché es el **identificador** del servidor, no su dirección,
	 * para que un ISP que cambie de dominio no pierda su lista.
	 */
	private fun destino(): Pair<String?, String> {
		val servidor = servidores.currentServer.value
		val manual = dev.configUrlOverride
		val url = manual
			// El registro **precede** a la convención del puerto, no la
			// sustituye (`REGISTRY_SCHEMA.md` §5). Es lo que permite mover el
			// servicio de canales de un site editando una fila en vez de
			// publicando una versión de la app.
			?: autorizacion?.takeIf { it.authorized }?.channelsUrl
			?: ServiceUrl.configDesdeServidor(servidor?.address)
			?: BuildConfig.LIVETV_CONFIG_URL.takeIf { it.isNotBlank() }

		// Una lista de pruebas no se guarda en la caché del site real. La clave
		// es el servidor de Jellyfin, pero el override cambia la **fuente** sin
		// cambiar el servidor: sin esto, el técnico que apunta una caja a su
		// portátil la deja con el lineup equivocado cuando se va.
		val clave = when {
			manual != null -> "manual"
			else -> servidor?.id?.toString() ?: "sin-servidor"
		}
		return url to clave
	}

	/**
	 * Pregunta al registro **solo si hace falta**.
	 *
	 * Una consulta por site, no por arranque: mientras la autorización guardada
	 * siga viva no se vuelve a preguntar (`REGISTRY_SCHEMA.md` §4). Eso fija la
	 * carga del registro en unas dos peticiones por minuto con diez ISPs, y es
	 * lo que le permite ser un servicio modesto.
	 */
	private suspend fun comprobarAcceso(): Acceso {
		// El simulador del menú va primero y no toca la red: lo que se quiere
		// mirar es la pantalla, no el camino que lleva a ella (pendiente 46).
		dev.simularDenegacion.takeIf { it > 0 }?.let { cual ->
			val mensaje = if (cual == 2) {
				DecisorDeAcceso.DENEGADO_CADUCADA
			} else {
				DecisorDeAcceso.DENEGADO_GENERICO
			}
			LiveLog.warn("registro.denegacionSimulada", "texto" to cual)
			return Acceso.Denegado(mensaje = mensaje, motivo = "simulada desde el menú")
		}

		val host = ServiceUrl.hostDeServidor(servidores.currentServer.value?.address)
		if (host == null) {
			// Sin sesión no hay host que preguntar. Pasa en builds de
			// desarrollo que apuntan al `BuildConfig`; no es motivo para
			// cerrar nada.
			return Acceso.Permitido(motivo = "sin host de Jellyfin que consultar")
		}

		val guardada = registro.guardada(host)
		autorizacion = guardada

		val ahora = System.currentTimeMillis()
		if (guardada != null && guardada.vigente(ahora)) {
			return DecisorDeAcceso.decidir(guardada, null, ahora)
				.also { LiveLog.info("registro.vigente", "host" to host, "hasta" to guardada.untilEpochMs) }
		}

		val base = dev.registryUrlOverride ?: BuildConfig.REGISTRY_URL.takeIf { it.isNotBlank() }
		val respuesta = registro.resolver(base, host)
		if (respuesta != null) autorizacion = respuesta

		return DecisorDeAcceso.decidir(guardada, respuesta, ahora).also { acceso ->
			LiveLog.info(
				"registro.acceso",
				"host" to host,
				"resultado" to if (acceso is Acceso.Denegado) "DENEGADO" else "permitido",
				"motivo" to when (acceso) {
					is Acceso.Permitido -> acceso.motivo
					is Acceso.Denegado -> acceso.motivo
				},
			)
		}
	}

	fun refresh(motivo: MotivoDeRecarga = MotivoDeRecarga.SERVIDOR) {
		scope.launch {
			// **Lo que hay en pantalla puede ser de otro abonado**, y entonces
			// no puede quedarse ahí mientras llega lo nuevo: un perfil
			// infantil vería los canales del titular, y podría abrirlos por
			// número, por canal siguiente, desde favoritos o desde el último
			// visto. Se vacía antes de pedir nada.
			if (!motivo.conservaLoQueSeVe) {
				_state.value = LiveCatalog(emptyList(), emptyList(), ConfigOrigin.NINGUNO, loading = true)
			} else if (motivo != MotivoDeRecarga.TIEMPO) {
				_state.value = _state.value.copy(loading = true)
			}

			// El registro va **antes** de mirar el destino: puede decir dónde
			// está el servicio de canales de este site.
			val acceso = comprobarAcceso()

			val (url, clave) = destino()
			urlCargada = url
			LiveLog.info(
				"catalogo.destino",
				"url" to url,
				"servidor" to clave,
				"procedencia" to when {
					dev.configUrlOverride != null -> "menú"
					autorizacion?.channelsUrl != null -> "registro"
					ServiceUrl.configDesdeServidor(servidores.currentServer.value?.address) != null -> "derivada de Jellyfin"
					else -> "BuildConfig"
				},
			)
			// **La primera vez se pide sin cabecera, y es a propósito.** Quien
			// dice si este site tiene panel es el propio `config.json`, y
			// pedirlo con cabecera a un site que no lo tenga devuelve 401, que
			// en `AccesoAlConfig` manda al abonado a la pantalla del código
			// (ver `seMandaLaSesion`). Así que primero se pregunta sin firmar.
			val primera = cabeceraDeAutorizacion()
			// **La caché se separa por abonado**, porque se indexa por
			// servidor (`CLAUDE.md` §6) y dos perfiles del mismo site
			// compartirían archivo: una petición que falle devolvería desde
			// disco la lista del perfil anterior, que es el mismo defecto por
			// la puerta de atrás. Sin abonado la clave es la de siempre, así
			// que lo guardado antes se sigue leyendo.
			var resultado = repository.load(url, claveDeLista(clave, abonadoActual()), primera)

			// Si el site acaba de declarar que tiene panel, se vuelve a pedir
			// **ya firmado**, para que el abonado tenga su lista en este mismo
			// arranque y no en el siguiente. Ocurre una sola vez por site: a
			// partir de aquí lo declarado está apuntado y la primera petición
			// ya lleva la cabecera.
			panelDelSite.recuerda(clave, resultado.config?.listaPorAbonado)
			if (primera == null) {
				val firmada = cabeceraDeAutorizacion()
				if (firmada != null) {
					LiveLog.info("config.sePideConSesion", "servidor" to clave)
					resultado = repository.load(url, claveDeLista(clave, abonadoActual()), firmada)
				}
			}

			_acceso.value = resultado.acceso
			val config = resultado.config
			ultimaCargaMs = System.currentTimeMillis()
			// Se apunta **después** de cargar: entre medias el site puede
			// haber declarado que tiene panel, y entonces la petición buena
			// es la segunda, ya firmada.
			abonadoCargado = abonadoActual()

			// Los ajustes por modelo de caja se aplican **antes** de enseñar la
			// lista, porque gobiernan cómo se reproducirá el primer canal que
			// alguien abra. Es lo que convierte una caja nueva que falla en un
			// cambio de `config.json` en vez de una visita.
			dev.aplicarDelServidor(config?.settingsForThisDevice()?.let { o ->
				ServerDeviceSettings(
					engine = o.engine,
					tunneling = o.tunneling,
					tsAllowNonIdrKeyframes = o.tsAllowNonIdrKeyframes,
					tsDetectAccessUnits = o.tsDetectAccessUnits,
					forceSoftwareVideo = o.forceSoftwareVideo,
					targetOffsetMs = o.targetOffsetMs,
					// **`vpuDeinterlaces` no estaba aquí**, así que el campo
					// viajaba en el `config.json`, se interpretaba y se quedaba
					// en el camino: el nivel 2 de la cascada no podía
					// dispararse en producción ni publicándolo (pendiente 66).
					vpuDeinterlaces = o.vpuDeinterlaces,
					blockedDecoders = o.blockedDecoders,
				)
			})

			val nuevo = if (config == null && !valeLaListaDeArranque(abonadoCargado)) {
				// Sin lista, sin copia de **este** perfil y con lista por
				// abonado: se queda sin canales. La sección ya dice que no
				// pudo hablar con el servidor, y los de arranque no son suyos.
				LiveLog.warn("catalogo.sinListaDelAbonado", "servidor" to clave)
				LiveCatalog(emptyList(), emptyList(), ConfigOrigin.NINGUNO, acceso = acceso)
			} else if (config == null) {
				// El respaldo de última instancia. Que se registre importa: una
				// sección servida desde el `BuildConfig` está enseñando los
				// canales de prueba, no el lineup del cliente.
				LiveLog.warn(
					"catalogo.desdeArranque",
					"canales" to BootstrapChannels.all.size,
					"motivo" to "sin configuración del servidor ni caché",
				)
				LiveCatalog(
					numerarArranque(BootstrapChannels.all),
					emptyList(),
					ConfigOrigin.NINGUNO,
					acceso = acceso,
				)
			} else {
				// La marca que se registra es **la que se va a pintar**, no la
				// que sirvió el site. Con el registro pisando a la del site, un
				// log que informara de la del site diría «neutra» mientras la
				// pantalla enseña otra cosa, y eso manda a buscar donde no es.
				val marcaEfectiva = autorizacion?.brand ?: config.brand
				LiveLog.info(
					"catalogo.listo",
					"origen" to resultado.origin,
					"canales" to config.channels.size,
					"grupos" to config.groups.size,
					"marca" to marcaEfectiva.displayName,
					"marcaOrigen" to if (autorizacion?.brand != null) "registro" else marcaEfectiva.origen,
				)
				LiveCatalog(
					channels = ordenar(config.channels),
					groups = config.groups,
					origin = resultado.origin,
					message = config.message?.takeIf { it.vigente(System.currentTimeMillis()) },
					defaultChannel = config.defaultChannel,
					// La marca del registro pisa a la del site (§5): es la
					// nuestra, y la del site la pone el ISP.
					brand = marcaEfectiva,
					extras = config.extras,
					acceso = acceso,
					publicaGuia = config.epg != null,
				)
			}

			// **Solo se emite si de verdad cambió.**
			//
			// Con el refresco por tiempo, un catálogo idéntico emitido cada
			// cuarto de hora rehace las tarjetas de la guía, y al rehacerlas el
			// foco se pierde y vuelve al canal inicial: a quien estuviera
			// mirando el 214 le saltaría solo, sin tocar nada. Comparar es
			// barato —son `data class` hasta el fondo— y deja el caso normal,
			// que es «no cambió nada», en cero recomposiciones.
			val actual = _state.value
			_state.value = if (nuevo == actual.copy(loading = false)) {
				actual.copy(loading = false)
			} else {
				nuevo
			}

			// La guía va **después** de enseñar los canales y en su propia
			// corrutina: pesa megas y la lista no tiene por qué esperarla.
			punteroEpg = config?.epg
			claveEpg = clave
			canalesParaEpg = nuevo.channels.map { it.id }.toSet()
			cargarGuia()
		}
	}

	/**
	 * Trae la guía, si este site publica alguna.
	 *
	 * No devuelve nada ni falla hacia fuera: un site sin EPG es normal
	 * (`CONFIG_SCHEMA.md` §5) y la barra ya sabe enseñar un canal sin
	 * programación. Lo único que no puede pasar es que esto impida ver
	 * televisión, y por eso no bloquea a nadie.
	 */
	private fun cargarGuia() {
		val puntero = punteroEpg
		val clave = claveEpg
		if (puntero == null || clave == null) {
			_guia.value = Guia.VACIA
			return
		}
		if (cargandoGuia) return
		cargandoGuia = true
		scope.launch {
			try {
				_guia.value = epgRepository.load(
					epgUrl = puntero.url,
					refreshMinutes = puntero.refreshMinutes,
					claveDeCache = clave,
					canalesConocidos = canalesParaEpg,
					// La pantalla G1 enseña diez programas por canal y un corte
					// de «Mañana»; con la ventana de la barra —seis horas— ese
					// panel se queda a medias. Ver `LiveTuning.EPG_WINDOW_HOURS_G1`.
					ventanaHoras = if (dev.pantallaG1Enabled) {
						LiveTuning.EPG_WINDOW_HOURS_G1
					} else {
						LiveTuning.EPG_WINDOW_HOURS
					},
				).guia
			} finally {
				cargandoGuia = false
			}
		}
	}

	/**
	 * Relee la guía si la que hay en memoria ya no llega al presente.
	 *
	 * **Es un reloj distinto del refresco.** Una guía se vuelve a *descargar*
	 * cuando caduca lo que dice `refreshMinutes`; se vuelve a *leer* cuando el
	 * tiempo sale de la ventana que se guardó, y eso pasa sin que el servidor
	 * publique nada. Una caja encendida toda la noche necesita lo segundo:
	 * a las seis de la mañana, la ventana que se leyó a medianoche ya no tiene
	 * nada que decir, y sin esto la barra se quedaría muda hasta que alguien
	 * reiniciara la app.
	 *
	 * Lo llama quien pinta, no un temporizador: si nadie mira, no hace falta.
	 */
	fun guiaSiHaceFalta(ahoraMs: Long = System.currentTimeMillis()) {
		if (punteroEpg == null) return
		if (_guia.value.cubre(ahoraMs)) return
		cargarGuia()
	}

	/**
	 * Orden de la guía: primero el número, y los que no lo traen al final por
	 * nombre.
	 *
	 * Un lineup sin números es raro pero posible mientras el operador lo va
	 * escribiendo, y dejar esos canales intercalados al azar haría parecer rota
	 * una guía que solo está a medio llenar.
	 */
	private fun ordenar(canales: List<ChannelProfile>): List<ChannelProfile> =
		canales.sortedWith(
			compareBy(
				{ it.number ?: Int.MAX_VALUE },
				{ it.order ?: Int.MAX_VALUE },
				{ it.name.lowercase() },
			)
		)

	/**
	 * Numera la lista de arranque del 1 en adelante.
	 *
	 * Sin números, marcar el canal con el mando no funcionaría hasta que
	 * exista el `config.json` del servidor — y entonces esa parte de la
	 * interfaz no se podría probar en todo ese tiempo. Los números reales
	 * llegan del servidor y pisan a estos.
	 */
	private fun numerarArranque(canales: List<ChannelProfile>): List<ChannelProfile> =
		canales.mapIndexed { i, canal -> canal.copy(number = canal.number ?: (i + 1)) }

	fun byNumber(number: Int): ChannelProfile? =
		_state.value.channels.firstOrNull { it.number == number }

	/**
	 * El canal pedido; si no se pide ninguno, el que abre una caja nueva.
	 *
	 * El respaldo es `defaultChannel` y solo después el primero de la lista. Sin
	 * eso, una caja recién instalada abre lo que haya quedado primero según cómo
	 * esté numerado el lineup, que puede ser cualquier cosa — y es el primer
	 * momento en que el abonado se forma una opinión del servicio.
	 */
	fun byId(id: String?): ChannelProfile? {
		val estado = _state.value
		val canales = estado.channels
		return canales.firstOrNull { it.id == id }
			?: canales.firstOrNull { it.id == estado.defaultChannel }
			?: canales.firstOrNull()
	}

	companion object {
		@Volatile
		private var instancia: LiveTvCatalog? = null

		fun of(context: Context): LiveTvCatalog =
			instancia ?: synchronized(this) {
				instancia ?: LiveTvCatalog(context.applicationContext).also { instancia = it }
			}
	}
}
