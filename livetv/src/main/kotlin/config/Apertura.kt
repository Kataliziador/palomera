package org.jellyfin.livetv.config

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.withTimeoutOrNull

import org.jellyfin.livetv.LiveTuning
import org.jellyfin.livetv.diagnostics.LiveLog

/**
 * Las reglas de la apertura: el logo de Palomera y, detrás, el del ISP animado.
 *
 * **Decisión de Edgar del 28-dic, y el orden no es un detalle.** Primero
 * Palomera, que es lo que identifica la app, y después la marca del proveedor.
 * Lo contrario dejaría una app sin nombre propio en la caja de un abonado que
 * no sabe a quién reclamar — y en Roku el logo propio es obligatorio, así que
 * las cuatro apps se comportan igual.
 *
 * **No es un vídeo, y eso está decidido** (`REGISTRY_SCHEMA.md` §3): el logo lo
 * anima cada app con uno de cinco efectos. Un vídeo por ISP abriría un
 * decodificador en el primer segundo del arranque, en cajas que no podemos
 * probar, y la forma de fallar de un decodificador en esta pila es la pantalla
 * negra silenciosa.
 *
 * Todo lo de este archivo es puro: se ejercita sin pantalla, sin registro y sin
 * caja, y lo leen igual Roku y las smart TV.
 */

/** Los cinco efectos del catálogo cerrado de `REGISTRY_SCHEMA.md` §3. */
enum class EfectoDeApertura {
	/** El logo aparece y ya. */
	NINGUNA,

	/** Funde desde negro. */
	APARECER,

	/** Entra creciendo. */
	ACERCAR,

	/** Entra desde un lado. */
	DESLIZAR,

	/** Un latido y se queda. */
	PULSO,

	// ---- los ocho de la ampliación del 28-dic ----

	/** El símbolo crece girando con un halo del acento, y un brillo cruza el logo. */
	DESTELLO,

	/** Cae desde arriba, rebota dos veces y se aplasta; el nombre sale de detrás. */
	REBOTE,

	/** Dos franjas inclinadas, del acento y blanca, cruzan y dejan el logo detrás. */
	CORTINA,

	/** Entra enorme y se clava, con onda circular y halo. */
	IMPACTO,

	/** Veintiocho puntos convergen y dejan el símbolo. */
	PARTICULAS,

	/** Dos luces giran alrededor mientras aparece. */
	ORBITA,

	/** Se enciende como un tubo de neón, con dos parpadeos como mucho. */
	NEON,

	/** El símbolo gira sobre su eje vertical, como una moneda. */
	MONEDA,
}

/**
 * El efecto que pide el registro, o [EfectoDeApertura.NINGUNA].
 *
 * **Lo desconocido no rompe nada**, que es la regla de §6 de `CLAUDE.md` para
 * todo el esquema: un servidor nuevo tiene que poder hablar con una APK vieja.
 * Un efecto que esta versión no conoce se registra y la apertura sale sin
 * animar, que es peor que lo pedido y muchísimo mejor que no salir.
 */
fun efectoDeApertura(crudo: String?): EfectoDeApertura {
	val texto = crudo?.trim()?.lowercase().orEmpty()
	if (texto.isEmpty()) return EfectoDeApertura.NINGUNA
	val efecto = EfectoDeApertura.entries.firstOrNull { it.name.lowercase() == texto }
	if (efecto == null) {
		LiveLog.warn("marca.efectoDesconocido", "animacion" to texto)
		// **Cae a `aparecer`, no a `ninguna`** (28-dic). Un efecto que esta
		// versión no conoce viene de un registro más nuevo, y lo que ese ISP
		// pidió fue una entrada animada: un fundido se parece mucho más a eso
		// que un corte seco. Un campo vacío sí es `ninguna`, porque entonces
		// nadie pidió nada.
		return EfectoDeApertura.APARECER
	}
	return efecto
}

/**
 * Si un archivo sirve como logo de apertura.
 *
 * Los tres límites son los del contrato y son duros, por la misma razón que los
 * del logo de la barra: **la caja lo descarga por la red del ISP y lo guarda**.
 * Un PNG de 8 MB en ~120 cajas es tráfico de su red y espacio de un aparato de
 * 2 GB, y en la pantalla no se ve mejor.
 *
 * Lo que no cumple **se descarta y se registra**; la apertura se queda en el
 * logo de Palomera. Nunca es un error que el abonado vea.
 */
fun logoDeAperturaValido(bytes: Long, ancho: Int, alto: Int): Boolean {
	if (bytes <= 0 || ancho <= 0 || alto <= 0) return false
	if (bytes > LiveTuning.APERTURA_MAX_BYTES) return false
	if (ancho > LiveTuning.APERTURA_MAX_ANCHO || alto > LiveTuning.APERTURA_MAX_ALTO) return false
	return true
}

/** Qué se enseña al abrir. */
enum class Apertura {
	/**
	 * Todavía no se sabe: fondo oscuro con la firma, y nada más.
	 *
	 * Dura lo que tarde en resolverse la marca, que en la primera apertura es
	 * una ida y vuelta al registro. Enseñar aquí el logo de Palomera para
	 * cambiarlo medio segundo después por el del ISP sería un parpadeo, y un
	 * parpadeo en la primera pantalla parece una app que falla.
	 */
	RESOLVIENDO,

	/** Sólo el logo de Palomera: no hay ISP reconocido, o hay algo más urgente. */
	SOLO_PALOMERA,

	/** La marca del ISP con su efecto, y la firma discreta debajo. */
	MARCA_DEL_ISP,
}

/**
 * Qué apertura toca.
 *
 * **Con el ISP reconocido, Palomera deja de abrir.** Decisión de Edgar del
 * 28-dic, que revisa la que él mismo había tomado esa tarde. El argumento que
 * la cambia es el de §8 de `CLAUDE.md` desde el principio: dentro de la app la
 * marca es la del ISP, y un logo nuestro delante compite con la de nuestro
 * propio cliente en su propia caja. La app se sigue identificando, pero con una
 * firma pequeña debajo del logo, que es lo que hace un fabricante y no un
 * competidor.
 *
 * **El caso del suspendido no es una optimización, es lo que hay que hacer.**
 * Un abonado al que le han cortado el servicio no puede esperar dos segundos y
 * medio de marca del proveedor para que le digan que está suspendido: está
 * mirando la tele sin saber por qué no entra. La marca se salta y el aviso sale
 * cuanto antes.
 */
fun aperturaQueToca(hayLogoDelIsp: Boolean, suspendido: Boolean): Apertura = when {
	suspendido -> Apertura.SOLO_PALOMERA
	hayLogoDelIsp -> Apertura.MARCA_DEL_ISP
	else -> Apertura.SOLO_PALOMERA
}

/**
 * Cuánto lleva recorrido un tramo de la animación, de 0 a 1.
 *
 * Los efectos se describen con tiempos absolutos —«el nombre a los 900 ms, el
 * brillo de 1450 a 2380»— porque así es como se leen y se corrigen mirando la
 * pantalla. Esto es lo que convierte el reloj en progreso, y está aquí y con
 * pruebas porque un tramo de duración cero divide por cero, y eso en una
 * animación no se ve: deja un `NaN` que borra el logo sin decir nada.
 */
fun tramo(ms: Long, desde: Long, hasta: Long): Float {
	// **El tope se comprueba primero**, y no es un detalle de estilo: un tramo
	// instantáneo tiene `desde == hasta`, y al revés salía 0 —el efecto no
	// llegaba a ocurrir nunca—.
	if (ms >= hasta) return 1f
	if (ms <= desde) return 0f
	val largo = hasta - desde
	return ((ms - desde).toFloat() / largo).coerceIn(0f, 1f)
}

/**
 * Si la apertura ya terminó.
 *
 * Tres salidas y ninguna puede faltar: el tope de
 * [LiveTuning.APERTURA_MAX_MS] —**la marca de un ISP no alarga el arranque de
 * la caja de su abonado**—, cualquier tecla, y el 403 que avisa de que hay algo
 * más urgente que enseñar.
 */
fun aperturaTerminada(
	transcurridoMs: Long,
	teclaPulsada: Boolean,
	suspendido: Boolean,
	topeMs: Long = LiveTuning.APERTURA_MAX_MS,
): Boolean = teclaPulsada || suspendido || transcurridoMs >= topeMs

/** Qué se dibuja de verdad, una vez se sabe si hay un logo que dibujar. */
enum class LoQueSePinta {
	/** El logo de Palomera, la apertura de siempre. */
	PALOMERA,

	/** El logo del ISP con su efecto, y la firma debajo. */
	MARCA_DEL_ISP,

	/**
	 * Sólo el fondo: ni un logo ni una letra.
	 *
	 * Es el hueco de unos pocos cuadros entre que la pantalla aparece y que el
	 * logo del ISP sale de disco. **Y no se ve**: lo que hay antes es la
	 * ventana de arranque de Android, con ese mismo fondo oscuro, así que la
	 * transición no existe. Lo que sí se veía era lo que había aquí hasta el
	 * 28-dic por la tarde — el logo de Palomera — y eso es un parpadeo.
	 */
	FONDO,
}

/**
 * Qué se pinta, y existe porque **la firma sola no puede salir nunca**.
 *
 * El 28-dic Edgar abrió la app en la Skyworth y vio durante casi tres segundos
 * un fondo oscuro con «Con tecnología de Palomera» en gris pequeño, sin logo y
 * sin animación: la app no identificaba nada y parecía rota. El estado
 * [Apertura.RESOLVIENDO] se había diseñado para evitar un parpadeo
 * Palomera → ISP, y el remedio salió peor que la enfermedad — un parpadeo dura
 * un cuadro y aquello duraba tres segundos.
 *
 * La regla, decidida ese día: **sin logo del ISP listo, la apertura de
 * Palomera de siempre.** La firma acompaña al logo del ISP; nunca va sola.
 *
 * `hayLogo` es si hay un mapa de bits **decodificado**, no si el plan lo
 * prometía: un PNG que no se puede decodificar tiene que caer aquí también, o
 * el mismo fondo vacío vuelve por otra puerta.
 *
 * ## Y Palomera tampoco puede salir *antes* de la marca del ISP
 *
 * Corregido la tarde del 28-dic, y lo rompió el arreglo de esa misma mañana.
 * Al hacer que «resolviendo» pintara Palomera se creó justo el parpadeo que el
 * estado existía para evitar: medido en la Skyworth, de que aparece la
 * pantalla (`Displayed … StartupActivity`, 17:20:54.689) a que empieza la
 * apertura del ISP (`apertura.empieza`, 17:20:54.997) van **308 ms** de logo
 * de Palomera, y en el vídeo del arranque se ven cuatro o cinco cuadros a
 * diez por segundo. Con el ISP reconocido, el abonado no tiene por qué ver
 * nuestra marca ni un cuadro (§8: dentro de la app la marca es la del ISP).
 *
 * `hayMarcaGuardada` es si esta caja **ya tiene en disco** el logo de apertura
 * de algún ISP. Se mira antes de pintar nada y es lo único que distingue «no
 * sé todavía quién es, pero viene uno» de «no hay ninguno»: en el primer caso
 * se espera con el fondo, en el segundo sale Palomera, que es lo correcto en
 * una instalación nueva y en un site sin marca.
 */
fun loQueSePinta(plan: Apertura, hayLogo: Boolean, hayMarcaGuardada: Boolean): LoQueSePinta = when {
	plan == Apertura.MARCA_DEL_ISP && hayLogo -> LoQueSePinta.MARCA_DEL_ISP
	plan == Apertura.RESOLVIENDO && hayMarcaGuardada -> LoQueSePinta.FONDO
	else -> LoQueSePinta.PALOMERA
}

/**
 * Espera a la marca **sin atarla al plazo**, y es el segundo arreglo del
 * 28-dic.
 *
 * ## Qué estaba mal
 *
 * La consulta al registro y la descarga del logo iban **dentro** de un
 * `withTimeoutOrNull(1200)`. Pero la petición es `HttpURLConnection` bloqueante
 * dentro de `withContext(Dispatchers.IO)` (`RegistryRepository`), y la E/S de
 * socket bloqueante **no se interrumpe por cancelación de corrutina**: el plazo
 * sólo surte efecto en el siguiente punto de suspensión, o sea cuando la
 * llamada ya ha vuelto.
 *
 * El resultado era lo peor de las dos cosas, y está medido en la caja el
 * 28-dic: la apertura se quedó en pantalla **2 940 ms** —de `onActivityResumed`
 * a «Opening next activity»— y soltó exactamente 8 ms después de que el
 * registro contestara, no al cumplirse el plazo. Se esperó todo, y además el
 * resultado se tiró: el `withTimeoutOrNull` devuelve `null` cuando el plazo ya
 * había vencido. Y como la descarga vivía dentro del bloque cancelado, **no se
 * guardaba nada**: `files/livetv/` seguía vacío tras varios arranques, así que
 * la promesa de «lo descargado vale para el arranque siguiente» era falsa y la
 * marca no habría salido nunca, ni al décimo arranque.
 *
 * ## Qué hace ahora
 *
 * El trabajo corre por su cuenta y esto sólo **espera un rato a ver si llega**.
 * Esperar un [Deferred] sí es un punto de suspensión, así que el plazo se
 * cumple de verdad; y como no se cancela a quien trabaja, la descarga termina
 * y el arranque siguiente ya la encuentra en disco.
 */
/**
 * Qué efecto se aplica, según lo que se vaya a pintar.
 *
 * **Palomera también se anima, y desde el 29-dic con [EfectoDeApertura.DESTELLO]**
 * (decisión de Edgar). Hasta ese día su logo salía quieto, y eso no era un caso
 * raro: es lo que ve una instalación nueva, un site sin marca configurada, y
 * —hasta el arreglo del mismo día— **cada arranque** de un abonado que entró con
 * código porque la IP de su site no está registrada. La apertura que más veces se
 * ve era la única que no se movía.
 *
 * El efecto del ISP no manda aquí porque en este caso **no hay ISP**: lo que se
 * pinta es nuestro logo, así que la animación es la nuestra.
 */
fun efectoQueToca(que: LoQueSePinta, delIsp: EfectoDeApertura): EfectoDeApertura = when (que) {
	LoQueSePinta.PALOMERA -> EfectoDeApertura.DESTELLO
	LoQueSePinta.MARCA_DEL_ISP -> delIsp
	LoQueSePinta.FONDO -> EfectoDeApertura.NINGUNA
}

/**
 * Si la firma «Con tecnología de Palomera» tiene sentido en pantalla.
 *
 * Sólo bajo la marca del ISP, que es para lo que se escribió: decir de quién es
 * el aparato cuando lo que se ve es la marca de otro. Debajo del logo de Palomera
 * diría dos veces lo mismo, y sobre el fondo sola es lo que Edgar vio el 28-dic y
 * que [loQueSePinta] existe para evitar.
 */
fun hayFirma(que: LoQueSePinta): Boolean = que == LoQueSePinta.MARCA_DEL_ISP

suspend fun <T> marcaSiLlegaATiempo(tope: Long, trabajo: Deferred<T>): T? =
	withTimeoutOrNull(tope) { trabajo.await() }

/**
 * Lo que hay que recordar de la marca, aparte del PNG.
 *
 * **Guardar el logo y no guardar cómo animarlo era guardar la mitad.** El
 * 29-dic Edgar vio la marca de su ISP salir plana en la caja: la apertura
 * dibujaba el logo sin entrada, sin brillo y sin acento. La causa, leída en el
 * código y no deducida, es que el camino de disco sacaba la marca de la
 * autorización guardada del registro —`registro-<host>.json`, que medido ese
 * día sólo lleva `authorized`, `site` y `until`—, nunca de lo que resolvió la
 * consulta por IP. Sin marca, el efecto caía a [EfectoDeApertura.NINGUNA].
 *
 * Y el arranque de disco **es el que importa**: la consulta por IP casi nunca
 * llega a tiempo (3,1 s medidos en la caja contra un plazo de 1,2 s), así que
 * lo que el abonado ve a partir del segundo encendido sale siempre de aquí.
 */
data class MarcaEnDisco(val efecto: EfectoDeApertura, val acento: Int?) {
	fun aTexto() = "efecto=${efecto.name.lowercase()}\nacento=${acento ?: ""}"
}

/**
 * Lee lo guardado, y **nada de lo que traiga puede tirar la apertura**.
 *
 * Un archivo ausente, truncado o de una versión que no entendemos vale lo
 * mismo que no tenerlo: se sigue con el logo y sin efecto, que es lo que ya
 * pasaba. Un efecto desconocido cae en `aparecer` por la misma razón que en
 * [efectoDeApertura]: vino de un registro más nuevo que pidió una entrada
 * animada.
 */
fun marcaEnDiscoDe(texto: String?): MarcaEnDisco? {
	val lineas = texto?.lineSequence()
		?.mapNotNull { l -> l.split('=', limit = 2).takeIf { it.size == 2 } }
		?.associate { it[0].trim() to it[1].trim() }
		.orEmpty()
	val crudo = lineas["efecto"]?.takeIf { it.isNotEmpty() } ?: return null
	return MarcaEnDisco(
		efecto = efectoDeApertura(crudo),
		acento = lineas["acento"]?.takeIf { it.isNotEmpty() }?.toIntOrNull(),
	)
}
