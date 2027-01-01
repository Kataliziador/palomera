# CLAUDE.md

Reglas de este repositorio. Léelas completas antes de tocar código.

---

## 1. Qué es este proyecto

Fork de `jellyfin-androidtv` (GPL-2.0) con **un módulo nuevo y aislado para
canales de TV en vivo**. Todo el VOD de Jellyfin queda **intacto**.

El producto se vende a varios ISPs mexicanos. **Una sola APK, una sola ficha
en Google Play**, publicada por nosotros; la marca de cada ISP se aplica en
caliente al conectar (§8).

**Todo lo que la app consume vive en el site del ISP**, en su LAN:

```
EN EL SITE DE CADA ISP
┌───────────────────────────────────────────────┐
│ Satélite Ku ─→ Cesbo Astra ─→ Flussonic ─→ HLS│  ← headend propio del ISP
│                                               │
│ Jellyfin            ← VOD, lo alimentamos      │
│                       nosotros con Katalog     │
│ Servidor de canales ← lista + marca + EPG      │
└───────────────────────────────────────────────┘
                      ↑ LAN
              APK en la caja del abonado
```

Consecuencias que mandan sobre todo lo demás:

- **Cada ISP tiene su propio headend y su propio lineup.** Los canales de
  producción no son los de `CHANNELS.md` y nadie los habrá medido. El motor
  tiene que decidir solo, por canal y por caja (`LIVETV_ENGINE.md` §4).
- **El tramo app → contenido es LAN.** Lo medido en este repositorio es
  representativo de producción, y los objetivos de §10 son exigibles.
- **Nosotros entramos al site** —ya lo hacemos con Katalog—, así que la
  configuración del headend y del servidor de canales es trabajo nuestro, no
  del ISP. Lo que no es nuestro es la antena y lo que el ISP decida emitir.

Documentos hermanos:
- `CONFIG_SCHEMA.md` — contrato entre el servicio de canales de cada site y la
  APK. Lo que el miniservicio tiene que emitir.
- `REGISTRY_SCHEMA.md` — contrato entre el registro de sites y la APK. Qué
  autoriza, qué liga y qué pasa cuando no contesta.
- `INTEGRACION_CANALES.md` — cómo se comporta esta app, para quien escribe el
  servicio de canales.
- `INTEGRACION_REGISTRO.md` — lo mismo, para quien escribe el autorizador.

### Tres proyectos, y este escribe los contratos

| Proyecto | Ruta | Qué hace |
|---|---|---|
| APK | aquí | la app. **Escribe los contratos y los documentos de integración** |
| Servicio de canales | `/home/proyectos/servidor-canales` | uno por ISP, en su site: lista, EPG y marca |
| Autorizador | `/home/proyectos/autorizador` | uno en total, en internet: autoriza y liga |

Los otros dos llevan una **copia** del contrato que les toca, con el commit del
que salió. Comprueban si se quedaron atrás mirando el log de este repositorio.

**Regla de sincronía:** si cambia `CONFIG_SCHEMA.md` o `REGISTRY_SCHEMA.md`, o
cambia el comportamiento que describen los `INTEGRACION_*.md` —tiempos de
espera, escalera de respaldo, qué se descarta, qué se mide— **se actualiza el
`INTEGRACION_*.md` correspondiente en el mismo commit**. Ahí es donde el otro
proyecto va a mirar, y un documento de integración desfasado es peor que no
tenerlo: se cree.

**Los contratos solo crecen hacia atrás compatible:** campos nuevos, nunca
significados distintos para campos existentes. Si hiciera falta lo segundo, se
sube `version` y se dice en el documento de integración.
- `PERFILES_SCHEMA.md` — contrato entre el panel de abonados de cada site y las
  cuatro apps, para perfiles: cuántos, cómo se entra a otro, los dos PIN, cómo
  se cuentan las teles y qué ve un perfil infantil. **Escrito el 21-dic y
  todavía sin implementar en ninguna app**; se escribió primero porque son
  cinco proyectos que tienen que coincidir.
- `diseno/tokens.json` — los colores, la letra, los espacios y los tiempos de
  las cuatro apps, de los que se generan los de cada plataforma. Hoy nadie
  genera nada con él (§4.7).
- `CHANNELS.md` — datos medidos de cada canal. Fuente de verdad, no adivines.
- `LIVETV_ENGINE.md` — especificación del motor: cascada, capacidades, sintonía.
- `LIVETV_PLAN.md` — fases de trabajo y criterios de cierre.
- `LIVETV_LOG.md` — bitácora. Se actualiza al cerrar cada fase.
- `PLAY.md` — qué hace falta para publicar y **quién lo hace**. Lo irreversible
  —nombre de paquete y clave de firma—, el formulario de Seguridad de los datos
  con lo que la app manda de verdad, y la oferta de código que exige la GPL-2.0.

---

## 2. Principio rector

**Los canales se reproducen tal cual llegan del satélite.**

El motor se desarrolla y afina para funcionar con la señal como se recibe:
MPEG-2, audio MP2, entrelazado, anamórfico, varias pistas de audio. Cuando un
canal presente un problema, la solución se busca **en el cliente**.

Los canales de referencia son los de **satélite 77W y 70W** (ver `CHANNELS.md`).
Los de TotalPlay son H.264 progresivo sin particularidades y sirven de línea base.

**Única excepción permitida, y ya decidida:** el **audio se normaliza a AAC
en Flussonic**. Cuesta muy poca CPU en el servidor y no toca el video. Se elevó
de "opción disponible" a política el 2026-09-22, porque con ~120 canales la
excepción caso por caso no escala. El video **nunca** se transcodifica.

Consecuencia: la app no necesita decoders de MP2, MP3 ni AC-3, y con ellos
desaparecen la extensión FFmpeg, el NDK y toda la compilación nativa.

### El AAC ya no está garantizado, y así es como falla

Esa decisión se tomó cuando había **un** headend y era nuestro. Con uno por ISP
(§1), el AAC pasa de garantía a **requisito de despliegue**: se cumple en los
sites donde lo configuramos bien, y no se cumple en los demás.

**La forma en que falla es silenciosa y cara.** La caja de pruebas decodifica
`audio/mpeg`, `audio/ac3` y `audio/eac3` por hardware, así que un canal mal
normalizado **se oye perfecto aquí** y es silencio en una caja barata sin esos
decoders. Nadie se entera hasta que llama un abonado de un site al que hay que
ir. Es exactamente contra lo que avisa §9.

Tres defensas, y las tres se aplican:

1. **El generador del `config.json` no publica un canal cuyo audio no sea
   AAC**, o lo marca. Es el momento más barato de detectarlo, porque el dato lo
   da la API de Flussonic.
2. **La app registra siempre el códec de audio recibido** y lo eleva a aviso
   cuando no es AAC. Una línea —`audio.noNormalizado canal=X codec=mp2`—
   convierte «un abonado no tiene sonido» en «el canal 207 de este site no pasó
   por la normalización».
3. **La guía de Flussonic es el manual de despliegue de cada site**, no una
   ayuda interna: `segment_duration 2`, `segment_count 12`, origen por
   `tshttp://`, `source_timeout` y `EXT-X-SERVER-CONTROL`.

Lo que **no** se hace es reintroducir decoders de MP2 o AC-3 en la app. La
salida es arreglar el site, no cargar en ~120 cajas el peso de un headend mal
configurado.

---

## 3. Dos modos de trabajo

Este proyecto tiene dos tipos de trabajo con reglas distintas. Identifica
siempre en cuál estás antes de empezar.

**Edgar** es quien valida en pantalla y declara el cierre de cada fase de
Modo A. Ningún criterio de Modo A se da por cumplido sin su visto bueno.

### Modo A — Motor de reproducción: paso a paso, con validación humana

Aplica a todo lo que afecte **qué se ve y cómo se ve**: decodificación,
selección de backend, buffers, red, recuperación, flags de extractor, render,
aspecto, entrelazado, sincronía, zapping.

Reglas del Modo A:
- **Una fase = una falla = un commit = una APK.**
- Edgar la prueba **en pantalla** y declara si está resuelta.
- **No se avanza** a la siguiente fase sin su visto bueno explícito.
- Prohibido arreglar dos cosas de motor en el mismo commit.
- Cada cambio de comportamiento va detrás de un toggle en el menú de
  desarrollador, con el valor por defecto igual al comportamiento anterior.
- Al cerrar, se escribe la entrada en `LIVETV_LOG.md`.

**Por qué:** los fallos de reproducción se juzgan mirando la pantalla. Ninguna
prueba automática distingue "se ve bien" de "se ve con peine" o "el audio va
medio segundo adelantado".

### Modo B — Todo lo demás: autónomo

Aplica a lista de canales, EPG, navegación, guía, favoritos, overlays,
estética, marca dinámica, cliente del servidor de configuración, telemetría,
build, empaquetado y preparación para Play Store.

Reglas del Modo B:
- Claude Code trabaja de corrido: detecta fallas, las corrige y sigue.
- Puede agrupar varios cambios en un commit si son del mismo tema.
- No hace falta esperar validación por cada arreglo.
- Se reporta al final del bloque lo que se hizo y lo que quedó pendiente.

### La frontera

Si un cambio altera **decodificación, red, buffers, render o recuperación**,
es Modo A aunque parezca de interfaz.

Ejemplo: el botón para cambiar de pista de audio es Modo B; cómo el motor
aplica ese cambio sin cortar el video es Modo A. Ante la duda, trátalo como
Modo A y pregunta.

---

## 4. Aislamiento del módulo

### El invariante

**Películas y series se comportan exactamente como en el upstream.** Ese es el
fin. Todo lo demás de esta sección son medios, y un medio que estorbe se
cambia; el invariante no.

No es "no toques estos archivos". Es "no cambies ese comportamiento". Tocar un
archivo del camino de VOD está permitido si se demuestra que el VOD no cambia;
no tocarlo pero alterar su comportamiento desde fuera está prohibido.

### Las reglas

1. **El motor vive en el módulo Gradle `livetv`.** Cascada, capacidades,
   buffers, resiliencia, diagnóstico y cliente de configuración. El módulo
   **no depende de `app`**. Es la parte difícil y volátil, y la que debe
   sobrevivir intacta a los rebases del upstream.
2. **La interfaz de LiveTV vive en `app/.../ui/livetv/`, reescrita desde
   cero.** Usa `JellyfinTheme` y los componentes de `ui/base/`, porque la
   sección tiene que verse como el resto de la app. El sistema de diseño no se
   extrae a un módulo aparte: moverlo haría chocar cada cambio de upstream al
   tema en cada rebase, que es justo el dolor que esta sección evita.
3. **El camino de VOD no se modifica** — `PlaybackController`, `VideoManager`,
   `CustomPlaybackOverlayFragment`, `PlaybackManager`. No porque el directorio
   sea sagrado, sino porque es el camino de películas y series y el invariante
   manda. Si alguna vez hiciera falta tocarlo, es Modo A con validación en
   pantalla del VOD, no solo del canal.
4. **PROHIBIDO construir sobre `playback/core`** (el playback rewrite del
   upstream): está incompleto y va a cambiar.
5. **La sección LiveTV de Jellyfin se reemplaza, no convive.** La fila del
   inicio apunta a la sección nueva. El código viejo (`ui/livetv/`
   `LiveTvGuideFragment`, `TvManager`, `GuideFilters`) se queda en el árbol
   pero inalcanzable: borrarlo agrandaría el diff contra upstream sin ganar
   nada. Grabación y DVR ya están fuera de alcance (§7).
6. **Selección de pistas propia, por identidad de pista del stream:**
   idioma normalizado como clave primaria, PID como desempate estable dentro
   de una misma sesión. Nunca por índice de Jellyfin. Prohibido reusar
   `offsetStreamIndex` ni `getExoPlayerTrack`/`setExoPlayerTrack`.

   **Y la etiqueta puede mentir.** En algunos satélites una pista marcada `spa`
   trae inglés. Por eso la preferencia por idioma es un **valor por defecto**,
   nunca una imposición: el abonado tiene que poder cambiarla, y su elección
   manda sobre lo que diga el `config.json` para el resto de la sintonía.

   **Por qué no basta el PID** (medido 2026-09-22): Flussonic renumera los
   PIDs al remuxar y entrega los seis canales con video `0xd3` y audio `0xdd`
   (+`0xde` el segundo). El PID es un alias de la posición y no distingue
   nada; en `discoveryhd-70w` y `hbohd-70w` el español y el inglés se separan
   **solo por la etiqueta de idioma**. Esa etiqueta debe normalizarse
   aceptando `spa`, `esp`, `esl` y `es` como español (ver `CHANNELS.md`).
7. **Verificación obligatoria antes de cada commit.** El diff ya no sirve
   como prueba única, porque ahora hay código nuevo legítimo fuera de
   `livetv/`. Son dos comprobaciones:

   ```bash
   # a) nada tocado fuera del territorio permitido
   git diff --stat upstream-base -- \
     ':!livetv/' ':!app/src/main/java/org/jellyfin/androidtv/ui/livetv/' \
     ':!*/flavors/*' ':!*.md'
   git ls-files --others --exclude-standard -- \
     ':!livetv/' ':!app/src/main/java/org/jellyfin/androidtv/ui/livetv/' \
     ':!*/flavors/*' ':!*.md'
   ```

   **Sin `..HEAD`, y es el arreglo del 31-oct.** Las dos órdenes decían
   `upstream-base..HEAD`, que compara contra el **último commit**: leído antes
   de comprometer —que es cuando este apartado manda leerlo— lo que enseñaban
   era el commit anterior, el que ya había pasado la revisión, y lo que estaba
   a punto de entrar era invisible. Medido: con una línea añadida a
   `PlaybackController.java` sin comprometer, la comprobación b) salía en
   verde. Sin `..HEAD` el `diff` compara contra el árbol de trabajo; los
   archivos **nuevos** no los ve ningún `diff`, así que se piden con
   `ls-files`.

   Lo que aparezca aquí son **ocho cosas y ninguna más**, y se justifican una
   a una en el commit:

   - **enganches de navegación** — `Destinations.kt`, `MainToolbar.kt`,
     `HomeRowsFragment.kt` y la **eliminación** de
     `HomeFragmentLiveTVRow.kt` **(borrado el 04-nov)**. Esa fila del inicio
     llevaba cabecera propia y un único botón «Guía de TV en vivo» para ir
     exactamente adonde va el botón de `MainToolbar`, que está en las tres
     pantallas y no depende de permisos ni de la configuración del servidor.
     Un renglón entero del inicio para repetir algo que se ve siempre, y que
     empujaba el catálogo hacia abajo. `HomeRowsFragment` deja de componer
     esa sección (`HomeSectionType.LIVE_TV -> Unit`), así que la clase se
     quedaba sin usar y se borra en vez de pudrirse.

     **Y esa puerta no era la única; la otra era más ancha** (añadidos el
     04-nov `ui/itemhandling/ItemLauncher.java`,
     `constant/HomeSectionType.kt` y `preference/UserSettingPreferences.kt`).
     La biblioteca de TV en vivo del Jellyfin del ISP aparece en el inicio
     como una más —`UserViewsRepository` no filtra `LIVETV`— y abría
     `BrowseViewFragment`, que para ese tipo monta una fila «Vistas» con
     cuatro botones: **Guía de TV en vivo**, que navegaba a
     `LiveTvGuideFragment` —la guía vieja que la regla 5 declara
     inalcanzable—, y Grabaciones, Programación y Series, que son DVR y están
     fuera de alcance (§7). Medido el 04-nov contra el Jellyfin de la oficina
     (§9): devuelve una vista `livetv` llamada «TV en vivo» con
     `LiveTv.IsEnabled: true`, o sea que el tile existe hoy y con el **mismo
     nombre** que el botón de `MainToolbar`. `ItemLauncher` manda ahora ese
     caso a `Destinations.liveTv`, que es lo que la regla 5 pide —«la fila del
     inicio apunta a la sección nueva»— y deja los cuatro botones sin camino
     que los alcance. **Se redirige en vez de esconder la biblioteca**:
     quitarla de `UserViewsRepository` también cerraba la puerta, pero borra
     del inicio algo que el proveedor configuró. Y como la sección del inicio
     ya no dibuja nada, `HomeSectionType.LIVE_TV` pasa a `hidden` —dejaba
     elegir en Preferencias una fila vacía— y `homesection4` deja de traerla
     de fábrica. **`ItemLauncher` es lógica en un camino compartido con el
     VOD**, así que vale lo mismo que para la puerta de la sesión: el
     invariante se mantiene —los casos `MOVIES`, `TVSHOWS` y `MUSIC` no se
     tocan— y **exige que Edgar compruebe en pantalla que sus bibliotecas
     siguen abriéndose igual**.

     **Y desde el 29-dic ese botón decide con lógica, no con una marca**
     (`MainToolbar.kt`, más `livetv/perfiles/BotonDePerfil.kt` con pruebas).
     Dentro de un perfil, el botón de usuario **cerraba la sesión** y mandaba
     al abonado a pedir un código de activación a su proveedor.

     **Medido ese día en la Skyworth**, con Edgar delante y el contrato 2:
     entró a Peques, pulsó el botón para volver a Oficina y acabó en la
     pantalla del código. **No hubo ningún 401 ni 403** en todo el episodio
     —revisado el búfer entero—: la app se desconectó a sí misma, a propósito,
     en `destroyCurrentSession()`.

     La causa es que `SitiosConPerfiles` se apunta **por servidor y cuenta**, y
     sólo se escribe cuando alguien pide la lista, cosa que hace la cuenta del
     titular. Dentro de un perfil la cuenta activa es otra y no tiene nada
     apuntado, así que la única rama que quedaba era cerrar sesión. Leído en
     los archivos de la propia caja: su `livetv.perfiles.sitios.xml` tenía
     **una** entrada, la del titular.

     **Y es un callejón sin salida**: la marca de la cuenta nueva sólo se
     escribiría volviendo a la pantalla de perfiles, que es justo adonde el
     botón ya no deja ir. Ahora manda también `PerfilDeLaCaja`: si la caja está
     dentro de un perfil, este botón es para cambiarlo.

     **La decisión vive en una función pura con pruebas**, por lo mismo que
     `LiberarTele`: equivocarse cuesta en los dos sentidos, y no igual.
     Ofrecer perfiles donde no los hay enseña una pantalla que se reemplaza
     sola por el inicio; cerrar la sesión de quien sí los tiene saca al abonado
     a pedir un código. Hay una prueba que fija que un site **sin** perfiles
     siga cerrando sesión, que es lo único que ese botón tiene para cambiar de
     usuario.

     **Es lógica en la barra que está en todas las pantallas**, VOD incluido,
     así que **exige que Edgar compruebe en pantalla** que en un site sin
     perfiles el botón sigue cerrando sesión como siempre, y que ver una
     película sigue igual;
   - **el foco del inicio** — `ui/home/HomeFragment.kt`, más
     `ui/home/FocoDelInicio.kt` y su prueba en `app/src/test/kotlin/home/`
     **(añadidos el 29-dic)**. El mando dejaba de responder al llegar al
     inicio: las flechas no hacían nada hasta que una flecha arriba alcanzaba
     la barra.

     **Medido ese día en la Skyworth**, con Edgar delante: `WindowManager`
     registró **30 teclas seguidas** como «Unhandled key» durante 9 s, y en
     otra entrada durante 19,5 s. Las teclas llegaban a la ventana de la app y
     nadie las atendía, porque no había nada con el foco.

     **Parecía el PIN y no lo era, y tampoco era lo segundo que pareció.**
     El 29-dic la ventana muerta correlacionaba con lo que tardaba el inicio en
     cargar sus filas —53 filas y 19,8 s en el perfil del titular contra 6 y
     1,6 s en el infantil, cuatro entradas y las cuatro correlacionadas—, y
     este apartado llegó a decir que la causa era ésa. **Era falso**, y lo
     tumbó la medida del 30-dic en la misma caja: las 27 filas de Oficina
     terminaron de cargar a los **+2,2 s**, la app se quedó muda a los +2,25 s
     y las teclas siguieron muertas hasta **+11,2 s**.

     **La causa, medida el 30-dic en la tele virtual** retrasando las filas
     15 s y registrando dentro del propio bucle: la petición de foco
     **funciona a la primera** y se la queda el contenedor de filas de Leanback
     **todavía vacío** —`findFocus=VerticalGridView`, cero hijos—. Un
     contenedor sin hijos tiene el foco y no tiene a dónde mover la selección,
     así que toda flecha cae al vacío; y el `onExit` que el upstream pone ahí
     **cancela** el cambio de foco en toda dirección que no sea arriba, que es
     por lo que arriba lo recupera y las demás no. `HomeFragment` lo pide una
     sola vez, al componerse, y nadie lo repite; el propio upstream deja
     escrito ahí que ese foco «doesn't work properly with Compose view
     interop».

     **El primer arreglo no sirvió, y por eso esto se cuenta entero.** Paraba
     en cuanto algo tenía el foco, y lo tenía el contenedor vacío: medido,
     **una sola vuelta del bucle**. Se probó en la Skyworth el 30-dic y el
     mando seguía muerto. Ahora se insiste cada 150 ms **hasta que haya una
     fila pintada que pueda recibir una flecha**, con un tope de 25 s para no
     pedirlo eternamente en un inicio sin ninguna fila, y queda una línea
     `foco.inicio` en el registro con lo que costó, para que la próxima vez no
     haga falta compilar nada especial para saberlo.

     **Y hubo un segundo intento fallido, por preguntarle a quien no era.**
     La regla de «no le quites el foco a nadie» miraba el `findFocus()` de
     Android, y medido el 30-dic en la Skyworth al entrar a un perfil eso
     devuelve **`AndroidComposeView`**: el contenedor de toda la pantalla,
     mientras dentro de Compose no lo tenía nadie y las teclas caían al vacío
     —16 pulsaciones perdidas en 4,8 s—. Ese mismo contenedor es lo que
     devuelve **también** cuando el foco lo tiene un botón de la barra, porque
     los botones de Compose no son vistas de Android. Indistinguibles desde
     fuera, así que la regla apagaba el bucle entero: `vueltas=0`.

     Ahora **la barra avisa ella misma** con `onFocusChanged`, que es el único
     sitio que lo sabe. Medido en la tele virtual retrasando las filas 15 s:
     con el inicio vacío insiste **100 vueltas** hasta que llegan, y si el
     abonado se mueve a la barra se para en seco —`vueltas=46 barra=true`— y
     el foco se queda arriba.

     **Lo que no está probado, y se dice:** la tele virtual **no reproduce el
     síntoma**. No escribe «Unhandled key» —es un registro del fabricante de la
     Skyworth— y con las filas retrasadas la flecha abajo funciona con arreglo
     y sin él. Lo que allí se reprodujo es el estado interno, no el fallo. El
     único instrumento que puede confirmarlo es la caja.

     **No le quita el foco a nadie**: se mira la pantalla entera, no sólo las
     filas, así que si el abonado se movió a la barra a propósito se para.
     Comprobado en la tele virtual.

     **Es el inicio, que es la pantalla del VOD**, así que vale el invariante
     entero: **exige que Edgar compruebe en pantalla** que entrar al inicio,
     moverse por las filas y abrir una película siguen igual. Y es código del
     upstream que este fork parchea, así que agranda el diff del rebase: si
     algún día lo arreglan arriba, esto se quita;
   - **la puerta de la interfaz táctil** — `ui/tactil/PalomeraTactilActivity.kt`
     y la pérdida de `LAUNCHER` en `StartupActivity` **(añadidos el 10-nov)**.
     Es la APK única: hasta ese día la app de teléfono era un
     `applicationId` aparte, o sea **una segunda ficha en Play**, y se unificó
     antes del primer envío porque Play fija el nombre de paquete en esa
     subida — publicar `…​.movil` una vez habría cerrado la puerta para
     siempre, y volver atrás exigiría una app nueva y migrar a todos los
     abonados. El coste de dos fichas es el que §8 ya rechazó para los
     flavors —«nunca fue programarlos, era publicar»— y el del tamaño no
     existía: **medido el 10-nov, las dos APKs llevaban los mismos 16
     archivos nativos**, 189 MB de libVLC y Media3.

     **Quién abre qué lo decide el lanzador, no el código**: esta actividad
     lleva `LAUNCHER` y `StartupActivity` se queda con `LEANBACK_LAUNCHER`, así
     que una caja abre la de siempre y un teléfono la táctil, sin una rama que
     pueda equivocarse. Y **aun así verifica**: hay cajas que ignoran la
     categoría de Leanback, y si la táctil se abre en una, cede a
     `StartupActivity` en vez de enseñar una interfaz de dedo a quien tiene un
     mando. Comprobado en la Skyworth: acaba en la interfaz de TV.

     **`StartupActivity` no cambia una línea de código**, sólo pierde una
     categoría del manifiesto, así que el invariante del VOD no se toca. Lo
     que sí **exige que Edgar compruebe en pantalla** es que la caja sigue
     abriéndose desde su lanzador como siempre. Medido el arranque en frío en
     la Skyworth, cinco muestras por condición y una sola caja (§9): mediana
     **5353 ms antes y 5376 después**, o sea ruido; el dex crece 0,6 MB;

   - **archivos de compilación** — `app/build.gradle.kts`,
     `settings.gradle.kts`, `.gitignore` y `gradle/libs.versions.toml`. El
     primero lleva además el `applicationId`, que es identidad publicada y no
     configuración (§8); el último es donde §5.11 obliga a fijar las versiones,
     así que añadir libVLC o Media3 pasa por ahí **(añadido a esta lista el
     10-oct: llevaba en el diff desde el principio y la lista no lo nombraba)**.
     Y `app/proguard-rules.pro` **(añadido el 04-dic)**: las reglas de R8, que
     se encendió en la compilación de producción porque Play avisó de que el
     DEX del `rc.6` iba sin ofuscar. Cada regla lleva escrito qué código la
     pide; el AAB se comprueba con `herramientas/comprobar-aab.py`;
   - **la excepción registrada de `deviceProfile.kt`** (§6, retirada de
     nextlib);
   - **marca y avisos legales** — `ui/preference/category/about.kt`,
     `ui/startup/fragment/ConnectHelpAlertFragment.kt`,
     `ui/startup/fragment/SelectServerFragment.kt` **(añadido el 14-oct: su
     pie de versión llamaba «jellyfin-androidtv» a la app en la primera
     pantalla de toda instalación, que es justo donde §8 no lo permite)**,
     los `res/values*/strings.xml`, **los dos layouts de la pantalla de acceso
     —`layout/fragment_user_login.xml` y
     `layout/fragment_user_login_quick_connect.xml`— (añadidos el 27-oct)**,
     más `drawable/velo_acceso.xml` y
     `ui/startup/fragment/UserLoginFragment.kt` **(añadidos el 30-oct: el
     subtítulo de esa pantalla caía a la cadena literal «Jellyfin» cuando el
     servidor no traía nombre o todavía no se había resuelto —la app
     llamándose Jellyfin donde §8 menos lo permite—, y el velo de su columna
     de texto dejaba un borde duro a la mitad exacta de la pantalla)**,
     y `layout/fragment_server_add.xml` **(añadido el 30-oct: su título
     decía «Introduzca la dirección del servidor» y su ayuda, dos líneas más
     abajo en la misma pantalla, «Por favor, introduce…». Usted y tú a la
     vez, en la primera pantalla de toda instalación y en el único mercado
     donde se publica. Van a cadenas `livetv_` por lo mismo que los layouts
     de acceso: corregirlas en `values-es-rMX` las perdería en el próximo
     rebase y nada avisaría)**,
     y `auth/repository/ServerRepository.kt` **(añadido el 30-oct: el
     nombre con el que se guarda un site cuyo Jellyfin no declara
     `ServerName` era la cadena literal «Jellyfin Server», y ese nombre es el
     que se pinta en la lista de servidores y en el «Conectar a …» de la
     pantalla de acceso. Es el defecto del subtítulo entrando por otra
     puerta: el arreglo de `UserLoginFragment` no lo tapaba, porque con ese
     respaldo el nombre no llega vacío sino relleno con la marca equivocada.
     Cae a la dirección. Es texto, no lógica, y **no se ha visto ocurrir**:
     Jellyfin rellena ese campo con el nombre de la máquina, así que es una
     defensa sin medida detrás)**,
     y `ui/startup/fragment/ServerAddFragment.kt` **(añadido el 30-oct: el
     selector de proveedor. Esa pantalla pedía «escribe la dirección del
     servidor» y lo que hay que escribir es `http://192.168.1.10:8096`, que
     ningún abonado sabe. Ahora pregunta al registro por la red desde la que
     se llama y, si no la reconoce, pide el código que el ISP le dio al
     abonado; **la dirección a mano no se esconde**, porque es la única que
     funciona sin internet y es por donde entra el revisor de Google. El
     diseño está en `docs/selector-de-proveedor.md`. **Esto es lógica en una
     pantalla compartida con el VOD**, como la puerta de la sesión: añade
     caminos y no quita ninguno, pero exige que Edgar valide la entrada en
     pantalla)**,
     y `layout/fragment_select_server.xml` **(añadido el 30-oct: el botón que
     lleva a esa pantalla decía «Introducir dirección del servidor» —de
     upstream, en usted mientras el resto tutea— y desde que detrás hay un
     selector ya ni describe lo que pasa: el abonado que no sabe ninguna
     dirección no pulsa un botón que le pide una)**,
     y `layout/fragment_server.xml` **(añadido el 31-oct: su aviso de «no se
     han encontrado cuentas» usaba la cadena de upstream, cuya traducción
     mexicana se queda en la exclamación y **pierde la segunda frase, la que
     dice qué pulsar** —el inglés sí la trae—. El abonado lee un error donde
     el original le daba una instrucción, y eso ocurre en la pantalla de la
     que no se puede salir sin entender. Medido el 31-oct: `/Users/Public`
     devuelve `[]` **tanto en el site de demostración como en el Jellyfin de
     la oficina**, el que se usa a diario y donde `test` entra sin problema,
     así que es el valor por defecto y no el descuido de un servidor. Esa
     pantalla no es un caso raro: es la que vemos cada vez. Va a una cadena `livetv_` por lo mismo
     que los otros layouts, y deliberadamente **no nombra el botón**: su
     texto es «Agregar cuenta» en es-MX y «Agregar usuario» en es-ES, así que
     citarlo habría creado una instrucción falsa en uno de los dos)**,
     **los tres sitios donde la app dice su propio nombre al servidor del ISP
     —`di/AppModule.kt`, `telemetry/TelemetryService.kt` y
     `util/profile/deviceProfileReport.kt`— (añadidos el 27-oct)**,
     los recursos de marca (`app_logo` y sus dos piezas
     `app_logo_simbolo` y `app_logo_nombre` —**añadidas el 29-dic**, porque
     `destello` gira el símbolo y deja entrar el nombre después, y con el logo
     de una pieza giraba la palabra entera—, `app_icon*`,
     `app_banner*`, `mipmap/`) y los atributos `icon`, `banner` y `label` del
     `AndroidManifest.xml`.

     **Y desde el 30-dic `di/AppModule.kt` lleva una segunda cosa, que no es
     texto:** la confianza ampliada de `RegistryTrust` llega al cliente HTTP
     con el que se habla con el Jellyfin del ISP. Desde que se entra desde
     fuera por `https://<nombre>/`, su certificado lo emite Let's Encrypt, y
     **Android no trae ninguna raíz de ISRG hasta la 7.1.1** —comprobado el
     05-oct en un emulador de API 22: 162 certificados y ninguno—. Con
     `minSdk` 21 eso deja a una caja de Android 5.0 a 7.1.0 sin poder **ni
     iniciar sesión**, mientras las demás del mismo ISP entran.

     **Sólo añade**: `RegistryTrust` ya era «la del sistema **o** las
     incluidas» y prueba la del sistema primero, así que lo que una caja
     aceptaba antes lo sigue aceptando, incluidas las autoridades que el
     abonado tenga instaladas. Pero es el cliente que usa **todo** lo que
     habla con ese servidor, películas y series incluidas, así que **exige que
     Edgar compruebe en pantalla** que entrar y reproducir siguen igual. **El
     caso que arregla no está probado**: hace falta un Jellyfin con nombre de
     dominio y certificado de Let's Encrypt, y una caja vieja.

     **Por qué tres archivos para un nombre:** la app se presentaba al Jellyfin
     del ISP como «Jellyfin Android TV», y eso sale en su lista de sesiones y de
     dispositivos — justo lo que el panel de abonados enseña al operador al
     confirmar un alta. El valor estaba escrito a mano en tres sitios que mandan
     al **mismo** servidor: el `ClientInfo` del SDK, la cabecera de autorización
     con la que se sube un informe de fallo y el encabezado `client:` de los dos
     informes que se suben (`clientLogApi.logFile`). Arreglar uno y dejar los
     otros deja el nombre viejo en los registros del site, que es donde alguien
     lo encontraría dentro de un mes. El nombre vive ahora en
     `BuildConfig.CLIENT_NAME`, declarado en `app/build.gradle.kts`, que ya es
     territorio permitido. Son cambios de texto; ninguno de lógica.

     **Por qué los layouts y no solo las cadenas:** las de upstream vienen
     traducidas a cuarenta idiomas, así que sobrescribir
     `login_quickconnect_step_*` en `values/` habría dejado el texto viejo en
     los otros treinta y nueve. Con cadenas de nombre propio —el prefijo
     `livetv_` que ya usan los avisos legales— cualquier idioma cae en la
     nuestra, y el precio es cambiar cuatro atributos `android:text`. Son
     cambios de texto y de color, ninguno de lógica. Es §8 hecho código: la app no usa el nombre ni el
     logo de Jellyfin, y la pantalla de información lleva el «no afiliado» y
     la licencia GPL-2.0. **No es opcional ni es estética**: es lo que hace
     legal el envío a Play, y vive por fuerza en las pantallas del upstream
     —no existe una sección de información propia y hacerla costaría más
     diff que reusar la suya—;
   - **la puerta de la sesión del abonado** — `auth/model/LoginState.kt`,
     `auth/model/SessionFailure.kt`, `auth/repository/SessionRepository.kt`,
     `auth/repository/AuthenticationRepository.kt`,
     `ui/startup/fragment/ServerFragment.kt` y los dos
     `ui/startup/fragment/UserLogin{Credentials,QuickConnect}Fragment.kt`, más
     su prueba en `app/src/test/kotlin/auth/` **(añadidos el 28-oct)**.

     **Y `app/src/test/kotlin/livetv/`, añadido el 04-nov** con la vigilancia
     de la suspensión (pendiente 84). Son pruebas de la sección, no de la
     puerta de la sesión; están aquí y no en el módulo porque la regla que
     protegen usa `SessionFailure`, que es de `app`. Lo que prueban es la
     **tabla de decisiones** —qué respuesta del Jellyfin del ISP cierra la
     televisión y cuál no—, que es lo único de todo esto que no puede cambiar
     por descuido: la petición es trivial, y un servidor que tarda en
     responder no puede apagarle la televisión a un abonado que está al día.

     **Qué arregla:** el servidor del ISP distingue tres cosas y la app las
     trataba como una. `SessionRepository` atrapaba `ApiClientException` a
     secas, así que un **403** —contrato suspendido, el token sigue vivo— y un
     **«no contesta»** acababan los dos donde acaba un 401: en la pantalla del
     código. Medido el 28-oct contra Jellyfin 10.11.11 **y** 12.0.0, tres
     llamadas por estado y cuatro rutas. El daño del primero lo vio el panel de
     abonados en la caja: un abonado suspendido llama a pedir un código en vez
     de a pagar, y con uno nuevo entra con otra sesión. El del segundo no lo
     había pedido nadie: una caja encendida antes que su router perdía la
     cuenta igual que una dada de baja, porque el SDK convierte
     `ConnectException`, `InterruptedIOException` y `UnknownHostException` en
     `TimeoutException`, que hereda de `ApiClientException`.

     **Esto no es Modo B, y es la primera vez que esta lista admite lógica.**
     Las seis categorías de arriba son texto, recursos o enganches; ésta cambia
     el comportamiento de una pantalla **compartida con el VOD**, que es lo que
     el párrafo del final de esta sección manda tratar aparte. El invariante no
     se rompe —películas y series se siguen reproduciendo igual—, pero el
     camino de entrada cambia en dos casos para **todos** los usuarios, VOD
     incluido: con un 403 se ve «Servicio suspendido» en vez de la pantalla del
     código, y con el servidor mudo se ve el aviso de siempre sin salir de la
     lista de usuarios. Los dos son mejores que lo anterior y los dos **exigen
     que Edgar valide la entrada al VOD en pantalla**, no sólo la del canal;

     **Y la misma puerta tiene una salida, que hasta el 09-nov no avisaba a
     nadie** (añadidos ese día `auth/model/LiberarTele.kt`,
     `auth/repository/LiberadorDeTele.kt`, `di/AuthModule.kt` y
     `ui/startup/preference/EditUserScreen.kt`). Al cerrar sesión o borrar un
     servidor, la app olvidaba el token **sólo en la caja**: la sesión seguía
     viva en Jellyfin ocupando una de las teles que permite
     `MaxActiveSessions` —la política que escribe el panel de abonados desde
     el plan—, y al reactivar **esa misma caja** Jellyfin contestaba 403,
     porque `AuthenticateNewSessionInternal` cuenta las sesiones **antes** de
     llamar a `GetAuthorizationToken`, que es lo que cerraría la vieja del
     mismo aparato. La caja chocaba contra su propio fantasma.

     **Medido en producción**, no deducido: ocurrió el 09-nov en el site de
     Palomera Probadores con una caja Roku, y borrar el dispositivo a mano en
     Jellyfin la dejó entrar a la primera. En Roku ya estaba arreglado, y
     `docs/peticion-liberar-tele.md` es la petición de hacerlo igual aquí.

     Ahora las dos salidas llaman a `POST /Sessions/Logout` **antes** de
     olvidar el token —después ya no habría con qué autenticar la llamada—,
     con un plazo de 5 s y **sin retener nunca al abonado**: si el servidor no
     contesta, se registra con su código y se sale igual. Una caja que no deja
     cerrar sesión no la desbloquea nadie; un cupo atascado sí lo desbloquea el
     proveedor desde el panel.

     **`logout` pasa a suspender**, y de ahí salen los dos archivos de interfaz
     de la lista: `EditUserScreen` y el adaptador de `ServerFragment` tienen
     que esperar esa llamada. `LiberarTele.kt` es la decisión —qué salidas
     liberan y cuáles no— en una función pura con pruebas, porque equivocarse
     cuesta caro en los dos sentidos: **liberar de menos** deja al abonado sin
     poder reactivar su caja, y **liberar de más** echa de Jellyfin a una que
     seguía en uso. Cambiar de usuario conservando el perfil **no** libera, y
     hay una prueba que lo fija.

     Vale lo mismo que el párrafo de arriba: es lógica en el camino de entrada
     compartido con el VOD, así que **exige que Edgar compruebe en pantalla**
     que cerrar sesión y borrar un servidor siguen comportándose bien, y que el
     dispositivo desaparece solo de Jellyfin;

     **Y entrar a un perfil guardaba una cuenta de más, visible** (añadidos el
     22-dic `auth/repository/ServerUserRepository.kt` y
     `ui/perfiles/EntradaAPerfil.kt`). Desde que elegir perfil cambia la sesión
     de verdad, cada perfil al que se entra deja un token guardado — hace falta,
     porque si no la caja pediría PIN en cada arranque—, y **ese token salía en
     la lista de cuentas** con el nombre interno que el panel le dio en Jellyfin,
     `prueba.api.oficina.perfil.2`. Medido ese día en el Android TV virtual: la
     pantalla pasó de dos entradas a tres y la nueva era el perfil infantil.

     **Lo grave no es el nombre feo: es que desde ahí se entra sin PIN.** La
     lista de cuentas no pregunta nada, así que un peque que vuelva a esa
     pantalla elige el perfil del titular y entra. `AuthenticationStoreUser`
     gana un `esPerfil` opcional —lo guardado antes se sigue leyendo— y
     `ServerUserRepository` no lo enseña. Es texto y un filtro, ninguna lógica de
     VOD, pero vive en la puerta compartida y **exige que Edgar compruebe en
     pantalla** que su lista de cuentas sigue teniendo las de siempre;

     **Y la misma puerta abría dos sesiones por caja** (añadidos el 05-dic
     `auth/model/DispositivoDeSesion.kt`, `auth/model/AuthenticationStoreUser.kt`,
     `auth/model/AuthenticateMethod.kt` y `ui/startup/UserLoginViewModel.kt`).
     Jellyfin abre una sesión por `DeviceId`, y la app sacaba el token con un
     id —con Quick Connect, el de la petición `Initiate`— y hablaba después con
     otro, `forUser(userId)`. **Medido** en la oficina con la Skyworth y el
     rc.7: tres sesiones para dos teles, y `POST /QuickConnect/Authorize` → 403
     a la siguiente. Ahora el id del token se guarda con la cuenta
     (`AuthenticationStoreUser.deviceId`, opcional, así que lo guardado antes
     se sigue leyendo), `UserLoginViewModel` pasa el id con el que pidió el
     código, y la sesión y el liberador usan ese (`DispositivoDeSesion.kt`,
     función pura con pruebas). Es lógica en la entrada compartida con el VOD:
     **medido con el rc.8** que la caja queda en una sola sesión y que TV en
     vivo y una película se reproducen en ella (`LIVETV_LOG.md`, 05-dic);

     **Y un solo bache de red mataba la pantalla del código** (añadido el
     19-dic `auth/model/SondeoDelCodigo.kt`). El bucle que sondea si el
     proveedor ya autorizó el código hacía `break` ante **cualquier**
     `ApiClientException`, así que una petición que no llegaba borraba el
     código y dejaba a la caja en el formulario de contraseña. Medido ese día
     en la Skyworth contra el site de la oficina, tres arranques seguidos y
     siempre el tercer sondeo: falla a los 46 ms —que no es un plazo vencido—
     con la red sana (60 pings, 0 % de pérdida, 0,68 ms de media) y el mismo
     sondeo desde el servidor en 6 de 6.

     **Es el mismo defecto que el del 28-oct, por la misma puerta y con el
     mismo arreglo:** el SDK convierte `ConnectException`,
     `InterruptedIOException` y `UnknownHostException` las tres en
     `TimeoutException` —leído del bytecode de `jellyfin-api-okhttp-jvm`
     1.7.1—, así que «no llegó una petición» era indistinguible de «este
     servidor no hace Quick Connect». Ahora se distinguen: un fallo de
     conexión se reintenta hasta **tres seguidos** y una respuesta **con**
     código HTTP se rinde a la primera, porque un 404 dice que el secreto se
     consumió y sondearlo sería enseñar dígitos muertos. Un sondeo bueno pone
     la cuenta a cero.

     `updateQuickConnectState` devuelve ahora el porqué y no un `Boolean`, que
     es lo que permitía confundirlos. La regla del bucle vive en una función
     pura con doce pruebas, porque dentro del `while` no había forma de
     ejercitarla sin levantar Koin y un servidor — que es por lo que el defecto
     duró hasta el 19-dic. **No cambia el acceso al VOD**: el camino de la
     contraseña, el token y el `DeviceId` no se tocan, y lo único que cambia es
     cuánto aguanta la pantalla del código. Aun así es la entrada compartida,
     así que **exige que Edgar compruebe en pantalla** que entrar con
     contraseña y ver una película siguen igual;
     **Y un bache de red se hacía pasar por un PIN equivocado** (añadido el
     26-dic `auth/model/InicioDeQuickConnect.kt`). Entrar a un perfil pide
     primero un código de Quick Connect a Jellyfin —paso 1, **antes** de que
     el panel vea el PIN—, y ese `runCatching` se rendía al primer fallo. El
     abonado leía «No se pudo entrar al perfil», que es el aviso de un fallo
     de verdad, mientras su PIN, que estaba bien, no había salido de la caja.

     **Medido el 26-dic en la Skyworth**, con Edgar tecleando y el contrato 2:
     entre dos intentos que el panel sí contestó —«te quedan 4» y «te quedan
     3»— hubo dos `perfiles.cambioNoInicio` seguidos. Los intentos del panel
     fueron de 4 a 3 sin pasar por ningún valor intermedio, que es la prueba
     de que esos dos nunca llegaron a comprobarse. La caja estaba fuera de la
     oficina, por wifi.

     **Es el defecto del 19-dic por otra puerta**, así que la regla es la
     misma y vive al lado: un fallo de conexión se reintenta hasta tres
     seguidos y una respuesta **con** código HTTP se rinde a la primera.
     Además el fallo tiene ahora aviso propio —«No se pudo conectar con el
     servidor»— y el registro guarda la **clase** de la excepción, porque
     «sin mensaje» no permitía saber si había sido la red. No cambia el acceso
     al VOD: el camino de la contraseña y el token no se tocan. Aun así es la
     entrada compartida, así que **exige que Edgar compruebe en pantalla** que
     entrar con contraseña y ver una película siguen igual;

          **Y un código vencido apagaba el botón que pedía otro** (añadido el
     23-dic `auth/model/QuickConnectState.kt`). Cuando el secreto de Quick
     Connect vencía, la app emitía «este servidor no hace Quick Connect», que
     **apaga «Activar con código» y manda al formulario de contraseña**: la
     pantalla de activación sólo se destrababa reiniciando la app.

     **El caso realista es el peor:** el abonado llama a su proveedor, espera
     diez minutos al teléfono, el secreto vence, y para cuando lo atienden la
     pantalla está muerta. Lo reportó Panel-Abonados y se reprodujo en el
     Android TV virtual. Ahora hay un estado aparte —si la app llegó a enseñar
     un código, ese servidor **sí** da códigos— y la pantalla ofrece pedir otro
     con una pulsación. Es la pantalla de toda instalación nueva, así que
     **exige que Edgar la compruebe en pantalla**;

     **Y entrar al perfil en el que ya estabas se contaba como un fallo**
     (añadido el 26-dic `auth/model/SesionPuesta.kt`). `switchCurrentSession`
     devolvía `NotAttempted` por **tres** motivos —el usuario pedido ya era el
     de la sesión, el usuario no existe, y el servidor falta o su versión no
     vale—, y sólo los dos últimos son fallos. El primero es lo contrario: la
     sesión ya está como se pide.

     **Medido el 26-dic en la Skyworth**, con Edgar delante y el contrato 2:
     elegir Oficina —el perfil cuya sesión ya estaba abierta— enseñaba «No se
     pudo entrar al perfil. Intenta de nuevo» **con el PIN correcto**, con el
     panel contestando `200 OK` y con Jellyfin entregando el token. El registro
     lo deja a la vista: `Current session user is the same as the requested
     user` → `Failed to set active session after authenticating` →
     `perfiles.cambioNoRecogio`. No es un caso raro: es la ruta de después de
     **cada** arranque en frío, y dejaba las pruebas de perfiles paradas.

     **Y el mismo atajo estaba dos veces, una capa más abajo.**
     `setCurrentSession` devolvía `Ok` **sin aplicar la sesión** cuando el
     usuario coincidía, así que arreglar sólo el de arriba dejaba a la caja con
     el **token viejo**: el paso que cierra la sesión anterior lo revocaba, y
     a los 700 ms el inicio pedía `/UserItems/Resume` con un token muerto.
     Medido en el Android TV virtual: 401 sin atrapar en un
     `StandaloneCoroutine` y la app al lanzador. Los dos atajos comparan ahora
     usuario **y token** (`laSesionYaEsEsa`), que es lo único que distingue
     «no hay nada que cambiar» de «hay un token nuevo que adoptar».

     Las dos son funciones puras con pruebas, por lo mismo que `LiberarTele`:
     equivocarse cuesta en los dos sentidos —dar por buena una sesión que no
     quedó puesta deja a la caja hablando como quien no es, y darla por fallida
     deja al abonado fuera de su propio perfil—. El valor nuevo es aditivo y
     **el PIN equivocado no pasa por aquí**: lo rechaza el panel un paso antes,
     comprobado en pantalla. Es la puerta compartida con el VOD, así
     que **exige que Edgar compruebe en pantalla** que entrar con contraseña y
     ver una película siguen igual;

   - **la vigilancia del contrato, que cubría media app** —
     `ui/browsing/MainActivity.kt` y `res/layout/activity_main.xml`
     **(añadidos el 25-dic)**. Suspender a un abonado tiene que cerrarle la
     app y decirle por qué (decisión de Edgar del 19-dic), y no lo hacía.

     **Medido ese día por Panel-Abonados** en el Android TV virtual: con una
     película puesta, un abonado suspendido **la terminaba**; con un canal en
     vivo seguía viéndose a los cinco minutos; y la app sólo se enteraba al
     volver a abrirse, dejando al abonado en la lista de cuentas sin ningún
     mensaje.

     **La causa estaba en el código, leída y no deducida:** `restoreSession`
     se llama en exactamente dos sitios —`SessionInitializer` al arrancar y
     esta actividad con `destroyOnly = true`—, y la única comprobación
     periódica que existe, `LiveTvSuspension`, la llamaban sólo
     `LiveTvFragment` y `LiveTvPlayerFragment`. Fuera de la sección de canales
     no preguntaba nadie. **Lo que faltaba no era una comprobación nueva: era
     sacarla de `ui/livetv/`.**

     **Por qué aquí y no en otro sitio:** no hay actividad aparte para el
     reproductor —el VOD es un fragmento de ésta—, así que es el único punto
     desde el que una comprobación alcanza lo que el abonado está viendo, sea
     un canal o una película. El aviso va como **última capa del layout**, que
     en un `RelativeLayout` es la que se dibuja encima, porque navegar dejaría
     el reproductor vivo por debajo con su audio.

     **Tres cadencias, y cada una responde a quién está esperando** (decisión
     de Edgar del 25-dic; antes era una sola de quince minutos): contrato vivo
     **cinco minutos**, servidor que no contesta **un minuto**, y aviso de
     suspensión puesto **un minuto** también — por la razón contraria, que ahí
     el abonado sí está mirando. Los quince minutos valían mientras esto
     cerraba sólo la sección de canales; desde que cierra la app entera, un
     cuarto de hora de margen es una película casi completa.

     El bucle **despierta cada quince segundos y no pregunta cada quince
     segundos**: eso es la resolución, y tiene que ser más fina que el plazo
     más corto o un plazo de un minuto tardaría dos. Hay una prueba que lo
     fija, porque los dos números viven en archivos distintos y el error no se
     ve leyendo el código.

     **Lo que no cambia:** la tabla de decisiones, que ya estaba y ya tenía
     pruebas — **sólo un 403 cierra**; un servidor mudo o una credencial
     inválida nunca, por muchas veces seguidas que fallen. Bajar la cadencia
     hace que se note antes, no que se cierre más fácil. Tampoco se
     inventa ninguna pantalla: se reusa `PantallaSuspendido`, cuyo pie pasa a
     ser opcional porque decía «tus películas y series siguen disponibles en
     Inicio» y con la app entera cerrada eso sería mentira.

     **Y revierte una decisión de Modo A que estaba escrita:**
     `LiveTvSuspendido` dice que «con un 403 a media película no se corta
     nada», y la de Edgar del 19-dic —reafirmada el 25— manda cerrar también
     durante la reproducción. Gana la segunda, y queda escrito que fue a
     sabiendas.

     **Es lógica en el camino compartido con el VOD**, y de las que más: puede
     tapar una película. **Exige que Edgar valide en pantalla** que con el
     contrato vivo no aparece nada, que una caída de red no la cierra, y que
     al reactivar vuelve sola;

     **Y tapar no es parar: hay que soltar el reproductor, pero no en el
     inicio** (añadidos el 26-dic `ui/livetv/PantallaEnBlancoFragment.kt`,
     `ui/livetv/MovimientoPorSuspension.kt` y su prueba, más una línea en
     `ui/navigation/Destinations.kt`). Con el aviso puesto el `AudioTrack`
     de la app seguía en `state:started`: el abonado suspendido **oía** la
     película. Se suelta navegando, que destruye el fragmento del reproductor
     sin tocar el camino del VOD.

     **A dónde se navega no es un detalle, y costó un fallo.** Al inicio
     **tumbaba la app**: medido el 26-dic contra un sitio de prueba con una
     suspensión de verdad, el inicio pide sus filas desde un
     `launch(Dispatchers.IO)` que no captura nada, el Jellyfin del ISP
     contesta 403 a un abonado suspendido y ACRA cerraba el proceso. El
     abonado acababa en la lista de cuentas **sin leer el aviso** — el mismo
     defecto que esto venía a arreglar, por otra puerta. Ese 403 sin capturar
     es del upstream y **no se arregla aquí**: está en el camino compartido
     con el VOD y pide su propia validación en pantalla. Queda anotado.

     Así que se navega a una pantalla que **no habla con Jellyfin**, nunca
     visible porque el aviso la tapa. Y al reactivarse se vuelve al inicio:
     sin eso, quitar el aviso dejaba al abonado mirando esa pantalla vacía.
     La decisión —ir, volver o quedarse— vive en una función pura con pruebas,
     porque el primer valor del flujo es `false` y tratarlo como una
     reactivación mandaría al inicio a cualquiera que abra la app;
     **Y una sesión que el servidor tumbó no volvía nunca** (añadidos el
     28-dic `auth/model/ReintentoDeSesion.kt` y `SessionInitializer.kt`).
     `restoreSession(destroyOnly = false)` se llamaba en **un solo sitio**, al
     arrancar el proceso; `MainActivity` sólo la llama con `destroyOnly = true`,
     que destruye y no restaura. Así que una sesión rechazada por el servidor
     se quedaba caída hasta que alguien matara el proceso.

     **Medido el 28-dic en la Skyworth**, con el registro grabando: Android
     levantó el proceso de la app **para un broadcast** de WorkManager a las
     10:57:56 —igual que el de Tubi y el de Amazon, porque la caja se acababa
     de reiniciar—, la restauración cayó dentro de una suspensión del contrato
     y Jellyfin la rechazó. El contrato se reactivó a las 11:00:04 y no pasó
     nada. A las 11:02:34 Edgar abrió la app: **cero líneas de «Restoring
     session»** en todo el búfer —un arranque sano de esa misma mañana sí las
     tiene— y el proceso seguía siendo el mismo, `4136`. Lo que vio fue la
     lista de cuentas con una sola cuenta ajena, sin haber tocado nada.

     Ahora se reintenta **al volver la app al frente**, y sólo si el motivo
     anterior fue un contrato suspendido o un servidor que no contestaba: un
     token que el servidor da por inválido no se reintenta —daría lo mismo en
     bucle— y «no hay sesión y no hubo rechazo» tampoco, porque eso es haber
     cerrado sesión y reabrirla sería lo contrario de lo que el abonado pidió.
     La regla vive en una función pura con cinco pruebas, por lo mismo que
     `LiberarTele`: equivocarse cuesta en los dos sentidos.

     **No cubre la suspensión con la app delante** —ahí no hay paso al frente
     que observar—, y de eso se encarga la vigilancia del contrato. Es la
     puerta compartida con el VOD, así que **exige que Edgar compruebe en
     pantalla** que entrar y ver una película siguen igual;
   - **la sesión en el reproductor** — `di/PlaybackModule.kt`, más
     `auth/model/CredencialDelReproductor.kt` y su prueba **(añadidos el
     31-dic)**. Desde que se entra desde fuera (v21), **una película no
     abriría**: el reproductor pedía el vídeo sin ninguna credencial.

     **Medido el 31-dic en el Android TV virtual**, capturando lo que pide de
     verdad: la reproducción directa va a
     `/Videos/<id>/stream?container=…&static=true&…` **sin token en la
     dirección y sin cabecera**, porque ese cliente es un OkHttp pelado; y el
     servidor la sirve igual —comprobado pidiéndola sin credencial: **HTTP
     206**—. La transcodificada y los subtítulos **ya llevaban `ApiKey`**, que
     lo pone el propio Jellyfin, así que ésos pasaban y no cambian.

     En casa eso da igual. Desde internet no: la puerta de la v21 pregunta de
     quién es la sesión con `forward_auth` contra `/Users/Me` para todo
     `/Videos*`, `/Audio*` y `/LiveTv/Live*` —lo dice su propio Caddyfile,
     porque «Jellyfin da sin sesión las películas a quien sepa la dirección»—,
     así que una petición sin sesión se queda en 401 con el abonado al día.

     **Va en el cliente y no en quien arma cada dirección** por dos razones:
     por ahí pasan **todas** las peticiones del reproductor —película, música,
     segmentos—, y `ui/playback/` es el camino del VOD que §4.3 no deja tocar.
     La comprobación b) sigue saliendo vacía.

     **Sólo al servidor del propio site, nunca a otro host:**
     `PlaybackManager` reproduce `source.path` tal cual cuando la fuente es
     remota, y ahí la credencial del abonado no pinta nada. La regla —mismo
     esquema, mismo host y mismo puerto— vive en una función pura con nueve
     pruebas, por lo mismo que `LiberarTele`: equivocarse cuesta en los dos
     sentidos, de menos una película que no abre y de más un token que se va a
     un servidor ajeno. Un `http://` hacia un site que es `https://` tampoco la
     recibe.

     **Es el camino de reproducción del VOD**, así que **exige que Edgar
     compruebe en pantalla** que una película y un episodio siguen abriéndose y
     reproduciéndose en casa. **Lo que no está probado es lo que arregla**:
     hace falta la puerta de la v21 en pie y un nombre de dominio real;
   - **la apertura con la marca del ISP** — `ui/apertura/`,
     `ui/startup/fragment/SplashFragment.kt` y
     `ui/startup/StartupActivity.kt` **(añadidos el 28-dic)**. Al abrir la app
     se ve el logo de Palomera y, detrás, el del ISP animado. **Decisión de
     Edgar de ese día, y el orden es parte de la decisión**: el logo propio
     identifica el aparato en la caja de un abonado que si algo falla no sabe a
     quién reclamar, y en Roku es obligatorio, así que las cuatro apps se
     comportan igual.

     **No es un vídeo, y eso también está decidido.** El logo lo anima la app
     con uno de los cinco efectos del catálogo cerrado de `REGISTRY_SCHEMA.md`
     §3. Un vídeo por ISP abriría un decodificador en el primer segundo del
     arranque, en ~120 cajas que no podemos probar, y en esta pila un
     decodificador falla con la pantalla en negro y sin decir nada (§6). Queda
     como opción posterior para el ISP que lo pida.

     **Lo que esto cambia del contrato es una frase, y se cambia en este mismo
     commit** (regla de sincronía de §1): `REGISTRY_SCHEMA.md` decía que en la
     primera instalación la apertura es la neutra y punto. Ahora se pregunta
     por la IP —`POST /v1/proveedor` sin código, que ya existía— mientras se ve
     el logo de Palomera, con **1,2 s** para la consulta y la descarga juntas.
     Si no llega a tiempo, sale Palomera sola y lo descargado vale para el
     arranque siguiente. **No rompe a Roku ni a las smart TV**: ese `brand` ya
     era un campo opcional de esa respuesta, ninguna app tenía la apertura
     implementada, y una respuesta sin él se comporta como antes.

     **Tres defensas para que esto no pueda trabar un arranque**, que es el
     único riesgo real de tocar aquí: el tope de 2,5 s, cualquier tecla que lo
     salta, y una espera de seguridad **en quien espera**, no en quien pinta
     —si el fragmento muriera antes de que salte su temporizador, nadie
     cerraría la apertura—. Un logo que no se puede decodificar deja la
     apertura en Palomera y no se ve ningún error.

     **Y un 403 la corta.** A un abonado suspendido no se le hacen esperar dos
     segundos y medio de marca del proveedor para decirle que está suspendido.

     Las reglas —qué efecto, qué límites, qué apertura toca y cuándo
     termina— viven en `livetv/config/Apertura.kt` con pruebas, porque son las
     mismas que leen Roku y las smart TV. Aquí arriba queda sólo la pantalla.

     **Y el mismo día se revisó dos veces, con lo que eso dice.** La primera
     versión abría con el logo de Palomera y detrás el del ISP; Edgar la cambió
     esa misma tarde: con el ISP reconocido **abre su marca**, y Palomera queda
     en una firma pequeña abajo, «Con tecnología de Palomera». Lo que decide el
     cambio es el argumento de §8 desde el principio — dentro de la app la
     marca es la del ISP, y un logo nuestro delante compite con la de nuestro
     propio cliente en su propia caja.

     **Esa última frase decía lo contrario de lo que hace el código, y se
     corrige aquí.** Decía que mientras se resuelve quién es el ISP no se
     enseña nada más que la firma, para evitar un parpadeo Palomera → ISP. El
     remedio salió peor: Edgar vio en la caja casi tres segundos de fondo
     oscuro con una línea gris. Desde el 28-dic manda `loQueSePinta`, y lo que
     se ve mientras se resuelve depende de si la caja **ya tiene** marca
     guardada: si la tiene, unos cuadros de fondo y nada más —el logo del ISP
     está a punto de salir—; si no la tiene, la apertura de Palomera.

     **Y Palomera también se anima desde el 29-dic**, con `destello` y **sin la
     firma** (decisión de Edgar). Su logo salía quieto, y eso no era el caso
     raro: es lo que ve una instalación nueva, un site sin marca y —hasta el
     arreglo del mismo día— **cada arranque** de un abonado cuyo site no tiene
     la IP registrada y entró con código. La firma se va porque debajo de
     nuestro propio logo dice dos veces lo mismo. **No retiene el arranque**:
     esa apertura dura lo que la app tarde en estar lista.

     **El hueco del código, arreglado el 29-dic:** las piezas de apertura sólo
     se guardaban en la consulta por IP de `StartupActivity`. Quien entra con
     el código de su proveedor —el caso de un site cuya IP pública no está
     registrada— no guardaba nada. La decisión vive ahora en
     `livetv/config/AperturaQueSeGuarda.kt`, con pruebas, y la comparten los dos
     caminos: si no dieran la misma clave, lo que guarda uno no lo encuentra el
     otro y el defecto vuelve sin que nada avise.

     **Trece efectos, no cinco**, y dos campos opcionales más
     —`simboloAperturaUrl` y `nombreAperturaUrl`— porque varios de los nuevos
     mueven el símbolo y el nombre por separado y eso no se puede con un PNG de
     una pieza. Sin ellos el efecto se aplica al logo entero. Los tiempos de
     cada efecto viven en un **único reloj en milisegundos**, para que
     corregir una animación mirando la pantalla sea cambiar un número.

     **Medido en la Android TV virtual, los ocho efectos nuevos: cero
     fotogramas perdidos** y los ocho cierran en el tope (2 542–2 564 ms). Eso
     es una sola caja y además un emulador sobre una máquina rápida: **no dice
     nada de lo que hará una caja barata**, y es lo segundo que hay que mirar
     en la Skyworth.

     **Esto cambia lo que se ve en cada encendido, así que es de lo que §7
     congela**: entra porque Edgar lo decidió explícitamente el 28-dic, no «de
     paso». Y vive en el camino de arranque compartido con el VOD, así que
     **exige que Edgar compruebe en pantalla** que entrar y ver una película
     siguen igual, y cuánto se alarga el arranque en la caja;
   - **la fuente de diseño** — `diseno/` **(añadido el 21-dic)**. Hoy es un
     archivo, `diseno/tokens.json`, y **no se compila ni viaja en el APK**: es
     el contrato de diseño que comparten las cuatro apps, del que se generan
     `PalomeraTokens.kt`, `PalomeraTokens.bs` y `tokens.less`. Está aquí y no
     en cada repositorio porque el problema que resuelve es que hoy los colores
     de TV en vivo **se copian a mano** en tres repositorios guiados sólo por
     comentarios, y nada avisa cuando se desvían. Vale el mismo argumento que
     para `.claude/`: es conocimiento del proyecto y se pierde si vive fuera.

     **Mientras nadie genere nada, no cambia una línea de comportamiento.** Los
     valores marcados `implementado` son los que la app ya usa —medidos en
     `LiveTvPaleta.kt`—, y los marcados `pendiente` existen **precisamente
     porque contradicen** algo validado en pantalla: el generador no los emite
     hasta que Edgar decida. Encender los generadores es trabajo de la fase 5 y
     **exige validación en pantalla**, porque cambia lo que se ve;
   - **los perfiles del contrato** — `app/.../ui/perfiles/` **(añadido el
     21-dic)**, y es la segunda vez que esta lista admite una pantalla entera
     en vez de un enganche. La pantalla «¿Quién está viendo?», con la que un
     contrato de varios perfiles elige cuál usa esta tele
     (`PERFILES_SCHEMA.md`).

     **Por qué no vive en `ui/livetv/`, que ya es territorio permitido:**
     porque no es interfaz de TV en vivo. Un perfil decide también qué
     bibliotecas de **películas y series** se ven, y entrar a otro pasa por
     Quick Connect y por el `DeviceId` (§4 y §5 de ese documento). Meterla en
     la carpeta de TV en vivo para que la comprobación a) pasara habría sido
     **etiquetarla mal para esquivar la regla**, que es justo lo que el
     invariante de §4 no es: «no es "no toques estos archivos", es "no cambies
     ese comportamiento"». Un archivo colocado donde no va no cambia lo que
     hace; cambia lo que la siguiente persona cree que hace.

     **El lector del contrato no está aquí: está en `livetv/perfiles/`**, con
     sus pruebas, y es deliberado. Las reglas de qué se descarta y qué tira la
     respuesta entera son lógica pura, se ejercitan sin panel y sin tele, y son
     **las mismas que leen Roku y las smart TV**. Aquí arriba queda sólo lo que
     de verdad es pantalla.

     **Qué exige, y no es negociable:** cambia el camino de entrada que
     comparten el VOD y los canales, así que vale lo mismo que para la puerta
     de la sesión — **Edgar valida en pantalla que entrar y ver una película
     siguen comportándose igual**, no sólo que la pantalla nueva se vea bien.
     **Corregido el 25-dic: ese interruptor ya no existe y esta frase decía lo
     contrario de lo que hace el código.** La pantalla es desde el 22-dic el
     destino de arranque (`di/AppModule.kt`), sin interruptor que la tape. Lo
     que la hace inofensiva en un site sin panel no es un interruptor: es que
     el fragmento le pregunta al panel y, si no hay lista, se reemplaza por el
     inicio **sin pintar nada**. La mayoría de los sites no tiene panel, así
     que para ellos no cambia una pantalla. Sigue exigiendo que Edgar valide en
     pantalla, y eso no ha cambiado;
   - **utilería fuera de la app** — `herramientas/`, `headend/` y `.claude/`,
     que no se compilan ni viajan en el APK. `.claude/` son las skills y
     agentes del repositorio **(añadido el 10-oct)**: viven aquí y no en la
     configuración de la máquina porque son conocimiento del proyecto —qué hay
     que comprobar antes de afirmar algo, por dónde pasa el cable de un
     interruptor— y se pierde si vive fuera;
   - **la conexión con el registro** — `res/xml/network_security_config.xml`.
     Android obliga a que esa configuración viva ahí, fuera del módulo. Lo
     único que se le añade es un `domain-config` que **prohíbe el tráfico en
     claro hacia el registro**, sin tocar la base: el resto de la app sigue
     pudiendo hablar por HTTP con el Jellyfin y los streams de la LAN del ISP,
     que es de lo que vive. No afecta al VOD.
   - **el alcance de la ficha de Play** — los `uses-feature` del
     `AndroidManifest.xml` **(añadido el 29-oct)**. Un permiso puede *implicar*
     un requisito de hardware que nadie escribió: `ACCESS_WIFI_STATE` implica
     `android.hardware.wifi` como obligatorio, y Play lo usa para **filtrar el
     catálogo de dispositivos**. Una caja de ISP sólo-Ethernet no habría visto
     la ficha, que es justo nuestro cliente. El upstream lleva ahí un
     `tools:ignore="LeanbackUsesWifi"`: eso calla a lint, no a la tienda.
     Declarar la característica con `required="false"` deshace la implicación
     y **no cambia una línea de comportamiento** — ningún `uses-feature` se
     consulta en tiempo de ejecución; sólo decide a quién le aparece la app.
     Medido con `aapt2 dump badging`, que antes imprimía
     `uses-implied-feature … reason='requested android.permission.ACCESS_WIFI_STATE permission'`
     y ahora imprime `uses-feature-not-required: name='android.hardware.wifi'`.

   - **la aplicación de teléfono** — el módulo `movil/` **(añadido el 08-nov)**,
     y es el estreno de una categoría: hasta aquí esta lista eran enganches,
     texto, recursos y una excepción de lógica. Esto es una **segunda
     aplicación**, con su propio `applicationId`
     (`mx.kataliziador.palomera.movil`), su propia ficha y su propia interfaz
     táctil escrita desde cero. El plan está en `MOVIL_PLAN.md`.

     **No toca `app/` ni una línea, y ahí está el argumento.** Depende de
     `:livetv` por ruta de Gradle —una sola copia del motor, no una
     bifurcación— y de nada más del árbol del upstream. Así que el diff contra
     upstream crece en un directorio nuevo, exactamente como creció con
     `livetv/`, y el rebase no se complica: es la misma razón por la que §4.1
     puso el motor en un módulo.

     **La regla que lo mantiene honesto:** el trabajo del teléfono **no cambia
     el comportamiento de `:livetv`**. Lo que necesite entra aditivo o detrás
     de un interruptor de Modo A con el valor de fábrica igual a lo anterior.
     Sin esa regla, afinar el motor para un teléfono cambiaría también lo que
     hace la caja de un abonado — y lo que hace la caja es lo que Edgar validó
     en pantalla.

     **Y hay una comprobación pendiente en la Play Console, que no es de este
     módulo sino del otro.** Medido el 08-nov: `app/src/main/AndroidManifest.xml`
     declara `LAUNCHER` **además** de `LEANBACK_LAUNCHER`, y `touchscreen` como
     no obligatoria —las dos cosas vienen del upstream—, así que la ficha de la
     caja es elegible para teléfonos, donde su interfaz de cruceta es
     inservible. El manifiesto de `movil/` hace el espejo a propósito: exige
     pantalla táctil y **no** declara `LEANBACK_LAUNCHER`.

   - **los flujos de CI** — `.github/workflows/app-{test,build,lint,publish}.yaml`
     y `gradlew-validate.yaml` **(añadido el 17-dic)**. Son archivos del
     upstream y **no cambian el comportamiento de la app**: ni una línea de
     código, de recursos ni de cadenas. Lo único que deciden es en qué ramas
     corre la comprobación.

     **Y hacía falta porque el CI heredado no cubría este fork.** Los tres de
     CI disparaban en `push` sólo a `master` y `release-*`, que son las ramas
     del upstream; aquí se trabaja en `main`, así que en `push` no corría
     ninguno — sólo por `pull_request`. Comprobado el 17-dic, y no por lectura:
     el PR #1 los puso en verde los cinco —Build 5m41s, Test 3m58s, Lint
     4m40s, detekt 4s, Android Lint 5s— **sin llave y sin secretos**. `main` se
     **añade** a la lista en vez de sustituir a las otras dos: dejarlas evita un
     conflicto en cada rebase, y en este fork no existen.

     **`app-publish` se apaga, que es lo contrario de arreglarlo.** Ese flujo
     mete la clave de firma en GitHub —`secrets.KEYSTORE` en base64— y aquí la
     firma **no sale del servidor**: el AAB se arma y se firma en local y se
     sube a mano a la Play Console (`PLAY.md`). Con su disparador por etiqueta,
     crear un `v*` lanzaba un intento de publicar que sólo podía fallar, y
     pedía guardar la llave donde no debe estar. Queda con
     `workflow_dispatch`, invocable a mano y nunca solo; el archivo se conserva
     para no agrandar el diff.

     **Y desde el 26-dic corren también las comprobaciones de este fork**, en
     un trabajo de `app-lint.yaml` que ejecuta `comprobar.py --rapido`. No
     repite nada: las dos que el CI ya cubría —las pruebas de `:livetv:` y
     detekt— son justo las que `--rapido` se salta. Las otras siete no las
     corría **nadie**; el gancho de pre-commit vive en la máquina de quien
     comprometa, así que no protege de un `--no-verify` ni de un clon ajeno.

     Hicieron falta dos arreglos para que eso signifique algo, y el segundo es
     el que importa. **La etiqueta `upstream-base` no existía fuera de la
     máquina en la que nació el fork**, así que las órdenes que esta misma
     sección manda correr no funcionaban en un clon recién hecho; ya está
     publicada en `origin`. Y **sin ella, a) y b) salían en verde**: un `git
     diff` contra una referencia que no existe no devuelve nada, y el
     comprobador lo leía como «no se tocó nada», con un «(0 archivos)» por todo
     indicio. Es la familia del hueco del 31-oct —el instrumento no podía ver
     el caso que existe para ver—, y ahora para en seco.

     **Y desde el 01-ene los borradores no corren nada** (`app-build`,
     `app-test` y `app-lint`, más `repo-merge-conflict.yaml`, que entra aquí
     ese día). Los tres esperan a que el PR se marque como listo, que es el
     momento de antes de fusionar; en `main` no cambia nada.

     **Por qué:** medido sobre las últimas 100 corridas, la mediana es 255 s de
     Lint, 162 de Test y 153 de Build, y corren en paralelo, así que cada
     empuje a un borrador costaba unos 4–5 minutos de espera. Un borrador se
     empuja muchas veces y ninguna de ellas es la que decide nada.

     **Y `repo-merge-conflict` se apaga**, igual que `app-publish`. Etiqueta los
     PR con conflicto usando `secrets.JF_BOT_TOKEN`, que es del proyecto
     Jellyfin y aquí no existe, y su `if` lo limita al propietario `jellyfin`:
     **nunca ha hecho nada en este repositorio**. Lo que sí hacía era fallar al
     arrancar —12 veces en los siete días anteriores al 01-ene, y ni una de
     ellas era una prueba— y mandar un correo de «failed» por cada una, que es
     como se enseña a no mirar los correos.

     **El límite de esta categoría, y es lo que la hace segura:** sólo
     comprobación. **Ningún secreto, ninguna contraseña, ninguna firma y
     ninguna publicación automática.** Un flujo que necesite la llave no entra
     aquí: entra por el camino de `PLAY.md`, que es a mano y en este servidor.
     Y como no toca el APK, no exige validación en pantalla.

   Cualquier otra cosa exige justificarse en el commit **y** decirlo aquí.

   **Nada de esto puede cambiar el comportamiento del VOD**, que es el
   invariante. Tocar `about.kt` cambia texto; si alguna vez hiciera falta
   tocar lógica en una pantalla compartida, deja de ser Modo B.

   ```bash
   # b) el camino de VOD, intacto
   git diff --stat upstream-base -- \
     'app/src/main/java/org/jellyfin/androidtv/ui/playback/' 'playback/'
   ```

   **Esta segunda debe salir vacía**, con **una excepción registrada**: la
   retirada de `media3-ffmpeg-decoder` de
   `playback/media3/exoplayer/build.gradle.kts` (2026-09-22, ver arriba). No
   hay ninguna más, y añadir otra exige la misma validación en pantalla.

   Si aparece algo fuera de esa excepción, la APK no se entrega sin que Edgar
   valide películas y series contra la APK de referencia de M0.

**Razón:** el upstream está migrando su reproductor a Media3. Si el módulo no
lo toca, los rebases son triviales y las mejoras del VOD llegan gratis.

---

## 5. Reglas de ingeniería

7. **Cero números mágicos.** Toda la sintonía en `LiveTuning.kt`.
8. **Cero `try/catch` silenciosos.** Todo error se registra con canal, URL,
   códec, modelo de caja, decoder activo y estado del buffer.
9. **Logging estructurado desde el commit #1**, con buffer circular
   exportable a archivo desde la app.
10. **`LiveEngine` es una interfaz desde el primer commit**, aunque solo
    exista la implementación Media3.
11. **Prohibido actualizar Gradle, Kotlin, Compose o Media3 "de paso".**
    Versiones fijadas en `libs.versions.toml`.
12. **Prohibido hardcodear marca, color, logo, URL o nombre de canal** en el
    módulo. Todo sale de `BuildConfig` o del servidor de configuración.
13. **Prohibido descargar o ejecutar código desde el servidor.** El servidor
    elige entre motores que ya vienen en el APK; nunca entrega motores. Google
    Play prohíbe cargar código ejecutable externo.

---

## 6. Decisiones cerradas (no se re-discuten)

### Transporte
- **HLS con segmentos TS**, endpoint **`index.m3u8`** — el master.

  **Segmentos: 2–3 s solo en los seis de desarrollo.** Medido el 03-oct sobre
  producción: los streams sin `segment_count` propio —que son **todos** menos
  `mileniosd` y `beisbol`— sirven **4 segmentos de ~5,5 s**, o sea una ventana
  DVR de **~22 s**, no de ~30. Con eso, `targetOffsetMs` no puede pasar de
  ~11000; el valor de fábrica de 8000 va bien y **12000 ya no**.

  **Revisado el 02-oct; antes era `mono.m3u8`.** El media playlist multiplexa
  los audios en un solo TS y **Media3 solo expone uno**: medido sobre un
  segmento de `discoveryhd` con dos PIDs (`0xdd` spa, `0xde` eng), la app veía
  una sola pista. El master los declara como `EXT-X-MEDIA` separadas y la app
  ve las tres.

  **Y la mayoría del lineup real es ABR, que desde el 02-nov es lo que se
  quiere.** Los seis de desarrollo declaran un solo `EXT-X-STREAM-INF`, pero
  medido el 03-oct, la mayoría de los 44 streams vivos usan plantillas `*-ABR`
  de Flussonic y su master trae **dos calidades**, 576p y 720p. Se publican
  **tal cual**: `index.m3u8`, sin filtro, que trae las dos calidades y los
  audios como `EXT-X-MEDIA`.

  Aquí decía que la salida era publicar `index.m3u8?filter=tracks:v2a1a2` para
  dejar una sola calidad. Eso ya no aplica, y el filtro **no debe usarse**: con
  él se pierde el ABR que ahora se busca. El `video.m3u8` tampoco vale, y es la
  trampa en la que cayó el primer lineup de los probadores: trae las dos
  calidades pero **multiplexa los audios**, así que Media3 expone una sola
  pista y el abonado se queda sin la de inglés.

  La app **lo registra**: un master con varias calidades deja un
  `abr.variasCalidades` con cuántas hay y con qué parámetros se está decidiendo,
  y el latido añade `calidades` y `umbralSubirS`. Hace falta porque desde ahora
  la calidad que ve un abonado **no es un dato fijo del canal**: depende de su
  red, y sin ese rastro «se ve blando» no tendría dónde mirarse.

  **Por qué importa más de lo que parece:** en algunos satélites **la etiqueta
  de idioma miente** —una pista marcada `spa` trae inglés—. Si la app solo
  expone una pista, el abonado no tiene salida. Poder cambiar de audio no es un
  lujo del canal de cine: es el único remedio cuando el headend etiqueta mal.

  Costo medido: ~180 ms más al primer fotograma y una conexión más.
- Conserva el contenedor MPEG-TS sin conversión, que es lo que permite llevar
  MPEG-2 y MP2 tal cual.
- **ABR permitido, y afinado para directo.** Decisión de Edgar del 2026-11-02,
  que invierte la prohibición anterior —«Prohibido implementar ABR. Una sola
  calidad por canal»—. El motor elige la calidad que la red del abonado
  aguante, como cualquier reproductor.

  **Nunca hubo nada que implementar:** Media3 lo hace de fábrica, y ya estaba
  ocurriendo en campo. Medido el 02-nov en la Skyworth con un canal por
  internet: tres sesiones, una a 1280×720 y dos a 1024×576, con 9,7 Mbps
  disponibles para un stream de 3,2 de pico, y el decodificador configurado a
  `maxwidth=1280 maxheight=720` mientras entregaba 1024×576 —la firma de una
  selección adaptativa, con tunneled encendido—.

  **Lo que sí había que arreglar es el afinado**, porque los valores de fábrica
  son de VOD: en directo, el freno de subida es
  `min((hastaElDirecto − unSegmento) × 0,75 ; 10 s)`, que con 11,8 s de offset
  da 6,75 s, y el buffer medido va en sierra de 5,0 a 9,0 con media de 6,9.
  Cruza la línea en los dos sentidos cada pocos segundos: sube cuando respira y
  baja al primer bache, sin que el ancho de banda tenga nada que ver. La bajada
  además no tiene freno —aplazarla pide 25 s de buffer, que nunca hay—.

  El arreglo son dos números, no una arquitectura: la fracción al directo de
  0,75 a **0,35** (umbral de 3,15 s, por debajo del valle de la sierra) y la
  del ancho de banda de 0,7 a **0,8**. Viven en `LiveTuning` y entran por
  `AdaptiveTrackSelection.Factory`. **Descartado** subir el offset a 16–20 s
  para que el buffer superase el umbral de 10 s: consigue lo mismo pagando ~8 s
  de retardo al directo y un zapeo más lento.

  Va detrás de **`abrAfinadoEnabled`** en el menú de desarrollador, apagado de
  fábrica, **pendiente de validación en pantalla**. Es Modo A: el riesgo que hay
  que mirar en una tele no es qué calidad elige, es que **conmutar de resolución
  con tunneled encendido** no deje pantalla negra en alguna caja.

### Motor
- **Media3/ExoPlayer** como motor principal para todos los canales.
- **libVLC** como backend de respaldo para dos casos concretos: MPEG-2 sin
  decoder en la caja, y desentrelazado por software de SD.
- La elección es **automática, por canal y por dispositivo**, mediante la
  cascada descrita en `LIVETV_ENGINE.md`.
- `MediaPlayer` del sistema y `libmpv` quedan descartados.

### Prioridad de decisión
1. Ajuste por modelo desde el servidor (lo más específico, gana siempre)
2. Preferencia por canal desde el servidor, **si la caja puede cumplirla**
3. Detección propia de la caja

**El servidor sugiere, la caja verifica.** Nunca obedecer una orden del
servidor que el hardware no puede cumplir.

### Códecs
- **Sin extensión FFmpeg.** Al normalizarse el audio a AAC en Flussonic
  (§2), el módulo `livetv` no necesita decoders de `mp2`, `mp3` ni `ac3`.
  Caen con ella el NDK, la compilación nativa por cada versión de Media3 y el
  cumplimiento LGPL-2.1 de FFmpeg.
- **`EXTENSION_RENDERER_MODE_ON` deja de aplicar:** sin extensión no hay nada
  a lo que caer. El módulo usa los decoders de la plataforma.
- **No existe decodificación de video por FFmpeg.** La extensión FFmpeg de
  Media3 es **solo de audio**; no hay renderer de video. Decodificar
  `mpeg2video` por FFmpeg habría exigido escribir un renderer propio. Queda
  escrito para que nadie lo reintroduzca: el respaldo de video es libVLC.
- **PROHIBIDO usar nextlib o jellyfin-androidx-media** (GPL-3.0), y **ya
  retirado del fork** el 2026-09-22.

  El motivo que este documento daba antes — "incompatibles con la distribución
  en Play" — **era incorrecto**: en Google Play sí se distribuyen apps
  GPL-3.0; la tienda con ese conflicto es la de Apple. El motivo real es que
  **este fork es GPL-2.0 sin cláusula "or later"**, y GPL-2.0 y GPL-3.0 se
  consideran mutuamente incompatibles. Venía heredado del upstream.

  Se retiró porque **no costaba nada**: la librería solo aportaba decoders de
  **audio** (`flac alac pcm_* mp3 aac ac3 eac3 dca mlp truehd`, ninguno de
  video), y de ellos únicamente DTS, TrueHD, MLP y ALAC dependían de ella.
  Medido sobre la biblioteca de pruebas: 582 títulos, 1075 pistas, **100 %
  AAC**. Cero títulos afectados.

  Al quitarla hubo que recortar `supportedAudioCodecs` en `deviceProfile.kt`,
  que declaraba DTS y TrueHD **incondicionalmente**, sin derivarlo de lo que
  la caja puede. Dejar esa promesa habría dado películas sin sonido en vez de
  transcodificación en el servidor.

  Nota para quien reintroduzca el tema: esos decoders **no necesitan GPL**.
  El build de Jellyfin no pasa `--enable-gpl`, así que su FFmpeg es LGPL; el
  GPL-3.0 sale de la licencia de su repositorio envoltorio. Si algún día hace
  falta DTS o TrueHD, la salida limpia es compilar la extensión LGPL propia.
- **Prohibido nombrar marcas Dolby** en UI, ficha de Play o marketing.

### Render
- **SurfaceView**, nunca TextureView.
- **Respetar el SAR** (`pixelWidthHeightRatio`): **dos de los seis canales**
  son anamórficos — `estrellashd-mp4` (4:3) y `estrellassd-mp2v` (20:17) — e
  ignorarlo deforma la imagen. Los otros cuatro son 1:1.
- Modos de ajuste manual: Fit / Fill / Zoom / 4:3 / 16:9.
- **Tunneled playback activado por defecto** (01-oct, decisión de Edgar, que
  invierte la regla anterior). Es lo único medido que elimina los microcortes
  del cine en H.264: el decodificador AVC de Amlogic ignora el pulldown 3:2 y
  da 2 campos a cada imagen en vez de 3 y 2 alternos, lo que deja al
  reproductor 333 ms corto cada 1.6 s —el audio sigue, el vídeo se para—.
  Validado en pantalla dos veces y sin penalización de zapping (1.1 a 1.5 s en
  arranque limpio).

  **Matizado el 27-oct: en zapeo en caliente la penalización existe y está
  medida.** Aquella frase salió de comparar arranques en frío, que no podían
  verla. Sobre 94 zapeos en cuatro corridas de la misma ventana y la misma APK
  —debug—, Media3 con tunneled da **612 ms de p50** al primer fotograma pintado
  y **374 ms** con el tunneled apagado: **~240 ms de p50 y ~480 de p95 por
  zapeo**. **No es un motivo para apagarlo**, y conviene leer las dos cifras
  juntas: 1,6 min sin tunneled dieron 15 rebuffers y el offset trepando a 20,7 s
  (08-oct), y las cuatro condiciones quedan muy por debajo del objetivo de §10.
  240 ms al zapear es barato frente a un canal que se corta cada cuatro
  segundos.

  **El riesgo era pantalla negra silenciosa**, y es la función más dependiente
  del fabricante de toda la pila. Desde el 05-oct hay red: si a los 8 s no ha
  llegado el primer fotograma estando el reproductor en marcha y la posición
  avanzando, **el motor apaga el tunneled para esa sesión y rehace la
  preparación** (`LiveTuning.RESCATE_TUNNELED_DEFAULT`, activo de fábrica,
  validado en pantalla).

  Eso convierte el fallo de permanente y mudo en un corte de unos segundos que
  se cura solo, **sin esperar a saber qué modelo falla**. Sigue siendo mejor
  excluir el modelo por `deviceOverrides` en cuanto se sepa: el rescate cuesta
  un rebuffer en cada sintonía de esa caja.

  **La exclusión va por `deviceOverrides` del `config.json`**, no por
  recompilación: `"tunneling": false` para los modelos que no deban usarlo. El
  modelo por defecto es de exclusión, no de inclusión.

  **Consecuencia para el diagnóstico:** en modo tunneled el decodificador
  escribe directo al hardware de pantalla, así que el contador de fotogramas y
  `SurfaceFlinger --latency` **no ven nada**. Se pierden fps, huecos de entrega
  y entregas tardías. Antes de concluir que algo no ocurre en ese modo, hay que
  comprobar que el instrumento podría verlo si ocurriera.

### Red
- `connectTimeoutMs = 8000`, `readTimeoutMs ≥ 30000`.
- `LoadErrorHandlingPolicy` propia con backoff exponencial y reintentos
  efectivamente infinitos.
- **Prohibido cerrar el player ante un error de red.** Un canal caído por
  lluvia es un estado temporal: overlay discreto y seguir reintentando.
- **Prohibido vetar un decoder por errores ocurridos durante corrupción de
  señal.** En banda Ku, la lluvia hace fallar decoders sanos.

### Backends del sistema
Son **dos, separados, y los dos viven en el site del ISP** (§1):

| | VOD | Canales en vivo |
|---|---|---|
| Servidor | Jellyfin del ISP | Servidor de canales del ISP |
| URL | la escribe el usuario | **derivada del host de Jellyfin** |
| Auth del contenido | usuario Jellyfin | ninguna (v1) |
| Acceso a la sección | sesión Jellyfin | **sesión Jellyfin** |

**La sección de canales queda detrás del inicio de sesión.** El suscriptor
entra a Jellyfin y desde ahí llega a TV en vivo, igual que a Inicio o Buscar.

**La URL de canales se deriva, no se configura.** El abonado ya tiene que
escribir la dirección de Jellyfin; pedirle una segunda sería pedirle algo que
no sabe. La app toma el host de `ServerRepository.currentServer` y busca ahí el
servidor de canales. Una sola app, cero configuración añadida, y dar de alta un
ISP es instalarle el servidor de canales en su site.

**Y antes de derivar, se pregunta al registro.** Un servicio nuestro en la nube,
con una fila por site, que dice si ese host pertenece a un ISP con contrato
vigente y **dónde está su servicio de canales** (`REGISTRY_SCHEMA.md`). Lo que
de verdad compra no es el control de acceso: es que mover el servicio de canales
de un site deje de exigir una versión nueva de la app.

```
1. El registro dice dónde está        → se usa eso
2. No contestó, o no lo dice          → derivar por convención
3. Tampoco                            → caché de ese site
4. Tampoco                            → lista de arranque del BuildConfig
```

Tres reglas del registro que no se negocian, y están ahí porque el fallo de un
servicio nuestro no puede apagar televisiones:

- **La autorización caduca, y mientras no caduque no se vuelve a preguntar.**
  En semanas, no en horas: el daño de cortar de más es peor que el de cortar
  tarde.
- **Si el registro no contesta y la autorización sigue viva, se entra.** Hay
  despliegues donde la caja llega a la red del ISP pero no a internet.
- **La puerta cubre solo la sección de canales.** Bloquear el login de Jellyfin
  bloquearía también el VOD servido por Katalog y convertiría cualquier fallo
  del registro en un ISP entero sin nada.

**No es un candado técnico y no se escribe como si lo fuera.** Este fork es
GPL-2.0: el código es público, la comprobación se ve y cualquiera puede
compilar una versión sin ella. Es un interruptor operativo sobre gente que
coopera, y para eso basta.

**La convención es el puerto, no una ruta** (`LiveTuning.CHANNEL_SERVICE_PORT`,
hoy **8097**), y es lo que se usa cuando el registro no dice nada. Un puerto solo lo puede ocupar un proceso, así que el servicio no
puede escuchar en el de Jellyfin: o va detrás de un proxy en una ruta —lo que
obliga a montar nginx en cada site— o va en el suyo. El puerto funciona haya
proxy o no.

```
Jellyfin   http://192.168.1.10:8096/        ← lo escribe el abonado
Canales    http://192.168.1.10:8097/config.json   ← derivado
```

Se conserva el esquema (un site con TLS no se degrada a `http`) y se descartan
ruta, consulta y credenciales: Jellyfin puede estar en `https://tv.isp.mx/jellyfin`
y el servicio sigue en `https://tv.isp.mx:8097`, porque es la misma máquina pero
otro proceso. Sin esquema no se adivina: asumir mal deja la sección muerta.

**Mover ese puerto una vez desplegado obliga a tocar todos los sites a la vez
que la APK.** Se cambia antes del primer despliegue o no se cambia.

Los dos backends siguen siendo independientes en lo que importa: **el módulo
`livetv` no consulta al servidor Jellyfin para nada**. Recibe una URL ya
resuelta y no sabe de dónde salió — quien la deriva es `app/.../ui/livetv/`,
que sí puede leer la sesión. El módulo no depende de `app` (§4.1).

Lo que la sesión controla es **quién ve la sección**, no de dónde salen los
canales.

Consecuencia práctica: la sesión de Jellyfin es la puerta única de la app, así
que el enganche natural es la barra principal, junto a Inicio y Buscar, y no
el destino raíz de la navegación.

#### Qué sirve el servidor de canales, y qué no

| Contenido | De quién es | Cadencia |
|---|---|---|
| Lista de canales y grupos | del ISP | cuando cambia su lineup |
| Marca (§8) | del ISP | casi nunca |
| `deviceOverrides` | **nuestro** | cuando aprendemos algo de un modelo |
| EPG | del ISP | cada día, y pesa |

**Los `deviceOverrides` no son del ISP y no deben editarse por site.** «Este
modelo de caja no soporta tunneled» es conocimiento que se gana una vez,
mirando una pantalla, y vale para todos. Si vive en el archivo de cada site hay
que copiarlo a N sitios a mano, y el día que se salte uno ese ISP arranca sin
imagen en un modelo que ya sabíamos que fallaba.

**La salida es generar el archivo, no editarlo.** La herramienta que produce el
`config.json` de cada site —la misma que lee la API de Flussonic para la lista—
inyecta nuestra tabla de modelos al generarlo. El ISP pone sus canales,
nosotros ponemos el conocimiento de hardware, sale un solo archivo y nadie
copia nada.

**El EPG va por puntero, no dentro del `config.json`.** La lista cambia cuando
alguien la cambia; la guía cambia cada día y pesa megas. Juntos, cada caja se
baja la guía entera para comprobar si cambió un canal. El `config.json` lleva
la URL del XMLTV y cada cuánto refrescarlo, y la guía viaja aparte con su
propio cacheo. Eso además permite que un site sirva canales sin EPG mientras su
tubería de guía no esté lista.

#### Contenedores genéricos: datos nuevos sin versión nueva

La regla de §13 —**el servidor elige entre lo que ya trae el APK, nunca entrega
capacidades**— se aplica igual al diseño. El servidor recombina; no inventa. Una
pantalla que no existe o un componente que nadie escribió son código, y eso es
una versión de la APK. La diferencia con los flavors es que esa versión se hace
**una vez y llega a todos**.

Pero buena parte de lo que un ISP va a querer añadir no es comportamiento: es
**texto que se muestra**. Para eso se definen contenedores genéricos, y se
definen **ahora**: meterlos después significa que los primeros datos extra sí
costaron una versión.

Un canal —y la configuración en su raíz— puede llevar una lista de pares
etiqueta/valor que la app pinta **sin saber qué son**:

```json
"extras": [
  { "label": "Calidad", "value": "HD" },
  { "label": "Región",  "value": "Norte" }
]
```

Un ISP pone unos, otro pone otros, y nadie toca la app.

Las reglas que lo hacen seguro:

- **Solo texto.** Sin enlaces, sin acciones, sin formato. En cuanto algo
  necesita comportamiento, deja de ser dato y vuelve a ser código.
- **Acotado.** Número máximo de entradas y longitud máxima por campo, recortando
  en silencio. Un `config.json` no puede empujar la barra fuera de pantalla.
- **Una entrada mal formada se descarta, no tira la lista.** Misma regla que ya
  rige para los canales: perder un canal por una errata sería desproporcionado.
- **Lo desconocido se ignora y se registra.** Es lo que permite que un servidor
  nuevo hable con una APK vieja.

Lo que esto **no** cubre: información que necesite lógica propia. Eso sigue
siendo una versión — una, para todos.

#### El esquema tiene que sobrevivir a sus propios servidores

La APK se actualiza para todos a la vez por Play. Los servidores de canales se
actualizan site por site. **Una APK nueva va a convivir con servidores viejos
durante meses**, así que:

- Un campo que no está se resuelve con el valor de fábrica, nunca con un fallo.
- Un `version` mayor del que la app conoce se usa igual, ignorando lo que no
  entienda, y se registra.
- El cache se indexa **por servidor**, y **ya está hecho** —esta línea decía
  «hoy es un solo `files/livetv/config.json` y una caja que cambie de servidor
  hereda la lista del anterior», y llevaba tiempo siendo falsa—. Son
  `config-<clave>.json` y la guía con la misma clave, donde la clave es el
  **identificador del servidor de Jellyfin**, no su dirección: cambiar de
  dirección no tira la caché, y cambiar de site no hereda su lineup. La marca
  viaja dentro de ese archivo, así que queda indexada con él; la autorización
  del registro se guarda **por host**.

  **Consecuencia para quien pruebe con dos sites: el segundo Jellyfin tiene que
  ser una instalación nueva, no una copia.** Un contenedor clonado conserva el
  `Id` del original, y con la misma clave las dos listas de canales comparten
  archivo — el fallo que esta línea decía que existía, reaparecido por la
  puerta de atrás y esta vez de verdad.

---

## 7. Fuera de alcance

### La interfaz está congelada desde el 2026-11-04

**Decisión de Edgar, y es la condición para publicar.** A partir de aquí, un
cambio en lo que se ve exige una razón de peso y se decide antes de hacerlo —
no se arregla «de paso» mientras se toca otra cosa.

**Por qué, y no es burocracia:** las capturas de la ficha de Play enseñan la
app, y un revisor las compara con lo que ve al abrirla. Cada cambio de
interfaz las caduca. Ya pasó una vez: las del 02-nov quedaron obsoletas dos
días después, cuando la guía pasó a fichas.

Lo que **sí** sigue permitido sin discusión, porque no cambia lo que se ve:
corregir un texto que miente, un contraste que no llega al suelo de la lista
de comprobación, o un defecto que rompe una pantalla en un caso que no
habíamos visto.

**Está congelada sobre terreno mirado, no sobre lo que se vio por casualidad.**
El 04-nov se validaron en la caja las variantes que ningún site vivo
ejercitaba —ficha con logo, marca con logo del ISP, canal «sin señal», site
sin guía y las dos pantallas de suspensión—, montando un `config.json` de
prueba y apuntando la caja con `configUrlOverride`. Sin esa pasada, congelar
habría sido congelar a ciegas.

Lo que queda escrito como **no congelado y pendiente**: la fila de canales
propios en el inicio (B8), que es una pantalla nueva y no un retoque.

- DRM y transcodificación en cliente. **ABR salió de esta lista el 02-nov**
  (§6): se quiere, y Media3 ya lo hacía
- Transcodificación de **video** en el headend
- Subtítulos **de pista aparte**. Los *closed captions* **sí entran** desde el
  01-oct: `estrellashd` los emite incrustados en el vídeo como CEA-608 y con
  texto real —medido: 22 entradas con diálogo en 40 s—, así que «no se emiten»
  era falso para ese canal. Se exponen pidiéndole al extractor HLS que los
  busque (`exposeCea608WhenMissingDeclarations`) y se eligen desde los
  controles de la barra. De los seis canales, **solo ese los trae**
- Grabación, DVR y catch-up en la app (el servidor lo soporta, la app aún no)
- Autenticación de suscriptor (versión futura)
- Filtros de imagen, post-procesado, "mejoras" de video
- TvInputService / Android TV Input Framework (es OEM-only en la práctica)
- Auto-actualización del APK fuera de Play (Play lo prohíbe)
- Refactorizar código existente fuera del alcance

---

## 8. Marca

**Una sola APK y una sola ficha en Google Play, publicada por nosotros.** No
hay `productFlavors` por ISP. La marca del proveedor la sirve **el registro o su
propio servidor de canales** (§6) y la app se viste al conectar. El orden es el
mismo que para todo lo demás: registro, site, marca neutra.

Los ISPs no piden ficha propia: piden que funcione y un poco de
personalización. Y el costo de los flavors nunca fue programarlos — era
publicar: N fichas, N firmas, N revisiones de Google y N despliegues por cada
corrección.

### Ranuras fijas, no tema libre

La personalización es un **conjunto cerrado de ranuras**:

| Ranura | Para qué |
|---|---|
| `displayName` | el nombre que se ve dentro de la app |
| `accent` | color de acento |
| `logo` | URL, cacheada; con iniciales de respaldo |

**Ampliado el 21-dic con la marca v2, y la tabla de arriba deja de ser la lista
completa.** El registro puede mandar además fondo (de un catálogo cerrado de
cuatro), un segundo acento, un logo de apertura, una animación de apertura del
catálogo —con techo de 2,5 s y que cualquier tecla salta— y un contacto de
soporte. Las ranuras siguen siendo **un conjunto cerrado**: lo que cambia es
cuántas hay, no que ahora se pueda mandar un tema. La lista con sus límites,
sus catálogos y sus validaciones está en `REGISTRY_SCHEMA.md` §3, que es donde
la lee quien escribe el autorizador.

Nada más, y **el contraste se valida al cargar**. Con colores libres, tarde o
temprano un ISP elige un acento que sobre el negro de la sección de canales no
se lee, y la llamada de soporte es nuestra. Una ranura que no pasa la
validación cae al valor neutro y se registra.

Lo que **no** cambia en caliente: el nombre y el icono de la ficha de Play, y
el icono del lanzador. Son estáticos por construcción. Se puede intercambiar el
icono con `activity-alias`, pero todas las variantes viajan dentro del APK, el
lanzador pierde el acceso directo a veces y en Android TV es frágil: **no se
hace**.

### La marca neutra se diseña, no se improvisa

Es lo que ve quien aún no ha entrado, quien apunta a un servidor sin marca
configurada y quien arranca sin red. No es un caso raro: **es la primera
pantalla de toda instalación**. No puede decir Jellyfin ni parecer un error.

Y la marca **se cachea**. Si no sobrevive a un arranque sin red, la app se ve
genérica en cada corte — que es exactamente el fallo del `config.json`
congelado del 02-oct.

### Quién tiene derecho a pintar la app

La marca sale del servidor de canales del site, **no del servidor Jellyfin**.
Si saliera de Jellyfin, cualquiera que apunte la app a un Jellyfin propio
podría vestirla.

Con la APK abierta en Play, alguien puede levantar su propio servidor de
canales y tener «nuestra» app con la marca que quiera. El daño es bajo —es su
instalación— pero el editor de registro somos nosotros. **En v1 se acepta.** Si
algún día importa, la salida es verificar la marca contra una lista nuestra, y
queda escrito aquí para no reinventarlo.

### La app se llama Palomera

Decidido el 2026-10-27, **y antes se llamó Palco**. El criterio no cambió: el
nombre nombra **el aparato, no una empresa**, porque dentro de la app la marca
es la del ISP y un nombre que suene a marca competiría con la de nuestro propio
cliente en su propia caja. Tiene que ser un sustantivo, caber en el lanzador sin
truncarse y aceptar el posesivo del ISP sin forzarlo: «la Palomera de
TotalPlay».

**Palco se cayó porque estaba tomado**, y eso se comprobó contra el buscador de
cada tienda, no por búsqueda web: en Play México hay `RTP Palco`, `Palco 90` y
`Palco – Control de Acceso`, y en la App Store cinco más. Peor todavía, **en
México «palco» significa palco de estadio**: las dos apps mexicanas que salen
son de renta de palcos. Cayeron por lo mismo `Platea` (`PlateaTV`), `Butaca`
(`Butaca TV`, que además está en Roku y Fire TV), `Tramoya`, `Atalaya`,
`Sintonía`, `Cartelera` y `Zapeo` — ésta con un `Zapeo – Reproductor IPTV`
encima, que es nuestra categoría exacta.

**Palomera está limpia en Play México y en la App Store México**, verificado
contra el buscador de las dos. Y como marca es lo contrario de un nombre
descriptivo: arbitraria para un servicio de televisión, que es la clase más
fácil de registrar y de defender.

**Lo que sigue sin verificar, y hay que verificar:** IMPI clases 38 y 41, el
título en la Play Console, y Samsung, LG y Roku — estas tres no tienen buscador
público al que se pueda llegar desde aquí, así que se miran a mano. Una
búsqueda en tiendas **no es una búsqueda de marcas**.

**Nunca se añade «Player» ni ningún apellido genérico.** `‹Marca› Player` es la
firma de la categoría de reproductores IPTV en Play —diez de los trece primeros
resultados se llaman así—, no aporta nada registrable porque es genérico, y
pone la app en la estantería que un revisor de Google examina buscando señales
sin licencia. El descriptor va en el título de la ficha, no en el nombre.

**El `applicationId` es `mx.kataliziador.palomera`, y es lo único irreversible
de todo el proyecto.** Play lo fija en el primer envío. Veníamos arrastrando
`org.jellyfin.androidtv`, que es el paquete del upstream y ya está publicado por
el proyecto Jellyfin: con él el envío se rechaza y la app choca con la Jellyfin
de verdad en la misma caja.

El `namespace` de Gradle **sigue siendo `org.jellyfin.androidtv`** y no se toca:
es el paquete Kotlin de ~2.000 archivos, sólo existe en tiempo de compilación y
renombrarlo haría ingobernable el rebase contra upstream (§4) sin que nadie
llegue a verlo. Lo que se publica es el `applicationId`.

**El nombre visible se puede cambiar; el paquete no** — pero sólo hasta el
primer envío, y por eso el cambio del 27-oct se hizo entero: `applicationId`,
`app_name` y el nombre del artefacto a la vez. El id de paquete es **público**,
va en la URL de la ficha, y dejarlo diciendo `palco` habría sido dejar dentro
la palabra de otro para siempre.

**El dibujo se rehízo el mismo día.** El símbolo es una palomera: el cubo
troncocónico con su doblez y el montón de palomitas asomando. Dos detalles que
costaron seis variantes y que conviene no deshacer: **sin el doblez del borde
la silueta se lee como una magdalena**, y **si los valles entre los bultos de
arriba bajan hasta el borde del cubo, sale una corona** — tienen que solaparse
entre sí. La palabra sigue construida con círculos y rectángulos, con una
excepción: la `e` lleva bola de 11.5 y barra de 7 porque con el radio 10 y el
trazo 9 del resto su ojo mide una unidad y se cierra.

### La primera pantalla pide un código, no manda a instalarse Jellyfin

Cambiado el 27-oct. Lo que el upstream enseñaba al estrenar una caja era
*«1. Abra la aplicación Jellyfin en su teléfono o navegador e inicie sesión con
su cuenta»*. Eso nombra a Jellyfin como el sitio al que el abonado tiene que
ir —lo que §8 no permite— y además describe algo que ningún abonado va a
hacer: no tiene esa app, no sabe que tiene una cuenta y está estrenando una
caja, no iniciando sesión.

Ahora dice **llama a tu proveedor, dile que quieres activar este aparato,
dale este código**. Quien autoriza el código es el proveedor desde el panel de
abonados (`/home/proyectos/panel-abonados`), que es el único sitio donde se
puede hacer sin meter la caja como administrador — el panel web de Jellyfin no
expone el `userId` de `POST /QuickConnect/Authorize`, así que autorizar desde
ahí entrega la caja con permisos de administrador.

**El botón «Usar contraseña» no se quita.** Mientras un site no tenga el panel
instalado, es el único camino de alta que existe, y es también por donde entra
el revisor de Google (`PLAY.md` §6). Lo mismo vale para el título compartido de
esa pantalla, que pasó de «Por favor inicie sesión» a «Activa tu televisión»:
el abonado no está iniciando sesión, está estrenando un aparato.

### Lo que sigue siendo obligatorio

**La app no usa el nombre ni el logo de Jellyfin.** La pantalla de información
incluye "no afiliado al proyecto Jellyfin" junto con los avisos de licencia
GPL-2.0 (fork) y LGPL-2.1 (libVLC, **puesto el 08-oct con M6**). Con una sola app esto es
**una pantalla**, no N.

### El contenido es del ISP, y eso se dice en tres sitios

**Decidido el 29-oct, a petición de Edgar.** Una sola APK sirve a varios ISPs
y lo que se ve en ella es de cada uno: nosotros no lo producimos, no lo
elegimos y no tenemos sus derechos. Eso tiene que estar escrito donde se lea,
y está en tres sitios porque cada uno sirve a alguien distinto:

| dónde | para quién |
|---|---|
| fila «De quién es el contenido» en Información (`livetv_legal_content`) | el abonado, y viaja con cada instalación para siempre |
| descripción completa y notas al revisor (`FICHA.md` §3 y §4) | quien revisa el envío en Google |
| <https://kataliziador.github.io/palomera/> | cualquiera que llegue de fuera |

**Y lo que un aviso no hace:** transferir la responsabilidad. Describe el
acuerdo, no lo crea. Lo que protege de verdad es la cláusula del contrato con
cada ISP en la que él declara tener los derechos de lo que emite y responde
por ello. El aviso es necesario —es lo que un revisor de una app de televisión
busca, y es lo que le dice al abonado a quién reclamar— y **no es suficiente**.
Queda escrito aquí para que nadie confunda una cosa con la otra.

**Lo que sí sigue diciendo Jellyfin, y debe seguir diciéndolo:** todo lo que
habla del **servidor** del ISP —«este servidor usa Jellyfin %1$s», «abra
Jellyfin en un navegador para terminar la configuración», el cuerpo del informe
de perfil de dispositivo, que describe lo que ese servidor va a recibir—. §8
prohíbe usar el nombre **como marca nuestra**, no nombrar el software que el
abonado tiene enfrente. Cambiarlo haría los mensajes de error inservibles para
quien instala el site.

**Y esto se comprueba solo, porque la primera vez no bastó con escribirlo.**
Las cadenas se corrigieron en `values/`, que es el idioma por defecto, y las
**cuarenta traducciones del upstream seguían diciendo Jellyfin**. En una caja
mexicana manda `values-es-rMX`, así que la primera pantalla de toda
instalación decía «¡Bienvenido a Jellyfin!» — en el único mercado donde se
publica. Se vio el 29-oct poniendo el emulador en es-MX; en inglés la misma
pantalla decía «Te damos la bienvenida a Palomera», que es lo que había
tranquilizado a todo el mundo.

La comprobación `f)` de `herramientas/comprobar.py` lo cierra sin lista que
mantener: **si `values/` ya no dice Jellyfin para una clave, ningún idioma
puede decirlo**. Lo que nombra al servidor del ISP lo dice también `values/`,
así que queda fuera por construcción. Importa sobre todo después de un rebase,
que es cuando el upstream vuelve a traer sus traducciones.

**Y la `f)` tenía dos rendijas, que la `g)` cierra desde el 30-oct.** Su regla
—«si `values/` ya no lo dice, ningún idioma puede decirlo»— deja fuera por
construcción lo que dice `values/` mismo y lo que no es una cadena. Las dos se
usaron: el subtítulo de la pantalla de acceso caía a un `?: "Jellyfin"`
escrito a mano en Kotlin y el nombre de un servidor sin nombre se guardaba
como «Jellyfin Server», y las seis comprobaciones salían en verde las dos
veces. **Los dos defectos los encontró una captura de pantalla, no el
comprobador**, que es el argumento de `PLAY.md` §7 otra vez: publicar —o
mirar— es un instrumento de medida.

La `g)` barre los literales con `Jellyfin` de `app/`, `livetv/` y
`app/build.gradle.kts`, y las cadenas de `values/` **que alguien usa**, contra
una lista en la que cada excepción lleva escrito **de quién habla**. Las
cadenas huérfanas pasan a propósito —hay dos, y borrarlas agrandaría el diff
contra upstream sin que nadie las vea—, pero si un rebase las vuelve a
enganchar, salta.

### La app se presenta al servidor como «Palomera»

Corregido el 27-oct. Decía **«Jellyfin Android TV»**, que es el caso contrario
al párrafo de arriba: ahí el nombre no describe el software del ISP, somos
nosotros llamándonos Jellyfin. Y no es una cadena escondida: es lo que el
servidor guarda por dispositivo y enseña en su lista de sesiones, o sea **lo
primero que el panel de abonados le muestra al operador** al confirmar un alta
(`DISENO.md` §6.2). Un operador que ve «Jellyfin Android TV» no sabe si lo que
acaba de entrar es la caja que vendimos o el teléfono del abonado.

El valor es `BuildConfig.CLIENT_NAME`, y **es «Palomera», no la marca del ISP**.
Identifica el aparato, no al proveedor: las ranuras de marca de arriba visten la
app por dentro, pero quien pregunta «qué cliente es esta sesión» necesita saber
que es nuestra app. Por eso tampoco se traduce y no cambia en caliente, igual
que el `applicationId`.

Los tres sitios que lo usan están en §4.7.

### Y la dirección del código vive junto al nombre, por lo mismo

**Arreglado el 29-oct.** La línea vecina de esos informes decía
`client_repository: https://github.com/jellyfin/jellyfin-androidtv` —el
upstream, no nuestro fork—, así que un informe de fallo de esta app mandaba a
quien lo leyera al repositorio equivocado. Y el aviso de licencias de la
pantalla de Información decía que el código existe sin decir dónde, que es una
oferta sin dirección y no cumple la GPL-2.0 (`PLAY.md` §5).

Las dos cosas pedían el **mismo** dato, y eran **tres** sitios a mano: justo la
forma en que el nombre del cliente acabó mal durante un mes. Así que la
dirección vive donde vive el nombre, en
**`BuildConfig.CLIENT_REPOSITORY`** (`app/build.gradle.kts`), y los tres la
leen de ahí. `livetv_legal_licenses` pasa a llevar un `%1$s` que rellena
`about.kt`. Si el repositorio se mueve, se cambia una línea.

El repositorio público es **`https://github.com/Kataliziador/palomera`**, y
está bajo una organización y no bajo una cuenta personal por una razón
concreta: la oferta escrita de la GPL-2.0 tiene que seguir siendo válida
**tres años** por cada binario distribuido, y esa dirección queda impresa
dentro de cada APK instalado en una caja que nadie va a actualizar a mano. Una
organización sobrevive a que una persona se vaya.

### Datos de abonados: dos capas, y no se mezclan

Eventualmente se quiere saber quién se conecta. Para eso **no hace falta
acceso al site**: la app es nuestra y es la que se conecta. Acceso a su Jellyfin
solo haría falta para ver sesiones que no pasan por la app, o para cruzar con
su base de abonados.

Se separan desde el principio, porque mezcladas no se desenredan:

- **Diagnóstico técnico** — modelo de caja, canal, plan de reproducción,
  errores, ms al primer fotograma, rebuffers. Anónimo, necesario para operar.
- **Datos de abonado** — identidad, qué vio quién y cuándo. Es dato personal,
  cae bajo la LFPDPPP, y como el editor somos nosotros, la responsabilidad de
  declararlo en el aviso de privacidad y en el formulario de Seguridad de los
  datos de Play también es nuestra.

El primero va solo. El segundo va **detrás de un interruptor por proveedor**,
con contrato. Ver B6.

---

## 9. Entorno de pruebas

### Las direcciones no están escritas aquí

**Decisión de Edgar, 04-nov: en escritos públicos no se revela ninguna
dirección, y menos de un servidor.** Este repositorio es público, y hasta ese
día este apartado era la fuente principal de las 68 apariciones que había de
cinco máquinas — este documento, seis herramientas, cuatro pruebas y el
`build.gradle.kts`.

Una dirección de la LAN de un cliente no es un secreto criptográfico, y por eso
la regla no se escribe como si lo fuera: es que **publicada dice qué hay
montado, en qué puerto y con qué versión**, y eso no se lo debemos a nadie.
Vale lo mismo que para la dirección del segundo site (`docs/prueba-cerrada.md`
§6), solo que ahí había además contenido de terceros de por medio.

Viven en **`herramientas/entorno.local`**, que el `.gitignore` deja fuera. La
plantilla versionada es `herramientas/entorno.ejemplo`, que dice qué es cada
una. Se cargan una vez por sesión:

```bash
set -a; . herramientas/entorno.local; set +a
```

Y lo vigila `comprobar.py h)`, que falla si aparece una dirección en un archivo
versionado. No lleva escrita ninguna: busca la forma, no una lista.

- **Jellyfin (VOD):** `$PALOMERA_JELLYFIN` — usuario `test`, clave `test`
- **Canales:** `$PALOMERA_HEADEND/<stream>/index.m3u8`
- **Caja de pruebas:** Skyworth YDA "4K Google TV Box", Amlogic Cortex-A35,
  Android 11 (API 30), en `$PALOMERA_CAJA`

```bash
adb connect "$PALOMERA_CAJA"
adb -s "$PALOMERA_CAJA" install -r app-<flavor>-debug.apk
adb -s "$PALOMERA_CAJA" logcat -v time | grep -iE "livetv|ExoPlayer|MediaCodec"
```

**Gradle no lee ese archivo**: la dirección del headend que necesita la lista de
canales de arranque va en `local.properties`, con la clave `livetv.headend`.
Sin ella la lista queda vacía, que es lo que ya lleva el APK de release.

**Lo que sí se queda escrito son los ejemplos ficticios** —`192.168.1.10`,
`tv.miproveedor.mx`, y los rangos de documentación de la RFC 5737 que usan las
pruebas—. Un esquema sin ejemplos es inservible, y ninguno de ésos es la
dirección de nadie.

**Advertencia:** esta caja es el mejor caso posible (MPEG-2, MP2 y AC-3 por
hardware). No desarrolles solo contra ella. Usa el menú de degradación
descrito en `LIVETV_ENGINE.md` para simular cajas peores.

**Y es la única.** Hubo una Mecool KM9 Pro prestada entre el 12 y el 14 de
octubre —contestó tres preguntas que esta no podía y está en la bitácora—, pero
se devolvió. Así que la advertencia de arriba dejó de ser una precaución y es
la situación: **todo lo que se mida viene de un solo modelo, y eso se escribe
al afirmarlo.**

Los dos sustitutos, y lo que cada uno no cubre:

- **el menú de degradación** vale para lo que depende de las *capacidades* —qué
  decoders hay y qué declaran—, no para lo que depende del *comportamiento* del
  silicio. Que un decoder entregue mal no se simula: hay que verlo;
- **la ZTE B866V2 por Play**, que es la caja mayoritaria del cliente y solo
  instala desde la ficha pública. Es el único camino que queda a un segundo
  dato de hardware real, y por eso publicar es un instrumento de medida y no
  el final del trabajo (`PLAY.md`).

### Emulador de Android TV API 22, para lo que la caja no puede probar

```bash
/opt/android-sdk/emulator/emulator -avd api22tv -no-window -no-audio \
  -no-snapshot -no-boot-anim -gpu swiftshader_indirect -port 5558
```

Android 5.1.1, en `emulator-5558`. Existe porque **la caja de pruebas es
moderna y hay fallos que solo aparecen en las viejas** — el primero, que su
almacén de certificados no trae ninguna raíz de ISRG (pendiente 35).

Corre a velocidad casi nativa porque el contenedor tiene `/dev/kvm` expuesto
desde el Proxmox: dos líneas en `/etc/pve/lxc/103.conf` y `chmod 0666` en el
host, esto último obligatorio por ser un contenedor **no privilegiado**.

**Desactiva el teclado en pantalla antes de automatizar nada** (`adb -s
emulator-5558 shell ime disable <id>`): el de Leanback se traga ATRÁS y las
flechas, y `input text` funciona igual sin él.

---

## 10. Objetivos numéricos

| Métrica | Objetivo | Aceptable |
|---|---|---|
| Zapping p50 | < 2 s | < 3 s |
| Zapping p95 | < 3 s | < 4 s |
| Arranque al primer canal | < 4 s | < 6 s |
| Rebuffer ratio | < 0.3 % | < 1 % |
| Rebuffers por hora | < 1 | < 3 |
| Recuperación tras corte | < 8 s * | < 15 s |
| Crash-free sessions | > 99.5 % | > 99 % |
| Uptime continuo | > 48 h | > 24 h |

\* **El objetivo de < 8 s no es alcanzable hoy.** Medido: cuando la fuente
cae, Flussonic tarda ~15 s en reconstruir el playlist, y el cliente no puede
recuperarse antes que él. Queda condicionado a los pendientes 6 y 7 de
`LIVETV_LOG.md` (bajar `source_timeout` y poner el letrero de respaldo en el
headend). Mientras tanto, el objetivo real es el de la columna "Aceptable".

## Trabajo en conjunto con las demás piezas

Esta pieza es parte de un sistema: el mapa está en `Kataliziador/palomera-apps`,
`docs/sistema.md`, y las reglas completas en `docs/coordinacion.md` del mismo
repositorio.

- Al abrir la sesión corre `.claude/novedades-sistema.sh`: dice qué cambió en los
  contratos de las demás piezas y qué pedidos esperan aquí. Léelo antes de empezar
  y di si algo toca la tarea del día.
- Antes de cambiar algo que otra pieza usa (direcciones, puertos, campos, tokens,
  sesiones, formatos, códecs, errores), lee el contrato de su dueño.
- Si cambias algo que otra pieza usa: en el mismo PR actualiza el contrato de esta
  pieza y agrega arriba una fila a su sección de cambios (fecha, qué cambia, qué
  hace cada pieza). Si obliga a otra pieza a cambiar: etiqueta `rompe`, un issue
  `pedido` en cada repositorio afectado y el sí de Edgar antes de integrar.
- Si necesitas algo de otra pieza, no lo programes en su repositorio: abre un issue
  en el suyo con etiquetas `pedido` y `de:<esta pieza>`, que diga qué falta, para
  qué y cómo se comprueba.
- Para cambiar o agregar una función, empieza por `docs/cambiar-algo.md`: dónde se
  cambia cada cosa, en qué orden y qué no se puede romper en lo ya instalado.
- Al entregar, di si tocaste un contrato, qué piezas deben enterarse y si se les
  abrió issue.
