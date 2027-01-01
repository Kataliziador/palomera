package org.jellyfin.androidtv.ui.livetv

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import kotlinx.coroutines.delay
import org.jellyfin.livetv.config.PantallaDeAcceso
import org.jellyfin.livetv.config.pantallaPara
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.R
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.ShapeDefaults
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.shared.toolbar.MainToolbar
import org.jellyfin.androidtv.ui.shared.toolbar.MainToolbarActiveButton
import org.jellyfin.livetv.config.Acceso
import org.jellyfin.livetv.config.ConfigOrigin
import org.jellyfin.livetv.diagnostics.DevOptions
import org.jellyfin.livetv.epg.FranjaEpg
import org.jellyfin.livetv.source.ChannelProfile
import org.jellyfin.livetv.source.ChannelSearch
import org.koin.android.ext.android.inject

/**
 * La sección de canales en vivo, reescrita desde cero.
 *
 * Reemplaza la sección LiveTV de Jellyfin (`CLAUDE.md` §4, regla 5): esta se
 * alimenta del servidor de configuración propio y de Flussonic, no del servidor
 * Jellyfin.
 *
 * Queda **detrás del inicio de sesión**, como Inicio y Buscar (`CLAUDE.md` §6).
 * Los canales en sí no piden credenciales; lo que la sesión controla es quién
 * llega a la sección.
 *
 * Usa `JellyfinTheme` y los componentes de `ui/base/` a propósito: Inicio,
 * Buscar y TV en vivo tienen que verse como una sola aplicación.
 *
 * **M0:** una fila plana con los canales de prueba de `BuildConfig`. La lista
 * real —grupos, favoritos, último canal, entrada por número y búsqueda, pensada
 * para ~120 canales— es B2.
 */
class LiveTvFragment : Fragment() {
	private val navigationRepository by inject<NavigationRepository>()

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	) = content {
		JellyfinTheme {
			// Entrar y salir de la sección no puede convertirse en una descarga
			// por visita, pero **tampoco puede ser una sola por proceso**: una
			// caja de salón tiene la app abierta días, y lo que el operador
			// publique tiene que llegarle sin que nadie reinicie nada.
			val catalogoFuente = remember { LiveTvCatalog.of(requireContext()) }
			val catalogo by remember { catalogoFuente.also { it.refreshSiHaceFalta() }.state }
				.collectAsState()

			// Y mientras la sección está abierta, se vuelve a mirar cada tanto.
			// Quien deja la guía puesta es justo quien no va a reiniciar.
			LaunchedEffect(catalogoFuente) {
				while (true) {
					delay(LiveTuning.CONFIG_REFRESH_INTERVAL_MS)
					catalogoFuente.refreshSiHaceFalta()
				}
			}

			// Si el contrato del abonado sigue vivo (pendiente 84). Se mira al
			// entrar y cada cuarto de hora: una caja de salón pasa días sin
			// reiniciarse, y hasta ahora el corte esperaba al siguiente
			// arranque. Ver [LiveTvSuspension].
			val vigilante = remember { LiveTvSuspension.of(requireContext()) }
			val suspendido by vigilante.suspendido.collectAsState()
			LaunchedEffect(vigilante) {
				while (true) {
					vigilante.comprobarSiHaceFalta()
					delay(LiveTuning.VIGILAR_SUSPENSION_REINTENTO_MS)
				}
			}

			Column(modifier = Modifier.fillMaxSize()) {
				// **La barra se queda también con la sección cerrada**, y es
				// deliberado: sin ella el abonado se queda mirando un mensaje
				// sin ninguna salida a la vista. Es lo único que le dice que
				// Inicio sigue ahí, que es justo lo que el texto promete.
				MainToolbar(MainToolbarActiveButton.LiveTv)

				// **El veredicto del servidor de canales manda sobre el del
				// Jellyfin**, y no al revés: el 403 de Jellyfin dice que el
				// contrato está suspendido, pero el 401 del servidor de canales
				// dice algo más concreto —esta caja perdió el permiso— y manda
				// a una acción distinta. Con el interruptor apagado, que es el
				// valor de fábrica, esto siempre vale `OK` y no cambia nada.
				val accesoAlConfig by catalogoFuente.acceso.collectAsState()

				// La decisión está en `pantallaPara`, en el módulo y con pruebas:
				// aquí sólo se pinta lo que decidió. Escrita en línea se probaba
				// a sí misma, que es como estuvo un rato.
				val pantalla = pantallaPara(accesoAlConfig)

				if (pantalla == PantallaDeAcceso.REACTIVAR) {
					// **No se cierra la sesión de Jellyfin.** El 401 dice que
					// no vale para los canales; no dice nada del catálogo que
					// Katalog sirve, y cerrarla apagaría también las películas
					// — lo que §6 prohíbe hacerle a un ISP entero por un fallo
					// de un servicio nuestro.
					PantallaSuspendido(
						titulo = stringResource(R.string.livetv_acceso_reactivar_titulo),
						mensaje = stringResource(R.string.livetv_acceso_reactivar_mensaje),
					)
				} else if (suspendido || pantalla == PantallaDeAcceso.SUSPENDIDO) {
					// Nada de canales detrás: la sección no está «con un
					// aviso», está cerrada. Lo demás ni se compone, así que
					// tampoco sigue pidiendo catálogo ni guía.
					PantallaSuspendido()
				} else {
					ChannelRow(
						catalog = catalogo,
						onChannelClick = { channel ->
							navigationRepository.navigate(Destinations.liveTvPlayer(channel.id))
						},
						onDiagnosticsClick = {
							navigationRepository.navigate(Destinations.liveTvDevMenu)
						},
					)
				}
			}
		}
	}
}

@Composable
private fun ChannelRow(
	catalog: LiveCatalog,
	onChannelClick: (ChannelProfile) -> Unit,
	onDiagnosticsClick: () -> Unit,
) {
	// El foco inicial lo pide la guía, que es quien sabe cuándo existe la
	// tarjeta a la que debe ir (ver `LiveTvChannelGrid`).
	//
	// Las medidas automáticas por `adb` entran a la sección con un toque, que
	// no recorre el mismo camino de foco que el mando: **confirmar siempre con
	// el control**.
	val context = LocalContext.current

	// A qué canal mirar al entrar: lo último que vio esta persona, lo que el
	// ISP puso por defecto, y si no, el primero. Con ~120 canales, volver a la
	// sección y tener que buscar otra vez el canal de siempre es la diferencia
	// entre una guía usable y una lista.
	val ultimo = remember { LiveTvUltimoCanal.of(context) }
	val idInicial = remember(catalog.channels, catalog.defaultChannel) {
		ultimo.inicial(catalog.channels.map { it.id }, catalog.defaultChannel)
	}
	val dev = remember { DevOptions.of(context) }
	val revision by dev.revision.collectAsState()
	val degradada = remember(revision) { dev.isDegraded }
	val degradacion = remember(revision) { dev.describe() }

	val favoritos = remember { LiveTvFavorites.of(context) }
	val favoritosIds by favoritos.ids.collectAsState()

	// --- Programación -------------------------------------------------------
	//
	// La guía se recoge **suelta**, no dentro del catálogo, y por el mismo
	// motivo que explica `LiveTvCatalog`: reemitir el catálogo rehace las
	// tarjetas y el foco salta. Aquí solo alimenta texto y una línea de
	// progreso, así que puede cambiar sin tocar la lista.
	val fuente = remember { LiveTvCatalog.of(context) }
	val epg by fuente.guia.collectAsState()

	// El reloj de la sección. Mueve el progreso de las fichas y los minutos que
	// quedan. Medio minuto, por lo que explica [GUIDE_CLOCK_REFRESH_MS].
	var ahoraMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
	LaunchedEffect(Unit) {
		while (true) {
			delay(GUIDE_CLOCK_REFRESH_MS)
			ahoraMs = System.currentTimeMillis()
		}
	}

	// Releer la guía es un efecto, no parte de componer. Cada minuto, y la
	// llamada no hace nada si la ventana guardada ya cubre el presente: lo que
	// se vigila es salirse de ella, que es cosa de horas. Quien deja la sección
	// abierta toda la tarde es justo quien se saldría.
	LaunchedEffect(ahoraMs / 60_000) { fuente.guiaSiHaceFalta(ahoraMs) }

	// El canal que tiene el foco, para la línea de programación. Arranca en el
	// que va a recibirlo, o la línea saldría vacía hasta la primera flecha.
	var enfocado by remember(idInicial, catalog.channels) {
		mutableStateOf(catalog.channels.firstOrNull { it.id == idInicial })
	}

	val guia = remember(catalog, favoritosIds) {
		agruparCanales(catalog.channels, catalog.groups, favoritosIds)
	}

	// --- Búsqueda -----------------------------------------------------------
	//
	// Con ~120 canales el número sirve a quien ya se lo sabe; el resto busca
	// por el nombre. Y busca por **cómo llama al canal**, que es para lo que
	// están los `aliases` del `config.json`.
	//
	// Mientras hay consulta, la guía entera se sustituye por una sola fila de
	// resultados: ver los grupos vacíos debajo haría parecer que la búsqueda
	// no filtró nada.
	var buscando by remember { mutableStateOf(false) }
	var consulta by remember { mutableStateOf("") }
	// Sube cuando el abonado pulsa ABAJO en el campo: es la señal de que ahora
	// sí quiere el foco en los resultados.
	var bajarAResultados by remember { mutableIntStateOf(0) }

	val resultados = remember(catalog.channels, consulta) {
		if (consulta.isBlank()) emptyList() else ChannelSearch.buscar(catalog.channels, consulta)
	}
	val secciones = when {
		!buscando || consulta.isBlank() -> guia
		resultados.isEmpty() -> emptyList()
		else -> listOf(ChannelSection("__busqueda", "Resultados", resultados))
	}

	// El destino de ABAJO desde la cabecera. Se ata a la guía más abajo.
	val focoGuia = remember { FocusRequester() }
	val focoBuscar = remember { FocusRequester() }
	val focoCampo = remember { FocusRequester() }
	val hayGuia = catalog.acceso !is Acceso.Denegado && secciones.isNotEmpty()

	fun cerrarBusqueda() {
		buscando = false
		consulta = ""
		bajarAResultados = 0
	}

	// ATRÁS desde los resultados vuelve a la guía, no sale de la sección.
	//
	// El campo de texto ya trata ATRÁS por su cuenta —primero baja el teclado—,
	// pero en cuanto el foco está en una tarjeta de resultados ese camino no
	// existe. Sin esto, la tecla obvia echa al abonado de TV en vivo entera.
	BackHandler(enabled = buscando) { cerrarBusqueda() }

	// --- Marcado por número -------------------------------------------------
	//
	// Con ~120 canales nadie navega con flechas hasta el 87: teclea 8 y 7. Los
	// dígitos se acumulan y, tras una pausa, se sintoniza. La pausa es lo que
	// permite marcar números de dos y tres cifras sin pedir confirmación.
	var digitos by remember { mutableStateOf("") }
	val marcado = remember(digitos, catalog) {
		digitos.toIntOrNull()?.let { n -> catalog.channels.firstOrNull { it.number == n } }
	}

	LaunchedEffect(digitos) {
		if (digitos.isEmpty()) return@LaunchedEffect
		delay(NUMBER_ENTRY_TIMEOUT_MS)
		val destino = marcado
		digitos = ""
		if (destino != null) onChannelClick(destino)
	}

	Box(modifier = Modifier.fillMaxSize()) {
		Column(
			modifier = Modifier
				// **Arriba, cero, y no es un descuido.** La barra principal ocupa
				// 95 dp pero su tinta acaba en el 67 (medido en el emulador el
				// 21-oct): el aire ya está puesto, son 28 dp, y cada dp que
				// añadíamos aquí se sumaba a ese hueco en vez de separar nada.
				// Eran 24, y con ellos la primera tarjeta caía en el dp 264 de
				// 540.
				//
				// Abajo, cero también: el relleno inferior recortaba la lista
				// por el único lado por el que una lista puede recortarse sin
				// que estorbe.
				.padding(start = 48.dp, end = 48.dp)
				.focusGroup()
				.onKeyEvent { evento ->
					if (evento.type != KeyEventType.KeyDown) return@onKeyEvent false
					// Mientras se busca, los dígitos son texto, no un canal.
					if (buscando) return@onKeyEvent false
					// Y con la sección cerrada no hay canal que marcar.
					if (catalog.acceso is Acceso.Denegado) return@onKeyEvent false
					val digito = digitoDe(evento.key) ?: return@onKeyEvent false
					// Se acota a cuatro cifras: más no existe en ningún lineup y
					// evita que una pulsación pegada del mando acumule sin fin.
					if (digitos.length < MAX_DIGITOS_DE_CANAL) digitos += digito
					true
				}
		) {
			// La cabecera: marca a la izquierda, estado a la derecha.
			//
			// Antes todo se apilaba —marca, aviso, degradación y un botón de
			// Diagnóstico del tamaño de una tarjeta— y empujaba los canales
			// media pantalla hacia abajo. **Lo que la gente viene a ver son los
			// canales**, así que el resto se aparta a una sola línea.
			// **ABAJO desde la cabecera vuelve a la guía, y hay que decirlo a
			// mano.** La búsqueda de foco de Compose es geométrica, y los
			// botones de la cabecera están a la derecha del todo, más allá de
			// donde acaba la fila de tarjetas más ancha: debajo de ellos no hay
			// nada que encontrar. El resultado era un atasco — se subía a
			// «Diagnóstico» y no se podía volver sin ir primero a la izquierda.
			//
			// `focusProperties` se hereda, así que ponerlo en la fila cubre los
			// dos botones sin repetirlo.
			// **Con la pantalla G1 esta cabecera no se dibuja**, y es lo que le
			// faltaba a su lista para que un grupo de veinte canales quepa
			// entero: son 130 px de 1080, medidos en la tele virtual. Sus dos
			// botones no se pierden — viajan al carril de grupos, que es la
			// fila de arriba que esa pantalla sí tiene.
			if (!dev.pantallaG1Enabled) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.focusProperties {
							// Buscando, ABAJO va al campo de texto, que está entre
							// la cabecera y la guía. **Hay que decirlo**: medido en
							// la caja el 05-oct, dejándolo a Compose se salta el
							// campo y aterriza en la guía, aunque el campo esté
							// justo debajo y ocupe todo el ancho.
							//
							// Sin guía —sección cerrada o sin canales— se deja a
							// Compose de verdad, porque apuntar a un
							// `FocusRequester` que no está atado a nada lanza.
							down = when {
								buscando -> focoCampo
								hayGuia -> focoGuia
								else -> FocusRequester.Default
							}
						},
					verticalAlignment = Alignment.CenterVertically,
				) {
					LogoDeMarca(catalog.brand)

					Spacer(modifier = Modifier.weight(1f))

					// De dónde salió la lista. Una caja sirviendo una lista vieja
					// porque el servidor no responde se comporta igual que una al
					// día, y sin este aviso nadie las distingue.
					when {
						catalog.loading -> Pastilla("actualizando…", LiveTvPaleta.tintaSutil)
						catalog.origin == ConfigOrigin.CACHE ->
							Pastilla("lista guardada — el servidor no responde", LiveTvPaleta.aviso)
						// Y solo si de verdad hay canales de prueba que enseñar: en
						// el APK de Play la lista de arranque está vacía a
						// propósito, y ahí la pastilla decía «canales de prueba»
						// encima de una pantalla que explica que no se pudo cargar
						// la lista. Visto al provocar el estado en el emulador.
						catalog.origin == ConfigOrigin.NINGUNO && catalog.channels.isNotEmpty() ->
							Pastilla("canales de prueba", LiveTvPaleta.tintaSutil)
						else -> Unit
					}

					// La degradación persiste en `SharedPreferences`: sobrevive al
					// cierre de la app y al reinicio de la caja. Se avisa antes de
					// sintonizar, porque una sesión con toggles pegados se mide
					// como si fuera de fábrica y eso ya costó dos conclusiones
					// falsas.
					if (degradada) {
						Spacer(modifier = Modifier.width(8.dp))
						Pastilla(degradacion, LiveTvPaleta.aviso)
					}

					Spacer(modifier = Modifier.width(12.dp))

					// Con la sección cerrada no se ofrece buscar: no hay nada que
					// buscar, y un botón que no lleva a ningún sitio hace parecer
					// rota una pantalla que está explicando algo.
					if (catalog.acceso !is Acceso.Denegado) {
					// Buscar va antes que Diagnóstico porque es del abonado y el
					// otro es nuestro. Es un botón y no un icono suelto para que se
					// vea qué hace: en una caja de TV nadie descubre una función
					// que no se nombra.
					Button(
						onClick = { buscando = true },
						contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
						modifier = Modifier.focusRequester(focoBuscar),
					) {
						Text(text = "Buscar canal", fontSize = 13.sp)
					}

					Spacer(modifier = Modifier.width(8.dp))
					}

					// Diagnóstico sigue a mano —se veta un decoder y se entra al
					// canal sin salir de la sección— pero deja de ocupar el sitio
					// del primer canal.
					//
					// **Solo en compilaciones de depuración** (decisión de Edgar,
					// 11-oct). En el APK de Play cualquier abonado tenía a un toque
					// forzar software, vetar decoders y, sobre todo,
					// `registryUrlOverride`, que salta la puerta del registro
					// entera. §8 ya acepta que esa puerta no es un candado técnico,
					// pero heredarlo por descuido no es lo mismo que decidirlo.
					//
					// La puerta es `DEBUG` y no `DEVELOPMENT`: lo segundo se define
					// como `versionCode < 100` (`app/build.gradle.kts`), así que en
					// cuanto se fije el esquema de versiones real se apagaría
					// **también en depuración** y perderíamos el menú en la caja de
					// pruebas.
					//
					// El caso de campo —una caja de un abonado que falla— lo cubre
					// la telemetría anónima de B6, que para eso existe.
					if (BuildConfig.DEBUG) {
						Button(
							onClick = onDiagnosticsClick,
							contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
						) {
							Text(text = "Diagnóstico", fontSize = 13.sp)
						}
					}
				}
			}

			// El aviso del operador. Va aquí y no sobre el vídeo: es
			// información del ISP, no del canal, y tapar la imagen con ella
			// sería cobrarle al abonado el recado de su proveedor.
			catalog.message?.let { aviso ->
				Spacer(modifier = Modifier.height(14.dp))
				Row(
					modifier = Modifier
						.clip(ShapeDefaults.Small)
						.background(Color.White.copy(alpha = 0.06f))
						.padding(horizontal = 14.dp, vertical = 10.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text(text = "ⓘ", color = Color(catalog.brand.accent))
					Spacer(modifier = Modifier.width(10.dp))
					Text(text = aviso.text, color = LiveTvPaleta.tintaApagada, fontSize = 14.sp)
				}
			}

			// El aviso del registro: no se ha podido verificar el servicio pero
			// se sigue entrando. Va arriba del todo y en tono de aviso, no de
			// error, porque para el abonado no ha cambiado nada todavía.
			(catalog.acceso as? Acceso.Permitido)?.aviso?.let { aviso ->
				Spacer(modifier = Modifier.height(14.dp))
				Row(
					modifier = Modifier
						.clip(ShapeDefaults.Small)
						.background(LiveTvPaleta.aviso.copy(alpha = 0.12f))
						.padding(horizontal = 14.dp, vertical = 10.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text(text = "ⓘ", color = LiveTvPaleta.aviso)
					Spacer(modifier = Modifier.width(10.dp))
					Text(text = aviso, color = LiveTvPaleta.tintaApagada, fontSize = 14.sp)
				}
			}

			// Los extras de la raíz: información del ISP sobre su servicio, no
			// sobre un canal. Van junto al aviso del operador por la misma
			// razón —son suyos, no nuestros— pero sin recuadro: un aviso pide
			// que lo leas, esto solo está ahí.
			if (catalog.extras.isNotEmpty()) {
				Spacer(modifier = Modifier.height(14.dp))
				DatosExtra(catalog.extras, tamano = 14.sp)
			}

			if (buscando) {
				Spacer(modifier = Modifier.height(16.dp))
				BarraDeBusqueda(
					consulta = consulta,
					onConsultaChange = { consulta = it },
					onCerrar = { cerrarBusqueda() },
					onBajar = { bajarAResultados++ },
					// Vuelve al botón que abrió la búsqueda, que es de donde se
					// venía. Desde ahí ABAJO baja otra vez al campo, porque la
					// cabecera deja ese caso a Compose y el campo está
					// justo debajo y ocupa todo el ancho.
					onSubir = { focoBuscar.requestFocus() },
					foco = focoCampo,
					acento = Color(catalog.brand.accent),
				)
			}

			// Qué dan en el canal que tiene el foco: la segunda línea de la
			// banda, pegada a la cabecera.
			//
			// Solo si este site sirve guía. Donde no hay programación la banda
			// se queda en una línea, que es el caso normal mientras un ISP monta
			// su tubería (`INTEGRACION_CANALES.md` §2).
			//
			// Y si el canal enfocado está marcado sin señal, lo que se lee en
			// esa línea es lo que dijo el operador. **El `config.json` traía ese
			// mensaje desde el principio y la sección no lo enseñaba nunca**:
			// solo aparecía después de entrar al canal, que es enterarse tarde.
			val sinSenal = enfocado?.takeIf { it.unavailable }?.let { canal ->
				canal.unavailableMessage?.takeIf { it.isNotBlank() }
					?: "Este canal no está disponible por ahora."
			}

			// `publicaGuia` y no `epg.canales > 0`, por lo mismo que las fichas:
			// con la guía descargada como condición, esta línea aparecía cuando
			// llegaba el EPG y empujaba la lista 26 dp hacia abajo. El propio
			// [QueDanAhora] ya reserva su hueco aunque el canal enfocado no
			// tenga programación; reservarlo desde el primer dibujado es la
			// misma idea llevada hasta el final.
			// **Con la pantalla G1 no**: su panel de la derecha ya dice lo que
			// dan, con más sitio y sin repetirlo arriba.
			if ((catalog.publicaGuia || sinSenal != null) && !dev.pantallaG1Enabled) {
				QueDanAhora(
					// Con la lista vacía no hay canal enfocado, y dejar la
					// programación del último sería contar lo que dan en algo
					// que ya no está en pantalla.
					franja = enfocado
						?.takeIf { secciones.isNotEmpty() }
						?.let { epg.franja(it.id, ahoraMs) },
					ahoraMs = ahoraMs,
					sinSenal = sinSenal,
				)
			}

			Spacer(modifier = Modifier.height(HUECO_ANTES_DE_LA_LISTA))

			val denegado = catalog.acceso as? Acceso.Denegado
			if (denegado != null) {
				SeccionCerrada(denegado.mensaje)
			} else if (secciones.isEmpty() && catalog.loading && !buscando) {
				// Todavía no sabemos si hay canales. **Decir «no hay canales»
				// aquí sería mentir durante un segundo**, y el parpadeo entre
				// «no hay nada» y una lista llena es lo que hace que una app
				// parezca rota cuando solo estaba tardando.
				FilaFantasma(conGuia = catalog.publicaGuia)
			} else if (secciones.isEmpty()) {
				// Sin canales hay tres situaciones distintas y conviene no
				// confundirlas: lo que se buscó no está, el servidor contestó
				// una lista vacía —raro, pero suyo— o no se pudo hablar con él.
				// Lo último es lo que va a pasar en un site mal configurado, y
				// decir «no hay canales» ahí manda a buscar donde no es.
				when {
					// Buscando, la lista vacía no habla del servidor: habla de
					// lo que se acaba de teclear.
					buscando && consulta.isNotBlank() -> SinCanales(
						titulo = "Ningún canal coincide con «$consulta»",
						mensaje = "Prueba con otra parte del nombre, o teclea el número del canal.",
					)
					catalog.origin == ConfigOrigin.NINGUNO -> SinCanales(
						titulo = "No se pudo cargar la lista de canales",
						mensaje = "Este servidor no contestó. Suele arreglarse solo; si no, " +
							"díselo a tu proveedor.",
						conVod = true,
					)
					else -> SinCanales(
						titulo = "Este servidor todavía no tiene canales",
						mensaje = "La lista llegó vacía. Los canales los configura tu proveedor.",
						conVod = true,
					)
				}
			} else if (dev.pantallaG1Enabled && !buscando) {
				// El borrador de la pantalla G1 (`CLAUDE.md` §7: la interfaz
				// está congelada, esto va detrás de un interruptor apagado de
				// fábrica). **Sólo fuera de la búsqueda**: buscar reconstruye
				// las secciones en cada tecla y esta pantalla se organiza por
				// grupos, así que mientras se escribe manda la rejilla de
				// siempre, que es la que sabe ceder el foco al campo de texto.
				LiveTvPantallaG1(
					sections = secciones,
					totalCanales = catalog.channels.size,
					franja = { canal -> epg.franja(canal.id, ahoraMs) },
					loQueSigue = { canal ->
						epg.loQueSigue(canal.id, ahoraMs, LiveTuning.G1_PROGRAMAS_EN_PANEL)
					},
					ahoraMs = ahoraMs,
					accent = Color(catalog.brand.accent),
					onChannelClick = onChannelClick,
					onChannelLongClick = { favoritos.toggle(it.id) },
					onChannelFocus = { enfocado = it },
					idConFoco = idInicial,
					// Buscar canal va también en la APK de Play: no está detrás
					// de `DEBUG` y con noventa canales es el camino corto. Con
					// la sección cerrada no hay nada que buscar.
					onBuscar = { buscando = true }.takeIf { catalog.acceso !is Acceso.Denegado },
					// Diagnóstico **no** va: es sólo de depuración desde el
					// 11-oct (decisión de Edgar), y aquí hace falta para poder
					// apagar este borrador desde la propia caja.
					onDiagnostico = onDiagnosticsClick.takeIf { BuildConfig.DEBUG },
					modifier = Modifier.focusRequester(focoGuia),
				)
			} else {
				LiveTvChannelGrid(
					sections = secciones,
					favorites = favoritosIds,
					franja = { canal -> epg.franja(canal.id, ahoraMs) },
					ahoraMs = ahoraMs,
					// Si este site publica guía. Decide si las fichas reservan
					// la línea del programa; con un site sin EPG —lo normal
					// mientras un ISP monta su tubería— dirían «Sin guía» 53
					// veces y la fila sería 17 dp más alta para nada.
					//
					// **Sale del `config.json`, no de la guía descargada**, y es
					// un arreglo del 04-nov: con `epg.canales > 0` la altura
					// dependía de que la guía **ya hubiera llegado**, y llega
					// después de los canales a propósito (pesa megas, va en su
					// propio flujo). El resultado era que las fichas se
					// dibujaban a 145 dp y crecían a 162 todas de golpe al
					// llegar el EPG. Ver [LiveCatalog.publicaGuia].
					siteConGuia = catalog.publicaGuia,
					accent = Color(catalog.brand.accent),
					onChannelClick = onChannelClick,
					onChannelLongClick = { favoritos.toggle(it.id) },
					onChannelFocus = { enfocado = it },
					idConFoco = if (buscando) resultados.firstOrNull()?.id else idInicial,
					tomarFoco = !buscando,
					enfocar = bajarAResultados,
					modifier = Modifier.focusRequester(focoGuia),
				)
			}
		}

		if (digitos.isNotEmpty()) {
			NumberEntryOverlay(
				digits = digitos,
				resolved = marcado?.name,
				modifier = Modifier.align(Alignment.Center),
			)
		}
	}
}

/**
 * Lo que se ve cuando no hay canales que enseñar.
 *
 * **Un estado también es una pantalla.** Esto era una línea gris en la esquina
 * de arriba de un fondo negro, y una línea gris suelta no se lee como una
 * explicación: se lee como lo poco que quedó de algo que falló. Toma la forma
 * que ya usa [SeccionCerrada] —qué pasa, en grande; qué hacer, debajo— porque
 * las dos pantallas dicen lo mismo con palabras distintas.
 *
 * **Nada de rojo y ningún «error».** Ninguno de los tres casos es un fallo del
 * aparato y en ninguno puede el abonado arreglar nada desde aquí.
 *
 * `conVod` solo donde viene a cuento: cuando la sección no tiene canales que
 * dar, decir que las películas siguen ahí es la diferencia entre «se rompió la
 * aplicación» y «esta parte está vacía». Cuando lo que pasa es que una búsqueda
 * no encontró nada, decirlo sería cambiar de tema.
 */
@Composable
private fun SinCanales(titulo: String, mensaje: String, conVod: Boolean = false) {
	Column(modifier = Modifier.fillMaxWidth(0.6f)) {
		Text(
			text = titulo,
			color = LiveTvPaleta.tinta,
			fontWeight = FontWeight.SemiBold,
			fontSize = 24.sp,
		)
		Spacer(modifier = Modifier.height(14.dp))
		Text(text = mensaje, color = LiveTvPaleta.tintaApagada, fontSize = 17.sp)
		if (conVod) {
			Spacer(modifier = Modifier.height(22.dp))
			Text(
				text = "Tus películas y series siguen disponibles en Inicio.",
				color = LiveTvPaleta.tintaSutil,
				fontSize = 15.sp,
			)
		}
	}
}

/**
 * El sitio que van a ocupar los canales, mientras llegan.
 *
 * **Quieta.** Un brillo recorriendo los huecos es el adorno por defecto de
 * cualquier pantalla de carga y aquí no diría nada que la forma no diga ya;
 * además dura lo que tarda una petición en la LAN del ISP, que son
 * milisegundos. Lo único que tiene que hacer es ocupar el sitio exacto —de ahí
 * que use las medidas de la tarjeta de verdad— para que la lista no dé un
 * salto al llegar.
 *
 * **Y `conGuia` es lo que hace que ocupe el sitio exacto de verdad.** Dibujaba
 * `ALTO_TARJETA` fijo, que es la ficha de un site **con** guía; en un site sin
 * EPG las fichas reales miden `ALTO_TARJETA_SIN_GUIA` y la lista daba un salto
 * de 17 dp justo al llegar — que es lo único que esta fila existe para evitar.
 */
@Composable
private fun FilaFantasma(conGuia: Boolean) {
	Column {
		Box(
			modifier = Modifier
				.padding(start = 4.dp, bottom = 8.dp)
				.width(ANCHO_TITULO_FANTASMA)
				.height(ALTO_TITULO_FANTASMA)
				.clip(ShapeDefaults.ExtraSmall)
				.background(LiveTvPaleta.hueco),
		)
		// Un solo hueco por ficha: desde el 04-nov el nombre va **dentro** de
		// la ficha, así que el segundo recuadro que había aquí dibujaría un
		// nombre donde no va a aparecer ninguno.
		Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
			repeat(TARJETAS_FANTASMA) {
				Box(
					modifier = Modifier
						.width(ANCHO_TARJETA)
						.height(if (conGuia) ALTO_TARJETA else ALTO_TARJETA_SIN_GUIA)
						.clip(ShapeDefaults.Medium)
						.background(LiveTvPaleta.hueco),
				)
			}
		}
	}
}

/**
 * Lo que se ve cuando el registro dice que este servidor no está autorizado.
 *
 * **No puede parecer que la app está rota** (`REGISTRY_SCHEMA.md` §3). El
 * abonado no ha hecho nada mal y no puede arreglar nada: lo único útil que esta
 * pantalla hace es decirle a quién preguntar. De ahí las decisiones:
 *
 * - **Nada de rojo, ni icono de error, ni «algo salió mal».** Es un estado del
 *   servicio, no un fallo del aparato.
 * - **El mensaje lo escribe quien opera el registro y se enseña tal cual**, sin
 *   envolverlo en texto nuestro que lo contradiga. Si no mandó ninguno, hay uno
 *   genérico, que es peor y por eso el contrato insiste tanto.
 * - **El VOD sigue ahí.** La puerta cubre solo esta sección, así que se dice:
 *   es la diferencia entre «se me rompió la aplicación» y «esta parte no está
 *   disponible».
 */
@Composable
private fun SeccionCerrada(mensaje: String) {
	SinCanales(
		titulo = "TV en vivo no está disponible",
		mensaje = mensaje,
		conVod = true,
	)
}

/** Segundo y medio: da tiempo a marcar tres cifras sin hacer esperar. */
/**
 * Cuánto se espera tras el último dígito antes de sintonizar.
 *
 * Deja de ser privada el 01-ene: la usan la lista y la pantalla completa, y
 * tienen que ser el mismo número. Un abonado que aprendió a marcar en una no
 * va a teclear a otro ritmo en la otra.
 */
internal const val NUMBER_ENTRY_TIMEOUT_MS = 1_500L

/**
 * Cuántas cifras se aceptan. Más no existe en ningún lineup, y acota lo que
 * una pulsación pegada del mando puede acumular.
 */
internal const val MAX_DIGITOS_DE_CANAL = 4

/**
 * Cada cuánto avanza el reloj de la sección.
 *
 * Medio minuto, y **el motivo escrito aquí era falso**. Decía que con líneas de
 * progreso «de 168 dp» un minuto de programa «no llega a mover un píxel»: el
 * ancho se quedó viejo cuando la ficha pasó a 198 dp el 04-nov, y la cuenta no
 * salía ni con el ancho viejo. La pista mide el ancho de la ficha, así que en
 * un programa de media hora avanza 6,6 dp por minuto —3,3 dp en estos 30 s, o
 * 6,6 px a densidad 2— y en uno de dos horas, 1,65 px. Se mueve, y se ve.
 *
 * Lo que sostiene el medio minuto es el otro lado de la balanza: un reloj por
 * segundo recompone **las 120 fichas** sesenta veces por minuto para adelantar
 * una décima de dp cada vez. A 30 s el salto sigue siendo de un par de píxeles
 * en una pista de 3 dp de alto, que nadie está mirando mientras recorre la
 * guía; lo que de verdad se lee de ella es la proporción, no el borde.
 *
 * El reloj de la barra del canal sí va por segundo, y ahí está bien: hay una
 * sola barra y ocupa la pantalla entera (`BAR_CLOCK_REFRESH_MS`).
 */
private const val GUIDE_CLOCK_REFRESH_MS = 30_000L

/**
 * La altura reservada para la línea de programación.
 *
 * Fija a propósito: con un canal sin guía el hueco se queda vacío, porque si
 * se encogiera las tarjetas darían un salto cada vez que el foco pasa por un
 * canal que el site no cubre.
 *
 * **Eran 52 dp, en dos líneas, y ahora es una.** Medido en el emulador el
 * 20-oct: con dos líneas la primera tarjeta caía en el dp 264 de 540 —el 49 %
 * de la pantalla gastado antes de enseñar un canal— y solo entraba una fila y
 * media. Lo que había en la segunda línea era «Luego», que ahora va a la
 * derecha de la misma.
 */
private val ALTO_PROGRAMACION = 26.dp

/**
 * El aire entre la banda de arriba y el primer título de grupo.
 *
 * Eran 33 dp medidos, y es el segundo de los dos huecos muertos que tenía la
 * sección. Dieciséis siguen separando dos cosas distintas sin que parezca que
 * falta algo.
 */
private val HUECO_ANTES_DE_LA_LISTA = 16.dp

/** El ancho máximo de «Luego», para que un título largo no empuje la hora. */
private val ANCHO_MAXIMO_LUEGO = 260.dp

/**
 * Las que caben en el ancho de la pantalla de la caja, ni una más.
 *
 * Eran cinco; la ficha pasó de 168 a 198 dp de ancho el 04-nov y ahora son
 * cuatro. Un hueco de más asomando por el borde derecho enseña exactamente el
 * salto que la fila fantasma existe para evitar.
 */
private const val TARJETAS_FANTASMA = 4

private val ANCHO_TITULO_FANTASMA = 120.dp
private val ALTO_TITULO_FANTASMA = 16.dp

/**
 * Qué dan en el canal que tiene el foco, **entero**.
 *
 * **Esta línea decía que el programa no cabe en la tarjeta, y desde el 04-nov
 * ya no es verdad: la ficha lo lleva dentro.** Lo que la ficha no puede llevar
 * es el título completo —recorta a una línea de 176 dp— ni las horas ni los
 * minutos que quedan. Eso es lo que se lee aquí, para el canal que tiene el
 * foco, y es la razón por la que esta línea sigue existiendo: son dos niveles
 * de detalle, no el mismo dato dos veces.
 *
 * Lo que sí va en la ficha es la línea de progreso,
 * que no es texto y se lee a tres metros.
 *
 * **Una línea, no dos.** Lo de ahora manda a la izquierda y lo que viene luego
 * se alinea a la derecha, en la misma línea: es información de segundo orden y
 * no merecía una línea propia a costa de media fila de canales.
 *
 * **El hueco se reserva aunque este canal no tenga programación.** Un site
 * sirve guía de unos canales y no de otros, así que si la altura dependiera de
 * eso las tarjetas subirían y bajarían al recorrer la lista. Vacío no dice
 * «sin programación»: el sitio está reservado para no mover nada, y rellenarlo
 * con una disculpa llamaría la atención sobre lo que falta.
 *
 * **Se funde al cambiar de canal.** El texto cambia entero cada vez que el foco
 * se mueve una tarjeta; con 120 canales y el pulgar en la flecha, el cambio
 * seco parpadea. El fundido corto convierte el parpadeo en un relevo, y es el
 * único movimiento no pedido de la sección.
 *
 * Sin color: el acento del ISP viste el progreso de las tarjetas, y repetirlo
 * aquí dejaría dos cosas distintas pintadas igual.
 */
@Composable
private fun QueDanAhora(franja: FranjaEpg?, ahoraMs: Long, sinSenal: String? = null) {
	val contextoHora = LocalContext.current
	Box(modifier = Modifier.fillMaxWidth().height(ALTO_PROGRAMACION)) {
		Crossfade(targetState = sinSenal to franja, label = "programación") { (aviso, actual) ->
			// Un canal caído no tiene programación que contar, y lo que hay que
			// decir de él cabe en la misma línea.
			if (aviso != null) {
				Row(
					modifier = Modifier.fillMaxSize(),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text(
						text = "Sin señal",
						color = LiveTvPaleta.aviso,
						fontWeight = FontWeight.SemiBold,
						fontSize = 17.sp,
					)
					Spacer(modifier = Modifier.width(14.dp))
					Text(
						text = aviso,
						color = LiveTvPaleta.tintaApagada,
						fontSize = 16.sp,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
				return@Crossfade
			}

			val ahora = actual?.ahora ?: return@Crossfade

			Row(
				modifier = Modifier.fillMaxSize(),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Row(
					modifier = Modifier.weight(1f),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text(
						text = ahora.titulo,
						color = LiveTvPaleta.tinta,
						fontWeight = FontWeight.SemiBold,
						fontSize = 17.sp,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
						modifier = Modifier.weight(1f, fill = false),
					)
					Spacer(modifier = Modifier.width(14.dp))
					Text(
						text = "${hora(contextoHora, ahora.inicioMs)} – ${hora(contextoHora, ahora.finMs)}",
						color = LiveTvPaleta.tintaApagada,
						fontSize = 16.sp,
						maxLines = 1,
					)
					Spacer(modifier = Modifier.width(12.dp))
					Text(
						text = "quedan ${ahora.restanteMin(ahoraMs)} min",
						color = LiveTvPaleta.tintaSutil,
						fontSize = 16.sp,
						maxLines = 1,
					)
				}

				actual.luego?.let { siguiente ->
					Spacer(modifier = Modifier.width(24.dp))
					Row(verticalAlignment = Alignment.CenterVertically) {
						Text(text = "Luego", color = LiveTvPaleta.tintaSutil, fontSize = 16.sp)
						Spacer(modifier = Modifier.width(10.dp))
						Text(
							text = siguiente.titulo,
							color = LiveTvPaleta.tintaApagada,
							fontSize = 16.sp,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
							modifier = Modifier.widthIn(max = ANCHO_MAXIMO_LUEGO),
						)
					}
				}
			}
		}
	}
}

/** Acepta tanto la fila superior como el teclado numérico del mando. */
internal fun digitoDe(key: Key): Char? = when (key) {
	Key.Zero, Key.NumPad0 -> '0'
	Key.One, Key.NumPad1 -> '1'
	Key.Two, Key.NumPad2 -> '2'
	Key.Three, Key.NumPad3 -> '3'
	Key.Four, Key.NumPad4 -> '4'
	Key.Five, Key.NumPad5 -> '5'
	Key.Six, Key.NumPad6 -> '6'
	Key.Seven, Key.NumPad7 -> '7'
	Key.Eight, Key.NumPad8 -> '8'
	Key.Nine, Key.NumPad9 -> '9'
	else -> null
}
