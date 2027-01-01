package mx.kataliziador.palomera.movil.catalogo

import org.jellyfin.livetv.config.ServiceUrl
import org.jellyfin.livetv.config.SiteAuthorization

/**
 * A qué servidor de canales mira este teléfono, y bajo qué clave lo guarda.
 *
 * ## La cascada, y por qué tiene cuatro escalones
 *
 * | | cuándo entra | para qué |
 * |---|---|---|
 * | **1. el ajuste manual** | sólo por `adb` | apuntar a un servidor de pruebas |
 * | **2. el registro** | si contestó y autoriza | mover el servicio de un site sin publicar una versión |
 * | **3. la convención** | siempre que haya servidor | el caso normal: misma máquina, otro puerto |
 * | **4. el de fábrica** | compilaciones de desarrollo | último recurso |
 *
 * **El registro precede a la convención, no la sustituye**
 * (`REGISTRY_SCHEMA.md` §5). Ésa es toda la razón de que el registro exista:
 * que cambiar dónde vive el servicio de canales de un ISP sea editar una fila
 * y no publicar una APK.
 *
 * ## La clave de caché es la otra mitad
 *
 * Se indexa por el **identificador** del servidor y no por su dirección
 * (`CLAUDE.md` §6): cambiar de dominio no tira la caché, y cambiar de site no
 * hereda su lineup.
 *
 * Y **una lista de pruebas no se guarda bajo la clave del site real**. El
 * ajuste manual cambia la *fuente* sin cambiar el *servidor*: sin esta regla,
 * quien apunta un teléfono a su portátil lo deja con el lineup equivocado
 * guardado como si fuera el del ISP, y se va.
 */
fun destinoDeCanales(
	servidor: String?,
	idServidor: String?,
	delRegistro: String?,
	manual: String?,
	deFabrica: String,
): Pair<String?, String> {
	val url = manual
		?: delRegistro
		?: ServiceUrl.configDesdeServidor(servidor)
		?: deFabrica.takeIf { it.isNotBlank() }

	val clave = when {
		manual != null -> "manual"
		// Un nombre que ningún identificador de Jellyfin puede tener, para que
		// dos teléfonos sin sesión no compartan archivo con un site real.
		else -> idServidor ?: "sin-servidor"
	}

	return url to clave
}

/**
 * Lo que el registro dijo de un host, ya resuelto.
 *
 * Lleva el [host] porque Compose conserva el último valor al cambiar de clave:
 * sin él, quien cierra sesión y entra en otro ISP miraría un momento los
 * canales del anterior.
 */
data class CanalesDelRegistro(val host: String, val url: String?)

/**
 * Dónde dice el registro que están los canales de este site, o `null` si no
 * dice nada y toca la convención.
 *
 * Es la misma regla que la caja (`LiveTvCatalog.comprobarAcceso`):
 *
 * - **con una autorización vigente no se pregunta** (`REGISTRY_SCHEMA.md` §4);
 * - **si el registro no contesta, vale la guardada aunque haya caducado**: un
 *   fallo nuestro no puede dejar sin canales a un site que ya funcionaba.
 */
suspend fun canalesDelRegistro(
	guardada: SiteAuthorization?,
	ahoraMs: Long,
	preguntar: suspend () -> SiteAuthorization?,
): String? {
	val vale = guardada?.takeIf { it.vigente(ahoraMs) } ?: preguntar() ?: guardada
	return vale?.takeIf { it.authorized }?.channelsUrl
}
