package org.jellyfin.androidtv.ui.perfiles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import org.jellyfin.androidtv.ui.livetv.LiveTvPaleta

/**
 * Un aviso a pantalla completa con dos salidas, y el foco puesto en la de
 * volver atrás.
 *
 * ## Por qué el foco empieza en «Cancelar»
 *
 * Porque el único aviso que hoy usa esta pantalla es el de borrar un perfil, y
 * **borrar no se deshace desde ninguna de las cuatro apps**. Si el foco
 * empezara en «Sí, borrar», ACEPTAR dos veces seguidas —que es exactamente lo
 * que hace quien va rápido con un mando— borraría un perfil sin que nadie
 * leyera nada.
 *
 * El texto de confirmación **nombra al perfil**, y eso tampoco es decoración:
 * un «¿seguro?» sin nombre se contesta que sí por costumbre, y quien lo lee ya
 * no sabe cuál eligió. Lo pidió Edgar después de probar Samsung.
 *
 * ## Y hay avisos de una sola salida (01-ene)
 *
 * Un aviso que sólo informa —«el proveedor no permite ese cambio»— no tiene dos
 * respuestas: tiene una. Hasta hoy esta pantalla dibujaba los dos botones
 * siempre, así que [TramiteEnPantalla] le pasaba **el mismo texto dos veces** y
 * el abonado leía «Cancelar» encima de «Cancelar». Medido el 01-ene en el
 * Android TV virtual, pidiéndole un PIN a un perfil infantil: el panel contesta
 * 409 y la pantalla salía con los dos.
 *
 * Con [textoDeSeguir] nulo se dibuja sólo la salida, que además es donde ya
 * estaba el foco.
 */
@Composable
fun PantallaDeAviso(
	titulo: String,
	cuerpo: String,
	textoDeVolver: String,
	onVolver: () -> Unit,
	textoDeSeguir: String? = null,
	onSeguir: (() -> Unit)? = null,
	modifier: Modifier = Modifier,
	destructivo: Boolean = false,
) {
	val volver = remember { FocusRequester() }
	LaunchedEffect(Unit) { runCatching { volver.requestFocus() } }

	Box(
		modifier = modifier.fillMaxSize().background(LiveTvPaleta.fondo),
		contentAlignment = Alignment.Center,
	) {
		Column(
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(12.dp),
			modifier = Modifier.width(560.dp),
		) {
			Text34(titulo)
			Spacer(Modifier.height(6.dp))
			Text15(cuerpo)
			Spacer(Modifier.height(22.dp))
			BotonDeFila(
				texto = textoDeVolver,
				onClick = onVolver,
				modifier = Modifier.focusRequester(volver),
			)
			if (textoDeSeguir != null && onSeguir != null) {
				BotonDeFila(
					texto = textoDeSeguir,
					onClick = onSeguir,
					destructivo = destructivo,
				)
			}
		}
	}
}
