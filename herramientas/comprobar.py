#!/usr/bin/env python3
"""Las comprobaciones obligatorias antes de un commit, ejecutables.

## Por qué existe

`CLAUDE.md` §4.7 define dos verificaciones que son la condición de que el VOD
no se rompa, y hasta hoy vivían **como markdown para copiar y pegar**: se
cumplían solo si alguien se acordaba.

La tercera no estaba en §4.7 y es la que más veces ha fallado: que un
interruptor nuevo esté **cableado de punta a punta**. Los pendientes 56, 57 y
66 son el mismo fallo tres veces en dos días —código escrito, probado por
unidad y sin conectar al final del cable—, y ninguna prueba lo veía porque las
tres listas que hay que tocar son independientes entre sí.

## Uso

    python3 herramientas/comprobar.py                   # todo
    python3 herramientas/comprobar.py --rapido          # sin pruebas de unidad
    python3 herramientas/comprobar.py --instalar-gancho # en cada clon nuevo

Sale con 0 si todo pasa. El gancho de pre-commit corre la versión rápida;
`.git/hooks/` no se versiona, de ahí el instalador.
"""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
DEVOPTS = RAIZ / "livetv/src/main/kotlin/diagnostics/DevOptions.kt"
MENU = RAIZ / "app/src/main/java/org/jellyfin/androidtv/ui/livetv/LiveTvDevMenuFragment.kt"

ROJO, VERDE, GRIS, FIN = "\033[31m", "\033[32m", "\033[90m", "\033[0m"

# Las seis categorías de §4.7, una a una. Si aparece algo que no está aquí, o
# es un error o hay que justificarlo en el commit **y** añadirlo a §4.7; eso
# último lo manda el propio documento.
PERMITIDO = [
	# La puerta de la interfaz táctil: es la APK única (CLAUDE.md §4.7).
	"app/src/main/java/org/jellyfin/androidtv/ui/tactil/",
	# La pantalla «¿Quién está viendo?» (21-dic, §4.7). No va en ui/livetv/
	# porque un perfil cambia también películas y series; el lector del
	# contrato vive en livetv/perfiles/ y esto es sólo pantalla.
	"app/src/main/java/org/jellyfin/androidtv/ui/perfiles/",
	# archivos de compilación
	r"^\.gitignore$",
	r"^settings\.gradle\.kts$",
	r"^app/build\.gradle\.kts$",
	r"^gradle/libs\.versions\.toml$",
	# las reglas de R8 de la compilación de producción (04-dic)
	r"^app/proguard-rules\.pro$",
	# los flujos de CI (17-dic, §4.7): sólo comprobación, nunca firma ni
	# publicación. `app-publish` está aquí porque se le **quita** el disparador
	# por etiqueta: metía la llave en GitHub y la firma no sale del servidor.
	r"^\.github/workflows/app-(test|build|lint|publish)\.yaml$",
	r"^\.github/workflows/gradlew-validate\.yaml$",
	# el etiquetador de conflictos del upstream, apagado el 01-ene: no puede
	# arrancar aquí y mandaba un correo de «failed» por cada push
	r"^\.github/workflows/repo-merge-conflict\.yaml$",
	# enganches de navegación
	r"^app/src/main/java/org/jellyfin/androidtv/ui/navigation/Destinations\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/shared/toolbar/MainToolbar\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/home/HomeFragmentLiveTVRow\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/home/HomeRowsFragment\.kt$",
	# el inicio pedía el foco una sola vez, con las filas todavía vacías, y el
	# mando se quedaba muerto hasta 19,5 s (29-dic, medido en la Skyworth)
	r"^app/src/main/java/org/jellyfin/androidtv/ui/home/HomeFragment\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/home/FocoDelInicio\.kt$",
	r"^app/src/test/kotlin/home/",
	# el tile de la biblioteca de TV en vivo del Jellyfin del ISP llevaba a la
	# guía vieja y a DVR; ahora apunta a la sección nueva (04-nov)
	r"^app/src/main/java/org/jellyfin/androidtv/ui/itemhandling/ItemLauncher\.java$",
	# la sección «TV en vivo» del inicio ya no dibuja nada: deja de ofrecerse
	# en Preferencias y deja de ser la ranura 5 de fábrica (04-nov)
	r"^app/src/main/java/org/jellyfin/androidtv/constant/HomeSectionType\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/preference/UserSettingPreferences\.kt$",
	# la excepción registrada de deviceProfile (retirada de nextlib)
	r"^app/src/main/java/org/jellyfin/androidtv/util/profile/deviceProfile\.kt$",
	# marca y avisos legales
	r"^app/src/main/AndroidManifest\.xml$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/preference/category/about\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/startup/fragment/ConnectHelpAlertFragment\.kt$",
	# el pie de versión llamaba «jellyfin-androidtv» a la app en la primera
	# pantalla de toda instalación; §8 no lo permite ahí (14-oct)
	r"^app/src/main/java/org/jellyfin/androidtv/ui/startup/fragment/SelectServerFragment\.kt$",
	r"^app/src/main/res/values[^/]*/strings\.xml$",
	# la pantalla de acceso mandaba al abonado a instalarse Jellyfin. Las
	# cadenas de upstream vienen traducidas a cuarenta idiomas, así que
	# sobrescribirlas en `values/` habría dejado el texto viejo en treinta y
	# nueve: hay que apuntar los layouts a cadenas propias (27-oct)
	r"^app/src/main/res/layout/fragment_user_login(_quick_connect)?\.xml$",
	# el subtítulo de esa misma pantalla caía a la cadena literal "Jellyfin"
	# cuando el servidor no traía nombre o aún no se había resuelto, y el velo
	# de su columna de texto dejaba un borde duro justo a la mitad de la
	# pantalla: color plano acabado en la guía del 50 % (30-oct)
	r"^app/src/main/java/org/jellyfin/androidtv/ui/startup/fragment/UserLoginFragment\.kt$",
	r"^app/src/main/res/drawable/velo_acceso\.xml$",
	# el aviso de «ninguna cuenta» perdía en es-MX la frase que dice qué
	# pulsar: el abonado leía un error en vez de una instrucción (31-oct)
	r"^app/src/main/res/layout/fragment_server\.xml$",
	# «Introduzca la dirección del servidor» sobre «Por favor, introduce…»:
	# usted y tú en la misma pantalla, la primera de toda instalación (30-oct)
	r"^app/src/main/res/layout/fragment_server_add\.xml$",
	# el nombre con el que se guarda un servidor sin nombre propio: decía
	# «Jellyfin Server» y se pinta en la lista de servidores y en el
	# subtítulo de la pantalla de acceso. Cae a la dirección (30-oct)
	r"^app/src/main/java/org/jellyfin/androidtv/auth/repository/ServerRepository\.kt$",
	# el selector de proveedor: la pantalla de alta pedía una dirección que
	# ningún abonado sabe. Añade dos rutas —por IP y por código— y no quita la
	# de escribirla (docs/selector-de-proveedor.md, 30-oct)
	r"^app/src/main/java/org/jellyfin/androidtv/ui/startup/fragment/ServerAddFragment\.kt$",
	# y el botón que lleva a esa pantalla, que seguía diciendo «Introducir
	# dirección del servidor» cuando detrás ya hay un selector (30-oct)
	r"^app/src/main/res/layout/fragment_select_server\.xml$",
	# el nombre con el que la app se presenta al Jellyfin del ISP: el
	# `ClientInfo` del SDK, la cabecera de autorización del informe de fallos y
	# el encabezado de los dos informes que se suben al servidor. Decía
	# «Jellyfin Android TV» en la lista de sesiones del site (27-oct)
	r"^app/src/main/java/org/jellyfin/androidtv/di/AppModule\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/telemetry/TelemetryService\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/util/profile/deviceProfileReport\.kt$",
	r"^app/src/main/res/drawable[^/]*/(app_logo|app_logo_simbolo|app_logo_nombre|app_banner_\w+|app_icon_\w+|ic_jellyfin|qr_jellyfin_docs)\.xml$",
	r"^app/src/main/res/mipmap[^/]*/(app_icon|app_banner)\.(png|xml)$",
	# la puerta de la sesión del abonado: 403 (suspendido) y «no contesta» se
	# trataban como un 401 y mandaban a la pantalla del código (28-oct)
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/LoginState\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/SessionFailure\.kt$",
	# y «ya estabas en ese usuario» se trataba como «no se pudo»: entrar al
	# perfil cuya sesión ya estaba abierta fallaba (26-dic)
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/SesionPuesta\.kt$",
	# La regla de cuántos fallos de red aguanta pedir el código de Quick Connect
	# antes de rendirse (26-dic). Función pura con pruebas, al lado de la del
	# sondeo porque es el mismo defecto por otra puerta.
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/InicioDeQuickConnect\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/auth/repository/SessionRepository\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/auth/repository/AuthenticationRepository\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/startup/fragment/ServerFragment\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/startup/fragment/UserLogin(Credentials|QuickConnect)Fragment\.kt$",
	r"^app/src/test/kotlin/auth/",
	# la salida de esa misma puerta: avisar a Jellyfin al dejar una cuenta,
	# para que la sesión no ocupe el cupo de teles (CLAUDE.md §4.7, 09-nov)
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/LiberarTele\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/auth/repository/LiberadorDeTele\.kt$",
	# El filtro que esconde los perfiles de la lista de cuentas (22-dic, §4.7).
	r"^app/src/main/java/org/jellyfin/androidtv/auth/repository/ServerUserRepository\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/di/AuthModule\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/startup/preference/EditUserScreen\.kt$",
	# y la misma puerta abría dos sesiones por caja: el token salía con un
	# DeviceId y la sesión hablaba con otro (CLAUDE.md §4.7, medido el 05-dic)
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/DispositivoDeSesion\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/AuthenticationStoreUser\.kt$",
	# El estado «el codigo vencio», que no es «este servidor no da codigos» (23-dic).
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/QuickConnectState\.kt$",
	# 19-dic: un bache de red mataba la pantalla del código (§4.7).
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/SondeoDelCodigo\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/AuthenticateMethod\.kt$",
	# El reintento de la sesión al volver la app al frente (28-dic): la regla
	# y el único sitio desde el que se dispara.
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/ReintentoDeSesion\.kt$",
	# el reproductor no mandaba la sesión, así que una película no abriría desde
	# internet: la puerta de la v21 pregunta por ella en todo /Videos* (31-dic)
	r"^app/src/main/java/org/jellyfin/androidtv/auth/model/CredencialDelReproductor\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/di/PlaybackModule\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/SessionInitializer\.kt$",
	# La apertura con la marca del ISP (28-dic): la pantalla propia, y los dos
	# archivos del arranque que la enseñan y la esperan.
	r"^app/src/main/java/org/jellyfin/androidtv/ui/apertura/",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/startup/fragment/SplashFragment\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/startup/StartupActivity\.kt$",
	r"^app/src/main/java/org/jellyfin/androidtv/ui/startup/UserLoginViewModel\.kt$",
	# 25-dic: la vigilancia del contrato cubria solo la seccion de canales, asi
	# que una pelicula de un abonado suspendido llegaba al final. Esta actividad
	# hospeda tambien la reproduccion de VOD, y es el unico sitio desde el que
	# una comprobacion la alcanza (CLAUDE.md §4.7).
	r"^app/src/main/java/org/jellyfin/androidtv/ui/browsing/MainActivity\.kt$",
	r"^app/src/main/res/layout/activity_main\.xml$",
	# las pruebas de la sección que no caben en el módulo porque necesitan
	# tipos de `app` — la tabla de decisiones del pendiente 84 (04-nov)
	r"^app/src/test/kotlin/livetv/",
	# la aplicación de teléfono: módulo nuevo, no toca `app/` (CLAUDE.md §4.7,
	# 08-nov). Comparte `:livetv` por ruta de Gradle, no por copia.
	r"^movil/",
	# utilería fuera de la app
	# la fuente de diseño de las cuatro apps (21-dic, §4.7): no se compila ni
	# viaja en el APK; de ella se generan los tokens de cada plataforma
	r"^diseno/",
	r"^herramientas/",
	r"^headend/",
	r"^\.claude/",
	# la conexión con el registro
	r"^app/src/main/res/xml/network_security_config\.xml$",
	# la excepción registrada del camino de VOD
	r"^playback/media3/exoplayer/build\.gradle\.kts$",
]

# Lo que **sí** puede decir «Jellyfin», con el motivo de cada uno. Es la lista
# que la comprobación g) obliga a mirar, y la frontera que traza es la de §8:
# nombrar el **software que el abonado tiene enfrente** es obligatorio
# —cambiarlo dejaría inservibles los mensajes de quien instala el site—, y
# **llamarnos Jellyfin** no, que es lo que hace legal el envío a Play.
#
# Van con motivo escrito y no como una lista de nombres a secas porque el
# trabajo que hace esta comprobación no es acordarse de la lista: es obligar a
# contestar «¿de quién habla esta frase?» cada vez que aparece una nueva.
DICEN_JELLYFIN = {
	"crash_report_toast": "el informe de fallo se sube al servidor del ISP",
	"livetv_legal_affiliation": "el «no afiliado» que §8 exige que esté",
	"pref_report_device_profile_summary": "describe lo que va a recibir ese servidor",
	"pref_report_device_profile_failure": "el que puede prohibir los informes es él",
	"server_setup_incomplete": "hay que abrir Jellyfin en un navegador, es cierto",
	"server_unsupported_notification": "la versión del servidor del ISP",
}

# Lo mismo para los literales del código. Los dos que hay son valores de
# diagnóstico —un `motivo` y una `procedencia` del latido—, no texto de
# pantalla, y nombran el servidor del que sale el host.
# **Y la minúscula tenía su propia rendija**, abierta a propósito y más ancha
# de la cuenta. El barrido de abajo sólo mira `Jellyfin` con mayúscula, y su
# motivo escrito era que «en minúscula es el paquete, el `namespace` y las URLs
# del upstream, que §8 no toca». Eso vale para `org.jellyfin.androidtv`, que
# lleva **puntos** — pero no para `jellyfin-androidtv`, que lleva **guion** y no
# es un paquete: es el nombre del proyecto del que salió este fork.
#
# Encontrado el 21-dic leyendo el registro de un arranque, no por esta
# herramienta: la app le pide al Jellyfin del ISP
# `GET /DisplayPreferences/livetv?client=jellyfin-androidtv`. O sea **la app
# llamándose jellyfin-androidtv al servidor del ISP**, que es lo que §8
# prohíbe, y un cuarto sitio además de los tres que se arreglaron el 27-oct.
# Las nueve comprobaciones salían en verde con eso dentro.
#
# El guion es lo que hace el barrido posible sin ahogarse en falsos positivos:
# distingue el nombre del proyecto del paquete y del `namespace`, que son los
# que aparecen dos mil veces.
NOMBRE_EN_MINUSCULA = {
	'jellyfin-androidtv ${BuildConfig.VERSION_NAME} ${BuildConfig.BUILD_TYPE}': (
		"about.kt: el identificador técnico del fork en la fila de versión. "
		"Decidido y escrito ahí: es lo que hace falta para diagnosticar y lo "
		"que la GPL-2.0 exige reconocer"
	),
	'Derivada de jellyfin-androidtv, bajo GPL-2.0. Incluye libVLC de VideoLAN, bajo LGPL-2.1. Código fuente: %1$s y videolan.org': (
		"livetv_legal_licenses: nombra el proyecto del que deriva, que es "
		"justo lo que §8 manda decir. No es la app llamándose así"
	),
	"jellyfin-androidtv": (
		"DisplayPreferencesStore.kt: **esto sí es el defecto**, y está aquí "
		"anotado y no arreglado — pendiente 87. Ese texto no es una etiqueta: "
		"es parte de la clave con la que el servidor guarda las preferencias, "
		"así que cambiarlo no las renombra, las deja huérfanas, y eso incluye "
		"las del VOD. Archivo fuera de §4.7 y en camino compartido"
	),
}

LITERALES_JELLYFIN = {
	"sin host de Jellyfin que consultar": "motivo de diagnóstico, no se pinta",
	"derivada de Jellyfin": "procedencia de la URL en el latido",
	"Pregunta al Jellyfin del ISP cada 15 min si el contrato sigue vivo. ":
		"la ayuda del interruptor del pendiente 84: nombra el servidor del ISP, "
		"que es a quien se le pregunta, y sólo se ve en el menú de depuración",
}

# `K_OVERLAY_MODE` está fuera de `CLAVES_DEL_MENU` a propósito: el overlay es
# instrumento de medida, no una degradación. Lo dice el comentario de la lista.
#
# `K_SIM_SUSPENDIDO_DESDE` tampoco es un interruptor: es el sello de tiempo que
# acompaña a `K_SIM_SUSPENDIDO` para saber cuándo saltar en el modo «en 45 s».
# No tiene fila propia porque no se enciende por separado —lo escribe la misma
# pulsación que enciende el simulador— y no va en `describe()` porque ahí ya
# sale «FINGE SUSPENDIDO=2», que es lo que hay que leer en una captura.
# `K_AUTHORIZATION` ya no es un interruptor: desde el 28-dic quien decide si se
# manda la sesión es el site, con su campo `listaPorAbonado`. La clave sigue
# existiendo porque `modoDeSesion` la lee para entender lo que guardó la versión
# anterior —una caja de pruebas que la tenía encendida no puede cambiar de
# comportamiento sola al actualizarse—, pero no tiene fila ni propiedad propia.
EXENTAS = {"K_OVERLAY_MODE", "K_SIM_SUSPENDIDO_DESDE", "K_AUTHORIZATION"}


class Informe:
	def __init__(self) -> None:
		self.fallos = 0

	def bien(self, que: str) -> None:
		print(f"{VERDE}  ✓ {que}{FIN}")

	def mal(self, que: str, detalle: list[str] = ()) -> None:
		print(f"{ROJO}  ✗ {que}{FIN}")
		for d in detalle:
			print(f"{GRIS}    {d}{FIN}")
		self.fallos += 1


def git(*args: str) -> list[str]:
	r = subprocess.run(["git", *args], cwd=RAIZ, capture_output=True, text=True)
	return [l for l in r.stdout.splitlines() if l.strip()]


def _tocados(*rutas: str) -> list[str]:
	"""Lo que cambió respecto a `upstream-base`, **incluido el árbol de trabajo**.

	**Esto decía `upstream-base..HEAD`, y así no podía hacer su trabajo.** §4.7
	llama a estas comprobaciones «verificación obligatoria **antes** de cada
	commit», y leyendo `HEAD` lo que veían era el commit *anterior*: justo lo
	que ya pasó la revisión. Lo que estaba a punto de entrar era invisible.

	Medido el 31-oct, no deducido: con una línea añadida a
	`ui/playback/PlaybackController.java` sin comprometer —el archivo que §4
	protege como invariante— la comprobación b) salía **en verde**. Es la
	familia del hueco que la `g)` cerró ayer: el instrumento no podía ver el
	caso que existe para ver.

	Sin `..HEAD`, `git diff` compara contra el árbol de trabajo y recoge lo
	preparado y lo no preparado. Los archivos nuevos no los ve ningún `diff`,
	así que se piden aparte; `--exclude-standard` respeta el `.gitignore`, que
	es lo que deja fuera los productos de compilación.
	"""
	_exige_upstream_base()
	cambiados = git("diff", "--name-only", "upstream-base", "--", *rutas)
	nuevos = git("ls-files", "--others", "--exclude-standard", "--", *rutas)
	return sorted(set(cambiados) | set(nuevos))


def _exige_upstream_base() -> None:
	"""Para en seco si no está la etiqueta contra la que se compara.

	**Es la familia del hueco del 31-oct otra vez, y se midió el 26-dic.** En un
	clon recién hecho la etiqueta `upstream-base` no viene —`git clone` no trae
	las etiquetas de un clon superficial—, y `git diff` contra una referencia
	que no existe no devuelve nada. Las dos comprobaciones que protegen el
	invariante del VOD salían entonces **en verde**:

	    ✓ a) fuera del módulo, solo las categorías de §4.7 (0 archivos)
	    ✓ b) el camino de VOD, intacto

	Ese «0 archivos» era el único indicio, y no lo lee nadie. Un comprobador que
	pasa por no poder mirar es peor que no tenerlo, porque se cree.

	La etiqueta está publicada en `origin` desde el 26-dic, así que el remedio
	es una orden; antes de ese día no existía fuera de la máquina de quien
	escribió el fork, y por eso §4.7 mandaba correr unas órdenes que en un clon
	ajeno no podían funcionar.
	"""
	if git("rev-parse", "--verify", "--quiet", "upstream-base^{commit}"):
		return
	raise SystemExit(
		"falta la etiqueta `upstream-base`, contra la que comparan a) y b).\n"
		"Sin ella las dos saldrían en verde sin mirar nada.\n"
		"Remedio:  git fetch --tags origin"
	)


def fuera_del_territorio(inf: Informe) -> None:
	"""§4.7 a) — nada tocado fuera de las seis categorías."""
	tocados = _tocados(
		":!livetv/", ":!app/src/main/java/org/jellyfin/androidtv/ui/livetv/",
		":!*/flavors/*", ":!*.md",
	)
	intrusos = [f for f in tocados if not any(re.search(p, f) for p in PERMITIDO)]
	if intrusos:
		inf.mal(
			"a) hay archivos tocados que §4.7 no registra",
			[*intrusos, "o es un error, o se justifica en el commit y se añade a §4.7"],
		)
	else:
		inf.bien(f"a) fuera del módulo, solo las categorías de §4.7 ({len(tocados)} archivos)")


def camino_de_vod(inf: Informe) -> None:
	"""§4.7 b) — el invariante: películas y series como en el upstream."""
	tocados = _tocados(
		"app/src/main/java/org/jellyfin/androidtv/ui/playback/", "playback/",
	)
	sobran = [f for f in tocados if f != "playback/media3/exoplayer/build.gradle.kts"]
	if sobran:
		inf.mal(
			"b) el camino de VOD está tocado, y eso rompe el invariante de §4",
			[*sobran, "sin que Edgar valide VOD contra la APK de M0, esto no se entrega"],
		)
	else:
		inf.bien("b) el camino de VOD, intacto")


def _propiedades(fuente: str) -> dict[str, str]:
	"""Qué propiedad de `DevOptions` lee cada clave `K_*`.

	`var` y `val`: `registryUrlOverride` es de solo lectura y la primera versión
	de esto la dio por inexistente.

	**El `get()` puede ocupar varias líneas, y hasta el 28-dic esto no lo veía**
	—el patrón exigía la clave en la misma línea que `get()`—. `modoDeSesion`
	llama a una función con los argumentos nombrados en tres renglones, que es
	Kotlin perfectamente normal, y la comprobación lo leyó como «ninguna
	propiedad la lee»: un interruptor bien cableado señalado como roto. Es la
	familia del hueco del 31-oct, el instrumento ciego al caso que existe para
	ver, sólo que esta vez grita de más en lugar de callar.
	"""
	salida: dict[str, str] = {}
	for m in re.finditer(
		# Hasta `set(`, hasta una línea en blanco o hasta la siguiente
		# declaración: lo que sea que llegue antes.
		r"\b(?:var|val)\s+(\w+)\s*:\s*[\w?<>, ]+?\s*(?:\n\s*)?get\(\)"
		r"((?:.|\n)*?)(?=\n\s*set\(|\n\s*\n|\n\t(?:var|val|fun|private)\b|\Z)",
		fuente,
	):
		for clave in re.findall(r"\b(K_[A-Z_]+)\b", m.group(2)):
			salida.setdefault(clave, m.group(1))
	return salida


def _envoltorios(fuente: str) -> dict[str, set[str]]:
	"""Qué propiedad de `DevOptions` se apoya en qué otra.

	Hace falta porque el motor **no** lee `minBufferOverrideMs`: lee
	`minBufferMs`, que es `minBufferOverrideMs ?: LiveTuning.MIN_BUFFER_MS`. Sin
	seguir ese salto, esta comprobación grita que los dos ajustes de buffer
	están muertos, y es mentira. Fue su primer falso positivo.
	"""
	de: dict[str, set[str]] = {}
	for m in re.finditer(r"\b(?:var|val)\s+(\w+)\s*:[^\n]*\n?\s*get\(\)\s*=([^\n]*)", fuente):
		de[m.group(1)] = set(re.findall(r"\b([a-z]\w+)\b", m.group(2)))
	return de


def _bloque(fuente: str, desde: str, hasta: str) -> str:
	i = fuente.find(desde)
	if i < 0:
		return ""
	j = fuente.find(hasta, i)
	return fuente[i : j if j > 0 else len(fuente)]


def _consumidas_fuera() -> str:
	"""Todo el código que puede leer una opción, menos el propio DevOptions."""
	partes = []
	for raiz in (RAIZ / "livetv/src/main", RAIZ / "app/src/main/java/org/jellyfin/androidtv/ui/livetv"):
		for f in raiz.rglob("*.kt"):
			if f.name != "DevOptions.kt":
				partes.append(f.read_text())
	return "\n".join(partes)


def interruptores_cableados(inf: Informe) -> None:
	"""El cable entero: clave → propiedad → CLAVES_DEL_MENU → describe() → quien la usa."""
	fuente = DEVOPTS.read_text()
	menu = MENU.read_text()
	afuera = _consumidas_fuera()

	declaradas = set(re.findall(r'const val (K_[A-Z_]+) = "', fuente))
	propiedad = _propiedades(fuente)
	envoltorios = _envoltorios(fuente)
	# Anclado en la **declaración**, no en el primer "CLAVES_DEL_MENU" del
	# archivo, que es su uso en `isDegraded` cincuenta líneas antes. Con el
	# ancla mala el bloque se comía media clase y esta comprobación no
	# detectaba nada: lo dijo la prueba de quitar una clave a propósito.
	lista = _bloque(fuente, "private val CLAVES_DEL_MENU = listOf(", "\n\t\t)")
	describe = _bloque(fuente, "fun describe(", "\n\t}")

	def la_usa_alguien(prop: str) -> bool:
		if re.search(rf"\.{prop}\b", afuera):
			return True
		# Un salto de indirección: alguien de fuera lee un envoltorio que la lee.
		return any(
			prop in apoyos and re.search(rf"\.{envoltura}\b", afuera)
			for envoltura, apoyos in envoltorios.items()
		)

	fallos: list[str] = []
	avisos: list[str] = []
	for clave in sorted(declaradas - EXENTAS):
		prop = propiedad.get(clave)
		falta = []
		if prop is None:
			falta.append("ninguna propiedad la lee")
		else:
			if clave not in describe and not re.search(rf"\b{prop}\b", describe):
				falta.append("describe()")
			if not la_usa_alguien(prop):
				falta.append("NADIE LA USA: está escrita y no llega al motor")
		if clave not in lista:
			falta.append("CLAVES_DEL_MENU")
		if falta:
			fallos.append(f"{clave} → falta en: {', '.join(falta)}")
		elif f"dev.{prop}" not in menu:
			# No es un fallo: hay opciones que solo se ponen empujando el XML por
			# adb (`INTEGRACION_CANALES.md`), y es su uso legítimo.
			avisos.append(f"{clave} ({prop}) no tiene fila en el menú; solo por adb")

	if fallos:
		inf.mal(
			"c) hay interruptores a medio cablear — el fallo de los pendientes 56, 57 y 66",
			fallos,
		)
	else:
		inf.bien(f"c) los {len(declaradas - EXENTAS)} interruptores llegan al final del cable")
	for a in avisos:
		print(f"{GRIS}    · {a}{FIN}")


def confianza_en_cada_conexion(inf: Informe) -> None:
	"""Toda conexión propia que pueda ir por TLS pasa por `RegistryTrust`.

	El fallo que esto atrapa no es de lógica: es de **olvido**. La confianza
	ampliada estaba bien construida y probada desde el 05-oct, y al
	`config.json` no se le aplicaba —tres semanas, anotado sin tachar en
	`LIVETV_PLAN.md`—. No da error visible: la caja vieja entra a Jellyfin,
	consigue autorización y se queda con la sección de canales vacía.

	Grano de archivo, no de llamada: si un archivo abre conexiones, tiene que
	nombrar `RegistryTrust.aplicarA`. No distingue dos conexiones en el mismo
	archivo donde solo una lo use; para eso están las pruebas de unidad.
	"""
	culpables = []
	for ruta in sorted((RAIZ / "livetv/src/main").rglob("*.kt")):
		fuente = ruta.read_text(encoding="utf-8")
		if "openConnection()" not in fuente:
			continue
		if "RegistryTrust.aplicarA" not in fuente:
			culpables.append(str(ruta.relative_to(RAIZ)))
	if culpables:
		inf.mal(
			"e) hay conexiones propias sin la confianza de RegistryTrust",
			[*culpables, "una caja con Android 5.0-7.1.0 se queda sin lista y sin error visible"],
		)
	else:
		inf.bien("e) las conexiones propias pasan por RegistryTrust")


def la_app_no_se_llama_jellyfin(inf: Informe) -> None:
	"""Ningún idioma puede decir que esta app es Jellyfin.

	`CLAUDE.md` §8 distingue dos usos del nombre: **nombrar el software que el
	abonado tiene enfrente** —«este servidor usa Jellyfin %1$s»— está bien y
	tiene que seguir; **llamarnos Jellyfin** no, y es lo que hace legal el
	envío a Play.

	El fallo que esto atrapa es de traducción, no de texto. Las cadenas se
	corrigieron en `values/`, que es el idioma por defecto, y las cuarenta
	traducciones del upstream seguían diciendo Jellyfin. En una caja mexicana
	gana `values-es-rMX`, así que la primera pantalla de toda instalación
	decía «¡Bienvenido a Jellyfin!» — en el único mercado donde se publica.
	Encontrado el 29-oct poniendo el emulador en es-MX; en inglés no se veía.

	La regla es automática y no lleva lista: si `values/` ya **no** dice
	Jellyfin para una clave, ningún idioma puede decirlo. Lo que sigue
	nombrando al servidor del ISP lo dice también `values/`, así que queda
	fuera sin tener que enumerarlo, y un mensaje nuevo del upstream que hable
	del servidor no hace saltar esto.

	Importa sobre todo **después de un rebase**: el upstream vuelve a traer
	sus traducciones, y sin esta comprobación el fallo vuelve callado.
	"""
	res = RAIZ / "app/src/main/res"

	def cadenas(ruta: Path) -> dict[str, str]:
		import xml.etree.ElementTree as ET

		try:
			raiz = ET.parse(ruta).getroot()
		except ET.ParseError as fallo:
			inf.mal(f"f) {ruta.relative_to(RAIZ)} no es XML válido", [str(fallo)])
			return {}
		return {
			n.get("name"): "".join(n.itertext())
			for n in raiz
			if n.tag == "string" and n.get("name")
		}

	base = cadenas(res / "values/strings.xml")
	culpables = []
	for ruta in sorted(res.glob("values-*/strings.xml")):
		for clave, texto in cadenas(ruta).items():
			# Si `values/` también lo dice, habla del servidor del ISP (§8).
			if "Jellyfin" in texto and "Jellyfin" not in base.get(clave, "Jellyfin"):
				culpables.append(f"{ruta.parent.name}: {clave}")
	if culpables:
		inf.mal(
			"f) hay idiomas que llaman Jellyfin a esta app",
			[
				*culpables[:12],
				*([f"... y {len(culpables) - 12} más"] if len(culpables) > 12 else []),
				"se quita la cadena del idioma y cae en la de values/ (§8)",
			],
		)
	else:
		inf.bien(f"f) ningún idioma llama Jellyfin a la app ({len(list(res.glob('values-*/strings.xml')))} idiomas)")


def nadie_mas_se_llama_jellyfin(inf: Informe) -> None:
	"""Ni una cadena viva ni un literal del código llaman Jellyfin a esta app.

	**La f) tiene un punto ciego, y lo encontró un ojo y no ella.** Compara
	cada idioma contra `values/`, así que su regla —«si `values/` ya no lo
	dice, ningún idioma puede decirlo»— deja fuera por construcción dos
	cosas: lo que dice `values/` mismo, y lo que no es una cadena. El 30-oct
	el subtítulo de la pantalla de acceso caía a un `?: "Jellyfin"` escrito a
	mano en Kotlin —la app llamándose Jellyfin en la primera pantalla de toda
	instalación— y las seis comprobaciones salieron en verde. Se vio mirando
	una captura de pantalla.

	Esto cierra las dos rendijas. Son dos barridos contra una lista que lleva
	el motivo de cada excepción:

	- **los literales** de `app/`, `livetv/` y `app/build.gradle.kts` que
	  contienen `Jellyfin` con mayúscula. En minúscula es el paquete, el
	  `namespace` y las URLs del upstream, que §8 no toca;
	- **las cadenas de `values/` que alguien usa.** Las huérfanas pasan a
	  propósito: hay dos —`login_quickconnect_step_1`, que se quedó sin
	  referencia al apuntar los layouts de acceso a cadenas propias (27-oct),
	  y `licenses_link_description`— y borrarlas agrandaría el diff contra
	  upstream sin que nadie las llegue a ver. Si un rebase las vuelve a
	  enganchar, esto salta, que es exactamente cuando hace falta.

	La lista va con motivo escrito y no como nombres a secas porque el
	trabajo de esta comprobación no es acordarse de ella: es obligar a
	contestar «¿de quién habla esta frase?» cada vez que aparece una nueva.

	Lo que **no** cubre, y conviene saberlo antes de confiarse: una frase
	cosida a trozos en tiempo de ejecución, y un nombre que llegue del
	servidor. Lo segundo es el caso del `serverName` del site, y por eso el
	respaldo de ese nombre es la dirección y no una marca.
	"""
	import xml.etree.ElementTree as ET

	fuentes = sorted(
		{
			*(RAIZ / "app/src/main").rglob("*.kt"),
			*(RAIZ / "app/src/main").rglob("*.java"),
			*(RAIZ / "livetv/src/main").rglob("*.kt"),
			RAIZ / "app/build.gradle.kts",
		}
	)
	culpables = []
	literales = 0
	minusculas = 0
	for ruta in fuentes:
		texto = ruta.read_text(errors="ignore")
		for literal in re.findall(r'"([^"\n]*Jellyfin[^"\n]*)"', texto):
			literales += 1
			if literal not in LITERALES_JELLYFIN:
				culpables.append(f'{ruta.relative_to(RAIZ)}: "{literal}"')
		# El guion, no el punto: `jellyfin-androidtv` es el nombre del proyecto;
		# `org.jellyfin.androidtv` es el paquete y no se toca (§8).
		for literal in re.findall(r'"([^"\n]*jellyfin-androidtv[^"\n]*)"', texto):
			minusculas += 1
			if literal not in NOMBRE_EN_MINUSCULA:
				culpables.append(f'{ruta.relative_to(RAIZ)}: "{literal}" (en minúscula)')

	usos = "\n".join(
		p.read_text(errors="ignore")
		for raiz in (RAIZ / "app/src/main", RAIZ / "livetv/src/main")
		for p in raiz.rglob("*")
		if p.suffix in (".kt", ".java", ".xml")
	)
	vivas = 0
	try:
		base = ET.parse(RAIZ / "app/src/main/res/values/strings.xml").getroot()
	except ET.ParseError as fallo:
		inf.mal("g) values/strings.xml no es XML válido", [str(fallo)])
		return
	for nodo in base:
		if nodo.tag != "string" or not nodo.get("name"):
			continue
		clave = nodo.get("name")
		texto = "".join(nodo.itertext())
		mayuscula = "Jellyfin" in texto
		minuscula = "jellyfin-androidtv" in texto
		if not mayuscula and not minuscula:
			continue
		if f"R.string.{clave}" not in usos and f"@string/{clave}" not in usos:
			continue  # huérfana: nadie la pinta
		vivas += 1
		if mayuscula and clave not in DICEN_JELLYFIN:
			culpables.append(f"values/strings.xml: {clave}")
		if minuscula:
			minusculas += 1
			if texto not in NOMBRE_EN_MINUSCULA:
				culpables.append(f"values/strings.xml: {clave} (en minúscula)")

	if culpables:
		inf.mal(
			"g) algo llama Jellyfin a la app, o dice Jellyfin sin motivo escrito",
			[
				*culpables,
				"si habla del servidor del ISP, va a DICEN_JELLYFIN /",
				"LITERALES_JELLYFIN con el motivo; si habla de la app, §8 no lo permite",
			],
		)
	else:
		inf.bien(
			f"g) los {literales} literales y las {vivas} cadenas vivas que dicen "
			f"Jellyfin hablan del servidor del ISP, y los {minusculas} "
			f"«jellyfin-androidtv» tienen motivo escrito"
		)


def pruebas(inf: Informe) -> None:
	r = subprocess.run(
		["./gradlew", ":livetv:test", "--console=plain", "-q"],
		cwd=RAIZ, capture_output=True, text=True,
	)
	if r.returncode == 0:
		inf.bien("d) :livetv:test en verde")
	else:
		inf.mal("d) :livetv:test falla", (r.stdout + r.stderr).splitlines()[-20:])


def ninguna_direccion_de_site(inf: Informe) -> None:
	"""h) — ninguna dirección de servidor escrita en el repositorio.

	**Decisión de Edgar del 04-nov: en escritos públicos no se revela ninguna
	dirección, y menos de un servidor.** Este repositorio es público, así que
	eso es esto.

	**La primera versión de esta comprobación sólo miraba las públicas**, y la
	regla que le dio origen era más estrecha: `docs/prueba-cerrada.md` §6
	prohíbe la dirección del segundo site porque ahí hay contenido real cuyos
	derechos responde Edgar, y el revisor de Google entra por el demo
	precisamente para no verlo. Esa regla llevaba desde el 31-oct sin
	instrumento y el 04-nov se incumplió: la IP de ese site entró dos veces en
	`LIVETV_LOG.md`. Al ampliarla Edgar la generalizó, y con razón — había **68
	apariciones de cinco máquinas** repartidas por `CLAUDE.md` §9, seis
	herramientas, cuatro pruebas y el `build.gradle.kts`.

	Una dirección de la LAN de un cliente no es un secreto criptográfico, y la
	comprobación no se escribe como si lo fuera: es que **publicada dice qué hay
	montado, en qué puerto y con qué versión**, y eso no se lo debemos a nadie.

	**No lleva escrita ninguna dirección, y es deliberado**: un comprobador que
	guarde el dato que prohíbe publicar es el propio fallo con otro nombre. Lo
	que busca es la **forma**, así que también pilla el site del ISP siguiente,
	que nadie ha escrito todavía. Las de verdad viven en
	`herramientas/entorno.local`, fuera del control de versiones.

	Pasan tres clases de cosas, y las tres con su motivo escrito por lo mismo
	que `DICEN_JELLYFIN`: el trabajo no es acordarse de la lista, es contestar
	«¿de quién es esta dirección?» cada vez que aparece una nueva.

	1. **Los rangos de documentación de la RFC 5737** —`192.0.2.*`,
	   `198.51.100.*`, `203.0.113.*`—, que existen para esto y no son de nadie.
	   Las pruebas de `ServiceUrl` y del registro los usan.
	2. **Dos ejemplos genéricos**, `192.168.1.10` y `127.0.0.1`. El primero es
	   la pasarela típica de cualquier casa y aparece en el texto de ayuda que
	   lee el abonado y en los contratos; el segundo es localhost. Un esquema
	   sin ejemplos es inservible.
	3. **Tres resolutores públicos** citados como ejemplo en documentación de
	   red.

	**El filtro de las públicas es `is_global`, y la primera versión no lo
	era.** Enumeraba a mano lo que hay que dejar pasar —privada, loopback,
	multicast, reservada, link-local— y se probó con `203.0.113.7`, que es la
	red de documentación: salió **en verde** y pareció funcionar. No era que
	funcionara, era que `ipaddress` cuenta esas redes como privadas y ninguna de
	las negaciones las nombraba.
	"""
	import ipaddress

	# Ver el punto 1, 2 y 3 de arriba. Cada una con de quién es.
	PERMITIDAS = {
		"127.0.0.1": "localhost",
		"0.0.0.0": "«todas las interfaces», no una máquina",
		"192.168.1.10": "ejemplo genérico de LAN doméstica, en el texto del abonado y en los contratos",
		"10.0.0.5": "el ISP imaginario de los ejemplos de CONFIG_SCHEMA.md, un contrato con otros dos proyectos",
		"1.1.1.1": "resolutor de Cloudflare, citado como ejemplo",
		"8.8.8.8": "resolutor de Google, citado como ejemplo",
		"9.9.9.9": "resolutor de Quad9, citado como ejemplo",
		"10.0.2.2": "la máquina anfitriona vista desde cualquier emulador de Android; una constante de la plataforma, no un servidor",
	}
	# RFC 5737: reservadas para documentación. No son de nadie y no se enrutan.
	DOCUMENTACION = (
		ipaddress.IPv4Network("192.0.2.0/24"),
		ipaddress.IPv4Network("198.51.100.0/24"),
		ipaddress.IPv4Network("203.0.113.0/24"),
	)
	# Los proveedores de DNS dinámico con los que se publica un site. Un host
	# bajo uno de éstos es por definición la dirección de una máquina concreta.
	DNS_DINAMICO = re.compile(
		r"\b[a-z0-9][a-z0-9.-]*\.(?:ddns\.net|duckdns\.org|no-ip\.\w+|dyndns\.\w+|"
		r"zapto\.org|hopto\.org|serveftp\.com|myftp\.(?:biz|org))\b",
		re.IGNORECASE,
	)

	patron_ip = re.compile(r"\b\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}\b")
	intrusas: dict[str, set[str]] = {}
	for ruta in git("ls-files"):
		archivo = RAIZ / ruta
		try:
			texto = archivo.read_text(errors="ignore")
		except OSError:
			continue

		for encontrada in patron_ip.findall(texto):
			if encontrada in PERMITIDAS:
				continue
			try:
				dir_ip = ipaddress.IPv4Address(encontrada)
			except ipaddress.AddressValueError:
				continue
			if any(dir_ip in red for red in DOCUMENTACION):
				continue
			if dir_ip.is_loopback or dir_ip.is_multicast or dir_ip.is_link_local:
				continue
			if dir_ip.is_unspecified or dir_ip.is_reserved:
				continue
			# Lo que queda es una privada de verdad o una enrutable: las dos son
			# la dirección de una máquina y las dos sobran aquí.
			intrusas.setdefault(encontrada, set()).add(ruta)

		for host in DNS_DINAMICO.findall(texto):
			intrusas.setdefault(host, set()).add(ruta)

	if intrusas:
		inf.mal(
			"h) hay una dirección de servidor escrita en el repositorio",
			[
				f"{donde_esta} — en {', '.join(sorted(archivos))}"
				for donde_esta, archivos in sorted(intrusas.items())
			] + [
				"las direcciones van en herramientas/entorno.local (CLAUDE.md §9);",
				"si es un ejemplo ficticio, se añade a PERMITIDAS con su motivo",
			],
		)
	else:
		inf.bien("h) ninguna dirección de servidor en el repositorio")


# Las reglas de detekt que señalan **código muerto**, y solo ésas.
#
# Detekt lleva configurado desde el principio y nadie lo mira: no rompe la
# compilación y no estaba aquí, así que sus 539 avisos del 04-nov eran un
# montón que nadie abre. La mayoría es ruido legítimo —332 `MagicNumber` que
# son `dp` de Compose y divisiones por 1000 para formatear un log, no sintonía
# de §5.7—, y por eso **esta comprobación no pide detekt en verde**: pedirlo
# obligaría a callar reglas útiles para que el montón bajara.
#
# Lo que sí pide es que no quede código muerto, porque es lo que de verdad se
# colaba: el 04-nov quedaron sin usar `navigationRepository` en
# `HomeRowsFragment` —residuo del commit que borró la fila del inicio, el mismo
# que se justificaba diciendo que la clase «se borra en vez de pudrirse»—, el
# parámetro `tamano` de `LogoDeCanal` y dos parámetros de `opcionesDe`. Los
# cuatro estaban en el informe de detekt del día anterior.
REGLAS_DE_CODIGO_MUERTO = (
	"UnusedParameter",
	"UnusedPrivateProperty",
	"UnusedPrivateMember",
	"UnusedPrivateClass",
	"UnusedImport",
)


INFORME_DETEKT = RAIZ / "build/reports/detekt/detekt.xml"


def _es_nuestro(ruta: str) -> bool:
	"""Si de ese archivo respondemos nosotros.

	**Son tres sitios, no dos.** La primera versión de esta comprobación miraba
	`livetv/` y `ui/livetv/`, y con eso **no habría visto el defecto que la hizo
	nacer**: el `navigationRepository` que quedó muerto en `HomeRowsFragment`,
	que vive en `ui/home/`. Nuestro código es el módulo, la interfaz de la
	sección **y los archivos que §4.7 nos deja tocar fuera de los dos**, que es
	exactamente la lista `PERMITIDO` de arriba — así esto se amplía solo cada
	vez que esa lista crece.

	Lo que queda fuera es el upstream, y queda fuera a propósito: §4 prohíbe
	tocarlo, así que un aviso suyo haría salir roja una comprobación que nadie
	puede arreglar. Hoy son tres —`MediaCodecCapabilitiesTest`, un `@Preview` de
	`fadingEdges` y un parámetro de `playback/jellyfin`— y no son nuestros.
	"""
	if ruta.startswith("livetv/src/"):
		return True
	if ruta.startswith("app/src/main/java/org/jellyfin/androidtv/ui/livetv/"):
		return True
	return any(re.search(p, ruta) for p in PERMITIDO)


def nada_de_codigo_muerto(inf: Informe) -> None:
	"""i) — ninguna de las reglas de código muerto de detekt, en nuestro código.

	**Lee el informe XML, no la salida de la consola, y la primera versión leía
	la consola.** Con eso daba un falso negativo de libro: `./gradlew detekt`
	deja la tarea en `UP-TO-DATE` en cuanto nada ha cambiado y entonces **no
	reimprime ni un aviso**, así que la comprobación salía en verde por no ver
	nada, no por no haber nada. Medido el 04-nov: con 534 avisos en el informe,
	la consola imprimió cero y la comprobación pasó.

	Que saliera bien al probarla al revés no la salvaba — meter un parámetro
	muerto cambia un archivo, así que detekt se volvía a ejecutar y sí imprimía.
	El instrumento funcionaba **solo en la condición en que se probó**, que es
	la trampa contra la que avisa la propia regla de medir antes de afirmar.

	El informe en disco no tiene ese problema: lo escribe la tarea y sigue
	siendo válido mientras siga `UP-TO-DATE`, porque lo que la deja así es que
	el código no haya cambiado.
	"""
	r = subprocess.run(
		["./gradlew", "detekt", "--console=plain", "-q"],
		cwd=RAIZ, capture_output=True, text=True,
	)
	if not INFORME_DETEKT.exists():
		inf.mal(
			"i) detekt no dejó informe que leer",
			[str(INFORME_DETEKT.relative_to(RAIZ))]
			+ (r.stdout + r.stderr).splitlines()[-10:],
		)
		return

	import xml.etree.ElementTree as ET

	try:
		arbol = ET.parse(INFORME_DETEKT)
	except ET.ParseError as fallo:
		inf.mal("i) el informe de detekt no se puede leer", [str(fallo)])
		return

	muerto = []
	for archivo in arbol.getroot().findall("file"):
		ruta = (archivo.get("name") or "").replace(str(RAIZ) + "/", "")
		if not _es_nuestro(ruta):
			continue
		for aviso in archivo.findall("error"):
			regla = (aviso.get("source") or "").split(".")[-1]
			if regla in REGLAS_DE_CODIGO_MUERTO:
				muerto.append(f"{ruta}:{aviso.get('line')} [{regla}] {aviso.get('message')}")

	if muerto:
		inf.mal("i) queda código muerto en nuestro código", sorted(muerto))
	else:
		inf.bien("i) ningún código muerto en nuestro código, según detekt")


GANCHO = """#!/bin/sh
# Las comprobaciones obligatorias de CLAUDE.md §4.7, más el cable de los
# interruptores. Para saltárselo a propósito: git commit --no-verify
exec python3 -I "$(git rev-parse --show-toplevel)/herramientas/comprobar.py" --rapido
"""


def instalar_gancho() -> int:
	"""`.git/hooks/` no se versiona, así que el gancho se reinstala por clon."""
	destino = RAIZ / ".git/hooks/pre-commit"
	if destino.exists() and GANCHO.strip() not in destino.read_text():
		print(f"{ROJO}ya hay un pre-commit distinto en {destino}; no lo piso{FIN}")
		return 1
	destino.write_text(GANCHO)
	destino.chmod(0o755)
	print(f"{VERDE}gancho instalado en {destino}{FIN}")
	return 0


def main() -> int:
	if "--instalar-gancho" in sys.argv:
		return instalar_gancho()

	inf = Informe()
	fuera_del_territorio(inf)
	camino_de_vod(inf)
	interruptores_cableados(inf)
	confianza_en_cada_conexion(inf)
	la_app_no_se_llama_jellyfin(inf)
	nadie_mas_se_llama_jellyfin(inf)
	ninguna_direccion_de_site(inf)
	if "--rapido" in sys.argv:
		print(f"{GRIS}    d) pruebas de unidad omitidas (--rapido){FIN}")
		print(f"{GRIS}    i) detekt omitido (--rapido){FIN}")
	else:
		pruebas(inf)
		nada_de_codigo_muerto(inf)

	print()
	if inf.fallos:
		print(f"{ROJO}{inf.fallos} comprobación(es) fallando{FIN}")
		return 1
	print(f"{VERDE}todo en orden{FIN}")
	return 0


if __name__ == "__main__":
	sys.exit(main())
