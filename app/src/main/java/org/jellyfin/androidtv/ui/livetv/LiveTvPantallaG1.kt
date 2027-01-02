package org.jellyfin.androidtv.ui.livetv

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.layout.layout
import org.jellyfin.androidtv.ui.base.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key

import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.epg.FranjaEpg
import org.jellyfin.livetv.epg.Programa
import org.jellyfin.livetv.epg.hayCambioDeDia
import org.jellyfin.livetv.source.ChannelProfile
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * La pantalla G1: grupos arriba, canales a dos columnas, y a la derecha el
 * canal elegido con su programación.
 *
 * **Es un borrador detrás de `DevOptions.pantallaG1Enabled`, apagado de
 * fábrica.** Con el interruptor apagado manda [LiveTvChannelGrid], que es la
 * rejilla validada en pantalla y la que enseñan las capturas de la ficha de
 * Play. Viene del diseño que Edgar eligió el 01-ene.
 *
 * ## Por qué existe
 *
 * Medido en la Android TV virtual con listas de 90 y de 153 canales: la rejilla
 * de hoy enseña **ocho canales, crezca lo que crezca la lista**, y cruzar un
 * grupo de 17 cuesta dieciséis pulsaciones. Aquí caben 18 o 20 y un grupo
 * entero cabe de una vez, así que el pasillo no se acorta: desaparece.
 *
 * ## El foco lo dibuja esta pantalla, no el sistema
 *
 * Hay **un solo** elemento enfocable —este— y las flechas las resuelve
 * [MovimientoEnG1], que es una función pura con pruebas. El anillo blanco se
 * pinta desde [FocoG1], no desde `isFocused`.
 *
 * Suena a ir contra la corriente y es deliberado: las cuatro zonas de esta
 * pantalla tienen reglas distintas para la misma flecha —la derecha cambia de
 * columna en una y entra a la guía en la siguiente— y la navegación geométrica
 * de Compose no sabe nada de eso. Repartir `FocusRequester` por el árbol
 * dejaría la regla esparcida en seis sitios y sin forma de probarla; y un foco
 * que se va a donde no debe en una tele no se depura, se sufre (el mando muerto
 * del 29-dic).
 *
 * Cuando [MovimientoEnG1.mover] devuelve `null`, la tecla **se deja pasar**:
 * es así como se sale de la sección por la izquierda y como se llega a la barra
 * por arriba.
 */
@Composable
fun LiveTvPantallaG1(
	/** Favoritos y grupos, ya repartidos por [agruparCanales]. */
	sections: List<ChannelSection>,
	/** Cuántos canales tiene el lineup entero, para el «23 de 90». */
	totalCanales: Int,
	franja: (ChannelProfile) -> FranjaEpg?,
	/** Lo que le queda al canal. Ver `Guia.loQueSigue`. */
	loQueSigue: (ChannelProfile) -> List<Programa>,
	ahoraMs: Long,
	accent: Color,
	onChannelClick: (ChannelProfile) -> Unit,
	onChannelLongClick: (ChannelProfile) -> Unit,
	onChannelFocus: (ChannelProfile) -> Unit = {},
	/** El canal que debe tener el foco al entrar: el último visto. */
	idConFoco: String?,
	/**
	 * Buscar canal y Diagnóstico, que en la rejilla viven en una cabecera que
	 * aquí no existe. Viajan al final del carril porque es la única fila de
	 * arriba que esta pantalla tiene, y porque dejarlos fuera los haría
	 * inalcanzables: con noventa canales, buscar es el camino corto.
	 */
	onBuscar: (() -> Unit)? = null,
	onDiagnostico: (() -> Unit)? = null,
	modifier: Modifier = Modifier,
) {
	if (sections.isEmpty()) return

	// El carril lleva además un «Todos», que no es un grupo del operador sino
	// el lineup entero: es para quien quiere recorrerlo sin saltar de grupo.
	val carril = remember(sections, totalCanales) {
		// **Sin los favoritos, y eso es un defecto medido** (01-ene). Con
		// ellos dentro, el canal marcado se colaba al **principio** de
		// «Todos» —la sección «★» va la primera y `distinctBy` se queda con
		// la primera aparición—, así que marcar un favorito **reordenaba el
		// lineup entero** y todo lo demás subía un puesto.
		//
		// Se veía en dos sitios a la vez y parecían dos fallos: el «94 de 94»
		// pasaba a «93 de 94» sin que el abonado cambiara de canal, y la fila
		// con el foco dejaba de ser la que el panel enseñaba. Es la misma
		// cuenta que ya hace [posicionEnElLineup], por la misma razón.
		val todos = sections.filter { it.id != "__favoritos" }
			.flatMap { it.channels }.distinctBy { it.id }
		if (sections.size <= 1) sections
		else sections + ChannelSection("__todos", "Todos", todos)
	}

	// **El grupo se recuerda por identidad, no por posición, y es un defecto
	// medido.** Marcar el primer favorito hace aparecer el grupo «★» al
	// principio del carril; con el estado atado a `carril`, ese cambio lo
	// reiniciaba todo y el abonado acababa en Favoritos sin haberlo pedido.
	// Visto en la tele virtual el 01-ene al probar la pulsación larga. Lo
	// mismo pasaría si el lineup cambiara mientras se mira.
	var grupoId by remember { mutableStateOf<String?>(null) }
	val grupo = carril.indexOfFirst { it.id == grupoId }.takeIf { it >= 0 }
		// Todavía sin elegir: se entra por el grupo del último canal visto.
		?: carril.indexOfFirst { s -> s.channels.any { it.id == idConFoco } }.coerceAtLeast(0)

	// Se entra por el canal que se estaba viendo, si está en este grupo.
	val canalDeEntrada = carril.getOrNull(grupo)
		?.channels?.indexOfFirst { it.id == idConFoco }?.coerceAtLeast(0) ?: 0
	var foco by remember { mutableStateOf(FocoG1(ZonaG1.LISTA, canal = canalDeEntrada)) }

	// **Al cambiar de grupo vuelve el canal, pero no la zona, y es un defecto
	// medido.** Con el estado atado al grupo con `remember(id)`, cambiarlo
	// desde el carril reconstruía el foco entero y con él la zona: la primera
	// DERECHA movía el carril y la segunda ya movía la lista, porque el foco
	// había vuelto solo a LISTA. Desde el carril no se podía pasar del grupo
	// siguiente. Visto en la tele virtual el 01-ene intentando llegar a
	// Películas: siempre acababa en Noticias.
	var grupoPintado by remember { mutableStateOf(carril.getOrNull(grupo)?.id) }
	val idDelGrupo = carril.getOrNull(grupo)?.id
	if (idDelGrupo != grupoPintado) {
		grupoPintado = idDelGrupo
		foco = foco.copy(canal = canalDeEntrada, programa = 0)
	}

	// Dentro del carril, el foco puede estar en un grupo o en una de las
	// acciones del final. `null` es «en un grupo».
	val acciones = remember(onBuscar, onDiagnostico) {
		listOfNotNull(
			onBuscar?.let { "Buscar canal" to it },
			onDiagnostico?.let { "Diagnóstico" to it },
		)
	}
	var accion by remember { mutableStateOf<Int?>(null) }
	// Puesto a cierto cuando un ACEPTAR largo ya marcó el favorito, para que el
	// ARRIBA que llega al soltar no cuente además como pulsación corta.
	var largoServido by remember { mutableStateOf(false) }

	// **Si el foco se fue, el anillo se va con él.** Desde el carril, ARRIBA
	// no lo atiende esta pantalla, así que Android se lleva el foco a la barra
	// de la app — que es lo que debe pasar—, pero el anillo se quedaba pintado
	// sobre el grupo. En la tele virtual eso se ve como una pantalla colgada:
	// hay un anillo, y las flechas no hacen nada. No lo estaba; el foco estaba
	// arriba. Medido el 01-ene.
	var tieneFoco by remember { mutableStateOf(false) }
	var programasALaVista by remember { mutableStateOf(0) }

	val seccion = carril.getOrNull(grupo) ?: return
	// Un grupo puede encoger sin cambiar de identidad —Favoritos al desmarcar—,
	// y entonces el foco apuntaría fuera de la lista.
	if (foco.canal >= seccion.channels.size) {
		foco = foco.copy(canal = (seccion.channels.size - 1).coerceAtLeast(0))
	}
	val canales = seccion.channels
	val canal = canales.getOrNull(foco.canal.coerceIn(0, canales.size - 1))
	// Atado al canal y **al minuto**, no a `ahoraMs`: con el reloj entero como
	// clave, cada tic rehacía la consulta de guía y, al recorrer la lista, una
	// por fotograma. Lo que sigue en un canal no cambia dos veces en un minuto.
	val minuto = ahoraMs / 60_000
	val siguen = remember(canal?.id, minuto) { canal?.let(loQueSigue).orEmpty() }

	LaunchedEffect(canal?.id) { canal?.let(onChannelFocus) }

	// El canal del reproductor chico: el enfocado, **pero sólo cuando el foco
	// lleva un momento quieto**. Recorrer la lista no sintoniza nada (ver
	// [AdelantoDeCanal]).
	var canalEnReposo by remember { mutableStateOf<ChannelProfile?>(null) }
	LaunchedEffect(canal?.id) {
		delay(LiveTuning.G1_REPOSO_MS)
		canalEnReposo = canal
	}

	val pedirFoco = remember { FocusRequester() }
	LaunchedEffect(Unit) { runCatching { pedirFoco.requestFocus() } }

	Box(
		modifier = modifier
			.fillMaxSize()
			.background(LiveTvPaleta.fondo)
			.focusRequester(pedirFoco)
			// **Antes de `focusable()`, que el orden manda.** Detrás no
			// observa nada: medido en la tele virtual, `hasFocus` salía
			// siempre falso y el anillo no se pintaba nunca, ni con el foco
			// puesto y las flechas funcionando.
			.onFocusChanged { tieneFoco = it.hasFocus }
			.focusable()
			.onKeyEvent { evento ->
				val esAceptar = evento.key == Key.DirectionCenter || evento.key == Key.Enter

				// **ACEPTAR se resuelve al soltar, y no es un capricho.** Si
				// entrar al canal ocurriera al bajar la tecla, un ACEPTAR
				// mantenido haría las dos cosas: abrir el canal y, medio
				// segundo después, marcar el favorito. Así que al bajar sólo
				// se atiende la repetición —que es lo que Android manda
				// cuando se cumple el tiempo de pulsación larga— y lo corto
				// espera al ARRIBA.
				if (esAceptar) {
					// Mantener pulsado marca el favorito, igual que en la
					// rejilla: es el único gesto que el abonado ya conoce, y
					// cambiarlo aquí le enseñaría dos cosas según la pantalla.
					// En una acción del carril no hay favorito que marcar.
					val enAccion = accion?.takeIf { foco.zona == ZonaG1.GRUPOS }?.let(acciones::getOrNull)
					if (evento.type == KeyEventType.KeyUp) {
						when {
							largoServido -> largoServido = false
							enAccion != null -> enAccion.second()
							else -> canal?.let(onChannelClick)
						}
						return@onKeyEvent true
					}
					if (enAccion != null) return@onKeyEvent true
					if (evento.nativeKeyEvent.repeatCount == 1 && !largoServido) {
						// **Antes de marcar, fijar dónde estamos** (01-ene).
						// Marcar el primer favorito hace nacer el grupo «★» al
						// principio del carril; si el abonado no había elegido
						// grupo a mano, `grupoId` es nulo y la regla de abajo
						// busca el primer grupo que contenga este canal, que a
						// partir de ahora es Favoritos. Medido en la tele
						// virtual: la lista saltaba sola y el abonado perdía el
						// sitio en el grupo que estaba recorriendo. Fijarlo
						// aquí es decir «me quedo donde estoy», que es lo que
						// esa pulsación pidió y nada más.
						carril.getOrNull(grupo)?.let { grupoId = it.id }
						canal?.let(onChannelLongClick)
						largoServido = true
					}
					return@onKeyEvent true
				}

				if (evento.type != KeyEventType.KeyDown) return@onKeyEvent false

				// ACEPTAR entra al canal; la pulsación larga es favoritos, y de
				// eso se encarga quien llama.
				// En el carril, de lado se cambia de grupo. Es lo único que
				// esta pantalla resuelve fuera de [MovimientoEnG1], porque es
				// lo único que depende de cuántos grupos hay.
				if (foco.zona == ZonaG1.GRUPOS &&
					(evento.key == Key.DirectionLeft || evento.key == Key.DirectionRight)
				) {
					val paso = if (evento.key == Key.DirectionRight) 1 else -1
					// Los grupos primero y las acciones al final, en una sola
					// recta: el carril se recorre de punta a punta sin saber
					// que lo último no es un grupo.
					val actual = accion?.let { carril.size + it } ?: grupo
					val nuevo = actual + paso
					if (nuevo < 0 || nuevo >= carril.size + acciones.size) return@onKeyEvent false
					if (nuevo < carril.size) {
						grupoId = carril[nuevo].id
						accion = null
					} else {
						accion = nuevo - carril.size
					}
					return@onKeyEvent true
				}

				val flecha = when (evento.key) {
					Key.DirectionUp -> FlechaG1.ARRIBA
					Key.DirectionDown -> FlechaG1.ABAJO
					Key.DirectionLeft -> FlechaG1.IZQUIERDA
					Key.DirectionRight -> FlechaG1.DERECHA
					else -> return@onKeyEvent false
				}

				// Bajar desde una acción es bajar desde el carril.
				if (foco.zona == ZonaG1.GRUPOS && evento.key == Key.DirectionDown) accion = null

				val destino = MovimientoEnG1.mover(
					foco = foco,
					flecha = flecha,
					nCanales = canales.size,
					// Los que se ven, no los que se pidieron: enfocar un
					// renglón que el panel no dibuja deja el anillo en ninguna
					// parte y la flecha sin efecto visible.
					nProgramas = programasALaVista,
				) ?: return@onKeyEvent false

				foco = destino
				true
			},
	) {
		// **A los lados, cero, y es un defecto medido.** El lienzo deja 96 px
		// —48 dp— de margen, y aquí había 192: el contenedor del fragmento ya
		// pone sus 48 dp y esta pantalla añadía otros 48 encima. Las dos
		// columnas tienen su ancho del lienzo, así que los 96 px de más se los
		// comía entero el panel de la derecha, que quedaba en 248 px en vez de
		// los 440 del diseño — y por eso los títulos de la guía se cortaban.
		//
		// Arriba, cero también, por lo que ya dice el contenedor del
		// fragmento: la barra principal ocupa 95 dp y su tinta acaba en el 67,
		// así que el aire está puesto. Abajo se conservan 8 dp por el recorte
		// de los televisores; con renglones del lienzo, los 20 del grupo
		// grande no caben con más.
		Column(
			// **Sube 28 dp y crece otros 28, que no es lo mismo que
			// desplazarla.** Medido en la tele virtual: la tinta de la barra de
			// la app acaba en y=119 y el carril empieza en 233, o sea 114 px de
			// franja vacía, heredada de que la barra ocupa 95 dp y pinta hasta
			// el 67. Con 56 px de ésos la lista y la guía del panel caben
			// enteras y quedan unos 40 px entre la píldora de la barra y la del
			// grupo. Un `offset` habría empujado los últimos 56 px fuera de la
			// pantalla, que es justo lo que se venía a arreglar.
			modifier = Modifier
				.fillMaxSize()
				.layout { medible, limites ->
					val subida = SUBIDA_DE_LA_PANTALLA.roundToPx()
					val puesto = medible.measure(
						limites.copy(
							minHeight = 0,
							maxHeight = limites.maxHeight + subida,
						),
					)
					layout(puesto.width, puesto.height - subida) {
						puesto.place(0, -subida)
					}
				}
				.padding(bottom = 8.dp),
		) {
			CarrilDeGrupos(
				secciones = carril,
				elegido = grupo,
				conFoco = tieneFoco && foco.zona == ZonaG1.GRUPOS && accion == null,
				accent = accent,
				acciones = acciones.map { it.first },
				accionConFoco = accion.takeIf { tieneFoco && foco.zona == ZonaG1.GRUPOS },
			)

			Spacer(modifier = Modifier.height(6.dp))

			Row(modifier = Modifier.fillMaxSize()) {
				Column(modifier = Modifier.width(630.dp)) {
					CabeceraG1(
						grupo = seccion.title,
						posicionEnGrupo = foco.canal + 1,
						canalesDelGrupo = canales.size,
						posicionEnTodo = posicionEnElLineup(sections, canal),
						total = totalCanales,
					)
					Spacer(modifier = Modifier.height(6.dp))
					ColumnasDeCanales(
						pantallaConFoco = tieneFoco,
						canales = canales,
						foco = foco,
						franja = franja,
						ahoraMs = ahoraMs,
						accent = accent,
					)
				}

				Spacer(modifier = Modifier.width(14.dp))

				PanelDelCanal(
				pantallaConFoco = tieneFoco,
					canal = canal,
					enReposo = canalEnReposo,
					franja = canal?.let(franja),
					siguen = siguen,
					alCaber = { programasALaVista = it },
					foco = foco,
					ahoraMs = ahoraMs,
					accent = accent,
					modifier = Modifier.width(220.dp).fillMaxHeight(),
				)
			}
		}
	}
}

/** Dónde cae este canal contando el lineup entero, para el «23 de 90». */
private fun posicionEnElLineup(sections: List<ChannelSection>, canal: ChannelProfile?): Int {
	if (canal == null) return 0
	// Sin los favoritos, que aparecen dos veces y desplazarían la cuenta.
	val lineup = sections.filter { it.id != "__favoritos" }.flatMap { it.channels }.distinctBy { it.id }
	return lineup.indexOfFirst { it.id == canal.id } + 1
}

/**
 * El carril de grupos, con el total de cada uno.
 *
 * **El total por grupo es medio arreglo del «no se sabe cuántos hay»**, y la
 * otra mitad la pone [CabeceraG1]. Favoritos va como estrella y sin nombre: con
 * nueve grupos y sus totales, la palabra no cabía, y es el único del carril que
 * se reconoce por un símbolo.
 */
@Composable
private fun CarrilDeGrupos(
	secciones: List<ChannelSection>,
	elegido: Int,
	conFoco: Boolean,
	accent: Color,
	acciones: List<String> = emptyList(),
	accionConFoco: Int? = null,
) {
	// Con nueve grupos, sus totales y «Todos», el carril no cabe en 864 dp:
	// medido en la tele virtual, «Internacionales» quedaba en una «I» y
	// «Todos» fuera de pantalla. Los grupos se desplazan siguiendo al elegido
	// y las acciones quedan ancladas a la derecha, fuera del desplazamiento:
	// si viajaran dentro, buscar exigiría recorrer el carril entero.
	val desplazamiento = rememberScrollState()

	// **Se para en el borde de una pastilla, no donde caiga** (01-ene). Antes
	// era `(elegido − 2) × 100`, cien píxeles a ojo por grupo, y los grupos no
	// miden todos lo mismo: «Música 6» y «Internacionales 8» se llevan la
	// mitad de diferencia. Medido en la tele virtual con nueve grupos, el
	// carril paraba a media palabra y «Series 10» se leía «ries 10». Una
	// palabra partida a media letra no dice «hay más a la izquierda»: parece
	// un fallo de dibujo.
	//
	// Así que cada pastilla apunta dónde empieza y el desplazamiento va a una
	// de esas marcas. Nada más las mueve —el carril no tiene vistas
	// enfocables, lo recorre nuestro manejador de teclas—, así que lo que se
	// pone aquí es lo que se ve. De paso se va el 100 mágico (§5.7).
	// Se mide en coordenadas de pantalla y se desplaza **por diferencia**, no
	// a una posición absoluta: así no hace falta saber en qué sistema de
	// coordenadas vive cada pastilla —que depende de dónde caiga el modificador
	// en la cadena, y fue el primer intento fallido— y además se corrige solo
	// esté donde esté el carril en ese momento.
	val inicioDePastilla = remember { mutableStateMapOf<Int, Float>() }
	val finDePastilla = remember { mutableStateMapOf<Int, Float>() }
	var bordeDelCarril by remember { mutableFloatStateOf(0f) }
	/** Lo ancho que es la parte del carril que se ve, en píxeles. */
	var anchoVisible by remember { mutableIntStateOf(0) }
	LaunchedEffect(elegido, accionConFoco, inicioDePastilla.size, anchoVisible) {
		// Con una acción enfocada se va al final: están las últimas.
		if (accionConFoco != null) {
			desplazamiento.animateScrollTo(desplazamiento.maxValue)
		} else {
			// **Se elige la última pastilla a la que de verdad se puede
			// llegar.** Ése era el fallo, y costó tres intentos: pedir el
			// inicio de la pastilla «elegido − 2» daba 1271 con un tope de
			// 597, el desplazamiento se quedaba pegado al final —medido—, y
			// el final **no** es el borde de una pastilla: ahí es donde
			// «Series 10» se partía en «ries 10». Retrocediendo hasta una que
			// quepa, el borde izquierdo siempre cae donde empieza un grupo.
			val ahora = desplazamiento.value
			fun dentroDelCarril(k: Int): Int? =
				inicioDePastilla[k]?.let { (it - bordeDelCarril + ahora).roundToInt() }

			var cual = (elegido - 2).coerceAtLeast(0)
			var destino = dentroDelCarril(cual) ?: return@LaunchedEffect
			while (cual > 0 && destino > desplazamiento.maxValue) {
				cual--
				destino = dentroDelCarril(cual) ?: return@LaunchedEffect
			}

			// **Y la pastilla elegida entera manda sobre todo lo anterior**
			// (02-ene). Empezar donde empieza un grupo es una preferencia;
			// que se lea el grupo en el que estás es la condición.
			//
			// Con «Todos» elegido —que es el último— la preferencia ganaba y
			// el resultado era el peor de todos: la pastilla clara salía
			// **cortada a plomo por la derecha**, sin su esquina redonda y
			// sin su cuenta. No es lo mismo que cortar un grupo cualquiera:
			// el que se corta es justo el que el abonado está mirando.
			//
			// Así que si el final de la elegida no cabe, se desplaza hasta
			// que caiga en el borde derecho. El precio es que entonces el
			// corte se va a la izquierda, que es donde un corte significa
			// «hay más» y no «esto está roto».
			val finElegida = finDePastilla[elegido]
				?.let { (it - bordeDelCarril + ahora).roundToInt() }
			if (finElegida != null && finElegida > destino + anchoVisible) {
				destino = finElegida - anchoVisible
			}
			desplazamiento.animateScrollTo(destino.coerceIn(0, desplazamiento.maxValue))
		}
	}

	Row(
		modifier = Modifier.fillMaxWidth().height(26.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
	// **Repartidos si caben, desplazables si no.** El lienzo los reparte a lo
	// ancho, y con el margen del lienzo los once caben; con el margen doble
	// que había antes sólo se veían 6, y faltaban Infantiles, Música,
	// Internacionales, Todos y Favoritos. El ancho mínimo es lo que hace que
	// las dos cosas convivan: dentro de un desplazamiento la fila se mide al
	// contenido, y entonces repartir no reparte nada.
	BoxWithConstraints(
		modifier = Modifier
			.weight(1f)
			.onGloballyPositioned {
				bordeDelCarril = it.positionInRoot().x
				anchoVisible = it.size.width
			},
	) {
	val aLoAncho = maxWidth
	Row(
		modifier = Modifier.horizontalScroll(desplazamiento).widthIn(min = aLoAncho),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalAlignment = Alignment.CenterVertically,
	) {
		secciones.forEachIndexed { i, seccion ->
			val esEste = i == elegido
			Row(
				modifier = Modifier
					.onGloballyPositioned {
						inicioDePastilla[i] = it.positionInRoot().x
						finDePastilla[i] = it.positionInRoot().x + it.size.width
					}
					.clip(RoundedCornerShape(50))
					.background(if (esEste) LiveTvPaleta.elevado else Color.Transparent)
					// El anillo sólo cuando el foco está **en el carril**: si no,
					// habría dos anillos en pantalla y ninguno diría dónde estás.
					.then(
						if (esEste && conFoco) Modifier.border(2.dp, LiveTvPaleta.tinta, RoundedCornerShape(50))
						else Modifier,
					)
					.padding(horizontal = 10.dp, vertical = 2.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(
					text = if (seccion.id == "__favoritos") "★" else seccion.title,
					color = if (esEste) LiveTvPaleta.tinta else LiveTvPaleta.tintaApagada,
					fontSize = 13.sp,
					fontWeight = if (esEste) FontWeight.Bold else FontWeight.Normal,
					maxLines = 1,
				)
				Spacer(modifier = Modifier.width(4.dp))
				Text(
					text = "${seccion.channels.size}",
					color = if (esEste) accent else LiveTvPaleta.tintaSutil,
					fontSize = 12.sp,
					maxLines = 1,
				)
			}
		}
	}
	}

	// **Fuera del desplazamiento, ancladas a la derecha** (01-ene). Estaban
	// dentro, y desde que el carril se para en el borde de una pastilla eso
	// dejaba «Diagnóstico» cortado por la derecha: el carril ya no puede
	// llegar al final, porque el final no es el borde de ninguna pastilla.
	//
	// Dentro estuvieron por una razón que ya no se cumple: ancladas
	// «pisaban» un grupo, porque el carril no sabía dónde paraba y el grupo
	// elegido podía quedar debajo. Ahora lo sabe —mide cada pastilla— y el
	// ancho que las acciones se lleven es sitio que el desplazamiento
	// descuenta solo.
	//
	// Y es lo que les toca: el lienzo no dibuja ninguna acción en este
	// carril, las dos son nuestras, y una de ellas —«Diagnóstico»— ni
	// siquiera viaja en la APK de Play.
	acciones.forEachIndexed { i, etiqueta ->
		val esEsta = accionConFoco == i
		Spacer(modifier = Modifier.width(8.dp))
		Text(
			text = etiqueta,
			color = if (esEsta) LiveTvPaleta.tinta else LiveTvPaleta.tintaApagada,
			fontSize = 13.sp,
			maxLines = 1,
			modifier = Modifier
				.clip(RoundedCornerShape(50))
				.background(if (esEsta) LiveTvPaleta.elevado else LiveTvPaleta.mosaico)
				.then(
					if (esEsta) Modifier.border(2.dp, LiveTvPaleta.tinta, RoundedCornerShape(50))
					else Modifier,
				)
				.padding(horizontal = 10.dp, vertical = 2.dp),
		)
	}
	}
}

/**
 * El nombre del grupo y dónde estás, que es lo que la rejilla de hoy no dice.
 *
 * Las dos cuentas, y las dos hacen falta: «3 de 17 en Películas» sitúa dentro
 * del grupo y **«23 de 90» dice que el lineup tiene 90**, que es el dato que no
 * aparecía en ningún sitio de la pantalla anterior. La biblioteca de películas
 * de esta misma app lo resuelve igual, con su «1 | 372».
 */
@Composable
private fun CabeceraG1(
	grupo: String,
	posicionEnGrupo: Int,
	canalesDelGrupo: Int,
	posicionEnTodo: Int,
	total: Int,
) {
	Row(
		modifier = Modifier.fillMaxWidth().height(24.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(
			text = grupo,
			color = LiveTvPaleta.tinta,
			fontSize = 18.sp,
			fontWeight = FontWeight.Bold,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.weight(1f, fill = false),
		)
		Spacer(modifier = Modifier.weight(1f))
		Text(
			text = buildString {
				if (posicionEnTodo > 0) append("$posicionEnTodo de $total · ")
				append("$posicionEnGrupo de $canalesDelGrupo")
			},
			color = LiveTvPaleta.tintaApagada,
			fontSize = 13.sp,
			maxLines = 1,
		)
	}
}

/**
 * Los canales del grupo, a dos columnas.
 *
 * El reparto es **vertical y no alterno**: la columna izquierda lleva la mitad
 * de arriba —101 a 109— y la derecha la de abajo. Alternarlos pondría el 101 y
 * el 103 en la misma columna, y el orden de los números es lo único que un
 * abonado tiene para orientarse.
 *
 * Con más de veinte canales las dos columnas no caben y el par se desplaza
 * junto. El reparto y el movimiento los decide [MovimientoEnG1], que está
 * probado; aquí sólo se pinta.
 */
@Composable
private fun ColumnasDeCanales(
	canales: List<ChannelProfile>,
	foco: FocoG1,
	/** Si no, ningún anillo: el foco se fue a la barra de la app. */
	pantallaConFoco: Boolean,
	franja: (ChannelProfile) -> FranjaEpg?,
	ahoraMs: Long,
	accent: Color,
) {
	val izquierda = MovimientoEnG1.enLaIzquierda(canales.size)
	val scroll = rememberScrollState()
	// «Con 19 o 20 canales los renglones se hacen un poco más bajos, con la
	// misma letra, y el grupo cabe entero» (nota del diseño). Es lo que separa
	// un grupo que se ve de una vez de uno que hay que recorrer.
	// `> 9` y no `>= 9`, que es donde lo pone el lienzo: con 17 o 18 canales
	// la columna izquierda tiene nueve y el renglón sigue siendo el ancho.
	val apretado = izquierda > 9
	val alto = if (apretado) ALTO_RENGLON_APRETADO else ALTO_RENGLON
	val separacion = if (apretado) SEPARACION_APRETADA else SEPARACION_RENGLONES

	// Seguir al foco: con más de veinte canales, la fila enfocada puede estar
	// fuera de pantalla y una lista que no sigue al foco es media lista.
	// Se vuelve a mirar cuando cambia la **lista**, no sólo cuántos hay:
	// marcar un favorito la reconstruye sin cambiar su tamaño, y con la clave
	// vieja la lista se quedaba donde estaba con el foco fuera de pantalla.
	//
	// **Y la cuenta estaba en dos unidades distintas** (01-ene): `scroll.value`
	// va en píxeles y `arriba` salía de `paso.value`, que son dp, contra un
	// `ALTO_VISIBLE = 300` escrito a mano que no era la altura de nada. Con
	// densidad 2 eso es el doble de error, y se veía: bajando 23 renglones por
	// «Todos», el canal con el foco quedaba **cuatro renglones por debajo del
	// pliegue** y la lista no enseñaba ninguna fila marcada.
	//
	// Ahora se convierte a píxeles y la ventana es la que el propio
	// desplazamiento mide, así que no hay ningún número que se pueda quedar
	// viejo.
	val densidad = LocalDensity.current
	LaunchedEffect(foco.canal, canales) {
		val fila = MovimientoEnG1.filaDe(foco.canal, canales.size)
		val paso = alto + separacion
		val arriba = with(densidad) { (paso * fila).roundToPx() }
		val abajo = arriba + with(densidad) { alto.roundToPx() }
		val ventana = scroll.viewportSize
		if (arriba < scroll.value) scroll.animateScrollTo(arriba)
		else if (ventana > 0 && abajo > scroll.value + ventana) {
			scroll.animateScrollTo(abajo - ventana)
		}
	}

	Row(
		modifier = Modifier.fillMaxWidth().verticalScroll(scroll),
		horizontalArrangement = Arrangement.spacedBy(7.dp),
	) {
		listOf(0, 1).forEach { columna ->
			Column(
				modifier = Modifier.width(311.5.dp),
				verticalArrangement = Arrangement.spacedBy(separacion),
			) {
				val rango = if (columna == 0) 0 until izquierda else izquierda until canales.size
				rango.forEach { i ->
					RenglonDeCanal(
						canal = canales[i],
						franja = franja(canales[i]),
						ahoraMs = ahoraMs,
						// **Lambdas y no booleanos, y es una medida y no un
						// gusto.** Con el valor ya resuelto, cada flecha
						// recomponía los diecisiete renglones porque todos
						// leían `foco`: medido en la tele virtual, 32
						// movimientos daban p50 48 ms contra los 32 de la
						// rejilla de hoy. Leído dentro de `drawBehind`, la
						// lectura ocurre en la fase de dibujo y sólo se repinta.
						//
						// El anillo sólo si el foco está en la lista: en la
						// guía el canal se marca en gris, sin anillo, para que
						// no haya dos anillos diciendo cosas distintas.
						conFoco = { pantallaConFoco && foco.canal == i && foco.zona == ZonaG1.LISTA },
						elegido = { foco.canal == i },
						accent = accent,
						alto = alto,
					)
				}
			}
		}
	}
}

/**
 * Sin el relleno que Compose añade por fuente y con la línea centrada en su
 * alto. Es lo que hace que `lineHeight` signifique lo que dice, y lo que el
 * lienzo da por supuesto al pedir renglones de 70 px con dos líneas dentro.
 */
@OptIn(ExperimentalTextApi::class)
private val RENGLON_CEÑIDO = TextStyle(
	platformStyle = PlatformTextStyle(includeFontPadding = false),
	lineHeightStyle = LineHeightStyle(
		alignment = LineHeightStyle.Alignment.Center,
		trim = LineHeightStyle.Trim.Both,
	),
)

/** 56 px de la franja vacía que deja la barra de la app. */
private val SUBIDA_DE_LA_PANTALLA = 28.dp

/** 78 px del lienzo. */
private val ALTO_RENGLON = 39.dp
private val SEPARACION_RENGLONES = 3.dp

/**
 * 70 px del lienzo, para cuando la columna izquierda pasa de nueve. Es el
 * mínimo con el que el nombre del programa cabe entero: con los 30 dp que
 * había aquí, los 20 canales entraban pero el segundo renglón de cada ficha
 * salía recortado por abajo. Visto en la tele virtual el 01-ene.
 */
private val ALTO_RENGLON_APRETADO = 35.dp
private val SEPARACION_APRETADA = 2.5.dp


/**
 * Un canal: número, logo, nombre, qué dan ahora, hasta qué hora y cuánto lleva.
 *
 * **Todos los renglones tienen la misma forma, con logo y sin logo**, y eso es
 * un arreglo respecto de la ficha de hoy: allí, con logo el número se va a una
 * esquina y sin logo ocupa media tarjeta, así que una fila real —los lineups
 * son mixtos— sale con dos diseños alternándose. Aquí el hueco del logo es
 * siempre el mismo y lo que cambia es lo que lleva dentro.
 */
@Composable
private fun RenglonDeCanal(
	canal: ChannelProfile,
	franja: FranjaEpg?,
	ahoraMs: Long,
	conFoco: () -> Boolean,
	elegido: () -> Boolean,
	accent: Color,
	alto: Dp,
) {
	val ahora = franja?.ahora
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.height(alto)
			// El fondo y el anillo se pintan aquí, leyendo el foco dentro del
			// dibujo: así una flecha repinta, pero no recompone.
			.drawBehind {
				val radio = CornerRadius(7.dp.toPx())
				drawRoundRect(
					color = if (elegido()) LiveTvPaleta.elevado else LiveTvPaleta.mosaico,
					cornerRadius = radio,
				)
				if (conFoco()) {
					val grosor = 2.dp.toPx()
					drawRoundRect(
						color = LiveTvPaleta.tinta,
						topLeft = Offset(grosor / 2, grosor / 2),
						size = Size(size.width - grosor, size.height - grosor),
						cornerRadius = radio,
						style = Stroke(width = grosor),
					)
				}
			}
			.padding(horizontal = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(
			text = canal.number?.toString() ?: "",
			color = LiveTvPaleta.tintaApagada,
			fontSize = 13.sp,
			maxLines = 1,
			// **Ancho mínimo, no fijo.** Los 48 px del lienzo dan para tres
			// cifras, y el lineup de la oficina tiene un 3040 que salía
			// recortado a «304» — un número de canal equivocado, que es peor
			// que uno feo: el abonado lo teclea. Con `widthIn` los de tres
			// cifras siguen alineados y el de cuatro se lleva lo que necesita.
			modifier = Modifier.widthIn(min = 24.dp),
		)

		// El hueco del logo, siempre del mismo tamaño. Sin logo, las iniciales.
		Box(
			modifier = Modifier.width(42.dp).height(25.dp),
			contentAlignment = Alignment.Center,
		) {
			LogoDeCanal(channel = canal, tamanoTexto = 12.sp, fondo = Color.Transparent)
		}

		Spacer(modifier = Modifier.width(7.dp))

		Column(modifier = Modifier.weight(1f)) {
			Text(
				text = canal.name,
				color = LiveTvPaleta.tinta,
				fontSize = 14.sp,
				// **Con la interlínea del lienzo y sin el relleno de fuente**,
				// que es lo que recortaba el último renglón del grupo de 20.
				// El lienzo fija 32 y 31 px; Compose, sin decirle nada, usa
				// ~1,35 de la letra **y encima añade el relleno de la fuente**,
				// así que los dos renglones sumaban más de los 70 px de la
				// ficha y el nombre del programa del canal 310 salía cortado
				// por la mitad. Atar sólo la interlínea no bastó: medido en la
				// tele virtual, seguía cortándose.
				style = RENGLON_CEÑIDO,
				lineHeight = 16.sp,
				fontWeight = FontWeight.Medium,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			Text(
				text = ahora?.titulo ?: "Sin programación",
				color = if (ahora != null) LiveTvPaleta.tintaApagada else LiveTvPaleta.tintaSutil,
				fontSize = 13.sp,
				style = RENGLON_CEÑIDO,
				lineHeight = 15.5.sp,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}

		if (ahora != null) {
			Spacer(modifier = Modifier.width(7.dp))
			Column(
				modifier = Modifier.width(68.dp),
				horizontalAlignment = Alignment.End,
			) {
				Text(
					text = "hasta ${hora(ahora.finMs)}",
					color = LiveTvPaleta.tintaApagada,
					fontSize = 12.sp,
					maxLines = 1,
				)
				Spacer(modifier = Modifier.height(3.dp))
				// La pista de avance es el único sitio donde el acento del ISP
				// dice algo en vez de decorar, igual que en la ficha de hoy.
				Box(
					modifier = Modifier
						.fillMaxWidth()
						.height(3.dp)
						.clip(RoundedCornerShape(50))
						.background(LiveTvPaleta.elevado),
				) {
					Box(
						modifier = Modifier
							.fillMaxWidth(ahora.progreso(ahoraMs))
							.fillMaxHeight()
							.background(if (elegido()) LiveTvPaleta.tinta else accent),
					)
				}
			}
		}
	}
}

/**
 * El canal elegido: su imagen, qué dan ahora y qué le queda.
 *
 * **Sin guía no se queda vacío**: se conservan la imagen y el nombre, y el
 * hueco de abajo dice que ese canal no tiene programación. Es el estado
 * `G1SinDatos` del diseño, y es el que van a ver **todos los sites de hoy**: ni
 * uno publica EPG todavía.
 */
@Composable
private fun PanelDelCanal(
	canal: ChannelProfile?,
	enReposo: ChannelProfile?,
	franja: FranjaEpg?,
	siguen: List<Programa>,
	foco: FocoG1,
	/** Si no, ningún anillo: el foco se fue a la barra de la app. */
	pantallaConFoco: Boolean,
	/** Cuántos renglones de guía caben enteros: el foco no puede pasar de ahí. */
	alCaber: (Int) -> Unit,
	ahoraMs: Long,
	accent: Color,
	modifier: Modifier = Modifier,
) {
	// **Se enseña lo que cabe entero, y no uno más.** Antes se desplazaba,
	// porque una `Column` que no cabe deja de dibujar lo de abajo sin avisar.
	// El precio era que el último renglón salía partido por la mitad: medido
	// en la tele virtual, 20 px de los 30 que mide. Ahora el panel cuenta
	// cuántos caben —contando los 18 dp que añade un cambio de día— y enseña
	// ese prefijo; el foco no puede pasar de ahí, que es lo que permite quitar
	// el desplazamiento sin esconder nada que se pueda elegir.
	Column(modifier = modifier) {
		// **El distintivo sólo con imagen**, y es un defecto medido el 01-ene
		// en la tele virtual con un canal de dirección muerta: el recuadro era
		// negro con las iniciales del canal y encima, en rojo, «En vivo». Al
		// abonado se le estaba diciendo lo contrario de lo que veía, en la
		// única pantalla donde podría haberse enterado de que ese canal no
		// entra. Mientras sintoniza tampoco: un distintivo que parpadea en
		// cada movimiento del foco es peor que ninguno.
		var hayImagen by remember(enReposo?.id) { mutableStateOf(false) }
		Box {
			AdelantoDeCanal(
				channel = enReposo,
				onImagen = { hayImagen = it },
				modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
			)
			if (hayImagen) Text(
				text = "En vivo",
				color = LiveTvPaleta.tinta,
				fontSize = 12.sp,
				fontWeight = FontWeight.Medium,
				modifier = Modifier
					.padding(7.dp)
					.clip(RoundedCornerShape(50))
					.background(LiveTvPaleta.enVivo)
					.padding(horizontal = 7.dp, vertical = 1.dp),
			)
		}

		Spacer(modifier = Modifier.height(7.dp))

		val ahora = franja?.ahora
		Text(
			text = canal?.let { c -> listOfNotNull(c.number?.toString(), c.name).joinToString(" · ") }
				.orEmpty(),
			color = LiveTvPaleta.tintaApagada,
			fontSize = 13.sp,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
		)
		Text(
			text = ahora?.titulo ?: canal?.name.orEmpty(),
			color = LiveTvPaleta.tinta,
			fontSize = 17.sp,
			fontWeight = FontWeight.Bold,
			maxLines = 2,
			overflow = TextOverflow.Ellipsis,
		)

		if (ahora == null) {
			Spacer(modifier = Modifier.height(8.dp))
			Text(
				text = "Este canal no tiene programación disponible.",
				color = LiveTvPaleta.tintaApagada,
				fontSize = 13.sp,
			)
			return@Column
		}

		Text(
			text = "${hora(ahora.inicioMs)} – ${hora(ahora.finMs)} · ${ahora.restanteMin(ahoraMs)} min",
			color = LiveTvPaleta.tintaApagada,
			fontSize = 12.sp,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
		)
		Spacer(modifier = Modifier.height(4.dp))
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.height(3.dp)
				.clip(RoundedCornerShape(50))
				.background(LiveTvPaleta.elevado),
		) {
			Box(
				modifier = Modifier
					.fillMaxWidth(ahora.progreso(ahoraMs))
					.fillMaxHeight()
					.background(accent),
			)
		}

		Spacer(modifier = Modifier.height(8.dp))

		// **El hueco que queda, y ni un dp más.** Con peso, este contenedor
		// recibe un alto de verdad —el que sobra bajo la imagen y el título—,
		// que es lo que permite contar cuántos renglones caben enteros. Dentro
		// de un desplazamiento no lo recibiría: allí el alto es infinito.
		BoxWithConstraints(modifier = Modifier.weight(1f)) {
		val alturaDeLaGuia = maxHeight
		Column {

		// Lo que sigue, con su corte de día. El corte lo decide
		// `hayCambioDeDia`, que está en el módulo y probado: a las 23:30, lo
		// que empieza a las 00:30 es mañana aunque sólo haya pasado una hora.
		//
		// **Se calcula una vez por canal y no en cada dibujado**: cada llamada
		// son dos conversiones de `java.time`, y diez renglones recorriendo la
		// lista salían a veinte por fotograma.
		val zona = remember { ZoneId.systemDefault() }
		val cortes = remember(siguen, ahora.inicioMs, zona) {
			var anterior = ahora.inicioMs
			siguen.map { programa ->
				hayCambioDeDia(anterior, programa.inicioMs, zona).also {
					anterior = programa.inicioMs
				}
			}
		}
		// Cuántos caben enteros, contando el renglón de «Mañana».
		val visibles = cuantosCaben(cortes, alturaDeLaGuia)
		LaunchedEffect(visibles) { alCaber(visibles) }

		siguen.take(visibles).forEachIndexed { i, programa ->
			if (cortes[i]) {
				Text(
					text = "Mañana",
					color = LiveTvPaleta.tinta,
					fontSize = 12.sp,
					fontWeight = FontWeight.Bold,
					modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
				)
			}

			val conFoco = pantallaConFoco && foco.zona == ZonaG1.GUIA && foco.programa == i
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.height(21.dp)
					.clip(RoundedCornerShape(5.dp))
					.then(
						if (conFoco) Modifier
							.background(LiveTvPaleta.elevado)
							.border(2.dp, LiveTvPaleta.tinta, RoundedCornerShape(5.dp))
						else Modifier,
					)
					.padding(horizontal = 4.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(
					text = hora(programa.inicioMs),
					color = LiveTvPaleta.tintaApagada,
					fontSize = 12.sp,
					maxLines = 1,
					modifier = Modifier.width(34.dp),
				)
				Text(
					text = programa.titulo,
					color = LiveTvPaleta.tinta,
					fontSize = 13.sp,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
		}
		}
	}
}

/**
 * Cuántos programas de la guía caben enteros en [alto].
 *
 * Un renglón mide 21 dp y un cambio de día añade 18 por delante, así que no
 * vale dividir: hay que ir sumando. Se para en el primero que no quepa entero,
 * porque medio renglón no es información, es una pantalla rota.
 */
private fun cuantosCaben(cortes: List<Boolean>, alto: Dp): Int {
	var usado = 0.dp
	cortes.forEachIndexed { i, hayCorte ->
		val pide = (if (hayCorte) ALTO_CORTE_DE_DIA else 0.dp) + ALTO_FILA_GUIA
		if (usado + pide > alto) return i
		usado += pide
	}
	return cortes.size
}

/** 21 dp de renglón, 18 de la cabecera «Mañana» con sus dos huecos. */
private val ALTO_FILA_GUIA = 21.dp
private val ALTO_CORTE_DE_DIA = 18.dp

private val FORMATO_HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

private fun hora(ms: Long): String =
	Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(FORMATO_HORA)
