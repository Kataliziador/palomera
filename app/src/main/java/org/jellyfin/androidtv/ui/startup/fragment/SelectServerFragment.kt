package org.jellyfin.androidtv.ui.startup.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.add
import androidx.fragment.app.commit
import androidx.fragment.app.replace
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.jellyfin.livetv.config.AltaDecidida
import org.jellyfin.livetv.config.RegistryRepository
import org.jellyfin.livetv.config.conviene
import org.jellyfin.livetv.config.decidirAlta
import org.jellyfin.livetv.diagnostics.DevOptions
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.model.ConnectedState
import org.jellyfin.androidtv.auth.model.ConnectingState
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.model.ServerAdditionState
import org.jellyfin.androidtv.auth.model.UnableToConnectState
import org.jellyfin.androidtv.data.repository.NotificationsRepository
import org.jellyfin.androidtv.databinding.FragmentSelectServerBinding
import org.jellyfin.androidtv.ui.ServerButtonView
import org.jellyfin.androidtv.ui.SpacingItemDecoration
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.startup.StartupViewModel
import org.jellyfin.androidtv.util.ListAdapter
import org.jellyfin.androidtv.util.MenuBuilder
import org.jellyfin.androidtv.util.getSummary
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.koin.compose.koinInject

class SelectServerFragment : Fragment() {
	private var _binding: FragmentSelectServerBinding? = null
	private val binding get() = _binding!!
	private val startupViewModel: StartupViewModel by activityViewModel()

	private val registro by lazy { RegistryRepository(requireContext()) }

	/**
	 * Igual que en `ServerAddFragment`: el interruptor de desarrollador manda
	 * sobre lo compilado, que es lo que permite apuntar una caja a un registro
	 * de pruebas sin recompilar.
	 */
	private val direccionDelRegistro: String?
		get() = DevOptions(requireContext()).registryUrlOverride
			?: BuildConfig.REGISTRY_URL.takeIf { it.isNotBlank() }

	@Suppress("LongMethod")
	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
		_binding = FragmentSelectServerBinding.inflate(inflater, container, false)

		// Create spacing for recycler view of 8dp
		@Suppress("MagicNumber")
		val serverDivider = SpacingItemDecoration(0, 8)

		// Stored servers
		val storedServerAdapter = ServerAdapter(
			serverClickListener = { (_, server) ->
				requireActivity()
					.supportFragmentManager
					.commit {
						replace<StartupToolbarFragment>(R.id.content_view)
						add<ServerFragment>(
							R.id.content_view,
							null,
							bundleOf(
								ServerFragment.ARG_SERVER_ID to server.id.toString()
							)
						)
						addToBackStack(null)
					}
			},
			serverPopupBuilder = { server ->
				item(getString(R.string.lbl_remove)) {
					startupViewModel.deleteServer(server.id)
				}
			}
		)
		binding.storedServers.setHasFixedSize(true)
		binding.storedServers.addItemDecoration(serverDivider)
		binding.storedServers.adapter = storedServerAdapter

		// Discovery
		binding.discoveryServers.setHasFixedSize(true)
		binding.discoveryServers.addItemDecoration(serverDivider)
		val discoveryServerAdapter = ServerAdapter(
			serverClickListener = { (_, server) ->
				startupViewModel.addServer(server.address).onEach { state ->
					if (state is ConnectedState) {
						parentFragmentManager.commit {
							replace<StartupToolbarFragment>(R.id.content_view)
							add<ServerFragment>(
								R.id.content_view,
								null,
								bundleOf(
									ServerFragment.ARG_SERVER_ID to state.id.toString()
								)
							)
						}
					} else {
						items = items.map {
							if (it.server.id == server.id) StatefulServer(state, it.server)
							else it
						}

						// Show error as toast
						if (state is UnableToConnectState) {
							Toast.makeText(requireContext(), getString(
								R.string.server_connection_failed_candidates,
								state.addressCandidates
									.map { "${it.key} ${it.value.getSummary(requireContext())}" }
									.joinToString(prefix = "\n", separator = "\n")
							), Toast.LENGTH_LONG).show()
						}
					}
				}.launchIn(lifecycleScope)
			}
		)
		binding.discoveryServers.adapter = discoveryServerAdapter

		viewLifecycleOwner.lifecycleScope.launch {
			viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
				binding.discoveryProgressIndicator.isVisible = true
				binding.discoveryServers.isVisible = true
				binding.discoveryServers.isFocusable = false

				startupViewModel.storedServers.onEach { servers ->
					storedServerAdapter.items = servers.map { StatefulServer(server = it) }

					binding.storedServersTitle.isVisible = servers.isNotEmpty()
					binding.storedServers.isVisible = servers.isNotEmpty()
					binding.storedServers.isFocusable = servers.isNotEmpty()
					binding.welcomeTitle.isVisible = servers.isEmpty()
					binding.welcomeContent.isVisible = servers.isEmpty()

					// Make sure focus is properly set when no servers exist
					if (servers.isEmpty()) binding.enterServerAddress.requestFocus()

					// **El salto directo al site del abonado.** Si el registro
					// reconoce esta red, la caja ya sabe a dónde ir y no hace
					// falta que nadie pulse nada.
					//
					// **Se hace desde aquí y no desde `StartupActivity`** a
					// propósito: esta pantalla ya está dibujada, así que una
					// caja sin internet la ve al instante y se queda en ella:
					// el arranque no espera a nadie. Medido el 18-dic, la
					// consulta tarda 0,75 s con internet (tres muestras); sin
					// él, agotaría los 10 s de `REGISTRY_CONNECT_TIMEOUT_MS`,
					// y eso en `StartupActivity` serían diez segundos de
					// pantalla muerta en el caso que §6 da por hecho — la
					// caja que llega a la red del ISP y no a internet.
					if (servers.isEmpty()) saltarSiLaRedEsConocida(hayGuardados = false)
				}.launchIn(this)

				startupViewModel.discoveredServers.onEach { servers ->
					discoveryServerAdapter.items = servers.map { StatefulServer(server = it) }

					binding.discoveryServers.isFocusable = servers.any()
					binding.discoveryServers.isVisible = discoveryServerAdapter.itemCount > 0
					binding.discoveryNoneFound.isVisible = discoveryServerAdapter.itemCount == 0
				}.launchIn(this)

				binding.discoveryProgressIndicator.isVisible = false
			}
		}

		// Notifications
		binding.notifications.setContent {
			val notificationsRepository = koinInject<NotificationsRepository>()
			val notifications by notificationsRepository.notifications.collectAsState()

			Column(
				verticalArrangement = Arrangement.spacedBy(5.dp)
			) {
				for (notification in notifications) {
					if (!notification.public) continue

					Box(
						modifier = Modifier
							.fillMaxWidth()
							.clip(JellyfinTheme.shapes.medium)
							.background(colorResource(id = R.color.lb_basic_card_info_bg_color)),
					) {
						Text(
							text = notification.message,
							modifier = Modifier.padding(10.dp),
							color = colorResource(id = R.color.white),
						)
					}
				}
			}
		}

		// Manual
		binding.enterServerAddress.setOnClickListener {
			parentFragmentManager.commit {
				addToBackStack(null)
				replace<ServerAddFragment>(R.id.content_view)
			}
		}

		// Versión, para soporte. **Con el nombre de la app, no con el del
		// proyecto del que sale** (§8): esta es la primera pantalla de toda
		// instalación, lleva el logotipo de Palomera arriba y aquí no hay ningún
		// contexto de licencia que justifique nombrar al upstream — leído de
		// corrido, el pie decía que la app se llama «jellyfin-androidtv».
		//
		// La atribución que la GPL-2.0 sí exige vive donde le toca: en
		// Información, junto al aviso de «no afiliado» y al de licencias, y
		// ahí el identificador del fork se conserva a propósito.
		//
		// Sale de `app_name`, que el `build.gradle.kts` resuelve por tipo de
		// compilación, así que no hay marca escrita a mano (§5.12).
		@Suppress("SetTextI18n")
		binding.appVersion.text =
			"${getString(R.string.app_name)} ${BuildConfig.VERSION_NAME} ${BuildConfig.BUILD_TYPE}"

		// Set focus to fragment
		binding.root.requestFocus()

		return binding.root
	}

	/** Ya se saltó en esta instancia: no se repite al rotar ni al volver. */
	private var yaSalto = false

	/**
	 * Pregunta al registro y, si reconoce la red, se va sola al site de ese
	 * ISP. Ver el comentario de la llamada.
	 */
	private fun saltarSiLaRedEsConocida(hayGuardados: Boolean) {
		if (yaSalto) return
		yaSalto = true
		viewLifecycleOwner.lifecycleScope.launch {
			val respuesta = registro.proveedor(direccionDelRegistro)
			val decidida = decidirAlta(respuesta, registro.rechazados())
			if (!conviene(decidida, hayGuardados)) return@launch
			val proveedor = (decidida as AltaDecidida.EntrarEn).proveedor
			registro.recordarAltaAutomatica(proveedor.id, proveedor.serverUrl)
			// Por el camino de siempre: `ServerAddFragment` con la dirección
			// ya puesta la envía sola, así que si algo falla el error es el
			// que ya conocemos.
			if (!isAdded) return@launch
			requireActivity().supportFragmentManager.commit {
				addToBackStack(null)
				replace<ServerAddFragment>(
					R.id.content_view,
					args = bundleOf(ServerAddFragment.ARG_SERVER_ADDRESS to proveedor.serverUrl),
				)
			}
		}
	}

	override fun onDestroyView() {
		super.onDestroyView()

		_binding = null
	}

	override fun onResume() {
		super.onResume()

		startupViewModel.reloadStoredServers()
		startupViewModel.loadDiscoveryServers()
	}

	class ServerAdapter(
		var serverClickListener: ServerAdapter.(statefulServer: StatefulServer) -> Unit = {},
		var serverPopupBuilder: MenuBuilder.(server: Server) -> Unit = {},
	) : ListAdapter<StatefulServer, ServerAdapter.ViewHolder>() {
		override fun areItemsTheSame(old: StatefulServer, new: StatefulServer): Boolean = new.server == old.server

		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
			val view = ServerButtonView(parent.context).apply {
				layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
			}
			return ViewHolder(view)
		}

		override fun onBindViewHolder(holder: ViewHolder, statefulServer: StatefulServer) = with(holder.serverButtonView) {
			val (serverState, server) = statefulServer

			// Set data
			name = server.name
			address = server.address
			version = server.version

			state = when (serverState) {
				is ConnectingState -> ServerButtonView.State.CONNECTING
				is UnableToConnectState -> ServerButtonView.State.ERROR
				else -> ServerButtonView.State.DEFAULT
			}

			// Set actions
			setOnClickListener { serverClickListener(statefulServer) }
			setPopupMenu { serverPopupBuilder(server) }
		}

		inner class ViewHolder(
			val serverButtonView: ServerButtonView,
		) : RecyclerView.ViewHolder(serverButtonView)
	}

	data class StatefulServer(val state: ServerAdditionState? = null, val server: Server)
}
