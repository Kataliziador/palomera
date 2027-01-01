package org.jellyfin.livetv.engine

import android.content.Context
import android.view.SurfaceView
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jellyfin.livetv.diagnostics.DeviceLoad
import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.diagnostics.DevOptions
import org.jellyfin.livetv.diagnostics.LiveLog
import org.jellyfin.livetv.source.AudioTrackRef
import org.jellyfin.livetv.source.ChannelProfile
import org.jellyfin.livetv.source.UrlDeReproduccion
import org.jellyfin.livetv.source.LanguageNormalizer
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia

/**
 * El respaldo de vídeo: libVLC.
 *
 * ## Para qué existe, con un número detrás
 *
 * No es un motor alternativo «por si acaso». Entra por **un caso medido**: el
 * 08-oct, `estrellassd` —MPEG-2 480i— se presentaba a **15 fps con peine** en
 * la caja de pruebas. Acotado hasta el final: no era el render, no era la app
 * y no era el stream (600 fotogramas en 20 s medidos con `ffprobe`). Era el
 * único decodificador MPEG-2 que tiene esa caja, y no hay otro al que caer
 * dentro de Media3.
 *
 * Es literalmente lo que `CLAUDE.md` §6 le reserva a libVLC: «MPEG-2 sin
 * decoder en la caja, y **desentrelazado por software de SD**».
 *
 * ## La trampa que gobierna toda la clase
 *
 * `LIVETV_ENGINE.md` §4.4 lo dice y conviene repetirlo aquí, porque es lo que
 * hace que esto funcione o no sirva para nada: **un backend que decodifica por
 * MediaCodec y pinta directo a la superficie no aplica filtros.** Si libVLC
 * usa el decodificador por hardware, el desentrelazado por software no llega a
 * ejecutarse y habríamos cambiado de motor para obtener exactamente el mismo
 * fotograma con peine.
 *
 * Por eso aquí la decodificación por hardware se **desactiva explícitamente**.
 * Cuesta CPU, y ese es el precio del único camino que desentrelaza.
 *
 * ## Lo que esta clase no hace
 *
 * No es un `Media3LiveEngine` con otro nombre. Media3 sigue siendo el motor de
 * todos los canales (§6); esto se elige solo cuando la cascada lo pide. Las
 * métricas que libVLC no expone se devuelven en cero **y se dice cuáles**, en
 * vez de inventarlas: un número inventado en el overlay es peor que un hueco,
 * porque se lee igual que uno medido.
 */
class VlcLiveEngine(
	context: Context,
	private val dev: DevOptions,
) : LiveEngine {

	override val id: String = PlanBuilder.VLC_ENGINE_ID

	private val contexto = context.applicationContext
	private val listeners = mutableListOf<EngineListener>()

	private var libVlc: LibVLC? = null
	private var player: MediaPlayer? = null
	private var surface: SurfaceView? = null
	private var channel: ChannelProfile? = null
	private var plan: PlaybackPlan? = null

	private var prepareAtMs = 0L

	/**
	 * El primer fotograma **mostrado**, no la salida de vídeo creada.
	 *
	 * Eran lo mismo hasta el 22-oct y no lo son (pendiente 81): `Event.Vout`
	 * avisa de que existe la salida, bastante antes de que haya imagen. Lo que
	 * mide el objetivo de §10 es esto.
	 */
	private var firstFrameAtMs = 0L

	/**
	 * Cuándo se creó la salida de vídeo.
	 *
	 * Sigue haciendo falta como puerta del contador de rebuffers: «ya empezó a
	 * reproducir, así que un `Buffering` ahora es un corte y no el arranque».
	 * Esa puerta quiere el momento temprano, y antes la daba `firstFrameAtMs`.
	 */
	private var voutAtMs = 0L
	private var rebuffers = 0
	private var sesionDesdeMs = 0L
	private var anchoVideo = 0
	private var altoVideo = 0
	private var sarVideo = 1f
	private var pistas: List<AudioTrackRef> = emptyList()
	private var pistaElegida: AudioTrackRef? = null
	private var ultimaCausa: CausaDeFallo = CausaDeFallo.SENAL

	/** Para contar flancos y no los 26 avisos de llenado que manda libVLC. */
	private var enRebuffer = false

	/** Lo último que midió el latido. El overlay lo lee entre latido y latido. */
	private var ultimaCpu = 0f

	/**
	 * La última lectura de `IMedia.Stats`, y lo que se deriva de ella.
	 *
	 * libVLC publica **contadores acumulados**, no tasas. Los fps y el bitrate
	 * salen de la diferencia entre dos latidos, que es la misma definición que
	 * usa Media3 («medido sobre los frames realmente renderizados»), no una
	 * estimación. Por eso hace falta guardar la lectura anterior y el momento
	 * en que se tomó.
	 */
	private var ultimaStatsMs = 0L
	private var ultimasMostradas = 0
	private var ultimosPerdidos = 0
	private var ultimaCorrupcion: Int? = null
	private var ultimaDiscontinuidad: Int? = null
	private var ultimosAudioPerdidos: Int? = null
	private var ultimoFps = 0f

	/** Para no repetir el aviso en cada latido si las estadísticas no se leen. */
	private var statsIlegiblesAvisado = false

	/** El modo pedido, para reaplicarlo cuando se sepa el tamaño del vídeo. */
	private var modoActual: AspectMode? = null

	private val medidor = DeviceLoad(context)
	private var latido: Job? = null
	private var sondeoPrimerFotograma: Job? = null
	private val alcance = CoroutineScope(Dispatchers.Main.immediate)

	override fun attach(surface: SurfaceView) {
		this.surface = surface
		player?.vlcVout?.let { vout ->
			if (vout.areViewsAttached()) vout.detachViews()
			vout.setVideoView(surface)
			vout.attachViews()
			dimensionar(surface)
		}
		LiveLog.debug("vlc.attach", "ancho" to surface.width, "alto" to surface.height)
	}

	/**
	 * Decirle a libVLC cuánto mide su ventana.
	 *
	 * **Sin esto el vídeo sale en un rectángulo pequeño en una esquina**, no
	 * centrado y no escalado — visto en la caja el 08-oct en la primera
	 * reproducción que funcionó. Media3 toma el tamaño de la superficie solo;
	 * libVLC no: hay que dárselo, y hay que volver a dárselo cada vez que la
	 * superficie cambia de tamaño, que es lo que hace `AspectoDeVideo` al
	 * aplicar un modo de imagen.
	 */
	private fun dimensionar(vista: SurfaceView) {
		val ancho = vista.width
		val alto = vista.height
		if (ancho <= 0 || alto <= 0) {
			// La vista todavía no está medida. Se reintenta cuando lo esté, en
			// vez de fijar un tamaño inventado que luego nadie corrige.
			vista.post { if (vista.width > 0) dimensionar(vista) }
			return
		}
		runCatching { player?.vlcVout?.setWindowSize(ancho, alto) }
			.onFailure { LiveLog.warn("vlc.sinTamano", "motivo" to it.message) }
	}

	override fun prepare(channel: ChannelProfile, plan: PlaybackPlan) {
		this.channel = channel
		this.plan = plan
		prepareAtMs = System.currentTimeMillis()
		firstFrameAtMs = 0L
		voutAtMs = 0L
		sondeoPrimerFotograma?.cancel()
		sondeoPrimerFotograma = null
		sesionDesdeMs = prepareAtMs
		// Los contadores de `IMedia.Stats` son del **medio**, y cada sintonía
		// crea uno nuevo: sin borrar la base, el primer latido de un canal
		// restaría contra el anterior y daría un fps absurdo.
		reiniciarStats()

		// La misma elección que hace Media3, por la misma función. libVLC no
		// lleva el respaldo automático: es el motor de los MPEG-2 SD, que son
		// justo los canales que ningún site va a servir en CMAF, y añadirle
		// una repreparación propia sería código sin un caso que lo ejercite.
		// Si el CMAF le fallara, se ve en el registro y se apaga el
		// interruptor.
		val urlDeSesion = UrlDeReproduccion.elegir(
			canal = channel,
			preferirCmaf = dev.cmafPreferidoEnabled,
			cmafDescartado = false,
		).url

		LiveLog.startSession(channel.id, urlDeSesion, channel.videoCodec, channel.audioCodec)
		LiveLog.info(
			"engine.prepare",
			"engine" to id,
			"videoPath" to plan.videoPath,
			"deinterlace" to plan.deinterlace,
			"targetOffsetMs" to plan.targetOffsetMs,
			"reason" to plan.reason,
			"degradacion" to dev.describe(),
		)

		soltarReproductor()

		val vlc = libVlc ?: LibVLC(contexto, opcionesDeArranque()).also { libVlc = it }
		val media = Media(vlc, urlDeSesion.toUri()).apply {
			// **Sin esto, el desentrelazado no se ejecuta.** Ver la nota de la
			// clase: con decodificación por hardware el filtro no corre.
			setHWDecoderEnabled(false, false)
			addOption(":network-caching=${LiveTuning.VLC_NETWORK_CACHING_MS}")
			if (plan.deinterlace == DeinterlaceMode.SOFTWARE) {
				addOption(":deinterlace=1")
				addOption(":deinterlace-mode=${LiveTuning.VLC_DEINTERLACE_MODE}")
			}
		}

		val mp = MediaPlayer(vlc).apply {
			setEventListener(::alEvento)
			this.media = media
		}
		media.release()
		player = mp

		surface?.let { attach(it) }
		arrancarLatido(alcance)
	}

	/**
	 * Lo que se le pasa a libVLC al arrancar, y por qué cada cosa.
	 *
	 * Se queda corto a propósito. Cada opción que se añade aquí es
	 * comportamiento que luego hay que explicar cuando una caja se porta
	 * distinto, y libVLC trae cientos.
	 */
	private fun opcionesDeArranque(): ArrayList<String> = arrayListOf(
		// El log de libVLC va al nuestro y no a logcat a secas: en una caja
		// ajena, lo que no está en el volcado no existe.
		"-v",
		// Sin esto, libVLC intenta su propio reescalado y se pelea con el
		// tamaño que le da la vista.
		"--android-display-chroma", "RV32",
	)

	override fun play() {
		player?.play()
	}

	override fun stop() {
		player?.stop()
	}

	/** libVLC lo quiere de 0 a 100, no de 0 a 1. */
	override fun setVolume(volumen: Float) {
		player?.volume = (volumen.coerceIn(0f, 1f) * 100).toInt()
	}

	override fun release() {
		latido?.cancel()
		latido = null
		sondeoPrimerFotograma?.cancel()
		sondeoPrimerFotograma = null
		soltarReproductor()
		libVlc?.release()
		libVlc = null
		LiveLog.debug("vlc.release")
	}

	private fun soltarReproductor() {
		player?.let { mp ->
			runCatching {
				mp.setEventListener(null)
				if (mp.vlcVout.areViewsAttached()) mp.vlcVout.detachViews()
				mp.stop()
				mp.release()
			}.onFailure { LiveLog.warn("vlc.releaseSucio", "motivo" to it.message) }
		}
		player = null
	}

	/**
	 * Selección de audio **por identidad de pista**, nunca por índice.
	 *
	 * Misma regla que en Media3 (`CLAUDE.md` §4.6): el idioma normalizado es la
	 * clave y el índice de libVLC solo sirve para pedírselo. La etiqueta puede
	 * mentir —hay satélites que marcan `spa` una pista en inglés— así que esto
	 * es un valor por defecto, no una imposición.
	 */
	override fun selectAudioTrack(track: AudioTrackRef) {
		val mp = player ?: return
		val objetivo = LanguageNormalizer.normalize(track.language)
		val encontrada = mp.audioTracks?.filter { it.id >= 0 }?.firstOrNull {
			LanguageNormalizer.normalize(it.name) == objetivo ||
				it.name.orEmpty().contains(track.language.orEmpty(), ignoreCase = true)
		}
		if (encontrada == null) {
			LiveLog.warn("vlc.audioNoEncontrado", "idioma" to track.language)
			return
		}
		mp.audioTrack = encontrada.id
		pistaElegida = track
		LiveLog.info("audio.elegida", "idioma" to track.language, "motor" to id)
	}

	/**
	 * No hay subtítulos que elegir en este lineup.
	 *
	 * Los *closed captions* de `estrellashd` van **incrustados en el vídeo**
	 * como CEA-608 (`CLAUDE.md` §7), y eso lo expone el extractor HLS de
	 * Media3 pidiéndoselo. libVLC no entra por ese camino, y los subtítulos de
	 * pista aparte están fuera de alcance. Se registra para que quien llegue
	 * aquí sepa que el silencio es deliberado.
	 */
	override fun selectSubtitleTrack(track: AudioTrackRef?) {
		LiveLog.debug("vlc.subtitulosNoSoportados", "pedida" to track?.language)
	}

	/**
	 * El aspecto lo resuelve la vista, no el motor.
	 *
	 * `AspectoDeVideo` dimensiona la superficie, que es lo único que llega a la
	 * imagen —medido el 06-oct—, y eso vale igual con libVLC. Pedirle además a
	 * libVLC que escale sería escalar dos veces.
	 */
	/**
	 * El ajuste de imagen, aplicado **en libVLC** y no en la vista.
	 *
	 * Con Media3 basta dimensionar la superficie, porque MediaCodec estira el
	 * vídeo hasta llenar la caja que se le da (§M5). **libVLC no hace eso:**
	 * mantiene la proporción dentro de su ventana, así que agrandar la
	 * superficie para «Llenar» solo dejaba la imagen centrada con franjas más
	 * anchas. Visto en pantalla el 09-oct.
	 *
	 * Son dos geometrías distintas porque son dos decodificadores distintos, y
	 * fingir que son la misma es lo que produjo el fallo. Aquí se usa el modelo
	 * de libVLC: proporción forzada y factor de zoom, donde `0` significa
	 * «encaja tú» y cualquier otro valor es la escala sobre el tamaño nativo.
	 */
	override fun setAspectMode(mode: AspectMode) {
		modoActual = mode
		val mp = player ?: return
		val vista = surface
		runCatching {
			when (mode) {
				// **La proporción se le dice, no se le deja adivinar.**
				//
				// Medido el 09-oct sobre `estrellassd`: con `null` —«usa la del
				// origen»— libVLC renderizaba a 1695×1080, o sea proporción
				// 1.569. Eso es 4:3 × 1.176, el SAR **aplicado dos veces**:
				// sobre un tamaño que ya lo traía incorporado. La imagen salía
				// estirada a lo ancho, y en «Zoom» se salía de la pantalla.
				//
				// `anchoVideo`×`altoVideo` es lo que el propio libVLC declara
				// ya corregido, así que dárselo como proporción cierra el
				// círculo y le impide corregir otra vez.
				AspectMode.FIT -> {
					mp.setAspectRatio(proporcionDelVideo())
					mp.scale = 0f
				}
				AspectMode.RATIO_4_3 -> {
					mp.setAspectRatio("4:3")
					mp.scale = 0f
				}
				AspectMode.RATIO_16_9 -> {
					mp.setAspectRatio("16:9")
					mp.scale = 0f
				}
				// Cubrir: la escala que hace falta para que el lado corto
				// alcance la pantalla. Lo que sobra por el otro se recorta, que
				// es lo que pide quien no quiere franjas.
				AspectMode.FILL, AspectMode.ZOOM -> {
					mp.setAspectRatio(proporcionDelVideo())
					val extra = if (mode == AspectMode.ZOOM) ZOOM_EXTRA else 1f
					mp.scale = cubrir(vista) * extra
				}
			}
		}.onFailure { LiveLog.warn("vlc.aspectoNoAplicado", "mode" to mode, "motivo" to it.message) }
		LiveLog.debug("vlc.setAspectMode", "mode" to mode, "escala" to "%.2f".format(mp.scale))
	}

	/** `640:480`, o `null` si todavía no se sabe el tamaño. */
	private fun proporcionDelVideo(): String? =
		if (anchoVideo > 0 && altoVideo > 0) "$anchoVideo:$altoVideo" else null

	/** Cuánto hay que escalar el vídeo nativo para que no quede ninguna franja. */
	private fun cubrir(vista: SurfaceView?): Float {
		val anchoVista = vista?.width ?: 0
		val altoVista = vista?.height ?: 0
		if (anchoVista <= 0 || altoVista <= 0 || anchoVideo <= 0 || altoVideo <= 0) return 0f
		return maxOf(
			anchoVista.toFloat() / anchoVideo,
			altoVista.toFloat() / altoVideo,
		)
	}

	override fun addListener(listener: EngineListener) { listeners += listener }
	override fun removeListener(listener: EngineListener) { listeners -= listener }

	private fun notificar(bloque: (EngineListener) -> Unit) = listeners.forEach(bloque)

	private fun alEvento(evento: MediaPlayer.Event) {
		when (evento.type) {
			// **`Buffering` no significa lo mismo que en Media3.**
			//
			// libVLC lo emite de continuo mientras reproduce, con el porcentaje
			// de llenado: medido el 09-oct, 26 veces al 100 % en una sesión
			// normal. Traducirlo a `onReady()` —que es lo que hacía— dejaba el
			// estado en «Listo» en vez de «En vivo» una y otra vez, y la barra
			// de canal no se escondía nunca. El síntoma no se parecía en nada a
			// la causa.
			//
			// Lo que de verdad informa es el **flanco**: caer por debajo de 100
			// con imagen ya en pantalla es un rebuffer, y volver a 100 después
			// es haber salido de él.
			MediaPlayer.Event.Buffering -> {
				val lleno = evento.buffering >= 100f
				when {
					!lleno && voutAtMs > 0L && !enRebuffer -> {
						enRebuffer = true
						rebuffers++
						LiveLog.warn("player.rebuffer", "numero" to rebuffers, "motor" to id)
						notificar { it.onBuffering() }
					}
					lleno && enRebuffer -> {
						enRebuffer = false
						LiveLog.debug("vlc.rebufferSuperado", "numero" to rebuffers)
						notificar { it.onPlaying() }
					}
				}
			}

			MediaPlayer.Event.Playing -> {
				LiveLog.debug("vlc.evento", "tipo" to "Playing")
				notificar { it.onPlaying() }
			}

			MediaPlayer.Event.Vout -> {
				if (evento.voutCount > 0 && voutAtMs == 0L) {
					voutAtMs = System.currentTimeMillis()
					// **Este evento ya no es `frames.first`** (pendiente 81).
					// Se sigue registrando porque es el dato que las medidas
					// anteriores al 22-oct llamaban primer fotograma, y sin él
					// las series no se podrían comparar — pero con su nombre.
					LiveLog.debug(
						"vlc.voutCreado",
						"msDesdePrepare" to (voutAtMs - prepareAtMs),
						"motor" to id,
					)
					leerFormato()
					medirPrimerFotograma()
				}
			}

			MediaPlayer.Event.EncounteredError -> {
				// **No se cierra el reproductor** (`CLAUDE.md` §6): un canal
				// caído por lluvia es un estado temporal. libVLC no distingue
				// la causa, así que se declara SENAL, que es lo que acierta
				// casi siempre y lo que no manda a nadie a revisar la antena
				// por un fallo interno... al revés de lo que haría INTERNO.
				ultimaCausa = CausaDeFallo.SENAL
				LiveLog.error("player.error", null, "motor" to id, "evento" to "EncounteredError")
				notificar { it.onRecoverableError("vlcEncounteredError", null, ultimaCausa) }
			}

			MediaPlayer.Event.EndReached -> {
				// En directo no hay final. Si llega, la fuente se cortó.
				LiveLog.warn("vlc.finDeMedio", "detalle" to "en directo esto es un corte de la fuente")
				notificar { it.onRecoverableError("vlcEndReached", null, CausaDeFallo.SENAL) }
			}
		}
	}

	/**
	 * El latido, también aquí.
	 *
	 * **Vivía solo en `Media3LiveEngine`**, así que una sesión con libVLC no
	 * dejaba ni una línea de diagnóstico: cero latidos en el volcado del
	 * 09-oct. Todo el método de trabajo de este proyecto se apoya en ese
	 * rastro —se mide leyendo el volcado, no mirando— y un motor que no lo
	 * escribe es un motor que no se puede depurar en casa de un abonado.
	 *
	 * Lleva menos columnas que el de Media3 y eso es deliberado: solo las que
	 * libVLC sabe de verdad. Las que no, no se escriben, en vez de escribirse
	 * en cero y leerse igual que una medida.
	 */
	private fun arrancarLatido(alcance: CoroutineScope) {
		latido?.cancel()
		latido = alcance.launch {
			var n = 0
			while (isActive) {
				delay(LiveTuning.HEARTBEAT_INTERVAL_MS)
				val mp = player ?: continue
				n++
				val carga = runCatching { medidor.sample() }.getOrNull()
				carga?.let { ultimaCpu = it.cpuPercent }
				leerStats(mp)
				LiveLog.debug(
					"latido",
					"n" to n,
					"motor" to id,
					"estado" to if (mp.isPlaying) "reproduciendo" else "parado",
					"posS" to "%.1f".format(mp.time / 1000.0),
					"frames" to ultimasMostradas,
					"fps" to "%.1f".format(ultimoFps),
					"perdidos" to ultimosPerdidos,
					// Los tres que delatan el transporte. Son los que hacían
					// ciega una sesión con lluvia por este motor (pendiente 83).
					"corruptos" to ultimaCorrupcion,
					"discontinuidades" to ultimaDiscontinuidad,
					"audioPerdidos" to ultimosAudioPerdidos,
					"rebuffers" to rebuffers,
					"cpu" to carga?.let { "%.0f%%".format(it.cpuPercent) },
					"ramLibreMb" to carga?.ramAvailableMb,
				)
			}
		}
	}

	/** Borra la base de los contadores acumulados. Una sintonía, un medio. */
	private fun reiniciarStats() {
		ultimaStatsMs = 0L
		ultimasMostradas = 0
		ultimosPerdidos = 0
		ultimaCorrupcion = null
		ultimaDiscontinuidad = null
		ultimosAudioPerdidos = null
		ultimoFps = 0f
		statsIlegiblesAvisado = false
	}

	/**
	 * Lee `IMedia.Stats` y deriva de ella lo que son tasas.
	 *
	 * **Lo que libVLC publica de verdad** (verificado el 27-oct contra el
	 * binding 3.6.5, `javap` sobre `IMedia$Stats`): quince campos públicos,
	 * entre ellos `displayedPictures`, `lostPictures`, `lostAbuffers`,
	 * `demuxCorrupted`, `demuxDiscontinuity` y `readBytes`. Son **contadores
	 * acumulados desde que arrancó el medio**, así que los fps y el bitrate
	 * hay que sacarlos por diferencia entre dos latidos.
	 *
	 * **El bitrate no se publica, y se intentó.** `inputBitrate` y
	 * `demuxBitrate` vienen como `float` sin unidad documentada en el binding,
	 * así que se calculó desde `readBytes`, que son bytes y no admiten duda —
	 * y **medido en la caja el 27-oct, no sirve**: sobre HLS el contador no
	 * avanza entre latidos aunque `displayedPictures` y `lostPictures` sí lo
	 * hagan, y salía `0 kbps` en toda la sesión. Un cero ahí habría dicho «el
	 * canal va a cero», que es una medida falsa, así que el campo se queda
	 * vacío y el overlay enseña un guion.
	 *
	 * Si la lectura falla se avisa **una vez por sesión**: un aviso por latido
	 * son 1 800 líneas por hora y tapa todo lo demás.
	 */
	private fun leerStats(mp: MediaPlayer) {
		val st = runCatching { mp.media?.stats }
			.onFailure {
				if (!statsIlegiblesAvisado) {
					statsIlegiblesAvisado = true
					LiveLog.warn("vlc.statsIlegibles", "motivo" to it.message, "motor" to id)
				}
			}
			.getOrNull() ?: return

		val ahora = System.currentTimeMillis()
		val transcurridoMs = ahora - ultimaStatsMs
		// La primera lectura no tiene con qué compararse: solo fija la base.
		if (ultimaStatsMs > 0 && transcurridoMs > 0) {
			val nuevasImagenes = st.displayedPictures - ultimasMostradas
			// Los contadores son `int` y el medio se reinicia en cada sintonía:
			// una diferencia negativa es un reinicio, no una medida.
			// Cero imágenes nuevas **sí** es una medida: es la imagen congelada.
			if (nuevasImagenes >= 0) ultimoFps = nuevasImagenes * 1000f / transcurridoMs
		}

		ultimaStatsMs = ahora
		ultimasMostradas = st.displayedPictures
		ultimosPerdidos = st.lostPictures
		ultimaCorrupcion = st.demuxCorrupted
		ultimaDiscontinuidad = st.demuxDiscontinuity
		ultimosAudioPerdidos = st.lostAbuffers
	}

	/**
	 * El primer fotograma **pintado**, sondeando el contador de libVLC.
	 *
	 * **Por qué hay que sondear.** libVLC no tiene un evento de primer
	 * fotograma; `Event.Vout` dice que se creó la salida de vídeo, que es otra
	 * cosa y ocurre mucho antes. Medido el 20-oct en 56 zapeos, esa confusión
	 * daba **226 ms de mediana en libVLC contra 1 459 en Media3** y la
	 * diferencia no era velocidad: los dos eventos se llamaban igual y medían
	 * momentos distintos (pendiente 81).
	 *
	 * Lo que sí publica libVLC es `IMedia.Stats.displayedPictures`, un
	 * contador de imágenes mostradas. En cuanto pasa de cero hay imagen en
	 * pantalla, y ese es el instante comparable con el de Media3.
	 *
	 * Importaba más de lo que parece: **todos los SD MPEG-2 de una caja sin
	 * ese decoder van por este camino**, así que el zapping del caso
	 * mayoritario era el que estaba mal medido, y además parecía excelente.
	 *
	 * Si se agota la espera no se escribe la métrica. Un `frames.first` con el
	 * momento en que dejamos de mirar sería un número que parece medido.
	 */
	private fun medirPrimerFotograma() {
		sondeoPrimerFotograma?.cancel()
		sondeoPrimerFotograma = alcance.launch {
			val desde = System.currentTimeMillis()
			while (isActive) {
				val mostradas = runCatching { player?.media?.stats?.displayedPictures }
					.onFailure { LiveLog.warn("vlc.statsIlegibles", "motivo" to it.message) }
					.getOrNull()
				if (mostradas != null && mostradas > 0) {
					firstFrameAtMs = System.currentTimeMillis()
					LiveLog.info(
						"frames.first",
						"msDesdePrepare" to (firstFrameAtMs - prepareAtMs),
						"msDesdeVout" to (firstFrameAtMs - voutAtMs),
						"mostradas" to mostradas,
						"motor" to id,
					)
					return@launch
				}
				if (System.currentTimeMillis() - desde >= LiveTuning.VLC_ESPERA_MAXIMA_PRIMER_FOTOGRAMA_MS) {
					// La salida existe y no llega imagen. Es el síntoma de
					// pantalla negra con audio, no un arranque lento, y por eso
					// es un aviso y no una métrica.
					LiveLog.warn(
						"frames.sinImagenTrasVout",
						"esperaMs" to (System.currentTimeMillis() - desde),
						"motor" to id,
					)
					return@launch
				}
				delay(LiveTuning.VLC_SONDEO_PRIMER_FOTOGRAMA_MS)
			}
		}
	}

	/** Tamaño, SAR y pistas de audio, en cuanto hay imagen. */
	private fun leerFormato() {
		val mp = player ?: return
		mp.currentVideoTrack?.let { v ->
			anchoVideo = v.width
			altoVideo = v.height
			// libVLC da el SAR como una fracción; 0 significa «no lo sé».
			sarVideo = if (v.sarDen > 0 && v.sarNum > 0) v.sarNum.toFloat() / v.sarDen else 1f
			LiveLog.info(
				"player.videoSize",
				"width" to anchoVideo,
				"height" to altoVideo,
				"sar" to sarVideo,
			)
			notificar { it.onVideoSizeChanged(anchoVideo, altoVideo, sarVideo) }
			// El modo se aplicó antes de saber el tamaño, así que la proporción
			// iba en `null`. Ahora que se sabe, se vuelve a aplicar.
			modoActual?.let { setAspectMode(it) }
		}

		// **El idioma sale del medio, no del nombre de la pista.**
		//
		// `audioTracks` devuelve descripciones para pintar un menú, y la
		// primera es la pseudo-pista «Disable» de libVLC, con id negativo. Sin
		// filtrarla, la barra enseñaba «DI» como si fuera un idioma — visto en
		// la caja el 08-oct. El medio sí trae un campo `language` de verdad.
		val delMedio = runCatching {
			val media = mp.media ?: return@runCatching emptyList<IMedia.AudioTrack>()
			val lista = (0 until media.trackCount).mapNotNull { media.getTrack(it) }
				.filterIsInstance<IMedia.AudioTrack>()
			media.release()
			lista
		}.getOrDefault(emptyList())

		// El volcado crudo, como el `tracks.crudo` de Media3. Sin esto, «la
		// barra no dice el idioma» y «libVLC no lo sabe» se parecen demasiado:
		// hay que poder ver qué devuelve cada una de las dos fuentes.
		LiveLog.debug(
			"vlc.pistasCrudas",
			"delMedio" to delMedio.joinToString(" | ") {
				"${it.language ?: "?"}/${it.description ?: "?"}"
			}.ifEmpty { "(vacío)" },
			"descripciones" to mp.audioTracks.orEmpty()
				.joinToString(" | ") { "${it.id}:${it.name}" }.ifEmpty { "(vacío)" },
		)

		// **Una pista sin idioma y sin descripción no es una pista.** Medido en
		// la caja el 09-oct con el volcado de arriba: `estrellassd`, que lleva
		// un solo audio, daba dos entradas —`delMedio=/ | esl/?`— y la barra
		// enseñaba una opción vacía que no se podía nombrar ni distinguir. Era
		// el fondo del pendiente 58: el idioma no «venía null» en general,
		// venía una pista fantasma además de la buena.
		//
		// El filtro es por lo que la hace inservible, no por su posición: no se
		// puede etiquetar ni elegir, así que no se ofrece.
		val utiles = delMedio.filter {
			!it.language.isNullOrBlank() || !it.description.isNullOrBlank()
		}
		if (utiles.size != delMedio.size) {
			LiveLog.debug(
				"vlc.pistasFantasma",
				"descartadas" to (delMedio.size - utiles.size),
				"utiles" to utiles.size,
			)
		}

		pistas = if (utiles.isNotEmpty()) {
			utiles.map { t ->
				AudioTrackRef(
					// Si libVLC no declara el idioma —y en HLS no lo hace—, se
					// rescata de la descripción (pendiente 58). Derivado es
					// peor que declarado, pero «sin idioma» deja al abonado sin
					// poder elegir, que es el único remedio cuando el headend
					// etiqueta mal (`CLAUDE.md` §6).
					language = t.language?.takeIf { it.isNotBlank() }
						?: LanguageNormalizer.enTexto(t.description),
					// **No hay PID.** libVLC no lo expone, y el PID tampoco
					// identificaba nada: Flussonic los renumera al remuxar y
					// entrega todos los canales con los mismos (§4.6). Se deja
					// en cero en vez de inventar un índice que se leería como
					// PID.
					pid = 0,
					channels = t.channels,
					label = t.description,
				)
			}
		} else {
			mp.audioTracks.orEmpty().filter { it.id >= 0 }.map { t ->
				AudioTrackRef(
					language = LanguageNormalizer.enTexto(t.name),
					pid = 0,
					channels = 0,
					label = t.name,
				)
			}
		}
		if (pistas.isNotEmpty()) {
			LiveLog.info(
				"audio.pistas",
				"cuantas" to pistas.size,
				// Declarado por libVLC, derivado del texto o ninguno: son tres
				// cosas distintas y la barra se comporta distinto en cada una.
				"idiomas" to pistas.joinToString(",") { it.language ?: "?" },
				"motor" to id,
			)
			notificar { it.onAudioTracksChanged(pistas) }
		}
	}

	/**
	 * Lo que se puede medir, y **solo** lo que se puede medir.
	 *
	 * La regla no cambia: rellenar un campo con una estimación lo haría
	 * indistinguible de los de Media3, que sí están medidos, y el primero que
	 * comparase los dos motores sacaría una conclusión falsa.
	 *
	 * **Lo que este comentario decía mal, y costó caro** (pendiente 83,
	 * corregido el 27-oct): afirmaba que libVLC «no expone el nombre del
	 * decodificador activo, ni fotogramas perdidos, ni la ventana DVR, ni el
	 * offset al directo». De los cuatro, **el segundo era falso**, y como el
	 * comentario parecía cerrar el asunto nadie volvió a mirar. Verificado con
	 * `javap` sobre el binding 3.6.5, `IMedia.Stats` publica quince campos
	 * públicos: de ahí salen ahora los fotogramas perdidos, los mostrados, los
	 * bytes leídos y —lo que de verdad hacía falta— la **corrupción y las
	 * discontinuidades del demuxer**, que son la señal de lluvia. Sin ellos,
	 * una sesión con lluvia por este motor no dejaba rastro, y por este motor
	 * van **todos los SD MPEG-2 de una caja sin ese decoder**.
	 *
	 * **Lo que sigue sin exponerse de verdad:** el nombre del decodificador
	 * activo, la ventana DVR y el offset al directo. Esos tres sí se quedan en
	 * cero, y el overlay enseñará huecos, que es honesto.
	 */
	override fun stats(): EngineStats {
		val mp = player
		val ahora = System.currentTimeMillis()
		return EngineStats(
			engineId = id,
			activeVideoDecoder = if (mp != null) "libvlc (software)" else null,
			activeAudioDecoder = if (mp != null) "libvlc" else null,
			videoWidth = anchoVideo,
			videoHeight = altoVideo,
			pixelAspectRatio = sarVideo,
			// **`null` por lo mismo que el audio, justo debajo.** Aquí había
			// el códec declarado, y con él la comprobación de discrepancia se
			// comparaba consigo misma: `plan.codecDiscrepante` saltaba en
			// **toda** sesión con libVLC —`declarado=video/mpeg2`
			// `observado=mpeg2video`, que es el mismo códec escrito de dos
			// maneras— y por tanto no podría haber detectado una discrepancia
			// de verdad. Un aviso que salta siempre tapa al que importa.
			videoMime = null,
			// **`null`, no el códec declarado.** Este campo alimenta el aviso
			// de audio sin normalizar de §2, y ese aviso solo vale si dice lo
			// que **se está decodificando**. Poniendo aquí lo que el
			// `config.json` declara, el aviso compararía el dato consigo mismo
			// y dejaría de detectar justo el caso para el que existe: un site
			// que declara AAC y entrega MP2. libVLC no nos dice el MIME, así
			// que no se dice nada — visto en pantalla el 09-oct, donde ponerlo
			// mal encendía un «⚠AAC» sobre un canal correctamente normalizado.
			audioMime = null,
			cpuPercent = ultimaCpu,
			// Los seis que salen de `IMedia.Stats`, por delta entre latidos los
			// que son tasas. Antes iban en cero por un comentario equivocado.
			droppedFrames = ultimosPerdidos,
			demuxCorrupted = ultimaCorrupcion,
			demuxDiscontinuity = ultimaDiscontinuidad,
			lostAudioBuffers = ultimosAudioPerdidos,
			measuredFps = ultimoFps,
			msToFirstFrame = if (firstFrameAtMs > 0) firstFrameAtMs - prepareAtMs else 0,
			rebufferCount = rebuffers,
			sessionUptimeMs = if (sesionDesdeMs > 0) ahora - sesionDesdeMs else 0,
			targetOffsetMs = plan?.targetOffsetMs ?: 0,
			reason = plan?.reason,
			degradation = dev.describe(),
			audioTracks = pistas,
			selectedAudio = pistaElegida,
		)
	}
}

/** El mismo apriete extra que usa `AspectoDeVideo`, para que los dos motores
 * se comporten igual en «Zoom». */
private const val ZOOM_EXTRA = 1.12f
