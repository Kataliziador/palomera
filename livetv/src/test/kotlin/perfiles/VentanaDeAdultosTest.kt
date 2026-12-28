package perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.livetv.perfiles.VentanaDeAdultos

/**
 * Las dos horas que dura un desbloqueo de adultos (§7).
 *
 * **Lo que la app sabe es una pista, no la verdad.** Quien de verdad abre y
 * cierra la biblioteca es el panel, en la política de Jellyfin del perfil. Esto
 * sólo decide qué botón se enseña, y por eso se equivoca **hacia cerrado**: si
 * no está claro, se ofrece desbloquear. Enseñar «Bloquear» sobre una ventana ya
 * vencida haría pulsar un botón que no hace nada.
 */
class VentanaDeAdultosTest : StringSpec({

	val dosHoras = 2 * 60 * 60 * 1000L

	"recién desbloqueado, la ventana está abierta" {
		VentanaDeAdultos.abierta(desbloqueadoEn = 1_000L, ahora = 1_000L) shouldBe true
	}

	"a la hora y media sigue abierta" {
		VentanaDeAdultos.abierta(desbloqueadoEn = 0L, ahora = 90 * 60 * 1000L) shouldBe true
	}

	// El borde exacto se cuenta como cerrado. A los 7 200 000 ms el panel ya
	// quitó la biblioteca, así que enseñar «Bloquear» sería ofrecer deshacer
	// algo que ya está deshecho.
	"justo a las dos horas ya está cerrada" {
		VentanaDeAdultos.abierta(desbloqueadoEn = 0L, ahora = dosHoras) shouldBe false
	}

	"pasadas las dos horas, cerrada" {
		VentanaDeAdultos.abierta(desbloqueadoEn = 0L, ahora = dosHoras + 1) shouldBe false
	}

	"sin desbloqueo guardado, cerrada" {
		VentanaDeAdultos.abierta(desbloqueadoEn = null, ahora = 1_000L) shouldBe false
	}

	// **El reloj de la caja puede ir hacia atrás**, y no es raro: una caja sin
	// red arranca en 1970 y salta cuando NTP contesta. Con un desbloqueo en el
	// futuro, la resta sale negativa y «abierta» diría que sí durante horas.
	//
	// Se cierra. Vale lo mismo que en el bloqueo por intentos: lo que depende
	// del reloj de la caja no puede dar permisos.
	"un desbloqueo en el futuro no abre nada" {
		VentanaDeAdultos.abierta(desbloqueadoEn = 10_000L, ahora = 1_000L) shouldBe false
	}
})
