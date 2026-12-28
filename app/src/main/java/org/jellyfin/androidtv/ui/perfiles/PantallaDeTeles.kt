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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.livetv.LiveTvPaleta
import org.jellyfin.livetv.perfiles.ListaDeTeles
import org.jellyfin.livetv.perfiles.Tele

/**
 * «Ya se están usando todas tus televisiones»: cuáles son, y cuál apagar.
 *
 * ## Por qué existe
 *
 * Hasta el 23-dic el cupo lleno era **un aviso de una línea**: «apaga otra y
 * vuelve a intentar». El abonado no sabe cuáles son sus teles, ni cuál de ellas
 * dejó encendida en casa de su hermana, ni cómo apagar una que está a treinta
 * kilómetros. Un aviso que no se puede obedecer es una llamada al proveedor.
 *
 * §9 del contrato ya pedía «ofrecer quitar una», y no había con qué: por eso
 * §9.bis añadió las dos rutas. Esto es la pantalla.
 *
 * ## La suya no se ofrece
 *
 * El contrato es tajante y la razón es sencilla: quitar la caja desde la que
 * está mirando lo deja fuera en el instante en que pulsa, y con el cupo lleno
 * no podría volver a entrar para deshacerlo. Se enseña, marcada, y sin botón.
 */
@Composable
fun PantallaDeTeles(
	lista: ListaDeTeles,
	onQuitar: (Tele) -> Unit,
	onVolver: () -> Unit,
	modifier: Modifier = Modifier,
	mensaje: String? = null,
) {
	val primera = remember { FocusRequester() }
	LaunchedEffect(lista.quitables.size) {
		if (lista.quitables.isNotEmpty()) runCatching { primera.requestFocus() }
	}

	Box(
		modifier = modifier.fillMaxSize().background(LiveTvPaleta.fondo),
		contentAlignment = Alignment.Center,
	) {
		Column(
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(10.dp),
			modifier = Modifier.width(560.dp),
		) {
			Text34(stringResource(R.string.livetv_teles_titulo))
			Spacer(Modifier.height(4.dp))
			Text15(stringResource(R.string.livetv_teles_ayuda))
			Spacer(Modifier.height(18.dp))

			lista.teles.forEachIndexed { indice, tele ->
				val nombre = tele.nombre
					?: stringResource(R.string.livetv_teles_sin_nombre)
				if (tele.esta) {
					// La suya: se enseña para que la cuenta cuadre —si faltara,
					// el abonado contaría una menos de las que el panel dice— y
					// no se ofrece.
					BotonDeFila(
						texto = stringResource(R.string.livetv_teles_esta, nombre),
						onClick = {},
					)
				} else {
					BotonDeFila(
						texto = stringResource(R.string.livetv_teles_quitar, nombre),
						onClick = { onQuitar(tele) },
						modifier = if (indice == 0 || lista.quitables.firstOrNull() == tele) {
							Modifier.focusRequester(primera)
						} else {
							Modifier
						},
					)
				}
			}

			if (lista.teles.isEmpty()) {
				Text15(stringResource(R.string.livetv_teles_ninguna))
			}

			Spacer(Modifier.height(16.dp))
			BotonDeFila(
				texto = stringResource(R.string.livetv_perfiles_cancelar),
				onClick = onVolver,
			)

			if (mensaje != null) {
				Spacer(Modifier.height(8.dp))
				Text15(mensaje)
			}
		}
	}
}
