package org.jellyfin.androidtv.ui.perfiles

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.Text
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import org.jellyfin.androidtv.ui.livetv.digitoDe
import org.jellyfin.androidtv.ui.livetv.LiveTvPaleta
import org.jellyfin.livetv.perfiles.MarcadoDePin

/**
 * El teclado del PIN: cuatro cifras, manejado con la cruceta.
 *
 * ## Por qué la app pinta su propio teclado
 *
 * **Lo exige el contrato** (`PERFILES_SCHEMA.md` §6) y no es un capricho de
 * estilo: la mayoría de los mandos de Roku **no tienen cifras**, y en Tizen y
 * webOS el teclado del sistema tapa media pantalla y no se maneja con el mando.
 * Con longitud fija de 4 cada plataforma puede entrar sola al cuarto dígito.
 *
 * En Android TV el mando sí suele traer cifras, y por eso **las teclas numéricas
 * del mando también escriben aquí** — pero la rejilla tiene que estar igualmente,
 * porque hay mandos de caja de ISP que no las traen.
 *
 * ## La decisión de forma que importa
 *
 * **Los dígitos tecleados se ven como puntos, no como cifras.** A tres metros y
 * en una sala con gente, un PIN en claro en la pantalla del televisor no es un
 * PIN. Se enseña cuántos van, que es lo único que el abonado necesita saber.
 *
 * ## Lo que esta pantalla no decide
 *
 * Si un PIN equivocado deja volver a teclear o no. Eso lo dice
 * `AccesoAPerfiles.dejaTeclearDeNuevo` —un 422 sí, un 423 no (§6 y §9)— y llega
 * aquí ya decidido en [mensajeDeError] y [bloqueado]. Repartir esa regla por la
 * interfaz es justo lo que costó caro dos veces en la puerta de la sesión.
 */
@Composable
fun TecladoDePin(
	titulo: String,
	onAceptar: (String) -> Unit,
	modifier: Modifier = Modifier,
	/** Lo que contestó el panel la última vez, ya traducido a texto. */
	mensajeDeError: String? = null,
	/** Con un 423 no se vuelve a ofrecer el teclado (§6). */
	bloqueado: Boolean = false,
	/** Mientras el panel no conteste, ni se teclea ni se reenvía. */
	esperando: Boolean = false,
) {
	var marcado by remember { mutableStateOf("") }
	val primera = remember { FocusRequester() }
	// El manejador de teclas se declara antes que la rejilla, así que recibe
	// la acción por aquí en vez de duplicar la regla de `MarcadoDePin`.
	var marcarCifra by remember { mutableStateOf<((Char) -> Unit)?>(null) }

	// **Abre con el «1» marcado, y eso hay que dejarlo escrito porque costó
	// tres intentos creer lo contrario.** El 01-ene, en la tele virtual, esta
	// rejilla abría con las nueve teclas apagadas, y la pantalla de perfiles
	// igual. No es de la app: era la prueba.
	//
	// El emulador arranca en **modo táctil** —`mInTouchMode=true`, leído de
	// `dumpsys window -a`— y navegarlo con `input tap` lo mantiene ahí. En
	// modo táctil lo que es enfocable por `clickable` no recibe el foco y
	// `requestFocus()` **no lanza ningún error**: por eso 25 peticiones
	// seguidas salieron «bien» y ninguna tecla se encendió. Una flecha del
	// mando saca al sistema de ese modo, y entonces esta línea funciona a la
	// primera. Medido el 02-ene: con `mInTouchMode=false` y sin un solo
	// toque, la pantalla de perfiles abre con el anillo en la primera ficha y
	// esta rejilla con el «1».
	//
	// **Una caja de verdad no está en ese modo**: no tiene pantalla táctil.
	// Lo que sí hay que recordar es que una prueba hecha a toques no puede
	// juzgar el foco inicial de nada.
	LaunchedEffect(bloqueado) { if (!bloqueado) runCatching { primera.requestFocus() } }

	Box(
		modifier = modifier
			.fillMaxSize()
			.background(LiveTvPaleta.fondo)
			// **Las cifras del mando escriben**, que es lo que este archivo
			// llevaba escrito desde el principio y no hacía: no existía
			// ningún manejador de teclas. Medido el 01-ene, teclear el PIN
			// con los números del mando no ponía ni un punto, y había que
			// llegar a cada cifra con la cruceta.
			//
			// La rejilla se queda —hay mandos de caja de ISP sin cifras, y en
			// Roku la mayoría no las tiene—, pero quien las tenga no debería
			// recorrer un teclado en pantalla para teclear cuatro números.
			//
			// Se atiende al **bajar** y se reusa `digitoDe`, que ya traduce
			// las dos filas de cifras que manda un mando.
			.onKeyEvent { evento ->
				if (evento.type != KeyEventType.KeyDown) return@onKeyEvent false
				if (bloqueado || esperando) return@onKeyEvent false
				val c = digitoDe(evento.key) ?: return@onKeyEvent false
				marcarCifra?.invoke(c)
				true
			},
		contentAlignment = Alignment.Center,
	) {
		Column(horizontalAlignment = Alignment.CenterHorizontally) {
			Text(
				text = titulo,
				color = LiveTvPaleta.tinta,
				fontSize = 30.sp,
				fontWeight = FontWeight.SemiBold,
				textAlign = TextAlign.Center,
			)

			Spacer(Modifier.height(20.dp))

			// Los cuatro puntos. Van siempre los cuatro para que el abonado vea
			// cuántos faltan, no sólo cuántos lleva.
			Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
				repeat(MarcadoDePin.LARGO) { i ->
					Box(
						modifier = Modifier
							.size(16.dp)
							.clip(CircleShape)
							.background(
								if (i < marcado.length) LiveTvPaleta.tinta else LiveTvPaleta.mosaico
							),
					)
				}
			}

			Spacer(Modifier.height(18.dp))

			// Un hueco fijo para el mensaje: sin él, la rejilla salta hacia
			// abajo en cuanto aparece un error, y el foco se mueve bajo el dedo.
			Box(modifier = Modifier.height(44.dp).width(380.dp), contentAlignment = Alignment.Center) {
				// **Y el mismo hueco dice que está trabajando** (26-dic, Edgar lo
				// pidió para las tres apps). Hasta hoy, entre el último dígito y
				// el inicio no se veía nada: medido en la Skyworth, **756 ms** de
				// pantalla quieta con los puntos apagándose y ni una palabra.
				//
				// Quién gana lo decide [avisoDelTeclado], que tiene pruebas: el
				// error es del intento anterior, y leerlo mientras se comprueba
				// el de ahora le diría «PIN incorrecto» a quien tecleó bien.
				when (avisoDelTeclado(esperando, mensajeDeError != null)) {
					AvisoDelTeclado.ENTRANDO -> Text(
						text = stringResource(R.string.livetv_perfiles_entrando),
						// Tinta y no ámbar: no ha pasado nada malo.
						color = LiveTvPaleta.tinta,
						fontSize = 15.sp,
						textAlign = TextAlign.Center,
					)

					AvisoDelTeclado.ERROR -> Text(
						text = mensajeDeError.orEmpty(),
						color = LiveTvPaleta.aviso,
						fontSize = 15.sp,
						textAlign = TextAlign.Center,
					)

					AvisoDelTeclado.NINGUNO -> Unit
				}
			}

			if (!bloqueado) {
				// Tres filas de tres y una última con 0, borrar y aceptar. Es la
				// disposición del teléfono, que es la que todo el mundo ya sabe.
				// Una cifra: se marca y, **si con ella se completan las cuatro, se
				// manda sola**. La regla vive en `MarcadoDePin`, con pruebas,
				// porque equivocarse gasta intentos del abonado y §6 sólo le da
				// cinco.
				val marcar: (Char) -> Unit = { c ->
					if (!esperando) {
						val paso = MarcadoDePin.marca(marcado, c)
						if (paso.envia) {
							// **Se vacía al mandarlo, no al volver el error**, y
							// eso evita un atasco: si el panel no manda
							// `intentosRestantes`, el texto del error es el mismo
							// las cinco veces, así que un borrado disparado por
							// el cambio de ese texto no se dispararía la segunda
							// vez y el teclado se quedaría con cuatro dígitos
							// puestos y ninguna tecla que hiciera nada.
							//
							// Vaciar aquí tiene además el sentido que se ve en la
							// tele: los puntos apagándose **son** la señal de que
							// se mandó.
							marcado = ""
							onAceptar(paso.texto)
						} else {
							marcado = paso.texto
						}
					}
				}
				marcarCifra = marcar

				listOf("123", "456", "789").forEachIndexed { fila, cifras ->
					Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
						cifras.forEachIndexed { col, c ->
							TeclaDePin(
								etiqueta = c.toString(),
								apagada = esperando,
								onClick = { marcar(c) },
								modifier = if (fila == 0 && col == 0) {
									Modifier.focusRequester(primera)
								} else {
									Modifier
								},
							)
						}
					}
					Spacer(Modifier.height(12.dp))
				}

				// **Sin tecla de aceptar.** Con cuatro dígitos puestos no queda
				// ninguna decisión que confirmar, y bajar hasta la palomita con
				// la cruceta eran tres o cuatro pulsaciones de más. Lo pidió
				// Edgar el 22-dic y es lo que §6 describe.
				Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					TeclaDePin(
						etiqueta = "0",
						apagada = esperando,
						onClick = { marcar('0') },
					)
					TeclaDePin(
						etiqueta = "⌫",
						// Nunca se apaga aunque no haya nada que borrar: una
						// tecla apagada deja de ser enfocable y el foco saltaría
						// fuera de la rejilla justo al vaciarla.
						apagada = esperando,
						onClick = { if (!esperando) marcado = MarcadoDePin.borra(marcado).texto },
					)
				}
			}
		}
	}
}

@Composable
private fun TeclaDePin(
	etiqueta: String,
	/**
	 * Si se pinta apagada. **No deja de ser pulsable ni enfocable por esto**: lo
	 * único que cambia es el color, y quien decide si la pulsación hace algo es
	 * el `onClick`. Apagarla de verdad la sacaría del recorrido del foco.
	 */
	apagada: Boolean,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val interactions = remember { MutableInteractionSource() }
	val enfocada by interactions.collectIsFocusedAsState()

	Box(
		modifier = modifier
			.size(64.dp)
			.clip(RoundedCornerShape(10.dp))
			.background(if (enfocada) LiveTvPaleta.elevado else LiveTvPaleta.mosaico)
			.then(
				if (enfocada) Modifier.border(BorderStroke(2.dp, Color.White), RoundedCornerShape(10.dp))
				else Modifier
			)
			// **Sólo `clickable`, nunca también `focusable`.** `clickable` ya es
			// enfocable por sí mismo, así que los dos juntos apilan dos destinos
			// de foco: el primer clic del mando mueve el foco del exterior al
			// interior y **sólo el segundo pulsa**. Edgar lo vio en la Skyworth
			// el 22-dic —«había que presionarlo 2 veces seguidas»— y la causa se
			// encontró por contraste: la ficha de `PantallaDePerfiles` lleva sólo
			// `clickable` y responde a la primera.
			//
			// Y va **siempre habilitado**, con la guarda dentro de `onClick`: un
			// `clickable(enabled = false)` deja de ser enfocable, así que apagar
			// una tecla mueve el foco a otra bajo el dedo del abonado.
			.clickable(
				interactionSource = interactions,
				indication = null,
				onClick = onClick,
			)
			.padding(4.dp),
		contentAlignment = Alignment.Center,
	) {
		Text(
			text = etiqueta,
			// Una tecla apagada se sigue viendo, pero no se lee a plena tinta:
			// esconderla movería la rejilla y el foco con ella.
			color = if (apagada) LiveTvPaleta.tintaSutil else LiveTvPaleta.tinta,
			fontSize = 24.sp,
			fontWeight = FontWeight.Medium,
		)
	}
}
