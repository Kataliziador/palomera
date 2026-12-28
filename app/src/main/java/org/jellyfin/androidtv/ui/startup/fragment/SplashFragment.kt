package org.jellyfin.androidtv.ui.startup.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.Fragment
import androidx.compose.ui.graphics.Color
import androidx.fragment.compose.content
import org.jellyfin.androidtv.ui.apertura.PantallaDeApertura
import org.jellyfin.androidtv.ui.apertura.ProgresoDeApertura
import org.jellyfin.androidtv.ui.base.JellyfinTheme

/**
 * La apertura.
 *
 * **Desde el 28-dic no es sólo el logo de Palomera**: detrás va el del ISP con
 * su efecto, si el registro lo mandó y la caja ya lo tiene guardado. El orden
 * —Palomera primero, para identificar la app— es decisión de Edgar, y está
 * razonado en `PantallaDeApertura`. Qué se enseña y cuándo acaba lo deciden las
 * reglas puras de `Apertura.kt`, en el módulo y con pruebas.
 *
 * **Sin marca de ISP pinta exactamente lo que pintaba antes**, que es lo que
 * hace seguro este cambio en una pantalla compartida con el VOD.
 */
@Composable
fun SplashScreen() {
	val plan by ProgresoDeApertura.plan.collectAsState()
	val logo by ProgresoDeApertura.logoDelIsp.collectAsState()
	val simbolo by ProgresoDeApertura.simboloDelIsp.collectAsState()
	val nombre by ProgresoDeApertura.nombreDelIsp.collectAsState()
	val efecto by ProgresoDeApertura.efecto.collectAsState()
	val acento by ProgresoDeApertura.acento.collectAsState()
	val marcaGuardada by ProgresoDeApertura.marcaGuardada.collectAsState()

	PantallaDeApertura(
		plan = plan,
		logoDelIsp = logo,
		hayMarcaGuardada = marcaGuardada,
		simboloDelIsp = simbolo,
		nombreDelIsp = nombre,
		efecto = efecto,
		acento = Color(acento),
		alTerminarElTope = ProgresoDeApertura::cumpleElTope,
	)
}

class SplashFragment : Fragment() {
	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?
	) = content {
		JellyfinTheme {
			SplashScreen()
		}
	}
}
