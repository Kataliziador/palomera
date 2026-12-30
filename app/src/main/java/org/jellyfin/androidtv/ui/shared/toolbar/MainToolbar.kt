package org.jellyfin.androidtv.ui.shared.toolbar

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import kotlinx.coroutines.flow.filterNotNull
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.ui.NowPlayingComposable
import org.jellyfin.androidtv.ui.base.Icon
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.ProvideTextStyle
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button
import org.jellyfin.androidtv.ui.base.button.ButtonDefaults
import org.jellyfin.androidtv.ui.base.button.IconButton
import org.jellyfin.androidtv.ui.base.button.IconButtonDefaults
import org.jellyfin.androidtv.ui.navigation.ActivityDestinations
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import androidx.compose.ui.platform.LocalContext
import org.jellyfin.livetv.perfiles.PerfilDeLaCaja
import org.jellyfin.livetv.perfiles.QueHaceElBoton
import org.jellyfin.livetv.perfiles.SitiosConPerfiles
import org.jellyfin.livetv.perfiles.queHaceElBoton
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.primaryImage
import org.jellyfin.sdk.api.client.ApiClient
import org.koin.compose.koinInject

enum class MainToolbarActiveButton {
	User,
	Home,
	LiveTv,
	Search,

	None,
}

@Composable
fun MainToolbar(
	activeButton: MainToolbarActiveButton = MainToolbarActiveButton.None,
) {
	val userRepository = koinInject<UserRepository>()
	val api = koinInject<ApiClient>()

	// Prevent user image to disappear when signing out by skipping null values
	val currentUser by remember { userRepository.currentUser.filterNotNull() }.collectAsState(null)
	val userImage = remember(currentUser) { currentUser?.primaryImage?.getUrl(api) }

	MainToolbar(
		userImage = userImage,
		activeButton = activeButton,
	)
}

@Composable
private fun MainToolbar(
	userImage: String? = null,
	activeButton: MainToolbarActiveButton,
) {
	val focusRequester = remember { FocusRequester() }
	val navigationRepository = koinInject<NavigationRepository>()
	// Si este site sirve perfiles: lo dejó escrito la última carga de la lista
	// (`SitiosConPerfiles`), así que aquí no hay que preguntarle a nadie. **Pero
	// no basta por sí sola**, y el porqué está en [queHaceElBoton].
	val contexto = LocalContext.current
	val sitiosConPerfiles = remember(contexto) { SitiosConPerfiles(contexto) }
	// **Y en qué perfil está esta caja**, que es lo que faltaba el 29-dic: la
	// marca de arriba es de la cuenta del titular, y dentro de un perfil la
	// cuenta activa es otra. Ver [queHaceElBoton].
	val perfilDeLaCaja = remember(contexto) { PerfilDeLaCaja(contexto) }
	val currentServerId = koinInject<ServerRepository>().currentServer.collectAsState().value?.id?.toString()

	// **La cuenta, no sólo el site** (ver `ClaveDePerfiles`): lo que el panel
	// contestó es de quien preguntó.
	val cuentaActual = koinInject<UserRepository>().currentUser.collectAsState().value?.id?.toString()
	val mediaManager = koinInject<MediaManager>()
	val sessionRepository = koinInject<SessionRepository>()
	val activity = LocalActivity.current
	val activeButtonColors = ButtonDefaults.colors(
		containerColor = JellyfinTheme.colorScheme.buttonActive,
		contentColor = JellyfinTheme.colorScheme.onButtonActive,
	)

	Toolbar(
		modifier = Modifier
			.focusRestorer(focusRequester)
			.focusGroup(),
		start = {
			ToolbarButtons {
				val userImagePainter = rememberAsyncImagePainter(userImage)
				val userImageState by userImagePainter.state.collectAsState()
				val userImageVisible = userImageState is AsyncImagePainter.State.Success

				IconButton(
					onClick = {
						if (activeButton != MainToolbarActiveButton.User) {
							// **En un site con perfiles este botón es «cambiar de
							// perfil», no «cerrar sesión».** Lo vio Edgar en una
							// tele el 22-dic: pulsarlo llevaba a la pantalla de
							// cuentas de Jellyfin —que se titula «¿Quién está
							// viendo?» igual que la de perfiles, y por eso
							// parecía la correcta— con los nombres internos de
							// las cuentas y un botón «Agregar cuenta».
							//
							// **No se destruye la sesión**, y es la diferencia
							// que importa: cambiar de perfil la cambia él solo,
							// por Quick Connect y cerrando la anterior
							// (`CambioDePerfil`). Tirarla antes dejaría a la caja
							// sin con qué pedirle al panel la lista de perfiles,
							// que es justo lo que hay que enseñar.
							val que = queHaceElBoton(
								sirveParaLaCuenta = sitiosConPerfiles.sirve(currentServerId, cuentaActual),
								perfilDeLaCaja = perfilDeLaCaja.actual(currentServerId),
							)
							if (que == QueHaceElBoton.CAMBIAR_DE_PERFIL) {
								navigationRepository.navigate(Destinations.perfiles)
							} else {
								mediaManager.clearAudioQueue()
								sessionRepository.destroyCurrentSession()

								// Open login activity
								activity?.startActivity(ActivityDestinations.startup(activity))
								activity?.finishAfterTransition()
							}
						}
					},
					colors = if (activeButton == MainToolbarActiveButton.User) activeButtonColors else ButtonDefaults.colors(),
					contentPadding = if (userImageVisible) PaddingValues(3.dp) else IconButtonDefaults.ContentPadding,
				) {
					if (!userImageVisible) {
						Icon(
							imageVector = ImageVector.vectorResource(R.drawable.ic_user),
							contentDescription = stringResource(R.string.lbl_switch_user),
						)
					} else {
						Image(
							painter = userImagePainter,
							contentDescription = stringResource(R.string.lbl_switch_user),
							contentScale = ContentScale.Crop,
							modifier = Modifier
								.aspectRatio(1f)
								.clip(IconButtonDefaults.Shape)
						)
					}
				}

				NowPlayingComposable(
					onFocusableChange = {},
				)
			}
		},
		center = {
			ToolbarButtons(
				modifier = Modifier
					.focusRequester(focusRequester)
			) {
				ProvideTextStyle(JellyfinTheme.typography.default.copy(fontWeight = FontWeight.Bold)) {
					Button(
						onClick = {
							if (activeButton != MainToolbarActiveButton.Home) {
								navigationRepository.navigate(
									Destinations.home,
									replace = true,
								)
							}
						},
						colors = if (activeButton == MainToolbarActiveButton.Home) activeButtonColors else ButtonDefaults.colors(),
						content = { Text(stringResource(R.string.lbl_home)) }
					)
					Button(
						onClick = {
							if (activeButton != MainToolbarActiveButton.LiveTv) {
								navigationRepository.navigate(Destinations.liveTv)
							}
						},
						colors = if (activeButton == MainToolbarActiveButton.LiveTv) activeButtonColors else ButtonDefaults.colors(),
						content = { Text(stringResource(R.string.pref_live_tv_cat)) }
					)
					Button(
						onClick = {
							if (activeButton != MainToolbarActiveButton.Search) {
								navigationRepository.navigate(Destinations.search())
							}
						},
						colors = if (activeButton == MainToolbarActiveButton.Search) activeButtonColors else ButtonDefaults.colors(),
						content = { Text(stringResource(R.string.lbl_search)) }
					)
				}
			}
		},
		end = {
			ToolbarButtons {
				IconButton(
					onClick = {
						activity?.startActivity(ActivityDestinations.userPreferences(activity))
					},
				) {
					Icon(
						imageVector = ImageVector.vectorResource(R.drawable.ic_settings),
						contentDescription = stringResource(R.string.lbl_settings),
					)
				}

				ToolbarClock()
			}
		}
	)
}
