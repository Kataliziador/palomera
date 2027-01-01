package org.jellyfin.androidtv.ui.perfiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.jellyfin.androidtv.R
import org.jellyfin.livetv.perfiles.RespuestaDelPanel
import org.jellyfin.livetv.perfiles.TramiteDePin

/**
 * Los pasos de un PIN, en pantalla.
 *
 * ## Por qué es un trámite y no dos pantallas seguidas
 *
 * **Porque un PIN actual equivocado tiene que volver a pedir el actual**, no
 * cerrar nada ni saltar al siguiente paso. Edgar lo vio en Samsung: con dos
 * pantallas sueltas, teclear mal el actual gastaba el intento **y** dejaba al
 * abonado en la de poner el nuevo, donde lo que escribiera no iba a servir.
 *
 * La regla vive en [TramiteDePin] y tiene pruebas; aquí sólo se pinta el paso
 * en el que está y se le pasa al panel lo que el abonado marcó.
 *
 * ## Quitar un PIN no pasa por «el nuevo»
 *
 * `quitando` va directo del PIN actual al envío. Es §6 del contrato —«el que se
 * puede quitar sin saberlo no es un PIN»— y por eso pide el actual igual que
 * cambiarlo, pero pedirle después uno nuevo sería pedir algo que no existe.
 */
@Composable
fun TramiteEnPantalla(
	tramite: TramiteDePin.Tramite,
	titulo: String,
	onTramite: (TramiteDePin.Tramite) -> Unit,
	onEnviar: suspend (TramiteDePin.Tramite) -> RespuestaDelPanel,
	onHecho: () -> Unit,
	onCerrado: () -> Unit,
) {
	val context = LocalContext.current
	var error by remember { mutableStateOf<String?>(null) }

	// El envío va en un efecto atado al paso, no al pulsar: así un recompose no
	// manda la misma petición dos veces, que con un PIN significaría gastar dos
	// intentos del abonado por una sola pulsación suya.
	LaunchedEffect(tramite.paso, tramite.nuevo, tramite.actual) {
		when (tramite.paso) {
			TramiteDePin.Paso.ENVIANDO -> {
				val r = onEnviar(tramite)
				val siguiente = TramiteDePin.respuesta(tramite, r.codigo, r.intentosRestantes)
				error = textoDelFalloDePin(context, siguiente, r.reintentarEnS)
				onTramite(siguiente)
			}
			TramiteDePin.Paso.HECHO -> onHecho()
			else -> Unit
		}
	}

	when (tramite.paso) {
		TramiteDePin.Paso.HECHO -> Unit

		// **Una sola salida, no dos iguales.** Este aviso informa y nada más
		// —«el proveedor no permite ese cambio»—, así que ofrecer dos botones
		// obligaba a repetir el mismo texto. Medido el 01-ene en el Android TV
		// virtual: pedirle un PIN a un perfil infantil da 409, y la pantalla
		// salía con «Cancelar» encima de «Cancelar».
		TramiteDePin.Paso.CERRADO -> PantallaDeAviso(
			titulo = titulo,
			cuerpo = error.orEmpty(),
			textoDeVolver = stringResource(R.string.livetv_perfiles_cancelar),
			onVolver = onCerrado,
		)

		else -> {
			val subtitulo = stringResource(
				when {
					tramite.quitando && tramite.paso == TramiteDePin.Paso.ACTUAL ->
						R.string.livetv_pin_paso_quitar
					tramite.paso == TramiteDePin.Paso.ACTUAL -> R.string.livetv_pin_paso_actual
					else -> R.string.livetv_pin_paso_nuevo
				}
			)
			TecladoDePin(
				titulo = "$titulo\n$subtitulo",
				mensajeDeError = error,
				esperando = tramite.paso == TramiteDePin.Paso.ENVIANDO,
				onAceptar = { marcado ->
					error = null
					onTramite(
						if (tramite.quitando && tramite.paso == TramiteDePin.Paso.ACTUAL) {
							TramiteDePin.quita(tramite, marcado)
						} else {
							TramiteDePin.tecleado(tramite, marcado)
						}
					)
				},
			)
		}
	}
}

private fun textoDelFalloDePin(
	context: android.content.Context,
	t: TramiteDePin.Tramite,
	reintentarEnS: Int?,
): String? = when (t.fallo) {
	null -> null

	TramiteDePin.Fallo.ACTUAL_INCORRECTO -> when (val quedan = t.intentosRestantes) {
		// Con intentos si el panel los dijo, y sin ellos si no: inventar el
		// número es peor que no darlo.
		null -> context.getString(R.string.livetv_pin_incorrecto)
		1 -> context.getString(R.string.livetv_pin_incorrecto_intentos, 1)
		else -> context.getString(R.string.livetv_pin_incorrecto_intentos_pl, quedan)
	}

	// **Minutos escritos, nunca un reloj tipo 15:00** (decisión de Edgar del
	// 22-dic), y hacia arriba: decir «0 minutos» a quien tiene que esperar
	// cuarenta segundos es mentir.
	TramiteDePin.Fallo.BLOQUEADO -> reintentarEnS?.let { s ->
		val minutos = ((s + 59) / 60).coerceAtLeast(1)
		if (minutos == 1) {
			context.getString(R.string.livetv_pin_bloqueado, 1)
		} else {
			context.getString(R.string.livetv_pin_bloqueado_pl, minutos)
		}
	} ?: context.getString(R.string.livetv_pin_bloqueado_sin_tiempo)

	TramiteDePin.Fallo.NO_PERMITIDO -> context.getString(R.string.livetv_perfiles_m_no_permitido)
	TramiteDePin.Fallo.NO_SE_SUPO -> context.getString(R.string.livetv_perfiles_no_se_guardo)
}
