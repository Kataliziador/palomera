package perfiles

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.livetv.perfiles.QueHaceElBoton
import org.jellyfin.livetv.perfiles.queHaceElBoton

/**
 * El botón de usuario de la barra: cambiar de perfil o cerrar sesión.
 *
 * El caso que importa es el tercero. Los otros dos ya se comportaban bien el
 * 29-dic y están aquí para que el arreglo no los rompa: un site sin perfiles
 * tiene que seguir cerrando sesión, porque ahí ese botón es lo único que hay
 * para cambiar de usuario.
 */
class BotonDePerfilTest : StringSpec({

	"un site sin perfiles cierra sesión, como siempre" {
		queHaceElBoton(sirveParaLaCuenta = false, perfilDeLaCaja = null) shouldBe
			QueHaceElBoton.CERRAR_SESION
	}

	"el titular de un site con perfiles va a la pantalla de perfiles" {
		queHaceElBoton(sirveParaLaCuenta = true, perfilDeLaCaja = null) shouldBe
			QueHaceElBoton.CAMBIAR_DE_PERFIL
	}

	// **La falla del 29-dic.** Dentro de un perfil la cuenta activa es otra y no
	// tiene nada apuntado, así que sin esta regla el botón cerraba la sesión y
	// mandaba a pedir un código de activación.
	"dentro de un perfil se cambia de perfil, aunque la cuenta no esté apuntada" {
		queHaceElBoton(sirveParaLaCuenta = false, perfilDeLaCaja = "p_4") shouldBe
			QueHaceElBoton.CAMBIAR_DE_PERFIL
	}

	"con las dos cosas, también" {
		queHaceElBoton(sirveParaLaCuenta = true, perfilDeLaCaja = "p_2") shouldBe
			QueHaceElBoton.CAMBIAR_DE_PERFIL
	}

	// Un valor en blanco es «no hay perfil», no un perfil llamado «». Si se
	// tratara como perfil, un apunte corrupto dejaría sin salida a un site que
	// no tiene perfiles: el botón llevaría a una pantalla vacía y cerrar sesión
	// se volvería imposible.
	"un apunte en blanco no es estar en un perfil" {
		queHaceElBoton(sirveParaLaCuenta = false, perfilDeLaCaja = "") shouldBe
			QueHaceElBoton.CERRAR_SESION
		queHaceElBoton(sirveParaLaCuenta = false, perfilDeLaCaja = "   ") shouldBe
			QueHaceElBoton.CERRAR_SESION
	}
})
