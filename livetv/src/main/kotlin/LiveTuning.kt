package org.jellyfin.livetv

/**
 * Toda la sintonía del motor vive aquí (CLAUDE.md regla 7: cero números mágicos).
 *
 * Los valores son los de LIVETV_ENGINE.md §5, medidos contra los canales reales.
 * Cada uno es sobrescribible por canal desde el `config.json`; lo de aquí es el
 * valor de fábrica, el que se usa cuando el servidor de configuración no responde.
 */
object LiveTuning {
	// --- Buffer -------------------------------------------------------------

	/**
	 * **5 000 y no 15 000** (01-oct, con el visto bueno de Edgar).
	 *
	 * Los 15 000 son el valor que Media3 trae pensado para vídeo bajo demanda,
	 * donde el archivo entero está disponible. En directo **no cabe**: el
	 * cliente va entre 8 y 12 s por detrás del borde de emisión, así que nunca
	 * hay quince segundos de contenido publicado por delante de su posición.
	 * Pedirlo deja al reproductor viviendo en «me falta buffer», y cada bajada
	 * normal lo mete en estado de almacenamiento.
	 *
	 * Medido en `hbohd` el 01-oct, con el buffer oscilando entre 3.6 y 9.9 s:
	 *
	 * |                      | 15 000 | 5 000 |
	 * |---|---|---|
	 * | Rebuffers por minuto | 1.8    | 0.45  |
	 * | Ratio de rebuffer    | 0.72 % | 0.23 % |
	 *
	 * El ratio pasa de incumplir el objetivo de `CLAUDE.md` §10 a cumplirlo.
	 *
	 * **Lo que no era:** un defecto visible. Edgar no veía nada con ninguno de
	 * los dos valores —duraban 240 ms de media— y los contaba solo el log. Lo
	 * que se gana es una métrica limpia: el día que haya un rebuffer de verdad
	 * no quedará enterrado entre decenas de falsos.
	 */
	const val MIN_BUFFER_MS = 5_000
	const val MAX_BUFFER_MS = 30_000
	const val BUFFER_FOR_PLAYBACK_MS = 2_000
	const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 4_000

	// --- ABR: varias calidades por canal ------------------------------------
	/**
	 * **Decisión de Edgar del 2026-11-02, y revierte la prohibición de
	 * `CLAUDE.md` §6.** El ABR pasa de prohibido a querido: el motor elige la
	 * calidad que el ancho de banda del abonado aguante, como hace cualquier
	 * reproductor. Lo que §6 prohibía era *implementarlo*; Media3 lo trae de
	 * fábrica y ya estaba ocurriendo en campo sin que nadie lo afinara.
	 *
	 * **El problema que arreglan estas constantes está medido** (2026-11-02,
	 * caja Skyworth, canal `estrellasabr` por internet, build de depuración).
	 * Los valores de fábrica de `AdaptiveTrackSelection` están pensados para
	 * VOD, y en directo con poco retardo el freno de subida queda justo encima
	 * del buffer:
	 *
	 * | | |
	 * |---|---|
	 * | offset al directo medido | 11,8 s |
	 * | buffer | 5,0–9,0 s, en sierra del tamaño del segmento (2,8 s) |
	 * | umbral de subida de fábrica | `min((11,8 − 2,8) × 0,75 ; 10) = 6,75 s` |
	 *
	 * El buffer promedia 6,9 contra un umbral de 6,75, así que cruza la línea
	 * en los dos sentidos cada pocos segundos: sube cuando respira y baja al
	 * primer bache. Medido en los contadores de la caja: una sesión a 1280×720
	 * de 11 s y dos a 1024×576 de 124 y 319 s, con 9,7 Mbps disponibles para un
	 * stream que pide 3,2 de pico. **El ancho de banda no era el límite; el
	 * freno sí.**
	 *
	 * Y la bajada no tiene freno ninguno: aplazarla exige
	 * [ABR_MAX_BUFFER_PARA_BAJAR_MS] de buffer, que con 11,8 s de offset no se
	 * alcanza nunca.
	 *
	 * **La alternativa descartada** era subir el offset a 16–20 s para que el
	 * buffer superase el umbral de 10 s. Funciona y cuesta ~8 s más de retardo
	 * al directo y un zapeo más lento, para conseguir lo mismo que estas dos
	 * fracciones.
	 *
	 * Los valores de fábrica de Media3 1.8.0, para poder comparar:
	 * `minDurationForQualityIncrease` 10 000 · `maxDurationForQualityDecrease`
	 * 25 000 · `minDurationToRetainAfterDiscard` 25 000 · `maxWidthToDiscard`
	 * 1279 · `maxHeightToDiscard` 719 · `bandwidthFraction` 0,7 ·
	 * `bufferedFractionToLiveEdgeForQualityIncrease` 0,75.
	 */
	const val ABR_AFINADO_DEFAULT = false

	/**
	 * Preferir la dirección CMAF/fMP4 de un canal cuando el site la sirva.
	 *
	 * **Apagado de fábrica porque es Modo A.** Lo que hay que mirar en una
	 * tele no es que arranque —eso está medido— sino que el contenedor fMP4
	 * no deje pantalla negra en una caja distinta de la de pruebas, que es la
	 * única que tenemos (`CLAUDE.md` §9). El caso conocido de que esto falla
	 * por firmware está escrito en `ChannelProfile.lowLatencyUrl`.
	 *
	 * Medido el 19-dic-2026 en la Skyworth contra Kabecera 0.29.0, cuatro
	 * corridas de 194 s y una sola caja: primer fotograma en 791 y 801 ms con
	 * fMP4 contra 1 248 y 1 274 con TS, cero rebuffers en las dos, y **dos
	 * pistas de audio en fMP4 contra una en TS**.
	 */
	const val CMAF_PREFERIDO_DEFAULT = false

	/**
	 * Que la barra del canal se esconda a los **5 s** en vez de a los 6.
	 *
	 * Es el valor que acordaron las cuatro apps en `diseno/tokens.json`
	 * (`tiempo.barraVisible`), y hoy las tres que existen usan 6 s: Android TV
	 * aquí, Roku en `BARRA_CANAL_VISIBLE_S` y Samsung en `sintonia.js` —ésta
	 * con 10 s cuando hay controles abiertos—. El token fija el acuerdo; este
	 * interruptor es lo que permite mirarlo en una tele antes de cambiarlo.
	 *
	 * **Es Modo A aunque sea un número**, y lo que hay que juzgar en pantalla
	 * no es si la barra se va antes: es si **da tiempo a leer el menú de audio
	 * con tres idiomas** sin que se esconda encima. Ese menú es el caso peor
	 * —el canal con más pistas— y cada ▲▼ dentro de él reinicia la cuenta, así
	 * que el riesgo está en el primer vistazo, no en el recorrido.
	 *
	 * **Validado en pantalla por Edgar el 21-dic y puesto de fábrica ese
	 * mismo día.** Probó en la Skyworth el caso peor —el menú de audio
	 * abierto, sin tocar el mando— y sus palabras fueron «5 s alcanza». Nació
	 * apagado en el mismo PR, porque 6 s era lo validado hasta entonces y un
	 * segundo menos sin mirarlo habría sido cambiar a ciegas.
	 *
	 * **El interruptor se queda aunque ya no haga falta encenderlo**, igual
	 * que el del tunneled: apagarlo devuelve una caja a 6 s sin recompilar, y
	 * eso vale el día que un modelo enseñe algo que esta caja no enseña. Es
	 * una caja, una persona y una sentada — todo lo que hay (`CLAUDE.md` §9).
	 */
	const val BARRA_CORTA_DEFAULT = true

	/**
	 * La fracción de lo que queda hasta el directo que hay que tener en el
	 * buffer para **subir** de calidad. De fábrica 0,75.
	 *
	 * Con 0,35 y el offset medido el umbral baja a
	 * `min((11,8 − 2,8) × 0,35 ; 10) = 3,15 s`, que el buffer actual supera
	 * **siempre**. No es un número elegido por gusto: es el que deja el umbral
	 * por debajo del valle de la sierra del buffer (5,0 s) con margen.
	 */
	const val ABR_FRACCION_AL_DIRECTO_PARA_SUBIR = 0.35f

	/**
	 * La misma fracción, como la trae Media3. Existe como constante para que el
	 * diagnóstico pueda decir **qué umbral se está aplicando de verdad** con el
	 * interruptor apagado, en vez de dejarlo deducir.
	 */
	const val ABR_FRACCION_AL_DIRECTO_DE_FABRICA = 0.75f

	/**
	 * Qué parte del ancho de banda estimado se considera disponible. De fábrica
	 * 0,7, para cubrir el error del estimador.
	 *
	 * Se sube a 0,8 porque con 0,7 se descartaba un 30 % de una medida que en
	 * la sesión del 02-nov dio 6,8–10,6 Mbps para un stream de 3,2 de pico: el
	 * margen de seguridad era mayor que el propio stream.
	 */
	const val ABR_FRACCION_ANCHO_BANDA = 0.8f

	/** Como de fábrica. El cálculo del directo lo acota por abajo igualmente. */
	const val ABR_MIN_BUFFER_PARA_SUBIR_MS = 10_000

	/** Como de fábrica: con tanto buffer, una bajada se puede aplazar. */
	const val ABR_MAX_BUFFER_PARA_BAJAR_MS = 25_000

	/** Como de fábrica. Media3 exige que no sea menor que el de subida. */
	const val ABR_MIN_BUFFER_A_CONSERVAR_MS = 25_000

	/** Como de fábrica: por encima de esto no se descarta para subir antes. */
	const val ABR_MAX_ANCHO_A_DESCARTAR = 1279
	const val ABR_MAX_ALTO_A_DESCARTAR = 719

	/**
	 * El umbral de subida que Media3 va a aplicar, para poder **verlo** en el
	 * diagnóstico en vez de deducirlo.
	 *
	 * Reproduce `AdaptiveTrackSelection.minDurationForQualityIncreaseUs` para
	 * el caso de directo: se descuenta un segmento de lo que queda hasta el
	 * directo, se toma esa fracción, y el resultado se acota por el mínimo de
	 * VOD. Si esta función y Media3 dejaran de coincidir, el número del log
	 * sería mentira, así que vive aquí al lado de las constantes que lo
	 * alimentan y tiene prueba propia.
	 */
	fun umbralSubidaMs(hastaElDirectoMs: Long, segmentoMs: Long, fraccion: Float): Long {
		if (hastaElDirectoMs <= 0L) return ABR_MIN_BUFFER_PARA_SUBIR_MS.toLong()
		val disponible = (hastaElDirectoMs - segmentoMs.coerceAtLeast(0L)).coerceAtLeast(0L)
		return minOf((disponible * fraccion).toLong(), ABR_MIN_BUFFER_PARA_SUBIR_MS.toLong())
	}

	// --- Red ----------------------------------------------------------------
	/** Un canal caído por lluvia es un estado temporal, no un error (CLAUDE.md §6). */
	const val CONNECT_TIMEOUT_MS = 8_000
	const val READ_TIMEOUT_MS = 30_000

	// --- Live offset --------------------------------------------------------
	/**
	 * El valor de fábrica, y el último de la escalera.
	 *
	 * `PlanBuilder.offsetDe()` resuelve `servidor ?: canal ?: este`, así que
	 * esto solo gobierna un canal del que nadie dijo nada. **El valor bueno lo
	 * calcula el generador del `config.json` por canal**, desde la ventana DVR
	 * que le da la API de Flussonic, y eso es mejor que cualquier constante:
	 * la ventana depende del `segment_count` de cada stream.
	 *
	 * Aquí vivió un `TARGET_OFFSET_SATELLITE_MS = 12_000L` que **no usaba
	 * nadie**, y se retiró el 05-oct por dos motivos. El primero es que mentía:
	 * quien leyera este archivo creería que los satelitales van a 12 s cuando
	 * van a 8. El segundo es que además era un valor equivocado — medido el
	 * 03-oct sobre producción, los streams sin `segment_count` propio sirven
	 * 4 segmentos de ~5,5 s, o sea una ventana de ~22 s, y el techo de media
	 * ventana deja el offset por debajo de ~11 s (`CLAUDE.md` §6).
	 */
	const val TARGET_OFFSET_DEFAULT_MS = 8_000L

	/**
	 * A partir de esta fracción de la ventana DVR, el offset **pedido** se
	 * registra como sospechoso.
	 *
	 * **Avisa, no recorta**, y el nombre lo dice desde el 05-oct: antes se
	 * llamaba `…MAX_WINDOW_FRACTION` y su documentación decía «nunca puede
	 * pasar», que era falso. `offset.superaLaVentana` se escribe en el registro
	 * y a Media3 se le pasa lo pedido igual.
	 *
	 * Eso no es un descuido, porque **el que de verdad protege es otro**: la
	 * vuelta al borde ([LIVE_EDGE_RESYNC_WINDOW_FRACTION], misma fracción)
	 * actúa sobre el offset **real** y salta al directo antes de que la
	 * posición se salga. Lo pedido es una intención; lo real es lo que rompe el
	 * canal, y es sobre lo real donde hay que actuar.
	 *
	 * Lo que este aviso sí compra es saber **de quién es la culpa**: un offset
	 * pedido por encima del techo señala un `config.json` mal generado para ese
	 * stream, y eso se arregla en el generador, no en la caja.
	 *
	 * Recortar de verdad lo pedido cambiaría el comportamiento de
	 * reproducción, así que sería Modo A con validación en pantalla.
	 *
	 * Medido el 2026-09-22: con `segment_count 6`, `hbohd-70w` daba una ventana
	 * de 13.88 s. Un offset de 12 s dejaba 1.9 s antes de BEHIND_LIVE_WINDOW: el
	 * colchón pensado para la lluvia era justo lo que rompía el canal. Ver
	 * CHANNELS.md §2.bis.
	 */
	const val TARGET_OFFSET_WINDOW_WARN_FRACTION = 0.5

	/**
	 * Cuánto espera `prepare()` a que llegue la superficie antes de arrancar
	 * sin ella (`PREPARAR_CON_SUPERFICIE_DEFAULT`).
	 *
	 * Es una red, no un plazo de verdad: la superficie llega en el mismo
	 * fotograma de composición, unos milisegundos. Existe para que un cambio
	 * futuro en la interfaz que nunca la entregue dé un arranque igual al de
	 * antes en vez de una pantalla negra para siempre.
	 */
	const val ESPERA_SUPERFICIE_MS = 1_500L

	/**
	 * Preparar el reproductor **después** de tener la superficie.
	 *
	 * **Activo de fábrica desde el 10-oct**, validado en pantalla por Edgar.
	 * Lo anterior era preparar en cuanto se construye y aceptar la superficie
	 * en caliente, y eso lanzaba una aserción interna de Media3 —
	 * `Assertions.checkState` desde `ExoPlayerImplInternal.handleMessage`— que
	 * obligaba a preparar el reproductor una segunda vez entera. Medido con 17
	 * sintonías: **9 errores de 11** apagado, **0 de 6** encendido.
	 *
	 * **No es más rápido, y conviene no esperarlo:** el primer fotograma sale
	 * igual, 1 794 ms de mediana contra 1 784. Lo que se gana es que la caja
	 * deje de hacer un trabajo que no sirve y que el log deje de llevar un
	 * `ERROR` por canal tapando los de verdad. La estimación de que costaba
	 * 400-800 ms de zapeo salió de una sola muestra mal comparada y era falsa
	 * (pendiente 68).
	 *
	 * El interruptor se queda para reproducir el comportamiento anterior.
	 */
	const val PREPARAR_CON_SUPERFICIE_DEFAULT = true

	// --- Playlist detenido ---------------------------------------------------

	/**
	 * Cuántas duraciones-objetivo espera Media3 antes de declarar el playlist
	 * atascado y lanzar error.
	 *
	 * El valor de Media3 es **3.5**, que con `TARGETDURATION 4` da unos 14 s.
	 * Está medido que cuando la fuente cae, Flussonic devuelve un playlist
	 * **vacío** y tarda **~15 s** en reconstruirlo. Es decir: el umbral por
	 * defecto salta justo antes de que el servidor se recupere, y convierte un
	 * chubasco en un error de reproducción.
	 *
	 * Eso choca de frente con la regla de `CLAUDE.md` §6: prohibido cerrar el
	 * player ante un error de red, porque un canal caído por lluvia es un
	 * estado temporal. Con 10 el margen sube a ~40 s, que cubre de sobra la
	 * reconstrucción del playlist.
	 */
	const val PLAYLIST_STUCK_COEFFICIENT = 10.0

	/** El de Media3, para poder comparar desde el menú. */
	const val PLAYLIST_STUCK_COEFFICIENT_MEDIA3 = 3.5

	// --- Extractor TS --------------------------------------------------------

	/**
	 * Cuántos paquetes TS busca el extractor antes de rendirse al establecer
	 * las referencias temporales.
	 *
	 * Media3 usa **600** (~113 kB). Si no encuentra timestamps en esa ventana,
	 * nunca establece el formato de vídeo — y ése es exactamente el síntoma de
	 * `estrellashd`, que almacena datos e inicializa decoders sin reportar
	 * nunca una resolución.
	 *
	 * **3000** (~564 kB) es el valor que usa un reproductor IPTV comercial
	 * analizado el 2026-09-26. Se tomó el número, no el código.
	 */
	const val TS_TIMESTAMP_SEARCH_PACKETS = 3_000

	/** El de Media3, para poder comparar desde el menú. */
	const val TS_TIMESTAMP_SEARCH_PACKETS_MEDIA3 = 600

	// --- Live offset: el suelo que impone HLS --------------------------------

	/**
	 * Sin `EXT-X-SERVER-CONTROL` en el playlist, la especificación HLS fija el
	 * margen seguro en **3 × TARGETDURATION**, y Media3 no baja de ahí por
	 * mucho que se le pida.
	 *
	 * Medido el 2026-09-24: pidiendo 8000 ms el offset se estabiliza en 12380,
	 * y pidiendo 4000 se **aleja** hasta 11752. Con `TARGETDURATION 4` el suelo
	 * son 12 s, que es exactamente lo observado.
	 *
	 * Se usa para avisar cuando lo pedido es inalcanzable, en vez de dejar que
	 * alguien pierda un día preguntándose por qué el `config.json` no hace nada.
	 */
	const val HLS_HOLD_BACK_TARGET_DURATIONS = 3

	/**
	 * Fracción de la ventana DVR por encima de la cual el motor vuelve al borde
	 * de emisión.
	 *
	 * Medido el 2026-09-24: tras un corte de red de 15 s el reproductor se
	 * recupera, pero retoma **donde estaba**, no donde está el directo. El
	 * offset saltó de 10.5 s a **22.75 s** y **ahí se quedó**, dentro de una
	 * ventana de ~28 s.
	 *
	 * O sea: la recuperación funciona **una vez**. Cada corte consume margen de
	 * forma permanente, y el siguiente tira la posición fuera de la ventana. En
	 * una tarde de lluvia con cortes repetidos, el canal acaba roto.
	 *
	 * Por eso no basta con reaccionar a `BEHIND_LIVE_WINDOW` cuando ya ocurrió
	 * (`CLAUDE.md` §6): hay que volver al borde **antes** de llegar ahí.
	 */
	const val LIVE_EDGE_RESYNC_WINDOW_FRACTION = 0.5

	/** Margen mínimo para no resincronizar por ruido en ventanas pequeñas. */
	const val LIVE_EDGE_RESYNC_MIN_EXCESS_MS = 3_000L

	/**
	 * A partir de cuánto se considera que un salto **adelanta**.
	 *
	 * Tres segundos es algo más que un segmento de cualquiera de los canales
	 * medidos (2,0 a 2,8 s). Por debajo de un segmento el salto reinicia el
	 * almacenamiento para ganar menos de lo que tira.
	 *
	 * **Hoy solo clasifica, no decide**, porque de fábrica se salta igual
	 * ([RESYNC_SOLO_SI_ADELANTA_DEFAULT] en `false`). Se puso el 10-oct creyendo
	 * que un salto que no adelanta era un corte desperdiciado —tres de nueve en
	 * la sesión medida— y el 11-oct resultó al revés: esos tres saltos dejaban
	 * la posición 9 s más adentro del buffer, que es la cura del bucle de
	 * inanición (pendiente 75). Pendiente 73, cerrado y refutado.
	 */
	const val LIVE_EDGE_RESYNC_MIN_GAIN_MS = 3_000L

	/**
	 * Tiempo mínimo entre dos vueltas al borde.
	 *
	 * Un salto tarda en surtir efecto. Sin esta espera, la siguiente
	 * actualización de playlist vuelve a leer el offset viejo y encadena
	 * saltos: medido, un salto cada 9 s que impedía arrancar el canal.
	 */
	const val LIVE_EDGE_RESYNC_COOLDOWN_MS = 30_000L

	/**
	 * Volver al borde **calculando la posición**, en vez de pedirle al
	 * reproductor su «posición por defecto».
	 *
	 * `false` mantiene lo anterior: `seekToDefaultPosition()`. Medido en la
	 * noche del 10-oct, eso **no devuelve al directo**: la vuelta al borde
	 * disparó **547 veces en 9,3 h** y después de cada salto el offset seguía
	 * en 37 s con una ventana de 33,6. Y cada salto cuesta un rebuffer, así que
	 * **549 de los 579 cortes de esa noche los provocó este mecanismo**, no la
	 * red: la mediana fue de 142 ms, invisible en pantalla, pero el ratio de
	 * rebuffer subió a 1,12 % cuando la sesión limpia de 38 minutos había dado
	 * 0 %.
	 *
	 * Encendido, el salto va a `duración de la ventana − offset objetivo`, que
	 * es una posición que se puede comprobar en el log antes y después.
	 *
	 * **Invertido a `true` el 10-oct tras medirlo**, con 203 minutos de
	 * `mileniosd` de día: de 547 saltos en 9,3 h a **9 en 3,4 h**, y seis de
	 * los nueve dejan el directo en 17-19 s, comprobado con la columna
	 * `offset.trasElSalto` que se añadió para esto. Los tres que parecían no
	 * servir saltan **hacia atrás** y se abrió el 73 por eso; el 11-oct se midió
	 * que sí servían, ver [RESYNC_SOLO_SI_ADELANTA_DEFAULT].
	 */
	const val RESYNC_CALCULANDO_DEFAULT = true

	/**
	 * No volver al borde cuando el salto no adelantaría (pendiente 73,
	 * **cerrado y refutado el 11-oct**).
	 *
	 * Se queda en `false` —el comportamiento de siempre: saltar cuando el offset
	 * pasa del umbral, aunque el destino quede detrás de la posición actual—
	 * porque medirlo encendido demostró que la guarda es contraproducente.
	 *
	 * 298 min de `mileniosd` con el interruptor en ON: la guarda disparó una vez
	 * y exactamente como estaba escrito (`gananciaMs=-9128`, salto no dado), y
	 * 1,4 s después empezaron **12 cortes en 33 s**. El salto declinado habría
	 * dejado la posición 9 s más adentro del buffer, que es la cura del bucle de
	 * inanición del 75; con el comportamiento de fábrica ese mismo salto está
	 * medido comprando, por un corte, treinta segundos con 10-13 s de buffer.
	 * Por ráfaga: 17 y 18 cortes con la guarda contra 7, 6 y 6 sin ella.
	 *
	 * Encendido se registra `offset.saltoNoAdelanta` y se espera el enfriamiento.
	 * **No se recomienda encenderlo.** El interruptor se conserva porque su
	 * cableado es el que va a reusar el criterio correcto —«¿el destino deja
	 * margen de buffer?» en vez de «¿adelanta?»—, que es el pendiente 75.
	 */
	const val RESYNC_SOLO_SI_ADELANTA_DEFAULT = false

	/**
	 * Por debajo de cuánto buffer se considera que la posición no sobrevive
	 * (pendiente 75).
	 *
	 * Medido el 10-oct sobre dos volcados: en el bucle de inanición el buffer
	 * oscila entre **1,5 y 5 s**, y en las 4 h 10 min limpias de la misma
	 * sesión el p5 es **8,4 s** y la mediana 10,7. Seis segundos cae en medio y
	 * son más de dos segmentos de cualquiera de los canales medidos.
	 *
	 * **Y no es delicado**, al contrario que [LIVE_EDGE_RESYNC_WINDOW_FRACTION]
	 * (pendiente 72): probado con 5, 6 y 7 s cruzado con 3, 4 y 5 latidos, las
	 * nueve combinaciones dan exactamente los mismos disparos en los dos
	 * volcados. Esta señal no tiene zona intermedia.
	 */
	const val MARGEN_MINIMO_MS = 6_000L

	/**
	 * Cuántos latidos seguidos con el buffer corto antes de actuar.
	 *
	 * Cuatro latidos son **ocho segundos**, que es lo que separa un bache de un
	 * problema. En el bucle medido el buffer estuvo corto durante 16 latidos
	 * seguidos, así que no hace falta más paciencia; y en las horas sanas no hay
	 * ni una racha de cuatro.
	 */
	const val MARGEN_LATIDOS_SEGUIDOS = 4

	/**
	 * Alejar la posición del borde cuando el buffer no sobrevive (pendiente 75).
	 *
	 * `false` mantiene lo anterior: nadie mira el margen, y el bucle de
	 * inanición corre hasta que el origen se recupera —medido, 12 y 13 cortes
	 * en poco más de medio minuto, 25 de los 35 de la sesión—.
	 *
	 * Encendido, el latido mira cada dos segundos si la posición está pegada al
	 * final de los datos **habiendo datos detrás**, y en ese caso se mueve a
	 * `ventana − objetivo`, al precio de **un** corte.
	 *
	 * **Lo que compra no es el rescate, es la meseta**, y eso costó una sesión
	 * de siete horas entenderlo. El salto tira el buffer y los segmentos de
	 * atrás hay que volver a descargarlos, así que si el origen está callado
	 * tampoco llegan: medido el 11-oct, en tres de los cuatro saltos el buffer
	 * siguió en 1,5 / 1,4 / 2,7 s y cayó a cero acto seguido. Lo que sí hace es
	 * **fijar a qué distancia del directo se reproduce durante las horas
	 * siguientes**, porque un `seekTo` dentro de una ventana en directo redefine
	 * el objetivo de latencia de Media3 (`ExoPlayerImplInternal` llama a
	 * `setTargetLiveOffsetOverrideUs` con el offset del destino).
	 *
	 * Las cinco mesetas de esa sesión, cada una fijada por el salto que la abrió:
	 *
	 * | abre el tramo | directo | buffer | duró | acabó |
	 * |---|---|---|---|---|
	 * | arranque | 16,6 s | 12,8 s | 0,23 h | corte |
	 * | `vigilante.saltaAlBorde` | 10,7 s | 7,0 s | 1,11 h | corte |
	 * | `vigilante.saltaAlBorde` | 8,5 s | 3,6 s | **26 s** | corte |
	 * | **`offset.margenCorto`** | 18,6 s | **14,8 s** | **4,12 h** | corte |
	 * | reconstrucción + vuelta al borde | 12,2 s | 8,6 s | 1,89 h | fin |
	 *
	 * El reproductor aguanta tantos segundos de silencio del origen como
	 * segundos de buffer tenga. Por eso la meseta es la métrica y no el corte.
	 *
	 * Comparte el enfriamiento con la vuelta al borde a propósito
	 * ([LIVE_EDGE_RESYNC_COOLDOWN_MS] y el mismo reloj), para que los dos
	 * mecanismos no se peleen por la misma posición.
	 *
	 * **Encendido de fábrica desde el 12-oct**, con la sesión de 7 h 22 del
	 * 11-oct: 0,26 % de imagen parada contra 0,88 %, 9,2 s/h contra 31,8, cuatro
	 * disparos y ninguno espurio. Ver `LIVETV_LOG.md`.
	 */
	const val RESYNC_POR_MARGEN_DEFAULT = true

	/**
	 * El escalón 1 del vigilante salta al **destino calculado**, no a la
	 * posición por defecto de Media3 (pendiente 77).
	 *
	 * `false` mantiene lo anterior: `seekToDefaultPosition()`.
	 *
	 * ## Qué está medido
	 *
	 * Sobre los 64 984 latidos del remojo de 36,1 h, agrupando los 74 saltos en
	 * 42 incidentes y tomando el buffer medio de 2 a 10 min después del último
	 * salto de cada uno, los tres mecanismos dejan mesetas distintas:
	 *
	 * | último salto del incidente | n | mediana | rango |
	 * |---|---|---|---|
	 * | `offset.margenCorto` | 7 | **15,0 s** | 11,8-16,0 |
	 * | `offset.vuelveAlBorde` | 12 | 13,2 s | 11,8-14,2 |
	 * | **`vigilante.saltaAlBorde`** | 23 | **9,4 s** | 7,1-13,5 |
	 *
	 * No se solapan por arriba: la mejor meseta del vigilante es la peor de los
	 * otros dos. Y la meseta es la métrica porque el reproductor aguanta tantos
	 * segundos de silencio del origen como segundos de buffer tenga
	 * ([RESYNC_POR_MARGEN_DEFAULT] lo mide: 18,6 s de directo dieron 4 h 07 sin
	 * un corte y 8,5 s murieron en 26 segundos).
	 *
	 * ## Y el mecanismo está LEÍDO, no inferido
	 *
	 * Esta fila decía «sospecha: la ventana está transitoriamente inflada
	 * cuando el vigilante dispara, porque el origen acaba de volver». **Era la
	 * sospecha equivocada**, y la fuente de Media3 1.8.0 dice otra cosa:
	 *
	 * - `HlsMediaSource.getLiveWindowDefaultStartPositionUs` sitúa la posición
	 *   por defecto en `playlist.durationUs + liveEdgeOffsetUs − targetOffset`,
	 *   redondeada hacia atrás al principio de segmento;
	 * - y `getLiveEdgeOffsetUs` es `ahora − playlist.getEndTimeUs()` cuando el
	 *   playlist trae `PROGRAM-DATE-TIME`, que es nuestro caso.
	 *
	 * O sea: **ese `liveEdgeOffsetUs` se resta del objetivo, y crece con el
	 * reloj de pared mientras el origen no publica.** El vigilante dispara por
	 * definición después de [WATCHDOG_STALL_MS] sin avanzar, así que cuando
	 * llega a este escalón el borde ya se ha comido el objetivo entero y la
	 * posición por defecto aterriza pegada al final de los datos que existen
	 * —con el suelo de un segmento, que es lo que devuelve
	 * `findClosestPrecedingSegment`—. No es que la ventana esté inflada: es que
	 * el **offset al borde** lo está, y justo en la condición en que este
	 * escalón actúa.
	 *
	 * [VueltaAlBorde.destino] no mira el reloj: es `ventana − objetivo`. Por eso
	 * un playlist congelado no mueve su destino, y por eso los dos mecanismos
	 * que lo usan dejan mesetas de 13-15 s donde éste deja 9,4.
	 *
	 * ## Lo que sigue sin medir, y por qué el interruptor nace apagado
	 *
	 * La lectura explica el **signo** del hueco, no su tamaño: 5,6 s de
	 * diferencia no se derivan de la fuente, porque dependen de cuánto llevaba
	 * parado el origen en cada uno de los 23 incidentes. Y la asociación
	 * medida no separa el destino del **estado de partida**: el vigilante salta
	 * con el reproductor ya atascado y `margenCorto` salta antes. Igualar el
	 * destino es justo el experimento que los separa, y hasta correrlo esto es
	 * Modo A con el valor de fábrica igual al comportamiento anterior.
	 *
	 * **Lo que esta medida NO dice:** que el escalón 1 sea peligroso. Recuperó
	 * 30 de 30 veces. Lo que deja es una meseta más fina, no un fallo.
	 */
	const val VIGILANTE_DESTINO_CALCULADO_DEFAULT = false

	// --- Reintentos ---------------------------------------------------------
	/**
	 * Reintentos efectivamente infinitos: prohibido cerrar el player ante un
	 * error de red (CLAUDE.md §6). No es Int.MAX_VALUE para que el contador
	 * siga siendo legible en los logs.
	 */
	const val MAX_RETRIES = 1_000_000

	/**
	 * Cuántas veces se reintenta el **playlist del CMAF** antes de caer al TS.
	 *
	 * Es el único sitio de todo el motor donde los reintentos están contados,
	 * y lo está porque es el único donde rendirse **mejora** las cosas: cayendo
	 * a `url` el canal se ve igual que antes de que existiera `cmafUrl`. En
	 * todo lo demás sigue mandando `MAX_RETRIES`, que es lo que exige §6.
	 *
	 * Cuatro intentos con el retardo exponencial de `RETRY_BACKOFF_BASE_MS`
	 * son 1+2+4+8 ≈ **15 s** de insistir antes de rendirse: largo para un
	 * bache, corto para un abonado mirando una pantalla parada.
	 */
	const val CMAF_INTENTOS_DE_PLAYLIST = 4
	const val RETRY_BACKOFF_BASE_MS = 500L
	const val RETRY_BACKOFF_MAX_MS = 8_000L

	// --- Diagnóstico --------------------------------------------------------
	/** Entradas del buffer circular de log, exportable a archivo desde la app. */
	/**
	 * Capacidad del buffer circular del log.
	 *
	 * Con el latido a 2 s son ~1 800 líneas por hora: 20 000 cubren una
	 * observación larga sin perder el principio, que es justo lo que hace
	 * falta cuando alguien dice «lo vi a los cuarenta minutos».
	 */
	const val LOG_RING_CAPACITY = 20_000

	/**
	 * Cada cuánto escribe el latido de diagnóstico.
	 *
	 * Dos segundos es lo bastante fino para situar un corte y lo bastante
	 * grueso para no pesar: una línea por latido en un hilo de fondo.
	 */
	const val HEARTBEAT_INTERVAL_MS = 2_000L

	// --- Valores de fábrica que el servidor puede cambiar --------------------
	//
	// Son la capa de abajo de tres: **fábrica → servidor → menú local**. El
	// servidor los pisa por modelo de caja (`deviceOverrides` del
	// `config.json`) y el menú de diagnóstico los pisa a los dos, pero solo si
	// alguien lo tocó a propósito.

	/** Ver `CLAUDE.md` §6: activo en todas, se excluye por configuración. */
	const val TUNNELING_DEFAULT = true

	/** Sin él `estrellashd` no arranca, y no perjudica a ningún otro canal. */
	const val TS_ALLOW_NON_IDR_DEFAULT = true

	const val TS_DETECT_ACCESS_UNITS_DEFAULT = false
	const val FORCE_SOFTWARE_VIDEO_DEFAULT = false

	// --- Vigilante de recuperación ------------------------------------------

	/**
	 * Cuánto se tolera almacenando sin que avance la posición antes de actuar.
	 *
	 * Diez segundos porque los rebuffers legítimos medidos se recuperan en
	 * dos: con este margen no se interrumpe ninguno sano. Por debajo, el
	 * remedio sería peor que la enfermedad — un salto innecesario reinicia el
	 * almacenamiento y alarga el corte que venía a cortar.
	 */
	const val WATCHDOG_STALL_MS = 10_000L

	/**
	 * Cuánto se espera un primer fotograma antes de dar el tunneled por malo.
	 *
	 * **Es el único fallo catastrófico que el vigilante no ve.** Su condición
	 * de «atascado» es que la posición no avance; cuando el tunneled de una
	 * caja no entrega imagen, el audio suena, la posición avanza con
	 * normalidad y la pantalla está negra. Desde dentro, todo va bien.
	 *
	 * La señal buena es `onRenderedFirstFrame`, que **sí llega en modo
	 * tunneled** —lo que se queda ciego ahí es el contador de fotogramas y
	 * `SurfaceFlinger`, que es otra cosa (`CLAUDE.md` §6)—. Reproduciendo, con
	 * la posición avanzando y sin primer fotograma, el decodificador nunca dio
	 * una imagen.
	 *
	 * Ocho segundos: un arranque sano da el primer fotograma entre 1,1 y 1,5 s
	 * medidos, y el objetivo de `CLAUDE.md` §10 para el primer canal es 4 s con
	 * 6 aceptables. Ocho queda por encima de cualquier arranque legítimo, aun
	 * con mala señal, y por debajo de lo que alguien aguanta mirando un negro.
	 */
	const val TUNNELED_NO_IMAGE_MS = 8_000L

	/**
	 * El rescate del tunneled, **activo de fábrica desde el 05-oct**, validado
	 * en pantalla por Edgar.
	 *
	 * Medido en la caja con la simulación puesta: de siete sesiones, la armada
	 * disparó el rescate y **las siete acabaron con imagen**
	 * (`tunRescate=1`, `conImagen=7`). Edgar lo miró un buen rato en
	 * `estrellashd` y el corte le pareció tolerable.
	 *
	 * **Por qué se enciende de fábrica y no se deja opcional:** el riesgo que
	 * cubre deja de ser teórico en el primer envío a Play. La caja mayoritaria
	 * del cliente solo se puede medir una vez publicada, el tunneled está
	 * activo de fábrica y se excluye por modelo —o sea, por conocimiento que de
	 * ella no tenemos—. Si lo implementa mal, el síntoma es pantalla negra con
	 * sonido, en todos los canales y en la caja que más abonados tiene. Esto lo
	 * convierte en un hipo de ocho segundos que se cura solo.
	 *
	 * El interruptor del menú se queda para reproducir el comportamiento
	 * anterior si alguna vez hace falta.
	 */
	const val RESCATE_TUNNELED_DEFAULT = true

	/**
	 * Las flechas siguen cambiando de canal en las pantallas de aviso.
	 *
	 * Medido el 23 y el 25-oct (pendiente 82): al zapear a un canal marcado como
	 * no disponible, la app se queda —correctamente— en el reproductor con el
	 * motivo escrito, pero ahí ▲▼ dejaban de responder y solo se salía con
	 * ATRÁS. La causa no era el zapeo: la pantalla de aviso se dibujaba con un
	 * `return` anticipado, 460 líneas antes del manejador de teclas, así que
	 * nadie escuchaba el mando.
	 *
	 * Importa en el lineup real, no en los seis de prueba: con ~120 canales y
	 * varios caídos cualquier día —el 25-oct eran 4 de 12—, el zapeo se moría en
	 * el primer apagado y había que salir a la lista para seguir.
	 *
	 * De fábrica activo, como el rescate del tunneled: el comportamiento
	 * anterior es un callejón sin salida, no una alternativa. El interruptor se
	 * queda para poder reproducirlo en pantalla.
	 */
	const val ZAPEO_EN_AVISO_DEFAULT = true

	// --- Suspensión del abonado ---------------------------------------------

	/**
	 * Si la sección vigila que el contrato del abonado siga vivo mientras está
	 * abierta.
	 *
	 * **El pendiente 84.** La sección sólo usa la sesión de Jellyfin para sacar
	 * el host del servidor de canales, así que una caja **encendida** sigue
	 * dando televisión después de que el operador suspenda al abonado: el corte
	 * esperaba al siguiente arranque, y una caja de salón está días sin
	 * reiniciarse. Para un ISP eso es la diferencia entre que el corte por
	 * impago sirva de algo o no.
	 *
	 * **Activo de fábrica desde el 04-nov, con el visto bueno de Edgar en
	 * pantalla.** Nació apagado, como manda el Modo A (`CLAUDE.md` §3): el
	 * valor por defecto tenía que ser el comportamiento anterior hasta que se
	 * viera en una tele. Lo que había que mirar no era la petición —eso es
	 * trivial— sino qué le pasa a la imagen cuando llega el 403, y eso se vio:
	 * el aviso sale encima del vídeo, **la imagen no se corta** —el latido
	 * siguió en `reproduciendo=true` con la posición avanzando— y la primera
	 * tecla devuelve a la guía con la pantalla entera.
	 *
	 * El interruptor se queda para poder reproducir el comportamiento anterior
	 * si alguna vez hace falta compararlo, igual que el del rescate del
	 * tunneled.
	 */
	const val VIGILAR_SUSPENSION_DEFAULT = true

	/**
	 * Cada cuánto se le pregunta al Jellyfin del ISP si el contrato sigue vivo.
	 *
	 * Quince minutos, que es lo que pide el panel de abonados. No se baja más
	 * porque **el coste no es la petición, es el corte de más**: una caja que
	 * pregunta cada minuto multiplica por quince las veces que puede toparse
	 * con un servidor a medio reiniciar, y un falso corte molesta mucho más que
	 * enterarse de la suspensión unos minutos tarde.
	 *
	 * **Cinco minutos desde el 25-dic, y antes eran quince.** El argumento de
	 * los quince valía mientras esto sólo cerraba la sección de canales: el
	 * coste de enterarse tarde era televisión en vivo gratis. Desde que cierra
	 * la app entera el coste es otro — medido ese día por Panel-Abonados, una
	 * película de dos horas se terminaba entera — y un cuarto de hora de
	 * margen pasó a ser demasiado.
	 *
	 * Lo que **no** cambia es que esto no decide nada: por muchas veces que se
	 * pregunte, sólo un 403 cierra. Bajar la cadencia hace que se note antes,
	 * no que se cierre más fácil.
	 */
	const val VIGILAR_SUSPENSION_CADA_MS = 5 * 60 * 1000L

	/**
	 * Cada cuánto se pregunta **mientras el aviso de suspensión está puesto**.
	 *
	 * Un minuto, no cinco, y es lo que paga la cadencia de arriba. Con el aviso
	 * en pantalla el abonado está mirando: acaba de llamar a su proveedor y
	 * espera que la televisión vuelva. Hacerle esperar hasta cinco minutos con
	 * el cartel delante es la peor forma de gastar ese margen.
	 *
	 * **No devuelve los 9 s** que se midieron cuando la app se enteraba al
	 * reabrirse, y conviene no prometerlos: con sondeo, lo que vuelve pronto
	 * vuelve en hasta un minuto. A cambio, el abonado no tiene que cerrar la
	 * app ni reiniciar la caja para que le vuelva el servicio.
	 */
	const val VIGILAR_SUSPENSION_SUSPENDIDO_MS = 60_000L

	/**
	 * Cada cuánto **despierta** el bucle que vigila, que no es lo mismo que
	 * cada cuánto pregunta.
	 *
	 * El bucle sólo mira el reloj y vuelve a dormirse; quien decide si toca
	 * preguntar son las tres cadencias de arriba. Esto es la **resolución** con
	 * la que se nota que un plazo venció.
	 *
	 * **Tiene que ser más fino que el plazo más corto, y hay una prueba que lo
	 * fija.** Con un latido igual al plazo, un plazo de un minuto tarda hasta
	 * dos: el bucle despierta justo antes de que venza y ya no vuelve hasta un
	 * minuto después. Es un error que no se ve leyendo el código, porque los
	 * dos números viven en archivos distintos.
	 *
	 * Quince segundos no cuesta nada: no hay petición, sólo una resta.
	 */
	const val VIGILAR_SUSPENSION_LATIDO_MS = 15_000L

	/**
	 * Lo que se espera antes de volver a preguntar tras un «no contesta».
	 *
	 * Un minuto, no quince: si el site estaba reiniciándose, quince minutos de
	 * penalización por una respuesta que no era un «no» es demasiado. **Un «no
	 * contesta» nunca cierra la sección** —eso lo decide sólo el 403— así que
	 * reintentar pronto es barato.
	 */
	const val VIGILAR_SUSPENSION_REINTENTO_MS = 60_000L

	/**
	 * Lo que tarda en saltar el simulador «suspendido dentro de un rato».
	 *
	 * Cuarenta y cinco segundos: lo justo para encenderlo en el menú, volver a
	 * la guía, entrar a un canal y que dé imagen —en la caja de pruebas, de 1
	 * a 2 s de sintonía más el paseo con el mando— y aun así verlo saltar sin
	 * esperar de pie delante de la tele. Sólo lo usa el simulador.
	 */
	const val SIMULAR_SUSPENSION_RETARDO_MS = 45_000L

	/**
	 * Espera entre escalones de recuperación.
	 *
	 * Un salto al borde tarda en surtir efecto; medir antes de que se note
	 * lleva a encadenar intentos y a no dejar que ninguno funcione.
	 */
	const val WATCHDOG_STEP_COOLDOWN_MS = 12_000L

	// --- Servidor de configuración ------------------------------------------

	/**
	 * Más corto que el de vídeo a propósito: si el servidor de configuración no
	 * responde, hay una caché en disco que sirve al instante. Hacer esperar al
	 * suscriptor por una lista que ya tenemos sería absurdo.
	 */
	/**
	 * Puerto del servicio de canales en el site del ISP.
	 *
	 * Vive en la misma máquina que Jellyfin pero es otro proceso, así que no
	 * puede compartir su puerto. Moverlo una vez desplegado obliga a tocar
	 * todos los sites a la vez que la APK, así que se cambia **antes** del
	 * primer despliegue o no se cambia.
	 */
	/**
	 * Aplicar `audioDefault` del `config.json` al sintonizar.
	 *
	 * **Activo de fábrica desde el 02-oct**, validado en pantalla por Edgar. El
	 * interruptor del menú se queda para reproducir el comportamiento anterior
	 * —arrancar con la pista que elija Media3— si alguna vez hace falta.
	 *
	 * Es un **valor por defecto, no una imposición**: en algunos satélites la
	 * etiqueta de idioma miente, y la elección manual del abonado manda sobre
	 * esto para el resto de la sintonía (`CLAUDE.md` §4, regla 6).
	 */
	const val AUDIO_DEFAULT_ENABLED = true

	const val CHANNEL_SERVICE_PORT = 8097

	/** Ruta del `config.json` dentro del servicio de canales. */
	const val CHANNEL_SERVICE_CONFIG_PATH = "/config.json"

	/**
	 * Cada cuánto se vuelve a bajar el `config.json` mientras la app sigue
	 * viva.
	 *
	 * **Antes no se volvía a bajar nunca.** La lista se pedía una vez por
	 * proceso, y una caja de salón puede tener la app abierta días: el
	 * operador quitaba un canal o ponía un aviso de mantenimiento y no llegaba
	 * a quien no reiniciase la app. Lo encontró el proyecto del servidor de
	 * canales, probándolo en un site.
	 *
	 * Quince minutos porque el documento son ~36 kB en la LAN del propio ISP:
	 * quinientas cajas son unos 70 MB al día contra una máquina que está en el
	 * mismo armario. Más corto no compra nada; más largo deja al operador sin
	 * saber cuándo llega lo que publicó.
	 */
	const val CONFIG_REFRESH_INTERVAL_MS = 15 * 60 * 1000L

	// --- Registro de sites --------------------------------------------------

	/**
	 * Diez segundos, pedidos por el proyecto del autorizador.
	 *
	 * Si no contesta, la app ya sabe degradarse: esperar más solo retrasa la
	 * entrada a TV en vivo sin cambiar el resultado.
	 */
	const val REGISTRY_CONNECT_TIMEOUT_MS = 10_000
	const val REGISTRY_READ_TIMEOUT_MS = 10_000

	/**
	 * Cuánto se sigue entrando después de que caduque la autorización, cuando
	 * el registro no contesta.
	 *
	 * **Catorce días, y empezar generoso a propósito** (`REGISTRY_SCHEMA.md`
	 * §4): cortarle a un cliente que paga por un problema de red nuestro es
	 * peor que tardar en cortarle a uno que no paga. La ventana que emite el
	 * registro ya se mide en semanas; esto es el colchón sobre ella.
	 */
	const val REGISTRY_GRACE_MS = 14L * 24 * 60 * 60 * 1000

	/**
	 * Si la app manda `Authorization` al pedir el `config.json`.
	 *
	 * **Apagado de fábrica, igual que en Roku**, y no por prudencia genérica:
	 * encenderlo cambia lo que un site contesta. Un site cuyo panel no esté
	 * configurado pasa de servir la lista común a contestar **401**
	 * (`CONFIG_SCHEMA.md`, 19-dic), y con esto encendido eso saca al abonado
	 * de la televisión. Se enciende cuando el site de ese ISP está listo, no
	 * cuando la app lo está.
	 *
	 * Entra en la **1.0.1**; la `rc.8` y las 1.0.0 de Roku y Samsung no lo
	 * mandan, y la fila «sin cabecera → lista común» del contrato existe para
	 * que sigan funcionando.
	 */
	const val AUTHORIZATION_DEFAULT = false

	const val CONFIG_CONNECT_TIMEOUT_MS = 5_000
	const val CONFIG_READ_TIMEOUT_MS = 10_000

	/**
	 * Un `config.json` de 120 canales ronda los 40 kB. Si llega algo mucho
	 * mayor, la URL no apunta a lo que creemos —una página de error, un portal
	 * cautivo— y no se lee en memoria.
	 */
	const val CONFIG_MAX_BYTES = 2 * 1024 * 1024

	// --- libVLC (M6) ---------------------------------------------------------
	/**
	 * Colchón de red de libVLC, en ms.
	 *
	 * Es su equivalente al `minBuffer` de Media3, y por eso se le da el mismo
	 * valor: el canal es el mismo y la red es la misma LAN. Más alto solo
	 * retrasaría el arranque de un camino que ya se elige por necesidad.
	 */
	const val VLC_NETWORK_CACHING_MS = MIN_BUFFER_MS

	/**
	 * El filtro de desentrelazado.
	 *
	 * `yadif2x` interpola **y dobla la cadencia**, que es justo lo que le falta
	 * al caso que trae libVLC aquí: `estrellassd` se presentaba a 15 fps con
	 * peine, o sea mitad de cadencia *y* sin desentrelazar. `yadif` a secas
	 * arreglaría el peine y dejaría la mitad de los fotogramas.
	 *
	 * Cuesta CPU, y es el precio del único camino que desentrelaza: con
	 * decodificación por hardware el filtro no llega a ejecutarse
	 * (`LIVETV_ENGINE.md` §4.4).
	 */
	const val VLC_DEINTERLACE_MODE = "yadif2x"

	/**
	 * Cada cuánto se pregunta a libVLC si ya mostró una imagen, en ms.
	 *
	 * libVLC **no avisa del primer fotograma pintado**: no hay ningún evento
	 * equivalente al `onRenderedFirstFrame` de Media3. Lo que sí lleva es un
	 * contador, `IMedia.Stats.displayedPictures`, así que el primer fotograma
	 * se mide sondeándolo.
	 *
	 * 25 ms porque el número que sale alimenta el objetivo de zapping de §10,
	 * que se juzga en p50 y p95 de **segundos**: el sondeo no puede ser el
	 * término de error dominante. El latido, a 2 000 ms, cuantizaría una
	 * medida de ~1 500 ms en tramos del 130 % y sería inservible.
	 */
	const val VLC_SONDEO_PRIMER_FOTOGRAMA_MS = 25L

	/**
	 * Cuánto se sondea antes de darse por vencido, en ms.
	 *
	 * Si se agota, **no se escribe un `frames.first`**: se escribe un aviso de
	 * que la salida de vídeo se creó y nunca llegó imagen, que es un síntoma
	 * distinto y peor. Rellenar la métrica con el momento del sondeo fallido
	 * daría un número que parece medido.
	 *
	 * 10 s es el doble del peor arranque observado en el camino de libVLC
	 * —`estrellassd`, MPEG-2 480i con `yadif2x` por software— con margen para
	 * una caja más lenta que la de pruebas (§9).
	 */
	const val VLC_ESPERA_MAXIMA_PRIMER_FOTOGRAMA_MS = 10_000L

	// --- EPG -----------------------------------------------------------------
	/**
	 * La guía **no viaja dentro del `config.json`** (`CLAUDE.md` §6): la lista
	 * cambia cuando alguien la cambia y la guía cambia cada día y pesa megas.
	 * Juntas, cada caja se bajaría la guía entera para comprobar si cambió un
	 * canal.
	 *
	 * Los tiempos de espera son más largos que los del `config.json` por eso
	 * mismo: no es un archivo de 40 kB, y una caja en una LAN cargada puede
	 * tardar.
	 */
	const val EPG_CONNECT_TIMEOUT_MS = 8_000
	const val EPG_READ_TIMEOUT_MS = 30_000

	/**
	 * Tope de la descarga del XMLTV.
	 *
	 * Medido el 05-oct sobre el site de pruebas: 7 canales con un día de
	 * programación ocupan 96 kB. Extrapolado a 120 canales y una semana, unos
	 * 12 MB. 24 deja holgura de sobra y sigue siendo un límite que distingue
	 * «guía grande» de «la URL no apunta a una guía».
	 *
	 * **Se descarga a fichero, no a memoria.** Esa es la diferencia de fondo
	 * con el `config.json`, y es lo que permite que el tope sea tan alto: lo
	 * que nunca cabe en una caja de 2 GB es el documento entero como `String`.
	 */
	/**
	 * Techo de la apertura con la marca del ISP, en milisegundos.
	 *
	 * **2,5 s, acordado en `diseno/tokens.json` (`tiempo.aperturaMax`) y en
	 * `REGISTRY_SCHEMA.md` §3**, y existe por una razón sola: la marca de un ISP
	 * no puede alargar el arranque de la caja de su abonado. Cualquier tecla lo
	 * salta.
	 *
	 * Para ponerlo en contexto: medido el 28-dic en la Skyworth, **una muestra**
	 * y con la APK de depuración, desde que arranca el proceso hasta que se
	 * pinta el primer fotograma pasan 5,8 s, y el logo de Palomera está en
	 * pantalla 1,3 s. O sea que la apertura cabe casi entera en hueco que hoy ya
	 * se pasa esperando.
	 */
	const val APERTURA_MAX_MS = 2_500L

	/**
	 * Los tres límites del PNG de apertura (`REGISTRY_SCHEMA.md` §3).
	 *
	 * Mismo criterio que el logo de la barra: la caja lo descarga por la red del
	 * ISP y lo guarda, así que el tope protege su red y el disco de un aparato
	 * de 2 GB. Lo que no cumple se descarta y la apertura se queda en Palomera.
	 */
	const val APERTURA_MAX_BYTES = 512L * 1024
	const val APERTURA_MAX_ANCHO = 1280
	const val APERTURA_MAX_ALTO = 720

	/**
	 * Cuánto se espera al registro en la **primera** apertura, cuando la caja
	 * todavía no sabe de qué ISP es.
	 *
	 * **Decisión de Edgar del 28-dic**, que cambia la regla anterior de
	 * «neutra la primera vez». Se pregunta por IP pública mientras se ve el
	 * logo de Palomera, así que esta espera **no se nota si cabe en el hueco**
	 * que el arranque ya gasta. Lo que no puede es alargarlo: si el registro no
	 * contesta en este plazo, se sigue sin marca y lo descargado servirá para la
	 * próxima.
	 */
	const val APERTURA_ESPERA_REGISTRO_MS = 1_200L

	/**
	 * Cuánto dura la parte de Palomera antes de ceder a la del ISP.
	 *
	 * **Palomera va primero, y es decisión de Edgar del 28-dic**: es lo que
	 * identifica la app en la caja de un abonado que no sabe a quién reclamar,
	 * y en Roku el logo propio es obligatorio, así que las cuatro apps se
	 * comportan igual. Novecientos milisegundos es lo que tarda en leerse un
	 * logo sin que parezca un parpadeo, y deja 1,6 s de los 2,5 para el ISP.
	 */
	const val APERTURA_PALOMERA_MS = 900L

	/**
	 * Margen de la espera de seguridad sobre [APERTURA_MAX_MS].
	 *
	 * Lo usa quien espera a la apertura, no la apertura misma: si el fragmento
	 * que la pinta muere antes de que salte su temporizador, nadie la cerraría
	 * y el arranque se quedaría colgado. Una marca que no se ve es un defecto;
	 * una caja que no arranca es una llamada a soporte.
	 */
	const val APERTURA_MARGEN_MS = 1_000L

	const val EPG_MAX_BYTES = 24L * 1024 * 1024

	/** Si el `config.json` no dice `refreshMinutes`. Una guía diaria no cambia más. */
	const val EPG_REFRESH_DEFAULT_MINUTES = 6 * 60

	/**
	 * Cuánto futuro se conserva en memoria al interpretar la guía.
	 *
	 * La barra solo enseña «ahora» y «luego», pero guardar solo dos haría que
	 * cada cambio de programa exigiera releer el fichero. Seis horas caben de
	 * sobra y cubren una tarde entera sin volver a disco.
	 */
	const val EPG_WINDOW_HOURS = 6

	/**
	 * Tope de programas por canal, y de canales con programación.
	 *
	 * Un XMLTV mal generado —un bucle, un canal con un programa por minuto— no
	 * puede llenar la memoria de la caja. Pasado el tope se dejan de añadir y
	 * se registra: la barra sigue funcionando con lo que entró, que está
	 * ordenado por hora y por tanto es lo más próximo.
	 */
	const val EPG_MAX_PROGRAMAS_POR_CANAL = 64
	const val EPG_MAX_CANALES = 500

	/**
	 * Margen hacia atrás al quedarse con los programas.
	 *
	 * Sin él, un programa que empezó hace dos horas y dura tres se habría
	 * descartado y la barra diría que no hay nada dando. Con él entra, y
	 * `franja()` lo reconoce como el de ahora.
	 */
	const val EPG_MARGEN_PASADO_HORAS = 6

	// --- pantalla G1 ---------------------------------------------------------

	/**
	 * Si la pantalla G1 sustituye a la rejilla de hoy
	 * (`DevOptions.pantallaG1Enabled`).
	 *
	 * **Apagado de fábrica**, que es lo que exige un borrador: la interfaz está
	 * congelada desde el 04-nov y esto cambia la pantalla por la que se juzga el
	 * producto entero. Se enciende desde el menú de desarrollador para mirarla
	 * en una tele.
	 */
	const val PANTALLA_G1_DEFAULT = false

	/**
	 * Cuánto tiene que quedarse quieto el foco antes de que el reproductor de
	 * la esquina sintonice el canal elegido.
	 *
	 * **Es el supuesto del diseño y la duda abierta de esta pantalla.** Sin
	 * espera, recorrer un grupo de 17 canales abriría diecisiete sesiones de
	 * decodificador en tres segundos, que es justo lo que una caja barata no
	 * aguanta. Con espera, la imagen llega cuando el abonado se para a mirar,
	 * que es cuando la quiere.
	 *
	 * 600 ms es el valor de salida y **no está validado en una tele**: en la
	 * Android TV virtual no se puede medir lo que cuesta, porque es un emulador
	 * sobre una máquina rápida (`CLAUDE.md` §9).
	 */
	const val G1_REPOSO_MS = 600L

	/**
	 * Cuántos programas lleva el panel de la derecha.
	 *
	 * Diez es lo que cabe en los 1080 píxeles del dibujo con renglones de 42;
	 * pedir más sería traer a memoria lo que nadie va a ver.
	 */
	const val G1_PROGRAMAS_EN_PANEL = 10

	/**
	 * La ventana de guía que pide la pantalla G1, más ancha que la de la barra.
	 *
	 * **Por qué no vale [EPG_WINDOW_HOURS].** Con seis horas, el panel de diez
	 * renglones sólo se llena si los programas duran media hora, y el corte de
	 * «Mañana» no aparece nunca antes de las seis de la tarde. Catorce horas
	 * cubren los diez renglones con programas de una hora y cruzan la
	 * medianoche desde media tarde, que es cuando alguien mira la parrilla.
	 *
	 * **Lo que cuesta está medido y escrito en `INTEGRACION_CANALES.md`.** No
	 * se sube más porque el tope por canal ([EPG_MAX_PROGRAMAS_POR_CANAL], 64)
	 * empezaría a recortar en canales de programas cortos, y un recorte
	 * silencioso en la cola de la parrilla es peor que una parrilla más corta.
	 */
	const val EPG_WINDOW_HOURS_G1 = 14

	/**
	 * Topes de los `extras`: los pares etiqueta/valor que un ISP puede añadir
	 * a un canal —o a la raíz— y que la app pinta **sin saber qué son**
	 * (`CLAUDE.md` §6).
	 *
	 * Existen porque sin ellos un `config.json` decide cuánto ocupa la barra
	 * de canal, y la barra vive encima del vídeo. Seis entradas de 40
	 * caracteres caben; sesenta empujan la guía fuera de la pantalla y el
	 * abonado no tiene forma de arreglarlo.
	 *
	 * **Lo que sobra se recorta en silencio.** Rechazar el canal entero por un
	 * texto largo sería desproporcionado, y avisar en pantalla convertiría un
	 * descuido del operador en un problema del abonado.
	 */
	const val EXTRAS_MAX_ENTRIES = 6
	const val EXTRAS_MAX_LABEL_CHARS = 24
	const val EXTRAS_MAX_VALUE_CHARS = 40
}
