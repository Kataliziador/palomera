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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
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
import org.jellyfin.androidtv.ui.livetv.LiveTvPaleta
import org.jellyfin.livetv.perfiles.ListaDePerfiles
import org.jellyfin.livetv.perfiles.Perfil

/**
 * «Administrar perfiles»: la lista, pero para tocarla en vez de para entrar.
 *
 * ## Por qué es una pantalla aparte y no la misma con un modo
 *
 * Porque **la misma pulsación tiene que hacer cosas distintas**: en
 * «¿Quién está viendo?» elegir un perfil cambia la sesión de la tele, y aquí
 * abre su ficha para cambiarle el nombre o borrarlo. Un modo compartido
 * convierte eso en una variable, y la variable se lee mal un día — el día en
 * que alguien borra el perfil al que quería entrar.
 *
 * ## Qué se enseña y qué no
 *
 * - **«Crear perfil» sólo si cabe** (`puedeCrear`). Esconderlo no impide nada:
 *   el tope lo hace cumplir el panel con su 409, porque dos teles a la vez ven
 *   el mismo hueco libre. Esconderlo evita ofrecer algo que va a fallar.
 * - **El PIN de adultos sólo si el plan los trae** (`adultosIncluidos`). Sin
 *   ellos no hay nada que proteger y la fila sería un misterio.
 * - **El perfil principal no se puede borrar** (§6 del contrato), así que su
 *   ficha lo dice en vez de ofrecer un botón que el panel rechazaría.
 */
@Composable
fun PantallaDeAdministrar(
	lista: ListaDePerfiles,
	onEditar: (Perfil) -> Unit,
	onCrear: () -> Unit,
	onPinDeAdultos: () -> Unit,
	modifier: Modifier = Modifier,
	/**
	 * Nulo cuando el control parental está cerrado.
	 *
	 * Cuando no lo está —hay un perfil infantil y el principal no tiene PIN—
	 * esta pantalla **lo dice y ofrece arreglarlo aquí mismo**. El contrato lo
	 * pide así a propósito: «un aviso que se puede resolver en el sitio donde
	 * aparece, no un error». Los contratos que ya estaban mal no se rompen —el
	 * de la oficina es uno—, pero tampoco se callan: desde «Peques» se entra a
	 * «Oficina» sin que nadie pida nada.
	 */
	onCerrarParental: (() -> Unit)? = null,
	nombreDelPrincipal: String? = null,
) {
	Box(
		modifier = modifier
			.fillMaxSize()
			.background(LiveTvPaleta.fondo),
		contentAlignment = Alignment.Center,
	) {
		Column(horizontalAlignment = Alignment.CenterHorizontally) {
			Text34(stringResource(R.string.livetv_perfiles_administrar_titulo))

			Spacer(Modifier.height(10.dp))
			Text15(stringResource(R.string.livetv_perfiles_administrar_ayuda))

			if (onCerrarParental != null) {
				Spacer(Modifier.height(18.dp))
				Text(
					text = stringResource(R.string.livetv_perfiles_parental_abierto),
					color = LiveTvPaleta.aviso,
					fontSize = 15.sp,
					textAlign = TextAlign.Center,
				)
				Spacer(Modifier.height(12.dp))
				BotonDeFila(
					texto = stringResource(
						R.string.livetv_perfiles_arreglar_parental,
						nombreDelPrincipal.orEmpty(),
					),
					onClick = onCerrarParental,
				)
			}

			Spacer(Modifier.height(40.dp))

			// Mismo gesto que en la pantalla de elegir: el foco va a la primera
			// ficha, porque el contenedor no lo cede solo.
			val primera = remember { FocusRequester() }
			LaunchedEffect(lista.perfiles.size) {
				if (lista.perfiles.isNotEmpty()) runCatching { primera.requestFocus() }
			}

			Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
				lista.perfiles.forEachIndexed { indice, perfil ->
					FichaParaEditar(
						perfil = perfil,
						onClick = { onEditar(perfil) },
						modifier = if (indice == 0) Modifier.focusRequester(primera) else Modifier,
					)
				}
				if (lista.puedeCrear) {
					FichaDeCrear(onClick = onCrear)
				}
			}

			if (lista.adultosIncluidos) {
				Spacer(Modifier.height(44.dp))
				BotonDeFila(
					texto = stringResource(R.string.livetv_perfiles_pin_adultos_boton),
					onClick = onPinDeAdultos,
				)
			}
		}
	}
}

@Composable
private fun FichaParaEditar(
	perfil: Perfil,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val interactions = remember { MutableInteractionSource() }
	val enfocada by interactions.collectIsFocusedAsState()

	Column(
		modifier = modifier
			.width(176.dp)
			.clickable(interactionSource = interactions, indication = null, onClick = onClick),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Box(
			modifier = Modifier
				.size(132.dp)
				.scale(if (enfocada) 1.06f else 1f)
				.clip(CircleShape)
				.background(if (enfocada) LiveTvPaleta.elevado else LiveTvPaleta.mosaico)
				.then(
					if (enfocada) Modifier.border(BorderStroke(2.dp, Color.White), CircleShape)
					else Modifier
				),
			contentAlignment = Alignment.Center,
		) {
			Text(
				text = perfil.iniciales,
				color = LiveTvPaleta.tinta,
				fontSize = 44.sp,
				fontWeight = FontWeight.SemiBold,
			)
		}
		Spacer(Modifier.height(14.dp))
		Text(
			text = perfil.nombre,
			color = if (enfocada) LiveTvPaleta.tinta else LiveTvPaleta.tintaApagada,
			fontSize = 17.sp,
			textAlign = TextAlign.Center,
		)
		Spacer(Modifier.height(4.dp))
		// **La etiqueta dice lo que distingue a este perfil de los demás**, y el
		// principal se queda con la suya aunque también tenga PIN: lo que importa
		// saber de él es que no se puede borrar.
		val etiqueta = when {
			perfil.principal -> stringResource(R.string.livetv_perfiles_principal)
			perfil.infantil -> stringResource(R.string.livetv_perfiles_infantil)
			perfil.tienePin -> stringResource(R.string.livetv_perfiles_con_pin)
			else -> null
		}
		Text(
			text = etiqueta.orEmpty(),
			color = LiveTvPaleta.tintaSutil,
			fontSize = 13.sp,
		)
	}
}

@Composable
private fun FichaDeCrear(onClick: () -> Unit) {
	val interactions = remember { MutableInteractionSource() }
	val enfocada by interactions.collectIsFocusedAsState()

	Column(
		modifier = Modifier
			.width(176.dp)
			.clickable(interactionSource = interactions, indication = null, onClick = onClick),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Box(
			modifier = Modifier
				.size(132.dp)
				.scale(if (enfocada) 1.06f else 1f)
				.clip(CircleShape)
				.background(if (enfocada) LiveTvPaleta.elevado else LiveTvPaleta.hueco)
				.then(
					if (enfocada) Modifier.border(BorderStroke(2.dp, Color.White), CircleShape)
					else Modifier.border(BorderStroke(1.dp, LiveTvPaleta.elevado), CircleShape)
				),
			contentAlignment = Alignment.Center,
		) {
			Text(
				text = "+",
				color = LiveTvPaleta.tinta,
				fontSize = 48.sp,
				fontWeight = FontWeight.Light,
			)
		}
		Spacer(Modifier.height(14.dp))
		Text(
			text = stringResource(R.string.livetv_perfiles_crear),
			color = if (enfocada) LiveTvPaleta.tinta else LiveTvPaleta.tintaApagada,
			fontSize = 17.sp,
			textAlign = TextAlign.Center,
		)
	}
}

/** Botón ancho de una fila, el mismo que usan la ficha de edición y los avisos. */
@Composable
internal fun BotonDeFila(
	texto: String,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	destructivo: Boolean = false,
) {
	val interactions = remember { MutableInteractionSource() }
	val enfocado by interactions.collectIsFocusedAsState()

	Box(
		modifier = modifier
			.width(420.dp)
			.clip(RoundedCornerShape(8.dp))
			.background(if (enfocado) LiveTvPaleta.elevado else LiveTvPaleta.mosaico)
			.then(
				if (enfocado) Modifier.border(
					BorderStroke(2.dp, Color.White),
					RoundedCornerShape(8.dp),
				) else Modifier
			)
			.clickable(interactionSource = interactions, indication = null, onClick = onClick)
			.padding(horizontal = 24.dp, vertical = 14.dp),
		contentAlignment = Alignment.Center,
	) {
		Text(
			text = texto,
			color = when {
				destructivo && enfocado -> LiveTvPaleta.enVivo
				destructivo -> LiveTvPaleta.enVivo.copy(alpha = 0.82f)
				enfocado -> LiveTvPaleta.tinta
				else -> LiveTvPaleta.tintaApagada
			},
			fontSize = 17.sp,
			textAlign = TextAlign.Center,
		)
	}
}

@Composable
internal fun Text34(texto: String) = Text(
	text = texto,
	color = LiveTvPaleta.tinta,
	fontSize = 34.sp,
	fontWeight = FontWeight.SemiBold,
	textAlign = TextAlign.Center,
)

@Composable
internal fun Text15(texto: String) = Text(
	text = texto,
	color = LiveTvPaleta.tintaSutil,
	fontSize = 15.sp,
	textAlign = TextAlign.Center,
)
