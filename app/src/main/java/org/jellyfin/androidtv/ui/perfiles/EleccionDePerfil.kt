package org.jellyfin.androidtv.ui.perfiles

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import androidx.compose.runtime.collectAsState
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.ui.livetv.LiveTvCatalog
import org.jellyfin.livetv.diagnostics.LiveLog
import org.jellyfin.livetv.perfiles.AccesoAPerfiles
import org.jellyfin.livetv.perfiles.Adultos
import org.jellyfin.livetv.perfiles.ListaDeTeles
import org.jellyfin.livetv.perfiles.VentanaDeAdultos
import org.jellyfin.livetv.perfiles.CambioDePerfil
import org.jellyfin.livetv.perfiles.ListaDePerfiles
import org.jellyfin.livetv.perfiles.PerfilDeLaCaja
import org.jellyfin.livetv.perfiles.RespuestaDelPanel
import org.koin.compose.koinInject

/**
 * «¿Quién está viendo?» entero: cargar, elegir, teclear el PIN y cambiar de
 * sesión (`PERFILES_SCHEMA.md` §4).
 *
 * **Está aquí y no dentro de una pantalla** porque desde el 22-dic hay dos
 * caminos que llevan al mismo sitio —el arranque y el botón de la persona— y
 * una copia por camino es como las reglas del PIN se desvían sin que nadie
 * avise.
 *
 * Lo que **no** hace es decidir: el orden de los cinco pasos vive en
 * [CambioDePerfil] y qué significa cada código en [AccesoAPerfiles], los dos con
 * pruebas. Aquí se pinta y se navega.
 *
 * @param onSinPerfiles el site no sirve perfiles. **No es un error**: es la
 *   mayoría de los sites mientras su panel no esté puesto, y quien llama decide
 *   si eso es quitarse de en medio o enseñar un aviso.
 * @param onHecho se entró a un perfil y la sesión ya es la nueva.
 */
@Composable
fun EleccionDePerfil(
	onSinPerfiles: () -> Unit,
	onHecho: () -> Unit,
) {
	val context = LocalContext.current
	val alcance = rememberCoroutineScope()
	val perfilDeLaCaja = remember(context) { PerfilDeLaCaja(context) }
	val servidorId = koinInject<ServerRepository>().currentServer.collectAsState().value?.id?.toString()

	var lista by remember { mutableStateOf<ListaDePerfiles?>(null) }
	var pidiendoPin by remember { mutableStateOf<PeticionDePin?>(null) }
	var errorDePin by remember { mutableStateOf<String?>(null) }
	// **Por qué el fallo y no sólo el acceso**: `AccesoAPerfiles` es lo que
	// contesta el panel, y un bache de red de la caja no es una respuesta suya.
	// Los dos acababan en «no se pudo entrar al perfil», que manda a llamar a
	// soporte por algo que se arregla mirando el wifi.
	var ultimoFallo by remember { mutableStateOf<CambioDePerfil.Fallo?>(null) }
	var pinBloqueado by remember { mutableStateOf(false) }
	var esperandoAlPanel by remember { mutableStateOf(false) }
	// **Lo mismo para el camino sin PIN** (26-dic). `esperandoAlPanel` sólo lo
	// mira el teclado, y entrar a un perfil sin PIN cuesta los mismos ~673 ms
	// medidos: la pantalla se quedaba quieta y el abonado volvía a pulsar.
	var entrandoSinPin by remember { mutableStateOf(false) }
	var administrando by remember { mutableStateOf(false) }
	// **Volver de administrar tiene que releer la lista** (01-ene). La carga de
	// abajo colgaba de `LaunchedEffect(Unit)`, o sea una sola vez en toda la vida
	// de la pantalla, y «Administrar perfiles» no es una pantalla aparte: es esta
	// misma con una rama distinta. Así que crear un perfil, cambiarle el nombre o
	// borrarlo dejaba el selector enseñando la lista de antes.
	//
	// **Medido el 01-ene en el Android TV virtual** contra el panel de la oficina
	// y el contrato 2: se creó «Cuarto», administrar lo enseñaba —tres fichas— y
	// al volver el selector seguía con dos. Reiniciando la app salían los tres.
	//
	// Lo caro no es el perfil que falta: es que el abonado acaba de crearlo y no
	// lo ve, así que lo natural es crearlo otra vez — y con el tope de perfiles
	// del plan, el segundo intento es el que se queda sin sitio.
	var vueltasDeAdministrar by remember { mutableStateOf(0) }
	// **El cupo lleno deja de ser un aviso de una línea** (§9.bis). Nulo mientras
	// no haga falta; con la lista cargada, la pantalla de teles toma el relevo.
	var telesParaQuitar by remember { mutableStateOf<ListaDeTeles?>(null) }
	var mensajeDeTeles by remember { mutableStateOf<String?>(null) }

	var adultosAbiertos by remember {
		mutableStateOf(
			VentanaDeAdultos.abierta(
				perfilDeLaCaja.desbloqueoDeAdultos(servidorId),
				System.currentTimeMillis(),
			)
		)
	}

	val entrada = EntradaAPerfil(
		jellyfin = koinInject(),
		servidores = koinInject(),
		sesiones = koinInject(),
		autenticacion = koinInject(),
		liberador = koinInject(),
		catalogo = LiveTvCatalog.of(context),
		perfilDeLaCaja = perfilDeLaCaja,
	)

	suspend fun cambiarDePerfil(perfilId: String, pin: String?): RespuestaDelPanel {
		val cambio = entrada.entrar(perfilId, pin)
		ultimoFallo = cambio.fallo
		if (cambio.paso == CambioDePerfil.Paso.HECHO) onHecho()
		return RespuestaDelPanel(
			acceso = when (cambio.paso) {
				CambioDePerfil.Paso.HECHO -> AccesoAPerfiles.OK
				else -> when (cambio.fallo) {
					CambioDePerfil.Fallo.PIN_INCORRECTO -> AccesoAPerfiles.PIN_INCORRECTO
					CambioDePerfil.Fallo.PIN_BLOQUEADO -> AccesoAPerfiles.PIN_BLOQUEADO
					// El cupo de teles del contrato: lo arregla el abonado
					// apagando otra, así que no puede llegar como «no se supo».
					CambioDePerfil.Fallo.SIN_TELES -> AccesoAPerfiles.LIMITE_DE_TELES
					else -> AccesoAPerfiles.NO_SE_SUPO
				}
			},
			codigo = null,
			// **Lo que el panel dijo de más viaja hasta aquí**, que es lo que
			// permite decir «te quedan 3 intentos» y «en 15 minutos» en vez de
			// «PIN incorrecto» y «más tarde». Antes se perdía: este paso
			// rehacía la respuesta a partir del fallo y nada más.
			intentosRestantes = cambio.intentosRestantes,
			reintentarEnS = cambio.reintentarEnS,
		)
	}

	LaunchedEffect(vueltasDeAdministrar) {
		val r = LiveTvCatalog.of(context).cargarPerfiles()
		lista = r.lista
		if (r.lista == null) onSinPerfiles()
	}

	pidiendoPin?.let { peticion ->
		// **ATRÁS vuelve a la lista, no sale de la pantalla.** Medido el 23-dic en
		// el Android TV virtual: sin esto, ATRÁS sobre el teclado caía al inicio,
		// o sea que pedir un PIN y arrepentirse echaba al abonado de «¿Quién está
		// viendo?» entero, no al paso anterior. Es el mismo defecto que ya se
		// arregló en la pantalla de administrar, por la otra puerta.
		//
		// Mientras se espera al panel **se traga**, en vez de dejarse desactivar:
		// desactivarlo devolvería ATRÁS al fragmento, que es justo la salida que
		// esto viene a cerrar.
		BackHandler {
			if (!esperandoAlPanel) {
				pidiendoPin = null
				errorDePin = null
				pinBloqueado = false
			}
		}
		TecladoDePin(
			titulo = peticion.titulo,
			mensajeDeError = errorDePin,
			bloqueado = pinBloqueado,
			esperando = esperandoAlPanel,
			onAceptar = { marcado ->
				esperandoAlPanel = true
				alcance.launch {
					val r = peticion.enviar(marcado)
					esperandoAlPanel = false
					when (r.acceso) {
						AccesoAPerfiles.OK -> {
							pidiendoPin = null
							errorDePin = null
						}
						AccesoAPerfiles.PIN_INCORRECTO -> {
							// Con intentos si el panel los dijo, y sin ellos si
							// no: inventar el número es peor que no darlo.
							errorDePin = when (val quedan = r.intentosRestantes) {
								null -> context.getString(R.string.livetv_pin_incorrecto)
								1 -> context.getString(R.string.livetv_pin_incorrecto_intentos, 1)
								else -> context.getString(R.string.livetv_pin_incorrecto_intentos_pl, quedan)
							}
						}
						AccesoAPerfiles.PIN_BLOQUEADO -> {
							pinBloqueado = true
							errorDePin = r.reintentarEnS?.let { s ->
								// **Minutos escritos, nunca un reloj tipo 15:00**
								// (decisión de Edgar, 22-dic): un reloj en una
								// pantalla que no tiene reloj obliga a restar.
								//
								// Hacia arriba: decir «0 minutos» a quien tiene
								// que esperar cuarenta segundos es mentir.
								val minutos = ((s + 59) / 60).coerceAtLeast(1)
								if (minutos == 1) context.getString(R.string.livetv_pin_bloqueado, 1)
								else context.getString(R.string.livetv_pin_bloqueado_pl, minutos)
							} ?: context.getString(R.string.livetv_pin_bloqueado_sin_tiempo)
						}
						// **El cupo lleno también llega por aquí**, y con un PIN
						// de por medio es donde más duele: el abonado acaba de
						// teclear cuatro cifras correctas para que le digan que
						// apague una tele que no sabe cuál es. Se le enseñan.
						AccesoAPerfiles.LIMITE_DE_TELES -> {
							pidiendoPin = null
							errorDePin = null
							telesParaQuitar = LiveTvCatalog.of(context).teles()
						}
						else -> {
							val texto = context.getString(textoDelFalloDeEntrada(r.acceso, ultimoFallo))
							Toast.makeText(context, texto, Toast.LENGTH_LONG).show()
							errorDePin = texto
						}
					}
				}
			},
		)
		return
	}

	if (administrando) {
		AdministracionDePerfiles(onSalir = {
			administrando = false
			vueltasDeAdministrar++
		})
		return
	}

	telesParaQuitar?.let { teles ->
		// Lo mismo que arriba: ATRÁS es «cancelar», que es lo que ya hace el botón.
		BackHandler {
			telesParaQuitar = null
			mensajeDeTeles = null
		}
		PantallaDeTeles(
			lista = teles,
			mensaje = mensajeDeTeles,
			onVolver = {
				telesParaQuitar = null
				mensajeDeTeles = null
			},
			onQuitar = { tele ->
				alcance.launch {
					val r = LiveTvCatalog.of(context).quitarTele(tele.caja)
					if (r.acceso == AccesoAPerfiles.OK) {
						// Se vuelve a la lista sin entrar solo a ningún perfil:
						// el abonado acaba de liberar un hueco, pero quién lo
						// ocupa lo elige él.
						telesParaQuitar = null
						mensajeDeTeles = null
					} else {
						mensajeDeTeles = context.getString(R.string.livetv_teles_no_se_quito)
					}
				}
			},
		)
		return
	}

	lista?.let { l ->
		// **Un perfil infantil no administra nada** (§7.bis), y la primera
		// defensa es no enseñarle el botón. Se mira el perfil **en el que está
		// la caja**, no el que esté señalado: desde aquí todavía no ha elegido
		// nada, y quien pulsa es quien ya estaba dentro.
		//
		// La segunda defensa la pone el panel con su 409
		// `soloElPrincipalAdministra`, y es la que importa: una app vieja o
		// reescrita no cuenta como control parental.
		val enLaCaja = perfilDeLaCaja.actual(servidorId)
		val esInfantil = l.perfiles.firstOrNull { it.id == enLaCaja }?.infantil == true

		// **El camino real a la biblioteca de adultos** (§7). Hasta el 23-dic
		// sólo se llegaba desde el menú de desarrollador, o sea que para un
		// abonado la función no existía.
		//
		// Sale sólo con `conPin`: en `oculto` no hay nada que enseñar y en
		// `visible` la biblioteca ya está, así que un botón de desbloquear
		// sería un botón que no hace nada.
		val perfilEnLaCaja = l.perfiles.firstOrNull { it.id == enLaCaja }
		val pideElPin = perfilEnLaCaja?.adultos == Adultos.CON_PIN

		PantallaDePerfiles(
			lista = l,
			entrando = entrandoSinPin,
			onAdministrar = if (esInfantil) null else ({ administrando = true }),
			adultosAbiertos = adultosAbiertos,
			onAdultos = if (!pideElPin) {
				null
			} else if (adultosAbiertos) {
				{
					alcance.launch {
						val r = LiveTvCatalog.of(context).bloquearAdultos()
						if (r.acceso == AccesoAPerfiles.OK) {
							perfilDeLaCaja.olvidaDesbloqueoDeAdultos(servidorId)
							adultosAbiertos = false
							Toast.makeText(
								context,
								R.string.livetv_adultos_cerrado,
								Toast.LENGTH_SHORT,
							).show()
						}
					}
				}
			} else {
				{
					pidiendoPin = PeticionDePin(
						titulo = context.getString(R.string.livetv_pin_titulo_adultos),
						exito = context.getString(R.string.livetv_adultos_ver),
						enviar = { pin ->
							val r = LiveTvCatalog.of(context).desbloquearAdultos(pin)
							if (r.acceso == AccesoAPerfiles.OK) {
								perfilDeLaCaja.recuerdaDesbloqueoDeAdultos(
									servidorId,
									System.currentTimeMillis(),
								)
								adultosAbiertos = true
								Toast.makeText(
									context,
									R.string.livetv_adultos_abierto,
									Toast.LENGTH_LONG,
								).show()
								// **La lista de bibliotecas se vuelve a pedir
								// sola**: `UserViewsRepository.views` es un flow
								// frío, sin caché, así que al volver al inicio
								// la biblioteca `Adultos` ya está. Es el defecto
								// que avisó la revisión de Samsung —su cliente
								// marca una carpeta como denegada hasta el
								// próximo inicio de sesión— y aquí no se da.
								onHecho()
							}
							r
						},
					)
				}
			},
			onElegir = { elegido ->
				LiveLog.info("perfiles.elegido", "id" to elegido.id, "infantil" to elegido.infantil)
				if (elegido.id == perfilDeLaCaja.actual(servidorId)) {
					// **Ya estás en éste: no se pide PIN ni se cambia nada.**
					//
					// Y el PIN se salta **porque no hay nada que proteger**: la
					// sesión de la caja ya es la de este perfil, así que teclear
					// no daría acceso a nada nuevo. Pedirlo y no comprobarlo
					// contra el panel sería lo peligroso — un PIN que siempre
					// abre enseña a confiar en un trámite que no valida.
					//
					// Sin esto daba «no se pudo entrar»: la sesión no cambia, y
					// `SessionRepository.switchCurrentSession` contesta
					// `NotAttempted` cuando el usuario pedido ya es el actual.
					LiveLog.info("perfiles.yaEraEste", "id" to elegido.id)
					onHecho()
				} else if (elegido.tienePin) {
					errorDePin = null
					pinBloqueado = false
					pidiendoPin = PeticionDePin(
						titulo = context.getString(R.string.livetv_pin_titulo_perfil, elegido.nombre),
						exito = elegido.nombre,
						enviar = { pin -> cambiarDePerfil(elegido.id, pin) },
					)
				} else {
					// **Sin PIN, el fallo también se dice.** Hasta el 22-dic este
					// camino se quedaba mudo: con el contrato en 5 de 5 teles el
					// panel contestaba 409 y la pantalla no se movía ni decía
					// nada. Y desde ese día ésta es la primera pantalla que ve el
					// abonado al abrir la app, así que un error callado ahí es
					// una caja que no arranca sin explicación.
					alcance.launch {
						entrandoSinPin = true
						val r = try {
							cambiarDePerfil(elegido.id, pin = null)
						} finally {
							// En `finally` a propósito: si esto se fuera por una
							// excepción, el aviso se quedaría puesto para siempre
							// sobre una pantalla que ya no está haciendo nada.
							entrandoSinPin = false
						}
						if (r.acceso == AccesoAPerfiles.LIMITE_DE_TELES) {
							// **Se le enseña cuáles son y cuál apagar.** «Apaga
							// otra y vuelve a intentar» es una instrucción que
							// el abonado no puede obedecer: no sabe cuáles son
							// sus teles ni cuál dejó encendida en otra casa.
							telesParaQuitar = LiveTvCatalog.of(context).teles()
						} else if (r.acceso != AccesoAPerfiles.OK) {
							val texto = context.getString(textoDelFalloDeEntrada(r.acceso, ultimoFallo))
							Toast.makeText(context, texto, Toast.LENGTH_LONG).show()
						}
					}
				}
			},
		)
	}
}

/**
 * Qué se le dice al abonado cuando entrar no sale.
 *
 * **Cada caso tiene su frase porque cada uno se arregla de otra forma**: el del
 * cupo lo desbloquea él apagando otra tele, y el del panel no lo arregla nadie
 * desde el sillón. Un «no se pudo» para los dos manda a llamar a soporte por
 * algo que se resuelve solo.
 */
private fun textoDelFalloDeEntrada(
	acceso: AccesoAPerfiles?,
	fallo: CambioDePerfil.Fallo?,
): Int = when {
	// El cupo lo arregla el abonado apagando otra tele; el del panel no lo
	// arregla nadie desde el sillón. Un «no se pudo» para los dos manda a
	// llamar a soporte por algo que se resuelve solo.
	acceso == AccesoAPerfiles.LIMITE_DE_TELES -> R.string.livetv_perfiles_sin_teles
	// **Y esto no es una respuesta del panel, es la caja sin red.** Medido el
	// 26-dic en la Skyworth: dos intentos seguidos fallaron en el paso 1
	// —pedirle el código a Jellyfin, antes de que el PIN se comprobara— y los
	// dos enseñaron «no se pudo entrar al perfil», el aviso de un fallo de
	// verdad. El abonado leía que su perfil no le dejaba entrar cuando lo que
	// pasaba era que su caja no estaba hablando con el servidor.
	fallo == CambioDePerfil.Fallo.NO_SE_INICIO -> R.string.livetv_perfiles_sin_conexion
	else -> R.string.livetv_perfiles_no_se_pudo
}
