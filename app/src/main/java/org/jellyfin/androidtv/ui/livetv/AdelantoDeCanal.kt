package org.jellyfin.androidtv.ui.livetv

import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.jellyfin.livetv.capabilities.DeviceCapabilities
import org.jellyfin.livetv.diagnostics.DevOptions
import org.jellyfin.livetv.diagnostics.LiveLog
import org.jellyfin.livetv.engine.EngineListener
import org.jellyfin.livetv.engine.LiveEngine
import org.jellyfin.livetv.engine.Media3LiveEngine
import org.jellyfin.livetv.engine.PlanBuilder
import org.jellyfin.livetv.engine.VlcLiveEngine
import org.jellyfin.livetv.source.ChannelProfile

/**
 * El cuadro de vídeo de la pantalla G1: lo que está dando el canal elegido.
 *
 * ## Qué es y qué no
 *
 * Es un **adelanto**, no el reproductor. Va callado, no tiene controles, no
 * enseña errores y no intenta recuperarse de nada: si el canal no da imagen se
 * queda el logo y ya está. Quien reproduce de verdad es
 * [LiveTvPlayerFragment] —adonde se va al pulsar ACEPTAR—, que es el único con
 * audio, barra, recuperación y diagnóstico.
 *
 * **Va callado a propósito y no es un descuido** (ver `LiveEngine.setVolume`):
 * suena el canal que el abonado dejó puesto, o no suena nada. Un adelanto que
 * se pone a sonar porque el foco pasó por encima tapa lo que estaba oyendo.
 *
 * ## Lo que cuesta, que es el riesgo de toda esta pantalla
 *
 * Sintonizar es abrir un decodificador, y hay cajas con uno solo. Por eso esto
 * **no se ata al canal con el foco sino al canal en el que el foco se quedó
 * quieto** —quien llama espera `LiveTuning.G1_REPOSO_MS`—, y por eso recorrer
 * la lista deprisa no abre nada: mientras el foco se mueve, aquí no llega
 * ningún canal nuevo.
 *
 * **No está medido en una caja real.** En la Android TV virtual se ve que la
 * espera funciona, pero no lo que cuesta abrir un decodificador en un Amlogic
 * barato: es un emulador sobre una máquina rápida (`CLAUDE.md` §9). Es la duda
 * abierta de este borrador.
 */
@Composable
fun AdelantoDeCanal(
	/** El canal en el que el foco **ya se detuvo**. `null` no sintoniza nada. */
	channel: ChannelProfile?,
	/**
	 * Avisa si hay imagen de verdad, para quien dibuje encima.
	 *
	 * Lo sabe sólo este componente, y hasta el 01-ene no se lo decía a nadie:
	 * la pantalla G1 ponía «En vivo» sobre el recuadro pasara lo que pasara, y
	 * en un canal que no entra eso es un rectángulo negro con las iniciales
	 * del canal y un distintivo rojo encima diciendo que está en vivo.
	 */
	onImagen: (Boolean) -> Unit = {},
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current
	val dev = remember { DevOptions.of(context) }

	// Mientras no llegue el primer fotograma se ve el logo: un rectángulo negro
	// durante dos segundos se lee como un canal roto.
	var hayImagen by remember(channel?.id) { mutableStateOf(false) }
	LaunchedEffect(hayImagen, channel?.id) { onImagen(hayImagen) }
	var vista by remember { mutableStateOf<SurfaceView?>(null) }

	Box(
		modifier = modifier
			.clip(RoundedCornerShape(16.dp))
			.background(LiveTvPaleta.hueco),
		contentAlignment = Alignment.Center,
	) {
		AndroidView(
			// SurfaceView, nunca TextureView (`CLAUDE.md` §6).
			factory = { ctx -> SurfaceView(ctx).also { vista = it } },
			modifier = Modifier.fillMaxSize(),
		)

		// El logo encima mientras no hay imagen, y también cuando no hay canal
		// —un grupo vacío, o el carril en Favoritos sin favoritos—.
		if (channel != null && !hayImagen) {
			LogoDeCanal(
				channel = channel,
				modifier = Modifier.padding(24.dp),
				fondo = Color.Transparent,
			)
		}
	}

	val superficie = vista
	if (channel != null && superficie != null) {
		// Atado al canal **y** a la superficie: si se recompone por otra cosa
		// —y esta pantalla recompone en cada flecha— el motor no se rehace.
		DisposableEffect(channel.id, superficie) {
			val caps = DeviceCapabilities.of(context).excluyendo(dev.decodersDescartados)
			val plan = PlanBuilder.build(
				channel = channel,
				caps = caps,
				servidor = dev.ajustesEfectivos,
				tsFlags = dev.tsFlags,
				forzarSoftwareLocal = dev.forceSoftwareVideo,
				motorForzadoLocal = dev.forcedEngine,
				forzarDeintLocal = dev.forzarDesentrelazado,
			)

			val engine: LiveEngine = when (plan.engineId) {
				PlanBuilder.VLC_ENGINE_ID -> VlcLiveEngine(context.applicationContext, dev)
				else -> Media3LiveEngine(context.applicationContext, dev)
			}

			val oyente = object : EngineListener {
				override fun onPlaying() {
					hayImagen = true
				}

				// Un adelanto que falla no dice nada: se queda el logo. Lo que
				// sí hace es dejar rastro, porque si un canal nunca da imagen
				// aquí y sí en el reproductor, eso es un dato.
				override fun onFatalError(event: String, error: Throwable?) {
					LiveLog.warn("g1.adelantoSinImagen", "canal" to channel.id, "evento" to event)
				}
			}

			engine.addListener(oyente)
			engine.attach(superficie)
			engine.prepare(channel, plan)
			// Antes de `play()`, para que no se oiga ni el primer fotograma.
			engine.setVolume(0f)
			engine.play()
			LiveLog.info("g1.adelanto", "canal" to channel.id, "motor" to plan.engineId)

			onDispose {
				engine.removeListener(oyente)
				engine.release()
			}
		}
	}
}
