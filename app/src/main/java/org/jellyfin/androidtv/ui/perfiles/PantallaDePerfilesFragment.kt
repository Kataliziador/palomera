package org.jellyfin.androidtv.ui.perfiles

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.koin.android.ext.android.inject

/**
 * «¿Quién está viendo?» en el **camino real**, no en el menú de desarrollador
 * (`PERFILES_SCHEMA.md` §4).
 *
 * **Qué arregla, y lo vio Edgar en una tele el 22-dic.** Hasta ese día esta
 * pantalla sólo se abría desde el menú de desarrollador, así que al entrar al
 * site lo que salía era **la pantalla de cuentas de Jellyfin** —que se titula
 * «¿Quién está viendo?» igual que ésta— con los nombres internos de las cuentas
 * y un botón «Agregar cuenta». El botón de la persona de la barra volvía ahí, no
 * a los perfiles.
 *
 * Desde aquí los dos caminos llevan al mismo sitio: el arranque y ese botón.
 *
 * **Si el site no sirve perfiles, esta pantalla se quita de en medio** y el
 * inicio ocupa su lugar sin que se vea nada. Es lo que permite ponerla en el
 * arranque de **todos** los sites —la mayoría no tiene panel todavía— sin
 * cambiarles una sola pantalla.
 */
class PantallaDePerfilesFragment : Fragment() {
	private val navegacion by inject<NavigationRepository>()

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	) = content {
		JellyfinTheme {
			Box(modifier = Modifier.fillMaxSize()) {
				EleccionDePerfil(
					// **Se reinicia la navegación, no se apila.** Volver atrás
					// desde el inicio al selector dejaría al abonado eligiendo
					// perfil con una sesión ya cambiada, que no significa nada.
					onSinPerfiles = { navegacion.reset(Destinations.home, clearHistory = true) },
					onHecho = { navegacion.reset(Destinations.home, clearHistory = true) },
				)
			}
		}
	}
}
