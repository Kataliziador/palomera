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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.livetv.LiveTvPaleta

/**
 * La ficha de un perfil: crear uno nuevo o cambiar uno que existe.
 *
 * ## El nombre se tiene que ver mientras se escribe
 *
 * **Lo encontró Edgar probando Samsung**, y es el defecto más barato de cometer
 * que hay en esta pantalla: un campo de texto sin color explícito hereda el del
 * tema, y sobre el fondo oscuro de la sección sale blanco sobre blanco. El
 * abonado teclea y no ve nada. Así que aquí el color del texto **y el del
 * cursor** se escriben a mano, y no se heredan de nadie.
 *
 * ## Lo que esta pantalla no decide
 *
 * No habla con el panel. Recibe lo que hay y devuelve lo que el abonado pidió;
 * quién manda la petición, qué hace con un 409 y si antes hay que poner el PIN
 * del principal es de [AdministracionDePerfiles]. Separarlo es lo que permite
 * mirar esta pantalla en una tele sin tener que provocar cada error en el panel.
 */
@Composable
fun PantallaDeEdicion(
	nombreInicial: String,
	infantilInicial: Boolean,
	esNuevo: Boolean,
	tienePin: Boolean,
	sePuedeBorrar: Boolean,
	sePuedeCambiarInfantil: Boolean,
	onGuardar: (nombre: String, infantil: Boolean) -> Unit,
	onPonerPin: () -> Unit,
	onQuitarPin: () -> Unit,
	onBorrar: () -> Unit,
	modifier: Modifier = Modifier,
	mensaje: String? = null,
	esperando: Boolean = false,
) {
	var nombre by rememberSaveable { mutableStateOf(nombreInicial) }
	var infantil by rememberSaveable { mutableStateOf(infantilInicial) }

	val primero = remember { FocusRequester() }
	LaunchedEffect(Unit) { runCatching { primero.requestFocus() } }

	Box(
		modifier = modifier.fillMaxSize().background(LiveTvPaleta.fondo),
		contentAlignment = Alignment.Center,
	) {
		Column(
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Text34(
				stringResource(
					if (esNuevo) R.string.livetv_perfiles_nuevo_titulo
					else R.string.livetv_perfiles_editar_titulo
				)
			)
			Spacer(Modifier.height(16.dp))

			CampoDeNombre(
				valor = nombre,
				onValor = { nombre = it },
				modifier = Modifier.focusRequester(primero),
			)

			// **El perfil infantil no se puede apagar desde aquí si ya lo es**,
			// porque dejar de serlo es quitarle a alguien el control parental y
			// eso pasa por el PIN del principal. Lo decide quien llama.
			FilaDeInterruptor(
				texto = stringResource(R.string.livetv_perfiles_es_infantil),
				activo = infantil,
				habilitado = sePuedeCambiarInfantil,
				onCambiar = { infantil = it },
			)

			// **Un perfil infantil no lleva PIN** (`PERFILES_SCHEMA.md` §8,
			// 26-dic), así que aquí no se ofrece ni ponerlo, ni cambiarlo, ni
			// quitarlo. El PIN de un perfil impide que **otro** entre en él, y
			// en el infantil no hay nada que proteger hacia dentro: sólo
			// serviría para que el peque no entrase en el suyo. Lo que protege
			// es el PIN del principal, y ése sigue igual.
			//
			// Mira `infantil`, el del interruptor de arriba, y no el valor con
			// el que se abrió la pantalla: marcarlo le quita el PIN, así que
			// seguir ofreciéndolo hasta guardar sería ofrecer algo que el panel
			// va a deshacer.
			if (!esNuevo && !infantil) {
				BotonDeFila(
					texto = stringResource(
						if (tienePin) R.string.livetv_perfiles_cambiar_pin
						else R.string.livetv_perfiles_poner_pin
					),
					onClick = onPonerPin,
				)
				if (tienePin) {
					BotonDeFila(
						texto = stringResource(R.string.livetv_perfiles_quitar_pin),
						onClick = onQuitarPin,
					)
				}
			}

			Spacer(Modifier.height(8.dp))
			BotonDeFila(
				texto = stringResource(
					when {
						esperando -> R.string.livetv_perfiles_guardando
						esNuevo -> R.string.livetv_perfiles_crear
						else -> R.string.livetv_perfiles_guardar
					}
				),
				onClick = { if (!esperando) onGuardar(nombre, infantil) },
			)

			if (!esNuevo && sePuedeBorrar) {
				BotonDeFila(
					texto = stringResource(R.string.livetv_perfiles_borrar),
					onClick = onBorrar,
					destructivo = true,
				)
			}

			if (mensaje != null) {
				Spacer(Modifier.height(10.dp))
				Text(
					text = mensaje,
					color = LiveTvPaleta.aviso,
					fontSize = 15.sp,
				)
			}
		}
	}
}

/**
 * El campo del nombre.
 *
 * `BasicTextField` y no un `TextField` de Material porque éste trae su propio
 * juego de colores que aquí habría que desmontar entero; con el básico, el
 * color se escribe una vez y es el que se ve.
 */
@Composable
private fun CampoDeNombre(
	valor: String,
	onValor: (String) -> Unit,
	modifier: Modifier = Modifier,
) {
	val foco = LocalFocusManager.current
	val interactions = remember { MutableInteractionSource() }
	val enfocado by interactions.collectIsFocusedAsState()

	Column(modifier = Modifier.width(420.dp)) {
		Text(
			text = stringResource(R.string.livetv_perfiles_nombre),
			color = LiveTvPaleta.tintaSutil,
			fontSize = 13.sp,
		)
		Spacer(Modifier.height(6.dp))
		Box(
			modifier = modifier
				.fillMaxWidth()
				.clip(RoundedCornerShape(8.dp))
				.background(if (enfocado) LiveTvPaleta.elevado else LiveTvPaleta.mosaico)
				.then(
					if (enfocado) Modifier.border(
						BorderStroke(2.dp, Color.White),
						RoundedCornerShape(8.dp),
					) else Modifier
				)
				.padding(horizontal = 18.dp, vertical = 14.dp),
		) {
			BasicTextField(
				value = valor,
				onValueChange = onValor,
				singleLine = true,
				// **Arriba y abajo tienen que sacar del campo.** Medido el
				// 23-dic en el Android TV virtual: sin esto el foco se queda
				// dentro para siempre y con un mando no hay forma de llegar a
				// «Guardar». Un campo de texto se traga las flechas porque en un
				// teléfono sirven para moverse por el texto; en una tele son lo
				// único que hay para moverse por la pantalla.
				//
				// `onPreviewKeyEvent` y no `onKeyEvent`: el campo las consume
				// antes, así que mirarlas después no llega nunca.
				interactionSource = interactions,
				// Los tres colores van a mano. Ver el encabezado del archivo:
				// heredarlos es como el nombre acabó invisible en Samsung.
				textStyle = TextStyle(
					color = LiveTvPaleta.tinta,
					fontSize = 18.sp,
				),
				cursorBrush = SolidColor(LiveTvPaleta.tinta),
				keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
				keyboardActions = KeyboardActions(),
				modifier = Modifier
					.fillMaxWidth()
					.onPreviewKeyEvent { evento ->
						if (evento.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
						when (evento.key) {
							Key.DirectionDown -> {
								foco.moveFocus(FocusDirection.Down)
								true
							}
							Key.DirectionUp -> {
								foco.moveFocus(FocusDirection.Up)
								true
							}
							else -> false
						}
					},
			)
		}
	}
}

@Composable
private fun FilaDeInterruptor(
	texto: String,
	activo: Boolean,
	habilitado: Boolean,
	onCambiar: (Boolean) -> Unit,
) {
	val interactions = remember { MutableInteractionSource() }
	val enfocado by interactions.collectIsFocusedAsState()

	Box(
		modifier = Modifier
			.width(420.dp)
			.clip(RoundedCornerShape(8.dp))
			.background(if (enfocado) LiveTvPaleta.elevado else LiveTvPaleta.mosaico)
			.then(
				if (enfocado) Modifier.border(
					BorderStroke(2.dp, Color.White),
					RoundedCornerShape(8.dp),
				) else Modifier
			)
			.then(
				if (habilitado) {
					Modifier.clickable(
						interactionSource = interactions,
						indication = null,
						onClick = { onCambiar(!activo) },
					)
				} else {
					Modifier
				}
			)
			.padding(horizontal = 24.dp, vertical = 14.dp),
	) {
		Row(
			modifier = Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.SpaceBetween,
			verticalAlignment = Alignment.CenterVertically,
		) {
			Text(
				text = texto,
				color = when {
					!habilitado -> LiveTvPaleta.tintaSutil
					enfocado -> LiveTvPaleta.tinta
					else -> LiveTvPaleta.tintaApagada
				},
				fontSize = 17.sp,
			)
			Text(
				text = stringResource(
					if (activo) R.string.livetv_perfiles_si else R.string.livetv_perfiles_no
				),
				color = if (activo) LiveTvPaleta.tinta else LiveTvPaleta.tintaSutil,
				fontSize = 17.sp,
				fontWeight = if (activo) FontWeight.SemiBold else FontWeight.Normal,
			)
		}
	}
}
