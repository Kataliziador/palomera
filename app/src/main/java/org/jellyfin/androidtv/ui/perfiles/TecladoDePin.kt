package org.jellyfin.androidtv.ui.perfiles

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.livetv.LiveTvPaleta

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

	// Un PIN rechazado se borra solo. Dejarlo puesto obliga a borrar cuatro
	// veces antes de reintentar, y con un mando eso son cuatro pulsaciones que
	// no sirven para nada.
	LaunchedEffect(mensajeDeError) { if (mensajeDeError != null) marcado = "" }

	LaunchedEffect(bloqueado) { if (!bloqueado) runCatching { primera.requestFocus() } }

	Box(
		modifier = modifier.fillMaxSize().background(LiveTvPaleta.fondo),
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
				repeat(LARGO) { i ->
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
				if (mensajeDeError != null) {
					Text(
						text = mensajeDeError,
						color = LiveTvPaleta.aviso,
						fontSize = 15.sp,
						textAlign = TextAlign.Center,
					)
				}
			}

			if (!bloqueado) {
				// Tres filas de tres y una última con 0, borrar y aceptar. Es la
				// disposición del teléfono, que es la que todo el mundo ya sabe.
				listOf("123", "456", "789").forEachIndexed { fila, cifras ->
					Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
						cifras.forEachIndexed { col, c ->
							TeclaDePin(
								etiqueta = c.toString(),
								habilitada = !esperando,
								onClick = { if (marcado.length < LARGO) marcado += c },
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

				Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					TeclaDePin(
						etiqueta = "⌫",
						habilitada = !esperando && marcado.isNotEmpty(),
						onClick = { marcado = marcado.dropLast(1) },
					)
					TeclaDePin(
						etiqueta = "0",
						habilitada = !esperando,
						onClick = { if (marcado.length < LARGO) marcado += '0' },
					)
					TeclaDePin(
						etiqueta = "✓",
						// **Sólo con los cuatro dígitos.** El panel rechaza
						// cualquier otra longitud (§6), así que mandar tres
						// gastaría un intento del abonado por nada.
						habilitada = !esperando && marcado.length == LARGO,
						onClick = { onAceptar(marcado) },
					)
				}
			}
		}
	}
}

@Composable
private fun TeclaDePin(
	etiqueta: String,
	habilitada: Boolean,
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
			.focusable(enabled = true, interactionSource = interactions)
			.clickable(
				enabled = habilitada,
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
			color = if (habilitada) LiveTvPaleta.tinta else LiveTvPaleta.tintaSutil,
			fontSize = 24.sp,
			fontWeight = FontWeight.Medium,
		)
	}
}

/** Lo fija el contrato: cuatro cifras, sólo números (§6). */
private const val LARGO = 4
