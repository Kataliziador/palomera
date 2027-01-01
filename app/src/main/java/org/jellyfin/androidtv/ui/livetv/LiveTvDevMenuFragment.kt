package org.jellyfin.androidtv.ui.livetv

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button
import org.jellyfin.androidtv.ui.shared.toolbar.MainToolbar
import org.jellyfin.androidtv.ui.shared.toolbar.MainToolbarActiveButton
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.capabilities.DeviceCapabilities
import org.jellyfin.livetv.config.ModoDeSesion
import org.jellyfin.livetv.config.RegistryRepository
import org.jellyfin.livetv.diagnostics.DevOptions
import org.jellyfin.livetv.diagnostics.Diagnostico
import org.jellyfin.livetv.diagnostics.LiveLog
import org.jellyfin.livetv.perfiles.AccesoAPerfiles
import org.jellyfin.livetv.perfiles.ListaDePerfiles
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.perfiles.EntradaAPerfil
import org.jellyfin.androidtv.ui.perfiles.PantallaDePerfiles
import org.jellyfin.livetv.perfiles.CambioDePerfil
import org.jellyfin.livetv.perfiles.PerfilDeLaCaja
import org.jellyfin.livetv.perfiles.RespuestaDelPanel
import org.koin.compose.koinInject
import org.jellyfin.androidtv.ui.perfiles.PeticionDePin
import org.jellyfin.androidtv.ui.perfiles.TecladoDePin

/**
 * Menú de degradación y diagnóstico (LIVETV_ENGINE.md §7).
 *
 * Existe porque la caja de pruebas es el **mejor caso posible**: trae MPEG-2,
 * MP2 y AC-3 por hardware. Sin poder empeorarla a propósito, los caminos de
 * respaldo llegarían a producción sin haberse ejercitado nunca.
 *
 * Todo lo de aquí arranca en el valor de fábrica: abrir el menú no cambia nada.
 *
 * **Solo en compilaciones de depuración** (decisión de Edgar, 11-oct). La
 * comprobación está aquí **además** de en el botón que lleva aquí: el botón es
 * lo que se ve, y esto es lo que cierra la puerta si alguien llega al destino
 * por otro camino. Un menú que puede vetar decoders y reapuntar el registro no
 * se protege solo escondiendo su botón.
 */
class LiveTvDevMenuFragment : Fragment() {

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	) = content {
		JellyfinTheme {
			Column(modifier = Modifier.fillMaxSize()) {
				MainToolbar(MainToolbarActiveButton.LiveTv)
				if (BuildConfig.DEBUG) DevMenu()
			}
		}
	}
}

@Composable
private fun DevMenu() {
	val context = LocalContext.current
	val dev = remember { DevOptions.of(context) }
	val caps = remember { DeviceCapabilities.of(context) }

	// Fuerza el redibujado tras cada cambio: las opciones viven en preferencias,
	// no en estado de Compose.
	var tick by remember { mutableIntStateOf(0) }
	var verDecoders by remember { mutableStateOf(false) }
	// La lista que devolvió el panel, o null mientras nadie la haya pedido. El
	// resumen guarda **qué pasó** cuando no vino, que es lo que hay que poder
	// leer sin abrir el log: «suspendido (403)» y «no_se_supo (sin respuesta)»
	// mandan a sitios muy distintos.
	var perfiles by remember { mutableStateOf<ListaDePerfiles?>(null) }
	var resumenPerfiles by remember { mutableStateOf("sin pedir") }
	// Qué PIN se está pidiendo, si es que se está pidiendo alguno. Null = no hay
	// teclado en pantalla.
	var pidiendoPin by remember { mutableStateOf<PeticionDePin?>(null) }
	var errorDePin by remember { mutableStateOf<String?>(null) }
	var pinBloqueado by remember { mutableStateOf(false) }
	var esperandoAlPanel by remember { mutableStateOf(false) }
	var resumenAdultos by remember { mutableStateOf("sin probar") }
	val alcance = rememberCoroutineScope()

	// **Las piezas del cambio de sesión.** Viven en Koin porque son las mismas
	// que usa la pantalla de acceso: no hay una segunda forma de autenticarse.
	val entrada = EntradaAPerfil(
		jellyfin = koinInject(),
		servidores = koinInject(),
		sesiones = koinInject(),
		autenticacion = koinInject(),
		liberador = koinInject(),
		catalogo = LiveTvCatalog.of(context),
		perfilDeLaCaja = PerfilDeLaCaja(context),
	)

	// Devuelve lo que el teclado del PIN espera, para que el camino con PIN y el
	// camino sin PIN sean el mismo.
	suspend fun cambiarDePerfil(perfilId: String, pin: String?): RespuestaDelPanel {
		val cambio = entrada.entrar(perfilId, pin)
		return RespuestaDelPanel(
			acceso = when (cambio.paso) {
				CambioDePerfil.Paso.HECHO -> AccesoAPerfiles.OK
				else -> when (cambio.fallo) {
					CambioDePerfil.Fallo.PIN_INCORRECTO -> AccesoAPerfiles.PIN_INCORRECTO
					CambioDePerfil.Fallo.PIN_BLOQUEADO -> AccesoAPerfiles.PIN_BLOQUEADO
					else -> AccesoAPerfiles.NO_SE_SUPO
				}
			},
			codigo = null,
		)
	}
	fun change(block: () -> Unit) { block(); tick++ }

	val videoDecoders = remember(tick) {
		caps.decoders
			.filter { it.mime.startsWith("video/") }
			.distinctBy { it.name }
			.sortedWith(compareByDescending<org.jellyfin.livetv.capabilities.DecoderInfo> { it.hardware }.thenBy { it.name })
	}

	// La pantalla se enseña **encima** del menú en vez de navegar a otro
	// destino: así no se toca `Destinations.kt` ni la navegación compartida
	// para algo que hoy sólo mira quien abre el menú de desarrollador. ATRÁS la
	// cierra y devuelve el menú donde estaba.
	// El teclado va **antes** que la pantalla de perfiles en este `when`
	// implícito: si está pidiendo un PIN, es lo único que hay que ver. ATRÁS lo
	// cierra y devuelve a donde estaba, sin mandar nada al panel.
	pidiendoPin?.let { peticion ->
		BackHandler {
			pidiendoPin = null
			errorDePin = null
			pinBloqueado = false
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
					// **La decisión no se toma aquí.** Qué significa cada código
					// y si se deja teclear otra vez lo dice `AccesoAPerfiles`,
					// que tiene pruebas; esta pantalla sólo elige el texto.
					when (r.acceso) {
						AccesoAPerfiles.OK -> {
							pidiendoPin = null
							errorDePin = null
							Toast.makeText(context, peticion.exito, Toast.LENGTH_LONG).show()
						}
						AccesoAPerfiles.PIN_INCORRECTO -> {
							// Con intentos si el panel los dijo, y sin ellos si
							// no: inventar el número es peor que no darlo (§6).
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
						else -> {
							errorDePin = "${r.acceso.name.lowercase()} (${r.codigo ?: "sin respuesta"})"
						}
					}
				}
			},
		)
		return@DevMenu
	}

	perfiles?.let { lista ->
		BackHandler { perfiles = null }
		PantallaDePerfiles(
			lista = lista,
			onElegir = { elegido ->
				LiveLog.info("perfiles.elegido", "id" to elegido.id, "infantil" to elegido.infantil)
				if (elegido.tienePin) {
					// **El PIN se valida de verdad contra el panel**, porque §4
					// lo comprueba en su paso 3, antes de usar el `secret` del
					// paso 5. Lo que todavía no ocurre es recoger el token nuevo
					// y cerrar la sesión anterior: eso es el camino compartido
					// con el VOD y va aparte, con su propia validación.
					errorDePin = null
					pinBloqueado = false
					pidiendoPin = PeticionDePin(
						titulo = context.getString(R.string.livetv_pin_titulo_perfil, elegido.nombre),
						exito = elegido.nombre,
						// **El PIN y el cambio de sesión son la misma llamada**, no
						// dos: §4 valida el PIN en el paso 3 del mismo `entrar`
						// que autoriza el código del paso 5. Hacerlo en dos
						// viajes gastaría dos intentos del abonado por cada uno
						// que teclea.
						enviar = { pin -> cambiarDePerfil(elegido.id, pin) },
					)
				} else {
					// **Sin PIN se entra directamente, y «entrar» ya es entrar de
					// verdad desde el 22-dic**: hasta ese día aquí sólo salía un
					// aviso con el nombre, y la sesión de Jellyfin no se movía.
					alcance.launch { cambiarDePerfil(elegido.id, pin = null) }
				}
			},
		)
		return@DevMenu
	}

	LazyColumn(
		modifier = Modifier.fillMaxSize().padding(horizontal = 48.dp),
		verticalArrangement = Arrangement.spacedBy(6.dp),
	) {
		// El orden importa: con un mando, lo que está a sesenta pulsaciones no
		// existe. Primero lo que se usa, y la lista de 54 decoders al final y
		// plegada.
		item { Header("Estado") }
		item {
			Info(
				"${caps.manufacturer} ${caps.model} · ${caps.device} · API ${caps.sdkInt} · " +
					"${caps.totalRamMb} MB · ${caps.abis.firstOrNull() ?: "?"}"
			)
		}
		item { Info("degradación activa: ${dev.describe()}", warn = dev.isDegraded) }

		item { Header("Perfiles") }
		item {
			// **Es lo único que hoy pide la lista de perfiles al panel.** La
			// pantalla no está enganchada a la entrada de la app: mientras no se
			// valide en pantalla, una caja de abonado se comporta igual que
			// antes (CLAUDE.md §3 y §4.7). Desde aquí se ve de verdad, con el
			// token real y contra el panel del site, que es lo que hace falta
			// para juzgarla — una pantalla con datos inventados no dice si los
			// nombres caben ni si el foco se sigue a tres metros.
			Row(label = "Ver «¿Quién está viendo?»", value = resumenPerfiles) {
				alcance.launch {
					val r = LiveTvCatalog.of(context).cargarPerfiles()
					val recibida = r.lista
					perfiles = recibida
					resumenPerfiles = if (recibida != null) {
						"${recibida.perfiles.size} perfiles"
					} else {
						"${r.acceso.name.lowercase()} (${r.codigo ?: "sin respuesta"})"
					}
					if (recibida == null) {
						Toast.makeText(context, resumenPerfiles, Toast.LENGTH_LONG).show()
					}
				}
			}
		}

		item {
			// **Esto sí se prueba de punta a punta sin tocar la puerta del VOD**:
			// `/v1/perfiles/adultos/desbloquear` sólo lleva el PIN, sin Quick
			// Connect y sin cambiar de sesión (§7). Es el camino por el que se
			// puede ver en una tele qué contesta el panel a un PIN equivocado.
			Row(label = "Desbloquear adultos (pide PIN)", value = resumenAdultos) {
				errorDePin = null
				pinBloqueado = false
				pidiendoPin = PeticionDePin(
					titulo = context.getString(R.string.livetv_pin_titulo_adultos),
					exito = context.getString(R.string.livetv_adultos_desbloqueado),
					enviar = { pin -> LiveTvCatalog.of(context).desbloquearAdultos(pin) },
				)
			}
		}
		item {
			Row(label = "Bloquear adultos", value = "") {
				alcance.launch {
					val r = LiveTvCatalog.of(context).bloquearAdultos()
					resumenAdultos = "${r.acceso.name.lowercase()} (${r.codigo ?: "sin respuesta"})"
					Toast.makeText(
						context,
						if (r.acceso == AccesoAPerfiles.OK) {
							context.getString(R.string.livetv_adultos_bloqueado)
						} else {
							resumenAdultos
						},
						Toast.LENGTH_LONG,
					).show()
				}
			}
		}

		item { Header("Diagnóstico") }
		item {
			Row(
				label = "Overlay  (oculto → compacto → completo)",
				value = dev.describeOverlay(),
				changed = dev.overlayMode != DevOptions.OVERLAY_OCULTO,
			) { change { dev.siguienteOverlay() } }
		}
		item {
			// Antes de volcar, para que el archivo contenga solo la observación
			// que interesa y no lo que se acumuló cambiando de canal.
			Row(label = "Limpiar el log y empezar de cero", value = "${LiveLog.snapshot().size} entradas") {
				// Por `change` para que el contador de las dos filas se rehaga.
				change { LiveLog.clear() }
				Toast.makeText(context, "Log limpio", Toast.LENGTH_SHORT).show()
			}
		}
		item {
			Row(label = "Volcar el log ahora a Descargas", value = "${LiveLog.snapshot().size} entradas") {
				val destino = LiveLog.export(context)
				Toast.makeText(context, destino, Toast.LENGTH_LONG).show()
			}
		}
		item {
			Info("Se vuelca por sí solo en cuanto ocurre un error, sin pulsar nada.")
		}
		item {
			val volcados = remember(tick) { LiveLog.exportedFiles(context) }
			Info(
				if (volcados.isEmpty()) "en Descargas: todavía ninguno"
				else "en Descargas: ${volcados.size} · último ${volcados.first()}"
			)
		}

		item { Header("Degradación — simular cajas peores") }
		item {
			Row(
				label = "Forzar video por software",
				value = if (dev.forceSoftwareVideo) "SÍ" else "no",
				changed = dev.forceSoftwareVideo,
			) { change { dev.forceSoftwareVideo = !dev.forceSoftwareVideo } }
		}

		item {
			Row(
				label = "Umbral de playlist detenido",
				value = if (dev.playlistStuckMedia3Default) "3.5 (Media3)" else "10 (nuestro)",
				changed = dev.playlistStuckMedia3Default,
			) { change { dev.playlistStuckMedia3Default = !dev.playlistStuckMedia3Default } }
		}
		item {
			Info("Con 3.5 el error salta a los ~14 s, antes de que Flussonic reconstruya el playlist (~15 s).")
		}

		item {
			Row(
				label = "Volver al borde de emisión al derivar",
				value = if (dev.liveEdgeResyncDisabled) "desactivado" else "activo",
				changed = dev.liveEdgeResyncDisabled,
			) { change { dev.liveEdgeResyncDisabled = !dev.liveEdgeResyncDisabled } }
		}
		item {
			Info("Sin esto, cada corte de red deja el canal más atrás hasta salirse de la ventana.")
		}

		item {
			Row(
				label = "Reproducción tunneled",
				value = (if (dev.tunnelingEnabled) "ACTIVA" else "APAGADA") +
					"  (${dev.procedenciaDe(DevOptions.K_TUNNELING)})",
				changed = dev.procedenciaDe(DevOptions.K_TUNNELING) == "menú",
			) { change { dev.tunnelingEnabled = !dev.tunnelingEnabled } }
		}
		item {
			Info("El camino que usan las apps nativas de TV. Su fallo da pantalla negra sin aviso.")
		}

		item {
			Row(
				label = "Rescate: apagar tunneled si no da imagen",
				value = if (dev.rescateTunneledEnabled) "ACTIVO" else "apagado (fábrica)",
				changed = dev.rescateTunneledEnabled,
			) { change { dev.rescateTunneledEnabled = !dev.rescateTunneledEnabled } }
		}
		item {
			Info("Reproduciendo, con la posición avanzando y sin primer fotograma a los 8 s: se apaga el tunneled y se rehace. Pendiente de validación.")
		}

		item {
			Row(
				label = "Preferir CMAF/fMP4 del canal",
				value = if (dev.cmafPreferidoEnabled) "ACTIVO" else "apagado (fábrica)",
				changed = dev.cmafPreferidoEnabled,
			) { change { dev.cmafPreferidoEnabled = !dev.cmafPreferidoEnabled } }
		}
		item {
			Info("Solo afecta a canales cuyo config.json trae «cmafUrl»; el resto sigue en TS. Medido el 19-dic en esta caja contra Kabecera: primer fotograma en 0,8 s contra 1,25, y dos pistas de audio en vez de una. Si el contenedor falla por formato, el motor vuelve solo al TS y lo registra como «cmaf.descartado»; un error de red no cuenta. Mira que no se quede en negro. Pendiente de validación.")
		}

		item {
			Row(
				label = "Barra del canal a los 5 s",
				value = if (dev.barraCortaEnabled) "5 s (fábrica)" else "APAGADO: 6 s",
				changed = !dev.barraCortaEnabled,
			) { change { dev.barraCortaEnabled = !dev.barraCortaEnabled } }
		}
		item {
			Info("El valor acordado para las cuatro apps (diseno/tokens.json), validado en pantalla por Edgar el 21-dic con el menú de audio abierto: «5 s alcanza». Apagarlo devuelve esta caja a los 6 s de antes, que es para lo que se queda: si en algún modelo no diera tiempo a leer el menú de audio, se apaga aquí sin esperar otra versión.")
		}

		item {
			Row(
				label = "ABR afinado para directo",
				value = if (dev.abrAfinadoEnabled) "ACTIVO" else "apagado (fábrica)",
				changed = dev.abrAfinadoEnabled,
			) { change { dev.abrAfinadoEnabled = !dev.abrAfinadoEnabled } }
		}
		item {
			Info("Solo afecta a canales cuyo master declara varias calidades. Apagado usa los valores de Media3, pensados para VOD: en directo el freno de subida queda justo encima del buffer y la calidad oscila. Activo baja ese freno y deja de descartar el 30 % del ancho de banda medido. Mira que la imagen no se quede negra al cambiar de resolución. Pendiente de validación.")
		}

		item {
			Row(
				label = "Mandar Authorization al servidor de canales",
				value = when (dev.modoDeSesion) {
					ModoDeSesion.AUTOMATICO -> "lo que diga el site (fábrica)"
					ModoDeSesion.SIEMPRE -> "SIEMPRE"
					ModoDeSesion.NUNCA -> "NUNCA"
				},
				changed = dev.modoDeSesion != ModoDeSesion.AUTOMATICO,
			) {
				change {
					dev.modoDeSesion = when (dev.modoDeSesion) {
						ModoDeSesion.AUTOMATICO -> ModoDeSesion.SIEMPRE
						ModoDeSesion.SIEMPRE -> ModoDeSesion.NUNCA
						ModoDeSesion.NUNCA -> ModoDeSesion.AUTOMATICO
					}
				}
			}
		}
		item {
			Info("Pide el config.json con la sesion del abonado, para que el site devuelva los canales de ESTE abonado y sus perfiles. De fabrica lo decide el site con su campo listaPorAbonado: ya no hay que encender nada caja por caja. SIEMPRE y NUNCA son para probar. Cuidado con SIEMPRE en un site cuyo panel no este configurado: contesta 401 y eso manda a «activa tu television otra vez». Un 403 enseña «servicio suspendido» y un 503 no hace nada. Las peliculas no se cierran en ningun caso.")
		}
		item {
			Row(
				label = "Zapear desde las pantallas de aviso",
				value = if (dev.zapeoEnAvisoEnabled) "ACTIVO" else "apagado (pendiente 82)",
				changed = dev.procedenciaDe(DevOptions.K_ZAPEO_AVISO) == "menú",
			) { change { dev.zapeoEnAvisoEnabled = !dev.zapeoEnAvisoEnabled } }
		}
		item {
			Info("Con un canal caído en pantalla, ▲▼ siguen cambiando de canal. Apagado, solo se sale con ATRÁS: es el pendiente 82 tal como se midió.")
		}

		item {
			Row(
				label = "Vigilar la suspensión del abonado",
				value = if (dev.vigilarSuspensionEnabled) "ACTIVO" else "apagado",
				changed = dev.procedenciaDe(DevOptions.K_VIGILAR_SUSPENSION) == "menú",
			) { change { dev.vigilarSuspensionEnabled = !dev.vigilarSuspensionEnabled } }
		}
		item {
			Info(
				"Pregunta al Jellyfin del ISP cada 15 min si el contrato sigue vivo. " +
					"Con un 403 la sección se cierra con la pantalla de suspendido, y lo que " +
					"se está viendo no se corta: el aviso sale sobre el vídeo y la pantalla " +
					"aparece al cambiar de canal o volver a la guía. Un «no contesta» nunca " +
					"cierra nada."
			)
		}

		item {
			Row(
				label = "Fingir abonado suspendido",
				value = when (dev.simularSuspension) {
					1 -> "YA"
					2 -> "EN 45 s"
					else -> "no"
				},
				changed = dev.simularSuspension > 0,
			) {
				change {
					dev.simularSuspension = (dev.simularSuspension + 1) % 3
					dev.simularSuspensionDesdeMs = System.currentTimeMillis()
				}
			}
		}
		item {
			Info("Enseña las dos pantallas del pendiente 84 sin suspender a nadie de verdad. «YA»: la guía sale cerrada. «EN 45 s»: da tiempo a entrar a un canal y ver lo que pasa con la imagen en marcha — el aviso sale encima del vídeo, no se corta nada, y la primera tecla devuelve a la guía.")
		}

		item {
			Row(
				label = "Fingir tunneled sin imagen",
				value = if (dev.simularTunneledSinImagen) "FINGIENDO" else "no",
				changed = dev.simularTunneledSinImagen,
			) { change { dev.simularTunneledSinImagen = !dev.simularTunneledSinImagen } }
		}
		item {
			Info("Para ver el rescate en una caja que sí da imagen. Hay que tener el rescate activo.")
		}

		item {
			Row(
				label = "Búsqueda amplia de timestamps TS",
				value = "${dev.timestampSearchPackets} paquetes",
				changed = dev.wideTimestampSearch,
			) { change { dev.wideTimestampSearch = !dev.wideTimestampSearch } }
		}
		item {
			Info("Si el extractor no halla referencias temporales, nunca reporta formato de vídeo.")
		}

		item {
			Row(
				label = "Vigilante de recuperación",
				value = if (dev.watchdogDisabled) "APAGADO" else "activo (fábrica)",
				changed = dev.watchdogDisabled,
			) { change { dev.watchdogDisabled = !dev.watchdogDisabled } }
		}
		item {
			Info("Apagarlo reproduce el fallo del 30-sep: congelado indefinidamente con el buffer lleno.")
		}

		item {
			Row(
				label = "Idioma de audio del config.json",
				value = if (dev.audioDefaultEnabled) "se aplica (fábrica)" else "NO SE APLICA",
				changed = !dev.audioDefaultEnabled,
			) { change { dev.audioDefaultEnabled = !dev.audioDefaultEnabled } }
		}
		item {
			Info("Apagarlo reproduce el comportamiento anterior: arranca la pista que elija Media3, no la que pide el config.json.")
		}

		item {
			Row(
				label = "Dimensionar la superficie (respeta el SAR)",
				value = if (dev.superficieDimensionada) "dimensionada (fábrica)" else "A PANTALLA COMPLETA",
				changed = !dev.superficieDimensionada,
			) { change { dev.superficieDimensionada = !dev.superficieDimensionada } }
		}
		item {
			Info("Apagarlo vuelve al comportamiento anterior: la superficie llena la pantalla y el códec estira el vídeo hasta ella, así que un canal 4:3 sale deformado.")
		}
		item {
			Row(
				label = "Entregar la superficie solo al cambiar",
				value = if (dev.attachSoloAlCambiar) "solo al cambiar (fábrica)" else "EN CADA RECOMPOSICIÓN",
				changed = !dev.attachSoloAlCambiar,
			) { change { dev.attachSoloAlCambiar = !dev.attachSoloAlCambiar } }
		}
		item {
			Info("Apagarlo vuelve al comportamiento anterior: 2 entregas por segundo, que dan la vuelta al logcat en menos de un minuto.")
		}

		item {
			Row(
				label = "Forzar desentrelazado",
				value = if (dev.forzarDesentrelazado) "FORZADO" else "lo dice el config.json",
				changed = dev.forzarDesentrelazado,
			) { change { dev.forzarDesentrelazado = !dev.forzarDesentrelazado } }
		}
		item {
			Info("Para MPEG-2 Flussonic no sabe si va entrelazado y el canal se publica como progresivo. Sin esto, libVLC decodifica pero no desentrelaza.")
		}

		item {
			Row(
				label = "Volver al borde calculando la posición",
				value = if (dev.resyncCalculando) "sí (fábrica)" else "NO, COMO ANTES",
				changed = !dev.resyncCalculando,
			) { change { dev.resyncCalculando = !dev.resyncCalculando } }
		}
		item {
			Info("La vuelta al borde usaba la «posición por defecto» del reproductor y medido una noche entera no devolvía al directo: 547 saltos y el offset seguía en 37 s. Ahora salta a ventana menos retraso objetivo, y medido de día eso bajó a 9 saltos en 3,4 h con el directo en 17-19 s. Apagarlo vuelve al comportamiento anterior.")
		}

		item {
			Row(
				label = "Volver al borde solo si el salto adelanta",
				value = if (dev.resyncSoloSiAdelanta) "ON (refutado)" else "off (fábrica)",
				changed = dev.resyncSoloSiAdelanta,
			) { change { dev.resyncSoloSiAdelanta = !dev.resyncSoloSiAdelanta } }
		}
		item {
			Row(
				label = "Alejar del borde si el buffer no aguanta",
				value = if (dev.resyncPorMargen) "sí (fábrica)" else "NO, COMO ANTES",
				changed = !dev.resyncPorMargen,
			) { change { dev.resyncPorMargen = !dev.resyncPorMargen } }
		}
		item {
			Row(
				label = "Vigilante: saltar al destino calculado",
				value = if (dev.vigilanteDestinoCalculado) "SÍ, EXPERIMENTO" else "no (fábrica)",
				changed = dev.vigilanteDestinoCalculado,
			) { change { dev.vigilanteDestinoCalculado = !dev.vigilanteDestinoCalculado } }
		}
		item {
			Info("Pendiente 77. El escalón 1 del vigilante usa seekToDefaultPosition(), y medido sobre 42 incidentes de un remojo de 36,1 h deja el buffer en 9,4 s de mediana donde los otros dos saltos lo dejan en 13,2 y 15,0 — y la meseta decide cuánto aguanta la sesión: 18,6 s de directo dieron 4 h 07 sin un corte y 8,5 s murieron en 26 segundos. El motivo está leído en la fuente de Media3: la posición por defecto se calcula restando «ahora − fin del playlist», y eso es grande justo cuando este escalón actúa. Encendido, salta al mismo destino que los otros dos. Sale «vigilante.saltaAlBorde via=calculado» en el log, y la comparación se lee con herramientas/analizar-log.py. Lo que esto NO dice es que el escalón 1 falle: recuperó 30 de 30 veces.")
		}

		item {
			Info("Cuando el origen deja de publicar, el reproductor se queda a 1,5 s del final de los datos y entra en un bucle de un corte cada tres segundos: 25 de los 35 cortes de la sesión del 10-oct. El latido lo detecta en 8 s y mueve la posición hacia atrás. Medido en 7 h 22 el 11-oct: 6 cortes contra 35, y 0,26 % de imagen parada contra 0,88. Lo que compra no es rellenar el buffer en el acto —medido, no lo rellena— sino dejar la posición lejos del borde durante horas: el tramo que salio de un salto dio 4 h 07 sin un corte. Sale «offset.margenCorto» en el log. Apagarlo vuelve al comportamiento anterior.")
		}

		item {
			Info("REFUTADO el 11-oct: déjalo apagado. Se puso creyendo que un salto que se aleja del directo era un corte desperdiciado, y medido en pantalla es lo contrario: ese salto deja la posición 9 s más adentro del buffer y es la única cura cuando el origen publica más despacio que el reloj. Encenderlo costó 12 cortes en 33 s donde el comportamiento de fábrica costaba 1. Se conserva solo para reproducir la medición.")
		}

		item {
			Row(
				label = "Preparar tras tener la superficie",
				value = if (dev.prepararConSuperficie) "sí (fábrica)" else "NO, COMO ANTES",
				changed = !dev.prepararConSuperficie,
			) { change { dev.prepararConSuperficie = !dev.prepararConSuperficie } }
		}
		item {
			Info("Apagarlo vuelve al comportamiento anterior: preparar antes de tener la superficie y aceptarla en caliente, que lanzaba una aserción de Media3 en 9 de cada 11 sintonías y obligaba a preparar otra vez. No cambia el tiempo del primer fotograma.")
		}

		item {
			Row(
				label = "Simular VPU que no desentrelaza",
				value = if (dev.simularVpuSinDeint) "SIMULADO" else "lo dice el config.json",
				changed = dev.simularVpuSinDeint,
			) { change { dev.simularVpuSinDeint = !dev.simularVpuSinDeint } }
		}
		item {
			Info("Hace creer al motor que el chip de esta caja no desentrelaza. Con el canal marcado entrelazado, la cascada lo manda a libVLC por software. Es la única forma de probar aquí lo que en un site publica el config.json por modelo.")
		}

		item { Header("Flags del extractor TS  (fase M4)") }
		item {
			Row(
				label = "FLAG_DETECT_ACCESS_UNITS",
				value = if (dev.tsDetectAccessUnits) "ON" else "off",
				changed = dev.tsDetectAccessUnits,
			) { change { dev.tsDetectAccessUnits = !dev.tsDetectAccessUnits } }
		}
		item {
			Row(
				label = "FLAG_ALLOW_NON_IDR_KEYFRAMES",
				value = (if (dev.tsAllowNonIdrKeyframes) "ON" else "APAGADO") +
					"  (${dev.procedenciaDe(DevOptions.K_TS_NONIDR)})",
				changed = dev.procedenciaDe(DevOptions.K_TS_NONIDR) == "menú",
			) { change { dev.tsAllowNonIdrKeyframes = !dev.tsAllowNonIdrKeyframes } }
		}

		item { Header("Sintonía en caliente") }
		item {
			val v = dev.targetOffsetOverrideMs
			Row(
				label = "targetOffsetMs",
				value = v?.let { "$it ms" } ?: "el del canal",
				changed = v != null,
			) { change { dev.targetOffsetOverrideMs = nextOffset(v) } }
		}
		item {
			Info("Por encima de la mitad de la ventana provoca BEHIND_LIVE_WINDOW a voluntad.")
		}
		item {
			val v = dev.minBufferOverrideMs
			Row(label = "minBufferMs", value = v?.let { "$it ms" } ?: "5000 (fábrica)", changed = v != null) {
				change { dev.minBufferOverrideMs = nextBuffer(v) }
			}
		}

		item { Header("Registro de sites") }
		item {
			Row(
				label = "Olvidar la autorización guardada",
				value = "y volver a preguntar",
			) {
				change {
					val n = RegistryRepository(context).olvidar()
					Toast.makeText(context, "Olvidadas: $n", Toast.LENGTH_SHORT).show()
				}
			}
		}
		item {
			Info("Un técnico que acaba de dar de alta un site no tiene por qué esperar a que caduque.")
		}

		item {
			Row(
				label = "Fingir que el registro deniega",
				value = when (dev.simularDenegacion) {
					1 -> "TEXTO GENÉRICO"
					2 -> "TEXTO DE CADUCADA"
					else -> "no"
				},
				changed = dev.simularDenegacion > 0,
			) { change { dev.simularDenegacion = (dev.simularDenegacion + 1) % 3 } }
		}
		item {
			Info("Enseña la sección cerrada sin levantar un registro que deniegue. Dos textos porque lo que hay que mirar es la maquetación: el de caducada son dos frases largas. Volver a la sección y salir para que se note.")
		}

		item {
			Row(
				label = "Olvidar el diagnóstico acumulado",
				value = "para medir desde cero",
			) {
				change {
					Diagnostico.of(context).olvidar()
					Toast.makeText(context, "Diagnóstico a cero", Toast.LENGTH_SHORT).show()
				}
			}
		}
		item {
			Info("Se acumula desde la instalación y viaja con la consulta al registro. No lleva historial de lo visto.")
		}

		item { Header("Interfaz — borrador, sin validar en pantalla") }
		item {
			Row(
				label = "Pantalla G1 de TV en vivo",
				value = if (dev.pantallaG1Enabled) "ACTIVA" else "apagada (fábrica)",
				changed = dev.pantallaG1Enabled,
			) { change { dev.pantallaG1Enabled = !dev.pantallaG1Enabled } }
		}
		item {
			Info(
				"Grupos arriba, lista a dos columnas, reproductor chico y la guía del canal. " +
					"Apagada queda la rejilla de siempre, que es la validada.",
			)
		}
		item {
			Info(
				"El reproductor de la esquina sintoniza cuando el foco se queda quieto " +
					"${LiveTuning.G1_REPOSO_MS} ms. Lo que cuesta recorrer la lista con él " +
					"encendido no está medido en una caja real.",
				warn = true,
			)
		}

		item { Header("Restablecer") }
		item {
			Row(label = "Todo a valores de fábrica", value = "") { change { dev.resetAll() } }
		}

		item { Header("Vetar decoders por nombre") }
		item {
			Row(
				label = if (verDecoders) "Ocultar la lista" else "Mostrar los ${videoDecoders.size} decoders de video",
				value = if (dev.vetoedDecoders.isEmpty()) "" else "${dev.vetoedDecoders.size} vetados",
				changed = dev.vetoedDecoders.isNotEmpty(),
			) { verDecoders = !verDecoders }
		}
		if (verDecoders) {
			item { Info("El de MPEG-2 es el que ejercita el camino de respaldo.") }
			items(videoDecoders, key = { it.name }) { d ->
				// Un veto del servidor no se puede quitar desde aquí: es
				// conocimiento de un modelo entero, y si hay que volver a
				// probar ese decoder se quita del `config.json`, que es donde
				// se escribió. Enseñarlo aparte importa — «VETADO» y «lo veta
				// el servidor» se arreglan en sitios distintos.
				val delServidor = dev.ajustesDelServidor?.blockedDecoders.orEmpty()
					.any { it.equals(d.name, ignoreCase = true) }
				Row(
					label = "${if (d.hardware) "HW" else "SW"}  ${d.name}",
					value = when {
						delServidor -> "VETADO POR EL SERVIDOR"
						dev.isVetoed(d.name) -> "VETADO"
						else -> "activo"
					},
					changed = delServidor || dev.isVetoed(d.name),
				) {
					if (delServidor) return@Row
					change { if (dev.isVetoed(d.name)) dev.unveto(d.name) else dev.veto(d.name) }
				}
			}
		}
	}
}

/** Barrido de valores útiles, incluido uno absurdo para forzar el fallo. */
private fun nextOffset(current: Long?): Long? = when (current) {
	null -> 4_000L
	4_000L -> 8_000L
	8_000L -> 12_000L
	12_000L -> 20_000L
	20_000L -> 60_000L
	else -> null
}

private fun nextBuffer(current: Int?): Int? = when (current) {
	null -> 2_000
	2_000 -> 5_000
	// 8 000 y 10 000 añadidos el 09-oct. El barrido saltaba de 5 000 a 30 000 y
	// dejaba sin probar justo el tramo que importa: medido ese día, el cliente
	// se asienta ~10,3 s por detrás del directo en una ventana de 30-38 s, así
	// que por delante de su posición hay ~10 s de material publicado. Pedir
	// 5 000 deja el buffer oscilando entre 3 y 5; pedir 30 000 no cabe. Entre
	// los dos nunca se midió nada.
	5_000 -> 8_000
	8_000 -> 10_000
	10_000 -> 30_000
	else -> null
}

@Composable
private fun Header(text: String) = Text(
	text = text,
	fontWeight = FontWeight.Bold,
	modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
)

@Composable
private fun Info(text: String, warn: Boolean = false) = Text(
	text = text,
	fontSize = 13.sp,
	fontFamily = FontFamily.Monospace,
	fontWeight = if (warn) FontWeight.Bold else FontWeight.Normal,
)

@Composable
private fun Row(
	label: String,
	value: String,
	changed: Boolean = false,
	onClick: () -> Unit,
) {
	Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
		Text(
			text = if (value.isEmpty()) label else "${label.padEnd(44)} $value",
			fontFamily = FontFamily.Monospace,
			fontSize = 13.sp,
			fontWeight = if (changed) FontWeight.Bold else FontWeight.Normal,
		)
	}
}
