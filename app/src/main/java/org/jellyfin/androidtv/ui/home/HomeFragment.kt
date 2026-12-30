package org.jellyfin.androidtv.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.fragment.app.Fragment
import androidx.fragment.compose.AndroidFragment
import androidx.fragment.compose.content
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.data.repository.NotificationsRepository
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.shared.toolbar.MainToolbar
import org.jellyfin.androidtv.ui.shared.toolbar.MainToolbarActiveButton
import org.koin.android.ext.android.inject
import timber.log.Timber

class HomeFragment : Fragment() {
	private val sessionRepository by inject<SessionRepository>()
	private val serverRepository by inject<ServerRepository>()
	private val notificationRepository by inject<NotificationsRepository>()

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?
	) = content {
		val rowsFocusRequester = remember { FocusRequester() }

		val vista = LocalView.current
		var filas by remember { mutableStateOf<HomeRowsFragment?>(null) }

		// **Se pide hasta que haya una fila que pueda recibir una flecha.** El
		// upstream lo pide una sola vez, al componerse, y entonces el contenedor
		// de filas de Leanback está vacío: se queda el foco y no tiene a dónde
		// mover la selección, así que el mando muere. Ver [hayQuePedirElFoco].
		LaunchedEffect(rowsFocusRequester, filas) {
			val desde = System.currentTimeMillis()
			var vueltas = 0
			while (true) {
				val rejilla = filas?.verticalGridView
				val laFilaTieneElFoco = rejilla?.hasFocus() == true
				if (
					!hayQuePedirElFoco(
						filasPintadas = (rejilla?.childCount ?: 0) > 0,
						laFilaTieneElFoco = laFilaTieneElFoco,
						algoFueraTieneElFoco = vista.rootView.findFocus() != null && !laFilaTieneElFoco,
						transcurridoMs = System.currentTimeMillis() - desde,
					)
				) {
					// **Queda escrito cuánto costó.** La próxima vez que una
					// caja se quede sin responder, esta línea dice si fue esto
					// —y lo dice sin tener que compilar nada especial—.
					Timber.i(
						"foco.inicio ms=%d vueltas=%d filas=%d loTiene=%b",
						System.currentTimeMillis() - desde,
						vueltas,
						rejilla?.childCount ?: 0,
						laFilaTieneElFoco,
					)
					break
				}
				// **Falla mientras no haya nada enfocable**, que es parte del caso
				// que esto cubre, así que no se deja escapar la excepción.
				runCatching { rowsFocusRequester.requestFocus() }
				vueltas++
				delay(FOCO_INICIO_REINTENTO_MS)
			}
		}

		JellyfinTheme {
			Column {
				MainToolbar(MainToolbarActiveButton.Home)

				// The leanback code has its own awful focus handling that doesn't work properly with Compose view inteop to workaround this
				// issue we add custom behavior that only allows focus exit when the current selected row is the first one. Additionally when
				// we do switch the focus, we reset the leanback state so it won't cause weird behavior when focus is regained
				AndroidFragment<HomeRowsFragment>(
					modifier = Modifier
						.focusGroup()
						.focusRequester(rowsFocusRequester)
						.focusProperties {
							onExit = {
								val isFirstRowSelected = filas?.selectedPosition?.let { it <= 0 } ?: false
								if (requestedFocusDirection != FocusDirection.Up || !isFirstRowSelected) {
									cancelFocusChange()
								} else {
									filas?.selectedPosition = 0
									filas?.verticalGridView?.clearFocus()
								}
							}
						}
						.fillMaxSize(),
					onUpdate = { fragment ->
						filas = fragment
					}
				)
			}
		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		sessionRepository.currentSession
			.flowWithLifecycle(viewLifecycleOwner.lifecycle, Lifecycle.State.STARTED)
			.map { session ->
				if (session == null) null
				else serverRepository.getServer(session.serverId)
			}
			.onEach { server ->
				notificationRepository.updateServerNotifications(server)
			}
			.launchIn(viewLifecycleOwner.lifecycleScope)
	}
}
