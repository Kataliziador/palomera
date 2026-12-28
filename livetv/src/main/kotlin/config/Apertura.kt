package org.jellyfin.livetv.config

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
		return EfectoDeApertura.NINGUNA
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
	/** Sólo el logo de Palomera: no hay marca de ISP que enseñar, o no toca. */
	SOLO_PALOMERA,

	/** El de Palomera y, detrás, el del ISP con su efecto. */
	PALOMERA_Y_ISP,
}

/**
 * Qué apertura toca.
 *
 * **El caso del suspendido no es una optimización, es lo que hay que hacer.**
 * Un abonado al que le han cortado el servicio no puede esperar dos segundos y
 * medio de marca del proveedor para que le digan que está suspendido: está
 * mirando la tele sin saber por qué no entra. La marca se salta y el aviso sale
 * cuanto antes.
 */
fun aperturaQueToca(hayLogoDelIsp: Boolean, suspendido: Boolean): Apertura = when {
	suspendido -> Apertura.SOLO_PALOMERA
	hayLogoDelIsp -> Apertura.PALOMERA_Y_ISP
	else -> Apertura.SOLO_PALOMERA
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
