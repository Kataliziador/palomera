package org.jellyfin.androidtv.ui.livetv

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment

/**
 * Una pantalla sin nada, y existe por una razón medida.
 *
 * Cuando el contrato se suspende, `MainActivity` tiene que **descargar lo que
 * el abonado esté viendo**: tapar el vídeo con el aviso no basta porque el
 * audio sigue sonando por debajo (medido el 26-dic). La forma de descargarlo
 * sin tocar el camino del VOD (§4.3) es navegar a otro sitio, que destruye el
 * fragmento del reproductor y con él su reproductor.
 *
 * **El problema es a dónde.** Navegar al inicio **tumbaba la app**: medido ese
 * mismo día contra el sitio de prueba con una suspensión real, el inicio pide
 * sus filas al Jellyfin del ISP desde un `launch(Dispatchers.IO)` que no
 * captura nada, el servidor contesta 403 a un abonado suspendido y la
 * excepción sube sin dueño. ACRA cerraba el proceso: la app desaparecía y el
 * abonado acababa en la lista de cuentas **sin leer el aviso**, que es justo
 * el defecto que este trabajo venía a arreglar.
 *
 * Así que el sitio al que se va no puede hablar con Jellyfin. Esta pantalla es
 * eso y nada más: un rectángulo negro. **Nunca se ve** —el aviso de suspensión
 * se dibuja encima y se traga las teclas—, y su único trabajo es ser un
 * destino al que ir para que el reproductor se suelte.
 *
 * No se arregla aquí el 403 sin capturar del inicio: es código del upstream en
 * el camino compartido con el VOD, y tocarlo pide validación en pantalla de
 * películas y series. Queda anotado como lo que es, un defecto heredado que
 * esta pantalla esquiva.
 */
class PantallaEnBlancoFragment : Fragment() {
	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = View(requireContext()).apply {
		setBackgroundColor(Color.BLACK)
	}
}
