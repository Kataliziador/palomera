package org.jellyfin.androidtv.ui.apertura

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.graphics.BitmapFactory
import org.jellyfin.androidtv.R
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.config.Apertura
import org.jellyfin.livetv.config.EfectoDeApertura
import java.io.File
import kotlinx.coroutines.delay

/**
 * La apertura: el logo de Palomera y, detrás, el del ISP con su efecto.
 *
 * **El orden lo decidió Edgar el 28-dic y no es estético.** Primero Palomera,
 * que identifica la app; después la marca del proveedor. Una app que arranca
 * directamente con el logo de un ISP no le dice a nadie qué aparato es, y en
 * Roku el logo propio es obligatorio — las cuatro apps se comportan igual.
 *
 * **No hay vídeo, y está decidido** (`REGISTRY_SCHEMA.md` §3): el logo lo anima
 * la app con uno de cinco efectos. Un vídeo abriría un decodificador en el
 * primer segundo del arranque, en cajas que no podemos probar, y en esta pila
 * un decodificador falla con la pantalla en negro y sin decir nada.
 *
 * Las reglas de cuándo empieza, cuándo acaba y qué se enseña están en
 * `Apertura.kt`, en el módulo, con pruebas. Aquí sólo se pintan.
 */
@Composable
fun PantallaDeApertura(
	plan: Apertura,
	logoDelIsp: File?,
	efecto: EfectoDeApertura,
	alTerminarElTope: () -> Unit,
) {
	Box(
		modifier = Modifier
			.fillMaxSize()
			.background(colorResource(id = R.color.not_quite_black)),
		contentAlignment = Alignment.Center,
	) {
		val mapa = remember(logoDelIsp) {
			logoDelIsp?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
		}

		// Sin fase del ISP —o con un PNG que no se pudo decodificar— esto es
		// exactamente la apertura de siempre. **Un logo que falla no traba el
		// arranque**: deja de verse, y ya.
		if (plan != Apertura.PALOMERA_Y_ISP || mapa == null) {
			LogoDePalomera()
			return@Box
		}

		val avance = remember { Animatable(0f) }
		LaunchedEffect(Unit) {
			delay(LiveTuning.APERTURA_PALOMERA_MS)
			avance.animateTo(1f, tween(durationMillis = DURACION_EFECTO_MS, easing = LinearEasing))
			delay(LiveTuning.APERTURA_MAX_MS - LiveTuning.APERTURA_PALOMERA_MS - DURACION_EFECTO_MS)
			alTerminarElTope()
		}

		// `Animatable.value` ya es observable por Compose: no hace falta
		// envolverlo en nada.
		val t = avance.value

		if (t <= 0f) {
			LogoDePalomera()
		} else {
			Image(
				bitmap = mapa.asImageBitmap(),
				contentDescription = null,
				contentScale = ContentScale.Fit,
				modifier = Modifier
					.fillMaxWidth(0.6f)
					.padding(24.dp)
					.graphicsLayer {
						when (efecto) {
							EfectoDeApertura.NINGUNA -> Unit
							EfectoDeApertura.APARECER -> alpha = t
							EfectoDeApertura.ACERCAR -> {
								alpha = t
								scaleX = 0.85f + 0.15f * t
								scaleY = 0.85f + 0.15f * t
							}
							EfectoDeApertura.DESLIZAR -> {
								alpha = t
								translationX = -size.width * 0.25f * (1f - t)
							}
							EfectoDeApertura.PULSO -> {
								// Un latido: crece hasta la mitad del recorrido
								// y vuelve. `kotlin.math.sin` habría dado lo
								// mismo con una dependencia más de lectura.
								val latido = 1f - kotlin.math.abs(0.5f - t) * 2f
								scaleX = 1f + 0.08f * latido
								scaleY = 1f + 0.08f * latido
							}
						}
					},
			)
		}
	}
}

@Composable
private fun LogoDePalomera() {
	Image(
		painter = painterResource(R.drawable.app_logo),
		contentDescription = stringResource(R.string.app_name),
		contentScale = ContentScale.Fit,
		modifier = Modifier.fillMaxWidth(0.35f),
	)
}

/** Lo que tarda el efecto en completarse. El resto del cupo el logo se queda quieto. */
private const val DURACION_EFECTO_MS = 600
