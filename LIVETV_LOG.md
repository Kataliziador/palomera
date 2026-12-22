# LIVETV_LOG.md

Bitácora del módulo `livetv`. Es la memoria del proyecto entre sesiones.

**Vía M:** una entrada al cerrar cada fase.
**Vía B:** una entrada por bloque terminado, con lo hecho y lo pendiente.

---

## Plantilla

```
### [M-N | B-N] Título corto — AAAA-MM-DD

**Síntoma:** qué se observaba, en qué canal, en qué caja.
**Hipótesis:** por qué se creía que pasaba.
**Cambio:** qué se tocó, en qué archivos, detrás de qué toggle.
**Prueba:** cómo lo verificó Edgar (vía M) o cómo se validó (vía B).
**Resultado:** el número o la observación concreta.
**Estado:** cerrada | abierta | descartada
```

---

## Decisiones previas al desarrollo

### Caracterización de canales — 2026-09-20

Cinco canales medidos con `scan-canales.sh`. GOP entre 1.07 y 1.50 s. AUDs e
IDR presentes en todos los H.264.

> **Corregida el 2026-09-22.** Los conteos de esta entrada eran de cinco
> canales y son seis, y el de anamórficos estaba mal de origen. Cifras
> correctas: **cinco H.264 + AAC y uno MPEG-2 + MP2; cuatro entrelazados; dos
> anamórficos; dos con doble pista de audio.**

Detalle completo en `CHANNELS.md`. **Estado:** cerrada, con la corrección.

### Segmentación HLS a 2 s — 2026-09-21

Los segmentos medían 5.3 a 6.5 s. Medido el GOP: entre 1.07 y 1.50 s, o sea
era configuración, no límite del satélite. Se puso `segment_duration 2` y
`segment_count 6` en los cinco streams.

Resultado: segmentos de 2.0 a 3.0 s, latencia estimada de ~16 s a ~8 s,
zapping estimado de 3-6 s a 2-3 s. Sin transcodificar. **Estado:** cerrada.

### Transporte Astra → Flussonic a HTTP — 2026-09-21

El tramo interno iba por UDP: cualquier pérdida en la red local se convertía
en macrobloques aunque el satélite llegara limpio. Cambiado a `tshttp://`.

Consecuencia para diagnóstico: en canales de Astra, todo error de continuidad
viene del satélite o del descrambling, no de la red interna. TotalPlay sigue
en multicast porque no hay alternativa. **Estado:** cerrada.

### Reproducir los canales tal cual llegan — 2026-09-22

El headend no transcodifica video. El motor se desarrolla para la señal como
se recibe. Canales de referencia: 77W y 70W.

**Excepción permitida:** convertir el códec de **audio** en Flussonic (MP2 →
AAC) es una opción disponible, porque cuesta muy poca CPU y no toca el video.
No es el camino por defecto.

**Escala:** el lineup de producción tendrá ~120 canales, la mayoría de 77W
entre HD y SD. Probablemente varios más con MPEG-2 + MP2.

**Prioridad declarada por el cliente:** primero el motor y que la app funcione
completa (películas y series como Jellyfin, más una sección LiveTV nueva con
diseño propio). El EPG se deja para las fases finales.

**Riesgo aceptado:** en cajas sin desentrelazado por hardware, los canales
1080i pueden mostrar peine si el shader GPU no resulta viable. Se documentará
como limitación por dispositivo. **Estado:** cerrada.

### Toolchain fijado — 2026-09-22

Base del fork: **`jellyfin-androidtv` v0.19.10**, commit `984181a`, marcado
`upstream-base`. Se eligió el último tag **estable**; `v0.20.0-beta.2` existe
pero la regla 11 pide versiones fijas y estables.

| | Versión |
|---|---|
| Gradle (wrapper) | 9.1.0 |
| Android Gradle Plugin | 8.11.1 |
| Kotlin | 2.2.21 |
| **Media3** | **1.8.0** |
| compileSdk / targetSdk | 36 |
| minSdk | 21 |
| JDK de compilación | 21.0.12 |

**Ninguna de estas versiones se toca "de paso"** (regla 11). Media3 1.8.0 es la
que el módulo `livetv` debe usar: subirla es un cambio de Modo A con su propia
validación en pantalla.

La caja de pruebas es **API 30**, muy por encima del `minSdk 21`, así que no
ejercita el piso de compatibilidad. **Estado:** cerrada.

---

### Inventario de la caja de pruebas — 2026-09-22

Skyworth YDA, Amlogic Cortex-A35, Android 11, en `$PALOMERA_CAJA`.
MPEG-2, MP2 y AC-3 por hardware; driver de desentrelazado presente.

Es el **mejor caso posible**, así que el menú de degradación de la fase M1 es
obligatorio para ejercitar los caminos de respaldo. **Estado:** cerrada.

### Arquitectura de decisión en cascada — 2026-09-22

El motor decide por canal y por caja mediante una cascada, con prioridad:
override del servidor → preferencia del canal → detección propia. El servidor
sugiere, la caja verifica.

Especificación en `LIVETV_ENGINE.md`. **Estado:** cerrada.

### Dos modos de trabajo — 2026-09-22

Vía M (motor) paso a paso con validación visual de Edgar; vía B (todo lo
demás) autónoma. Frontera: si el cambio altera decodificación, red, buffers,
render o recuperación, es vía M. **Estado:** cerrada.

---

## Instrucciones de headend

Lo que queda por hacer en el headend, en orden de lo que desbloquea. Flussonic
**Streamer 24.03**.

> **Revisado dos veces el 11-oct.** Pedía dos cosas ya hechas —la
> normalización a AAC (pendiente 18, 26-sep) y el letrero de respaldo
> (pendiente 7, 01-oct)— y no nombraba dos que faltaban, el 36 y el 11. Al
> ponerse a redactar el 36 resultó que **tampoco era de headend**: se arregla
> con un parámetro en la URL del generador y está cerrado el mismo día. Quedan
> tres, y ninguna es la que llevaba una semana encabezando la lista. Al
> desplegar y leer `/health` apareció una cuarta que el servicio ya señalaba
> sola, así que son cuatro.

Advertencia previa: **el video nunca se transcodifica** (`CLAUDE.md` §2). En
cualquier pantalla de transcoder, el video va en **Copy**. Si se toca el video,
se rompe el principio rector del proyecto.

### 1. Bajar `source_timeout` a ~10 s — gatea el objetivo de recuperación

Pendiente **6**. Es lo único de esta lista que desbloquea un número de
`CLAUDE.md` §10: medido, cuando la fuente cae Flussonic tarda **~15 s** en
reconstruir el playlist, y el cliente no puede recuperarse antes que él. Por eso
el objetivo de < 8 s está hoy declarado inalcanzable en el propio documento.

```
stream <nombre> {
  source_timeout 10;
}
```

Con HTTP, Astra mantiene la conexión abierta sin datos, así que sin este valor
Flussonic no se entera de que la fuente se fue hasta que agota el suyo.

*Verificación:* detengo un stream desde la interfaz y cronometro la
reconstrucción, igual que se midió el 22-sep. Avísame y lo mido en cinco
minutos.

### 2. `segment_count` en los tres canales que el servicio ya señala

Descubierto el 11-oct leyendo `http://<site>:8097/health`, que lo dice solo:

```
canal 4  (once)       SE VA A CORTAR: «oncesd» sirve 4 segmentos de 5,6 s (ventana 22 s)
canal 10 (espn)       SE VA A CORTAR: «espnsur1abr» sirve 4 de 5,3 s (ventana 21 s)
canal 12 (canal22sd)  SE VA A CORTAR: «canal22sd» sirve 4 de 5,6 s (ventana 22 s)
```

Son los que no llevan `segment_count` propio. Con una ventana de 21-22 s el
contrato no deja pasar de ~11 s de retraso al directo, y el reproductor necesita
unos tres segmentos de margen: con segmentos de 5,6 s eso no cabe en media
ventana. `segment_duration 2` y `segment_count 12`, como los que van bien.

**El panel de salud del propio servicio es la lista de tareas**, y conviene
mirarlo antes que esta hoja: él sabe lo que Flussonic entrega ahora mismo y esta
hoja no.

### 3. `estrellashd-mp4`: el audio desaparece y vuelve

Pendiente **11**, y arrastra el **12**. Revisar errores PES en Astra. Importa
más de lo que parece porque es el caso real que destapó que ExoPlayer tolera
mal un cambio en el número de pistas a mitad de stream.

*Verificación:* un remojo del canal con el contador de pistas en el log.

### 4. Pasar `a093` por Flussonic — añade un canal de prueba

Pendiente **9**. Es el único SD H.264 satelital y probablemente viene
entrelazado, así que aporta un caso que los seis actuales no tienen. Mismos
ajustes que el resto: `segment_duration 2` y `segment_count 12`.

*Verificación:* lo caracterizo y lo añado a `CHANNELS.md`.

### 5. `EXT-X-SERVER-CONTROL` con `HOLD-BACK` — enciende el pendiente 74 sin tocar la app

**Añadida el 12-oct, y es la que más barata sale de las cinco.** Medido contra
el playlist real de `mileniosd`:

```
#EXTM3U
#EXT-X-TARGETDURATION:3
#EXT-X-VERSION:3        ← no hay EXT-X-SERVER-CONTROL, no hay HOLD-BACK
#EXT-X-MEDIA-SEQUENCE:27531
```

`HlsMediaSource.updateLiveConfiguration` apaga la corrección de offset por
velocidad cuando el `MediaItem` no trae velocidades **y** el playlist no trae
`HOLD-BACK`. Se cumplen las dos, así que `minPlaybackSpeed = maxPlaybackSpeed =
1f`, y `DefaultLivePlaybackSpeedControl.setLiveConfiguration` responde a eso
poniendo el objetivo en `C.TIME_UNSET`: **`getAdjustedPlaybackSpeed` devuelve
`1f` y sale, siempre**.

Consecuencia medida el 11-oct y no sospechada: `targetOffsetMs = 14000` es solo
una **sugerencia de posición inicial**. Después de cualquier salto el
reproductor se queda donde cayó, durante horas, y de ahí salen las cinco
mesetas de la entrada del 12-oct —7,0 s de buffer en una, 14,8 en otra— con la
supervivencia siguiendo a la meseta.

Con `HOLD-BACK` declarado, Media3 corrige solo variando la velocidad un 3 % y
el objetivo de 14 s deja de depender de la suerte del último salto. **No cuesta
ni un corte y no toca el vídeo.** Lo contrario de lo que hace hoy el cliente,
que paga un corte por cada corrección.

*Verificación:* el playlist trae la línea; y en una sesión larga las mesetas de
`directoS` convergen al objetivo en vez de quedarse donde cayó el último salto.

**Revisado el 30-oct, y hay un atajo que casi funciona.** El headend **ya
emite `EXT-X-SERVER-CONTROL`** — pero sólo en el endpoint **LL-HLS**
(`index.ll.m3u8`), y con `PART-HOLD-BACK=1.5`, no con `HOLD-BACK`:

```
#EXT-X-TARGETDURATION:6
#EXT-X-VERSION:6
#EXT-X-SERVER-CONTROL:CAN-BLOCK-RELOAD=YES,PART-HOLD-BACK=1.5
#EXT-X-PART-INF:PART-TARGET=0.44
```

**Eso bastaría para encender la corrección**, y no es una suposición: leído en
`HlsMediaSource.java` de Media3 1.8.0, `disableSpeedAdjustment` exige que estén
**las cuatro** sin definir —`minPlaybackSpeed`, `maxPlaybackSpeed`,
`holdBackUs` **y** `partHoldBackUs`— (líneas 712-715). Con `PART-HOLD-BACK`
declarado deja de cumplirse. Y el 1,5 s **no se adoptaría como objetivo**:
`targetOffsetMs` del `MediaItem` tiene precedencia (línea 608), así que
seguiríamos en los 14 s de siempre y sólo ganaríamos la corrección por
velocidad. Sería el pendiente 74 resuelto **cambiando una URL en el generador**,
igual que pasó con el 36.

**Y no se puede, porque LL-HLS no sirve el vídeo MPEG-2.** Medido el 30-oct
sobre los tres canales que el headend tiene vivos:

| canal | vídeo | `tracks-v1/index.ll.m3u8` | `tracks-v1a1/mono.m3u8` |
|---|---|---|---|
| `test-sat77w-estrellassd-mp2v` | **mpeg2video** | **000, 0 bytes** | 200 |
| `test-sat70w-discoveryhd-mp4` | h264 | 200, 2 223 B | 200 |
| `mileniosd` | h264 | 200, 2 035 B | 200 |

LL-HLS empaqueta en CMAF, y CMAF no lleva MPEG-2. **La trampa es que el master
sí lo anuncia**: `index.ll.m3u8` del canal MPEG-2 devuelve 200 con su
`EXT-X-STREAM-INF`, y lo que está muerto es el playlist de la pista de vídeo.
Un lineup servido por ahí se vería bien en los canales H.264 y dejaría sin
imagen justo a los MPEG-2 —que son para los que existe todo el respaldo de
libVLC—. Es la forma de fallo silenciosa contra la que avisa §2.

**Una muestra por clase de códec**: este headend tiene **un solo** canal MPEG-2,
así que la fila de arriba es `n=1` para esa columna. El mecanismo —CMAF no
transporta MPEG-2— explica el resultado y es de manual, pero la medida es una.

**Conclusión: la instrucción 5 sigue en pie tal cual**, y hay que pedir
`HOLD-BACK` en el playlist **TS**, no en el LL. Dato para la ventana de
mantenimiento: **buscada la directiva en la documentación de Flussonic el
30-oct y no aparece** —ni `hold_back` ni nada que emita `EXT-X-SERVER-CONTROL`
sobre HLS-TS—, sólo los parámetros de LL-HLS (`segment_duration`,
`segment_count`, `chunk_duration`). Puede que haga falta abrir un ticket con
Flussonic antes de la ventana, en vez de descubrirlo dentro de ella.

---

### Ya hechos, para no volver a pedirlos

| | qué | cerrado |
|---|---|---|
| 18 | MP2 → AAC en todos los canales del lineup | 26-sep, verificado: los seis entregan `aac 48000 Hz 2ch` |
| 7 | letrero «sin señal» como fuente de respaldo | 01-oct, Edgar cortó la señal y entró el letrero |
| 36 | el audio duplicado de HBO y Discovery | 11-oct, y **no era de headend**: `?separate_audio=true` en la URL del generador |

La trampa del letrero, que costó un rato: en `backup <ubicación>/<archivo>` el
prefijo es el **nombre de la ubicación VOD**, no una carpeta, y hay que
declararla.

---

## Pendientes conocidos

| # | Tema | Vía / fase | Notas |
|---|---|---|---|
| 1 | ~~¿Desentrelaza el VPU?~~ | — | **cerrado 26-sep con evidencia por contraste:** el único canal progresivo del conjunto (Béisbol, 720p) presenta **1:1** a 29.97, y los dos entrelazados presentan **al doble** (Estrellas SD 480i → 59.94, HBO HD 1080i → 45–52). Un decodificador que no desentrelazara daría un cuadro por cuadro codificado en los tres casos. Queda aparte la **validación visual** de la calidad del desentrelazado, que sigue siendo de M5 y de Edgar |
| 2 | ~~Confirmar ABI de la caja~~ | — | **cerrado 22-sep: `armeabi-v7a,armeabi`. Solo 32 bits, sin `arm64-v8a`.** Confirma lo que sugería `/proc/cpuinfo`. `armeabi-v7a` es obligatorio en el AAB o la caja de pruebas no instala; `arm64-v8a` también, porque Play lo exige a toda app con código nativo |
| 3 | ~~Decidir si el audio MP2 se convierte a AAC~~ | — | **cerrado 22-sep: sí, y elevado a política.** Ver entrada abajo |
| 4 | Inventario de códecs de la ZTE B866V2 | M1 | la caja mayoritaria del cliente, aún sin medir |
| ~~5~~ | ~~Flags de extractor en Amlogic~~ | — | **cerrado 07-oct: se queda la de fábrica**, `nonIDR=ON` y `AUD=off`. Lo decide un número: con `FLAG_ALLOW_NON_IDR_KEYFRAMES` apagado, `discoveryhd` tardó **6953 ms** en dar imagen contra 1966 ms con él puesto. `FLAG_DETECT_ACCESS_UNITS` no mejora nada medible |
| 6 | Bajar `source_timeout` de Flussonic a ~10 s | headend | con HTTP, Astra mantiene la conexión abierta sin datos |
| 7 | ~~Letrero de «sin señal» como fuente de respaldo~~ | — | **cerrado 01-oct: funcionando.** Edgar corta la señal y entra el letrero. La trampa que costó el rato: en `backup <ubicación>/<archivo>`, el prefijo es el **nombre de la ubicación VOD**, no una carpeta, y hay que declararla aparte (`vod fallback { storage … }`). Un nombre que no casa da `enoent`. Ver `headend/letreros/README.md` |
| 8 | Confirmar si `a095` es el mismo canal que `discoveryhd-70w` | M1 | mismos datos técnicos |
| 9 | Pasar `a093` (SD H.264 70W) por Flussonic | headend | único SD H.264 satelital, probablemente entrelazado |
| 10 | ~~Caracterizar `test-sat70w-hbohd-mp4`~~ | M1 | **cerrado**: h264 1080i `bb`, AAC |
| 11 | **`estrellashd-mp4`: pista de audio intermitente** | headend | desaparece y vuelve; revisar errores PES en Astra. Pierde la etiqueta M7 al cerrarse la fase el 19-oct; el lado cliente de esto es el pendiente 12 |
| 12 | Sobrevivir a cambios en el número de pistas a mitad de stream | propia (salió de M7 el 19-oct) | ExoPlayer lo tolera mal; caso real en `estrellashd-mp4`. **Intentado el 19-oct y sin medir:** el montaje falló cuatro veces fingiendo el fallo que buscaba, y el control lo delató las cuatro. Lo que queda escrito para el quinto intento: la vía que funciona es la de los canales 901 y 903 —segmentos escritos por ffmpeg en tiempo real, 0 y 7 rebuffers— y no un playlist cosido a mano. Y el cambio hay que probarlo **sin** `EXT-X-DISCONTINUITY`, que es el caso feo; con él anunciado no se vio efecto |
| 13 | ~~Aceptar `spa`, `esp`, `esl` y `es` como español~~ | — | **cerrado 02-oct con M3.** `ChannelProfile.normalizarIdioma` acepta `spa esp esl es spanish castellano`. Verificado en la caja: `estrellashd` entrega la etiqueta cruda `esl` y el motor la expone como `audio.pistas idiomas=[spa]` |
| 14 | ~~Recapturar la muestra de `estrellashd-mp4`~~ | — | **cerrado 26-sep: la contradicción era falsa.** 60000/1001 y 30000/1001 eran los dos valores nominales del contenedor. Medido sobre 12 s del canal en vivo: 286 imágenes **progresivas** en 11.912 s (23.976 fps) con `repeat_pict` alternando 1,0,1,0 sin excepción → **cine con pulldown 3:2 señalizado**. Ver `CHANNELS.md` §3.quinquies |
| 15 | Instalar tsduck y tomar línea base de errores CC con buen clima | instrumentación | no está en los repos de Ubuntu, bajar el .deb. Pierde la etiqueta M7 al cerrarse la fase el 19-oct: no bloqueaba el cierre y sigue siendo útil |
| ~~22~~ | ~~**`hbohd` transporta cine 23.976 con cadencia 3:2**~~ | — | microcortes que Edgar ve y los contadores no. Medido: 358 intervalos de 50 ms alternando con 357 de 33 ms, frente a 894 uniformes de 33 en `discoveryhd`. Descartado `FLAG_DETECT_ACCESS_UNITS`. Ver `CHANNELS.md` §3.quater | **Cerrado 08-oct con el 24**: es el mismo fenómeno visto desde el canal. Validado en pantalla, se acepta |
| ~~16~~ | ~~**Validar desentrelazado con los dos tipos de codificación**~~ | — | **revisar:** se justificaba en que `hbohd` era `bb`, y medido es `tt`. Ya no hay canal con orden invertido en el conjunto | `discoveryhd-70w` por frames, `hbohd-70w` por campos. Estos dos bastan: cubren las cuatro combinaciones sin depender de `estrellashd`, que está en disputa (#14) | **Cerrado 08-oct, validado por Edgar: «no hay peines en ninguno, la imagen se ve bien».** Cubiertas las dos codificaciones y las dos resoluciones con `discoveryhd` (1080i H.264) y `hbohd` (1080i H.264 + cine). El orden de campo invertido no se pudo cubrir porque **no existe** en el conjunto: la premisa de que `hbohd` era `bb` resultó falsa al medirlo. `estrellassd` queda fuera por el 55 |
| 17 | ~~Subir `segment_count` de 6 a 12~~ | — | **cerrado 23-sep: hecho.** Ventana medida de 29–36 s en todos los canales. Antes:| ventana DVR medida de 13.88 s en `hbohd` contra `targetOffsetMs` de 12000: 1.9 s de margen. Sin costo de CPU ni de latencia |
| 18 | ~~Aplicar MP2 → AAC a los canales MP2 del lineup~~ | — | **cerrado 26-sep: hecho y verificado.** Los seis canales entregan `aac 48000 Hz 2ch`, incluido `estrellassd-mp2v`, que era el único MP2. Con ello el módulo no necesita decoder de MP2 en ninguna caja |
| 19 | ~~El fork base trae `media3-ffmpeg-decoder` (GPL-3.0)~~ | — | **cerrado 22-sep: retirado.** Ver entrada abajo |
| ~~21~~ | ~~**Emitir `EXT-X-SERVER-CONTROL` con `HOLD-BACK` en Flussonic**~~ | — | **cerrado 06-oct: no procede, la premisa era falsa.** `HOLD-BACK` **no puede valer menos que `3 × TARGETDURATION`** (RFC 8216bis), que es exactamente el suelo que ya hay sin la etiqueta: emitirla no baja nada. Lo que fija el suelo es `TARGETDURATION`, y ese lo decide el GOP de la fuente, que no se puede acortar sin transcodificar vídeo (§2). La acción real pasa al generador: que calcule `targetOffsetMs` desde el `TARGETDURATION` de cada canal |
| ~~20~~ | ~~Traer `scan-canales.sh` al repositorio~~ | — | **cerrado 05-oct:** en `herramientas/`, que no se compila ni viaja en el APK (§4.7). Al traerlo se corrigieron dos desfases que lo habrían hecho medir mal: apuntaba a `mono.m3u8` en vez de al master, y su cabecera seguía recomendando decoders de MP2 nativos. Su salida se ignora en git |
| 23 | ~~`tunneled` deja sin imagen a los canales probados~~ | — | **RETIRADO 30-sep: era falso.** Salía de dos instrumentos que en modo tunneled **no ven nada**: el decodificador escribe directo al hardware de pantalla, así que ni `setVideoFrameMetadataListener` ni `SurfaceFlinger --latency` reciben fotogramas. Edgar miró `estrellassd` con tunneled activo y **se ve bien**. En ese modo solo valen los ojos |
| ~~34~~ | ~~**`mono.m3u8` solo expone una pista de audio a Media3**~~ | — | **cerrado 02-oct: se pasa a `index.m3u8`.** Decisión de Edgar, con un argumento que faltaba: en algunos satélites la etiqueta de idioma miente, así que ver la segunda pista no es un extra sino el único remedio del abonado |
| ~~37~~ | ~~**El modo tunneled falla una aserción de Media3 al cambiar de canal**~~ | — | `ERROR_CODE_FAILED_RUNTIME_CHECK` en `MediaCodecVideoRenderer.onEnabled`, la aserción del tunneling. **Medido el 07-oct durante M4: 16 fallos en 20 sintonizaciones, un 80 %** —muy por encima del 5–30 % que se había estimado antes, y casi uno por cambio de canal—. Sigue recuperándose: 19 de 20 dieron imagen, y la que no fue un canal caído en origen. **Y el 08-oct salió el otro lado de la balanza, que cambia la pregunta:** apagar el tunneled no sale gratis. En `hbohd`, 1,6 min sin tunneled dieron **15 rebuffers** —uno cada 4 s—, el offset trepó de 10,7 a 20,7 s, saltó la vuelta al borde y se perdieron 74 fotogramas; la misma caja con tunneled puesto, 5,6 min con **1 rebuffer** y el offset clavado en 10,8. Ni red ni CPU: 77 Mbps de media para un canal de 4 Mbps, CPU al 9 %, cero reintentos. Así que la decisión ya no es «¿molesta el fallo del tunneled?» sino «¿molesta más que un canal que se corta cada cuatro segundos?». Antes se midió entre el 5 % y el 30 % de los zapeos; **0 de 18 con tunneled apagado**. Siempre se recupera y el canal acaba reproduciendo. La pantalla ya no miente sobre la causa; la causa raíz es Modo A y toca la función más dependiente del fabricante de toda la pila | **Cerrado 08-oct: el tunneled se queda, activo de fábrica.** La decisión la zanjó medir el otro platillo — 20,4 min con tunneled dieron **0 rebuffers** y 1,6 min sin él dieron **15**, con el offset trepando a 20,7 s hasta disparar la vuelta al borde. El fallo de la aserción cuesta un tropiezo al zapear; apagarlo cuesta el canal. El interruptor se queda para excluir modelos por `deviceOverrides` |
| ~~36~~ | ~~**El master duplica el audio 1: la variante lo lleva multiplexado y además lo declara como rendition**~~ | — | **cerrado el 11-oct, y no era trabajo de headend.** HBO y Discovery ofrecían «Español, Español, Inglés» porque Flussonic declara los audios como renditions `EXT-X-MEDIA` **y además** apunta la variante a `tracks-v1a1`, que los lleva multiplexados. Se arregla con **un parámetro en la URL que publica el generador**, igual que el filtro de ABR: `?separate_audio=true`. Medido con `ffprobe` sobre los masters reales: **3 pistas de audio sin él, 2 con él**, y `tracks-v1/mono.m3u8` entrega solo vídeo. Antes de dar con el parámetro se probaron cuatro formas de `filter=tracks` y ninguna sirve —pedir `v1a1a2` sigue apuntando a la variante multiplexada y pedir `v1` deja el canal sin audio—. Implementado en `servidor-canales@8cfe89f`, solo cuando el stream tiene más de un audio: con uno no arregla nada y cuesta una conexión más. **Lo que conviene recordar es que llevaba una semana en la lista de headend sin ser de headend**, y que lo que lo destapó fue leer el master en vez de la tabla de pendientes. **Desplegado en el site de pruebas el 14-oct** —`estado: ok, canales: 12`—, medido en la caja `audio.pistas cuantas=2 idiomas=[spa, eng]`, y **validado en pantalla por Edgar ese mismo día**: el menú de HBO ofrece dos pistas |
| ~~35~~ | ~~**Cajas con Android < 7.1.1 no validan el certificado del registro**~~ | — | **cerrado 05-oct, medido en un emulador de API 22.** `RegistryTrust` empaqueta ISRG Root X1, X2, YR e YE y las usa **solo** para el registro. Sin el arreglo: `CertPathValidatorException: Trust anchor for certification path not found`. Con él: `registro.respuesta autorizado=true` |
| ~~33~~ | ~~**`defaultChannel` se interpreta pero ningún camino lo usa**~~ | — | **cerrado 02-oct** con la memoria del último canal: decide el foco de la guía cuando la caja no tiene historia |
| ~~32~~ | ~~**El aviso del operador se interpreta pero no se dibuja**~~ | — | **cerrado 02-oct:** se dibuja bajo la marca, en la sección y no sobre el vídeo |
| ~~31~~ | ~~**La fila de inicio depende de un permiso de Jellyfin**~~ | — | **cerrado 03-oct:** `HomeSectionType.LIVE_TV` ya no se condiciona a `enableLiveTvAccess`. Ese permiso es del Jellyfin del ISP y habla de *su* LiveTV. **La caja de pruebas no lo demuestra** —su usuario tiene el permiso—, pero el cambio solo quita una condición: lo que antes salía sigue saliendo |
| ~~30~~ | ~~**El límite de 2 MB del `config.json` solo mira la longitud declarada**~~ | — | **cerrado 02-oct:** la lectura va acotada y falla en vez de truncar. Probado con una respuesta troceada de 3 MB | una respuesta troceada, sin `Content-Length`, se salta la comprobación y se lee entera en memoria. Con un servicio propio en LAN el riesgo es bajo, pero el límite no es el que dice ser |
| ~~29~~ | ~~**`audioDefault` se interpreta pero no se aplica**~~ | — | **cerrado 02-oct, validado por Edgar.** Activo de fábrica. La normalización es nuestra, no de Media3: `esl` no es código ISO y Media3 no lo casaría con `spa` |
| ~~28~~ | ~~**`logoUrl` se interpreta pero no se dibuja**~~ | — | **cerrado 02-oct** en la barra, con respaldo a iniciales cuando falta o falla. ~~Queda pendiente en la guía~~ **y en las tarjetas desde el 03-oct** (`6ab994c`): la tarjeta es un mosaico con el logo y el nombre debajo. **Este renglón pedía trabajo hecho durante 17 días** y se corrige el 20-oct al leerlo: `LiveTvChannelCard.kt` llama a `LogoDeCanal` desde ese commit, con el mismo respaldo a iniciales. Nadie lo habría sabido sin abrir el archivo, que es exactamente el costo de un pendiente mal cerrado |
| ~~27~~ | ~~**El inicio sigue consultando la LiveTV vieja de Jellyfin**~~ | — | **cerrado 02-oct:** fuera la fila de «en emisión» y los tres botones de DVR que llevaban de vuelta a la sección vieja. Cero llamadas |
| ~~38~~ | ~~**La primera pantalla lleva el logo y el nombre de Jellyfin**~~ | — | **cerrado 03-oct**, y el nombre rehecho el **27-oct**: Palco estaba tomado en Play y en la App Store, así que la app es **Palomera** y el `applicationId` `mx.kataliziador.palomera`. Queda **el dibujo**, que todavía deletrea PALCO, y **comprobar el nombre en IMPI (38 y 41), Play Console, Samsung, LG y Roku** |
| ~~39~~ | ~~**De la cabecera de la sección no se puede bajar a la guía**~~ | — | **cerrado 05-oct.** Era la búsqueda de foco geométrica de Compose: los dos botones viven a la derecha de donde acaba la fila de tarjetas, así que debajo no hay nada que encontrar. `focusProperties { down = … }` en la fila de cabecera, que los hijos heredan. Medido por `uiautomator` en la caja: desde «Buscar canal» y desde «Diagnóstico», ABAJO deja el foco en la tarjeta 101 |
| ~~40~~ | ~~**`REGISTRY_URL` ya se puede fijar**~~ | — | **cerrado 04-oct:** compilada en `BuildConfig`, con override por preferencias para apuntar a un registro de pruebas |
| ~~41~~ | ~~**El `host` que se mande al registro hay que normalizarlo aquí**~~ | — | **cerrado 04-oct:** `ServiceUrl.hostDeServidor` baja a minúsculas, quita el punto final del FQDN y acepta el esquema como opcional. Seis casos nuevos en `ServiceUrlTest` |
| ~~42~~ | ~~**La caja tarda en enterarse de que un canal cayó, y al revés**~~ | — | medido en el proyecto del servidor de canales: retira de la lista un stream que no emite, y una caída de un minuto vista por una caja que arranca justo entonces deja ese canal ausente durante **un ciclo de refresco**. Con los 15 minutos de hoy ya no son días, pero hay que decidir con datos de un site si el servidor debe esperar antes de retirar un canal caído. **Ocurrió de verdad durante M4:** `estrellashd` cayó en origen, el generador dejó de publicarlo y a las 01:15 la app pasó de 10 canales a 9 (`config.interpretada canales=9`). Volvió solo cuando el stream volvió. **Cerrado el 07-oct por el otro lado: el canal ya no desaparece.** El servidor publica el stream caído con `unavailable: true` (`servidor-canales@9c13b50`) y la app lo deja en la guía con su etiqueta «sin señal». La pregunta de cuánto esperar antes de retirarlo deja de tener sentido: no se retira. El retraso de hasta 15 min sigue ahí, pero ahora solo decide cuándo cambia una etiqueta, no si el canal existe |
| ~~43~~ | ~~**`TARGET_OFFSET_SATELLITE_MS` está muerto**~~ | — | **cerrado 05-oct: retirado.** No lo usaba nadie y además el valor era malo: con la ventana de ~22 s que sirve producción, 12 s pasa del techo de media ventana. Lo que queda en `LiveTuning` es el de fábrica, con la escalera `servidor ?: canal ?: 8000` escrita al lado para que no haga falta abrir `PlanBuilder` para saber quién manda |
| ~~44~~ | ~~**`TARGET_OFFSET_MAX_WINDOW_FRACTION` dice «nunca puede pasar» y solo avisa**~~ | — | **cerrado 05-oct en su mitad de Modo B:** pasa a llamarse `TARGET_OFFSET_WINDOW_WARN_FRACTION`, y el local y la clave del registro dejan de decir «techo». El comportamiento no cambia y no tenía que cambiar: quien protege de verdad es la vuelta al borde, sobre el offset **real**. **Recortar lo pedido sigue sin hacerse y sería Modo A.** Para saber si hace falta, el instrumento ya está puesto: que un site empiece a escribir `offset.superaLaVentana` es la señal, y lo primero que diría es que el `config.json` de ese site pide un offset que su ventana no da |
| ~~45~~ | ~~**Rescate del tunneled sin imagen**~~ | — | **cerrado 05-oct, validado en pantalla por Edgar y activo de fábrica.** Medido con la simulación: `tunRescate=1`, `conImagen=7` de 7 sesiones. El interruptor del menú se queda para reproducir el comportamiento anterior |
| ~~46~~ | ~~**La pantalla de denegación no se ha visto en una tele**~~ | — | su lógica tiene nueve pruebas y el camino autorizado está medido contra el registro de producción, pero el `SeccionCerrada` no lo ha mirado nadie. Para verlo: apuntar a un registro que deniegue y usar «Olvidar la autorización guardada» del menú. **Desde el 10-oct basta un interruptor del menú** —«Fingir que el registro deniega»—, con los dos textos posibles: el genérico y el de caducada, que es el largo y el que puede desbordar. **Cerrado el 10-oct: Edgar lo miró en la tele** con los dos textos, el genérico y el largo de caducada, y los dos se ven bien. Era lo último que le faltaba a B9: su lógica ya tenía nueve comprobaciones y el camino autorizado estaba medido contra el registro de producción |
| ~~47~~ | ~~**En Android < 7.1.1 el logo de marca del registro no carga**~~ | — | **cerrado 05-oct con un cargador propio** (`LogoLoader`), tal como decía la nota: el `ImageLoader` global no se toca, porque es el del VOD. Verificado en el emulador de API 22 contra el registro de producción: `marcaOrigen=registro` y el logo **en pantalla**, sin `marca.logoSinConfianzaAmpliada` y sin error de TLS |
| ~~48~~ | ~~**Con la búsqueda abierta, ARRIBA no vuelve a la cabecera**~~ | — | **cerrado 05-oct.** No era geométrico: `BasicTextField` se queda las flechas, igual que ya pasaba con ABAJO. Al arreglarlo salió un fallo mayor —el campo actuaba sobre teclas que no se habían pulsado en él— que es lo que de verdad cerró este pendiente. Medido: el bucle cabecera ↔ campo ↔ guía funciona en los dos sentidos |
| ~~49~~ | ~~**El logo de marca del site `pruebas` es el de Jellyfin**~~ | — | **cerrado 06-oct.** Edgar subió `palco-logo.png` desde el panel. Verificado de punta a punta: el registro sirve `marca/9fe751e3e75e6dc6.png`, cuyo SHA-256 coincide con el nuestro —ni recompresión ni recorte por el camino—, y la caja dibuja el logo en vez del nombre con `marcaOrigen=registro` |
| ~~50~~ | ~~**Los modos de imagen no se ven cambiar — y el SAR no se respetaba**~~ | — | Edgar, 06-oct: recorre Ajustar / Llenar / Zoom / 4:3 / 16:9 y la imagen no varía. **Parte es por diseño y conviene no confundirla:** cinco de los seis canales se presentan 16:9 en una pantalla 16:9 —incluido `estrellashd`, que es 1440×1080 con SAR 4:3—, y ahí Ajustar, Llenar y 16:9 calculan escala 1.000, o sea lo mismo. Solo Zoom (×1.12) y 4:3 (×1.33 en Y) deberían verse, y el único canal donde los cinco difieren es `estrellassd`. Lo que falta por saber es si Zoom y 4:3 tampoco hacen nada: si el log dice escalas distintas y la pantalla no cambia, el problema es que la superficie no respeta la transformación de la vista; si dice 1.000 en todo, es el cálculo. **Diagnosticado y arreglado el 06-oct detrás de «Dimensionar la superficie», apagado de fábrica.** El log zanjó la duda: las escalas salían bien y distintas —1.333, 1.493, 1.000— y la pantalla no cambiaba, así que la transformación de la vista no llega a la superficie. Y al mirar por qué, salió lo gordo: **nadie fija el modo de escalado del códec**, así que MediaCodec estira el vídeo hasta las dimensiones de la superficie, que siempre era la pantalla entera — los dos anamórficos llevaban saliendo deformados. Ahora se dimensiona la superficie. Medido por `SurfaceFlinger`: `estrellassd` pasa de 1920×1080 a **1440×1080**. **Cerrado y activo de fábrica el 06-oct**, validado en pantalla por Edgar: `estrellassd` con sus franjas y sin deformar, `estrellashd` a pantalla completa, el resto igual que antes. **Lo único que queda sin confirmar es si `FILL` y `ZOOM` recortan limpiamente** al salirse la superficie de la pantalla; va al pendiente 51 |
| ~~51~~ | ~~**`FILL` y `ZOOM`: la superficie se sale de la pantalla**~~ | — | con la superficie dimensionada, esos dos modos la hacen mayor que la pantalla a propósito — es lo que quita las franjas. Que el recorte salga limpio no lo puede responder `SurfaceFlinger` y no se ve en `screencap`, que devuelve el búfer vacío sobre el reproductor. Los demás modos están validados; estos dos solo se han mirado de pasada. Riesgo bajo —el borde de la pantalla recorta solo— pero no medido | **Cerrado 08-oct, validado por Edgar: «llenar y zoom quitan las franjas».** El recorte sale limpio; la superficie puede exceder la pantalla sin artefactos. Nota: en un 4:3 de verdad los dos modos se parecen —`FILL` recorta el 25 % del alto y `ZOOM` el 33 %— porque `FILL` ya quita las franjas él solo. `ZOOM` gana sentido en lo contrario: un 16:9 con las barras negras incrustadas en la propia imagen, donde `FILL` no tiene nada que recortar |
| 52 | ~~**La barra de canal salía sola con cada parpadeo del reproductor**~~ | — | **cerrado 08-oct.** El efecto que la muestra estaba atado a `enVivo`, y un rebuffer corriente son tres cambios de estado seguidos: medido en `estrellassd`, `buffering → ready → playing` en **371 ms**. Invisible en pantalla, y aun así sacaba la barra encima del vídeo. Ahora la saca la pulsación, y vuelve sola solo si el canal lleva parado más de 2 s. **Pendiente de validación en pantalla** |
| ~~53~~ | ~~**`estrellassd` se publica como progresivo y es 480i**~~ | B / headend | el `config.json` del site trae `interlaced: false` para un canal medido 480i (`CHANNELS.md`). El generador lo saca de la API de Flussonic, que para MPEG-2 no lo declara. **Hoy no cambia nada** —ver 54— pero es un dato falso en el contrato, y el día que algo lo use decidirá mal. Al revés también: `estrellashd` sale `interlaced: true` y es cine progresivo con cadencia 3:2. **Dejó de no cambiar nada con M6:** es lo único que elegiría libVLC solo. **Y la premisa era peor de lo escrito aquí**, medido el 09-oct contra el headend: Flussonic no omite el dato, responde `is_progressive: true` sobre el 480i. No había «no se sabe» que propagar, había un dato falso, así que ninguna heurística del generador podía distinguirlo de un progresivo de verdad. **Arreglado por el lado del servidor el 09-oct** (`servidor-canales`): `interlaced` se escribe a mano en el lineup aunque el canal salga de un `stream`, lo escrito gana, y el panel enseña el barrido que publica en vez del que dice la API. **Cerrado el 09-oct, validado en pantalla por Edgar.** Corrigió los cuatro canales en el panel —`estrellassd` a entrelazado, `estrellashd` y `hbohd` a progresivo— y la cascada eligió libVLC sola, con «Forzar desentrelazado» apagado: `plan.construido canal=estrellassd motor=libvlc motivo=el VPU de este modelo no desentrelaza`. La imagen, «fluida». Es la primera vez que el respaldo se elige por un dato del `config.json` y no por un interruptor |
| ~~54~~ | ~~**El modo de desentrelazado se calcula, se registra y no lo usa nadie**~~ | — | `PlanBuilder` resuelve `deinterlace` en cuatro valores y el único consumidor es la línea del log. El motor nunca le dice nada a Media3 ni al VPU. O sea: **la app no tiene hoy ninguna palanca sobre el desentrelazado**, y `deint=NONE` en un canal con peine no es la causa, es una etiqueta. Descubierto el 08-oct al investigar el peine de `estrellassd` | **Cerrado el 10-oct, en dos mitades y sin cambiar comportamiento.** `SOFTWARE` dejó de ser una etiqueta con M6: libVLC lo aplica de verdad. De los otros dos, `GPU_SHADER` se retira del `enum` —ninguna rama podía devolverlo, y un valor así se lee como una capacidad que la app tiene— y `VPU` pasa a decir en el motivo del plan «se espera que lo desentrelace el VPU (sin verificar)», que es lo que significa |
| ~~55~~ | ~~**`estrellassd` se presenta a 15 fps, la mitad de su cadencia**~~ | — | medido el 08-oct con el tunneled **apagado**, que es la única forma de que los contadores vean algo: `fps=15.0` estable en una fuente de 29.97, `huecoMaxMs=100`, **`perdidos=0`** —o sea el decodificador no entrega más, no es que se tiren—. Explica los dos síntomas de Edgar a la vez: el peine y «la imagen está lenta». La caja declara **un solo** decodificador para `video/mpeg2`, `OMX.amlogic.mpeg2.decoder.awesome2`, así que no hay alternativa que probar (confirma el 26). **Los dos descartes, hechos el 08-oct.** La superficie no es: con ella a 1920×1080 —verificado por `SurfaceFlinger`— siguen 15.0 fps. El canal tampoco está solo: `discoveryhd`, 1080i H.264 en las mismas condiciones, da **29.9 fps** limpios en 170 latidos. Y el stream entrega lo que declara: **600 fotogramas en 20 s medidos con `ffprobe`**, 30000/1001. Así que es el decodificador MPEG-2 de la caja, y no hay otro. **Es literalmente el caso que `CLAUDE.md` §6 le reserva a libVLC** —«MPEG-2 sin decoder en la caja, y desentrelazado por software de SD»—, o sea M6 | **Cerrado 09-oct con M6:** por libVLC se ve bien, sin peine y a cadencia normal, con menos del 16 % de CPU. **Con la salvedad del 53:** la regla que lo elegiría sola necesita que el canal llegue marcado como entrelazado, y no llega |
| 56 | ~~**El veto de decoders del menú no lo leía nadie**~~ | — | **cerrado 08-oct.** Se guardaba, se contaba en la línea de degradación y se enseñaba en el menú, y **ninguna línea lo aplicaba**. Descubierto al intentar probar M6 con él, que es exactamente para lo que existe. Ahora `DeviceCapabilities.excluyendo()` lo aplica, y las capacidades se recalculan con `revision` |
| 57 | ~~**`hasVlcBackend` dependía de quién preguntara primero**~~ | — | **cerrado 08-oct.** Era un parámetro de `DeviceCapabilities.of()`, y la caché devuelve lo primero que se construyó ignorando los argumentos siguientes: `RegistryRepository` pregunta al arrancar, antes que el reproductor, y fijaba `false` para todo el proceso. Con el motor ya escrito, la cascada se negaba a elegirlo. El fondo del error es que **no es una propiedad de la caja sino del APK**: ahora se mira por reflexión, una vez |
| ~~58~~ | ~~**El idioma de las pistas de audio de libVLC sale vacío**~~ | — | `MediaPlayer.audioTracks` incluye la pseudo-pista «Disable» de libVLC, que la barra pintaba como un idioma llamado «DI». Filtrada. Pero leyendo el idioma del medio en su lugar, viene `null`: la barra ya no miente, pero tampoco dice. Afecta poco hoy —el único canal que usa libVLC tiene una sola pista— y afectaría de verdad a un MPEG-2 con doble audio | **Arreglado el 10-oct.** El idioma está en el manifiesto —medido con `ffprobe`: `spa`, `eng`, `spa`— pero libVLC no lo propaga en HLS; sí da la descripción, y Flussonic la escribe con el código delante (`NAME="spa a1"`). Cuando el declarado viene vacío se rescata del texto con una regla estrecha —palabra suelta de dos o tres letras, sin dígitos—, con nueve comprobaciones. Se añade `vlc.pistasCrudas` para poder ver qué devuelve libVLC de verdad. **Y el volcado lo desmintió, el 10-oct: el diagnóstico de este pendiente era otro.** libVLC sí da el idioma de la pista buena (`esl`); lo que daba además era **una pista fantasma** sin idioma, sin descripción y sin canales, y de ahí venían el `cuantas=2` de un canal con un audio y la opción vacía de la barra. Se descartan las pistas sin idioma y sin descripción. El rescate del texto se queda para los masters con `EXT-X-MEDIA` separados, donde el idioma viaja en `NAME`. **Cerrado el 10-oct, validado en pantalla:** Estrellas SD enseña una sola pista con su idioma |
| 59 | ~~**La barra de canal no se escondía con libVLC**~~ | — | **cerrado 09-oct.** `Buffering` no significa lo mismo en los dos motores: libVLC lo emite de continuo con el porcentaje de llenado —26 veces al 100 % en una sesión normal— y se traducía a `onReady()`, que deja el estado en «Listo» y no en «En vivo». La barra se mostraba una y otra vez y nunca se escondía. Ahora se mira el **flanco**: bajar de 100 con imagen es un rebuffer, volver a 100 es salir de él |
| 60 | ~~**Una sesión con libVLC no dejaba rastro de diagnóstico**~~ | — | **cerrado 09-oct.** El latido vivía solo en `Media3LiveEngine`: cero líneas en el volcado de una sesión entera con el respaldo. Todo el método de este proyecto se apoya en ese rastro. `VlcLiveEngine` lo escribe ahora con las columnas que libVLC sabe de verdad, y **sin las que no** |
| 61 | ~~**El overlay enseñaba un «⚠AAC» falso y ceros que parecían medidas**~~ | — | **cerrado 09-oct.** El motor publicaba como `audioMime` el códec **declarado** en el `config.json`, así que el aviso de audio sin normalizar de §2 se comparaba consigo mismo: encendía la alarma en un canal correcto y, peor, habría callado en uno que declarase AAC y entregase MP2. Ahora es `null`. Y el overlay deja de escribir `buf 0.0s dir 0.0s` cuando no hay medida: un hueco se lee «no lo sé», un cero se lee «se acabó el buffer» |
| 62 | ~~**Con libVLC, el ajuste de imagen salía mal en los cinco modos**~~ | — | **cerrado 09-oct.** Los dos motores tienen geometrías distintas y tratarlas como una produjo el fallo: MediaCodec **estira** hasta llenar la caja que se le da —en eso se apoya el dimensionado de superficie de M5— y libVLC **mantiene la proporción dentro** de su ventana, así que agrandar la superficie solo centraba la imagen con franjas más anchas. Ahora el modo se le dice al motor: libVLC usa su propio modelo de proporción y escala, y con libVLC la superficie no se redimensiona. Medido: «Llenar» pide escala 3.00, lo exacto para que un 640×480 cubra 1920×1080.

**Y debajo había un segundo fallo que el primero tapaba.** Con la proporción en «la del origen», libVLC renderizaba `estrellassd` a 1695×1080 — proporción **1.569**, que es 4:3 × 1.176: el SAR **aplicado dos veces**, sobre un tamaño que ya lo traía incorporado. La imagen salía estirada a lo ancho y en «Zoom» se salía de la pantalla, que es lo que Edgar vio. Se le pasa ahora la proporción explícita —la que el propio libVLC declara ya corregida— y se reaplica el modo al conocerse el tamaño, porque el primero llega antes. Medido después: franjas de **240 px** a cada lado y **1440 px** de imagen, que es el 4:3 correcto al píxel |
| ~~63~~ | ~~**`vpuDeinterlaces` es por modelo y esta caja lo necesita por códec**~~ | — | es la llave del nivel 2 de `LIVETV_ENGINE.md` §4.4, y en la Skyworth no se puede girar. Su VPU **sí** desentrelaza H.264 1080i —M5: «sin peine en `discoveryhd` ni `hbohd`»— y **no** entrega bien el MPEG-2 480i (55). Con un solo booleano por modelo, ponerlo en `false` para que `estrellassd` llegue a libVLC arrastra a software los tres canales 1080i que hoy funcionan por hardware. O sea: el respaldo de M6 sigue sin poder dispararse solo en la única caja que tenemos, y ahora se sabe por qué. **La salida más limpia no es afinar este campo sino reusar el veto de decoders** (56), que ya existe y ya desemboca en la rama «sin decoder de plataforma para $mime, libVLC», probada: haría falta poder publicarlo por modelo desde el `config.json`, que es un campo nuevo en `deviceOverrides` y Modo A en la app. Lo de hoy —el barrido corregible (53)— era condición necesaria y no suficiente. **Y ya no es sospecha: medido el 09-oct**, `discoveryhd` por software cuesta el **63 % de CPU** (mediana de 41 latidos) contra el 14 % de `estrellassd`, para llegar a lo que por hardware ya sale perfecto. Girar el booleano por modelo arrastraría a software un canal que no lo necesita, con el margen justo para que cualquier otra carga del sistema se vea en pantalla. **Implementada la salida el 09-oct: `blockedDecoders` en los `deviceOverrides`**, que nombra el decoder que entrega mal en vez de hablar de desentrelazado. La Skyworth ya está en `nuestro.json` con su porqué y el site de pruebas lo sirve. **Cerrado el 09-oct, validado en pantalla con todo de fábrica:** `caps.decodersVetados cuantos=1`, `estrellassd` a libVLC con 0 cortes en su sesión y `discoveryhd` por hardware. Las dos mitades, incluida la que importaba: el veto no casa de más |
| ~~64~~ | ~~**`enginesAllowed` no se respeta contra `media3`**~~ | — | el documento dice que un motor fuera de esa lista «no se elige nunca, ni como último recurso», y para libVLC es verdad —tres comprobaciones de `permitido()`—. Para Media3 no hay ninguna: con `enginesAllowed: ["libvlc"]` y decoder de hardware disponible, `videoPath` sale `HW` y el motor derivado es Media3, justo el que el canal prohíbe. Las pruebas solo cubren el sentido contrario (`["media3"]`). Descubierto el 09-oct buscando una palanca por canal para el 63; no hay ninguna hasta que esto se arregle | **Cerrado el 10-oct.** Las tres ramas que implican Media3 —hardware, software de plataforma y «códec sin declarar»— pasan a exigir que el canal lo permita; con Media3 prohibido el plan cae al respaldo y, si no hay, el canal sale no reproducible en vez de usar el motor vetado. Cinco comprobaciones nuevas, incluida la del menú: forzar software a mano tampoco salta por encima. Lo que más conviene recordar es que **la prueba que debía cubrirlo existía y solo cubría el sentido que funcionaba** |
| ~~65~~ | ~~**Con libVLC, `plan.codecDiscrepante` saltaba en toda sesión**~~ | — | **cerrado 09-oct.** `VlcLiveEngine` publicaba como `videoMime` el códec **declarado** en el `config.json`, así que la comprobación se comparaba consigo misma: `declarado=video/mpeg2 observado=mpeg2video` es el mismo códec escrito de dos maneras, y el aviso salía en las dos sesiones del volcado de hoy. Peor que el ruido: así **no podría detectar una discrepancia de verdad**, que es para lo que existe. Es el mismo fallo que el 61 con el audio, dos líneas más arriba en el mismo bloque, y la misma solución: `null`. La ausencia de `plan.codecObservado` en una sesión de libVLC ya significa «no se llegó a comprobar», que es la verdad |
| ~~66~~ | ~~**`vpuDeinterlaces` del `config.json` no llegaba al motor**~~ | — | **cerrado 09-oct.** El campo se documentaba, se interpretaba y se fundía por especificidad, y la conversión de `DeviceOverride` a `ServerDeviceSettings` en `LiveTvCatalog` **no lo copiaba**: se quedaba ahí. O sea que el nivel 2 de la cascada no se habría disparado en producción ni publicándolo, y la validación de hoy con el interruptor de simulación habría dado una falsa sensación de que el camino estaba completo. Es el tercero de la misma familia en dos días —el 56 con el veto, el 57 con `hasVlcBackend`—: código escrito, probado por unidades y sin conectar al final del cable |
| ~~67~~ | ~~**El `targetOffsetMs` de fábrica no se usa: el suelo lo pisa y sobra ventana**~~ | — | medido el 09-oct en los cuatro canales: las ventanas DVR son de 29,9 a 38,6 s —14 segmentos—, el contrato permite sentarse a media ventana (15-19 s) y el cliente se asienta a **11,3 s**, porque pide 8 000 y el suelo de `3 × TARGETDURATION` lo sube a 10,2 (`offset.noSeAplica`, seis veces en el volcado). El techo del buffer **es** esa distancia: p50 6,2 s, máximo 10,0 s. Con el origen publicando ~1 s tarde en el 22 % de los segmentos, ese margen se agota 15 veces por hora. Subir el offset a ~14 000 es la mitad barata del arreglo y no necesita headend; la otra mitad es más `segment_count`. **Cerrado el 09-oct, y no en la app.** Medido con 14 000: buffer p5 de 4,3 a 9,1 s y **cero cortes en 38 minutos**, con ratio y rebuffers/hora cumpliendo §10 por primera vez en una sesión larga. El valor de fábrica de la app no se toca —sería Modo A y es el sitio equivocado—: lo calcula el generador del 45 % de la ventana que mide, con suelo 8000 y techo 14000 (`servidor-canales@e29f980`), así que cada canal de cada site recibe lo que su segmentación permite |
| ~~68~~ | ~~**Cada cambio de canal registra un `ERROR_CODE_FAILED_RUNTIME_CHECK`**~~ | — | en el volcado del 09-oct, cinco de cinco zapeos: `engine.prepare`, y **1 ms después** `engine.release canal=<el nuevo> habiaPlayer=false`, `engine.play`, el error de ExoPlayer con `videoDecoder=null bufferedMs=0`, `player.idle` y una preparación nueva que sí funciona. Se recupera solo, así que no se ve en pantalla, pero explica parte del primer fotograma: 1 725-1 942 ms frente a los 1,1-1,5 s de §6. **No es de hoy** —el volcado del 08-oct trae el mismo error en su única sesión—. **Diagnosticado y arreglado el 10-oct, y la mitad de su descripción era falsa.** El `engine.release` de 1 ms después no es un fallo: lo hace `prepare()` para construir sobre limpio. El fallo es que `exo.prepare()` corre **antes** de que exista la superficie, que la crea la vista unos milisegundos después; aceptarla en caliente reconfigura el renderer con la reproducción ya pedida y dispara `Assertions.checkState`. Medido con 17 sintonías: con el arreglo, 0 errores de 6 frente a 9 de 11. **Y no cuesta lo que dije:** el primer fotograma es el mismo (1 794 contra 1 784 ms de mediana); los «400-800 ms» los deduje de una sola muestra que era un reinicio en caliente. **Cerrado el 10-oct y activo de fábrica**, validado en pantalla por Edgar: «sí vi bien todo sin problemas». El interruptor se queda para reproducir el comportamiento anterior |
| ~~69~~ | ~~**Un canal podía quedarse muerto para siempre sin que nada lo rescatara**~~ | — | **el peor fallo encontrado hasta hoy, y cerrado el 09-oct.** 98 minutos de `estado=almacenando reproduciendo=false` con 35,8 s de buffer sin consumir y la posición cayendo hacia atrás, tras un `Source error`. El vigilante no lo vio porque medía el progreso como «la posición cambió», y en ese estado cambiaba sola: la ventana corría y el reproductor no. La vuelta al borde tampoco, porque exige `STATE_READY`. Arreglado en `RelojDeAvance`: progresar es **reproducir y moverse**. Lo que más conviene recordar es que el primer arreglo —«que la posición suba»— era falso y lo tumbó su propia prueba con los números de una sesión sana, donde la posición no sube nunca. **Cerrado y validado en pantalla el 09-oct con los dos cortes provocados por Edgar:** reiniciando el canal en Flussonic se curó en 16 s por el escalón 2, y desconectando el cable en 26 s por el escalón 3 —11 s desde que la red volvió—, las dos veces con el aviso en pantalla |
| ~~70~~ | ~~**La vuelta al borde no vuelve al borde, y cada intento cuesta un corte**~~ | — | medido en 9,3 h de `mileniosd` la noche del 10-oct: **547 saltos** y después de cada uno el offset seguía en 37 s con una ventana de 33,6. **549 de los 579 cortes de la noche ocurren en el segundo siguiente a un salto**, o sea que el 95 % los provoca el mecanismo de recuperación, no la red. Mediana de 142 ms —invisible, Edgar vio la imagen perfecta— pero el ratio sube a 1,12 % cuando una sesión limpia da 0 %. Descartado el origen: publica a 0,997× y 1,002× tiempo real, y el reloj de la caja va a 2 s. **Cerrado el 10-oct y activo de fábrica**, medido con 203 minutos de día: **de 547 saltos en 9,3 h a 9 en 3,4 h**, y `offset.trasElSalto` —la columna que se añadió para poder juzgarlo— deja el directo en 17-19 s en seis de los nueve. Saltar a `ventana − offset objetivo` en vez de a la «posición por defecto» del reproductor es lo que lo arregla. Los tres saltos que no sirven **van hacia atrás** —se abrió el 73 por eso, y el 11-oct resultó que esos tres sí servían: ver el 73 y el 75. La hipótesis de la posición —«los reinicios dejan el reproductor en la cola»— era falsa; ver el 71 |
| ~~71~~ | ~~**Un reinicio puede dejar el reproductor en la cola de la ventana**~~ | — | **cerrado el 10-oct, y el enunciado era falso.** Se dedujo de los offsets de 64 y 66 s de dos de las cuatro reconstrucciones de la noche, sin ver la posición. Con la columna `posAntesMs` puesta, el mismo síntoma —offsets de 72 y 80 s— aparece **con la posición a 26,8 s de una ventana de 33,3**: el reproductor no estaba en la cola de nada. `currentLiveOffset` es reloj de pared contra `EXT-X-PROGRAM-DATE-TIME`, así que con el playlist congelado ese número crece sin límite aunque el reproductor esté pegado al final de todos los datos que existen. **No hay defecto en `prepare()`**; lo que había era un instrumento mal leído |
| 72 | **El disparador de la vuelta al borde está a 300 ms de dispararse en un canal sano** | **A** | medido el 10-oct: el disparador compara el offset real con **la mitad de la ventana** —16,8 s de 33,6— y exige 3 s de exceso, mientras el directo sano de `mileniosd` se asienta en **19,0-19,5 s**. Son 300-800 ms de margen: cualquier canal con la ventana un poco más corta resincronizaría. **Añadido el 12-oct, y empeora el enunciado:** el margen no es una propiedad del canal sino de la meseta, y la meseta la fija el último salto (74). En la sesión del 11-oct las cinco mesetas fueron 16,6 / 10,7 / 8,5 / 18,6 / 12,2 s de directo contra un umbral de 19,8 — la buena, la que dio 4 h 07 limpias, estuvo **1,2 s** por debajo de disparar durante cuatro horas. Lo tranquilizador es que **no disparó ni una vez de más** en 7 h 22, y el mecanismo del 75 tampoco. Se resuelve con 74, no por su cuenta |
| ~~73~~ | ~~**Tres de cada nueve vueltas al borde saltan hacia atrás**~~ | — | **cerrado el 11-oct, y el enunciado era falso: el salto hacia atrás es la cura, no el desperdicio.** Se enunció midiendo la ganancia como «acercarse al directo», y de ahí salió la guarda del 10-oct: no saltar si el destino no adelanta al menos un segmento (`offset.saltoNoAdelanta`), detrás de «Volver al borde solo si el salto adelanta», apagada de fábrica. Medida en pantalla con el interruptor **encendido**, 298 min de `mileniosd`: la guarda disparó una vez y exactamente como estaba escrito —`gananciaMs=-9128`, salto no dado— y **1,4 s después empezó un bucle de inanición de 12 cortes en 33 s** (75). El salto declinado habría movido la posición de 28,1 a 19,0 s, o sea **alejándola del borde, 9 s más adentro del buffer**, que es justo lo que el bucle necesita. No es inferido: el comportamiento viejo sí dio ese salto y está medido —11:58:38, un corte, el buffer de 3,9 a 12,9 s y **30 s seguidos entre 10 y 13 s sin un solo corte**—. Con la guarda, 17 y 18 cortes por ráfaga contra 7, 6 y 6 sin ella. **Lo que decide no es el signo de la ganancia sino si el destino deja margen de buffer**, que es lo que `ventana − objetivo` ya calcula: el comportamiento anterior estaba más cerca de lo correcto que la guarda. Decisión de Edgar el 11-oct: interruptor a OFF —su valor de fábrica— y pendiente cerrado. El interruptor se queda, apagado, porque su cableado es el que reusará el criterio nuevo |
| 74 | **El objetivo de latencia es solo una sugerencia inicial: nada lo mantiene, y la meseta donde cae el último salto decide la sesión** | **A** / headend | leído el 10-oct en `HlsMediaSource.updateLiveConfiguration` y **medido el 11-oct**. La corrección por velocidad está apagada porque el `MediaItem` no trae `minPlaybackSpeed` ni `maxPlaybackSpeed` **y** el playlist de Flussonic no trae `HOLD-BACK` —verificado contra `mileniosd` el 12-oct: `#EXT-X-VERSION:3` y ni una línea de `EXT-X-SERVER-CONTROL`—, así que las dos quedan en `1f` y `DefaultLivePlaybackSpeedControl` pone el objetivo en `C.TIME_UNSET`: `getAdjustedPlaybackSpeed` devuelve `1f` y sale, siempre. **La consecuencia medida es mucho mayor de lo que esta fila decía:** `targetOffsetMs = 14000` solo fija la posición de arranque, y después de cada salto el reproductor **se queda donde cayó durante horas**. Las cinco mesetas de la sesión del 11-oct —16,6 / 10,7 / 8,5 / **18,6** / 12,2 s de directo, o 12,8 / 7,0 / 3,6 / **14,8** / 8,6 s de buffer— y la supervivencia siguiéndolas: la de 18,6 s dio **4 h 07 min sin un corte** y la de 8,5 s murió en 26 segundos. **Mi objeción anterior —«se gobierna con el offset que miente»— queda refutada por los datos:** en régimen estable `directoS` = buffer + 3,75 s constante en los cinco tramos (los 3,75 s son el retraso de publicación de Flussonic contra su propio `PROGRAM-DATE-TIME`), así que no miente; solo miente mientras la lista está congelada, y entonces la velocidad es irrelevante porque no hay datos que correr. **Revisado el 30-oct: el atajo de servir LL-HLS, que sí trae `PART-HOLD-BACK` y encendería la corrección sin tocar nada, está cerrado — LL-HLS no sirve el vídeo MPEG-2 (medido; ver instrucción de headend nº 5). La salida más barata no es código:** declarar `HOLD-BACK` en Flussonic (instrucción de headend nº 5) enciende el mecanismo de Media3 sin tocar la app y sin pagar un corte por corrección |
| ~~75~~ | ~~**El bucle de inanición: la posición pegada al borde de un origen lento cuesta tres cortes cada diez segundos**~~ | — | **cerrado el 12-oct.** El arreglo (`MargenDeBuffer`, evaluado en el latido) quedó **encendido de fábrica** tras la sesión de 7 h 22 del 11-oct: 6 cortes contra 35, **0,26 % de imagen parada contra 0,88 %** —9,2 s/h contra 31,8—, cuatro disparos y ninguno espurio, cero `player.error` y cero `BEHIND_LIVE_WINDOW`. Cuatro de los cinco criterios escritos de antemano se cumplen; el cuarto estaba **mal escrito por mí** —pedía que `offset.trasElSalto` dejara el directo en 17-19 s, y ese campo publica `currentLiveOffset`, el número que miente con la lista congelada, que es justo cuando saltamos: tercera vez que me equivoco con él—. El `posMs` coincide con el `destinoMs` en los cinco saltos. **Y el enunciado del mecanismo también estaba mal:** decía que el salto «pone 12,5 s ya publicados delante», y medido el buffer siguió en 1,5 / 1,4 / 2,7 s y cayó a cero en tres de los cuatro saltos, porque el salto tira el buffer y con el origen callado los segmentos de atrás tampoco se descargan. Lo que compra es **la meseta**: ver 74 y la entrada del 12-oct. Cerrado por declaración de Edgar sobre las medidas, **sin validación en pantalla** —no estuvo delante—, con el argumento de que el salto hacia atrás ya viajaba en producción por el mecanismo viejo (corte 6 de esa misma sesión, `gananciaMs=-1778`), así que ON no introduce una clase de artefacto nueva |
| ~~76~~ | ~~**Cuando la vuelta al borde no se evalúa, no queda rastro de por qué**~~ | — | **cerrado el 11-oct.** En la segunda racha del bucle de inanición (19:57:38-19:58:14, 13 cortes) el offset real leía 69-74 s sobre una ventana de 33,6 —condición cumplida de sobra— y no se registró ni un `offset.vuelveAlBorde` ni un `offset.saltoNoAdelanta`: 38 segundos sin una línea, con cuatro guardas candidatas por igual. Dos instrumentos lo cierran. **`offset.noSeEvalua`** con el motivo —apagado en el menú, aún sin imagen, el reproductor no está listo, o cuánto queda de enfriamiento—, registrado **solo cuando el disparador habría disparado** y una vez por motivo y por enfriamiento, que es lo que lo acota a los momentos interesantes sin inundar el log. Y **`timelines` en el latido**: toda la decisión vive dentro de `onTimelineChanged`, así que si el playlist se congela el método no se llama y el mecanismo entero queda mudo; un contador que deja de subir mientras el buffer baja convierte esa sospecha en una lectura. `analizar-log.py` ya lo usa: imprime los playlists nuevos de cada racha y dice «la lista estaba congelada» cuando son cero |
| 77 | **El escalón 1 del vigilante deja la meseta más fina que nuestro propio salto** | **A** | medido el 11-oct. `vigilante.saltaAlBorde` usa `seekToDefaultPosition()` (`Media3LiveEngine.kt:814`) y dejó las dos peores mesetas de la sesión —**10,7 s** de directo / 7,0 de buffer, que aguantó 1,11 h y cayó al primer parón, y **8,5 s** / 3,6, que murió en **26 segundos**—, con el objetivo configurado en 14 s. `offset.margenCorto`, que calcula el destino con `VueltaAlBorde.destino()`, dejó la mejor: **18,6 s** / 14,8, y de ahí salieron 4 h 07 min limpias. Los dos saltan, los dos cuestan un corte, y uno deja al reproductor sobreviviendo y el otro no. **Leído el 06-nov en la fuente de Media3 1.8.0, y la sospecha que esta fila llevaba escrita era falsa.** Decía «la ventana está transitoriamente inflada cuando el vigilante dispara, porque el origen acaba de volver». No es la ventana y no es porque el origen vuelva: es el **offset al borde**, y está inflado porque el origen **se calló**. `HlsMediaSource.getLiveWindowDefaultStartPositionUs` sitúa la posición por defecto en `playlist.durationUs + liveEdgeOffsetUs − targetOffset`, redondeada hacia atrás al principio de segmento, y `getLiveEdgeOffsetUs` es `ahora − playlist.getEndTimeUs()` cuando el playlist trae `PROGRAM-DATE-TIME` —que es nuestro caso, el de los 3,75 s de retraso de publicación del 74—. O sea que **ese término se resta del objetivo y crece con el reloj de pared mientras la lista no avanza**; el vigilante dispara por definición tras `WATCHDOG_STALL_MS` = 10 s sin avanzar, así que al llegar al escalón 1 el borde se ha comido los 14 s enteros y la posición por defecto aterriza pegada al final de los datos que existen, con el suelo de un segmento que devuelve `findClosestPrecedingSegment`. `VueltaAlBorde.destino` no mira el reloj —es `ventana − objetivo`—, y por eso un playlist congelado no mueve su destino. **Eso explica el signo del hueco y no su tamaño:** los 5,6 s de diferencia dependen de cuánto llevaba parado el origen en cada uno de los 23 incidentes, y eso no se deriva de la fuente. **Hecho el 06-nov, sin medir todavía:** el escalón 1 usa `VueltaAlBorde.rescateDelVigilante`, que devuelve el mismo destino que los otros dos mecanismos, detrás de `LiveTuning.VIGILANTE_DESTINO_CALCULADO_DEFAULT` **apagado de fábrica** —Modo A— con siete casos nuevos de prueba, uno de ellos vigilando que el valor de fábrica siga siendo el comportamiento anterior. El log del salto pasa a llevar `via`, `ventanaMs`, `posAntesMs`, `destinoMs` y un `offset.trasElSalto` propio, y `analizar-log.py` separa `vigilante` de `vigilante+destino` en la tabla de mesetas: sin esa columna las dos variantes se mezclarían en una serie y el experimento no se podría leer. **Lo que queda es correrlo**, y son dos remojos completos con el interruptor en cada posición, no dos tramos de uno. **Se mide en el latido, sin pantalla.** Puede quedar sin sentido si se cierra 74, porque entonces la meseta la corrige el reproductor solo | **Reenunciado el 16-oct, y ahora sí medido: el enunciado original se sostiene, las dos lecturas anteriores no.** El 11-oct lo di por cierto con dos mesetas sueltas; el 15-oct lo di por refutado con el p95 global del remojo (15,8 s). **Las dos lecturas mezclaban estados** —el p95 de 36 h promedia las horas sanas con las que siguen a un salto—, y la comparación que decide es condicional al salto que causó cada meseta. Medido sobre los 64 984 latidos del remojo de 36,1 h, agrupando los 74 saltos en **42 incidentes** y tomando el buffer medio **de 2 a 10 minutos después** del último salto de cada uno (antes del minuto 2 todas se parecen, porque el buffer se está rellenando): `offset.margenCorto` deja **15,0 s** de mediana (n=7, rango 11,8-16,0), `offset.vuelveAlBorde` **13,2 s** (n=12, rango 11,8-14,2) y `vigilante.saltaAlBorde` **9,4 s** (n=23, rango 7,1-13,5). Son **4-6 s menos**, y no se solapan por arriba: la mejor meseta del vigilante (13,5) es la peor de los otros dos. Dos implementaciones independientes dan lo mismo. **Lo que NO dice esta medida:** que el escalón 1 sea peligroso —recuperó **30 de 30** y las sesiones siguieron—, ni que la causa sea el destino y no el estado del que se parte: el vigilante dispara con el reproductor ya atascado y `margenCorto` dispara preventivamente, así que la **asociación está medida y el mecanismo es inferido**. Para separarlos hace falta igualar el destino y volver a medir, que es la acción que propone esta fila. La sección «La meseta que deja cada salto» de `herramientas/analizar-log.py` la recalcula en cada remojo
| 78 | ~~**El log afirma `tunneled=true` cuando el tunneled no se activó**~~ | — | **Cerrado: la fila se quedó abierta por descuido hasta el 30-oct, con el arreglo hecho y medido desde el 22.** El enunciado era cierto y el arreglo lo resuelve; lo que falló fue tacharlo. Un pendiente resuelto que sigue en la lista reaparece con otro número. Lo de abajo es el historial completo: medido el 12-oct en la Mecool KM9 Pro. `engine.prepare` publica lo que *pedimos*, no lo que *obtuvimos*: si el decoder de vídeo no declara `tunneled-playback`, Media3 lo desactiva en silencio (`DefaultTrackSelector.maybeConfigureRenderersForTunneling`) y el log sigue diciendo `true`. En esa caja `video/avc` y `video/mpeg2` **no** lo declaran —solo hevc, vp9 y dolby-vision—, así que el lineup entero corre sin tunneled y nadie se entera. **Hay una señal barata y ya publicada para detectarlo:** en tunneled real el contador de fotogramas no ve nada (§6), así que `tunneled=true` **y** `frames>0` en el latido significa que no enganchó. Importa más de lo que parece: el tunneled es la cura medida de los microcortes del pulldown 3:2, y en una caja así esa cura no existe aunque el log diga que sí. Arreglo: publicar el estado real, o al menos el aviso derivado del contador. **La KM9 se devolvió el 14-oct, y no hace falta:** medido ese mismo día sobre los ficheros de códecs de la propia Skyworth, `OMX.amlogic.avc.decoder.awesome2` y `OMX.amlogic.mpeg2.decoder.awesome2` **sí** declaran `feature-tunneled-playback`, mientras que el fichero entero de los de software —`/apex/com.android.media.swcodec/etc/media_codecs.xml`, con `c2.android.avc.decoder` y `c2.android.mpeg2.decoder` dentro— **no menciona `tunneled` ni una vez**. O sea que `forceSoftwareVideo`, que ya existe en el menú, reproduce la condición exacta del 78 en la caja que tenemos: se pide tunneled, Media3 lo apaga en silencio y el log sigue diciendo `true`. Es el «menú de degradación» que §9 manda usar, cumpliendo su función. **Hecho y medido el 22-oct, con la prueba y la contraprueba.** El inventario de `DeviceCapabilities` lleva ahora un campo nuevo por decoder, `tunneled`, leído de `CodecCapabilities.isFeatureSupported(FEATURE_TunneledPlayback)`; en cuanto Media3 informa del decoder de vídeo elegido se compara con lo que pedimos, y si el decoder no lo declara se corrige `tunnelingSesion` y sale `tunneled.noEngancho`. Además `engine.prepare` ya no escribe `tunneled`: escribe **`tunneledPedido`**, porque en ese momento es lo único que se sabe. **Medido en la Skyworth, mismo canal `canal22sd`, dos sintonías y un interruptor:** con `forceSoftwareVideo` el decoder es `OMX.google.h264.decoder` y salta `tunneled.noEngancho … motivo=el decoder no declara feature-tunneled-playback`; de fábrica el decoder es `OMX.amlogic.avc.decoder.awesome2` y **no salta ningún aviso**. El instrumento ve los dos resultados, que es lo que lo hace valer. **Dos límites escritos a propósito:** la prueba es de un solo lado —solo avisa cuando el decoder no declara el tunneled para nada, así que no puede dar un falso aviso, pero no vería que Media3 lo apagara por otro motivo suyo, y para eso queda la señal ya publicada de `tunneled=true` **y** `frames>0`—; y en el momento del `decoder.video` el formato todavía no está publicado, así que el `mime` sale `null` y la comprobación cae a buscar por nombre, que es el camino conservador |
| 79 | **El heap nativo acumula ~1,7 MB/h de asignaciones vivas que nadie vuelve a leer** | **A** | medido el 15-oct sobre el remojo de 36,1 h, 290 volcados de `dumpsys meminfo`. `NativeHeap.heapAlloc` 56 → 99 MB en 24 h, **+1769 KB/h recto**, con `heapSize` acompañando. **No es una fuga:** `dumpsys meminfo --unreachable` da **132 bytes en 13 asignaciones** inalcanzables, y `smaps` reparte los ~95 MB en **239 regiones de `[anon:scudo:primary]`** sin ninguna dominante (la mayor, 3,2 MB). Tampoco es fragmentación: `heapFree` son 9,6 MB de 117. Son asignaciones **referenciadas y frías** —el kernel se lleva el 38 % a zram—. No amenaza §10 (a 48 h serían ~120 MB, con 671 MB disponibles en la caja) pero una sesión de una semana son ~290 MB. **El sitio de la asignación sigue sin medir:** hace falta `libc.debug.malloc.options=backtrace`, que exige reiniciar el proceso con la propiedad puesta — experimento aparte. **Confirmado el 22-oct en una segunda serie independiente:** remojo de release de 51,0 h, 610 volcados, `heapAlloc` 39,6 → 127,1 MB = **+1,72 MB/h** (contra +1,77 el 15-oct), `heapSize` 71 → 151, y el `SwapPss` del proceso 6,3 → 85,8 MB. La proyección de esta fila —«a 48 h serían ~120 MB»— salió **121,8 MB a la hora 48**. Dos remojos y la misma pendiente, así que el ritmo ya no es una medida suelta. **Aviso para quien lo revise:** la columna que hay que leer es `heapAlloc`; `Native Heap` **PSS** oscila entre 31 y 52 MB porque es solo la parte residente, y leerla a ella hace parecer que el crecimiento está acotado (error cometido el 22-oct y corregido el mismo día) |
| 80 | **`LocalBinders` sube 1,8/h y no baja** | **A** | medido el 15-oct en el mismo remojo: 30 → 74 en 24 h, monótono, mientras el resto del censo queda plano (Views 23, Activities 1, ProxyBinders 39, ParcelCount 48, Threads 58, descriptores 226 → 232). Tiene la forma de algo que se registra y no se da de baja. A 1,8/h son ~300 en una semana; el límite práctico de binders por proceso está muy por encima, así que **no es urgente**, pero es la única otra columna del censo que no se aplana y conviene saber de quién es |
| 81 | ~~**`frames.first` mide dos cosas distintas según el motor**~~ | — | Media3 lo emite en `onRenderedFirstFrame` —un fotograma **pintado**— (`Media3LiveEngine.kt:1641`); libVLC lo emite en `MediaPlayer.Event.Vout`, cuando se **crea la salida de vídeo** (`VlcLiveEngine.kt:377`), bastante antes de que haya imagen. Medido el 20-oct en los 56 zapeos: **1 459 ms de mediana en Media3 contra 226 ms en libVLC**, y la diferencia no es que libVLC sea seis veces más rápido, es que mide otra cosa. Mezclarlos en un percentil contamina el número de §10, y el riesgo es de los caros: los SD MPEG-2 de cualquier site con cajas sin ese decoder van **todos** por libVLC, así que el zapping del caso mayoritario está sin medir y parecería excelente. El arreglo es emitirlo en el primer fotograma de verdad también en libVLC, o nombrarlo distinto. **Hecho el 22-oct.** libVLC no tiene evento de primer fotograma, pero sí un contador: `IMedia.Stats.displayedPictures`. En cuanto `Event.Vout` crea la salida se sondea ese contador cada 25 ms (`LiveTuning.VLC_SONDEO_PRIMER_FOTOGRAMA_MS`) hasta que pasa de cero, y **ahí** se emite `frames.first`; el momento del Vout se sigue registrando con su propio nombre, `vlc.voutCreado`, para que las series anteriores al 22-oct se puedan comparar. Si a los 10 s no hay imagen no se escribe la métrica: sale `frames.sinImagenTrasVout`, que es otro síntoma —salida creada y pantalla negra— y no un arranque lento. **Medido en la Skyworth, 6 sintonías por libVLC forzado:** `once` ×5 da 326 ms de mediana en el Vout contra **604 ms** en el primer fotograma de verdad (huecos de 63 a 299 ms) y `mileniosd` ×1 da 907 contra **1 248**. El número viejo se quedaba corto en todos. **Lo que esto NO cierra:** la comparación de §10 entre motores. Estas 6 son repeticiones en caliente de dos canales y el p50 de Media3 salió de 49 zapeos; hace falta repetir el experimento del 20-oct ahora que los dos eventos miden lo mismo. Y el camino de `frames.sinImagenTrasVout` no está ejercitado: haría falta un stream que cree salida y no pinte. **Cerrado el 27-oct rehaciendo el experimento: 94 zapeos en cuatro corridas sobre la misma ventana.** Con los dos eventos midiendo ya lo mismo, libVLC parecía el doble de rápido que Media3 — y **no era el motor, era el tunneled**: apagándolo, Media3 baja de 612 a 374 ms y empata con libVLC (347-379). El caso mayoritario que preocupaba, `estrellassd` MPEG-2 por libVLC, da **379 ms de mediana** por el camino real: excelente de verdad, no por el instrumento. Las cuatro condiciones quedan bajo el objetivo de §10. Medido en **debug**, no en release: los 1 459 ms del 20-oct no son comparables. **Lo único que queda abierto de esta fila es `frames.sinImagenTrasVout`**, que sigue sin ejercitarse. Ver la entrada |
| ~~82~~ | ~~**Zapear a un canal no disponible deja el zapeo muerto: las flechas dejan de responder y solo se sale con ATRÁS**~~ | — | medido el 20-oct: `canal.noDisponible canal=universal` → `engine.release habiaPlayer=true`, y la app vuelve a la lista. `CONTRATO.md` dice que un canal `unavailable` sale «con su número y su sitio, y la app explica por qué no se puede ver»; no que te eche de lo que estabas viendo. El lineup de pruebas tiene dos (`universal`, `foxny`); en uno real de 120 se topa constantemente, y recuperarse exige volver a entrar a mano. **El enunciado hay que volver a comprobarlo antes de tocarlo.** El 22-oct, zapeando con la flecha **dentro del reproductor** del 103 al 102 —`estrellassd`, marcado sin señal—, salió `canal.noDisponible` pero **no** hubo `engine.release` y la app **no** volvió a la lista: se quedó en una pantalla del reproductor con «Estrellas SD / Sin señal en este momento», que es lo que `CONTRATO.md` pide. Una muestra, un canal y un camino —el original se midió sobre `universal` el 20-oct—, así que no lo da por cerrado: puede ser que el comportamiento dependa del camino, o que algo de B-4 lo cambiara. Medirlo otra vez cuesta cinco minutos y decide si este pendiente existe. **Medido otra vez el 23-oct sobre la release `0.1.0-rc.2`, y el enunciado era falso: no expulsa de nada — lo que hace es dejarte encerrado.** Mismo canal que la medida del 20-oct (`universal`) y el mismo camino que lo destapó: zapeo con la flecha **dentro del reproductor**, de `discoveryhd` (301) a `universal` (210). El log da la firma idéntica a la del 20-oct —`canal.noDisponible canal=universal motivo=Canal no disponible` seguido de `engine.release canal=discoveryhd habiaPlayer=true`—, y soltar el motor de un canal que no se puede enseñar es lo correcto, no una fuga. **Pero la app no vuelve a la lista:** se queda en el reproductor con «Universal / Canal no disponible», que es exactamente lo que pide `CONTRATO.md`. **Lo que sí está roto es la salida:** desde esa pantalla las flechas no hacen nada —ARRIBA, ABAJO y ABAJO otra vez, y ni una línea nueva en una captura de `logcat` que seguía viva (última línea a las 12:05:55, tres pulsaciones después)—, así que el zapeo se para en el primer canal caído y solo se sale con ATRÁS, que devuelve a la lista con el foco en el canal que se estaba viendo. En un lineup de 120 con varios caídos, eso es la flecha muerta hasta volver a entrar a mano. **El título de esta fila queda corregido** y el pendiente sigue abierto y sigue siendo Modo A, porque el arreglo cambia el comportamiento del zapeo. **Aviso de instrumento:** con tunneled puesto `screencap` no ve el vídeo (§6), así que que `discoveryhd` estuviera reproduciendo se juzgó por `frames.first msDesdePrepare=2052` y el latido, no por la captura — una captura negra ahí no significa nada **Cerrado el 25-oct con el visto bueno de Edgar en pantalla, sobre la release `0.1.0-rc.3`.** La causa no estaba en el zapeo: `LiveTvPlayerFragment` dibujaba la pantalla de aviso con un `return` anticipado (`:156`), **460 líneas antes del manejador de teclas** (`:617`), que cuelga del contenedor del reproductor. Las flechas no fallaban — no existían ahí. ATRÁS funcionaba porque lo atiende el fragmento. Y el mismo `return` estaba en otras dos pantallas de la misma forma —«canal no encontrado» y «canal sin camino de decodificación»—, así que el defecto era uno en tres sitios y arreglar solo el medido habría dejado dos iguales esperando número. Las tres comparten ahora una sola `PantallaDeAviso` que escucha el mando: ▲▼ cambian de canal igual que sobre la imagen y todo lo demás se deja pasar, ATRÁS incluido. Lleva además la línea «▲▼ cambia de canal · ATRÁS vuelve a la lista», que es §2 —un canal que explica no genera llamada a soporte—. Interruptor `zapeoEnAvisoEnabled` (`LiveTuning.ZAPEO_EN_AVISO_DEFAULT`), activo de fábrica como el rescate del tunneled, porque el comportamiento anterior es un callejón y no una alternativa. **Medido en la validación** (Edgar con el mando, Discovery HD 301 → ▲ → Universal 210 → ▲ → HBO HD 201 → ▼ → Universal): `engine.release canal=discoveryhd habiaPlayer=true` a las 15:14:58.830, `canal.noDisponible canal=universal` a las 15:14:58.893, y la segunda ▲ **sí produce línea** —`plan.construido canal=hbohd` a las 15:15:12.324— que es exactamente lo que el 23-oct no ocurría; `frames.first msDesdePrepare=900`, o sea **952 ms** de salir del aviso a imagen. Los 13,4 s entre una cosa y otra son Edgar leyendo la pantalla, no latencia. **Una pasada en cada sentido, un solo canal caído (`universal`) y una sola caja** (§9). **Corregido de paso un ruido que este mismo arreglo habría metido:** `canal.noDisponible` se escribía suelto en el cuerpo del composable, o sea una línea por recomposición; atado ahora a `LaunchedEffect(channel.id)`, sale una por visita, y así se lee en el log de la validación. **Lo que NO se pudo probar:** el interruptor apagado, para ver el comportamiento anterior al lado del nuevo. El menú de diagnóstico está detrás de `BuildConfig.DEBUG` (decisión del 11-oct) y rc.3 es release, así que desde el mando no se llega; el «antes» queda respaldado por las medidas del 23 y el 25-oct, no por una comparación en la misma sesión |
| 83 | ~~**El motor libVLC dice no saber cosas que sí publica**~~ | — | el comentario de `VlcLiveEngine.stats()` afirma que libVLC «no expone el nombre del decodificador activo, ni fotogramas perdidos, ni la ventana DVR, ni el offset al directo», y por eso esos campos van en cero a propósito —decisión correcta: rellenarlos con estimaciones los haría indistinguibles de los de Media3, que sí están medidos—. **Pero de fotogramas perdidos sí sabe.** Leído el 22-oct en el binding 3.6.5 (`org.videolan.libvlc.interfaces.IMedia$Stats`): publica `lostPictures`, `displayedPictures`, `decodedVideo`, `lostAbuffers`, `demuxCorrupted` y `demuxDiscontinuity`. El `displayedPictures` ya se usa desde el 81; los otros cinco siguen sin leerse, y `lostPictures` con `demuxCorrupted` son justo lo que hace falta para juzgar una sesión con lluvia por este camino, que hoy es ciega. El arreglo es llenar esos campos del latido **y corregir el comentario**, que es lo que hizo que nadie volviera a mirar. **Cerrado el 27-oct, y el binding tiene quince campos, no seis** —verificado con `javap`, no leído de aquí—: se publican `droppedFrames`, `measuredFps` y tres campos nuevos y nullables (`demuxCorrupted`, `demuxDiscontinuity`, `lostAudioBuffers`). Medido en la caja en tres corridas, y **la tercera refuta la lectura de las dos primeras**: los contadores se mueven pero todavía no distinguen sano de degradado. `demuxCorrupted` **no se ha visto moverse nunca** y eso queda escrito en el campo; ejercitarlo pide el golden sample con `--tei` en bucle. El bitrate desde `readBytes` se intentó y se retiró: no avanza sobre HLS. Ver la entrada || ~~26~~ | ~~**La Skyworth no tiene decoder por software para MPEG-2**~~ | — | **corregido el 05-oct con el inventario que mandó la propia caja:** sí tiene `OMX.google.h264.decoder` para `video/avc`, declarado software por `isHardwareAccelerated()` —la API, no una heurística de nombres—. Lo que **no** tiene es software para `video/mpeg2`: ahí el único es `OMX.amlogic.mpeg2.decoder.awesome2`, por hardware. O sea: el paso 2 de la cascada **sí es alcanzable para H.264** y no para MPEG-2. Queda por ver si ese decoder funciona de verdad: declarado no es funcionando | **Cerrado 09-oct con M6:** el camino que faltaba es libVLC, y está probado en pantalla. No era «falta un decoder de plataforma» sino «el de hardware decodifica mal», que es peor porque la cascada no lo distingue sola |
| ~~84~~ | ~~**La TV en vivo no se entera de una suspensión mientras está abierta**~~ | — | **cerrado el 04-nov.** La sección pregunta al Jellyfin del ISP cada 15 min y sólo el **403** cierra: un «no contesta» reintenta en un minuto y no toca nada, y un 401 tampoco, porque quiere decir «activa la caja otra vez» y no «paga». La decisión que faltaba —qué pasa con la imagen en marcha— la tomó Edgar delegándola y quedó así: **no se corta nada**. El aviso sale encima del vídeo al instante, lo que se está viendo termina y la primera tecla devuelve a la guía, donde está la pantalla entera. Validado en la caja con el simulador «en 45 s», que hubo que inventar porque el estado no se puede provocar desde fuera: con el aviso puesto el latido seguía en `reproduciendo=true` y la posición avanzando. **Activo de fábrica desde el 04-nov**, con el visto bueno de Edgar |
| ~~85~~ | ~~**El velo de la barra de canal subía encima del texto**~~ | — | **el enunciado original era falso y se corrige aquí: decía «no lleva velo», y sí lo llevaba.** Lo que pasaba es que el degradado repartía la subida por el 45 % de la altura de la barra, que es exactamente donde van el número, el nombre y las horas. Medido el 30-oct sobre la captura de la ficha, en una banda sin letras y tomando el máximo de la franja para que el patrón móvil no la falseara: el velo valía 0,71 donde va el nombre del canal. Proyectado a vídeo blanco a pantalla completa —alcanzable: nieve, un plató, unos créditos— el nombre salía a **2,03:1** y las horas a **1,66** y **1,58**. Cerrado el 30-oct con dos cambios: el desvanecido se agota dentro del relleno superior (0 → 0,72 en el 18 % de arriba, y de ahí plano hasta 0,90), y **las dos tintas secundarias dejan de ser grises fijos sobre vídeo**, porque ningún velo razonable sube un `#9DA1A6` a 4,5:1 contra blanco sin convertir la barra en una caja negra. Las siete filas de texto pasan ahora su suelo WCAG, la peor con 5,49 contra 4,5 |
| ~~86~~ | ~~**La demo de OVH tenía tres canales y ningún logo**~~ | — | cerrado el 30-oct: ocho canales en tres grupos, con logo, corriendo en la demo de OVH. **Lo medido allí, que es lo que vale:** antes del cambio Flussonic iba a 1040-1050 % de 1600 y la demo a 0,88 núcleos; después, Flussonic a 1000-1061 % —no se le quitó nada— y la demo a **213 % para los ocho, 0,267 núcleos por canal**, contra los 0,29 estimados con tres. El total es **77,8 % de CPU usado y 22,2 % ocioso**, medido con deltas de `/proc/stat` en 15 s, sin ningún proceso en estado D. **La carga media engañaba**: marcaba 18,3 sobre 16 núcleos y parecía saturación, pero contaba hilos ejecutables de ráfaga corta; el instrumento bueno aquí es `/proc/stat`, no `loadavg`. El despliegue destapó dos cosas que sólo aparecen fuera de la máquina de desarrollo, las dos en `palco-demo` `92ac32f`: el anfitrión de OVH **no tiene ffmpeg** (vive en el contenedor) y `emitir.sh` apuntaba la tipografía a una ruta inexistente sin que nada fallara, porque `drawtext` cae a fontconfig en silencio |
| 87 | **La app se llama `jellyfin-androidtv` al Jellyfin del ISP** | propia | cuarto sitio además de los tres del 27-oct, y §8 lo prohíbe. **Encontrado el 21-dic leyendo el registro de un arranque**, no por el comprobador: `GET /DisplayPreferences/livetv?client=jellyfin-androidtv`. Sale de `DisplayPreferencesStore.kt:20`, un valor por defecto del upstream. **No se arregla de paso, y el motivo es el coste:** ese texto no es una etiqueta, es **parte de la clave** con la que el servidor guarda las preferencias, así que cambiarlo no las renombra — las deja huérfanas, y eso incluye las del VOD (orden y tipo de vista de las bibliotecas). Archivo **fuera de §4.7** y en camino compartido, o sea Modo A con validación del VOD en pantalla. **Lo que lo hace menos urgente que el caso del 27-oct:** `DisplayPreferences` no sale en la lista de sesiones, que es lo que el panel de abonados le enseña al operador al confirmar un alta; esto sólo se ve mirando el registro o la base del servidor. La salida limpia, el día que toque, es **leer con la clave vieja y escribir con la nueva** durante una versión, no un cambio seco. Mientras tanto queda registrado en `NOMBRE_EN_MINUSCULA` con este número, así que el comprobador no lo olvida |
| 88 | **El rescate de tunneled no salta mientras el reproductor almacena** | **A** | su guarda es `exo.isPlaying`, así que con `estado=almacenando` no cuenta: medido el 22-dic en el 301 tardó **18,1 s** en reaccionar en vez de los 8 de `TUNNELED_NO_IMAGE_MS`, y el 21-dic en el 3035 de Kabecera **no saltó nunca** —59 latidos almacenando, `frames=0`, sin imagen en 3 de 3 aperturas—. La función de al lado de `Media3LiveEngine.kt` lleva escrita la lección contraria para el otro mecanismo: «ninguna de ellas es “estar reproduciendo”» |
| 89 | **Un canal con dos audios expone a veces uno solo** | **A** | medido el 22-dic en el 301: `tracks.crudo grupos=6` en una apertura y `grupos=3` en la otra, mismo canal y mismo playlist, así que el reproductor **vio de verdad** un audio. No es del registro. Pesa porque §6 dice que la etiqueta de idioma miente en algunos satélites y la pista de inglés es la única salida del abonado. **Sospecha, no medida:** el TS sirve `tracks-v1a1` con el español multiplexado dentro y los dos audios además aparte; si la lista del audio aparte tarda, Media3 se quedaría con el multiplexado |
| ~~88~~ | ~~**La barra del canal duraba 6 s y el acuerdo de las cuatro apps era 5**~~ | — | **cerrado el 21-dic, validado en pantalla.** `diseno/tokens.json` fijó 5 s para las cuatro apps (`tiempo.barraVisible`) y las tres que existen estaban en 6 — aquí, Roku en `BARRA_CANAL_VISIBLE_S` y Samsung en `sintonia.js`, ésta con 10 s cuando hay controles abiertos—. Entró detrás de `barraCortaEnabled` **apagado**, porque 6 s era lo validado hasta ese día y un segundo menos sin mirarlo habría sido cambiar a ciegas. Edgar lo probó en la Skyworth con el **menú de audio abierto**, que es el caso peor: «los segundos que tiene configurados ahora mismo para esconder la barra es perfecto, da el tiempo suficiente». **Y el estado del instrumento se comprobó, que es lo que faltó la primera vez:** ese día hubo un primer «5 s alcanza» que se anotó sin mirar la caja, y la caja lo desmentía —`livetv.dev.xml` no existía, así que el interruptor nunca se encendió y lo que esa tele enseñaba eran los 6 s de siempre, y ninguna preferencia se había escrito desde el día anterior—. La buena se midió: APK con los 5 s ya de fábrica (`433f45b0…`, por huella), `livetv.dev.xml` con **sólo** `cmafPreferidoEnabled` y **sin** clave de barra —o sea que los 5 s salieron del valor de fábrica y no de una preferencia—, y `livetv.ultimo.xml` reescrito ese mismo día a las 11:05 con `prueba-3-audios`, que prueba que hubo canal sintonizado y menú que mirar. **El menú de audio no salía con tres idiomas, y eso costó media hora:** el canal de prueba publica el TS con **cero** `EXT-X-MEDIA` de audio —los tres van multiplexados— y sólo el fMP4 los declara, así que hizo falta encender `cmafPreferidoEnabled`. Es la trampa que §6 tiene escrita desde el 02-oct, y conviene saber que **un canal de prueba de varios audios no demuestra nada con el CMAF apagado**, que es como viene de fábrica. **Lo que había que mirar no era si la barra se va antes:** era si da tiempo a leer tres idiomas en el primer vistazo, porque cada ▲▼ dentro del menú reinicia la cuenta. **Una caja, una persona y una sentada** (§9), que es todo lo que hay y es el instrumento bueno para esto. El interruptor se queda, como el del tunneled: apagarlo devuelve una caja a 6 s sin recompilar. **No mide a las otras tres apps**: cada una necesita su propia mirada en su propia tele, y Samsung sobre todo, que hoy da casi el doble de tiempo justo en el caso que se probó |
| ~~25~~ | ~~**`engine.attach` se llama ~2 veces por segundo mientras reproduce**~~ | — | el `update` del `AndroidView` corre en cada recomposición y las estadísticas recomponen cada 500 ms. 206 llamadas en 115 s. Rota el buffer de logcat en menos de un minuto. Solo `AspectoDeVideo.aplicar` necesita las estadísticas; `attach` debería correr cuando cambia la vista. **cerrado 06-oct, validado en pantalla por Edgar y activo de fábrica.** De 115 llamadas en 60 s a **0**, y el log de la sección de 259 líneas a 28. Tres cambios de canal dan tres `attach` y tres `frames.first` a 1.5–1.7 s. El interruptor se queda para reproducir el comportamiento anterior |
| ~~24~~ | ~~**El decodificador AVC de Amlogic ignora el pulldown de H.264**~~ | — | saca 2 campos por imagen = 48 fps en contenido de cine, −17.5 % del ideal. El de MPEG-2 lo respeta (−0.2 %). Afecta igual a libVLC (47.99), así que **no se arregla en el cliente**. Decisión de Edgar: aceptarlo o tratar el canal en el headend **Cerrado 08-oct: se acepta, y el tunneled es la mitigación.** Decisión de Edgar tras 24 min de `hbohd` en pantalla: «el stream se ve limpio mientras está de corrido». No se arregla en el cliente —libVLC falla igual, 47.99— y el tunneled, que es de fábrica, se adoptó precisamente porque elimina esos microcortes. **No es medible en la configuración que se publica** y eso no tiene arreglo de método: hace falta ver la entrega de fotogramas, y con tunneled no la ven ni el contador propio ni `SurfaceFlinger --latency` (§6); sin tunneled el canal se cae cada 4 s. Volverá a importar el día que una caja obligue a apagar el tunneled |

---

## Entradas

### [B] El primer envío: la clave de firma, y dos defectos de la propia preparación — 2026-11-01

**Síntoma:** ninguno. No hubo queja ni fallo observado: lo que había era la
clave de firma por generar y la ficha por rellenar. Los dos defectos salieron
de preparar eso, que es el argumento de `PLAY.md` §7 otra vez — publicar es un
instrumento de medida, y apuntarlo también lo es.

**Hipótesis:** que sólo faltaban accesos de Edgar y papeleo.

**Cambio:**

1. **`app/build.gradle.kts` lee `local.properties`.** No lo leía nadie:
   `findProperty` ve `gradle.properties`, los `-P` y las
   `ORG_GRADLE_PROJECT_*`, y `local.properties` es un archivo del plugin de
   Android pensado para `sdk.dir`. **Y los dos sitios que mandaban usarlo eran
   `PLAY.md` §1 y el propio mensaje de error del build**, así que la
   instrucción era circular: pones las cuatro propiedades donde dice la
   documentación, falla, y el error te devuelve al mismo archivo. Ocurría con
   la clave recién generada, en el único paso del proyecto que no se puede
   deshacer. De paso, **una propiedad en blanco cuenta ahora como ausente**,
   porque el archivo se deja preparado con las contraseñas vacías y `""` no es
   `null`: sin eso se habría firmado con contraseña vacía y el guardián no
   habría visto nada raro.
2. **La búsqueda de marca del IMPI, hecha.** `PLAY.md` decía que el nombre
   estaba verificado «sólo contra el buscador de las tiendas» y que eso no es
   una búsqueda de marcas. En MARCANET, por denominación y por fonética:
   «PALOMERA» da 10 registros y **ninguno en clase 38 ni 41**, pero la fonética
   encuentra **«LA PALOMERA», expediente 3666237, clase 38, "servicios de
   telecomunicaciones"**, presentada el 16/07/2026 — **solicitud en trámite**,
   sin concesión. El detalle y los dos riesgos separados, en `PLAY.md` §6.

**Prueba:** el `local.properties`, con el mismo archivo y el mismo keystore,
antes y después del arreglo. El IMPI, leído del registro público con el
instrumento que usa el examinador, no de una búsqueda web.

**Resultado:** sin el arreglo, `assembleRelease` se detiene con «no tiene clave
de firma»; con él, compila. Y con las contraseñas en blanco vuelve a
detenerse, que es lo que se quería. Sobre el nombre, **decisión de Edgar: se
sigue con Palomera y se envía** —no hay derecho concedido que lo impida y el
peor caso se arregla cambiando el nombre visible—, quedando abierto a propósito
preguntar a un abogado por la clase 41.

**Y una medida mía que no midió nada**, apuntada porque es el error que esta
bitácora existe para no repetir: la primera comprobación del `local.properties`
escondió la salida de `keytool`, que había fallado por una contraseña de cinco
caracteres. No existían ni el keystore ni el archivo, así que la compilación
falló por no tener ninguna propiedad y yo lo leí como «no se lee
`local.properties`». La conclusión coincidió por casualidad con la correcta.
Repetida desde cero.

**Estado:** cerrada

### [B] El selector de proveedor: la caja ya no pide una dirección que nadie sabe — 2026-10-30

La primera pantalla de toda instalación pedía «escribe la dirección del
servidor», y lo que hay que escribir es `http://192.168.1.10:8096`. Ningún
abonado sabe eso; el técnico que lo teclea por él se equivoca.

**Lo que se pidió era un desplegable con todos los proveedores, y eso no se
hizo**, por dos razones. La primera es comercial: un endpoint que enumere los
sites deja que cualquiera que instale la app —la competencia incluida— vea qué
ISPs son clientes, cuántos son y cuándo uno desaparece, y de paso entrega un
inventario de servidores Jellyfin. El repositorio es público: la dirección del
endpoint se sabe. La segunda es de arquitectura y la encontró la base de datos:
**`alias.host` es clave primaria**, así que un host pertenece a un site y sólo
a uno en todo el registro, y el día que dos ISPs tengan su Jellyfin en
`192.168.1.10` el segundo no se puede dar de alta. Un selector exige una
dirección pública y única por site; es una condición de despliegue que esta
función impone.

**Lo que se hizo es una cascada de tres**, con la misma forma que la de §6 y
por el mismo motivo —ninguna cubre todos los casos y la última no puede
fallar—:

| | cuándo entra | a quién sirve |
|---|---|---|
| por IP pública | el registro reconoce la red | el abonado en su casa. Cero teclado |
| por código | no la reconoce | los 12 probadores de la prueba cerrada, el técnico desde la oficina, datos móviles, CGNAT |
| escribir la dirección | **siempre** | la caja sin internet (§6), y el revisor de Google |

**El selector no inventa un camino de alta.** Lo único que hace es producir una
dirección y dársela a `ServerAddViewModel.addServer`, que es exactamente lo que
hace el campo de texto. Por eso el camino viejo queda intacto y el mensaje de
error de un fallo es el que ya conocíamos.

**Lo que protege el diseño, escrito para que nadie lo deshaga:** nunca se
devuelve más de un proveedor y no existe endpoint que liste —hay una prueba que
se pone roja si algún día aparece uno—; el código **no es un secreto** sino un
tope de velocidad, con cuatro dígitos aleatorios y 10 intentos por IP cada 15
minutos; y `X-Forwarded-For` **sólo se cree si quien habla está en
`AUTORIZADOR_PROXIES`**, porque esa IP decide qué proveedor se ofrece y
creérsela sería dejar que cualquiera elija. Sin proxys declarados no se cree
ninguna cabecera y todo cae al código: falla hacia el lado seguro.

**Tres defectos que encontró la suite del autorizador, no una relectura:**

1. el campo del formulario no podía llamarse `codigo` —ese nombre ya era el del
   TOTP con el que el panel confirma—, así que el alta de un site guardaba los
   seis dígitos del segundo factor como código del proveedor;
2. `generar_codigo` producía `B-0149` para un site llamado «B» y el validador
   lo rechazaba: el generador y el validador **no estaban de acuerdo**;
3. editar un site por un formulario sin ese campo **borraba el código**, que es
   el dato que los abonados de ese ISP tienen escrito.

**Un cambio sobre el plan aprobado:** decía un `ProveedorRepository` hermano, y
al escribirlo quedó claro que habría duplicado la conexión, los tiempos de
espera, el `installId` y la llamada a `RegistryTrust`. Es el mismo registro
contestando otra pregunta, así que vive en el mismo cliente con una
`abrirConexion()` compartida. Dos sitios donde poner la confianza son dos
sitios donde olvidarla, y la comprobación `e)` existe justo por eso.

**Medido:** 339 pruebas del autorizador en verde (20 nuevas), las 7
comprobaciones de `comprobar.py` incluidas las de unidad del módulo, y
`:app:compileDebugKotlin` limpio.

**Verificado en el emulador `tv34`, en es-MX, con el autorizador corriendo de
verdad** —uvicorn local, base propia, un site `demo` con código, rangos y
`servidor_url` apuntando al OVH—. Las cuatro ramas, mirando la pantalla:

| | lo que hizo |
|---|---|
| por IP (rango que cubre la del emulador) | «¿Eres cliente de Palomera Demo?» **sin teclear nada**; `porCodigo=false encontrado=true` |
| por código, `DEMO-4821` | lo mismo, y `porCodigo=true encontrado=true` |
| confirmar | añadió la dirección del demo y entró a su pantalla de cuentas |
| escribiendo la dirección a mano | igual que antes, el camino viejo intacto |
| **con el registro apagado** | «No pudimos consultar quién es tu proveedor», **no** «no existe» |

**Y mirar la pantalla encontró tres defectos que el compilador y las pruebas no
podían ver**, que es la misma lección que la entrada de más abajo:

1. **el foco se quedaba en el campo de la dirección** cuando la pantalla
   acababa de pedir el código. Con un mando eso son cuatro pulsaciones hasta
   lo que se pide. Ahora el foco va al código, **pero sólo si el abonado no ha
   empezado a escribir una dirección**: quitarle el cursor a media línea sería
   peor;
2. **el teclado de Leanback no se iba.** Tras aceptar el código se quedaba
   tapando media pantalla, y **seguía puesto en la pantalla siguiente**. En
   una tele eso es el botón de confirmar escondido detrás de una «Ñ»;
3. **el botón que lleva a esta pantalla seguía diciendo «Introducir dirección
   del servidor»** —de upstream, y en usted mientras el resto tutea—. Desde
   que detrás hay un selector ya ni describe lo que pasa: el abonado que no
   sabe ninguna dirección no pulsa un botón que le pide una. Dice «Conectar
   con mi proveedor».

Y una prueba nueva en el autorizador por el camino que de verdad va a ocurrir:
**una base parada en la migración 4 y con datos dentro**, que es lo que hay en
el VPS. El site y sus alias sobreviven al `ALTER TABLE` y las columnas nuevas
llegan en nulo.

**Estado: falta la validación en pantalla de Edgar, y es la del VOD.** Lo de
arriba comprueba que el selector funciona; lo que no comprueba —porque no lo
puedo comprobar yo— es que **entrar a una película siga igual** desde una
pantalla que ahora tiene lógica nueva. §4.7 lo pide y sigue pendiente.

Y **nada de esto está probado contra el registro de producción**: todo lo
medido es contra una instancia local con una base de prueba.

### [B] Y el comprobador tampoco veía el commit que estaba a punto de entrar — 2026-10-31

Hoy, escribiendo otra cosa, apareció que el conteo de la comprobación `a)` no
subía al tocar un archivo nuevo. La causa es de una línea y es la misma familia
que la entrada de abajo: **las comprobaciones `a)` y `b)` leían
`upstream-base..HEAD`.**

§4.7 las llama «verificación obligatoria **antes** de cada commit». Leyendo
`HEAD`, lo que miraban era el commit *anterior* —el que ya había pasado la
revisión— y lo que estaba a punto de entrar era invisible. Las otras cinco
comprobaciones leen los archivos del disco, así que el defecto era sólo de
estas dos; y son justo las dos que guardan el territorio de §4.7 y el
invariante del VOD.

**Medido, no deducido, con prueba y contraprueba.** Se añadió una línea a
`ui/playback/PlaybackController.java` —el archivo que §4 protege como
invariante, el más prohibido del proyecto— sin comprometerla:

| | antes | después del arreglo |
|---|---|---|
| con la línea en el árbol de trabajo | `✓ b) el camino de VOD, intacto` | `✗ b) el camino de VOD está tocado` |
| revertida | `✓` | `✓` |

El arreglo es quitar `..HEAD`, con lo que `git diff` compara contra el árbol de
trabajo y recoge lo preparado y lo no preparado, más un `git ls-files --others
--exclude-standard` para los archivos **nuevos**, que no los ve ningún `diff`.
El `.gitignore` es lo que mantiene fuera los productos de compilación.

Los comandos escritos en §4.7 llevaban el mismo defecto —de ahí salió el de la
herramienta— y se corrigieron en el mismo commit.

**La lección es la de la entrada de abajo, repetida:** un comprobador que no
puede salir en rojo ante el caso que existe para vigilar no respalda nada, y
que salga en verde no es noticia. La diferencia es que esta vez el defecto
estaba en *cuándo* mira, no en *qué* mira.

### [B] El comprobador no veía dos de los tres defectos de hoy — 2026-10-30

Los tres arreglos de la entrada siguiente los encontró **una captura de
pantalla**, y `comprobar.py` salió en verde las dos veces que se ejecutó entre
medias. Eso no es mala suerte: la comprobación `f)` **no podía verlos**, y por
construcción.

Su regla es «si `values/` ya no dice Jellyfin para una clave, ningún idioma
puede decirlo», y es buena porque no lleva lista que mantener. El precio es que
deja fuera dos cosas:

- **lo que dice `values/` mismo**, que es el idioma por defecto y la
  exención de la propia regla —ahí viven las frases que nombran al servidor
  del ISP, que §8 manda conservar—;
- **lo que no es una cadena.** El respaldo del subtítulo era un `?: "Jellyfin"`
  escrito a mano en Kotlin. Para un comparador de XML eso no existe.

La `g)` barre las dos rendijas: los literales con `Jellyfin` de `app/`,
`livetv/` y `app/build.gradle.kts`, y las cadenas de `values/` **que alguien
usa**, contra una lista donde cada excepción lleva escrito de quién habla. La
lista va con motivo y no con nombres a secas porque el trabajo no es acordarse
de ella: es contestar «¿de quién habla esta frase?» cada vez que aparece una
nueva.

**Y en su primera ejecución encontró un cuarto defecto, éste sin mirar nada:**
`ServerRepository` guardaba el nombre de un site cuyo Jellyfin no declara
`ServerName` como la cadena literal **«Jellyfin Server»** (dos sitios, el alta
y la recarga). Ese nombre se pinta en la lista de servidores y en el «Conectar
a …» de la pantalla de acceso, así que era el defecto del subtítulo entrando
por otra puerta — y el arreglo de `UserLoginFragment` **no lo tapaba**, porque
con ese respaldo el nombre no llega vacío sino relleno con la marca
equivocada. Cae ahora a la dirección, que además dice más. La tercera ruta
(`refreshServer`) caía a `server.name`, que no era un literal, pero aceptaba un
nombre en blanco: ahora también exige que no lo esté.

**Lo medido, y con qué:** el barrido completo sobre el árbol de hoy da **4
literales** con `Jellyfin` en los fuentes —dos de `ServerRepository`, ya
corregidos, y dos valores de diagnóstico de `LiveTvCatalog`— y **8 cadenas de
`values/` que lo dicen, de las cuales 6 están vivas y las 6 hablan del servidor
del ISP** (`crash_report_toast`, `server_unsupported_notification`,
`server_setup_incomplete`, los dos `pref_report_device_profile_*` y el
`livetv_legal_affiliation` que §8 exige que esté). Las otras dos son
**huérfanas**: `login_quickconnect_step_1`, que se quedó sin referencia el
27-oct al apuntar los layouts de acceso a cadenas propias, y
`licenses_link_description`. Se dejan pasar a propósito —borrarlas agrandaría
el diff contra upstream y nadie las ve—, pero si un rebase las vuelve a
enganchar, la `g)` salta.

**Lo que la `g)` no ve, escrito para que nadie se confíe:** una frase cosida a
trozos en tiempo de ejecución; un nombre que llegue **del servidor**, que es
justo el caso del `serverName` y la razón de que su respaldo sea la dirección;
y el literal en minúscula, que es el paquete, el `namespace` y las URLs del
upstream, y que §8 no toca.

**Las dos ramas se ejercitaron en los dos sentidos**, que es lo que hace valer
un instrumento: la de literales falló de verdad con el «Jellyfin Server» antes
de corregirlo, y la de cadenas se probó quitando a mano una clave de la lista
—`crash_report_toast`— y comprobando que salta, y volviéndola a poner.

**Estado:** `comprobar.py` en verde con la séptima comprobación,
`:app:compileDebugKotlin` limpio. El arreglo de `ServerRepository` **no está
validado en pantalla y no se puede**: Jellyfin rellena `ServerName` con el
nombre de la máquina, así que la rama del respaldo no se ha visto ocurrir
nunca. Es una defensa, no una corrección medida, y así queda escrito.

### [B] La primera pantalla, mirada con lupa — 2026-10-30

Tres defectos de la pantalla de acceso, encontrados **mirando las capturas de
la ficha** en un release en es-MX. Ninguno lo habría encontrado leyendo el
diff: dos son de aspecto y el tercero es un respaldo que sólo se pinta en un
caso raro.

**1. `UserLoginFragment` caía a la cadena literal `"Jellyfin"`.** El subtítulo
es «Conectando a %1$s» y el respaldo era el nombre del upstream, o sea la app
llamándose Jellyfin donde §8 menos lo permite. Se pinta cuando el servidor no
trae nombre —`Server.name` no es nulo pero sí puede venir vacío— y también
mientras `server` es nulo, que es un fotograma de cada apertura.

**La comprobación `f)` no podía verlo**, y conviene tenerlo claro: vive en
Kotlin, no en los XML, y `f)` compara idiomas contra `values/`. Un barrido de
literales «Jellyfin» en `app/src/main/java` y `livetv/src/main` da sólo dos
resultados más y los dos son correctos: uno describe el servidor del ISP y el
otro es una etiqueta de diagnóstico («derivada de Jellyfin»). Las dos cadenas
de `values/` que llamaban Jellyfin a la app —`licenses_link_description` y
`login_quickconnect_step_1`— **están muertas**: no las referencia nadie desde
el 27-oct.

**2. El velo de esa pantalla dejaba una costura a la mitad exacta.** El
`ImageView` del velo iba de `parent` a la guía del 50 %, así que a 1920 px
había un borde duro en x=960. Medido barriendo la fila y=300 de la captura:

| | antes | después |
|---|---|---|
| saltos de color en la fila | **1, de siete niveles, en x=960** | 7, de un nivel, repartidos en 850 px |
| fondo a la izquierda | #090909 | #090909 |
| fondo a la derecha | #101010 | #101010 |

Es un resto de un diseño que da por hecho una imagen de fondo del servidor
detrás: con imagen, el velo hace falta para leer el texto; sin ella —un site
recién instalado— lo único que aporta es la costura. El degradado sirve a los
dos. El `0x74` no se toca: es lo que ya funcionaba sobre una imagen y no hay
ninguna medida sobre fondo real que justifique cambiarlo.

**3. «Introduzca la dirección del servidor» encima de «Por favor,
introduce…».** Usted y tú en la misma pantalla, la primera de toda
instalación, en el único mercado donde se publica. Van a cadenas `livetv_`
por lo mismo que los layouts de acceso el 27-oct: corregir `values-es-rMX`
las perdería en el próximo rebase y nada avisaría.

**Lo que esto dice del método.** Las tres salieron de abrir las capturas y
mirarlas, no de leer código. `PLAY.md` dice que publicar es un instrumento de
medida; sacar las capturas resulta ser otro, y más barato.

### [B] El velo de la barra estaba, pero caía encima del texto — 2026-10-30

**Cómo apareció.** Sacando las capturas de la ficha con un release de verdad.
El pendiente 85 lo había anotado el 29-oct como «la barra no lleva velo», de
vista y sin medir. **Lo llevaba.** Al abrir el archivo para añadírselo, ahí
estaba el `Brush.verticalGradient`, con su comentario explicando por qué un
velo degradado y no un bloque opaco.

**Lo que sí pasaba, medido.** El degradado iba de transparente a 0,55 en el
**45 %** de la altura de la barra y de ahí a 0,88 abajo. La barra mide ~650 px
en 1080p, así que la subida ocupaba ~290 px — y el número, el nombre, el
título y las horas viven en los primeros 270. El desvanecido pensado para que
el borde de arriba no recortara la imagen estaba, en la práctica, puesto
debajo del texto más grande.

Medido sobre la captura, en la banda cian de la derecha —sin letras— y
tomando el **máximo** de la franja a cada altura, porque el patrón de la carta
de ajuste se mueve y una columna sola da lecturas bajas que no son velo:

| altura | velo antes | velo después |
|---|---|---|
| y=420 (borde de la barra) | 1,00 | 1,00 |
| y=575 (nombre del canal) | 0,71 | 0,27 |
| y=807 («Luego») | 0,37 | 0,19 |
| y=991 (pistas de tecla) | 0,20 | 0,13 |

Y el contraste WCAG proyectado a **vídeo blanco a pantalla completa**, que es
el peor caso y es alcanzable —nieve, un plató de noticias, unos créditos—:

| | antes | después | suelo |
|---|---|---|---|
| número y nombre del canal | 2,03 | 9,74 | 3,0 |
| hora de inicio y fin | 1,66 | 7,33 | 4,5 |
| título del programa | 4,00 | 11,37 | 3,0 |
| «quedan N min» | 1,58 | 5,49 | 4,5 |
| «Luego» | 2,50 | 6,09 | 4,5 |
| título de lo que viene | 3,45 | 8,64 | 4,5 |
| «cambiar de canal» | 4,86 | 7,01 | 4,5 |

**Lo que no se arreglaba con más velo.** `tintaApagada` (`#BDBDBD`) y
`tintaSutil` (`#9DA1A6`) se eligieron contra los tres fondos de la sección, el
más claro `#2E2E31`, y ahí la tabla de `LiveTvPaleta` se cumple. Sobre vídeo
no: para subir `#9DA1A6` a 4,5:1 contra blanco hace falta dejar el fondo por
debajo de 51, o sea un velo de 0,80 sobre el 60 % de la pantalla. Eso ya no es
un velo, es una caja negra encima de la emisión.

La salida es que **sobre vídeo la tinta sea blanco con alfa**: se compone con
lo que haya detrás, así que sube cuando el fondo sube. Dos nombres nuevos en
la paleta, `tintaApagadaSobreVideo` (0,78) y `tintaSutilSobreVideo` (0,62),
que **no sustituyen a los grises** —en la rejilla, la guía y los paneles el
fondo lo ponemos nosotros y un gris fijo es más estable que un alfa—.

**El mismo defecto estaba en el overlay de diagnóstico**, con su pastilla a
`black@0.55`: fondo 115 sobre blanco, ninguna de las dos tintas llegaba. Sube
a 0,80 y usa las tintas nuevas. No lo ve un abonado, pero se lee en una tele
durante una medición, que es cuando más caro sale no leerlo.

**Lo que esta medida no cubre.** Un fotograma, un emulador, un canal. La
proyección a blanco es aritmética sobre el velo medido, no una captura sobre
vídeo blanco real: lo que está medido es **el velo**; el contraste es
calculado a partir de él. Y la carta de ajuste no es emisión de verdad — pero
esta vez eso ya no importa, porque lo que se midió fue la atenuación del velo,
que no depende de lo que haya debajo.

### [B] La oferta de código de la GPL-2.0, cumplida — 2026-10-29

**Qué estaba mal.** Dos cosas que pedían el mismo dato y llevaban semanas
esperándolo:

- la pantalla de Información decía «El código fuente de ambos está disponible
  bajo sus respectivos términos». Dice que **existe**; no dice **dónde**. La
  GPL-2.0 pide acompañar el binario con el código o con una oferta escrita de
  entregarlo, y una oferta sin dirección no es una oferta;
- los dos informes que la app sube al servidor del ISP —el de fallo y el de
  capacidades— llevaban en su cabecera
  `client_repository: https://github.com/jellyfin/jellyfin-androidtv`, o sea
  el upstream. Quien leyera un informe de **esta** app iba al repositorio de
  otro proyecto.

**El repositorio.** `https://github.com/Kataliziador/palomera`, público, con
el historial completo. Tres cosas que no eran obvias al crearlo:

1. **El clon era superficial** (profundidad 1, del 22-sep), así que el commit
   raíz apuntaba a un padre inexistente y GitHub rechazó el empuje. Se
   completó con `git fetch --unshallow upstream` en vez de injertar la raíz:
   injertarla reescribe todos los SHA, y esta bitácora cita commits por hash.
2. **El README era el del upstream** —«Jellyfin Android TV / Part of the
   Jellyfin Project», con su logotipo— y ésa iba a ser la primera página que
   viera quien siguiera el enlace del aviso legal. Reescrito: qué es Palomera,
   que **no está afiliada al proyecto Jellyfin**, enlace al upstream, GPL-2.0 y
   la LGPL-2.1 de libVLC. La atribución se conserva; lo que se quita es
   presentarnos como ellos.
3. **Barrido de secretos sobre todos los objetos del historial** antes de
   empujar, no sobre el árbol de trabajo: cero claves privadas y cero tokens.
   Los `.pem` que aparecen son raíces públicas de ISRG y fixtures de prueba.
   Lo único que queda expuesto es `test`/`test` contra el Jellyfin de la
   oficina, que
   es una dirección privada e inalcanzable desde internet.

**Y está bajo una organización, no bajo una cuenta personal.** No es
cosmética: la oferta escrita de la GPL-2.0 tiene que seguir siendo válida
**tres años** por cada binario distribuido, y esa dirección queda impresa
dentro de cada APK instalado en una caja que nadie va a actualizar a mano. Un
repositorio personal muere con la cuenta; una organización admite varios
propietarios.

**Cambio.** La dirección **no se escribe en la cadena**. Son tres sitios que
la necesitan, que es exactamente el reparto con el que el nombre del cliente
acabó mal durante un mes (§8). Vive en **`BuildConfig.CLIENT_REPOSITORY`**,
declarada en `app/build.gradle.kts` al lado de `CLIENT_NAME`:

| sitio | antes | ahora |
|---|---|---|
| `livetv_legal_licenses` | sin dirección | `%1$s`, que rellena `about.kt` |
| `TelemetryService.kt:102` | el upstream | `BuildConfig.CLIENT_REPOSITORY` |
| `deviceProfileReport.kt:76` | el upstream | `BuildConfig.CLIENT_REPOSITORY` |

Si el repositorio se mueve, se cambia una línea.

**Prueba, y por qué no bastaba compilar.** La primera redacción compilaba,
estaba en el APK —`aapt2 dump strings` la encontraba entera— y **en pantalla
salía cortada**: la fila de Información da cuatro líneas y el texto se comía
justo el final, que era dónde está el fuente de libVLC. La LGPL-2.1 también
obliga a ofrecerlo, así que eso no podía quedar fuera de la pantalla. Se
reescribió a 123 caracteres y ahora entra completo:

> Derivada de jellyfin-androidtv, bajo GPL-2.0. Incluye libVLC de VideoLAN,
> bajo LGPL-2.1. Código fuente: https://github.com/Kataliziador/palomera y
> videolan.org

Verificado leyéndolo en Ajustes → Información en el emulador `tv34`. Una
muestra y un dispositivo. **Un aviso legal que el compilador da por bueno
puede ser ilegible en la tele**, y eso no lo ve ninguna prueba de unidad.

**Lo que no cierra esto.** La oferta es del código **correspondiente al
binario**, y hoy no hay forma de saber qué commit produjo qué versión: hay que
etiquetar en el repositorio el commit de cada versión que se publique en Play.
Anotado en `PLAY.md` §5.

**Estado:** cerrada.

### [B] En español la app se presentaba como Jellyfin — 2026-10-29

**Síntoma.** La primera pantalla de toda instalación decía **«¡Bienvenido a
Jellyfin!»**. No en inglés: en inglés decía «Te damos la bienvenida a
Palomera», que es lo que había mirado todo el mundo.

**Cómo apareció.** Buscando sacar las capturas de la ficha se arrancó el
emulador de TV y se le puso el idioma en **es-MX**, porque la ficha es de
México. El texto cambió al reiniciar. Hasta ese momento el emulador estaba en
inglés y la caja de pruebas también, así que el fallo llevaba desde el 27-oct
sin que lo viera ningún instrumento.

**Causa.** Las cadenas de marca se corrigieron en `values/strings.xml`, que es
el idioma por defecto, y en `values-es/` y `values-b+es+419/`. El upstream trae
las suyas traducidas a **cuarenta y tres idiomas**, y Android resuelve
`es-MX` en `values-es-rMX` **antes** que en `values-es`. O sea: el único
mercado donde se publica era precisamente el que seguía leyendo el texto viejo.

Es exactamente la trampa que `CLAUDE.md` §4.7 ya describe para los pasos del
código de acceso —«sobrescribir en `values/` habría dejado el texto viejo en
los otros treinta y nueve»— aplicada a seis cadenas donde nadie la aplicó.

**Alcance medido.** Criterio automático, sin lista a mano: una clave está mal
si `values/` **ya no** dice Jellyfin y algún idioma sí. Lo que nombra al
servidor del ISP —«este servidor usa Jellyfin %1$s»— lo dice también `values/`
y por eso no sale, que es lo que §8 manda conservar.

| clave | idiomas | qué decía en es-MX |
|---|---|---|
| `login_help_description` | 42 | «Jellyfin requiere de un servidor… visita docs.jellyfin.org» |
| `no_network_permissions` | 42 | «Jellyfin requiere permisos de acceso a red» |
| `searchable_hint` | 41 | «Buscar en Jellyfin» |
| `welcome_title` | 41 | «¡Bienvenido a Jellyfin!» |
| `app_notification_beta` | 39 | «Gracias por participar en el programa beta de Jellyfin» |
| `pref_screensaver_inapp_enabled_description` | 38 | «el salvapantallas de Jellyfin» |
| `who_is_watching` | 1 (ko) | «Elige un perfil para usar Jellyfin» |

**244 cadenas en 43 ficheros de idioma.**

**Cambio.** Se **quita** la cadena del idioma, no se traduce. Sin ella, Android
cae a `values-es` y luego a `values/`, que ya dicen lo correcto. Sólo toca
`res/values*/strings.xml`, categoría que §4.7 ya admite: **ni una línea de
código y ningún archivo nuevo fuera del módulo**.

**Y una comprobación nueva, `f)`, en `herramientas/comprobar.py`,** porque esto
no se arregla una vez: un rebase vuelve a traer las traducciones del upstream y
el fallo regresa callado. La regla no lleva lista que mantener —«si `values/`
ya no lo dice, ningún idioma puede decirlo»— así que un mensaje nuevo del
upstream que hable del servidor del ISP no la hace saltar.

**Prueba.**

1. Contraprueba del instrumento: se devolvió `welcome_title` a
   `values-es-rMX/` y `f)` falló señalando esa clave y ese idioma; al quitarla,
   verde. El comprobador **puede ver el caso contrario**.
2. En pantalla, emulador `tv_1080p` con Android 5.1 en es-MX: antes
   «¡Bienvenido a Jellyfin!», después «Te damos la bienvenida a Palomera».
   Una muestra, un idioma y un dispositivo; las otras 243 cadenas están
   comprobadas por el análisis de recursos, **no vistas en pantalla**.

**Lo que esto no arregla.** Las traducciones de upstream que quedan siguen sin
revisar para cualquier otra cosa; lo que se garantiza es sólo el nombre.

**Estado:** cerrada.

### [B] Play habría escondido la app a las cajas sin WiFi — 2026-10-29

**Síntoma.** Ninguno visible, y ése es el problema: se encontró leyendo el AAB
de hoy con `aapt2 dump badging`, no usando la app. Entre las líneas de
características salía ésta:

```
uses-implied-feature: name='android.hardware.wifi'
  reason='requested android.permission.ACCESS_WIFI_STATE permission'
```

**Qué significa.** Un permiso puede *implicar* un requisito de hardware que
nadie escribió en el manifiesto, y Play usa esos requisitos para decidir a qué
dispositivos les aparece la ficha. Con `android.hardware.wifi` **obligatorio**,
una caja de televisión sin radio WiFi —es decir, un decodificador de ISP
conectado por Ethernet, que es exactamente nuestro cliente— no habría
encontrado la app en la tienda. No hay error, no hay rechazo y no hay aviso: la
ficha simplemente no sale.

**Por qué estaba ahí.** Viene del upstream, con la supresión al lado:

```xml
<uses-permission android:name="android.permission.ACCESS_WIFI_STATE"
    tools:ignore="LeanbackUsesWifi" />
```

`LeanbackUsesWifi` es la regla de lint que avisa **de esto exactamente**. El
`tools:ignore` calla a lint; no calla a la tienda.

**Cambio.** Una declaración en `app/src/main/AndroidManifest.xml`:

```xml
<uses-feature android:name="android.hardware.wifi" android:required="false" />
```

No va detrás de un interruptor y no hace falta: **ningún `uses-feature` se
consulta en tiempo de ejecución**. No decide qué hace la app, sólo a quién le
aparece. El permiso se conserva — se usa de verdad, y seguirá funcionando igual
donde haya WiFi.

**Prueba.** `aapt2 dump badging` sobre el APK de depuración reconstruido. Una
muestra, pero el instrumento es el mismo que imprimió lo contrario una hora
antes, así que sí podía ver el caso negativo:

| antes | después |
|---|---|
| `uses-implied-feature: name='android.hardware.wifi'` | — |
| — | `uses-feature-not-required: name='android.hardware.wifi'` |

**Lo que esto no prueba.** Que el filtro de Play se comportara como dice su
documentación: eso es **inferido**, no medido, y sólo se podrá comprobar
mirando el catálogo de dispositivos de la Play Console después del primer
envío. Lo medido es lo que el manifiesto compilado declara.

**Registrado en `CLAUDE.md` §4.7** como la octava categoría permitida fuera del
módulo: los `uses-feature` del manifiesto, que hasta hoy sólo admitía sus
atributos `icon`, `banner` y `label`.

**Estado:** cerrada.

### [B] El `config.json` y la guía se bajaban sin las raíces que llevamos dentro — 2026-10-28

**Qué estaba mal.** Desde el 05-oct la app lleva dentro cuatro raíces de ISRG
porque **Android no trae ninguna hasta la 7.1.1**, y `minSdk` es 21: sin ellas,
una caja de Android 5.0 a 7.1.0 no valida el certificado de Let's Encrypt del
registro y **nunca entra a TV en vivo, sin dar error visible**. Eso se arregló
entonces para el registro, y el 08-oct para el logo de la marca.

Faltaban dos, y una no la había contado nadie:

| conexión | la pide | estado antes |
|---|---|---|
| registro | `RegistryRepository` | **con** confianza (05-oct) |
| logo de la marca | `LogoLoader` | **con** confianza (08-oct) |
| `config.json` | `ConfigRepository` | **sin** |
| XMLTV de la guía | `EpgRepository` | **sin**, y sin que nadie lo supiera |

Las dos últimas abren `HttpURLConnection` igual que el registro. En la LAN del
ISP van por `http` y da lo mismo; un site que publique el `config.json` o el
puntero del XMLTV hacia fuera con un certificado de Let's Encrypt se llevaba el
fallo entero, y el síntoma no se parece a un problema de TLS: la caja entra a
Jellyfin, consigue autorización y **la sección de canales aparece vacía**, o con
la guía vacía, mientras las modernas del mismo site funcionan.

**Cómo se encontró, que es la parte que importa.** El `config.json` estaba
anotado en `LIVETV_PLAN.md` §B9 desde el 02-oct, **sin tachar y sin arreglar
durante tres semanas**: «el arreglo debe cubrir las dos conexiones, no solo la
del registro». No lo encontró una prueba —la confianza estaba bien construida y
probada desde el 05-oct— ni un fallo en la caja: lo encontró releer el plan.

Y la EPG no la encontré yo. Al añadir la comprobación `e)` a
`herramientas/comprobar.py` —que exige que todo archivo de `livetv/` que abra
una conexión nombre `RegistryTrust.aplicarA`— **falló en su primera ejecución
señalando `EpgRepository.kt`**, que no estaba ni en el plan ni en mi lista. El
puntero del XMLTV lo pone el `config.json` del site (§6), así que es tan público
como él.

**El arreglo, y por qué no son tres líneas repetidas.** El fallo no era de
lógica: era de **olvido**, y el olvido venía de que la decisión «¿esta conexión
necesita las raíces incluidas?» estaba escrita a mano en cada cliente. Ahora hay
un punto único:

```kotlin
fun aplicarA(conexion: URLConnection, context: Context) =
	aplicarA(conexion) { socketFactory(context) }

internal fun aplicarA(conexion: URLConnection, fabrica: () -> SSLSocketFactory?) {
	if (conexion !is HttpsURLConnection) return
	fabrica()?.let { conexion.sslSocketFactory = it }
}
```

La fábrica entra **perezosa** a propósito: en claro no se construye la confianza,
que son cuatro certificados leídos de los recursos en cada sintonía y en la LAN
eso es siempre. Y el encabezado de `RegistryTrust.kt` decía «se aplica **solo a
la conexión con el registro**», que ya era falso cuando se escribió —el logo la
usaba— y es justo el tipo de comentario que hace que nadie vuelva a mirar, como
en el pendiente 83. Corregido a la regla que de verdad gobierna: **todo lo que
puede llegar por TLS desde fuera de la LAN del ISP, y nunca la confianza global
de la app.**

**Cómo está verificado, y qué no lo está.** Tres pruebas nuevas en
`RegistryTrustTest` (8 en total, todas en verde): a una conexión TLS se le pone
la fábrica; una en claro no se toca **y no llega a construir la confianza**; y si
la confianza no se pudo construir, la conexión se queda con la del sistema en vez
de reventar. **Y la contraprueba**: vaciando el cuerpo de `aplicarA` la primera
falla —`tests=8 failures=1`—, así que el instrumento ve el resultado contrario.

Lo que **no** es una medida nueva: que Conscrypt de API 22 acepte la cadena. Eso
se verificó el 05-oct para el registro, en el emulador de API 22, y el
`config.json` y la EPG pasan ahora por **el mismo código**; que funcionen ahí
está **inferido**, no medido. La cadena real de `authjelly.satmx.net` sí se
valida contra las raíces empaquetadas en cada ejecución de las pruebas, y un
autofirmado con el nombre del registro sigue siendo rechazado.

`comprobar.py` queda con cinco comprobaciones y en verde después del commit.

**Para el otro proyecto:** `INTEGRACION_CANALES.md` §3 lleva la consecuencia que
el autor del servicio de canales necesita —puede servir por HTTPS con Let's
Encrypt y ya vale para las cajas viejas, un autofirmado sigue sin valer en
ninguna, y otra autoridad hay que probarla en una caja anterior a 7.1.1—. Va en
este mismo commit, que es lo que manda la regla de sincronía de §1.

---

### [B] Pendiente 81: repetido el experimento de zapeo, y la brecha entre motores era el tunneled — 2026-10-27

**Qué faltaba.** El 22-oct se arregló que los dos motores emitieran
`frames.first` en el primer fotograma **pintado** —antes libVLC lo emitía al
crear la salida de vídeo, que es otra cosa—, pero la comparación de §10 seguía
viniendo de 49 zapeos de Media3 y **ninguno** de libVLC. El pendiente pedía
rehacer el experimento del 20-oct.

**Método, copiado del 20-oct:** zapeo con las flechas **dentro del
reproductor**, 7 s entre cada uno, ventana de canales sin ninguno «sin señal»
para no caer en el 210, que expulsa (pendiente 82). **Cuatro corridas de 25-26
zapeos, 94 muestras.** El guion está en el scratchpad de la sesión.

**Lo que NO reproduce del 20-oct, y hay que leerlo antes de comparar:** aquello
fue sobre una APK de **release** y esto es **debug**, porque la clave de firma
sigue pendiente de Edgar. Los 1 459 ms de entonces y los de aquí **no son
comparables en absoluto**; lo que sí vale es la comparación entre condiciones,
porque las cuatro corridas usan la misma APK, la misma caja y la misma ventana.

**Ventana baja (101-122 y alrededores), misma caja, mismo build:**

| condición | motor | n | p50 | p95 |
|---|---|---|---|---|
| camino real | Media3 (tunneled de fábrica) | 21 | **612 ms** | 942 ms |
| camino real | libVLC (`estrellassd`, MPEG-2) | 4 | **379 ms** | 432 ms |
| libVLC forzado | libVLC | 25 | **347 ms** | 473 ms |
| tunneled apagado | Media3 | 21 | **374 ms** | 462 ms |

Y la ventana alta (201-502), para contrastar: Media3 716 / 971, libVLC forzado
366 / 707.

**El resultado que no esperaba.** libVLC parecía el doble de rápido que Media3
en todos los canales, con los dos eventos midiendo ya lo mismo. **No era el
motor: era el tunneled.** Apagándolo, Media3 baja de 612 a 374 ms y **empata**
con libVLC (347-379). O sea que el tunneled cuesta **~240 ms de mediana y ~480
de p95 por zapeo**.

**Esto NO es un argumento para apagarlo, y conviene decirlo aquí mismo**, porque
el número invita: la entrada del 08-oct midió el otro platillo —1,6 min sin
tunneled dieron **15 rebuffers** y el offset trepando a 20,7 s, contra 0
rebuffers en 20,4 min con él—. 240 ms al zapear es barato comparado con un canal
que se corta cada cuatro segundos. Lo que sí hace es **matizar `CLAUDE.md` §6**,
que dice «sin penalización de zapping»: eso se concluyó comparando arranques en
frío de 1,1-1,5 s, y en zapeo en caliente la penalización existe y está medida.

**Contra §10:** las cuatro condiciones quedan muy por debajo del **objetivo**
—p50 < 2 s, p95 < 3 s—, no solo del aceptable. Y el caso que preocupaba al
pendiente 81 —«los SD MPEG-2 de cualquier site con cajas sin ese decoder van
todos por libVLC, así que el zapping del caso mayoritario está sin medir y
parecería excelente»— queda medido: `estrellassd`, que es el único MPEG-2 del
lineup y en esta caja va por libVLC porque su decoder está vetado, da **379 ms
de mediana** por el camino real. Es excelente de verdad, no por el instrumento.

**Dato que valida la corrección del 22-oct:** el primer fotograma de libVLC
llega **166 ms de mediana después** del `Vout` (mín 99, máx 431, n=51). Sin el
sondeo, libVLC seguiría reportando ~180 ms en vez de ~347, y la mitad del
número sería ficción.

**Lo que este trabajo NO cierra del 81:** el camino de
`frames.sinImagenTrasVout` sigue sin ejercitarse. Haría falta un stream que cree
salida de vídeo y no pinte, y no hay ninguno a mano.

**Y una trampa del método, por si alguien repite el experimento:** la primera
corrida midió **0 de 24** y la segunda **2 de 24**. La primera porque la
navegación a ciegas pulsaba ATRÁS esperando soltar el buscador y, cuando el
buscador no tenía el foco, salía de la sección entera y acabó en el VOD —el
camino de foco **cambia con el contenido**, una corrida pasa por el buscador y
otra por la fila de la guía—. La segunda porque el logcat se leía al terminar, y
con el latido escribiendo cada 2 s el anillo del dispositivo se da la vuelta
antes de que acabe el experimento: hay que **grabar en continuo**.

### [B] Pendiente 83: el motor libVLC decía no saber cosas que sí publica — 2026-10-27

**El comentario era la causa.** `VlcLiveEngine.stats()` afirmaba que libVLC «no
expone el nombre del decodificador activo, ni fotogramas perdidos, ni la
ventana DVR, ni el offset al directo», y por eso esos campos iban en cero. De
los cuatro **el segundo era falso**, y como el comentario parecía cerrar el
asunto nadie volvió a mirar en semanas.

**Verificado con `javap` sobre el binding real** (`libvlc-all-3.6.5-api.jar`,
`IMedia$Stats`): **quince** campos públicos, no los seis que decía la fila del
pendiente. Entre ellos `displayedPictures`, `lostPictures`, `lostAbuffers`,
`demuxCorrupted`, `demuxDiscontinuity`, `readBytes`, `decodedVideo`.

**Por qué importaba:** por este motor van **todos los SD MPEG-2 de una caja sin
ese decoder**, que es el caso mayoritario del despliegue real, y una sesión con
lluvia por ese camino no dejaba ni un número.

**Lo que se publica ahora**, en `stats()`, en el latido y en el overlay:
`droppedFrames`, `measuredFps` (por diferencia de `displayedPictures` entre
latidos, que es la misma definición que usa Media3) y tres campos nuevos de
`EngineStats` —`demuxCorrupted`, `demuxDiscontinuity`, `lostAudioBuffers`—
**nullables a propósito**: Media3 no publica nada equivalente y un cero diría
«no hubo» donde la verdad es «nadie miró».

**Medido en la Skyworth, `estrellashd`, libVLC forzado, tres corridas:**

| | camino normal | 60 % segmentos truncados | camino normal otra vez |
|---|---|---|---|
| `fps` | 13-18 | 13-19 | 18-21 |
| `discontinuidades` | 0 | 22-27 | **15-17** |
| `audioPerdidos` | 0 | 4-5 | 7 |
| `corruptos` | 0 | 0 | 0 |

**La tercera corrida refuta la lectura fácil de las dos primeras**, y por eso
está en la tabla: los contadores **se mueven** —que es lo único que había que
demostrar— pero **todavía no distinguen** un canal sano de uno degradado. Hacen
falta varias corridas por condición antes de apoyar nada en el número. Escrito
así en el propio campo.

**`demuxCorrupted` no se ha visto moverse nunca.** Truncar segmentos produce
discontinuidad, no bloques corruptos. Ejercitarlo pide el golden sample con el
bit de error de transporte (`herramientas/corromper-ts.py --tei`) servido en
bucle; `herramientas/lluvia.py` no corrompe bits **a propósito** y su propio
encabezado dice por qué. Queda como lo que sigue.

**Un campo que se intentó y se retiró:** el bitrate del canal desde
`readBytes`. Medido en la caja, **no sirve**: sobre HLS el contador no avanza
entre latidos aunque `displayedPictures` y `lostPictures` sí lo hagan, y salía
`0 kbps` toda la sesión. Un cero ahí habría dicho «el canal va a cero», que es
una medida falsa, así que no se publica. `inputBitrate` y `demuxBitrate` se
descartaron antes por venir como `float` sin unidad documentada.

**Una observación que el instrumento produjo en su primera corrida y que no se
ha explicado:** `estrellashd` por libVLC marca **13-21 fps** mostrados, no ~30,
y en la primera corrida `lostPictures` subía a un ritmo parecido al de las
imágenes mostradas. No se sabe si es pérdida real, semántica del contador o
efecto de forzar libVLC en un canal que en producción iría por Media3. Se juzga
comparando con el `measuredFps` de Media3 en el mismo canal, que es la medida
que falta.

**Nota de modo:** tratado como **Modo B**. Leer contadores que libVLC ya
publica y escribirlos en el latido y el overlay no toca decodificación, red,
buffers, render ni recuperación. La fila del pendiente lo etiquetaba **A**.

### [B] La app se presentaba al servidor como «Jellyfin Android TV» — 2026-10-27

**Síntoma:** en la lista de sesiones y de dispositivos del Jellyfin del ISP, la
app aparecía como `Jellyfin Android TV`. Salió midiendo F0 del panel de
abonados, mirando `/Sessions` del servidor de pruebas — no se buscaba.

**Por qué importa más que una cadena:** esa lista es justo lo que el panel le
enseña al operador para confirmar un alta (`panel-abonados/docs/DISENO.md`
§6.2). Un operador que lee «Jellyfin Android TV» no sabe si lo que acaba de
entrar es la caja que vendimos o el teléfono del abonado. Y es §8 sin cumplir
del lado contrario al habitual: no es nombrar el software del ISP —eso §8 lo
exige—, es la app llamándose Jellyfin a sí misma.

**Estaba escrito a mano en tres sitios que hablan con el mismo servidor**, y
arreglar uno dejaba el nombre viejo en los registros del site:
`di/AppModule.kt` (el `ClientInfo` del SDK), `telemetry/TelemetryService.kt`
(la cabecera `Authorization` del informe de fallo y su encabezado `client:`) y
`util/profile/deviceProfileReport.kt` (el mismo encabezado del informe de
capacidades). Los dos informes no van al proyecto Jellyfin: van al Jellyfin del
ISP por `clientLogApi.logFile`. Ahora los tres leen `BuildConfig.CLIENT_NAME`,
declarado en `app/build.gradle.kts`.

**Medido en la caja real contra Jellyfin 12.0.0**, instalando y entrando con
contraseña:

- `/Sessions` → `Client='Palomera (debug)'`, `v=0.0.0-dev.1`;
- `/Devices` → el registro del aparato **se actualiza en su sitio**: el mismo
  `deviceId` que antes decía `Jellyfin Android TV (debug)` pasó a decir
  `Palomera (debug)` al reautenticarse. O sea que los sites que ya tienen la
  app instalada no arrastran el nombre viejo.

**Y un hallazgo de paso que le toca al panel, con su límite:** mientras la app
corría apareció en `/Sessions` una **segunda** sesión, con otro `deviceId`, que
`/Devices` no tenía —`/Devices/Info` devolvió `404`— y que desapareció al parar
la app. O sea que `/Sessions` puede listar algo sobre lo que el panel no puede
actuar, y `/Devices` no. Para la confirmación de §6.2 la lista buena es
`/Devices`, que es la que el diseño ya usa. **Una muestra, y el mecanismo es
inferido, no medido:** no se estableció de dónde sale esa sesión.

**Queda mal y no se puede arreglar hoy:** la línea vecina de esos dos informes,
`client_repository: https://github.com/jellyfin/jellyfin-androidtv`, apunta al
upstream y no a nuestro fork. Se corrige con la misma URL pública que espera
`livetv_legal_licenses` (`PLAY.md` §5), pendiente de Edgar.

### [B] La primera pantalla deja de mandar al abonado a instalarse Jellyfin — 2026-10-27

**Síntoma:** al estrenar una caja, lo primero que la app enseñaba era *«1. Abra
la aplicación Jellyfin en su teléfono o navegador e inicie sesión con su
cuenta»*, con un código de seis dígitos debajo. Salió mirando el escenario
completo de un abonado nuevo, no de una prueba de regresión.

**Por qué era un defecto y no una molestia:** nombra a Jellyfin como el sitio
al que el abonado tiene que ir, que es justo lo que §8 prohíbe, y describe una
operación que ningún abonado va a hacer —no tiene esa app, no sabe que tiene
una cuenta—. Es la primera pantalla de **toda** instalación. Y obliga a
escribirle al revisor de Google una instrucción para que la app no le parezca
rota.

**Lo que se encontró leyendo:** `UserLoginFragment.kt:74` arranca siempre en
Quick Connect salvo que le pasen `ARG_SKIP_QUICKCONNECT`, y ese argumento está
declarado en la línea 31 y **no lo pasa nadie** — los dos sitios que crean el
fragmento (`ServerFragment.kt:81` y `:144`) no lo mandan. Código muerto del
upstream.

**Cambio.** No se esquiva Quick Connect: se le cambia el texto, porque el
mecanismo es bueno —nadie teclea una contraseña con un control remoto— y lo
que estaba mal era a quién mandaba llamar. Ahora: *«1. Llama a tu proveedor de
televisión. 2. Dile que quieres activar este aparato. 3. Dale este código:»*.

Son **cadenas propias** con el prefijo `livetv_`, no una traducción de las de
upstream, y la razón está medida: `login_quickconnect_step_*` viene traducida
a cuarenta idiomas, así que sobrescribirla en `values/` habría dejado el texto
viejo en los otros treinta y nueve. Con nombre propio, cualquier idioma cae en
la nuestra. El precio son cuatro atributos `android:text` en dos layouts, que
se añaden a la lista de §4.7.

**Dos defectos más de la misma pantalla, encontrados en la captura y no
pensando:** el título decía «Por favor inicie sesión» —usted— encima de unos
pasos que tutean, y el código, que es lo único que el abonado tiene que leer
en voz alta, se pintaba en gris mientras las instrucciones iban en blanco. El
título pasa a «Activa tu televisión» y el código a blanco y negrita.

**Lo que NO se tocó, a propósito:** el botón «Usar contraseña». Mientras un
site no tenga instalado el panel de abonados, es el único camino de alta que
no mete la caja como administrador —el panel web de Jellyfin no expone el
`userId` de `POST /QuickConnect/Authorize`— y es por donde entra el revisor de
Google.

**Verificado en la caja**, no en el editor: APK instalada en la Skyworth, datos
borrados, y recorrido el alta desde cero. La pantalla enseña los tres pasos y
el código en blanco; «Usar contraseña» lleva al formulario, que ya rotula
«Activar con código» el botón de vuelta; y con `test`/`test` la sesión entra al
inicio con «TV en vivo» en la barra. Las dos comprobaciones de §4.7 siguen
limpias: la del camino de VOD solo enseña la excepción registrada de
`media3-ffmpeg-decoder`.

**Origen:** la conversación del panel de abonados
(`/home/proyectos/panel-abonados/docs/DISENO.md`). Ese panel es quien autoriza
los códigos; esta pantalla se publica antes que él y por eso el camino de
contraseña tiene que seguir visible.

### [B] La app pasa a llamarse Palomera — 2026-10-27

**Síntoma:** «Palco» estaba elegido pero no verificado desde el 03-oct, y al
verificarlo resultó estar tomado.

**Hipótesis:** ninguna. Es una comprobación, no un diagnóstico.

**Instrumento, porque aquí importa:** el buscador de Google Play
(`play.google.com/store/search`, `hl=es_MX&gl=MX`) consultado directamente, y
la API de búsqueda de la App Store para México. Los dos **habrían enseñado una
coincidencia si existiera**; una búsqueda web no, y por eso no se usó. Lo que
**no** se pudo consultar: Samsung, LG y Roku, que no tienen buscador público
alcanzable —el de Roku devuelve una página vacía de JavaScript—, y el IMPI, que
es un formulario. **Nada de esto es una búsqueda de marcas.**

**Lo encontrado:** `Palco` tiene `RTP Palco`, `Palco 90` y `Palco – Control de
Acceso` en Play México, y cinco más en la App Store. Y en México «palco»
significa palco de estadio: las dos apps mexicanas que salen son de renta de
palcos. Se barrieron ~40 alternativas; cayeron entre otras `Platea`
(`PlateaTV`), `Butaca` (`Butaca TV`, que además está en Roku y Fire TV),
`Tramoya`, `Atalaya`, `Sintonía`, `Cartelera`, `Antena`, `Pantalla`, `Señal`,
`Dial`, `Onda`, `Estelar` y `Zapeo` — ésta con un `Zapeo – Reproductor IPTV`
encima, que es la categoría exacta de la app.

**Cambio:** `applicationId` a `mx.kataliziador.palomera`
(`app/build.gradle.kts:17`), `app_name_release`/`app_name_debug`,
`welcome_title` en los tres `strings.xml`, el nombre del artefacto
(`base.archivesName`), las referencias al paquete en `herramientas/lluvia.py` y
`herramientas/muestrear-memoria.py`, y los bloques de `adb` de
`INTEGRACION_CANALES.md` e `INTEGRACION_REGISTRO.md`, que son instrucciones que
los otros dos proyectos copian y pegan. Sin toggle: no es comportamiento.

**Por qué se cambió también el paquete.** El `applicationId` es público —va en
la URL de la ficha— y Play lo fija en el primer envío. Como todavía no se ha
enviado nada, éste era el único momento de la vida del proyecto en que se podía
hacer. Dejarlo en `…palco` habría metido la palabra de otro en la identidad
para siempre.

**Prueba:** `:app:assembleDebug` y lectura del APK con `aapt2 dump badging`, no
supuesto: `package name='mx.kataliziador.palomera.debug'`,
`application-label:'Palomera Debug'`, artefacto
`palomera-v0.0.0-dev.1-debug.apk`. `:livetv:testDebugUnitTest` pasa, y la
comprobación b) de §4.7 sigue devolviendo sólo la excepción registrada de
`media3-ffmpeg-decoder`.

**Resultado:** la identidad publicable es Palomera.

**El dibujo, el mismo día.** Símbolo nuevo —cubo troncocónico con doblez y
montón de palomitas— en `app_logo.xml`, `app_icon_foreground`, su variante
monocroma y `app_banner_foreground`, más los cuatro PNG regenerados con
`generar.sh`. Se probaron **seis variantes del símbolo, renderizadas a 190 px
y a 34 px** antes de elegir: las que dejan los valles entre bultos a la altura
del borde del cubo se leen como corona, y sin el doblez del borde la silueta
es una magdalena. La `e` necesitó bola de 11.5 y barra de 7: con el radio 10 y
el trazo 9 del resto de la caja baja, su ojo mide una unidad y se cierra.

Al banner hubo que escalarlo a 0.76 — con ocho letras el logotipo mide 366 de
ancho y a 1:1 ya no cabía en 320 — y eso obligó a enseñarle `scaleX`/`scaleY`
y `pivotX`/`pivotY` a `vector-a-svg.py`, que hasta ahora solo traducía
`translate` y **fallaba en voz alta** al encontrárselos, que es justo lo que
tenía que hacer.

**Verificado en la caja**, no solo en el renderizador: instalado el APK, la
barra enseña el logotipo nuevo, el título dice «Te damos la bienvenida a
Palomera» y el pie «Palomera Debug 0.0.0-dev.1».

**Estado:** cerrada. Sigue abierta la verificación del nombre en IMPI (38 y
41), Play Console, Samsung, LG y Roku.

### [M-8] Maratón y zapping, cerrada con el mando en la mano — 2026-10-25

**Síntoma:** ninguno. Es el cierre de la fase, y lo que faltaba no era una
medida sino quién la hacía: el 22-oct los tres criterios ya salían en verde,
pero **las dos pruebas que M8 pide las había hecho `adb`**, y §3 dice que una
fase de Modo A no se cierra sin Edgar delante de la tele.

**Cambio:** ninguno en el motor. Lo único que se instaló fue `0.1.0-rc.3`, que
lleva el arreglo del pendiente 82 (commit `3e491ab`) y nada más de zapping.

**Prueba:** Edgar, con el control, sobre la release, el 25-oct:

- **50 cambios de canal seguidos** dentro del reproductor, sin volver a la
  lista, en unos dos minutos. Dieron **42 sintonías** y **9 pantallas de aviso**
  —el lineup tenía 4 de 12 canales caídos ese día—;
- películas y series contra el comportamiento de siempre, que es el invariante
  de §4 y lo que bloquea el envío a Play;
- cambio de pista de audio en `hbohd`, que volvió a emitir esa tarde.

**Resultado:**

| criterio | objetivo §10 | medido |
|---|---|---|
| zapping p50 | < 2 s | **583 ms** (42 muestras) |
| zapping p95 | < 3 s | **819 ms** · máx 1 094 |
| uptime continuo | > 48 h | **51,0 h** (remojo del 22-oct, un solo pid) |
| rebuffer ratio | < 0,3 % | **0,03 %** (mismo remojo) |
| rebuffers/h | < 1 | **0,5/h** |

El p50 percibido es ~1 033 ms: a los 583 hay que sumarles los 450 de
`ZAP_SETTLE_MS`, que es lo que el motor espera antes de sintonizar para que
mantener ▼ pulsado no reconstruya veinte decodificadores.

**Por canal**, nada se desmarca: lo más lento `hbohd` (813 ms) y `discoveryhd`
(786, que pide `deint=VPU`); lo más rápido `estrellassd` por **libVLC** (367),
que es la cascada eligiendo sola para el único MPEG-2 del conjunto.

**La memoria en zapeo repetido, que era el hueco real.** Las dos series
anteriores salían de un canal fijo, así que nadie había mirado qué pasa
zapeando. Con `dumpsys meminfo` cada 30 s:

```
             21:22   21:23   21:24   21:25   21:26   21:29
binders       20      57      97      97      63      63
nativo MB     7,1    16,6    18,1    19,0    19,0    18,3
java MB      25,9    36,2    27,2    22,1    22,1    24,2
```

Sube mientras se zapea y **suelta al parar**: los binders vuelven de 97 a 63 y
se quedan planos cuatro minutos, el nativo se asienta en ~19 MB. El java sube y
lo recoge el recolector, que es lo normal. **No es una fuga desbocada.**

**Lo que esta medida no dice, y se escribe para que nadie la estire:** trece
minutos de observación, **una** sesión, 42 sintonías y **una sola caja** (§9).
No descarta un goteo de días. Y las columnas de descriptores y mapeos del
muestreador salieron **vacías**: en la release no se puede leer
`/proc/<pid>/fd` de otro proceso sin root, así que ese instrumento era ciego y
no respalda nada.

**Y una comprobación de instrumento que sí se hizo:** el muestreador detectó
por su cuenta el cambio de pid de la reinstalación (5296 → 9150), o sea que
habría visto un reinicio si lo hubiera habido.

**De paso, el pendiente 82 quedó probado en uso real:** nueve pasadas por
canales caídos, y las ocho que tuvieron continuación salieron con la flecha
entre 1,7 y 3,2 s. Cero callejones. Vale más que la prueba dirigida de esa
misma tarde, porque nadie iba buscándolo.

**Decisión de Edgar, y queda escrita porque cambia lo que se puede afirmar:**
no repetir el remojo —«tomó demasiado tiempo»— y dar por buenas las 51 h del
22-oct, que son de la misma release. Consecuencia: **no existe ninguna medida
de 48 h zapeando**, ni de ninguna caja que no sea la Skyworth. El remojo es de
un canal quieto; el zapeo, de dos minutos.

**Estado:** cerrada.

### Dos huecos de instrumento que el remojo dejó a la vista — 2026-10-15

**Síntoma:** ninguno en pantalla. Son dos preguntas que el remojo de 36,1 h no
pudo contestar **porque nada las medía**, y las dos se detectaron al escribir su
informe, no al fallar algo.

**Cambio 1 — `load.retry` no decía qué falló ni dónde.** La línea era
`attempt`, `delayMs` y `cause`, y con eso los **31 sucesos del origen** del
remojo se escriben todos igual: `cause=InvalidResponseCodeException`. Un 404 y
un 503 son diagnósticos opuestos —el primero es un recurso que no existe, una
playlist mal generada o un stream apagado; el segundo es un origen vivo que no
puede servir— y no se puede decir cuál fue ninguno de los 31. Y §5.8 pide que
todo error se registre con la URL, que no estaba.

Se añaden tres columnas en `Media3LiveEngine.kt:1633`:

- **`codigo`** — el `responseCode`, de
  `HttpDataSource.InvalidResponseCodeException`, que es un `public final int` y
  ya estaba a mano;
- **`que`** — playlist, segmento, cabecera o reloj, traducido de
  `mediaLoadData.dataType`. Es la otra mitad del diagnóstico: un 404 en el
  master significa que el canal no existe en ese headend, y en un segmento, que
  la ventana se movió por debajo de nosotros. Son dos arreglos distintos;
- **`recurso`** — la ruta de `loadEventInfo.uri`, sin el host, que además nombra
  el canal.

**Cambio 2 — el vuelco de PTS no tenía instrumento, y ahora tiene uno que puede
verlo.** El ítem de M8 se quedó cerrado como «inferido» porque la sesión cruzó
las 26,5 h y no pasó nada *visible*; pero sin nada que mire, «pasó sin
incidente» y «no lo vi» son la misma lectura, que es el caso contra el que avisa
`CLAUDE.md` §6 con el tunneled.

**El PTS no se puede registrar.** Leído en Media3 1.8.0: `TimestampAdjuster`
lleva el vuelco por dentro con `MAX_PTS_PLUS_ONE = 0x200000000L` y **no publica
su estado**, así que no hay forma de escribir el valor crudo sin tocar la
librería. Lo que sí es observable es la **firma** de un vuelco mal manejado: un
salto de posición de 2³³ ticks a 90 kHz, o sea 8 589 934 592 / 90 000 s =
**95 443 717 ms = 26,512 h**, que es de donde salían las «~26,5 h» del plan.

Se añade `PlayerEvents.onPositionDiscontinuity`, que no existía:

- un salto a menos de 60 s de esa cifra → **`pts.posibleVuelco`** a nivel aviso.
  La tolerancia es de un minuto porque el salto se mide entre dos posiciones
  publicadas por el reproductor, no entre dos PTS, así que lleva dentro el
  buffer y el redondeo del ajustador; es el 0,06 % de la cifra, lo bastante
  estrecho para no marcar nada normal —en 36 h no hubo un solo salto de ese
  orden— y lo bastante ancho para no dejar pasar el fenómeno;
- un salto que **pedimos nosotros** (`SEEK` o `SEEK_ADJUSTMENT`) → a DEBUG. De
  propina, esto da **la verdad de cada salto**: el vigilante y la vuelta al
  borde piden una posición y el reproductor aterriza donde puede, y hoy eso se
  aproxima consultando la posición justo después (`offset.trasElSalto`), que es
  una lectura y no el evento;
- cualquier otro → aviso. Es donde aparecería algo que nadie pidió.

Las dos cifras van a `LiveTuning` (§5.7): `MS_DE_UN_VUELCO_DE_PTS` y
`TOLERANCIA_VUELCO_MS`.

**Prueba:** `:livetv:compileDebugKotlin` y `:livetv:test` en verde,
`comprobar.py` en orden. **No hay medida nueva en pantalla**, y no la habrá
hasta el próximo remojo que cruce las 26,5 h: estos dos cambios no alteran nada
de lo que se ve, solo lo que se escribe. Son Modo B por eso — no tocan
decodificación, red, buffers, render ni recuperación—, y el reintento calcula el
mismo retardo que antes.

**Estado:** abierta hasta que el instrumento lea algo. Lo que cierra el ítem del
vuelco de M8 es un remojo de la release que pase de 26,5 h y **no** escriba
`pts.posibleVuelco`; hasta entonces el ítem sigue inferido, solo que ahora con
algo que podría refutarlo.

### El remojo de 36 h: lo que cruzó el vuelco de PTS y lo que no se puede afirmar — 2026-10-15

**Síntoma:** la sesión más larga medida eran **9,3 h** contra las 24 h
«aceptable» y las 48 h objetivo de §10 (M8). Nadie había cruzado el vuelco de
PTS de 33 bits (~26,5 h), y el heap nativo subía sin que ningún instrumento
dijera qué subía dentro.

**Cambio:** ninguno en el motor. Es una medida, no un arreglo. `mileniosd` en la
Skyworth con la APK **de depuración** de `61b8aee`, del 2026-10-14 05:59:58 UTC
al 15 18:22 UTC: **36,1 h**, 65 410 latidos, **un solo pid (15956) de punta a
punta** — el proceso no se reinició ni una vez. Instrumento nuevo a mitad del
remojo (`79f3e5e`, `herramientas/muestrear-memoria.py`): 290 volcados enteros de
`dumpsys meminfo` cada 5 min, que cubren las **últimas 24 h** de las 36 — el
tramo 0–12 h solo tiene las tres cifras del muestreador viejo.

**Resultado — la reproducción:**

| | medido en 36,1 h | §10 |
|---|---|---|
| uptime continuo | **36,1 h**, sin reinicio | >24 aceptable, >48 objetivo |
| cortes | 75 = **2,1/h** | <3 aceptable |
| ratio de rebuffer | **0,31 %** | <1 % aceptable |
| primer fotograma | 1504 ms | <4 s cumple |
| cpu | mediana 7 %, **p95 7 %** | — |
| buffer | p5 7,6 s, mediana 12,2 s, p95 15,8 s | — |

Dos lecturas que solo da una sesión larga. La cpu tiene **p95 igual a la
mediana**: en día y medio no se degradó. Y los cortes no se aceleran — 37 el día
14 contra 38 el 15, sin tendencia.

El ratio **cruzó el umbral**: a las 10,8 h era 0,25 % («cumple») y a las 36 h es
0,31 % («aceptable»). Es un margen de 0,01 y las dos cifras salen del mismo
instrumento; lo que cambia es la etiqueta, no el comportamiento.

**Resultado — el vuelco de PTS, y por qué no se puede cerrar:** las 26,5 h
cayeron a las 03:30 del 15 (hora de caja) y la sesión siguió sin reiniciar otras
9,5 h. Pero **nada en el log registra PTS**: un vuelco limpio y un vuelco que no
ocurrió se escriben exactamente igual. Que pasara sin incidente es **inferido**,
no medido. El ítem de M8 se queda abierto con esa nota, y cerrarlo de verdad
exige registrar el PTS, no otro remojo.

**Resultado — los 31 sucesos del origen.** Uno cada ~70 min, sin que nadie toque
el headend, con el patrón idéntico de siempre: `load.retry
cause=InvalidResponseCodeException` → el buffer se vacía → `offset.margenCorto`
→ no basta → `vigilante.atascado` → `vigilante.saltaAlBorde` →
`vigilante.recuperado`. Con 36 h el reparto es inequívoco:

- `offset.margenCorto` disparó **30 veces** (pendiente 75), una por suceso, y
  **cero** en horas sanas. El criterio 3 del 75 se sostiene con 36 h: la guarda
  no tiene falsos positivos.
- **y no salva la sesión en este modo de fallo.** Quien recupera es el vigilante,
  **30 de 30 veces, y las 30 en el escalón 1** (`exo.seekToDefaultPosition()`,
  `Media3LiveEngine.kt:813`). Los escalones 2 y 3 **no se ejecutaron ni una vez
  en 36 h**, así que siguen sin medir después de día y medio.
- `offset.vuelveAlBorde` disparó 14 veces, dos de ellas con ganancia **negativa
  medida** (−5956 y −6960 ms). **No es un hallazgo:** es el comportamiento de
  fábrica del pendiente 73, cerrado y refutado el 11-oct, donde el salto hacia
  atrás deja la posición 9 s más adentro del buffer. Leído en
  `LiveTuning.kt:252` antes de llamarlo bug.

**Resultado — el pendiente 77 queda refutado tal como está escrito.** Dice que
el escalón 1 del vigilante «deja la meseta más fina que nueva». Con 36 h la
meseta **vaga entre 9 y 15 s por tramos de hora y vuelve a subir**, y el p95 del
buffer en toda la sesión es 15,8 s, por encima del arranque. Lo que se observó
al abrirlo era un tramo, no un estado. Hay que reescribir el enunciado o
cerrarlo.

**Resultado — la memoria, con 290 muestras del volcado entero:**

| columna | 24 h | pendiente |
|---|---|---|
| `DalvikHeap.heapAlloc` (objetos java vivos) | 36 115 → 36 306 KB | **+11,8 KB/h: plano** |
| `NativeHeap.heapAlloc` | 56 472 → 99 194 KB | **+1769 KB/h, recto** |
| `proc.VmSwap` | 12 556 → 86 316 KB | **+2569 KB/h** |
| `GL mtrack` / `res.Graphics` | 36 088 → 39 724 KB | +53 KB/h |
| `obj.LocalBinders` | 30 → 74 | +1,8/h |
| `proc.VmRSS` | 295 120 → 262 140 KB | **−906 KB/h** |

- **No hay fuga de java**, ahora con 24 h en la única columna que cuenta objetos
  vivos. La hipótesis del anillo (`LiveTuning.LOG_RING_CAPACITY = 20 000`) queda
  confirmada como crecimiento acotado por construcción: el `javaHeapKb` del
  muestreador viejo era un PSS, o sea páginas residentes, no objetos.
- **Corrección de una afirmación de este mismo día.** Por la mañana escribí que
  `GL mtrack` subía **+3,9 MB/h estrictamente monótono**, con una ventana de
  **1,6 h**. Con 24 h son **+53 KB/h**: se aplanó, y aquella ventana había cazado
  una subida de arranque. Sale de la lista de candidatos.
- **La caja intercambia a zram**, y eso no lo veía ningún instrumento anterior:
  el swap del proceso sube +2,5 MB/h mientras el **RSS baja**. Las primeras
  páginas que se van son las de código (`dexMmap` 51 → 15 MB). Por eso el
  `ramLibreMb` del latido dice «sin fuga»: mide la RAM libre del **sistema**, que
  el kernel mantiene comprimiendo lo nuestro. **Esa columna es ciega a esto.**
- Todo el censo de objetos plano salvo los binders: Views 23, Activities 1,
  ProxyBinders 39, ParcelCount 48, Threads 58, descriptores 226 → 232.

**Resultado — el heap nativo no es una fuga, y eso lo dice el instrumento
correcto.** Con la captura parada y el proceso **todavía vivo** —el orden
importa: si la app se reinicia, la evidencia se evapora— se midió:

- `dumpsys meminfo --unreachable 15956` → **132 bytes en 13 asignaciones
  inalcanzables.** No hay memoria perdida que buscar.
- `/proc/15956/smaps` → los ~95 MB están en **239 regiones de
  `[anon:scudo:primary]`** (58,8 MB residentes + 36,5 en swap), ninguna
  dominante, la mayor de 3,2 MB.

O sea: **asignaciones vivas y referenciadas que se acumulan**, repartidas por
muchas clases de tamaño, y **frías** —el kernel se lleva el 38 % a swap, que es
lo que le pasa a la memoria que se escribe una vez y no se vuelve a leer—. No es
fragmentación del asignador (`heapFree` son 9,6 MB de 117) ni un búfer grande.
De las tres salidas escritas antes de medir, la que toca es la tercera, y ya
está ejecutada: el volcado contesta **qué no es**. **Qué es sigue sin medir**, y
el instrumento que falta son las trazas de `malloc`
(`libc.debug.malloc.options=backtrace`), que exigen reiniciar el proceso con la
propiedad puesta: es un experimento aparte, no una lectura más.

**No amenaza §10, medido:** al cerrar, la caja tenía 671 MB disponibles y 687 de
los 995 MB de zram libres. Proyectado a 48 h serían ~120 MB de heap nativo. Lo
que sí importa es la sesión de una semana: 168 h al mismo ritmo son ~290 MB.

**Lo que este remojo no puede dar, y conviene no confundirlo:** las 48 h del
**objetivo** de §10 no se reclaman con esta medida, porque la APK es la **de
depuración** —`debuggable`, con el anillo de diagnóstico y un `logcat` atado 36
h—, y no es la configuración que corre en la caja de un abonado. El uptime que
cuenta para §10 sale de un remojo de la **release**, que además es la que va a
Play. Por eso se paró a las 36,1 h en vez de esperar a las 48: las 12 h que
faltaban no compraban información —el vuelco ya había pasado y el nativo ya era
una recta de 290 puntos— y sí retrasaban la única medición que quedaba, que solo
se puede hacer con el remojo parado.

**Caja restaurada** y comprobado contra lo anotado al arrancar:
`sleep_timeout=28800000`, `screensaver_enabled=1`,
`stay_on_while_plugged_in=7`, `screen_off_timeout=600000`, Gboard activo.

**Estado:** abierta. M8 avanza de 9,3 h a 36,1 h de uptime medido y sigue sin
cerrar: le faltan las 48 h en release, el vuelco de PTS con instrumento, y el
zapping.

### La compilación que se publica corre por primera vez — 2026-10-14

**Síntoma:** ninguno. El hueco era que no había síntoma porque nadie había
mirado: `pm list packages` en la Skyworth devolvía **solo**
`mx.kataliziador.palco.debug`. El paquete que se publica,
`mx.kataliziador.palco`, no se había instalado nunca, en ninguna de las dos
cajas. Veinte días de medidas son todas de depuración, y desde `c0262b9` el
menú de desarrollador no viaja en release: en el artefacto que se sube, los 27
interruptores están en su valor de fábrica y esa combinación no la había
ejecutado nadie.

**Cambio:** ninguno en el motor. Se compiló `:app:assembleRelease` firmada con
una clave **desechable** del scratchpad —que no es ni será la de publicación— y
se instaló en la Skyworth junto a la de depuración, que conviven por diseño.

**Resultado, todo medido por `logcat` y captura:**

| | |
|---|---|
| arranque | `StartupActivity` en 1 332 ms, sin caída |
| registro | `autorizado=true`, `channelsUrl` y `marca=pruebas` **desde el registro** |
| catálogo | `version=1 canales=12 grupos=4 ajustesPorCaja=1`, EPG 71 programas |
| veto del servidor | aplicado: `OMX.amlogic.mpeg2.decoder.awesome2` |
| `estrellashd` (H.264 HW) | primer fotograma **1 759 ms**, AVC 262 ms, AAC |
| `mileniosd` (H.264 HW) | zapping, primer fotograma **729 ms** |
| `estrellassd` (MPEG-2) | cascada a **libVLC**, `deint=SOFTWARE`, primer fotograma **646 ms**, SAR 1,1764706 respetado |
| 35 latidos de `estrellashd` | 0 rebuffers, 0 reintentos, 0 huecos, buffer 13,6 s, directo 16,7 s sin varianza, CPU 6-9 % |

**Tres cosas que esto contesta y antes eran suposición:**

1. **El camino de producción entero funciona sin lista de arranque.** La
   release lleva `LIVETV_BOOTSTRAP_CHANNELS = ""`, así que depende entera del
   registro y del site, y los dos contestaron.
2. **libVLC corre desde un binario de release.** M6 se cerró el 09-oct contra
   compilaciones de depuración; es la primera vez que los 19,5 MB de
   `libvlc.so` se cargan desde el artefacto que se publica.
3. **El menú de Diagnóstico no está**, comprobado en pantalla. La verificación
   que el plan proponía —«`grep` en el APK de release no encuentra la cadena
   del menú»— **estaba mal escrita por mí**: con `isMinifyEnabled = false` el
   literal sobrevive en el dex aunque la rama esté muerta, porque Kotlin no
   pliega `BuildConfig.DEBUG` como constante. Lo que importa es que no se
   pinta, y no se pinta.

**Un instrumento nuevo, y gratis:** con libVLC `screencap` **sí captura la
imagen**. La regla de §9 —la captura sale en blanco en el reproductor— vale
para el camino tunneled de Media3, no para el de software. Permite verificar
geometría y recorte sin estar delante de la tele.

**Un defecto encontrado, y arreglado en este mismo commit:** el pie de la
pantalla de selección de servidor decía **`jellyfin-androidtv 0.0.0-dev.1
release`**. Nombra a la app, no al servidor, y es la primera pantalla de toda
instalación, con el logotipo de Palco encima y sin ningún contexto de licencia
que lo justifique: §8 no lo permite ahí. Ahora dice `Palco 0.0.0-dev.1
release`, leído de `app_name` y no escrito a mano (§5.12). La atribución que la
GPL-2.0 sí exige se queda donde le toca, en Información, junto al «no
afiliado» y al aviso de licencias; `about.kt` no se toca.

**Y un número que `PLAY.md` tenía mal:** decía que «la única nativa es
`libandroidx.graphics.path`», y eso dejó de ser cierto el 09-oct con libVLC. El
AAB pasó de 17 MB (05-oct) a **104,2 MB**, que asusta hasta que se mide lo que
de verdad baja una caja: Play entrega un solo split de arquitectura, así que
son **37,0 MB** en `armeabi-v7a` y **39,8 MB** en 64 bits. Medido sobre el
tamaño comprimido de cada entrada del bundle. No hay problema de límite.

**Lo que el instrumento no podía contestar, y contestó Edgar.** Nada de lo de
arriba es «se ve bien»: lo medido solo dice que el artefacto arranca, autoriza,
sintoniza y no se cae. Se le pidieron dos comprobaciones concretas sobre la
release, y las dos salieron bien:

1. **Imagen, sonido y sincronía** en `estrellashd`; **peine** en `estrellassd`,
   que es el que va por libVLC con desentrelazado por software; y **una
   película**, porque la release es un artefacto nuevo y el VOD es el
   invariante de §4.
2. **El menú de audio de HBO**, que tras el despliegue del `separate_audio`
   debía ofrecer dos pistas y no tres.

**Validado en pantalla por Edgar:** «todo se ve bien». Con eso la release queda
cerrada: es la primera vez que el binario que se publica se valida mirando una
tele, y no solo leyendo un `logcat`.

**Estado:** cerrada.

### El ajuste de imagen se recuerda, y sí recorta aunque no lo parezca — 2026-10-12

**Síntoma:** Edgar pidió que el ajuste a pantalla valiera para todos los
canales, porque no le gustan las franjas.

**Lo que ya existía:** el modo «Llenar» recorta para llenar sin deformar, y en
un canal que ya es 16:9 **no hace nada**. Lo que fallaba es que vivía en un
`remember` del reproductor (`LiveTvPlayerFragment.kt:442`), así que volvía a
«Ajustar» al salir de la pantalla y en cada arranque. Con ~120 canales eso es
volver a elegirlo una vez por sesión y para siempre.

**Cambio:** `LiveTvAspecto`, preferencia por caja al lado de
[LiveTvUltimoCanal] y los favoritos. **Sin interruptor de desarrollador**
aunque §3 liste «aspecto» como Modo A: no se toca cómo el motor aplica el
aspecto, solo que se recuerde cuál se pidió, y el valor de fábrica sigue siendo
`FIT` —una instalación nueva se ve exactamente igual que antes—. De paso, el
`engine.setAspectMode(FIT)` fijo del arranque del motor pasa a leer el modo
recordado: no se veía, pero libVLC guarda el último modo y lo reaplica al
cambiar de superficie.

**Prueba:** Mecool KM9 Pro con `estrellassd`. Se elige «Llenar», se mata la app,
se vuelve a entrar y a sintonizar:

```
13:11:24.215  engine.setAspectMode mode=FILL     ← primera llamada, sin FIT previo
13:11:25.573  frames.first msDesdePrepare=1349
```

**Validado en pantalla por Edgar:** la franja se fue.

#### Y aquí está lo que hay que dejar escrito

Edgar añadió que **«parece que no se pierde nada de imagen»**, comparándolo con
`estrellashd`. Esa impresión es comprensible y **la medida dice lo contrario**,
así que conviene no apoyarse en ella.

Se comprobó si el SD traía el 16:9 con franjas incrustadas —en cuyo caso
recortar no costaría nada—. **No las trae:** `cropdetect` sobre 20 s da
`crop=544:478:0:0` en **598 de 598 muestras**, o sea imagen activa de borde a
borde de un 4:3 completo.

Así que «Llenar» descarta **el 12,5 % de arriba y el 12,5 % de abajo**, el 25 %
del alto. La aritmética de la superficie lo confirma: 544×480 con SAR 20/17 da
una proporción de 1,333, que en una vista de 1920×1080 produce una superficie
de **1920×1440** — 360 px fuera de pantalla, 180 por lado.

**Por qué no se nota, y cuándo sí se va a notar.** La televisión se encuadra
respetando las zonas seguras: en un plano medio de telenovela lo que sobra
arriba y abajo es aire, no sujeto. Lo que el recorte se come de verdad es lo
que vive pegado a los bordes — **rótulos, marcadores deportivos, teletipos de
noticias y subtítulos quemados**. Verificado sobre el fotograma real: con
«Llenar», el logotipo «las estrellas» de la esquina superior derecha **queda
cortado por la mitad**, y es la comprobación más rápida que existe para saber
si el recorte está activo.

Por eso el valor de fábrica se queda en «Ajustar» y esto es una **preferencia
de quien mira**: nadie pierde imagen sin haberlo pedido, y quien prefiere la
pantalla llena ya no tiene que repetirlo.

**Pendiente si hiciera falta:** un modo intermedio 14:9 —recortar la mitad y
estirar un poco— que es el compromiso que usan los televisores. No se escribe
hasta que alguien lo pida con un caso real.

**Estado:** cerrada.

---

### Segunda caja: una Mecool KM9 Pro contesta tres preguntas que la Skyworth no podía — 2026-10-12

Primera vez que el motor corre en hardware que no es la caja de pruebas. §9
avisa desde el principio de que la Skyworth es **el mejor caso posible** y de
que no se desarrolle solo contra ella; esta entrada es la primera medida que lo
comprueba.

**La caja** prestada por Edgar:

```
Build.MANUFACTURER   VS          ← no «MECOOL»
Build.BRAND          MECOOL
Build.MODEL          KM9PRO
Build.DEVICE         KM9PRO
Android 10 · API 29 · parche 2020-04-05 · Amlogic · 4 núcleos
ABIs  armeabi-v7a, armeabi       (32 bits, igual que la Skyworth)
RAM   1 988 MB · pantalla 1920×1080 @ 59.94, un solo modo, sin 4K
Play Store + GMS + tvlauncher    ← certificada: se le puede instalar desde Play
```

**El `match` de `deviceOverrides` tiene trampa y hay que escribirlo medido.**
`Build.MANUFACTURER` devuelve **`VS`**, no la marca que lleva impresa. Un ajuste
escrito a mano con `"manufacturer": "MECOOL"` no casaría con nada, que es
exactamente el fallo que `CONFIG_SCHEMA.md` §7 dice que es peor que no poner
nada.

**Prueba:** `estrellassd` (el único MPEG-2 del conjunto, 480i anamórfico),
7,9 min, 237 latidos, de fábrica y sin tocar un interruptor.

| | min | p5 | p50 | p95 | max |
|---|---|---|---|---|---|
| **fps** | 56,2 | 59,6 | **59,9** | 60,4 | 60,5 |
| buffer s | 8,9 | 10,6 | 13,6 | 16,0 | 17,3 |
| directo s | 17,4 | 17,4 | **17,4** | 17,4 | 17,4 |
| cpu % | 8 | 8 | **9** | 11 | 41 |

**Cero cortes, cero fotogramas perdidos, cero huecos nuevos, cero reintentos,
cero latidos parados, cero avisos durante la reproducción.** Primer fotograma
**1707 ms**. Una sola entrega tardía de 120 ms en el arranque.

**Validado en pantalla por Edgar:** sin peine, **se ve 4:3**, fluido.

#### Lo que contesta

**1. El VPU de esta caja desentrelaza, y ya no es «sin verificar».** El plan
salía con `deint=VPU … (sin verificar)`. Fuente 29,97 entrelazada, salida 59,9
fps estables: entrega los dos campos. Es el método con el que se cerró el
pendiente 1 —progresivo 1:1, entrelazado al doble— aplicado a hardware nuevo, y
**Edgar confirma en pantalla que no hay peine**, que es la mitad que el
pendiente 1 dejó abierta. Falta el contraste con un progresivo (`beisbol`) para
cerrarlo por los dos lados en esta caja.

**2. El SAR se aplica bien en una caja distinta.** `sar=1.1764706` = 20/17
exacto, y en pantalla sale 4:3. §6 («respetar el SAR») queda validado fuera de
la Skyworth.

**3. Los contadores de fotogramas funcionan aquí, y en la Skyworth no.**

#### El tunneled no engancha en esta caja, y el log lo dice al revés

Los XML del fabricante declaran `tunneled-playback` en **hevc, vp9 y
dolby-vision**, y **no** en `video/avc` ni en `video/mpeg2` — los dos únicos
códecs que este lineup usa. Comprobado en la fuente de Media3 1.8.0
(`DefaultTrackSelector.maybeConfigureRenderersForTunneling`):

```java
enableTunneling &= tunnelingAudioRendererIndex != -1 && tunnelingVideoRendererIndex != -1;
```

Si el renderer de vídeo no lo soporta, **el tunneled simplemente no se activa**:
sin error, sin pantalla negra y sin disparar el rescate del 05-oct. Predicho
desde el XML y **verificado en ejecución**: `engine.prepare` escribió
`tunneled=true` y el contador marcó 60 fps, cuando en tunneled real marca cero.

Consecuencias: la cura de los microcortes del cine (§6) **no aplica en esta
caja** —hay que medir si vuelven con contenido H.264 con pulldown—, y a cambio
esta caja es el único instrumento que tenemos para ver fps, huecos y entregas
tardías. Pendiente **78** nuevo.

#### El veto publicado no casaría aquí

```
Skyworth   OMX.amlogic.mpeg2.decoder.awesome2   ← el que vetamos
KM9 Pro    OMX.amlogic.mpeg2.decoder.awesome    ← sin el «2»
```

Mismo fabricante de SoC, nombre distinto. Y esta caja **sí trae respaldo de
software**: `c2.android.mpeg2.decoder` y `c2.android.avc.decoder` en el APEX
`com.android.media.swcodec`, que la Skyworth no tiene. O sea que **el criterio
de cierre de M3 —los canales en modo degradado— se puede ejecutar aquí**, y la
entrada del 01-oct decía que en la Skyworth era imposible.

#### Lo que esta caja NO resuelve

Trae AC-3, E-AC-3 y DTS-HD por hardware, un decoder ffmpeg de audio y
`audio/mpeg` por software: **un canal mal normalizado también se oiría perfecto
aquí**. Seguimos sin una caja que delate el fallo silencioso de §2.

#### Dos confirmaciones de paso

**La trampa del teclado de §9 también aplica, con Gboard.** Se tragó el
`DPAD_DOWN` y los dos «test» acabaron en el mismo campo. Hubo que
`ime disable`, escribir, y volver a activarlo — hecho y comprobado.

**`buffer = directo − 3,8 s`, otra vez.** El mismo retraso de publicación de
Flussonic que se midió ayer en `mileniosd`, ahora en otro canal y otra caja. Ya
no es una peculiaridad de un canal. Y `estrellassd` sirve **14 segmentos de
3,003 s = ventana de 40,3 s**, sin `EXT-X-SERVER-CONTROL`: el pendiente 74 y la
instrucción de headend nº 5 aplican igual aquí.

#### La caja se devolvió el 14-oct, y eso cambia el método

Era prestada, y lo que contestó es todo lo que va a contestar. **Volvemos a
tener una sola caja, y es la que §9 llama «el mejor caso posible»**, con el
aviso explícito de no desarrollar solo contra ella. Ese aviso ya no es una
precaución teórica: es la situación.

Quedan dos sustitutos, y ninguno es una segunda caja de verdad:

1. **El menú de degradación**, que §9 manda usar precisamente para esto. Sirve
   para los fallos que dependen de las **capacidades** —qué decoders hay, qué
   declaran—, y el pendiente 78 es el ejemplo: `forceSoftwareVideo` reproduce
   en la Skyworth la condición que lo destapó aquí. No sirve para los fallos
   que dependen del **comportamiento** del silicio, como que un decoder entregue
   mal: eso no se simula, hay que verlo.
2. **La ZTE B866V2 por Play**, que es la caja mayoritaria del cliente y solo
   admite instalaciones desde la ficha pública (`PLAY.md`). Es el único camino
   que queda a un segundo dato de hardware real.

La consecuencia práctica es que **publicar deja de ser el final del trabajo y
pasa a ser un instrumento de medida**, que es justo lo que `PLAY.md` dice en su
primer párrafo. Mientras tanto, cualquier medida de esta semana en adelante hay
que leerla sabiendo que viene de un solo modelo, y escribirlo al afirmarla.

**Estado:** cerrada.

---

### [M4] El margen de buffer decide, y la meseta decide la sesión — 2026-10-12

Cierre del pendiente **75**. Segunda entrada de la familia 70-77, y la que
cambia qué se mide.

**Síntoma:** el 10-oct, en 298 min de `mileniosd` en la Skyworth, **25 de los
35 cortes** salieron de dos rachas de dos minutos —12 cortes en 33 s y 13 en
38 s, uno cada 3,0 s—. Ni el vigilante ni la vuelta al borde lo veían: el
primero pregunta si la posición avanza, y avanzaba dos segundos de cada tres;
la segunda vive en `onTimelineChanged`, que con la lista del origen congelada
no se llama (pendiente 76, cerrado el 11-oct).

**Cambio:** `livetv/src/main/kotlin/engine/MargenDeBuffer.kt`, evaluado **en el
latido** porque es el único reloj que no depende del origen. Cuatro latidos
seguidos con el buffer bajo 6 s mueven la posición a `ventana − objetivo`
(`MARGEN_MINIMO_MS`, `MARGEN_LATIDOS_SEGUIDOS`, destino compartido en
`VueltaAlBorde.destino()`). Detrás de «Alejar del borde si el buffer no
aguanta». 9 pruebas construidas con los números de los dos volcados del 10-oct.

**Prueba:** sesión de **7 h 22 min** (11:41 → 19:04 del 11-oct), `mileniosd`,
`resyncPorMargen=ON`, 13 274 latidos. Volcado `livetv-20261011-190437.txt`.

**Resultado:**

| | 10-oct (OFF) | 11-oct (ON) |
|---|---|---|
| duración | 298 min | 442 min |
| cortes | 35 (7,0/h) | **6 (0,8/h)** |
| **imagen parada** | 158 s (**0,88 %**) | 68 s (**0,26 %**) |
| **por hora** | 31,8 s/h | **9,2 s/h** |
| ratio de rebuffer §10 | 0,88 % | **0,26 %** ✓ |
| primer fotograma | — | **2719 ms** ✓ |
| buffer p50 | 10,7 s | **13,4 s** |
| peor parón suelto | 36 s | 40 s |
| tramos muertos | 36, 34, 28, 24, 12, 12 s | 40, 12, 10 s |

**Las tres métricas de §10 cumplen por primera vez en una sesión larga.** De
los 6 cortes, **dos son nuestros propios saltos** (0,1 s cada uno) y los dos
abrieron los dos tramos largos limpios: 4 cortes orgánicos, **0,54/h**.

Los cuatro disparos cayeron los cuatro dentro de un parón real del origen, y
ninguno de más en 7 h 22 — el guardarraíl del 72 aguanta. La rama
`SinSitioDetras` se estrenó a las 11:55:16 y declinó bien: ventana 35,5 s,
posición 22,3, solo 800 ms que ganar.

**El origen fue el único enemigo.** Congelamientos de `timelines` en toda la
sesión: tres por encima de 10 s —**48 s, 18 s y 14 s**— y el resto ≤5 s. Cada
uno de los tres costó cortes, y los tres superaron el buffer disponible, así
que ninguno era absorbible. Cero `player.error`, cero `BEHIND_LIVE_WINDOW`,
cero problemas de decoder o de pistas, CPU clavada en 7 % p50, RAM libre
*subiendo* de 674 a 839 MB.

**Lo que el volcado enseñó y no se buscaba: la sesión son cinco mesetas.**

| abre el tramo | directo | buffer | duró | acabó |
|---|---|---|---|---|
| arranque | 16,6 s | 12,8 s | 0,23 h | corte |
| `vigilante.saltaAlBorde` | 10,7 s | 7,0 s | 1,11 h | corte |
| `vigilante.saltaAlBorde` | 8,5 s | 3,6 s | **26 s** | corte |
| **`offset.margenCorto`** | 18,6 s | **14,8 s** | **4,12 h** | corte |
| reconstrucción + vuelta al borde | 12,2 s | 8,6 s | 1,89 h | fin |

La meseta no se mueve dentro del tramo: la fija el salto que lo abre y ahí se
queda. Y **predice la supervivencia**, porque el reproductor aguanta tantos
segundos de silencio del origen como segundos de buffer tenga. El tramo de 20 %
de latidos bajo 6 s vivió 1,11 h con 7,0 s de colchón y cayó al primer parón;
el de 14,8 s dio 4 h 07 limpias. Eso es el pendiente **74** medido, y de ahí
salen el pendiente **77** nuevo y la instrucción de headend **nº 5**.

Dato que lo amarra: `directoS` = buffer + **3,75 s** constante en los cinco
tramos. Son los 3,75 s que Flussonic tarda en publicar un segmento tras su
propio `PROGRAM-DATE-TIME`. Así que en régimen estable ese campo **no miente**;
solo miente con la lista congelada.

**Los cinco criterios, escritos antes de medir:**

| | criterio | |
|---|---|---|
| 1 | `offset.margenCorto` en vez de la racha de cortes cada 3 s | ✓ cuatro disparos, cero bucles |
| 2 | la ráfaga de 17-18 cortes a 8 o menos | ✓ **1, 3 y 2** por episodio |
| 3 | cero `offset.margenCorto` en las horas sanas | ✓ cero espurios en 7 h 22 |
| 4 | `offset.trasElSalto` dejando el directo en 17-19 s | **✗ y el criterio estaba mal** |
| 5 | cero `BEHIND_LIVE_WINDOW` | ✓ y cero `player.error` |

**Dos errores míos, los dos del mismo tipo.**

El criterio 4 pedía que `offset.trasElSalto` dejara el directo en 17-19 s y
salió 30715, 26496, 18146, 32873, 12079. Ese campo publica `currentLiveOffset`,
el número que miente con la lista congelada — que es exactamente la condición
en la que saltamos. Escribí un criterio contra el instrumento que yo mismo
había documentado como poco fiable, **con este mismo número, por tercera vez**
(70, 71 y aquí). Lo que sí se lee es `posMs`, idéntico al `destinoMs` en los
cinco saltos: 19600, 19600, 21533, 19600, 0.

Y el KDoc del mecanismo decía que el salto «pone 12,5 s de datos ya publicados
delante». **Falso en tres de los cuatro saltos:** el buffer siguió en 1,5 / 1,4
/ 2,7 s y cayó a cero en el latido siguiente; solo llenó el cuarto (4,4 →
12,4 s), el único con el origen ya sirviendo. El salto **tira** el buffer y los
segmentos de atrás hay que volver a pedirlos, así que con el origen callado
tampoco llegan. Lo que el salto compra no es el rescate: es la meseta.
Corregido en `MargenDeBuffer.kt`, `LiveTuning.kt` y el comentario de la prueba.

**Recuperación tras corte (§10, objetivo <8 s, aceptable <15 s):** 9,8 · 11,4 ·
0,5 · 0,1 · **42,0** · 0,1 s. El de 42 s no es del cliente — el origen estuvo
fuera 48 s y la app dio imagen **6,8 s** después de que volviera. Lo único
mejorable es que el backoff había llegado a 8 s y el cliente estaba dormido
cuando el origen volvió; la reconstrucción del escalón 3 fue lo que cortó esa
espera.

**Lo que hace falta para tragarse un parón, ya medido** —era el objetivo de la
fase y es el número que el plan prometía no inventar—: absorber los parones de
14 y 18 s pide **~18 s de buffer**, o sea sentarse a **21,75 s del directo**.
Cabe en la ventana de 33,6 s de hoy sin tocar el site; el precio son 22 s de
latencia contra el directo. El parón de 48 s no cabe en ninguna ventana que
Flussonic pueda dar.

**Estado:** cerrada. `RESYNC_POR_MARGEN_DEFAULT = true`.

> **Cómo se cerró, para el acta.** Edgar **no estuvo delante del canal** en esta
> sesión, así que el cierre lo declaró sobre las medidas y no sobre la pantalla,
> que es lo que §3 pide. El argumento que lo sostiene: el salto hacia atrás **ya
> viajaba en producción** con el 75 apagado —el corte 6 de esta misma sesión lo
> hizo el mecanismo viejo, `offset.vuelveAlBorde` con `gananciaMs=-1778`, desde
> que se quitó la guarda del 73—, así que ON no introduce una clase de artefacto
> visual nueva: añade un disparador más para uno que ya se venía viendo. Queda
> sin verificar en pantalla **qué se ve** en un salto de 12 s, y conviene mirarlo
> en la primera sesión que alguien tenga el canal puesto. Una sola caja, un solo
> canal.

---

### El salto que creí desperdiciado era la cura — 2026-10-11

Cierre del **pendiente 73** con el enunciado refutado, por decisión de Edgar
tras la medición. Es el tercero de la familia 70/71/73 que resulta estar mal
enunciado, y los tres por el mismo motivo: leer `currentLiveOffset` como si
midiera la distancia al final de los datos.

La sesión es la tarde del 10 en hora de la caja —20:13 a 01:12 UTC—, 298
minutos de `mileniosd` con «Volver al borde solo si el salto adelanta»
**encendido**, que era lo que faltaba validar en pantalla.

#### Lo que la guarda hizo, y fue exactamente lo escrito

```
15:45:37.261 WARN offset.saltoNoAdelanta offsetMs=71200 ventanaMs=32967
             posMs=28095 destinoMs=18967 gananciaMs=-9128 numero=1
```

El criterio de éxito estaba escrito de antemano y se cumplió al pie de la
letra: el salto que iba 9,1 s hacia atrás no se dio, el cableado llega hasta el
final y la pastilla de degradación lo decía.

#### Lo que pasó 1,4 segundos después

```
15:46:00  pos 31.2  buffer 1.7  → corte
15:46:02  pos 30.2  buffer 2.7  → corte
15:46:04  pos 29.3  buffer 3.7
15:46:06  pos 31.3  buffer 1.7  → corte
```

**12 cortes en 33 segundos, uno cada tres.** Es el pendiente 75: la posición
pegada al borde de un origen que publica más despacio que el reloj. El salto
declinado habría movido la posición de 28,1 a 19,0 s —**alejándola** del borde,
9 s más adentro del buffer—, que es precisamente lo que el bucle necesita.

Y no es una conjetura, porque el comportamiento anterior sí dio ese salto y
está medido en el volcado de la mañana:

```
11:58:38  offset.vuelveAlBorde  posAntes 26843 → destino 19267   (1 corte)
11:58:40  pos 20.3  buffer 12.9
11:58:50  pos 22.2  buffer 11.1      30 segundos seguidos
11:59:00  pos 21.0  buffer 12.3      entre 10 y 13 s de buffer
11:59:08  pos 23.4  buffer  9.8      cero cortes
```

Un corte, y compró treinta segundos estables. La guarda quitó eso.

| | mañana, sin guarda | tarde, con guarda |
|---|---|---|
| ráfagas | 3 | 2 |
| cortes por ráfaga | 7, 6, 6 | **17, 18** |
| segundos parado por ráfaga | 54, 36, 30 | **76, 82** |
| bucles de inanición | **0** | **2** (25 de los 35 cortes) |
| saltos hacia atrás | 3, todos dados | 1, declinado |

#### Hasta dónde llega la evidencia

Del encadenamiento «declino el salto → aparece el bucle» hay **una sola
muestra**. En la segunda ráfaga el bucle apareció igual **sin** haber declinado
nada, porque allí el mecanismo no se evaluó ni una vez en 38 segundos; por qué
no se evaluó no se puede afirmar con el log que hay, y de eso sale el pendiente
76. O sea: el bucle no lo causa solo la guarda. Lo que sí está medido es que la
guarda le quitó la única cura disponible cuando la tuvo a mano.

#### Lo que queda escrito para no repetirlo

**La ganancia de un salto no se mide por acercarse al directo.** Se mide por el
margen de buffer que deja el destino, que es lo que `ventana − objetivo` ya
calcula. El comportamiento anterior estaba más cerca de lo correcto que la
guarda, y el enunciado del 73 confundió el instrumento con el fenómeno por
tercera vez en dos días.

**Y un aviso sobre el 74**, de leer el código y no de medir: la corrección por
velocidad se gobierna con el mismo `currentLiveOffset` que miente cuando el
playlist se congela. Con el offset leyendo 70 s aceleraría para alcanzar un
borde que no existe, o sea empujaría hacia el bucle del 75 en vez de sacarlo de
él. No se puede adoptar a ciegas.

#### Lo bueno de la sesión

**4 h 10 min con cero cortes**, de 15:46:16 a 19:56:44 en hora de la caja. Es
el tramo limpio más largo medido en este proyecto; el anterior eran 15 minutos.
Los 35 cortes caben en dos ráfagas de dos minutos separadas por esas cuatro
horas, y las dos empiezan con la firma de parada del origen. La de 15:44 está
confirmada desde el otro extremo —el vigilante de esta máquina registró `el
origen tardó 65.1 s en publicar un segmento de 2.8 s`—; la de 19:56 no, porque
el vigilante ya se había parado: de esa solo hay la firma de la caja, y eso es
inferido.

Sin fuga de memoria: la RAM libre osciló entre 677 y 769 MB las cinco horas,
+6 MB de mediana a mediana. CPU mediana 7 %, p95 8 %.

**Estado:** 73 cerrado y refutado. 75 y 76 abiertos. El interruptor se queda en
el menú, apagado, porque su cableado es el que reusará el criterio nuevo.


### Tener la fuente de Media3 contesta en diez minutos lo que costó dos noches — 2026-10-10

Entrada de herramientas, no de motor, pero los dos hallazgos son de motor.

Se clonó `androidx/media` en la etiqueta **1.8.0** —la fijada en
`libs.versions.toml`— en `/home/proyectos/referencia/`, **fuera del
repositorio** para no tocar el diff contra upstream. Hasta hoy solo teníamos
los AAR compilados y todo lo del live offset se venía deduciendo de medidas.

#### Lo que corrige: el «suelo» no existe

`LIVETV_ENGINE.md` lleva desde el 2026-09-24 diciendo que sin
`EXT-X-SERVER-CONTROL` el reproductor impone un suelo de `3 × TARGETDURATION` y
que «Media3 no baja de ahí». Leído el código, es falso dos veces:

- **El arranque es `duración − objetivo` redondeado hacia atrás al principio
  del segmento que lo contiene** (`getLiveWindowDefaultStartPositionUs`). Ahí
  está el desajuste entero: con segmentos de 2,8 s, pedir 14 000 da hasta
  16 800. Medido: 16 674 y 16 707.
- **`3 × TARGETDURATION` es la rama de reserva** de `getTargetLiveOffsetUs`
  —«Fallback, see RFC 8216»—, y solo se usa cuando el `MediaItem` no trae
  objetivo. Nosotros sí lo traemos, así que nunca se ejecuta.

De paso cae la columna `sueloMs` que yo mismo había añadido una hora antes: no
medía un suelo, medía el objetivo aplicado, y salió 14 000 clavados. Pasa a
llamarse `objetivoAplicadoMs`. **Dos afirmaciones mías sobre el mismo número en
el mismo día, las dos deducidas de dos puntos**, y las dos las tumbó leer un
método.

#### Lo que destapa: el reproductor tiene corrección de offset y la llevamos apagada

En `updateLiveConfiguration`:

```java
boolean disableSpeedAdjustment =
    mediaItemLiveConfiguration.minPlaybackSpeed == C.RATE_UNSET
        && mediaItemLiveConfiguration.maxPlaybackSpeed == C.RATE_UNSET
        && playlist.serverControl.holdBackUs == C.TIME_UNSET
        && playlist.serverControl.partHoldBackUs == C.TIME_UNSET;
```

Nosotros construimos la `LiveConfiguration` **solo con `targetOffsetMs`**
(`Media3LiveEngine.kt:372`) y nuestros playlists no traen `HOLD-BACK`. Se
cumplen las cuatro condiciones: `minPlaybackSpeed` y `maxPlaybackSpeed` quedan
en `1f` y **ExoPlayer no corrige el offset nunca**.

O sea que toda la familia 70/71/73 —el offset que se va y no vuelve, el salto
que lo devuelve a costa de un corte, el salto que iba hacia atrás— existe
porque el mecanismo que el reproductor trae para esto está desactivado por
omisión. Va como **pendiente 74**, y si funciona hace innecesaria la vuelta al
borde en el caso normal: corregir variando la velocidad un 2 % no cuesta
ningún rebuffer.

**Estado:** cerrada en lo de herramientas; abre el 74.

### Tres de cada nueve vueltas al borde iban hacia atrás — 2026-10-10

**Síntoma:** con el salto calculado ya activo, el primer salto de cada ráfaga
deja el offset en 80 s y no recupera nada. Los otros dos sí. Pendiente 73.

**Hipótesis, y esta vez verificada antes de escribir código:** el salto no
falla, **va en dirección contraria**. Las tres instancias son idénticas:

```
pos antes 26 843 · ventana 33 267 · destino 19 267 → 7,6 s HACIA ATRÁS
```

Pasa porque el offset que dispara el salto está inflado por una lista que no
avanza —`currentLiveOffset` es reloj de pared contra `EXT-X-PROGRAM-DATE-TIME`—
mientras la posición ya está a 6,4 s del final de la ventana. No hay a dónde
saltar, y el salto cuesta un rebuffer: 3 de los 19 de la sesión.

**Cambio:** la decisión sale de `onTimelineChanged` a
`engine/VueltaAlBorde.kt`, que recibe aritmética y devuelve
`Salta` / `NoAdelanta` / `NoHaceFalta`. Las tres guardas que dependen del
estado del reproductor —primer fotograma, `STATE_READY`, enfriamiento— se
quedan en el motor. Con `NoAdelanta` no se salta: sale
`offset.saltoNoAdelanta` con la ganancia negativa a la vista y **se gasta el
enfriamiento igual**, así que se vuelve a mirar a los 30 s, que es exactamente
cuando llegaba el salto que sí servía. La recuperación no se retrasa; lo que se
ahorra es el corte.

Detrás de «Volver al borde solo si el salto adelanta», **apagado de fábrica**:
con el interruptor apagado el salto se da igual que antes, y lo único que se
gana es la columna `gananciaMs` en el log.

**Lo que esto se llevó de paso:** la línea `offset.noSeAplica` publica una
columna más. La causa que escribía antes —«sin `EXT-X-SERVER-CONTROL` el suelo
es 3×TARGETDURATION»— era una atribución, y falsa.

> **Y la primera versión de esta corrección también lo era.** Llamé `sueloMs` a
> la columna nueva y publiqué que el suelo de `mileniosd` eran 9 s. La columna
> salió **14 000 clavados**, que es justo lo que pedíamos: no medía ningún
> suelo. Lo que mide es dónde pone Media3 el arranque, y la respuesta está en
> `HlsMediaSource.getLiveWindowDefaultStartPositionUs`, no en una regresión
> sobre dos puntos. Se llama `objetivoAplicadoMs`. Ver la entrada siguiente.

**Nueve pruebas con los nueve saltos medidos**
(`VueltaAlBordeTest`), incluida la que fija el margen del pendiente 72: con la
sesión sana en 19,0-19,5 s y el umbral en 19,8, quien toque la fracción o el
margen va a ver aquí a quién rompe.

**Prueba:** pendiente. Criterio dicho antes de medir: en cada ráfaga
`offset.saltoNoAdelanta` **en lugar del primer** `offset.vuelveAlBorde`, los
saltos restantes dejando `trasElSalto` en 17-19 s, los cortes por ráfaga de ~6
a ~4 y cero `BEHIND_LIVE_WINDOW`.

**Estado:** abierta, pendiente de validación en pantalla.

### El salto calculado sirve, y el offset que lo dispara miente — 2026-10-10

**Síntoma:** la noche anterior, 547 vueltas al borde en 9,3 h que no devolvían
al directo y 549 de los 579 cortes provocados por ellas (pendiente 70).

**Prueba:** 203 minutos de `mileniosd` de día, con `resyncCalculado=ON`,
volcado `livetv-20261010-142635.txt`. Es la primera medición del arreglo.

**Resultado: de 547 saltos en 9,3 h a 9 en 3,4 h**, y la columna
`offset.trasElSalto` —añadida para esto— dice cuáles sirven:

| salto | pos antes | ventana | destino | ganancia | offset después |
|---|---|---|---|---|---|
| 1, 4, 7 | 26 843 | 33 267 | 19 267 | **−7 576** | 80 s — falló |
| 2, 5, 8 | −41 844 | 33 600 | 19 600 | +61 444 | 19,3 s ✓ |
| 3, 6, 9 | 326 | 33 600 | 19 600 | +19 274 | 18,5 s ✓ |

Seis de nueve dejan el directo donde debe. **Cerrado el 70 y el valor de
fábrica invertido**, que es lo único que cambia este commit en el motor.

**Los tres que fallan saltan hacia atrás**, y eso da la causa que faltaba.
`currentLiveOffset` es reloj de pared contra `EXT-X-PROGRAM-DATE-TIME`: cuando
el playlist deja de crecer, ese número sube sin límite —39 → 53 → 72 → 81 s—
**aunque el reproductor ya esté pegado al final de todo lo que existe**. En el
salto 1 la posición está a 6,4 s del final de una ventana de 33,3 s: no hay a
dónde ir y el salto cuesta un corte.

#### Lo que esto le hace al pendiente 71

Lo cierra, y desmiente su enunciado. «Un reinicio deja el reproductor en la
cola de la ventana» era una inferencia de los offsets de 64 y 66 s de la noche
anterior, y hoy se ve el mismo número —72 y 80 s— **con la posición a 26,8 s de
una ventana de 33,3**. No había nada en la cola: era este offset inflado por
una lista congelada. `prepare()` no tiene ningún defecto que arreglar.

#### Las tres ráfagas de cortes son de aguas arriba de la caja

Los 19 cortes están todos dentro de tres ráfagas de dos minutos —11:57, 12:12
y 12:29—, con **169 de los 203 minutos sin un solo corte, incluidos los últimos
115 seguidos**. La firma de cada ráfaga es inconfundible:

```
12:12:01  bufferS=10.8  directoS=18.9
12:12:03  bufferS=8.8   directoS=18.9
12:12:05  bufferS=6.8   directoS=18.9
12:12:07  bufferS=4.8   directoS=18.9
12:12:09  bufferS=2.9   → corte
```

En marcha normal el buffer oscila entre 11 y 15 s; aquí **cae 2 s por cada 2 s
de reloj** hasta vaciarse, y ~50 s después Media3 lanza
`PlaylistStuckException`. O sea que la fuente dejó de entregar. `mileniosd`
llega por multicast de un proveedor de fibra, y Edgar ya sospechaba de su red
tras la noche. Desde el cliente no hay nada que hacer; lo que sí se puede es
**distinguir «Flussonic dejó de publicar» de «la caja perdió la red»**, y hoy
no se distingue: de ahí `herramientas/vigilar-playlist.py`.

#### Ratio, CPU y memoria

Ratio de rebuffer **1,00 %** en la sesión completa y **0,03 %** en el tramo
limpio de 115 minutos. CPU mediana 7 %, p95 8 %. **RAM libre 758 → 845 MB**:
sube, así que la pregunta de la fuga queda contestada por segunda vez y ahora
de día. Primer fotograma 2 550 ms.

#### Y el dato que destapa un pendiente nuevo

`offset.noSeAplica pedidoMs=14000 realMs=16674`. El canal tiene
`TARGETDURATION 3` y 12 segmentos de 2,8 s, así que el suelo de
`3 × TARGETDURATION` son **9 s, no 16,7**: no es el suelo lo que manda aquí.
Medido contra las dos observaciones anteriores —8 000 → 10 200 el 09-oct,
14 000 → 16 674 hoy—, el modelo que encaja es
`real ≈ max(pedido, 3 × TARGETDURATION) + un segmento`, porque la
reproducción solo puede empezar en un límite de segmento. **La causa que
escribe hoy el motor en esa línea es una atribución, no una medición**, y por
eso se corrige.

Lo grave es la consecuencia. El disparador de la vuelta al borde compara con
**la mitad de la ventana**: 16,8 s. El directo sano se asienta en **19,0-19,5
s**, y el margen mínimo son 3 s. O sea que un canal **perfectamente sano** está
a 300-800 ms de resincronizar cada 30 segundos para siempre. No es una trampa
latente: es el margen en el que llevamos midiendo. Va como pendiente 72.

### El respaldo ya se elige solo, y el 1080i por software cuesta 4,5× — 2026-10-09

Primera vez que libVLC se elige **sin ningún interruptor de motor**: el canal
llega marcado entrelazado desde el `config.json` del site y la cascada decide.
Cierra la cadena del pendiente 53 y la salvedad con la que se cerró M6.

Edgar corrigió el barrido en el panel del servidor de canales —el control nuevo
del 09-oct— y el site publica ahora:

| Canal | `interlaced` | Lo que es |
|---|---|---|
| `estrellassd` | **true** (corregido) | Flussonic decía `false` sobre un 480i |
| `estrellashd` | **false** (corregido) | cine 3:2; Flussonic decía `true` |
| `hbohd` | **false** (corregido) | igual |
| `discoveryhd` | true | el único entrelazado de verdad |

En la caja, de fábrica salvo «Simular VPU que no desentrelaza». «Forzar
desentrelazado» **apagado**, que es lo que hace significativa la prueba:

```
plan.construido canal=estrellassd motor=libvlc video=SW_VLC deint=SOFTWARE
  motivo=el VPU de este modelo no desentrelaza, libVLC por software · deint por software
degradacion=VPU sin deint (simulado)
```

#### El precio del nivel 2, medido en los dos tamaños

| Canal | Qué es | Latidos | CPU (mín/mediana/máx) | Rebuffers | 1.er fotograma |
|---|---|---|---|---|---|
| `estrellassd` | 480i MPEG-2 | 18 | 13 / **14** / 20 % | 0 | 868 ms |
| `discoveryhd` | 1080i H.264 | 41 | 58 / **63** / 71 % | 0 | 326 ms |

**4,5 veces más CPU por el mismo trabajo en HD**, y el juicio de Edgar lo
acompaña: `estrellassd` «fluida», `discoveryhd` «se ve bien pero ligeramente
forzada». Ninguno perdió el directo —la posición avanza 2,0 s por latido de 2 s
en los dos— ni rebufferizó, y la RAM libre se mantuvo plana.

#### Lo que esto decide del pendiente 63

Que el camino está probado en HD **y que no se debe usar ahí**. `discoveryhd`
por hardware va perfecto —M5: sin peine, 29,9 fps— y por software cuesta el
63 % de la caja para llegar a lo mismo, con el margen justo para que cualquier
otra cosa que pase en el sistema se note en pantalla.

Así que `vpuDeinterlaces: false` por modelo queda descartado para esta caja no
por sospecha sino por medición: arrastraría a software un canal que no lo
necesita. **La granularidad tiene que ser por códec**, y la vía limpia sigue
siendo publicar el veto de decoders por modelo (63): vetar
`OMX.amlogic.mpeg2.decoder.awesome2` deja el MPEG-2 sin decoder de plataforma y
desemboca en la rama que ya existe y está probada, sin tocar el H.264.

#### Y un aviso que salía siempre

En el mismo volcado, `plan.codecDiscrepante` en las dos sesiones:
`declarado=video/mpeg2 observado=mpeg2video`, que es el mismo códec escrito de
dos maneras. `VlcLiveEngine` publicaba como `videoMime` el códec **declarado**
en el `config.json`, o sea comparaba el dato consigo mismo — el fallo del 61
con el audio, dos líneas más arriba en el mismo bloque de código. Corregido
(65). Lo que importa no es el ruido: así nunca habría detectado una
discrepancia real.

### El veto funciona, y los cortes de los 1080i tienen fuente medida — 2026-10-09

Dos cosas en el mismo volcado: 275 minutos, ocho sesiones, la más larga de 2,5 h
—la más larga del proyecto—.

#### El veto por modelo, validado

Con **todo de fábrica**, sin un solo interruptor:

```
caps.decodersVetados cuantos=1 nombres=OMX.amlogic.mpeg2.decoder.awesome2
plan.construido canal=estrellassd motor=libvlc video=SW_VLC deint=SOFTWARE
plan.construido canal=discoveryhd motor=media3 video=HW
```

Las dos mitades: `estrellassd` se va a libVLC sola —0 cortes, 16 % de CPU— y
`discoveryhd` sigue por hardware. El veto **no casa de más**, que era la mitad
que había que comprobar. Cierra el pendiente 63.

#### Y los cortes que Edgar juzgó no viables

| Canal | Motor | Minutos | Cortes | Por hora | Mediana | Máx | Ratio |
|---|---|---|---|---|---|---|---|
| `discoveryhd` | media3 | 106,7 | 26 | 14,6 | 194 ms | 1434 ms | 0,14 % |
| `discoveryhd` | media3 | 149,7 | 39 | 15,6 | 289 ms | 1656 ms | 0,17 % |
| `hbohd` | media3 | 15,2 | 6 | 23,6 | 416 ms | 1623 ms | 0,37 % |
| `estrellassd` | libvlc | 2,1 | 0 | — | — | — | 0 % |

**No es una regresión de nada de hoy**, y conviene decirlo con el número al
lado: la misma caja y el mismo canal dieron **24,9 cortes/hora** el 08-oct, con
ratio 0,24 %. Lo que cambió es la duración de la sesión —de 24 minutos a 150—,
así que el recuento absoluto pasó de 10 a 39. El ratio bajó.

Pero cinco de esos cortes pasan del segundo, y eso sí se ve. El juicio de «no
viable» es sobre el recuento, y el recuento es real.

#### La forma del fallo, medida por los dos lados

**En la caja**, 7 681 latidos de la sesión larga:

| | buffer |
|---|---|
| p1 | 3,6 s |
| p50 | **6,2 s** |
| p95 | 8,1 s |
| máximo | **10,0 s** |

Y la distancia al directo, mediana **11,3 s**. El techo del buffer **es la
distancia al directo**, no nuestro `LoadControl`: el cliente carga hasta el
borde de emisión y ahí se queda. Justo antes de cada corte el buffer vale 4,0 s
de mediana, frente a 6,2 de la sesión entera, o sea que **se vacía
progresivamente**: es falta de datos, no un tropiezo del decodificador.

**En el origen**, medido desde esta máquina sin tocar la caja: pidiendo el media
playlist cada segundo durante 5,5 minutos, 156 segmentos nuevos.

```
segmentos que llegaron >0,5 s tarde: 35 de 156   (22 %)
el peor: +1,27 s   (uno de 2,04 s llegó 3,01 s después del anterior)
```

**El origen publica con ~1 s de retraso en uno de cada cinco segmentos.** Un
cliente con 6 s de margen absorbe uno; tres seguidos se comen la mitad del
colchón, y el p1 de 3,6 s dice que eso pasa.

#### Por qué el margen es de 6 s y no de 15

Porque sentarse más atrás del directo es lo único que lo agranda, y hoy no se
está usando el sitio que hay:

| | medido hoy |
|---|---|
| Ventana DVR de `discoveryhd` | **34,7 s** (14 segmentos) |
| Mitad de ventana, el techo del contrato | 17,3 s |
| `targetOffsetMs` que publica el site | 8 000 |
| Suelo que impone la falta de `EXT-X-SERVER-CONTROL` | 3 × TARGETDURATION ≈ 10,2 s |
| Dónde se asienta de verdad | **11,3 s** |

O sea que el 8 000 del `config.json` **es una ficción**: el suelo lo sube a 10,2
y ahí se queda, a menos de dos tercios de lo que la ventana permite. Subirlo a
14 000 —que cabe en la mitad de ventana de los cuatro canales medidos— casi
dobla el colchón sin tocar el headend y sin que el abonado note nada: ya va
~11 s por detrás del aire.

La otra mitad es del headend y es la de siempre: más segmentos en la ventana
(`segment_count`) da sitio para sentarse más atrás todavía.

### 98 minutos de pantalla muerta, y el rescate que nunca empezó — 2026-10-09

Edgar: *«solo visualicé un canal durante un largo tiempo, parece que se quedó
detenido»*. Se quedó detenido, y el log dice exactamente eso durante **98
minutos seguidos**:

```
19:19:49  estado=almacenando reproduciendo=false posS=-37.9    sinAvanzarMs=1637 bufferS=35.8 directoS=73.6
20:57:27  estado=almacenando reproduciendo=false posS=-5895.1  sinAvanzarMs=1312 bufferS=35.8 directoS=5932.0
```

2 927 latidos iguales. El reproductor parado en un punto que la ventana DVR ya
había dejado atrás —de ahí la posición negativa—, **con 35,8 s de datos delante
sin consumir**, y a 99 minutos del directo. Ni un error, ni un reintento, ni un
escalón del vigilante. La escalera de rescate de tres escalones, escrita,
probada y activa de fábrica, **no llegó a empezar**.

#### Por qué no empezó

`atascado` se definía como `msSinceProgress > 10 s`, y el progreso se medía así:

```kotlin
if (pos != lastPositionMs) { lastPositionMs = pos; lastProgressAtMs = ahora }
```

**Cualquier cambio de la posición contaba como avance.** Y en ese estado la
posición cambiaba sin parar: caía dos segundos por cada dos segundos de reloj,
porque la ventana corría y el reproductor no. `sinAvanzarMs` nunca pasó de
2 636 ms. Visto desde el vigilante, ese canal estaba progresando.

El otro mecanismo que podría haberlo salvado tampoco podía: la vuelta al borde
exige `STATE_READY`, y el reproductor estaba en `STATE_BUFFERING` todo el
tiempo. Disparó **una vez** a los 42 s de offset —cuando aún estaba listo— y
nunca más.

#### El arreglo, y el que estuvo a punto de salir mal

Lo primero que escribí fue «progresar es que la posición **suba**». La prueba
de la clase nueva lo tumbó antes de salir del repositorio, con los números de
la propia sesión sana: en un directo la posición se mide desde el principio de
la ventana y la ventana corre al mismo ritmo que la reproducción, así que **la
posición no sube: se queda quieta oscilando** —banda de 19,1 a 23,6 s durante
minutos—. Ese arreglo habría despertado al vigilante cada veinte segundos en
todos los canales.

La definición que sí distingue los dos fallos conocidos es **progresar es estar
reproduciendo y que la posición cambie**:

| | reproduciendo | posición | ¿atasco? |
|---|---|---|---|
| Directo sano | sí | oscila | no |
| Rebuffer corriente (194 ms de mediana) | no, un instante | cualquiera | no, no llega a 10 s |
| **El fallo del 09-oct** | **no, para siempre** | cambia | **sí** |
| **El fallo del 30-sep** | sí | clavada | **sí** |

Cada mitad de la frase viene de uno de los dos, y ninguna sola los ve los dos.
Está en `RelojDeAvance`, con siete comprobaciones que llevan los números
medidos de las dos sesiones.

#### Y lo que la misma sesión dice del pendiente 67: el offset funcionó

Esa sesión era la prueba de subir `targetOffsetMs` a 14 000 desde el panel, y
en sus 16 minutos sanos salió exactamente lo previsto:

| | 8 000 (antes) | 14 000 |
|---|---|---|
| Buffer p5 | 4,3 s | **9,1 s** |
| Buffer mediana | 6,2 s | **11,1 s** |
| Distancia al directo | 11,3 s | 16,0 s |
| Cortes | ~15/hora | **0 en 16 min** |

El colchón se dobla y los cortes desaparecen. Los 12 rebuffers de la sesión
están **todos** dentro de una ventana de 63 s que abre un
`ERROR_CODE_IO_UNSPECIFIED ... Source error`: no son el goteo de antes, es el
origen cayéndose. Y 16,0 s de offset quedan 3 s por debajo del punto en que la
vuelta al borde se dispararía (media ventana + 3 s = 19,0 s), así que el valor
no está pegado a su límite.

Queda medir una sesión larga **sin** caída de origen antes de tocar el valor de
fábrica, que es Modo A.

### El rescate, validado en pantalla con dos cortes provocados — 2026-10-09

Edgar provocó los dos fallos a propósito y **los dos se curaron solos**, con el
cartel de «sin señal, reconectando» en pantalla mientras duraba. Es la
validación del pendiente 69 y la primera vez que la escalera del vigilante se
ve funcionar entera.

#### A1 — reiniciar el canal en Flussonic

```
21:14:44  player.error ERROR_CODE_IO_UNSPECIFIED Source error  bufferedMs=0
21:14:44  offset.superaLaVentana ventanaMs=6506     ← Flussonic reconstruyendo su playlist
21:14:53  offset.superaLaVentana ventanaMs=13046
21:14:54  vigilante.atascado estado=almacenando posS=28.2 bufferS=0.0 directoS=-9.4 sinAvanzarMs=10958
21:14:54  vigilante.saltaAlBorde intento=1
21:15:05  offset.superaLaVentana ventanaMs=26357
21:15:06  vigilante.rehacePreparacion intento=2
21:15:08  player.playing liveOffsetMs=13048
21:15:10  vigilante.recuperado segundosAtascado=16 escalonAlcanzado=2
```

**16 s de atasco, curado en el escalón 2.** Y el límite no es nuestro: las
líneas de `offset.superaLaVentana` miden a Flussonic rehaciendo su ventana de
6,5 a 26,4 s, o sea **21 s para volver a tener DVR**. El cliente no puede
recuperarse antes que el origen, que es justo lo que advierte la nota de §10.

#### A2 — cable de red desconectado hasta que paró

```
21:16:11  load.retry attempt=1 delayMs=1000 cause=HttpDataSourceException
21:16:18  load.retry attempt=4 delayMs=8000
21:16:28  vigilante.atascado estado=almacenando posS=29.8 bufferS=2.8 directoS=25.2 sinAvanzarMs=10905
21:16:28  vigilante.saltaAlBorde intento=1
21:16:40  vigilante.rehacePreparacion intento=2
21:16:43  load.retry attempt=5 cause=InvalidResponseCodeException   ← la red ya contesta
21:16:52  vigilante.reconstruye intento=3
21:16:54  frames.first msDesdePrepare=1575
21:16:54  vigilante.recuperado segundosAtascado=26 escalonAlcanzado=3
```

**26 s de atasco, y hubo que llegar al escalón 3** —reconstruir el reproductor
desde dentro—, que nunca se había visto hacer falta de verdad. Los dos primeros
escalones fracasaron porque la red seguía caída; el tercero cayó justo después
de volver.

El cambio de excepción marca el instante del regreso: `HttpDataSourceException`
es «no hay red» y `InvalidResponseCodeException` es «hay red y el servidor
contesta». **De ahí a la imagen, 11 s**, que sí entra en el «aceptable» de §10.

#### Lo que se aprende de los dos

- **La política de reintentos funciona y es visible**: 1, 2, 4, 8 s de espera
  creciente, sin cerrar el reproductor, que es lo que exige §6.
- **Los tres escalones sirven y están bien espaciados.** No hubo saltos
  encadenados ni rescates en falso.
- **Detectar cuesta 10 s por diseño** (`WATCHDOG_STALL_MS`) y cada escalón otros
  12. Para un corte corto no importa —de eso se encargan los reintentos de
  ExoPlayer— pero significa que el vigilante nunca va a recuperar en menos de
  diez segundos. Con el objetivo «aceptable» de §10 en 15 s, el margen es de
  cinco: conviene no tocar esos dos números sin volver a medir esto.
- **El aviso en pantalla llegó**, que es la otra mitad de §6: el abonado vio
  «sin señal, reconectando» y no una pantalla negra muda.

#### Y una confirmación del pendiente 36, de paso

```
tracks.crudo grupos=7 detalle=video[?/avc*] | audio[es/mp4a-latm] | audio[es/mp4a-latm*] | audio[en/mp4a-latm] | …
audio.pistas cuantas=3 idiomas=[spa, spa, eng]
```

`discoveryhd` entrega **tres** pistas de audio y dos son español. El audio
duplicado del master está medido y le llega al abonado como una opción de más
en la barra. Es del headend.

### 38 minutos sin un corte, y los objetivos de §10 cumplidos — 2026-10-09

La prueba B, y la primera sesión larga limpia del proyecto. Con todo de fábrica
y `targetOffsetMs: 14000` publicado por el site:

```
latidos=1152  (38 min)
buffer    mín=6.9  p1=7.9  p5=8.8  p50=10.5  p95=12.6  máx=13.5
directo   15.9 s, constante
posición  16.6 a 27.1   (nunca negativa: nunca salió de la ventana)
cpu       mediana 8 %
```

**Cero `player.rebuffer`, cero `load.retry`, cero escalones del vigilante.** El
único `ERROR` del volcado es el del cambio de canal al arrancar la sesión, que
es el pendiente 68 y no afecta a la reproducción.

| Métrica de §10 | Objetivo | Medido |
|---|---|---|
| Rebuffer ratio | < 0,3 % | **0 %** |
| Rebuffers por hora | < 1 | **0** |
| Uptime continuo | > 48 h | 38 min limpios (sin medir más) |

#### Lo que esto zanja

**La pregunta abierta del 08-oct sobre §10 ya no hace falta contestarla.** Ese
día «rebuffers por hora» incumplía ocho veces el objetivo mientras el ratio lo
cumplía, y se propuso contar solo los cortes de más de 500 ms. No hay que
cambiar la definición: lo que fallaba era el colchón, y arreglado el colchón la
métrica pasa tal como está escrita. Una métrica que incomoda suele estar
midiendo algo.

#### Y la validación del arreglo del vigilante, por su lado seguro

```
sinAvanzarMs  mediana=0  p95=0  MÁXIMO=8 ms     (umbral: 10 000)
```

Ocho milisegundos en 1 152 latidos. La definición nueva de progreso —reproducir
**y** moverse— no produce ni un falso positivo en 38 minutos, que era el riesgo
del arreglo y la razón de que el primer intento se descartara.

#### El arreglo vive en el servidor, no en la app

Con esto, **no hace falta subir el valor de fábrica de la app**, que era lo que
iba a proponer y es Modo A. El sitio correcto es el generador, porque la ventana
DVR la mide él y es distinta en cada site: desde `servidor-canales@e29f980`
publica el 45 % de la ventana medida, con suelo en 8000 y techo en 14000. Lo que
sirve hoy el site de pruebas:

```
discoveryhd 14000   hbohd 14000   estrellassd 14000   beisbol 14000
espnsur4abr 13000   once 10000    canal22sd 10000     espn 9400
```

Los cuatro últimos son los streams de producción con ventanas cortas: cada canal
recibe lo que su propia segmentación permite, sin que nadie escriba un número.
El 8000 de `LiveTuning` se queda como lo que debe ser, el último recurso para un
canal que no lo declare.

### Bloque B: tres etiquetas que mentían — 2026-10-10

Las tres piezas de este bloque son lo mismo visto tres veces: **un dato que la
app enseña y que no es verdad**. Ninguna cambia cómo se reproduce nada.

#### 58 — el idioma de las pistas de libVLC

La barra decía «sin idioma» en los canales de doble audio, que son justo los que
necesitan que el abonado pueda elegir: en algunos satélites la etiqueta miente y
cambiar de pista es el único remedio (`CLAUDE.md` §6).

El dato **sí está en el manifiesto**. Medido con `ffprobe` sobre el master de
`discoveryhd`:

```
stream|index=0|codec_name=aac|tag:language=spa
stream|index=1|codec_name=aac|tag:language=eng
stream|index=2|codec_name=aac|tag:language=spa
```

Lo que pasa es que libVLC no lo propaga a `IMedia.AudioTrack.language` en HLS.
Lo que sí da es la descripción, y los masters de Flussonic la escriben con el
código delante — `NAME="spa a1"`, `NAME="eng a2"`—. Así que cuando el idioma
declarado viene vacío, se rescata del texto: `LanguageNormalizer.enTexto()`.

**La regla es a propósito estrecha**: una palabra suelta de dos o tres letras,
sin dígitos. Lo que no se podía hacer es pasar el texto entero por `normalize`,
que devuelve tal cual lo que no conoce y habría convertido «audio» en un idioma.
Así `spa a1` da `spa`, y `Track 1`, `Disable`, `a1` y `5.1 surround` no dan nada.
Nueve comprobaciones, incluido el límite conocido: `xyz pista` da `xyz`, y se
acepta porque el daño es una etiqueta rara frente a dejar fuera idiomas de
verdad.

Y se añade `vlc.pistasCrudas`, el volcado en bruto de las dos fuentes que
libVLC ofrece, para que «la barra no dice el idioma» y «libVLC no lo sabe» dejen
de parecerse en el log. Es el equivalente del `tracks.crudo` de Media3.

#### 46 — la sección cerrada, por fin mirable

Su lógica tiene nueve comprobaciones y el camino autorizado está medido contra
el registro de producción, pero **la pantalla no la había visto nadie en una
tele**, y es la que ve un abonado al que le acaban de cortar el servicio. Para
llegar a ella había que levantar un registro que denegase.

Ahora hay un interruptor en el menú, apagado de fábrica, con **dos textos**: el
genérico, corto, y el de la autorización caducada, que son dos frases largas y
es el que puede desbordar a 10 pies de distancia. Lo que hay que mirar es la
maquetación, no el camino.

#### 54 — el modo de desentrelazado

Dos arreglos, ninguno de comportamiento:

- **`GPU_SHADER` retirado del `enum`.** Era el nivel 3 de la cascada y
  `PlanBuilder` no lo devolvía en ninguna rama. Un valor que nadie puede
  producir, puesto en un `enum`, se lee como una capacidad que la app tiene.
- **`VPU` dice ahora lo que significa.** El plan añade el motivo «se espera que
  lo desentrelace el VPU (sin verificar)», porque `deint=VPU` a secas se lee
  como «hay desentrelazado» cuando lo que quiere decir es «la app no ha hecho
  nada y confía». Esa lectura es la que confundió el diagnóstico del peine de
  `estrellassd` durante M5.

De paso, `LIVETV_ENGINE.md` §4.4 deja escrito que el nivel 2 cubre también HD
pero que **el precio lo hace inviable** —63 % de CPU contra 14 %, medido—, y que
para un decoder que existe y entrega mal la llave es `blockedDecoders` y no esa
tabla.

### El volcado en bruto encontró una pista fantasma, y el simulador no simulaba — 2026-10-10

Dos correcciones del bloque B, las dos del mismo volcado de la caja.

#### La pista de audio que no existía

Esto es lo que el instrumento nuevo —`vlc.pistasCrudas`, añadido horas antes—
enseñó en `estrellassd`, un canal con **un solo** audio:

```
vlc.pistasCrudas delMedio=/ | esl/?  descripciones=-1:Disable | 1:Track 2 - [esl]
audio.pistas cuantas=2 idiomas=?,esl motor=libvlc
```

**El pendiente 58 estaba mal diagnosticado.** No era que libVLC devolviera el
idioma nulo: devuelve `esl` perfectamente en la pista buena —y por eso el
rescate del texto, que también se escribió ayer, no hacía falta aquí—. Lo que
devuelve además es **una pista fantasma sin idioma, sin descripción y sin
canales**, y eso explica de una vez las dos cosas raras que se arrastraban:
el `cuantas=2` sobre un canal de un audio, y la opción vacía que la barra
ofrecía y nadie podía nombrar.

Se descartan las pistas sin idioma **y** sin descripción, que es lo que las hace
inservibles: no se pueden etiquetar ni elegir. Queda `vlc.pistasFantasma` para
que se vea cuántas se tiran.

El rescate del texto se queda, porque el caso al que apunta sigue siendo real
—los masters con `EXT-X-MEDIA` separados traen el idioma en `NAME`— y la
descripción de esta caja (`Track 2 - [esl]`) confirma que ahí viene.

#### Y el simulador de denegación no simulaba nada

Edgar activó el interruptor y la sección siguió abriendo. El log lo dice sin
ambigüedad:

```
22:28:26  dev.changed opciones=FINGE DENEGADO=1
22:28:52  plan.construido canal=estrellassd …      ← reproduciendo, con el simulador puesto
```

La causa es que el acceso se decide dentro de `refresh()`, y
`refreshSiHaceFalta()` **no refresca**: vuelve en cuanto ve que no cambió de
servidor y que no han pasado quince minutos. Una decisión correcta para la red y
equivocada para una pregunta que no necesita red.

Ahora el catálogo escucha la revisión del menú y, cuando ese interruptor cambia,
recalcula **solo el acceso** y lo emite. Sin red y sin rehacer la lista.

**Lección del par:** las dos cosas que se arreglan aquí las encontró el log, no
el razonamiento. La fantasma porque se añadió el volcado en bruto antes de
tocar el código, y el simulador porque Edgar probó el interruptor en vez de
creerse que funcionaba.

### Bloque B cerrado — 2026-10-10

Validado en pantalla por Edgar:

- **46**, la sección cerrada: los dos textos, el genérico y el largo de
  caducada, se ven bien en la tele. Era lo último que le faltaba a B9.
- **58**, el audio de libVLC: `estrellassd` enseña **una sola pista** con su
  idioma, no dos con una vacía.
- **54** no necesitaba pantalla: no cambia comportamiento, solo retira un valor
  del `enum` que nadie podía producir y hace que `VPU` diga lo que significa.

Quedan abiertos de la app dos de motor, los dos encontrados leyendo logs de
otras pruebas y ninguno visible para el abonado todavía: el **68** —un
`ERROR_CODE_FAILED_RUNTIME_CHECK` en cada cambio de canal, que cuesta entre 400
y 800 ms de zapeo— y el **64** —`enginesAllowed` no se respeta contra Media3—.
Los dos son Modo A, uno por APK.

### El error de cada sintonía: la superficie llega tarde — 2026-10-10

El pendiente 68, diagnosticado **sin tocar la caja**, con dos lecturas del
volcado del 09-oct y una del código.

#### Lo que no era

La secuencia sospechosa era esta, y la primera lectura la leyó mal:

```
engine.prepare engine=media3 …
engine.release canal=discoveryhd habiaPlayer=false    ← 2 ms después
engine.play
```

Ese `release` **no es un fallo**: lo hace `prepare()` como primera línea, para
construir sobre limpio, y está documentado en el propio método —«salen dos por
sintonía y eso es correcto»—. Conviene dejarlo escrito porque esa lectura
equivocada es la que hay que no repetir.

#### Lo que es

```
engine.attach                                              (.388)
player.error FAILED_RUNTIME_CHECK videoDecoder=null bufferedMs=0   (.397)
player.idle
player.buffering                                           ← se prepara otra vez
```

**El error cae siempre entre 3 y 9 ms después de `engine.attach`**, en las cinco
sintonías del volcado. Y el experimento natural lo confirma sin necesidad de
provocar nada: la **única** sintonía del volcado que no llamó a `attach` —la del
escalón 3 del vigilante, que reconstruye el motor reusando la superficie que ya
tenía— es también la única **sin** error. Y la más rápida:

| | `engine.attach` | Error | 1.er fotograma |
|---|---|---|---|
| Sintonías normales (5) | sí | sí, siempre | 1 725 – 2 054 ms |
| Reconstrucción del vigilante | no | **no** | **1 575 ms** |

La causa está en el orden. `prepare()` construye el reproductor, le da el
`MediaItem` y llama a `exo.prepare()`; la superficie no existe todavía —la crea
la vista de Compose unos milisegundos después— y llega luego por `attach()`. El
comentario del código decía «Media3 la acepta en caliente», y la acepta: a
cambio de reconfigurar el renderer de vídeo con la reproducción ya pedida, lo
que dispara una aserción interna y obliga a preparar entero otra vez.

#### El arreglo

`prepare()` deja el `exo.prepare()` para cuando llegue la superficie, y
`attach()` lo dispara. Detrás de **«Preparar tras tener la superficie»**,
apagado de fábrica, que reproduce el comportamiento anterior.

Con una red: si la superficie no llega en 1,5 s se prepara igual
(`engine.superficieNoLlego`). Sin ella, un cambio futuro en la interfaz que
dejara de entregarla daría pantalla negra permanente en vez del arranque de
siempre, y nadie lo relacionaría con esta espera.

#### Y un instrumento que faltaba

El volcado decía `error=ExoPlaybackException:Unexpected runtime error`, que es
el envoltorio con el que Media3 tapa cualquier aserción: con eso no se puede
diagnosticar nada sin reproducirlo con `logcat` delante, y eso exige la caja de
alguien. Ahora el log escribe **la cadena de causas**, tres niveles, con la
clase y la línea donde nació cada una. Sirve para este error y para el próximo.

### El error se va, el zapeo no mejora, y yo me había inventado el precio — 2026-10-10

Diecisiete sintonías de Edgar, once con el interruptor apagado y seis con él
encendido, cambiando entre los mismos canales.

| | Sintonías por Media3 | Con error | 1.er fotograma (mediana) |
|---|---|---|---|
| Apagado (lo de siempre) | 11 | **9 de 11** | 1 784 ms |
| **Encendido** | 6 | **0 de 6** | 1 794 ms |

**El arreglo funciona: el error desaparece.** Y **mi predicción era falsa**: dije
que costaba entre 400 y 800 ms de zapeo y no cuesta nada medible. Los mismos
canales, uno a uno, dan `+131, +27, −169, +25, +164, −134` ms: ruido.

#### De dónde salió el número que me inventé

De **una** muestra. La reconstrucción del vigilante del 09-oct dio 1 575 ms sin
`attach` y de ahí concluí que el resto perdía ese tiempo por el error. Pero esa
sintonía era un reinicio en caliente —reproductor ya construido, superficie ya
entregada, playlist en caché— y no se podía comparar con un arranque normal. La
comparación buena, la de hoy, dice que no hay diferencia.

**Lo que queda escrito:** el error no era el precio del zapeo. Los ~1,8 s se los
come otra cosa —descarga del primer segmento, inicialización del decodificador y
el punto de arranque que impone `3 × TARGETDURATION`— y eso sigue sin
desglosarse. Que `LIVETV_ENGINE.md` §6 hable de «1,1 a 1,5 s» viene de otra
medición, en otras condiciones, y no es el objetivo de esta.

Para §10 da igual: el zapeo p50 sale en **1,8 s**, por debajo del objetivo de
2 s, con el interruptor y sin él.

#### Lo que sí se gana, y la causa exacta

Nueve de cada once sintonías dejan de lanzar una aserción interna de Media3 y de
preparar el reproductor una segunda vez entera. No es velocidad: es que la caja
deje de hacer un trabajo que no sirve, y que el log deje de tener un `ERROR` por
canal que tapa los de verdad.

Y la cadena de causas, añadida ayer, nombra el sitio exacto en la primera
lectura:

```
ExoPlaybackException:Unexpected runtime error en
  androidx.media3.exoplayer.ExoPlayerImplInternal.handleMessage(ExoPlayerImplInternal.java:911)
  <- IllegalStateException:null en androidx.media3.common.util.Assertions.checkState(Assertions.java:85)
```

**El error era intermitente ya apagado** —9 de 11, no 11 de 11—, que es lo que
cabe esperar de una carrera: cuando la superficie llega lo bastante pronto, no
salta. Encendido, el orden deja de ser una carrera.

#### Y el instrumento costó una línea

La espera de la superficie se ve y se mide: `engine.esperaSuperficie` y
`engine.preparaTrasSuperficie` salen separados por **140 a 190 ms** en las seis
sintonías. La red de 1,5 s no entró ni una vez, y `engine.superficieNoLlego` no
aparece.

### `enginesAllowed` era duro en un sentido y blando en el otro — 2026-10-10

El pendiente 64, el último de la app. `CONFIG_SCHEMA.md` lo describe como un
filtro duro —«un motor ausente de la lista no se elige nunca, ni como último
recurso»— y para `libvlc` lo era: tres comprobaciones de `permitido()` en la
cascada. Para `media3` **no había ninguna**.

Así que un canal con `enginesAllowed: ["libvlc"]` recibía Media3 en cuanto la
caja tenía decoder de hardware: justo el motor que estaba prohibiendo. El camino
de vídeo salía `HW` y el motor se deriva de él.

**Las pruebas tampoco lo veían**, y eso es lo que más conviene recordar: había
una que se llamaba «un motor fuera de enginesAllowed no se elige ni como último
recurso» y solo cubría el sentido que funcionaba (`["media3"]` en una caja sin
hardware). La simetría no estaba probada, y por eso el agujero sobrevivió a una
prueba con ese nombre.

#### El arreglo

Las tres ramas que implican Media3 —hardware, software de plataforma y «códec
sin declarar, se asume hardware»— pasan a exigir que el canal lo permita. Con
Media3 prohibido, el plan cae al respaldo; si tampoco está disponible, el canal
sale no reproducible en vez de usar el motor vetado.

Cinco comprobaciones nuevas, una por rama y una para el menú de degradación:
forzar software a mano tampoco salta por encima de la lista del canal.

Y `plan.sinCamino` registra ahora **la lista**, porque «esta caja no puede» y
«este canal no lo permite» se leían igual y se arreglan en sitios distintos: una
es el hardware y la otra una línea del `config.json`.

#### Lo que esto no cambia hoy

Ningún canal del lineup usa ese campo, así que no hay diferencia en pantalla. Lo
que se arregla es una promesa del contrato: el día que alguien escriba «este
canal con Media3 no, pase lo que pase» —y ese día llega con la ZTE, cuando se
sepa qué no sabe hacer— va a funcionar.

### La noche: sin fugas de memoria, y 549 de 579 cortes eran nuestros — 2026-10-10

Nueve horas y veinte minutos de `mileniosd` —el canal de fibra, el más estable—
con todo de fábrica. 16 820 latidos. Edgar: *«la imagen se veía perfecta y
fluida»*, y tenía razón: la mediana de los cortes fue de **142 ms**.

#### Lo que M8 preguntaba: no hay fuga

```
RAM libre por tramos:  737 → 735 → 728 → 747 → 734 → 732 → 705 → 715 → 731 MB
cpu mediana 7 %, máximo 41 %
```

Plana en nueve horas. **La app no pierde memoria**, que era la pregunta de M8 y
la que no se podía contestar con sesiones de veinte minutos.

#### Y lo que nadie preguntaba

| | |
|---|---|
| Cortes | **579** (62 por hora) |
| Mediana | 142 ms · p95 400 ms · máximo 36 s |
| Cortes de más de 2 s | 20 |
| Ratio de rebuffer | **1,12 %** (objetivo 0,3 %, aceptable 1 %) |
| `offset.vuelveAlBorde` | **547** |
| Atascos del vigilante | 12, recuperados 12 |

**549 de los 579 cortes ocurren en el segundo siguiente a un
`offset.vuelveAlBorde`.** O sea: el 95 % de los rebuffers de la noche **los
provocó nuestra propia vuelta al borde**, no la red. Y no sirvió para nada:

```
05:00:48  offset.vuelveAlBorde offsetMs=37970 ventanaMs=33600 limiteMs=16800
05:00:48  player.rebuffer numero=10
05:00:48  player.playing liveOffsetMs=36924      ← tras el salto, sigue a 37 s
```

El salto cuesta un corte y deja el offset donde estaba. A los 30 s —el
enfriamiento— vuelve a dispararse. Cincuenta y siete veces por hora en las
horas malas.

#### Descartado el origen, con medición

Lo primero era saber si el origen se quedaba atrás, porque eso explicaría la
deriva sin más. **No es eso.** Pidiendo el playlist cada segundo durante cinco
minutos, lo que publica cada stream por cada segundo de reloj:

```
mileniosd  ritmo=0.997x      beisbol  ritmo=1.002x       (1.000 = tiempo real)
```

Y el reloj de la caja va a 2 s del real, con `EXT-X-PROGRAM-DATE-TIME` en el
playlist, así que `directoS` no miente: el reproductor **estaba** 38 s detrás,
pegado al segmento más viejo de una ventana de 33,6 s. Desde ahí, a 1× no se
recupera nunca sin saltar.

#### De dónde sale esa posición

De los reinicios. Mirando el offset en los primeros latidos de cada
reconstrucción de la noche:

```
02:17  tras arrancar  15,8 s   ← bien
07:58  tras arrancar  15,8 s   ← bien
04:57  tras arrancar  64,4 s   ← pegado a la cola
09:26  tras arrancar  65,7 s   ← pegado a la cola
```

Dos de cuatro reconstrucciones dejan el reproductor en la cola de la ventana. Y
el mecanismo que debería corregirlo es justo el que no corrige.

#### Lo que se cambia

La vuelta al borde deja de pedirle al reproductor su «posición por defecto» y
salta a **duración de la ventana − retraso objetivo**, que es una posición
comprobable. Detrás de «Volver al borde calculando la posición», apagado de
fábrica.

Y el aviso pasa a decir **de dónde, a dónde y qué pasó después**
(`posAntesMs`, `destinoMs`, y un `offset.trasElSalto` inmediato). Sin esas tres
columnas, «el salto no sirve» solo se deduce de que el aviso vuelve a salir
treinta segundos más tarde — una conclusión que ha costado una noche entera.

#### Nota de método

El dato que lo resolvió no fue ninguna lectura del código: fue que **los cortes
y los saltos coincidían 549 veces de 579**. Dos columnas contadas por hora. Y lo
que impidió perseguir al origen fue medirlo desde fuera en cinco minutos.

### M6 — Cerrado — 2026-10-09

Declarado por Edgar: **«probé los cinco modos, todos se ven correctos»**, sin
peine y con cadencia normal.

#### Entró por un número, no por si acaso

El plan decía «solo si M3 o M5 lo requieren». M5 lo requirió: `estrellassd` se
presentaba a **15 fps con peine**, acotado hasta el final —no el render, no la
app, no el stream— y la caja no tiene otro decodificador de MPEG-2. Con libVLC,
software forzado y yadif2x, se ve bien y cuesta **menos del 16 % de CPU**, que
era la duda razonable.

Primer fotograma en 443 ms, más rápido que Media3.

#### Lo que costó no fue el motor

Fueron seis cosas que existían y no hacían lo que decían:

| | |
|---|---|
| El veto de decoders del menú | se guardaba y nadie lo leía — y es la palanca con la que el plan dice que se prueba M6 |
| `hasVlcBackend` | dependía de quién llamara primero a una caché que ignora argumentos |
| El canal | publicado como progresivo siendo 480i medido |
| El latido | vivía solo en el otro motor: una sesión con libVLC no dejaba rastro |
| `audioMime` | devolvía el códec declarado, así que el aviso de §2 se comparaba consigo mismo |
| El SAR | libVLC lo aplicaba dos veces: 1695×1080 donde tocaban 1440×1080 |

Tres de las seis se descubrieron **intentando probar**, no escribiendo. Y dos
—el latido y el `audioMime`— no las habría encontrado nadie mirando la
pantalla: la primera porque su síntoma es la ausencia de un log, y la segunda
porque su síntoma era un aviso encendido donde todo estaba bien, que es más
fácil de creer que de dudar.

#### Dos geometrías, no una

Lo que más tiempo llevó fue entender que **los dos motores no se parecen**.
MediaCodec estira el vídeo hasta llenar la caja que se le da —en eso se apoya
todo el dimensionado de superficie de M5— y libVLC mantiene la proporción
dentro de su ventana. Tratarlos igual producía franjas donde no debía haberlas
y recortes donde no tocaba.

Ahora el modo de imagen se le dice al motor y cada uno lo resuelve a su manera.
Medido tras el arreglo: franjas de 240 px y 1440 px de imagen, el 4:3 exacto.

#### Lo que queda abierto, dicho sin adornos

**El respaldo todavía no se dispara solo en casa de un abonado.** La regla que
lo activaría —nivel 2 de `LIVETV_ENGINE.md` §4.4— quedó implementada en esta
fase y gobernada por `vpuDeinterlaces: false` en los `deviceOverrides`, con
tres pruebas. Pero necesita el otro dato, y ese llega mal: **`interlaced` viene
`false` para MPEG-2** porque Flussonic responde `field_order=unknown`
(pendiente 53).

Hoy se suple con «Forzar desentrelazado», que es un interruptor de diagnóstico.
La solución de verdad es que el operador pueda corregir ese campo en el lineup
de su site, y eso es trabajo del otro proyecto.

**Así que M6 entrega una capacidad demostrada y una palanca manual, no un
arreglo automático.** Conviene que quede escrito así y no como «libVLC
resuelve los MPEG-2», que es lo que se leería dentro de tres meses.

#### Precio

La descarga por caja pasa de ~20 MB a ~47 MB. VideoLAN solo publica el
artefacto con las cuatro arquitecturas; con el AAB cada caja se baja la suya.

### M5 — Cerrado — 2026-10-08

Declarado por Edgar: **«no hay peines en ninguno, la imagen se ve bien»** y
**«llenar y zoom quitan las franjas»**.

#### Lo que de verdad costó esta fase

No fue el entrelazado. Fue descubrir que **el SAR nunca se había aplicado**.

Los cinco modos de imagen no hacían nada, y la primera hipótesis —que el
cálculo estuviera mal— era falsa: las escalas salían correctas y distintas.
Lo que no llegaba era la transformación, porque un `SurfaceView` lo compone el
sistema aparte del árbol de vistas.

Y debajo había algo peor: nadie fijaba el modo de escalado del códec, así que
MediaCodec estiraba el vídeo hasta una superficie que siempre era la pantalla
entera. Los dos canales anamórficos llevaban saliendo deformados **desde M2**,
con el dato correcto en el log todo el tiempo. Leer un valor y usarlo son cosas
distintas, y aquí solo pasaba la primera.

#### Lo que cierra y lo que no

| | |
|---|---|
| Aspecto y SAR | ✅ validado: `estrellassd` con sus franjas, `estrellashd` a pantalla completa |
| Modos manuales | ✅ los cinco hacen algo, y el recorte de `FILL`/`ZOOM` sale limpio |
| Entrelazado 1080i | ✅ sin peine en `discoveryhd` ni `hbohd` |
| Entrelazado 480i | ❌ **`estrellassd` a 15 fps con peine → M6** |
| #37 tunneled | ✅ se queda |
| #24 pulldown | ✅ se acepta; el tunneled lo mitiga |

La excepción está acotada hasta el final: no es el render —probado con la
superficie a 1920×1080—, no es la app —`discoveryhd` da 29,9 fps en las mismas
condiciones— y no es el stream —600 fotogramas en 20 s medidos con `ffprobe`—.
Es el único decodificador MPEG-2 que tiene la caja.

El plan contemplaba cerrar así: *«o con la limitación documentada por modelo y
el nivel correspondiente implementado»*. El nivel es libVLC, que es M6.

#### Lo que esta fase deja escrito para las siguientes

**Tres veces hubo que descartar que el culpable fuéramos nosotros antes de
señalar a la caja**, y las tres veces valió la pena hacerlo: el dimensionado de
la superficie era cambio nuestro de dos días antes y tocaba el render, así que
la coincidencia con el único canal redimensionado pedía una medición, no una
explicación.

**Y dos instrumentos engañaron.** El latido muestrea cada 2 s y los valles del
buffer duran menos, lo que llevó a decir que un rebuffer «no era por falta de
datos» cuando sí lo era. Y «rebuffers por hora» de §10 cuenta eventos sin
pesarlos, lo que hace que una sesión que un humano juzga buena incumpla el
objetivo ocho veces.

### Dos métricas de §10 que se contradicen, y la que acierta — 2026-10-08

Cuarta sesión sobre `hbohd`, 24,1 minutos con tunneled. Edgar la juzgó en
pantalla: *«hubo varios rebuffers pero creo que son viables, la imagen dura muy
poco cortada y el stream se ve limpio mientras está de corrido»*.

Los números dicen las dos cosas a la vez:

| Métrica de §10 | Medido | Objetivo | |
|---|---|---|---|
| **Rebuffer ratio** | **0,260 %** | < 0,3 % | **pasa el objetivo** |
| **Rebuffers por hora** | **24,9** | < 1, aceptable < 3 | **ocho veces el aceptable** |

Las dos están bien calculadas. Lo que pasa es que **miden cosas distintas**, y
aquí se separan:

```
11 cortes   mediana 313 ms   mínimo 58 ms   máximo 930 ms   total 3,76 s
```

#### La que acierta es el ratio, y conviene entender por qué

«Rebuffers por hora» **cuenta eventos sin pesarlos**: un parpadeo de 58 ms vale
lo mismo que una congelación de quince segundos. Ese objetivo se escribió
pensando en paradas que se ven; aquí la mediana son 313 ms.

Y que 313 ms no se ven no es una opinión: **está demostrado hoy mismo**. La
barra de canal salía con cada uno de esos parpadeos, y Edgar la describió como
molesta sin haber notado el corte que la provocaba. El aviso era más visible
que el fallo.

El ratio sí los pesa, y por eso coincide con lo que vio una persona mirando la
pantalla.

**Propuesta, que es decisión de Edgar:** que «rebuffers por hora» cuente solo
los que pasan de un umbral —medio segundo parece el sitio— y que el ratio siga
como está. Un objetivo que una sesión buena incumple ocho veces no se puede
usar para decidir nada: o se afina o se ignora, y lo segundo es peor.

#### Y una variación que no es del cliente

Mismo canal, misma configuración, mismo día:

| | Duración | Rebuffers |
|---|---|---|
| Tercera sesión | 20,4 min | **0** |
| Cuarta sesión | 24,1 min | **10** |

Cero y diez en condiciones idénticas. Eso no lo decide la app: lo decide lo que
llega del satélite y cómo lo empaqueta Flussonic. Refuerza que lo que queda de
`hbohd` es trabajo de headend —el `source_timeout` del pendiente 6 y el audio
duplicado del 36— y no de cliente.

El resto de la sesión, sano: 723 latidos **todos** en `listo`, buffer mínimo
3,8 s, sin vuelta al borde, y el offset entre 9,7 y 11,9.

### Veinte minutos de HBO con tunneled: cero rebuffers — 2026-10-08

La tercera sesión del día sobre `hbohd`, y la que decide.

| | con tunneled | sin tunneled | **con tunneled, largo** |
|---|---|---|---|
| Duración | 5,6 min | 1,6 min | **20,4 min** |
| Rebuffers | 1 | 15 | **0** |
| Reb/hora | 10,7 | 574 | **0,0** |
| `directo` | 10,5 → 10,8 | 10,7 → **20,7** | **11,8 → 11,8** |
| Vuelta al borde | no | **sí** | no |
| Buffer mínimo | 2,6 s | — | **4,1 s** |
| `sinAvanzar` máximo | 0 ms | — | **13 ms** |

612 latidos, **todos** en `listo`. El offset no se movió de 11,8–11,9 en veinte
minutos. El buffer no bajó de 4,1 s ni una vez.

Contra los objetivos de §10: rebuffers por hora **0,0** con objetivo < 1, y
rebuffer ratio **0 %** con objetivo < 0,3 %. Los dos mejor que el objetivo, no
que el «aceptable».

Sumando las dos sesiones con tunneled —26 minutos, 1 rebuffer— salen 2,3 por
hora, que entra en el «aceptable» de §10 pero no en el objetivo. La muestra
larga sale a cero, así que el que manda es el tamaño de la muestra: hacen falta
horas, no minutos, y eso es M7.

#### Qué zanja

**El pendiente 37.** La pregunta era si el fallo de la aserción del tunneled
—80 % de los zapeos, siempre recuperado— justificaba apagarlo. La respuesta
está en la tabla: apagarlo multiplica los rebuffers por un factor que no admite
discusión. El fallo del tunneled cuesta un tropiezo al cambiar de canal;
apagarlo cuesta el canal entero.

El interruptor se queda para los modelos que lo necesiten —se excluyen por
`deviceOverrides`, no recompilando (§6)— pero **el valor de fábrica no se
toca**.

#### Qué no zanja, y por qué no se puede

**El pulldown de #24 no es medible en la configuración que se publica.** Hace
falta ver la entrega de fotogramas, y con tunneled ni el contador propio ni
`SurfaceFlinger --latency` ven nada (§6). Sin tunneled el canal se cae cada
cuatro segundos, así que tampoco sirve.

No es un hueco de método: es que **el instrumento y el objeto son
incompatibles**. Y conviene recordar por qué importa menos de lo que parece:
el tunneled se adoptó el 01-oct precisamente porque es lo único medido que
elimina esos microcortes. Con él puesto, #24 ya está mitigado; lo que queda es
saber si alguna caja futura obliga a apagarlo, y ahí volverá la pregunta.

Lo único que puede decir si quedan microcortes en HBO son los ojos de Edgar
sobre estos veinte minutos.

### Apagar el tunneled no sale gratis — 2026-10-08

Edgar probó `hbohd` en los dos modos para confirmar si el decodificador de
Amlogic ignora la cadencia 3:2 (#24). Lo que salió fue otra cosa, y pesa más.

| `hbohd` | con tunneled | sin tunneled |
|---|---|---|
| Duración | 5,6 min | 1,6 min |
| Rebuffers | **1** | **15** |
| `directo` | 10,5 → 10,8, y plano | 10,7 → **20,7** |
| Vuelta al borde | no saltó | **saltó** |
| Fotogramas perdidos | no medibles | 74 |
| Hueco máximo entre fotogramas | no medible | **1401 ms** |

Quince rebuffers en 70 segundos es uno cada cuatro. Y no es la red ni la caja:
77 Mbps de media para un canal de 4, CPU al 9 %, **cero reintentos**. Con
tunneled, en una sesión tres veces más larga, hubo uno.

**Eso explica lo que Edgar describió** —«el vídeo va adelantado al audio y
parece ir más rápido»—: cada rebuffer dejaba el canal más atrás del directo,
el offset trepó hasta 20,7 s, cruzó la media ventana (16,7 s de 33,4) y la
vuelta al borde hizo su trabajo: saltar al directo. Ese salto es el vídeo
adelantándose de golpe. Los 74 fotogramas perdidos hacen el resto.

#### Lo que esto le hace al pendiente 37

La pregunta era si el fallo de la aserción del tunneled —80 % de los zapeos,
siempre recuperado— molesta lo bastante como para apagarlo. Ahora hay que
ponerle precio al otro lado: apagarlo convierte `hbohd` en un canal que se
corta cada cuatro segundos.

No cambia que el fallo exista. Cambia que ya no hay una opción cómoda.

#### Lo que esto **no** zanja

El pulldown de #24 sigue sin medirse en esta versión. Se esperaba ver ~48 fps
si el decodificador ignoraba la cadencia, y lo medido fue ~30 — que es la
cadencia de fotograma del stream, no la de campo. Con 15 rebuffers de por
medio, esa medición no vale: hay que repetirla en un rato sin cortes.

Y es **una sola sesión de 1,6 minutos**. El tamaño del efecto es tan grande que
cuesta atribuirlo al ruido —1 contra 15, con los controles limpios— pero antes
de darlo por cerrado conviene repetirla.

#### Una corrección

El mismo día, con el log anterior, se dijo que los rebuffers de `hbohd` «no
eran por falta de datos» porque el buffer nunca bajaba de 3,6 s. **Era falso, y
el error estaba en el instrumento:** el latido muestrea cada 2 s y los valles
duran menos. En la sesión siguiente se cazó el valle —`bufferS=2.6` en el
latido inmediatamente anterior al rebuffer, la lectura más baja de toda la
sesión— y el umbral para seguir reproduciendo son 2 s. Sí era falta de datos.

### M4 — Los flags del extractor, y dos cosas que salieron de paso — 2026-10-07

Edgar recorrió las cuatro combinaciones de los dos flags sobre los canales
H.264 y volcó el log en cada vuelta. Su veredicto en pantalla fue que **la de
fábrica es la que mejor se ve**, y los números lo sostienen.

| Flags | Canal | 1er fotograma | Rebuffers |
|---|---|---|---|
| **A — fábrica** | `estrellashd` | 2547 ms | 1 |
| | `hbohd` | 2132 ms | 0 |
| | `discoveryhd` | 1966 ms | 0 |
| | `mileniosd` | 1741 ms | 0 |
| | `beisbol` | 1740 ms | 0 |
| **B — AUD on** | `estrellashd` | 2002 ms | 3 |
| | `hbohd` | 1861 ms | 0 |
| | `discoveryhd` | 2042 ms | 0 |
| | `beisbol` | 1765 ms | 0 |
| **C — nonIDR off** | `discoveryhd` | **6953 ms** | 0 |
| | `hbohd` | 2599 ms | 0 |
| | `beisbol` | 1633 ms | 2 |
| **D — ambos** | `hbohd` | 2716 ms | 0 |
| | `discoveryhd` | 1752 ms | 0 |

**Los 6953 ms son la decisión.** Con `FLAG_ALLOW_NON_IDR_KEYFRAMES` apagado,
`discoveryhd` tardó siete segundos en dar imagen contra 1966 ms con el flag
puesto: más del triple, y por encima del objetivo de arranque de §10. Es
exactamente para lo que existe ese flag — sin él el extractor espera un IDR de
verdad, y donde los IDR escasean el arranque se desmorona.

`FLAG_DETECT_ACCESS_UNITS` no aporta nada medible: tiempos equivalentes y algún
rebuffer de más. Se queda apagado.

**Lo que no está completo, y conviene decirlo:** en C y D faltan `estrellashd`
—murió en origen a mitad de sesión— y `mileniosd`. La conclusión no depende de
ellos, porque la penalización de C ya es inequívoca, pero el barrido no se
terminó.

#### De paso salió el dato que cambia el pendiente 37

**16 fallos de la aserción del tunneled en 20 sintonizaciones. Un 80 %.**

La estimación anterior era «entre el 5 % y el 30 % de los zapeos». Esto es casi
uno por cada cambio de canal. Sigue recuperándose —19 de 20 dieron imagen, y la
que no fue el canal caído— pero una cosa es un fallo que aparece a veces y otra
uno que aparece casi siempre.

Eso no cambia lo que hay que hacer, que sigue siendo decisión de Edgar y de
Modo A, pero sí el peso de la decisión: el tunneled es lo único medido que quita
los microcortes del cine en H.264, y ahora se sabe que su contrapartida es
prácticamente constante.

#### Y se vio en vivo el pendiente 42

`estrellashd` cayó en origen durante la segunda vuelta. A las 01:15 la app pasó
de 10 canales a 9:

```
01:15:28  config.interpretada  version=1 canales=9 grupos=4
01:15:28  catalogo.listo       origen=RED canales=9 ...
```

**La app no quitó nada: el generador dejó de publicarlo.** No publica un stream
que no emite, y la caja enseña lo que el site publica. Volvió solo cuando volvió
el stream.

Es el comportamiento correcto y aun así desconcierta a quien lo mira —un canal
desaparece del listado sin explicación—, que es justo lo que el pendiente 42
pedía decidir. Ahora hay un caso real en vez de una suposición.

### #50 — El SAR se leía bien y no llegaba a la pantalla — 2026-10-06

Edgar recorrió los cinco modos de imagen y no vio cambiar nada. La primera
hipótesis —que gran parte fuera por diseño— era cierta pero no era el fallo:
cinco de los seis canales se presentan 16:9 en una pantalla 16:9, y ahí
Ajustar, Llenar y 16:9 calculan lo mismo. Lo que había que saber era si Zoom y
4:3 tampoco hacían nada.

**No se podía mirar.** En esta caja `screencap` devuelve el búfer vacío sobre el
reproductor, con tunneled y sin él. Así que se instrumentó el cálculo, y el log
zanjó la pregunta en una pasada sobre `estrellassd`:

```
FILL        escalaX=1.333  escalaY=1.333
ZOOM        escalaX=1.493  escalaY=1.493
RATIO_4_3   escalaX=1.000  escalaY=1.000
RATIO_16_9  escalaX=1.333  escalaY=1.000
```

Escalas correctas, distintas entre sí, y un 33 % de estiramiento horizontal que
es imposible no ver. **La transformación de la vista no llega a la superficie.**
Un `SurfaceView` lo compone el sistema aparte del árbol de vistas, y `scaleX` /
`scaleY` no lo alcanzan.

#### Y debajo había algo peor

Al mirar por qué, salió lo que de verdad importa: **nadie fija el modo de
escalado del códec**. MediaCodec usa el suyo de fábrica, `SCALE_TO_FIT`, que
estira el vídeo hasta las dimensiones de la superficie **sin respetar la
proporción**. Con la superficie siempre a pantalla completa, eso significa que
`estrellassd` llevaba saliendo deformada —4:3 estirado a 16:9— y que «Ajustar»
no corregía nada.

El comentario de `AspectoDeVideo` decía «el punto de partida ya es correcto:
con el SAR respetado, los seis canales salen con su proporción real en modo
FIT». Era una suposición que nadie había comprobado, y era falsa. El SAR se
leía bien —`sar=1.1764706` en el log— y no se aplicaba a nada.

Vale la pena ver cómo se escondió: el dato correcto estaba en el log desde
siempre, y eso daba la sensación de que el trabajo estaba hecho. Leer un valor
y usarlo son cosas distintas, y aquí solo pasaba la primera.

#### El arreglo

No escalar la vista: **dimensionar la superficie**. Es lo que hace el
`AspectRatioFrameLayout` del `PlayerView` de Media3, que es justo la pieza que
este módulo no usa. El códec sigue estirando hasta llenar su caja, pero la caja
ya tiene la forma buena.

`FIT`, `4:3` y `16:9` **caben dentro** de la pantalla; `FILL` y `ZOOM`
**cubren**, saliéndose por el lado corto, que es lo que pide quien no quiere
franjas.

Medido con `SurfaceFlinger`, que es el único instrumento que ve la superficie
en esta caja:

| Canal | Proporción | Superficie antes | Ahora |
|---|---|---|---|
| `mileniosd` | 1.778 | 1920×1080 | 1920×1080 |
| `once` | 1.814 | 1920×1080 | **1920×1058** |
| `estrellassd` | 1.333 | 1920×1080 | **1440×1080** |

El primero no cambia y es correcto que no cambie: un 16:9 en una pantalla 16:9
no tiene nada que corregir. Los otros dos son la diferencia entre la imagen
real y la deformada.

**Queda la validación en pantalla**, que es lo único que distingue «la
superficie tiene la forma buena» de «la imagen se ve bien»: en particular si
`FILL` y `ZOOM` se recortan limpiamente al salirse de la pantalla, que es la
parte que `SurfaceFlinger` no responde.

### #21 — La etiqueta que no servía para lo que creíamos — 2026-10-06

El pendiente 21 pedía que Flussonic emitiera `EXT-X-SERVER-CONTROL` con un
`HOLD-BACK` explícito, para recuperar el control del offset que hoy fija
`3 × TARGETDURATION`. **No sirve, y conviene que quede escrito por qué.**

La especificación (RFC 8216bis, `EXT-X-SERVER-CONTROL`) dice que el valor de
`HOLD-BACK` **tiene que ser al menos tres veces la duración objetivo**, y que su
ausencia implica exactamente ese mismo valor. O sea: la etiqueta sólo puede
**subir** el suelo, nunca bajarlo. Lo que teníamos sin ella era ya el mínimo
legal.

**Lo que de verdad fija el suelo es `TARGETDURATION`.** Y ese no se configura:
Flussonic lo deriva del segmento más largo del playlist, redondeando hacia
arriba. Los segmentos salen más largos que el `segment_duration 2` pedido porque
se corta en keyframes, así que acaban siendo dos o tres GOP de la fuente.

Medido el 06-oct sobre los seis, con `segment_duration 2` ya aplicado:

| Canal | `TARGETDURATION` | Suelo | Ventana | Margen |
|---|---|---|---|---|
| `beisbol` | 3 | 9 s | 33.6 s | 24.6 s |
| `mileniosd` | 3 | 9 s | 33.6 s | 24.6 s |
| `discoveryhd` | 3 | 9 s | 31.3 s | 22.3 s |
| `hbohd` | 3 | 9 s | 33.2 s | 24.2 s |
| `estrellashd` | 4 | 12 s | 36.0 s | 24.0 s |
| `estrellassd` | 5 | 15 s | 46.3 s | 31.3 s |

**Acortar el segmento exigiría acortar el GOP, y eso es transcodificar vídeo**,
que es justo lo que §2 prohíbe. Así que el suelo es el que es.

**La buena noticia la dan las dos últimas columnas.** El miedo del 22-sep —un
offset que se come la ventana y provoca `BEHIND_LIVE_WINDOW`— ya no existe: con
`segment_count 12` las ventanas van de 31 a 46 s y el margen sobre el suelo
nunca baja de 22 s. No hay nada roto que arreglar.

**La acción se mueve de sitio: del headend al generador del `config.json`.** Que
calcule `targetOffsetMs` desde el `TARGETDURATION` real de cada canal en vez de
publicar 8000 a todos. Pedir 8000 donde el suelo son 9000 no rompe nada, pero
deja a la app escribiendo `offset.noSeAplica` por algo que nadie puede atender,
y un aviso que no se puede atender acaba ignorándose — incluidos los que sí
importan. Queda en `CONFIG_SCHEMA.md` §4 con la tabla.

**Lo que la etiqueta sí podría hacer, por si algún día hace falta:** subir el
suelo a propósito. §6 quería 12 s en los satelitales por resiliencia ante la
lluvia, y hoy eso sale por accidente del `TARGETDURATION` de cada canal. Si
alguna vez se quiere determinista, `HOLD-BACK` es la forma — hacia arriba.

**La otra salida, descartada:** Flussonic trae LL-HLS de fábrica, y ese
manifiesto sí emite `EXT-X-SERVER-CONTROL` con `PART-HOLD-BACK`, que puede ser
mucho menor. Pero trocea los segmentos en chunks y es otro transporte: más
peticiones, más carga y una pila que nadie ha medido aquí. Este proyecto no
persigue latencia baja —persigue que no se corte—, así que queda fuera.

### #48 — El campo de texto actuaba sobre teclas que no se habían pulsado en él — 2026-10-05

Empezó como el simétrico del 39: con la búsqueda abierta, ARRIBA no volvía a la
cabecera. La causa era la que ya estaba documentada para ABAJO —
`BasicTextField` se queda las teclas de dirección aunque sea de una sola
línea—, así que se resolvió igual, interceptando ARRIBA y devolviendo el foco
al botón «Buscar canal».

**Lo interesante vino después.** Con ARRIBA funcionando, ABAJO desde la
cabecera seguía saltándose el campo y aterrizando en la guía, aunque el campo
esté justo debajo y ocupe todo el ancho. Apuntar `down` explícitamente al campo
**tampoco** cambiaba nada, lo que parecía decir que `focusProperties` se estaba
ignorando.

No se ignoraba. Se comprobó apuntando `down` **al propio botón**: el foco se
quedó donde estaba, así que `down` se respetaba perfectamente.

**Lo que pasaba es que la tecla sobrevivía al salto de foco.** El campo actúa al
**soltar** la tecla, no al pulsarla —así lo pedía ATRÁS, que tiene que cerrar el
teclado la primera vez y la búsqueda la segunda—. Cuando la cabecera mandaba el
foco al campo con ABAJO, el foco llegaba con la tecla **todavía pulsada**, y el
«soltar» aterrizaba en el campo recién enfocado. El campo lo leía como su propio
ABAJO y se iba a la guía. El mismo ABAJO hacía dos saltos.

La corrección es una guarda de tres líneas: **solo se actúa sobre teclas cuyo
«pulsar» se vio aquí**. Se apunta la tecla en el `KeyDown` y se exige que
coincida en el `KeyUp`.

Un mando de verdad manda el mismo par pulsar/soltar que `adb`, así que esto no
era un artefacto de la prueba: le habría pasado a cualquiera. Y es una clase de
fallo que conviene recordar porque **no se ve**: lo que se observa es «el foco
va donde no debe», que manda a mirar la búsqueda de foco, que es justo donde no
está el problema.

Medido en la caja, el bucle entero:

```
tarjeta  → ARRIBA → Buscar canal    [1410,230][1614,326]
         → OK     → campo de texto  [204,350][1788,446]
         → ARRIBA → Buscar canal    [1410,230][1614,326]
         → ABAJO  → campo de texto  [204,350][1788,446]   ← antes saltaba aquí
         → ABAJO  → tarjeta 101     [86,551][442,751]
```

Y lo que no se rompió al tocar el camino de teclas: ATRÁS sigue cerrando la
búsqueda, y teclear sigue filtrando —«hbo» deja HBO HD solo—.

### B8 — El EPG, y el fallo que la JVM no podía enseñar — 2026-10-05

La barra llevaba desde M2 con `DummyEpg`: una parrilla inventada, anclada al
reloj de verdad para que la barra de progreso avanzara mientras se miraba. Ya
no hace falta — el site sirve `epg.xml` y el `config.json` lo anuncia.

**Lo que hay ahora, en el módulo:** `XmltvParser` recorre el documento con SAX,
`Guia` guarda lo que se conserva y `EpgRepository` descarga, cachea y relee.
`DummyEpg` desaparece y `Programa`/`FranjaEpg` se mudan de `app/` al módulo,
que es donde vive el cliente del servidor del site.

**El fichero no se lee a memoria, se descarga a disco.** Es la diferencia de
fondo con el `config.json` y la razón de que el tope sea 24 MB en vez de 2: lo
que nunca cabe en una caja de 2 GB mientras decodifica vídeo es el documento
entero como `String`. SAX lo recorre y solo retiene la ventana.

**Se pide `gzip` y se descomprime.** El proyecto del servidor preguntaba en
`PETICION_APK` §3.2 si la app lo acepta y no iba a activarlo hasta tener
respuesta. La respuesta está ahora en `INTEGRACION_CANALES.md` §4.bis: sí. Un
XMLTV comprime a una décima parte, y eso cruza la LAN del ISP en cada refresco
de cada caja.

#### Dos relojes, y no son el mismo

Costó verlo y es la parte menos obvia del diseño. Una guía se vuelve a
**descargar** cuando caduca `refreshMinutes`. Una guía se vuelve a **leer**
cuando el tiempo sale de la ventana que hay en memoria — y eso pasa sin que el
servidor publique nada.

Una caja de salón encendida toda la noche necesita lo segundo y no lo primero:
a las seis de la mañana la ventana que se leyó a medianoche no tiene nada que
decir, y con un solo reloj la barra se habría quedado muda hasta que alguien
reiniciara la app. Por eso `guiaSiHaceFalta()` pregunta si la ventana **cubre
el presente**, no cuánto hace que se descargó.

#### La guía va en un flujo aparte del catálogo, y no es organización

`LiveCatalog` se compara consigo mismo antes de reemitir, porque reemitirlo
rehace las tarjetas de la guía y al rehacerlas el foco salta al canal inicial
—el fallo del 04-oct—. Meter la programación dentro habría obligado a [Guia] a
participar en esa comparación, y una guía nueva cada pocas horas habría hecho
saltar el foco de quien estuviera mirando.

Además tienen urgencias distintas: la lista pesa 40 kB y tiene que aparecer ya;
la guía pesa megas y puede tardar. Quien espera a la segunda para enseñar la
primera ha elegido mal.

#### El fallo que la JVM no podía enseñar

El parser llevaba, como blindaje contra entidades externas:

```kotlin
setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
```

Catorce pruebas en verde en la JVM. **En la caja, la guía entera se perdía:**

```
epg.cacheIlegible … no se pudo leer el XMLTV:
  http://apache.org/xml/features/disallow-doctype-decl
```

Esa bandera es de Xerces. La JVM la acepta; el SAX de Android **lanza**. Y el
`runCatching` que envolvía el análisis la convertía en «XMLTV ilegible», así
que el síntoma —una barra sin programación— no se parecía en nada a la causa.

**La corrección no fue quitarla, fue cambiar en qué se confía.** Las tres
banderas de Xerces van ahora cada una en su propio intento y ninguna puede
tumbar al resto. Lo que de verdad cierra el agujero es el **resolvedor de
entidades**: sea cual sea el analizador, si decide resolver una entidad lo
pregunta, y la respuesta es siempre un documento vacío. Eso funciona igual en
las dos plataformas.

La prueba se reescribió para comprobar **lo que importa y es portable** —que
una entidad externa no acaba en el título— y no la implementación, que es
distinta en cada sitio. Es la lección general: una prueba que fija la bandera
que se usó habría seguido en verde con la caja rota.

#### Medido en la caja

```
config.epg url=http://‹site›:8097/epg.xml refrescoMin=1440
epg.descargada bytes=90078 comprimido=false
epg.interpretada canales=7 programas=59 descartados=0 fueraDeVentana=142 canalesDesconocidos=0
epg.lista origen=RED canales=7 programas=59 antiguedadMin=0
```

Y en pantalla: HBO HD 201, «Lluvia de hamburguesas 2: La venganza de las
sobras», 16:47 – 18:26, «quedan 31 min», barra de progreso y «Luego Kung Fu
Panda 2». El servidor emite ese programa como `21:47–23:26 +0000`; la caja está
en UTC-5. **El huso funciona de punta a punta**, que era el riesgo silencioso:
una guía corrida cinco horas se ve plausible.

También se comprobó la degradación, sin buscarla: `espnsur4abr` está publicado
y **no** está en el XMLTV, y su barra sale con «En vivo» y sin programación. Un
canal sin guía es normal (`CONFIG_SCHEMA.md` §5).

#### Lo que no entra

La guía **en rejilla** —varias horas por varios canales— no se ha hecho. La
barra enseña ahora y luego, que es lo que pedía el plan; una rejilla es otra
pantalla y otra decisión.

### Los PNG de marca salen del vector, no de una copia — 2026-10-05

Fuera del APK hacen falta mapas de bits en tres sitios, y los tres los pide
alguien que no compila: la ranura `logo` del registro, y el icono y el banner
de la ficha de Play.

**Lo caro no era dibujarlos, era mantenerlos.** Un PNG exportado a mano y
guardado al lado del vector se queda atrás en cuanto alguien retoca el
logotipo, y nadie se entera hasta verlo en la tienda. Así que no hay ninguna
copia del dibujo: `herramientas/marca/vector-a-svg.py` traduce el
VectorDrawable a SVG y `generar.sh` lo rasteriza.

El conversor cubre **sólo el subconjunto que usan nuestros vectores**: `path`
con `pathData`, colores, grosor y extremos, y `group` con traslación. Ante
cualquier otra cosa —`scale`, `rotation`, degradados, `clip-path`— aborta
diciendo qué le falta, en vez de dibujar algo distinto en silencio. Un
logotipo que sale mal sin avisar es peor que uno que no sale.

**Del icono salen dos, y es una decisión, no un descuido.** El icono adaptativo
encoge su símbolo a la zona segura **circular** de 66 dp sobre 108, porque un
lanzador puede recortarlo en círculo. Play no recorta así: aplica una esquina
redondeada suave, y ese mismo icono se ve encogido en la ficha. La variante
`-ficha` escala el dibujo por 89/66 —de la zona segura circular a la
rectangular—, que es geometría del formato y no retoque de gusto. El del APK
no se toca, porque ahí la zona segura es real.

Se escala el dibujo **entero**, fondo incluido: el fondo es un rectángulo que
llena el lienzo, así que al crecer lo sigue llenando. Eso evita tener que
componer dos SVG con transformaciones distintas.

Los PNG se guardan en el repositorio aunque sean generados. Pesan 36 KB entre
los cuatro, y son los bytes exactos que se suben a Play y al registro: saber
qué se publicó vale más que la pureza de no versionar artefactos.

### #47 — El logo de marca, ahora también en las cajas viejas — 2026-10-05

El registro sirve el logo del ISP por HTTPS desde su propio host. Una caja
anterior a Android 7.1.1 no trae la raíz ISRG, así que la descarga fallaba:
medido el 05-oct en API 22, **la autorización entraba y el logo no**. La
autorización entra porque `RegistryRepository` ya usa la confianza ampliada de
`RegistryTrust`; el logo lo pide Coil, y Coil usaba la del sistema.

**Lo que no se hizo, y es la mitad de la decisión:** ampliar el `ImageLoader`
global. Es el mismo que carga las carátulas del VOD. Ampliar la confianza de
todas las imágenes de la app para arreglar un logo es mal negocio, y además
sería meter mano en el camino que `CLAUDE.md` §4 declara invariante.

Así que el cargador es **propio y pequeño**: un `OkHttpClient` con la misma
confianza que ya usa el registro, el decodificador SVG porque un logo de marca
es tan probable en vector como en mapa de bits, y nada más. Lo usa sólo
`LogoDeMarca`.

Para dárselo a OkHttp hizo falta exponer también el `X509TrustManager`:
`HttpURLConnection` se conforma con la fábrica de sockets, OkHttp exige las dos
piezas. De ahí `RegistryTrust.Confianza`, con `socketFactory(context)`
delegando en ella para no duplicar la caché.

**Medido en el emulador de API 22 contra el registro de producción:**

```
catalogo.listo origen=RED canales=10 grupos=4 marca=pruebas marcaOrigen=registro
```

y el logo dibujado en la cabecera, donde antes salía el nombre. Ni
`marca.logoSinConfianzaAmpliada` ni error de TLS en el registro. El «antes» es
la medición del 05-oct anotada en el pendiente, no una repetición de hoy: entre
las dos no hay más cambio que este cargador.

**Si aun así falla, no se ve como un error.** Sin confianza ampliada se usa la
del sistema —en una caja moderna es la que hacía falta—, y si el logo no carga
`LogoDeMarca` cae al nombre del proveedor, que es lo diseñado para eso (§8).

**Una observación que no es del código, para Edgar:** el logo que sirve hoy el
site `pruebas` es el de Jellyfin. Para probar vale, pero §8 prohíbe usar esa
marca como nuestra, y una ranura de marca es justo donde no debería estar.
Conviene cambiar esa imagen en el registro antes de que ningún ISP la vea.

### #43 y #44 — Dos constantes de sintonía que mentían — 2026-10-05

Las dos salieron de releer `LiveTuning.kt` con la regla 7 delante —«cero
números mágicos, toda la sintonía aquí»—. El problema es que una constante
que nadie usa, o que no hace lo que dice, es **peor** que un número mágico:
el número mágico al menos no promete nada.

**43 — `TARGET_OFFSET_SATELLITE_MS = 12_000L` no lo leía nadie.**
`PlanBuilder.offsetDe()` resuelve `servidor ?: canal ?: TARGET_OFFSET_DEFAULT_MS`,
y ahí no aparece. Quien abriera el archivo se iba creyendo que los canales
satelitales van a 12 s cuando van a 8.

Y el valor, además, es **el equivocado para producción**. Medido el 03-oct:
los streams sin `segment_count` propio —todos menos `mileniosd` y `beisbol`—
sirven 4 segmentos de ~5,5 s, o sea ~22 s de ventana. Media ventana son 11 s.
Se retira.

Lo que ocupa su sitio es la escalera escrita en el KDoc del valor de fábrica,
para no tener que abrir `PlanBuilder` para saber quién manda, y el motivo por
el que una constante no podía ganar nunca: **la ventana depende del
`segment_count` de cada stream**, así que el valor bueno lo calcula el
generador del `config.json` canal por canal desde lo que le dice Flussonic.

**44 — `TARGET_OFFSET_MAX_WINDOW_FRACTION` decía «nunca puede pasar de».**
Pasa perfectamente: el código registra `offset.superaLaVentana` y le entrega a
Media3 lo pedido sin tocarlo.

Lo interesante es que **el código estaba bien y la documentación mal**, no al
revés. Recortar el offset pedido no habría arreglado nada, porque el que rompe
el canal no es el pedido sino el **real**: tras un corte el reproductor retoma
donde estaba, el offset crece solo y no vuelve. De eso ya protege la vuelta al
borde (`LIVE_EDGE_RESYNC_WINDOW_FRACTION`, la misma fracción), que mira el
offset real y salta al directo antes de salirse de la ventana.

Así que el aviso no sobra: lo que compra es **saber de quién es la culpa**. Un
offset pedido por encima del umbral señala un `config.json` mal generado para
ese stream, y eso se arregla en el generador, no en la caja.

Pasa a llamarse `TARGET_OFFSET_WINDOW_WARN_FRACTION`, y con él el local
`ceiling` → `umbral` y la clave `techoMs` → `umbralMs`. Nada de comportamiento
cambia; aplicar el recorte de verdad sería Modo A y hoy nada lo pide.

**La mención histórica del 23-sep no se reescribe**, que es una bitácora: se le
añade entre guiones el nombre de hoy y la aclaración de que no fija nada.

### #39 — El foco no bajaba de la cabecera a la guía — 2026-10-05

Con el foco en «Buscar canal» o en «Diagnóstico», ABAJO no hacía nada. Para
volver a los canales había que ir primero a la izquierda. Es el camino que se
recorre cada vez que se sale del menú de diagnóstico, así que se sufría a
diario.

**La causa no era el orden de los nodos, era la geometría.** La búsqueda de
foco de Compose mira hacia dónde apunta la tecla y busca un candidato **en esa
dirección**. Los dos botones de cabecera están pegados al borde derecho; la
fila de tarjetas más ancha acaba mucho antes. Debajo de ellos no hay nada, así
que no hay a qué ir, y no es un fallo: es la regla funcionando sobre una
disposición que la deja sin candidatos.

**El arreglo es una línea, y aprovecha que las `FocusProperties` se heredan:**
se declara en la fila que contiene a los dos botones, no en cada uno.

```kotlin
.focusProperties { down = if (hayGuia && !buscando) focoGuia else FocusRequester.Default }
```

`hayGuia` no es decoración. Apuntar a un `FocusRequester` que no está atado a
ningún nodo lanza, y la guía no existe cuando la sección está denegada o el
catálogo llegó vacío — que son exactamente los dos estados donde la cabecera
sigue en pantalla.

**Medido en la caja con `uiautomator`, no a ojo**, porque un anillo de foco en
una captura es fácil de leer mal:

```
Buscar canal   [1410,230][1614,326]  → ABAJO → [86,424][442,624]   ← tarjeta 101
Diagnóstico    [1630,230][1824,326]  → ABAJO → [86,424][442,624]   ← tarjeta 101
```

**Lo que se intentó verificar y no se pudo:** la rama `!buscando`. Con la
búsqueda abierta, ARRIBA desde el campo de texto no sube a la cabecera —se
queda en el campo—, así que hoy no hay forma de llegar a esa rama con el mando.
Se deja escrita porque sigue siendo la respuesta correcta si algún día sube, y
queda anotada como pendiente 48.

**Y una trampa del entorno que cuesta media hora cada vez que se olvida:** el
teclado en pantalla de Leanback se traga ARRIBA y ABAJO. La primera tanda de
pulsaciones no llegó nunca a la app; se las comió el IME. `CLAUDE.md` §9 ya lo
avisa para el emulador y vale igual para la caja: `adb shell ime disable <id>`
antes de automatizar nada.

### B7 — La parte de Play que es código, y la que no — 2026-10-05

**Casi todo estaba ya bien**, por ser un fork de una app que se publica. La
auditoría antes de tocar nada:

| | |
|---|---|
| `LEANBACK_LAUNCHER` | ya venía |
| `leanback`, `touchscreen`, `microphone` en `required="false"` | ya venían |
| `targetSdk` 36 | ya estaba |
| `debuggable` en release | ausente, correcto |
| Firma por propiedades, sin clave en el repositorio | correcto |

**Lo que faltaba y se hizo:** `faketouch` como no obligatorio —lo que mantiene
la app elegible para la ficha de TV y para cajas sin digitalizador— y el
`domain-config` que **prohíbe el tráfico en claro hacia el registro**, que
pedía `PETICION_APK` §1. Eso último solo surte efecto desde API 24, así que no
sustituye a `RegistryTrust`: lo complementa justo en las cajas donde Android sí
lee ese archivo.

**Un punto del plan que resultó no existir.** Decía «AAB con `armeabi-v7a` y
`arm64-v8a`», y **no hay nada que configurar**: al irse la extensión FFmpeg se
fue el NDK, y la única biblioteca nativa que queda es
`libandroidx.graphics.path`, que AndroidX reparte en las cuatro arquitecturas.
Verificado sobre el bundle: `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`. El
requisito de 64 bits de Play se cumple por construcción.

**El AAB de release compila y es correcto:** 17 MB,
`package=mx.kataliziador.palco`, `targetSdk 36`, sin `debuggable`, con el
icono, el banner y el nombre propios. Sin firmar, que es lo que corresponde:
la clave la pone Edgar.

**Lo que no es código va a `PLAY.md`**, nuevo, y es donde está el trabajo de
verdad que queda: la clave de firma y su custodia —perderla es perder la ficha
para siempre—, la versión real, el formulario de Seguridad de los datos y el
repositorio público que exige la GPL-2.0.

**El formulario de Seguridad de los datos dejó de ser trámite al cerrar B6.**
La app manda `installId`, modelo, inventario de decoders y diagnóstico de
reproducción a un servicio nuestro. Eso se declara, y obliga a una política de
privacidad con URL permanente. `PLAY.md` lleva la tabla de qué se manda y cómo
se declara cada cosa, incluido por qué **no** es actividad del abonado — y que
esa frontera está en el diseño, no en la intención.

**§4.7 gana una sexta categoría:** `res/xml/network_security_config.xml`.
Android obliga a que esa configuración viva fuera del módulo, y lo único que se
le añade es la prohibición de tráfico en claro hacia el registro. La base no se
toca: el resto de la app sigue hablando por HTTP con el Jellyfin y los streams
de la LAN, que es de lo que vive.

**Estado:** cerrada la parte de código. El resto está en `PLAY.md` y es de
Edgar.

### M — El rescate del tunneled pasa a activo de fábrica — 2026-10-05

**Validado en pantalla por Edgar**, que lo miró un buen rato en `estrellashd`
con la simulación puesta y dio el visto bueno. Con eso, `RESCATE_TUNNELED_DEFAULT`
sube a `true`.

**La primera pasada no valió, y conviene que quede escrito por qué.** Edgar
encendió «Fingir tunneled sin imagen» pero dejó «Rescate» apagado. Con esa
combinación **no pasa nada** —`vigilarImagen()` sale en su primera línea— y en
pantalla eso se ve exactamente igual que «funciona bien»: reproducción normal,
sin cortes. Dijo que todo iba bien, y era cierto; lo que no era cierto es que
hubiera probado algo.

Lo cazaron los interruptores guardados y el log:
`degradacion=FINGE SIN IMAGEN rescateTunneled=OFF`, y `tunneled.sinImagen`
cero veces. **Dos estados distintos que se ven igual en la tele es justo lo que
una validación visual no puede distinguir**, y por eso hay que mirar el
instrumento antes de dar por buena la vista. Se le dejaron los dos puestos por
`adb` y repitió.

**La evidencia de la buena**, del acumulador de diagnóstico y no del logcat
—que se había rotado, pendiente 25—:

```
sesiones=7  conImagen=7
tunPedido=7  tunRescate=1
minutos=6   media al primer fotograma 2044 ms   rebuffers=14
fallos={"INTERNO":2}
```

Saltó una vez —la única sesión que tuvo el rescate armado— y **las siete
sesiones acabaron con imagen**.

**Dos cosas de regalo en esos números.** La primera: `INTERNO: 2` en siete
sesiones es un 29 %, que cae dentro del 5–30 % que el pendiente 37 tiene
medido para la aserción del tunneled; es corroboración independiente, recogida
sin querer. La segunda: el acumulador de B6 sirvió para cerrar una fase de
Modo A **el día después de escribirlo**, y lo hizo porque sobrevive a la
rotación del logcat, que es lo que el instrumento de siempre no hizo.

**Qué cambia en producción:** el fallo más caro que tenía el primer envío a
Play —una ZTE con el tunneled roto, pantalla negra con sonido, en todos los
canales— pasa de permanente y mudo a un corte de ocho segundos que se cura
solo, sin esperar a saber qué modelo falla. Sigue siendo mejor excluir el
modelo por `deviceOverrides` en cuanto se sepa: el rescate cuesta un rebuffer
en cada sintonía de esa caja.

**Estado:** cerrada.

### B6: la caja cuenta lo que es, montado en la petición que ya hacía — 2026-10-05

**El problema que resuelve es de secuencia, no de telemetría.** La ZTE B866V2
solo se instala desde la ficha de Play, así que la primera vez que la veamos
será con la app publicada. Si ese primer APK no sabe informar, lo que llega es
una llamada diciendo «no funciona» y seguimos ciegos: el envío se gasta sin
aprender nada.

**Dónde viaja, y por qué ahí.** Montado en la consulta al registro, **no en un
servicio nuevo**. Eso respeta la regla 6 del autorizador —nada más puede
depender de él— porque no añade una dependencia: es un campo más en una
conversación que ya existía, y si se pierde no pasa nada. Y la cadencia encaja
con lo que hace falta, que no es telemetría continua sino **un informe por
modelo de caja**.

**Qué manda:** el inventario de decoders de vídeo con `hw`/`sw`, las ABIs, la
RAM, el modelo; y un resumen acumulado de reproducción —sesiones, cuántas
dieron imagen, ms al primer fotograma, rebuffers, si el tunneled hizo falta
rescatarlo, fallos por causa y por canal.

**La frontera con los datos de abonado está en el diseño, no en la intención**
(`CLAUDE.md` §8): se cuentan los canales que **fallaron**, sin marcas de
tiempo, sin orden y sin duraciones individuales. De ahí no se reconstruye un
historial de visionado. Acumulativo y **nunca se vacía al enviarlo**: vaciar en
la caja perdería lo acumulado cada vez que falle un envío, justo en las cajas
con mala conexión, que son las que más interesa medir. Y acotado —12 causas, 40
canales—, porque sin tope una caja con el headend roto acabaría mandando
kilobytes en cada consulta.

**Medido en la caja**, con un registro de pruebas que enseña lo que recibe. La
Skyworth mandó 27 decoders de vídeo y `sesiones=1 conImagen=1
msPrimerFotogramaMedia=2599 rebuffers=2 tunneledPedido=1 tunneledRescatado=0`.

**Y en la primera corrida ya corrigió un pendiente registrado.** El 26 decía
que esta caja no tiene decoder de vídeo por software para H.264 **ni** MPEG-2.
El inventario enseña `OMX.google.h264.decoder` para `video/avc` marcado como
software —y en API 30 eso lo dice `isHardwareAccelerated()`, que es la API y no
una heurística de nombres—. Para MPEG-2 el pendiente sigue siendo cierto: ahí
el único decoder es el de Amlogic, por hardware.

Consecuencia: **el paso 2 de la cascada sí es alcanzable para H.264** en esta
caja, y el cierre degradado de M3 no depende de libVLC para los cinco canales
H.264, solo para el mp2v. Con la salvedad que el propio código ya advierte:
declarado no es funcionando.

**Eso es exactamente para lo que se hizo B6**, y lo hizo el primer día, sobre
la caja que sí podemos medir. El valor real llega cuando lo haga una ZTE.

**Lo que queda fuera de este bloque:** la capa de datos de abonado, que va
detrás de un interruptor por proveedor y con contrato. No se toca hasta que
haya contrato.

**Resultado:** el contrato del registro gana dos campos, compatibles hacia
atrás, y `INTEGRACION_REGISTRO.md` explica qué hacer con ellos — guardar una
fila por modelo es lo que alimenta la tabla de `deviceOverrides`.

**Estado:** cerrada la parte de diagnóstico técnico.

### Los certificados, medidos en una caja de API 22 — 2026-10-05

**Primero se comprobó la premisa, que llevaba meses escrita sin verificar.** Un
emulador de Android TV API 22 —Android 5.1.1— tiene **162 certificados en su
almacén y ninguno de ISRG**. Sí tiene DST Root CA X3, que es la raíz vieja que
Let's Encrypt dejó de usar. O sea: el pendiente 35 era cierto.

**Cómo se pudo medir:** el contenedor LXC no tenía `/dev/kvm`. Edgar lo expuso
desde el Proxmox —dos líneas en `103.conf` y `chmod 0666` en el host, que hacía
falta por ser un contenedor no privilegiado— y a partir de ahí el emulador corre
a velocidad casi nativa. Queda anotado en `CLAUDE.md` §9.

**Cambio:** `RegistryTrust` empaqueta cuatro raíces —X1, X2, Root YR e YE— y
construye un `TrustManager` que acepta si valida **el del sistema o el de las
incluidas**, y rechaza si ninguno. Se aplica **solo a la conexión con el
registro**, nunca a la confianza global de la app.

Las cuatro y no solo X1: hoy la cadena del registro acaba en X1
(`YR2 → Root YR → ISRG Root X1`), pero el día que Let's Encrypt deje de servir
esa firma cruzada X1 ya no bastará, y hasta cajas modernas sin Root YR
fallarían. Lo avisó el proyecto del autorizador tras su primer despliegue.

**La prueba A/B, en el mismo emulador y contra el registro de producción:**

```
SIN el arreglo
  registro.sinRespuesta  motivo=CertPathValidatorException:
                                Trust anchor for certification path not found.
  catalogo.destino  procedencia=derivada de Jellyfin
  catalogo.listo    marcaOrigen=neutra

CON el arreglo
  registro.respuesta  autorizado=true  channelsUrl=…  marca=pruebas
  registro.acceso     resultado=permitido motivo=autorizado por el registro
  catalogo.destino    procedencia=registro
  catalogo.listo      marcaOrigen=registro
```

**Y lo que más vale de esta medición no es el arreglo.** Mírese la corrida sin
él: la caja **entró igual**, por `motivo=sin respuesta y sin autorización
previa`. Esa fila de la escalera de degradación se añadió ayer, al implementar
B9, porque el contrato no la tenía. Sin ella, esta caja de API 22 se habría
quedado fuera de TV en vivo en vez de degradarse. La decisión de diseño se
validó sola un día después.

**Cinco pruebas de JVM** cubren lo que no necesita dispositivo, que es donde más
fácil se rompe: que las raíces sean las correctas, que la cadena real valide, y
—la que importa— que **un autofirmado con el nombre del registro siga siendo
rechazado**. Si esa deja de fallar, es que el `TrustManager` se volvió
permisivo, y eso abriría la puerta a que cualquiera en la red del ISP cambie el
`channelsUrl` de un site.

Dos notas de herramientas: `shouldThrow` y `shouldBeInstanceOf` de kotest no se
pueden usar —vienen compiladas para JVM 11 y el módulo va a 1.8—, y generar un
autofirmado con las clases internas del JDK dejó de ser posible en Java 17, así
que es un PEM capturado.

**Lo que queda, y es cosmético:** el logo de marca del registro **no carga** en
API 22, porque lo pide Coil con OkHttp. La autorización entra y el logo no —cae
al nombre, que es su respaldo diseñado—. **No se arregla tocando el
`ImageLoader` global**, que es el mismo del VOD: ampliar la confianza de todas
las imágenes para arreglar un logo es mal negocio. Pendiente 47.

**Resultado:** pendiente 35 cerrado con medición, no con teoría.

**Estado:** cerrada.

### B9, segunda mitad: contra el registro de verdad — 2026-10-04

**Lo primero fue mirar qué contesta.** El registro lleva en producción desde
ayer, y resultó que **ya tiene dado de alta el Jellyfin de pruebas**, así que
esto no se probó contra una imitación: se probó contra el servicio.

La respuesta real está metida tal cual como prueba de regresión. Una prueba
escrita a mano comprueba lo que yo creo que manda el registro; ésa comprueba lo
que manda.

**Hecho:** `RegistryRepository` con `HttpURLConnection` y sin dependencias
nuevas, caché por host en disco, `installId` opaco por instalación,
`BuildConfig.REGISTRY_URL`, override por preferencias, la pantalla de sección
cerrada y el enganche en el catálogo.

**El registro precede a la convención del puerto, no la sustituye.** El orden
del destino queda: menú → registro → derivación → `BuildConfig`. Y la marca del
registro pisa a la del site.

**Medido en la caja, contra producción:**

```
registro.respuesta host=‹site› autorizado=true hasta=… channelsUrl=… marca=pruebas
registro.acceso    host=‹site› resultado=permitido motivo=autorizado por el registro
catalogo.destino   url=http://‹site›:8097/config.json procedencia=registro
catalogo.listo     canales=10 marca=pruebas marcaOrigen=registro
```

En pantalla: el logotipo del registro sustituye al nombre y los títulos de grupo
salen en su ámbar. El TLS de `authjelly.satmx.net` funciona en Android 11 sin
tocar nada —lo que **no** dice nada de las cajas por debajo de 7.1.1, que es el
pendiente 35.

**Y a la segunda entrada no volvió a preguntar:** `registro.vigente`. Una
consulta por site, no por arranque.

**Un fallo pequeño del tipo que cuesta horas.** `catalogo.listo` registraba la
marca **del site** mientras la pantalla pintaba la **del registro**: decía
`marcaOrigen=neutra` con el logotipo del registro delante. Un log que informa de
otra cosa que la pantalla manda a buscar donde no es. Ahora registra la
efectiva.

**Algo que hizo falta y no estaba previsto:** «Olvidar la autorización
guardada», en el menú. Mientras la guardada siga viva la app no vuelve a
preguntar —que es lo correcto—, pero eso hace imposible probar la denegación, y
en operación obliga a un técnico que acaba de dar de alta un site a esperar
semanas. Apareció al intentar probar; se queda porque sirve para las dos cosas.

**Lo que no se vio:** la pantalla de denegación. Su lógica tiene nueve pruebas y
el camino autorizado está medido, pero nadie ha mirado el `SeccionCerrada` en
una tele. Pendiente 46.

**De regalo:** se vio el icono de Palco en el lanzador de Google TV, que era lo
que quedó sin comprobar al renombrar la app. El aro con el antepecho se lee a
ese tamaño.

**Resultado:** pendiente 40 cerrado. Queda el trabajo de certificados (35) y la
pantalla por mirar (46).

**Estado:** cerrada, salvo lo que exige una tele y un emulador.

### B9, primera mitad: la decisión, antes que la red — 2026-10-04

**Por qué B9 y por qué ahora.** B6 —el diagnóstico, que tiene que viajar en el
primer APK que pise una ZTE— va montado sobre la petición al registro, que es
la conversación que la caja ya tiene con nosotros. Así que el registro va
primero.

**Qué se hizo, y qué deliberadamente no.** Solo lo que se puede probar sin red
y sin caja: la normalización del host, la interpretación de la respuesta y la
escalera de degradación. El cliente HTTP, la caché y el enganche en la sección
quedan para la segunda mitad.

No es por prudencia: **es que la parte peligrosa es ésta**. Un cliente HTTP que
falla se ve enseguida; una escalera de degradación mal hecha deja entrar a quien
no debe, o —mucho peor— apaga televisiones de quien sí paga, y eso no se nota
hasta que alguien llama.

**Un hueco del contrato que salió al implementarlo.** La tabla de degradación no
tenía fila para «nunca contestó y no hay autorización previa»: una caja recién
instalada que alcanza la red de su ISP pero no la nube. Es exactamente el
despliegue que `REGISTRY_SCHEMA.md` §6 nombra como el que algún día exigiría
firmar la autorización dentro del `config.json`. Si ahí se cerrara, ese
escenario estaría muerto desde el primer día, y un corte de internet del ISP
dejaría sin televisión a cajas que nunca llegaron a preguntar.

**Se entra, se avisa y se registra.** Encaja con lo que esto es: un interruptor
operativo sobre gente que coopera, no un candado. La fila está añadida al
contrato y al documento de integración, en este mismo commit.

**Decisiones de parser, todas en la misma dirección:** prefiere descartar a
guardar algo a medias. Sin `authorized`, se descarta; autorizada sin `until`
utilizable, se descarta. Una autorización sin caducidad es eterna, y bastaría
un campo que el registro se deje para dejar una caja autorizada para siempre.
Descartar es recuperable; guardar, no.

Es la regla opuesta a la del aviso del operador, donde una fecha ilegible se
trata como «sin caducidad» porque perder el aviso es peor. La diferencia es que
uno es un texto y el otro es una llave.

**La gracia: 14 días**, sobre la ventana de semanas que ya emite el registro.
Generoso a propósito — cortarle a un cliente que paga por un problema de red
nuestro es peor que tardar en cortarle a uno que no paga.

**Prueba:** 38 casos en tres archivos, sin levantar nada. Incluye que una
denegación guardada no autorice mientras dure su fecha, que es el error que
`vigente()` evitaría mal si solo mirase `untilEpochMs`.

Las pruebas de kotest con `shouldThrow` y `shouldBeInstanceOf` no se pueden
usar: vienen compiladas para JVM 11 y el módulo va a 1.8. El archivo del parser
del `config.json` ya llevaba esa nota desde antes; no se toca el `jvmTarget` por
esto.

**Resultado:** pendiente 41 cerrado. Queda la segunda mitad: cliente HTTP con
los 10 s pedidos, caché por host, override del menú, y el enganche en la entrada
a la sección.

**Estado:** cerrada la primera mitad.

### El único fallo que el vigilante no podía ver — 2026-10-04

**Por qué ahora.** La ZTE B866V2 —la caja mayoritaria del cliente— **solo
admite instalaciones desde la ficha pública de Play**. O sea: la primera vez
que la veamos será con la app ya publicada. Y el tunneled está activo de
fábrica, con un modelo de exclusión por modelo, o sea por conocimiento que de
esa caja todavía no tenemos.

**Síntoma que eso puede producir:** si la ZTE implementa mal el tunneled, el
audio suena, la posición avanza y la pantalla está negra. En todos los canales
y en la caja que más abonados tiene.

**Lo que se encontró revisando:** el vigilante de recuperación **no lo ve**. Su
condición de «atascado» es que la posición no avance; aquí avanza con
normalidad. Desde dentro del reproductor todo va bien.

**Lo que sí lo ve:** `onRenderedFirstFrame`, que **llega en modo tunneled** —lo
que se queda ciego ahí es el contador de fotogramas y `SurfaceFlinger`, que es
otra cosa (§6)—. Reproduciendo, con la posición avanzando y sin primer
fotograma a los 8 s, el decodificador nunca dio una imagen.

**Cambio:** `vigilarImagen()`, junto al vigilante de progreso. Apaga el
tunneled **para esa sesión** y rehace la preparación, una sola vez. El tunneled
efectivo pasa a ser una variable de sesión (`tunnelingSesion`), no
`dev.tunnelingEnabled`, porque a partir del rescate ya no coinciden.

Dos interruptores nuevos en el menú: el rescate —**apagado de fábrica**, como
pide §3 para todo cambio de comportamiento del motor— y «Fingir tunneled sin
imagen», que es la única forma de verlo en una caja que sí da imagen (§9,
simular cajas peores).

**Medido en la caja**, con la simulación encendida:

```
frames.first msDesdePrepare=2478
latido n=2 … frames=0  fps=0.0      ← tunneled: el contador no ve nada
latido n=3 … frames=0  fps=0.0
tunneled.sinImagen modelo=SkyworthDigital 4K Google TV Box msSinImagen=8179 simulado=true
latido n=4 … estado=almacenando     ← la nueva preparación
latido n=5 … frames=37              ← el contador empieza a ver
latido n=7 … frames=121 fps=57.8
```

**Que el contador pase de 0 a ~60 fps es la prueba independiente de que el
tunneled se apagó de verdad**, no solo de que lo registramos: en modo tunneled
ese contador lee cero, y en esta misma sesión leyó cero durante los primeros
ocho segundos. Costo: un rebuffer.

**Lo que no se puede dar por bueno todavía.** La captura de pantalla sale en
blanco antes y después, así que **no demuestra que la imagen esté ahí**. Es
justo el aviso de §6: antes de concluir algo de un modo, hay que comprobar que
el instrumento podría verlo. Esto es Modo A y se juzga mirando la tele.

Y un hueco de la simulación: `tunneled.rescatado` no se registra con la
simulación encendida, porque `firstFrameAtMs` ya era mayor que cero. En el caso
real sí saldría. Lo que se pierde es la confirmación de que el rescate sirvió,
no el rescate.

**Pendiente 45:** validarlo en pantalla y, si vale, **subir el valor de fábrica
a activo antes del primer envío a Play**.

**Estado:** abierta, a la espera de Edgar.

### La lista se quedaba congelada hasta reiniciar la app — 2026-10-04

**Síntoma, encontrado por el proyecto del servidor de canales** probándolo en un
site: se edita el lineup, el servicio publica el nuevo, y la caja sigue
enseñando el anterior — incluso saliendo de «TV en vivo» y volviendo a entrar.
Solo al cerrar y abrir la app aparece.

**Causa:** `LiveTvCatalog.refreshOnce()` salía antes si la URL no había
cambiado, y el catálogo es una instancia única. O sea: **una descarga por
proceso**. Una caja de salón tiene la app viva días.

**Y `INTEGRACION_CANALES.md` decía «una vez por entrada a la sección».** No era
una simplificación: era falso, y es exactamente el fallo contra el que avisa
`CLAUDE.md` §1 —un documento de integración desfasado se cree—. El otro proyecto
lo leyó, lo probó y se dio con ello.

**Cambio:** `refreshSiHaceFalta()` baja la lista si la caja cambió de servidor o
si la que tiene lleva más de `CONFIG_REFRESH_INTERVAL_MS` (15 min), y la sección
abierta reintenta con esa misma cadencia. El refresco por tiempo **no enseña
«actualizando…»**: quien mira la guía no pidió nada.

**Dos intentos equivocados antes del bueno**, y los dos los cazó la caja:

1. **Tomar el foco una sola vez.** La idea era que un refresco no le moviera el
   foco a quien estuviera mirando el canal 214. Resultado: la sección se abría
   con el foco en la barra de arriba. El catálogo llega en **dos pasos**
   —arranque o caché, y después servidor—, y al sustituirse las tarjetas el
   foco se pierde; la petición repetida era lo que lo recuperaba.
2. **Marcar el foco como tomado solo si `requestFocus()` no lanzaba.** Mismo
   resultado: el intento tiene éxito sobre la lista de arranque, y el foco se
   pierde después, cuando llega la del servidor.

   Se comprobó contra `8ffaf90` que en HEAD el foco sí entraba: **era una
   regresión mía**, no un defecto viejo.

**Lo que funciona:** no re-emitir un catálogo idéntico. `LiveCatalog` es `data
class` hasta el fondo, así que comparar es barato, y el caso normal —«no cambió
nada»— pasa a costar cero recomposiciones. El foco solo se mueve cuando la
lista cambió de verdad, que es cuando tiene sentido.

**Prueba**, con el intervalo bajado a 20 s para no esperar un cuarto de hora, y
restituido a 15 min después: con el foco en el canal 103, dos refrescos sin
cambios lo dejan donde estaba; al quitar un canal y publicar un aviso desde el
servidor, la caja los enseña **sin tocarla** y el foco vuelve al primer canal.

**Resultado:** pendiente 42 abierto —cuánto debe esperar el servidor antes de
retirar un canal caído— y pendiente 39, un atasco de foco anterior que salió al
probar: de «Buscar canal» o «Diagnóstico» no se baja a la guía.

**Estado:** cerrada.

### B5 — La app se llama Palco, y el paquete era lo urgente — 2026-10-03

**Síntoma:** la primera pantalla de toda instalación —selección de servidor y
usuario— llevaba el logotipo y el nombre de Jellyfin, que §8 prohíbe. Edgar
eligió el nombre: **Palco**.

**Pero el hallazgo que importaba no era el nombre.** `app/build.gradle.kts`
tenía `applicationId = namespace`, o sea `org.jellyfin.androidtv`: el paquete
del upstream, **ya publicado en Play por el proyecto Jellyfin**. Los nombres de
paquete son únicos en toda la tienda y se fijan para siempre en el primer
envío, así que la APK no se podía subir — y en una caja que tuviera la Jellyfin
de verdad, las dos chocan.

Pasa a `mx.kataliziador.palco`. El `namespace` de Gradle **no** cambia: es el
paquete Kotlin de ~2.000 archivos, sólo vive en compilación, y renombrarlo
habría hecho ingobernable el rebase contra upstream sin que nadie lo viera.

**Una trampa que se vio leyendo, no fallando:** las `authorities` de los tres
`provider` del manifest se declaran con `${applicationId}`, pero los
`resValue` de `app_search_suggest_authority` se derivaban del `namespace`. Con
el paquete cambiado, las sugerencias de búsqueda habrían consultado un
proveedor inexistente. Ahora todos salen de `appId`.

**Cambio de marca**, todo en vector y sin un solo PNG:

- `app_logo`, `app_icon_*`, `app_banner_*` y un `mipmap/app_icon.xml` para las
  cajas de API 21–25, que no entienden `adaptive-icon`;
- fuera los diez PNG de la marca anterior, más `ic_jellyfin` y
  `qr_jellyfin_docs`, que ya no usaba nadie;
- el símbolo es un palco: arco de la boca del escenario y antepecho. La palabra
  se construye con círculos y rectángulos, así que **no hace falta licenciar ni
  empaquetar una tipografía**;
- monocromo a propósito: es la marca *neutra*, y tiene que convivir con el
  acento que cada ISP ponga encima sin competir con él.

**El primer intento se leía como un candado.** El barandal no sobresalía del
arco, así que los dos trazos formaban una silueta cerrada. Se alargó hasta volar
por fuera en ambos lados y pasó a leerse como un antepecho.

**Y los textos en español no estaban donde los busqué:** cambié `values/` y la
caja siguió diciendo «¡Bienvenido a Jellyfin!», porque está en español y lo que
se ve son `values-es/` y `values-b+es+419/`. Cuatro cadenas por archivo.

**Lo que NO se cambió, y es deliberado:** todo lo que habla del **servidor**
—«este servidor usa Jellyfin %1$s», «abra Jellyfin en un navegador para
terminar la configuración», el informe de perfil—. §8 prohíbe el nombre como
marca nuestra, no nombrar el software que el abonado tiene delante. Cambiarlo
dejaría los mensajes de error inservibles para quien instala el site.

**Prueba:** en la caja, desinstalado el paquete viejo e instalado el nuevo.
Arranque con el logotipo de Palco, «Te damos la bienvenida a Palco», la ficha
del sistema diciendo «Palco Debug / mx.kataliziador.palco.debug», y sesión
iniciada de nuevo contra el Jellyfin de pruebas sin incidencias.

**Lo que no pude ver:** el icono enmascarado en el lanzador. Google TV no lista
las apps instaladas al margen de Play en «Tus apps», así que el icono adaptativo
está verificado como vector y como recurso, no en pantalla.

**Resultado:** pendiente 38 cerrado. **Queda comprobar que «Palco» esté libre**
en IMPI (clases 38 y 41) y en la Play Console: está elegido, no verificado.

**Estado:** cerrada, salvo la comprobación del nombre.

### B2 — Buscar un canal entre ciento veinte — 2026-10-03

**Síntoma:** la sección tenía marcado por número y nada más. `aliases` llevaba
en el contrato desde el 02-oct, se interpretaba, y **no lo usaba nadie**: el
campo existía para una búsqueda que no existía.

El número sirve a quien ya se lo sabe. Quien no, con 120 canales y un mando,
no tiene salida.

**Cambio:**

- `ChannelSearch` en el módulo, no en la pantalla. Es la pieza que **se puede
  equivocar en silencio** —un orden mal elegido deja el acierto en tercer
  lugar y nadie lo nota— y ahí se prueba sin caja: 11 pruebas;
- plegado agresivo: acentos, mayúsculas, signos **y espacios** fuera. Así
  «tnt» encuentra «T.N.T.» y «canal 5» encuentra «Canal-5», sin que el
  operador tenga que duplicar nombres por la puntuación;
- `BarraDeBusqueda` en `ui/livetv/`, que filtra mientras se escribe y sustituye
  la guía entera por una fila de «Resultados».

**Tres cosas que solo se vieron en la caja**, y ninguna se habría visto
compilando:

1. **«canal 2» enseñaba primero «Canal 22».** El alias de «Estrellas HD» *es*
   «canal 2», y perdía contra un nombre que solo empieza igual. Se añadió un
   escalón: **lo exacto gana a lo que empieza igual**, aunque sea un alias.
2. **ABAJO no salía del campo de texto.** `BasicTextField` se queda las teclas
   de dirección aunque sea de una sola línea. Los resultados se veían y no se
   podían tocar, que es peor que no tener búsqueda.
3. **ATRÁS cerraba la búsqueda entera a la primera**, con el teclado del
   sistema tapando media pantalla: no había forma de llegar a los resultados.
   Ahora la primera baja el teclado y la segunda cierra. Y desde una tarjeta de
   resultados, un `BackHandler` devuelve a la guía en vez de echar al abonado
   de TV en vivo.

**Un detalle de foco que costó una vuelta:** con `moveFocus(Down)` el foco
aterrizaba en la **segunda** tarjeta, porque el campo ocupa el ancho entero y
su centro geométrico cae ahí. Se resolvió con un contador —`enfocar`— que la
guía observa: mientras se escribe cede el foco, y al pulsar ABAJO lo recupera
en el primer resultado.

**Prueba:** en la caja, con diez canales y alias. «hbo» → 301 y 302 en ese
orden; «canal 2» → «Estrellas HD» antes que «Canal 22»; «milenio» sin tilde
encuentra «Milenio Televisión»; «futbol» enseña «Ningún canal coincide con
«futbol»»; ATRÁS desde los resultados devuelve la guía con el foco en el primer
canal.

**Resultado:** `aliases` pasa de «interpretado» a «implementado» en
`CONFIG_SCHEMA.md`, con las reglas de casado escritas para quien los genera.

**Estado:** cerrada.

### B4 — Los `extras`, antes de que llegue el primer dato extra — 2026-10-03

**Síntoma:** `CONFIG_SCHEMA.md` llevaba los `extras` como «acordado» desde que
se escribió, y el parser no los miraba. Un ISP podía emitirlos y no pasaba nada.

**Por qué ahora y no cuando hagan falta:** porque entonces ya es tarde. El
contrato solo crece hacia atrás compatible, así que el día que un ISP mande su
primer `extras` la APK tiene que saber leerlo **ya instalada**; implementarlo
después significa que ese primer dato costó una versión y una ronda de Play
para todos los sites.

**Cambio:**

- `ChannelExtra` en el módulo, con `extras` en el canal **y en la raíz**;
- topes en `LiveTuning` —`EXTRAS_MAX_ENTRIES` 6, `EXTRAS_MAX_LABEL_CHARS` 24,
  `EXTRAS_MAX_VALUE_CHARS` 40— porque sin ellos **un `config.json` decide
  cuánto ocupa la barra**, y la barra vive encima del vídeo;
- recorte silencioso con `config.extrasRecortados`, y la entrada sin `label` o
  sin `value` descartada sola. Igual que un canal mal formado: no tira nada;
- `DatosExtra`, que reusa el idioma visual de «Luego …» en vez de inventar un
  componente. La app no entiende estos datos, así que **no puede
  jerarquizarlos**: no le toca darles un estilo propio.

**Dónde se dibujan, y dónde no.** Los del canal, en la barra bajo «Luego»; los
de la raíz, en la cabecera de la sección bajo el nombre del proveedor. **Las
tarjetas de la guía no los enseñan**: con 120 canales una tarjeta tiene que
leerse de un vistazo, y ahí es donde un `extras` descuidado haría más daño.

**Prueba:** en la caja, con un `config.json` propio que incluye una entrada sin
etiqueta y otra con 200 caracteres en los dos campos. Log:
`config.extrasRecortados de=estrellashd recibidos=5 publicados=4`. En pantalla,
la cabecera enseña «Plan Digital Total — Soporte 800 123 4567» y la barra
«Calidad HD — Región Norte — Satélite 77W», con el par abusivo cortado a 24/40
y pasando a la segunda línea sin empujar nada.

**Resultado:** 7 pruebas nuevas del parser. `CONFIG_SCHEMA.md` e
`INTEGRACION_CANALES.md` actualizados en el mismo commit, como pide la regla de
sincronía. De paso, `brand` estaba marcado «acordado» en el esquema y lleva
implementado desde el 02-oct.

**Estado:** cerrada.

### B5 — Avisos legales, y la app deja de mandar al abonado a Jellyfin — 2026-10-03

**Síntoma:** tres cosas que un abonado de un ISP se encontraba y no debería.

La pantalla de información decía «Jellyfin app version» con el logo del
proyecto, y no decía en ninguna parte que esto es un fork GPL-2.0 ni que el
proyecto original no lo respalda. §8 pide las dos cosas y **no son estética:
son lo que hace legal el envío a Play.**

La ayuda del inicio de sesión mostraba un QR a `docs.jellyfin.org` y el texto
«para usar esta app necesitas un servidor». A quien contrató televisión por
cable eso no le dice nada: no va a montarse un servidor, va a pedirle la
dirección a su proveedor.

Y la fila de TV en vivo del inicio solo se añadía si el usuario tenía
`enableLiveTvAccess` (#31) — un permiso del Jellyfin del ISP, sobre *su* LiveTV,
que no usamos.

**Cambio**, todo Modo B:

- `about.kt`: dos entradas nuevas —«Avisos legales» con el «no afiliado» y
  «Licencias del software» con la GPL-2.0—; la fila de versión pasa a
  «Versión de la aplicación» con icono neutro, **conservando el identificador
  técnico `jellyfin-androidtv <versión>` en el contenido**, que es lo que hace
  falta para diagnosticar y lo que la GPL-2.0 exige reconocer;
- `ConnectHelpAlertFragment.kt`: fuera el QR, y el texto reescrito a «Para ver,
  esta aplicación necesita la dirección del servidor de tu proveedor. Pídesela
  a él.» en los tres `values*/`;
- `HomeRowsFragment.kt`: `HomeSectionType.LIVE_TV -> rows.add(liveTVRow)`, sin
  condición.

Esto abre una **cuarta categoría permitida** en la verificación de §4.7 —marca
y avisos legales— y una quinta para `herramientas/` y `headend/`, que no se
compilan. Las dos quedan escritas ahí, como pide la regla. Ninguna toca lógica:
son texto e iconos en pantallas del upstream, y la comprobación (b) sigue
saliendo con la única excepción registrada.

**Prueba:** en la caja, las cinco filas de «Acerca de» se leen enteras —la de
licencias hubo que acortarla porque el resumen se truncaba a cuatro líneas—, la
pantalla de ayuda sale sin QR con el texto nuevo, y la fila «TV en vivo» del
inicio aparece con su botón de guía.

**Lo que no se puede dar por probado:** el usuario de la caja **tiene**
`enableLiveTvAccess`, así que la fila habría salido igual. El cambio solo
retira una condición.

**Resultado:** la app ya no usa el nombre ni el logo de Jellyfin en la
información ni manda al abonado a la documentación del proyecto. **Sigue
usándolos en la primera pantalla de todas** —selección de usuario y servidor—,
que es el pendiente 38 y está bloqueado en el nombre de producto.

**Estado:** cerrada en lo que no depende de la marca.

### Tres hallazgos del servicio de canales que desmienten este repositorio — 2026-10-03

Medidos allí contra el Flussonic de producción —44 streams vivos, no los seis de
desarrollo— y corregidos aquí, porque los contratos los escribe este proyecto.

**La mayoría del lineup real es ABR.** Los seis de desarrollo declaran un solo
`EXT-X-STREAM-INF`; la mayoría de los de producción usan plantillas `*-ABR` de
Flussonic y traen **dos calidades**, 576p y 720p. Publicados tal cual, la app
haría ABR, que §6 prohíbe. La salida no es recompilar ni tocar el headend: el
generador publica `index.m3u8?filter=tracks:v2a1a2`, que devuelve un master de
una calidad con todos los audios.

**Esto sube el valor del guardia que se añadió el 02-oct.** La app no puede
impedir el ABR, solo verlo: `abr.variasVariantes` es el único rastro si el
generador se olvida del filtro. Cuando se escribió, los seis canales lo hacían
parecer teórico.

**La ventana DVR de producción es de ~22 s, no de ~30.** Los streams sin
`segment_count` propio —todos menos `mileniosd` y `beisbol`— sirven 4 segmentos
de ~5,5 s. `CLAUDE.md` decía que con `segment_count 12` la ventana rondaba los
30 s y que «8000–12000 va holgado»: **12000 pasaría de la mitad de la ventana**
y rompería el canal al primer chubasco. El valor de fábrica, 8000, sigue bien.

**`foxny` entrega audio MP2 en la salida**, sin plantilla de transcodificación.
Es el primer caso real de lo que §2 describe como la avería silenciosa: perfecto
en la caja de pruebas, mudo en una caja sin decoder de MP2. El aviso
`audio.noNormalizado` existe justo para esto.

Corregidos `CLAUDE.md` §6, `CONFIG_SCHEMA.md` e `INTEGRACION_CANALES.md`.

**Estado:** cerrada.

### Auditoría: 73 pruebas, un fallo real del motor y dos derivas de documento — 2026-10-03

Edgar pidió verificar que todo esté documentado y que todo funcione. Lo que
salió:

#### El mecanismo de sincronía se ganó el sueldo

La copia del contrato en `servidor-canales` **se había quedado atrás**: decía
`ed0999e` y `CONFIG_SCHEMA.md` iba por `28a831d`. Se habría desarrollado el
miniservicio contra un contrato viejo sin que nadie lo notara.

Se vuelven a copiar las dos, y la operación pasa a ser un script en el
repositorio —`herramientas/sincronizar-contratos.sh`—, porque **la deriva
ocurrió justo por ser manual**.

#### Documentos que afirmaban lo que el código ya desmiente

Verificado campo a campo contra el parser, no de memoria:

| Decía | Es |
|---|---|
| `logoUrl` «todavía no se dibuja» | se dibuja en guía y barra |
| `audioDefault` «no elige nada» | elige al sintonizar, activo de fábrica |
| §4.7 «lo que aparezca aquí son los enganches de navegación» | también archivos de compilación y la excepción de `deviceProfile.kt` |

Corregidos en `CONFIG_SCHEMA.md`, `INTEGRACION_CANALES.md` y `CLAUDE.md`, y
cerrados los pendientes 32 y 33, que ya estaban hechos.

#### Un fallo real del motor, y lo que se pudo arreglar de él

```
player.error errorCode=ERROR_CODE_FAILED_RUNTIME_CHECK
Caused by: java.lang.IllegalStateException
  at MediaCodecVideoRenderer.onEnabled(MediaCodecVideoRenderer.java:845)
```

Esa aserción es la del **modo tunneled**. Medido:

| | sintonías | errores |
|---|---|---|
| tunneled activo | 21 · 17 · 6 | 1 · 1 · 2 |
| tunneled apagado | 18 | **0** |

**Siempre se recupera**: el canal acaba reproduciendo, y en todas las corridas
el número de `player.playing` cubre todas las sintonías.

**Lo que sí se arregló, porque era nuestro:** la pantalla decía «Señal débil por
condiciones climáticas» ante **cualquier** error recuperable, incluida una
aserción interna de Media3. Eso manda a un técnico a revisar una antena que está
perfecta. Ahora el motor clasifica la causa —entrada/salida y analizado son
señal; decodificador y aserciones, no— y lo interno dice «Reconectando…». Con
pruebas de la regla.

**Lo que no se tocó:** la causa raíz está dentro de la configuración de tunneled
de Media3, y es Modo A sobre la función que `CLAUDE.md` §6 describe como «la más
dependiente del fabricante de toda la pila», validada en pantalla dos veces por
Edgar. No se cambia en remoto. Pendiente #37.

#### Dos conclusiones mías que tuve que retirar sobre la marcha

**«Falla siempre en `beisbol`»** — 3 de 3 en las primeras corridas. Era **sesgo
de muestreo**: el zapeo automático llegaba a beisbol siempre en el mismo punto.
Con transiciones variadas falla en canales distintos y en las dos direcciones de
resolución. Y beisbol **en frío**, sin canal anterior, no falla nunca.

**«Hay un `release` espurio por sintonía»** — salía de mi propia línea de log
recién añadida. `prepare()` llama a `release()` antes de construir, así que
salen dos por sintonía y es correcto. Lo comprobé antes de escribirlo como
hallazgo; el comentario del código ahora dice cuál es el patrón sano, para que
el siguiente no repita la persecución.

**Sin fuga de reproductores:** 16 `prepare`, 31 `release`, y la memoria sube
**3 MB en 15 zapeos**.

#### Estado general

73 pruebas pasan. Compilan depuración y release. Las dos verificaciones de §4.7
salen como deben. Los seis canales resuelven `media3 / HW`, arrancan en español
y ninguno dispara avisos de audio sin normalizar.

**Estado:** cerrada.

### [B4] La sección se parece al resto de la app — 2026-10-03

Edgar pidió «un diseño moderno y acorde a la demás interfaz». Eso tiene una
respuesta medible, no de gusto: `CLAUDE.md` §4 regla 2 dice que la sección usa
`JellyfinTheme` y los componentes de `ui/base/` **porque tiene que verse como el
resto de la app**. Se había cumplido a medias.

#### El diagnóstico: se estaba usando el componente equivocado

```kotlin
object ButtonDefaults { val Shape: Shape = CircleShape }
```

Las tarjetas de canal eran `Button`. En este sistema de diseño **una píldora
significa acción**, y por eso salían ovaladas: no era un descuido de radio, era
usar un botón para representar contenido. Las tarjetas del inicio son
rectángulos con imagen y el nombre debajo.

#### Lo que cambió

**La tarjeta de canal es un mosaico con el logo al frente**, rectangular
(`ShapeDefaults.Medium`), con el nombre **debajo** como en las filas de Inicio.
A tres metros, con 120 canales y el pulgar en una flecha, un canal se reconoce
por su imagen mucho antes que leyendo «Estrellas HD». El número va arriba a la
izquierda en monoespaciada, para que la columna quede alineada entre tarjetas;
HD abajo a la derecha; el favorito como estrella; y **«sin señal» se dice en la
tarjeta**, no al entrar — enterarse después de pulsar es enterarse tarde.

**Los controles del reproductor sí son píldoras**, y por el mismo motivo por el
que la tarjeta no lo es: son actos. Ahora usan `ButtonColors` y
`ButtonDefaults.Shape` del sistema de diseño en vez de grises inventados, así
que son los mismos botones que los de la barra principal.

**La cabecera dejó de empujar los canales media pantalla.** Marca a la
izquierda; estado, degradación y Diagnóstico a la derecha en una sola línea. El
botón de Diagnóstico ocupaba el sitio del primer canal.

#### Tres defectos que salieron al reescribir

**La pulsación larga para marcar favoritos no funcionaba.** La tarjeta recibía
`onLongClick` y **nunca se lo pasaba al botón** —que sí lo admite—. Nadie lo
notó porque no hay forma de distinguir «no funciona» de «no lo mantuve
bastante». Verificado ahora: `favoritos.cambio canal=estrellashd ahora=favorito`.

**Una caja dentro de otra.** `LogoDeCanal` dibuja su propio recuadro, que tiene
sentido suelto en la barra —flota sobre el vídeo— y dentro de una tarjeta se ve
como un marco sobrante. Ahora el fondo es un parámetro.

**El HD seguía anunciándose en un canal sin señal**, que no dice nada útil.

#### Lo que esto no juzga

La fluidez con el mando. Las capturas por `adb` dicen que la jerarquía y el foco
están donde deben, no cómo se siente recorrer la guía con el control. Eso es de
Edgar.

**Estado:** cerrada. Pendiente la validación en pantalla con mando.

### [B2] La guía a 120 canales, que es el tamaño de verdad — 2026-10-02

Toda la interfaz se había construido y mirado con **seis** canales. El lineup
real son ~120, y `LIVETV_PLAN.md` B2 lo dice desde el principio: *«diseñar para
~120 canales, no para los 6 de prueba»*. Nunca se había comprobado.

Se generó un lineup sintético de 120 canales en 8 grupos, con los seis reales
dentro para que algo reproduzca de verdad, y con `defaultChannel` apuntando al
**último de todos** — el peor caso de desplazamiento.

#### Lo que encontró: el foco no llegaba

Con seis canales cada fila cabía entera en pantalla. Con 120, el canal señalado
está a quince tarjetas a la derecha de su fila, y **la tarjeta no existe**:
`LazyRow` no compone lo que no se ve, igual que `LazyColumn`.

Son **dos** desplazamientos, no uno. La columna compone la sección; la fila
compone la tarjeta. Faltaba el segundo, y el síntoma no era un error: el foco se
quedaba arriba **como si no hubiera memoria**. El mismo modo de fallo que el día
anterior, un nivel más abajo.

Arreglado: la fila del canal con foco se maneja desde fuera, se desplazan las
dos y entonces se pide el foco. Verificado con el canal 214, el último de la
lista, al final de su fila.

#### Lo que aguantó

| | 6 canales | 120 canales |
|---|---|---|
| PSS del proceso | 138 MB | **151 MB** |
| `config.json` | 2.6 kB | 36 kB |
| Interpretar el documento | — | **110 ms**, descarga incluida |

**13 MB por 114 canales más**, en una caja de 2 GB. La guía se desplaza sin
tirones y marcar un número sigue resolviendo: `198 → Señal 198`.

**Lo que esto no mide:** la fluidez del desplazamiento con el mando, que es cosa
de Edgar. Las medidas por `adb` entran a la sección con un toque y no recorren
el mismo camino de foco.

**Estado:** cerrada la comprobación de escala. Queda la validación con mando.

### [B5] La marca del proveedor se aplica — 2026-10-02

Primer trozo de B5 tal como quedó reescrita: **sin flavors**, la marca sale del
servicio del site y la app se viste al conectar.

#### Lo que decide esta fase no es el color, es el respaldo

Tres ranuras —`displayName`, `accent`, `logoUrl`— y **cada una con un respaldo
que siempre funciona**, porque la marca es lo primero que se ve y la escribe un
ISP en un JSON.

**El contraste se valida contra el fondo de la sección**, exigiendo 3:1, que es
el umbral de WCAG para texto grande y elementos de interfaz — justo lo que el
acento va a ser. Pedir 4.5 habría descartado colores de marca legibles a tres
metros y todos los ISPs habrían acabado en gris.

Verificado con un acento de marca realista pero invisible sobre negro:

```
marca.colorIlegible accent=#101840 contraste=1.23 minimo=3.0
catalogo.listo … marca=AzulISP marcaOrigen=parcial
```

**El acento malo no tira el resto de la marca.** El nombre se conserva y se
dibuja legible; solo cae el color. `marcaOrigen` distingue `servidor`, `parcial`
y `neutra`, que es lo que permite saber de un vistazo si un site está bien
configurado.

#### Dónde se ve, y dónde no

El logo **sustituye** al nombre, no lo acompaña: un logo con su nombre al lado
es una cabecera de ISP, y esta es la de la sección. Si el logo no carga, cae al
nombre.

El acento pinta el nombre y los **títulos de grupo** de la guía. **No repinta la
app**: el VOD conserva el tema de siempre, que es lo que manda `CLAUDE.md` §4
regla 2. Los títulos eran el único sitio donde el color del ISP cabe sin
competir con los canales, y además estaban en un gris fijo puesto a mano.

#### Un descuido mío, y por qué no se notó

La primera versión pasaba el acento a la guía y **no lo usaba**: la sustitución
del color no casó por la indentación y el parámetro quedó sin leer. Compiló,
instaló y se veía bien — porque el valor que no se aplicaba coincidía con el
gris que ya estaba. Lo delató la captura, no el compilador.

Es el modo de fallo de siempre en este proyecto: **lo que se parece a que
funciona**.

**Estado:** cerrada esta parte. Quedan de B5 la pantalla de licencias y el
renombrado de la app, que no dependen del servidor.

### Por qué HBO enseña tres pistas de audio y el stream tiene dos — 2026-10-02

Pregunta de Edgar al validar: el stream trae dos audios y la app ofrece tres.

**El master publica el español dos veces.** Medido descargando un segmento de
cada uno de los tres destinos que declara:

```
tracks-a1    → aac                 ← rendition, español
tracks-a2    → aac                 ← rendition, inglés
tracks-v1a1  → aac + h264          ← la variante: vídeo + audio 1 MULTIPLEXADO
```

El nombre lo dice: `v1a1` es *vídeo 1 + audio 1*. Flussonic mete el español
dentro de la variante **y además** lo declara como `EXT-X-MEDIA` aparte. Media3
ve los tres caminos y los expone todos, así que las dos primeras pistas son el
**mismo audio**.

**No es un fallo de la app ni del stream**: es cómo empaqueta Flussonic. Y
explica de paso por qué `mono.m3u8` solo enseñaba una — ahí no hay renditions,
solo la variante.

**Consecuencia para el abonado:** el selector ofrece «Español, Español, Inglés»,
y la segunda no hace nada distinto de la primera. Funciona, pero confunde.

#### Dónde arreglarlo, y por qué no en la app

**Lo limpio es el headend:** que la variante no lleve audio multiplexado cuando
ya se declaran renditions. Es lo que dice el estándar cuando se usa un grupo
`AUDIO`, y muchos empaquetadores lo mezclan igual por compatibilidad con
clientes viejos. Hay que mirar si Flussonic lo permite configurar.

**En la app sería adivinar.** Dos pistas con el mismo idioma pueden ser el mismo
audio duplicado —este caso— o dos audios distintos de verdad, como un español
latino y un castellano. La app no puede distinguirlos sin inventarse una regla,
y una regla que se equivoque **esconde una pista que el abonado necesitaba**,
que es peor que enseñar una de más.

Si el headend no puede evitarlo, la salida sería que el `config.json` lo diga
—un campo que indique qué pistas publicar— y no que la app lo deduzca.

**Estado:** abierta. Pendiente #36.

### [B] Sin lista de arranque en producción, y una petición del autorizador — 2026-10-02

#### Los seis canales de desarrollo no pueden viajar en la APK de un abonado

Recordatorio de Edgar: los canales los sirve el miniservicio del site; la lista
pegada es solo para estas pruebas. Al mirarlo, el último recurso estaba mal.

`LIVETV_BOOTSTRAP_CHANNELS` se compilaba en **todas** las variantes, con las
URLs del Flussonic de desarrollo. En la caja de un abonado cuyo site no
responde, eso son **seis canales fantasma** —con nombres de otro headend y URLs
muertas— justo en el momento en que todo falla. Es peor que no enseñar nada,
porque parece que la app funciona.

Ahora la lista existe **solo en depuración**. Verificado sobre los dex de las
dos variantes:

```
depuración: 22 dex, URLs de desarrollo = 2
release:     6 dex, URLs de desarrollo = 0
```

> Nota de método: la primera comprobación miró **un solo** `classes.dex` y el
> APK es multidex. Daba el resultado correcto por casualidad. Se rehízo sobre
> `classes*.dex`.

Y el estado vacío deja de decir «No hay canales que mostrar» cuando lo que pasó
es que no se pudo hablar con el servidor: **son dos situaciones distintas** y la
primera manda a buscar donde no es.

#### Petición del proyecto del autorizador

`/home/proyectos/autorizador/docs/PETICION_APK.md`, para B9. El contrato no
cambia. Lo sustancioso:

**`minSdk` es 21 y el certificado del registro lo emite Let's Encrypt.** Android
no trae ISRG Root X1 hasta la 7.1.1, así que una caja de 5.0–7.1.0 **nunca
conseguiría autorización**. Y no fallaría de forma visible: simplemente no
entraría nunca a TV en vivo, mientras otras cajas del mismo ISP sí. Verificado
que `minSdk = 21` en `libs.versions.toml`.

El arreglo pedido es un `X509TrustManager` que confíe en **el sistema o en las
raíces incluidas**, solo para esa conexión. Bien razonado: `network_security_config.xml`
no sirve porque Android lo ignora por debajo de API 24 —justo donde está el
problema— y un `TrustManager` que acepte todo abriría la puerta a que cualquiera
en la red del ISP se haga pasar por el registro.

**Lo que añadí desde este lado:** `ConfigRepository` usa `HttpURLConnection`,
así que **el mismo fallo alcanza al `config.json`** si un site lo sirve por
HTTPS con Let's Encrypt. Desde el autorizador no podían verlo. El arreglo tiene
que cubrir las dos conexiones.

**No se implementa todavía:** B9 no existe. Queda anotado en el plan para que se
haga con él y no después.

**Estado:** cerrada la parte de la lista de arranque; la petición, registrada.

### [M] El endpoint pasa a `index.m3u8` — 2026-10-02 → **cerrada**

Revierte una decisión cerrada de `CLAUDE.md` §6. Decisión de Edgar, con un
argumento que yo no tenía:

> «en ciertos satélites el audio está invertido: aunque dice ES, suele traer
> audio en inglés»

Eso cambia el peso entero del asunto. Yo lo había planteado como «180 ms de
zapeo contra tener el segundo audio en los canales de cine». **No es eso.** Si
la etiqueta miente, la segunda pista no es un extra: es **el único remedio** que
le queda al abonado, y con `mono.m3u8` ni siquiera la ve.

#### Lo medido

| endpoint | lo que ve la app en `discoveryhd` |
|---|---|
| `mono.m3u8` | `cuantas=1 idiomas=[spa]` |
| `index.m3u8` | `cuantas=3 idiomas=[spa, spa, eng]` |

El segmento trae dos PIDs de audio (`0xdd` spa, `0xde` eng) en los dos casos. La
diferencia es la declaración: el master los publica como `EXT-X-MEDIA` separadas
y Media3 los trata como renditions; multiplexados en el mismo TS, el extractor
solo saca uno.

#### No reintroduce ABR, y ahora se vigila

Los seis canales declaran **un solo** `EXT-X-STREAM-INF`:

```
beisbol  mileniosd  estrellashd  estrellassd      variantes=1  audios=0
discoveryhd  hbohd                                variantes=1  audios=2
```

Pero eso lo sostiene el headend, no la app. Se añadió `abr.variasVariantes`: un
master con más de una calidad **se registra** en vez de poner a Media3 a conmutar
en silencio. §6 lo prohíbe y hasta ahora no había forma de notar la infracción.

#### Los seis, por el endpoint nuevo

```
estrellashd  HW avc     1 [spa]
estrellassd  HW mpeg2   1 [spa]
mileniosd    HW avc     1 [spa]
hbohd        HW avc     3 [spa, spa, eng]
discoveryhd  HW avc     3 [spa, spa, eng]
beisbol      HW avc     1 [spa]
```

Los seis arrancan en español, ninguno disparó `abr.variasVariantes`, y la
cascada resuelve igual que antes. **El MPEG-2 también reproduce** por el master,
que era lo que más dudas me daba.

#### Qué se cambió, y qué no

El endpoint **no vive en la app**: viaja en la `url` de cada canal del
`config.json`. Así que esto es un cambio de **datos**, no de código — salvo el
vigilante de ABR. Actualizados `headend/config.json`, la lista de arranque del
`BuildConfig`, `CLAUDE.md` §6, el contrato, `INTEGRACION_CANALES.md` y el
proyecto del servicio de canales.

Y en `CLAUDE.md` §4 regla 6 queda escrito que **la etiqueta puede mentir**: la
preferencia por idioma es un valor por defecto, nunca una imposición, y la
elección del abonado manda para el resto de la sintonía.

**Validado por Edgar el 02-oct:** «se ven bien, igual que antes». Los seis
canales sin regresión visible y sin penalización de zapeo apreciable.

**Estado:** cerrada.

### [M] `audioDefault` se aplica — y de paso, `mono.m3u8` oculta las otras pistas — 2026-10-02 → **cerrada**

Modo A. Detrás del interruptor «Idioma de audio del config.json» del menú, **de
fábrica apagado**, que es el comportamiento anterior.

#### No se delega en Media3, y la razón es medible

Lo obvio era `setPreferredAudioLanguages("spa")` y dejar que Media3 case. **No
habría funcionado donde más falta hace:** `estrellashd` y `estrellassd` etiquetan
el español como `esl`, que no es un código ISO. Media3 no lo casa con `spa` y la
preferencia se quedaría muda justo en los canales donde el dato existe.

La normalización es nuestra (`LanguageNormalizer`, que acepta `spa esp esl es
spanish castellano`), así que la comparación también. Verificado:

```
tracks.crudo … audio[esl/mp4a-latm*]
audio.pistas cuantas=1 idiomas=[spa]
audio.porDefectoYaActivo canal=estrellashd idioma=spa
```

La pista cruda es `esl`, se reconoce como `spa` y **no se conmuta nada**, que es
lo correcto. Con el emparejamiento de Media3 esto habría fallado en silencio.

#### Y conmuta de verdad

Con `discoveryhd` pidiendo `eng`:

```
audio.pistas cuantas=3 idiomas=[spa, spa, eng]
audio.porDefectoAplicado canal=discoveryhd pedido=eng antes=spa
tracks.crudo … audio[es] | audio[es] | audio[en*]     ← el asterisco se movió
```

#### Dos defectos de mi propio diseño, encontrados al probar

**Me rendía demasiado pronto.** Marcaba «resuelto» aunque la pista pedida no
estuviera, así que si el segundo audio llegaba un segundo después —y en un canal
de cine **aparece y desaparece con el programa**, medido el 01-oct— ya no se
volvía a intentar. Ahora se reintenta en cada cambio de pistas; lo que se da una
sola vez es el aviso.

**Y podía pelearse con el abonado.** Si alguien se pasaba a inglés a mano y el
canal cambiaba de pistas, se lo devolvíamos a español. Ahora `selectAudioTrack`
cierra la puerta: quien elige, manda.

---

### `mono.m3u8` solo expone **una** pista de audio a Media3 — 2026-10-02

Esto salió al intentar validar lo anterior, y es más grande.

**El segmento tiene dos PIDs de audio.** Medido sobre un segmento descargado de
`discoveryhd`:

```
id=0xdd  aac  TAG:language=spa
id=0xde  aac  TAG:language=eng
id=0xd3  h264
```

**Y la app ve una sola pista**, consistentemente, durante 50 s de observación:
`audio.pistas cuantas=1 idiomas=[spa]`. No es el audio intermitente del 01-oct:
el stream las tiene **ahora** y ffprobe las ve.

**El mismo canal por `index.m3u8` las ve todas:**

| endpoint | lo que ve la app |
|---|---|
| `mono.m3u8` | `cuantas=1 idiomas=[spa]` |
| `index.m3u8` | `cuantas=3 idiomas=[spa, spa, eng]` |

La diferencia está en cómo se declaran: `index.m3u8` las publica como
`EXT-X-MEDIA` separadas, con su propia URI, y Media3 las trata como renditions.
En `mono.m3u8` van multiplexadas en el mismo TS y el extractor solo expone una.

**Corrige la entrada del 01-oct.** Aquella decía «`mono.m3u8` sí entrega las dos
pistas» con una tabla que daba `spa, spa, eng` en ambas columnas. Esa columna
estaba mal: `spa, spa, eng` es exactamente lo que da `index.m3u8` hoy, y
`mono.m3u8` da una. El endpoint nunca se comparó bien.

**Afecta a una decisión cerrada de `CLAUDE.md` §6**, que fija `mono.m3u8`
«media playlist directo, no el master». El motivo era simplicidad y evitar ABR;
el costo, que se desconoció, es **quedarse sin el segundo audio en HBO y
Discovery**, que es una función de producto.

**Usar `index.m3u8` no reintroduce ABR:** el master de estos canales declara un
solo `EXT-X-STREAM-INF`, o sea una sola calidad. Lo medido el 01-oct da ~180 ms
más de primer fotograma y una conexión más.

**No se cambia nada sin Edgar.** Es §6 y es Modo A. Pendiente #34.

**Estado:** abierta — falta la validación en pantalla.

### [B] El contrato crece: aviso, canal por defecto, alias, no disponible — 2026-10-02

Cinco campos nuevos salidos de pensar qué más tiene sentido que gestione el
servicio del site. Todos **opcionales**, y por eso con pruebas: un campo
opcional mal interpretado no se ve —el documento se acepta igual y la función
sencillamente no ocurre—.

| Campo | Dónde | Estado |
|---|---|---|
| `message` | raíz | se lee y caduca solo; no se dibuja |
| `defaultChannel` | raíz | se lee; ningún camino lo usa todavía |
| `unavailable` + `unavailableMessage` | canal | **implementado** |
| `aliases` | canal | se lee; no hay búsqueda |
| `rating`, `backupUrl` | canal | se leen; sin comportamiento por diseño |

#### Lo único con comportamiento completo: el canal no disponible

**Hay dos formas de que un canal no se vea y no son lo mismo.** No publicarlo
—el servicio no lo emite— es lo correcto mientras se da de alta o cuando se
retira. Publicarlo como no disponible lo deja en la guía, con su número y su
sitio, y al sintonizarlo enseña el motivo.

La segunda existe porque **un canal que desaparece genera una llamada a soporte
y uno que explica no**. Si alguien ve el 207 todos los días y un martes no está,
llama.

Se comprueba **antes** de construir plan ni motor: no tiene sentido abrir un
decodificador para nada. Verificado en la caja:

```
canal.noDisponible canal=mileniosd motivo=Fuera de servicio por mantenimiento del headend
```

Y en pantalla, el nombre del canal con el motivo debajo.

#### El aviso del operador lleva fecha, y esa es la parte importante

`until` existe porque el fallo previsible de un aviso no es el texto: es **el
aviso que nadie quitó**. Un mantenimiento de hace tres meses sigue en pantalla
porque quien lo puso se olvidó. Con fecha se retira solo.

Y una fecha ilegible **no tira el aviso**: se trata como sin caducidad y se
registra. Perder el aviso es peor que enseñarlo de más.

#### Lo que no se adoptó, y por qué

**Paquetes** (básico, premium). La v1 no tiene autenticación de abonado, así que
la app no puede saber quién es quién: servir lineups distintos es imposible hoy,
no difícil. Decisión de Edgar.

`rating` y `backupUrl` sí entraron **aunque no hagan nada**: el sitio natural de
ese dato es el `config.json`, y meterlos después obligaría a volver a pasar por
todos los sites. Conmutar de fuente además exige motor y validación en pantalla.

#### Un error mío en las pruebas

Escribí a mano el epoch de `2026-10-08T04:00:00Z` y me equivoqué en cuatro
horas. La prueba falló, el parser tenía razón. Ahora la prueba lo **calcula**:
un epoch a ojo acaba comprobando mi aritmética en vez del código.

**Estado:** cerrada.

### [B] Tres huecos cerrados: logo, límite de tamaño y la LiveTV vieja — 2026-10-02

Los tres salieron de escribir el contrato y mirar el código en vez de fiarme de
lo que recordaba.

#### #28 — El logo se dibuja, con respaldo de verdad

`logoUrl` se interpretaba y se tiraba. Ahora se dibuja, en
`app/.../ui/livetv/LogoDeCanal.kt`.

**Las iniciales no se pintan detrás de la imagen**, que era la solución fácil:
un logo con transparencia las dejaría asomar y se leería como suciedad. Se
pintan solo cuando no hay logo **o cuando el logo no cargó**, y para saber lo
segundo hace falta el estado de carga — por eso usa Coil directamente en vez del
`AsyncImage` común de la app, que no lo expone.

El estado de fallo va atado a la URL: al zapear, un canal sin logo no hereda el
fallo del anterior ni uno con logo se queda con las iniciales del que falló.

Probado con los tres casos, no solo el bueno:

| Canal | `logoUrl` | Resultado |
|---|---|---|
| Estrellas HD | PNG real con transparencia | la imagen, sin iniciales asomando |
| Estrellas SD | ausente | `EST` |
| Béisbol | URL rota a propósito | `BÉI` |

#### #30 — El límite de 2 MB ahora es un límite

Se comprobaba contra la **longitud declarada**, así que una respuesta troceada
se lo saltaba y se leía entera en memoria en una caja de 2 GB. Ahora la lectura
va acotada.

**Falla en vez de truncar.** Un JSON cortado a la mitad no es un JSON más corto:
es basura que el analizador rechazaría igual, pero con un mensaje que no diría la
causa.

Probado con un servidor que responde `Transfer-Encoding: chunked` sin declarar
longitud y manda 3 MB:

```
config.descargaFallida causa=IllegalStateException: el cuerpo supera 2097152 bytes sin declararlo
config.desdeCache canales=6 · catalogo.listo origen=CACHE
```

#### #27 — El inicio ya no consulta la LiveTV de Jellyfin

Eran **dos cosas**, no una. La consulta salía de `helper.loadOnNow()`
(`/LiveTv/Programs/Recommended`), que llena una fila con la programación de la
LiveTV **de Jellyfin** — la sección que reemplazamos. En el Jellyfin de un ISP
sale vacía o falla, y mientras tanto gasta una petición en cada carga del inicio.

Y al mirarlo apareció la otra: la fila de botones ofrecía **cuatro**, y tres de
ellos —grabaciones, programación y series— llevan de vuelta a la sección vieja y
a funciones de DVR que están fuera de alcance (§7). O sea, un camino de regreso
a lo que la regla 5 declara inalcanzable.

Ahora la fila tiene **un** botón, el que lleva a la sección nueva, y la fila de
«en emisión» no se añade. Las ramas del `when` se quedan sin botón que las
dispare pero **no se borran**: el código viejo permanece en el árbol e
inalcanzable, que es justo lo que pide la regla 5.

Medido antes y después: `GET /LiveTv/Programs/Recommended` pasa de dispararse en
cada carga del inicio a **cero apariciones**.

**Esto añade `HomeRowsFragment.kt` a la lista de enganches** de la verificación
(a). Se justifica por §4 regla 5 y §7: la sección vieja no debe ser alcanzable y
el DVR está fuera de alcance. El camino de VOD sigue intacto.

#### Lo que se vio de paso y no se tocó

**La fila de inicio solo aparece si el usuario de Jellyfin tiene
`enableLiveTvAccess`.** Es un permiso del Jellyfin del ISP que no tiene nada que
ver con nuestros canales: en un Jellyfin sin LiveTV configurada puede estar
apagado y entonces la fila no sale. **La barra principal no está condicionada**,
así que el camino bueno siempre funciona. Pendiente #31.

**Estado:** cerrada.

### Tres proyectos en sintonía, y el mecanismo para que siga pasando — 2026-10-02

Al montar el autorizador quedaron tres repositorios que dependen de un contrato
que vive en uno de ellos. Eso se desincroniza solo si no se diseña para no
hacerlo.

**Los contratos los escribe este proyecto**, porque es quien decide qué sabe
leer. Los otros dos llevan una **copia** con el commit del que salió y el comando
para comprobar si se quedaron atrás:

```bash
git -C /home/proyectos/jellyfin-livetv-v1 log --oneline -1 -- CONFIG_SCHEMA.md
```

**Y la regla que lo sostiene, en `CLAUDE.md` §1:** si cambia un contrato, o
cambia el comportamiento que describen los `INTEGRACION_*.md` —tiempos de espera,
escalera de respaldo, qué se descarta, qué se mide— se actualiza el documento de
integración **en el mismo commit**. Un documento de integración desfasado es peor
que no tenerlo: se cree.

#### Por qué los contratos no bastaban

`CONFIG_SCHEMA.md` dice **qué** emitir. No dice que la app espera 5 s y 10 s y no
reintenta —así que generar el `config.json` a demanda es mala idea—, ni que un
canal descartado **no se ve en pantalla**, solo en el log, ni que una lista vieja
gana a ninguna, ni que `logoUrl` y `audioDefault` se leen y no se usan todavía.

Eso es lo que llevan los dos documentos nuevos, uno por consumidor:

- `INTEGRACION_CANALES.md` — cuándo pregunta, la escalera de respaldo, qué se
  descarta en silencio y qué tira el documento entero, qué mide la app y prefiere
  sobre lo declarado, lo que no va a hacer nunca, y el procedimiento completo
  para probar contra una caja con las líneas de log que son el veredicto.
- `INTEGRACION_REGISTRO.md` — lo mismo para el autorizador, con un apartado
  dedicado a la normalización del host, que es donde se rompe esta integración:
  falla **para unos clientes y no para otros**, que es el síntoma más caro de
  diagnosticar. Las doce pruebas de `ServiceUrlTest` son su especificación
  ejecutable y se piden como pruebas del otro lado.

#### Un cabo que el autorizador no puede resolver solo

**Su dirección va compilada en la APK.** La app tiene que saber a quién preguntar
antes de preguntar nada, así que no puede venir del registro. Cambiarla después
del primer despliegue exige una versión para todos los ISPs a la vez. Quedó como
hallazgo abierto en ese proyecto: elegir el dominio antes de producción, y uno
que no ate a un proveedor.

**Estado:** cerrada. Sin tocar código.

### El registro de sites: lo que compra no es lo que parece — 2026-10-02

Edgar propuso un autorizador en la nube: la APK pregunta si el host que escribió
el abonado pertenece a un ISP con contrato, y el registro le devuelve además
dónde está su servicio de canales y su marca.

**El argumento bueno no era el control de acceso.** Lo que de verdad compra es
**matar la convención del puerto**. Hoy la APK encuentra el servicio de canales
cambiando el puerto por una constante compilada, y eso obligó a escribir «fíjalo
antes del primer despliegue o tocas todos los sites a la vez que la app». Con
registro, cada site dice dónde está el suyo y cambiarlo es editar una fila.

| | Sin registro | Con registro |
|---|---|---|
| Dar de alta un ISP | instalarle el servicio | **+ una fila** |
| Quitarle el acceso | ir a su site | una fila |
| Mover el servicio de canales | imposible sin publicar versión | una fila |

**Y una corrección a mí mismo.** El 02-oct escribí que el registro central de
marcas «sobraba» porque el site sirve la suya. Sobraba *para marcar*. No para
autorizar ni para ligar, que son otra cosa, y esos dos usos lo justifican solos.

#### Lo que no es, escrito para que nadie se lleve un susto

**No es un candado técnico.** Este fork es GPL-2.0: el código es público por
obligación, la comprobación se ve a simple vista, y una APK de Play se decompila
en minutos. Es un **interruptor operativo sobre gente que coopera** —un ISP con
contrato al que se deja de autorizar queda fuera sin visitar su site— y para eso
basta. Lo que no hará es impedir que alguien decidido la use sin pagar; para eso
el control tendría que estar en el acceso al contenido, que es autenticación de
abonado y está fuera de alcance.

Queda escrito en `REGISTRY_SCHEMA.md` §1 con esas palabras, porque un documento
que lo presente como seguridad invita a construir sobre él cosas que no aguanta.

#### Las tres reglas que salieron de preguntarse qué pasa cuando falla

Un autorizador mal diseñado es **un punto único de fallo entre nuestro servidor y
la televisión de todos los abonados de todos los ISPs a la vez**.

1. **La autorización caduca y mientras tanto no se vuelve a preguntar.** En
   semanas, no en horas, decidido por Edgar. El daño de cortar de más es mucho
   peor que el de cortar tarde.
2. **Sin respuesta y vigente, se entra.** Hay despliegues donde la caja llega a
   la red del ISP pero no a internet.
3. **La puerta cubre solo la sección de canales.** Bloquear el login de Jellyfin
   bloquearía también el VOD que se sirve con Katalog, y convertiría un fallo del
   registro en un ISP entero sin nada.

Más un periodo de gracia cuando caduca y el registro no contesta: cortarle a un
cliente que paga por un problema de red propio es peor que tardar en cortarle a
uno que no paga.

**`until` es obligatorio en la respuesta.** Una autorización sin caducidad es
eterna, y bastaría un fallo del registro para dejar una caja autorizada para
siempre sin forma de retirarlo.

#### Decidido sin preguntar, por si alguien discrepa

- **La puerta solo cubre TV en vivo.** Se propuso, Edgar no objetó y se escribió
  así. Es reversible.
- **Cajas que nunca alcanzan internet:** no se construye hasta que el escenario
  sea real, pero el diseño no lo impide —la autorización viajaría firmada dentro
  del `config.json` del site—. Queda escrito para que nadie cierre esa puerta sin
  darse cuenta.

#### De paso, una trampa para el otro proyecto

Al confirmar Edgar que Flussonic puede estar en otra IP: en la APK no hay nada
que hacer —las URLs viajan en el `config.json` y el HTTP en claro ya está
permitido—, pero el generador del site puede leer la API de Flussonic por una
dirección interna y **emitir esa misma dirección**. Aquí se vería bien y en la
sala del abonado no cargaría ningún canal. Anotado como regla 9 y como hallazgo
en `/home/proyectos/servidor-canales`.

**Estado:** cerrada. Propuesta en `REGISTRY_SCHEMA.md`, `CLAUDE.md` §1/§6/§8 y
`LIVETV_PLAN.md` B9. Sin tocar código.

### El contrato del `config.json`, escrito — 2026-10-02

El servicio de canales de cada site es un desarrollo aparte, así que la frontera
entre los dos proyectos tenía que dejar de estar en mi cabeza. `CONFIG_SCHEMA.md`
documenta cada campo: tipo, si es obligatorio, qué hace la app con él y **qué
pasa si falta**.

**Tres estados por campo, y la distinción importa:** *implementado* (la app lo
lee y lo usa), *interpretado* (el parser lo lee y nadie lo consume todavía) y
*acordado* (decidido en `CLAUDE.md`, aún sin parser). Un servicio que emita solo
lo implementado funciona completo; lo demás se puede emitir desde ya porque la
app ignora lo que no entiende.

**Escribirlo destapó tres cosas que iba a documentar mal**, y todas por asumir
en vez de mirar:

- **`logoUrl` se interpreta y no se dibuja.** La barra y la guía enseñan siempre
  iniciales. Pendiente #28.
- **`audioDefault` se interpreta y no se aplica.** El `config.json` puede decir
  qué idioma arranca y la app lo ignora; elige la que elija Media3. La
  normalización de idioma y la selección por identidad ya existen: falta
  aplicarla al preparar. Pendiente #29.
- **La insignia HD no es lo que creía.** No sale solo de la medición: es
  `channel.hd || videoHeight >= 720`. La combinación es mejor que cualquiera de
  las dos sueltas, pero no era lo que estaba a punto de escribir.

Y dos límites que el código no cumple como parecía:

- **El tope de 2 MB solo mira la longitud declarada.** Una respuesta troceada se
  lo salta. Pendiente #30.
- **El `Content-Type` no se comprueba.** Se interpreta el cuerpo venga como
  venga. Queda como recomendación al que escriba el servicio, no como requisito.

**Las cinco cosas que más fácil se hacen mal** cierran el documento, y la
primera es comprobar que el audio es AAC antes de publicar un canal: es la
defensa más barata contra la avería que no se ve.

**Estado:** cerrada. Sin tocar código.

### [B6] El audio que no llegó normalizado se dice, no se adivina — 2026-10-02

Primera defensa de las tres que pide `CLAUDE.md` §2 desde que el AAC dejó de
estar garantizado. La que vive en la app.

**Existe por cómo falla, no por cómo suena.** La caja de pruebas decodifica
`audio/mpeg` y `audio/ac3` por hardware, así que un canal mal normalizado se oye
perfecto aquí y es silencio en una caja barata. Sin esto, el síntoma que llega
es «un abonado no tiene sonido» y hay que ir al site a buscarlo.

**El aviso dice si esta caja puede decodificarlo**, que es lo que separa dos
problemas distintos: `audio.noNormalizado` en WARN cuando suena pero solo
porque esta caja trae el decoder, y `audio.sinDecoder` en ERROR cuando está
mudo aquí y ahora. El segundo entra en el volcado automático porque es una
visita al site, no una curiosidad.

Se da **una vez por sintonía**, no por evento de pistas, o un canal con audio
intermitente llenaría el log.

#### Probado fabricando el fallo

Los seis canales del lineup son AAC, así que el aviso no se dispara solo. Se
construyó un canal mal normalizado —`beisbol` con el vídeo copiado y el audio
recodificado a MP2— servido desde un servidor de prueba, con el `config.json`
**declarando `aac`**, que es justo la mentira que se quiere cazar:

```
tracks.crudo  audio[es/mpeg-L2!nosoportada*]
WARN audio.noNormalizado canal=mp2-sin-normalizar declarado=aac
     observado=audio/mpeg-L2 modelo=4K Google TV Box puedeDecodificar=true
decoder.audio name=OMX.amlogic.audio.decoder.mp2
```

Y con un canal real, ninguna marca: `audio.normalizado codec=audio/mp4a-latm`.

**La rama `audio.sinDecoder` no se probó en la caja**: no hay un códec de audio
válido en MPEG-TS que esta Skyworth no sepa decodificar. Difiere en un booleano
que sale de `DeviceCapabilities.decodersFor`.

#### También en pantalla, porque el nombre del decoder no basta

El overlay resumía `OMX.amlogic.audio.decoder.mp2` como `a:amlogic.audio` y
perdía justo el códec. Ahora escribe el códec **solo cuando no es AAC**:

```
mp2-sin-normalizar  v:amlogic.avc  a:amlogic.audio ⚠MPEG-L2  1280x720→16:9
estrellashd         v:amlogic.avc  a:android.aac             1440x1080→16:9
```

Cuando todo está bien no gasta sitio; cuando el site está mal, el dato está en
pantalla sin pedir el log.

#### Un filo del commit anterior, encontrado al probar

La caché se indexa por servidor de Jellyfin, pero el override del menú cambia
la **fuente** sin cambiar el servidor: apuntar la caja a un servidor de pruebas
guardaba esa lista en la caché del site real, y al quitar el override la caja
se quedaba con el lineup equivocado. Ahora el override usa su propia clave.
Era un footgun de técnico, no de producción, pero de los que se descubren tarde.

**Estado:** cerrada.

### [B1] La URL de canales se deriva del host de Jellyfin — 2026-10-02

Primer paso real de la arquitectura por site. Hasta hoy la URL venía de
`BuildConfig.LIVETV_CONFIG_URL`, que está **vacía**: la caja llevaba días
viviendo de una caché que no podía refrescar, y por eso estuvo horas con
tunneled apagado sin que nadie lo notara.

**La convención es el puerto, no una ruta.** Un puerto solo lo ocupa un
proceso, así que el servicio de canales no puede escuchar en el de Jellyfin. Se
eligió el puerto propio sobre una ruta tras proxy porque funciona haya nginx o
no, y montar proxy en cada site es trabajo que no hace falta. Queda en
`LiveTuning.CHANNEL_SERVICE_PORT = 8097`.

**Lo que se descarta de la dirección y por qué.** Ruta, consulta, ancla y
credenciales: Jellyfin puede estar en `https://tv.isp.mx/jellyfin` y el
servicio sigue en `https://tv.isp.mx:8097`, misma máquina y otro proceso. El
esquema **se conserva** —asumir `http` mataría la sección en un site con TLS, y
asumir `https` en todos los demás— y una dirección sin esquema se rechaza en vez
de adivinarse.

Doce pruebas sobre `ServiceUrl`, que existen por cómo falla esto: un error aquí
no se ve, porque la app cae a la caché o a la lista de arranque y **parece que
funciona**, enseñando los canales de prueba en vez del lineup del ISP.

**La caché pasa a ser por servidor**, `config-<uuid del servidor>.json`. Con la
URL derivada, una caja que cambie de site heredaría la lista anterior: canales
que ya no existen, apuntando a un Flussonic que no es el suyo. La clave es el
identificador del servidor y no su dirección, para que un ISP que cambie de
dominio no pierda su lista.

**Override desde el menú** (`configUrlOverride`) para apuntar una caja a un
servidor de pruebas sin tocar su Jellyfin. **Degrada**, a propósito: una caja
mirando otro lineup no mide lo que parece.

**Verificado en la caja, los tres caminos:**

```
# derivado, sin servicio levantado → respaldo
catalogo.destino url=http://‹site›:8097/config.json procedencia=derivada de Jellyfin
config.descargaFallida … ConnectException
catalogo.desdeArranque canales=6

# override a un servidor de prueba → red
catalogo.destino url=http://‹otro site›:8097/config.json procedencia=menú
config.desdeRed canales=6 · catalogo.listo origen=RED grupos=4
engine.prepare … degradacion=config=manual

# derivado otra vez, ya con caché del site → caché
config.desdeCache canales=6 antiguedadHoras=0 · catalogo.listo origen=CACHE
```

Y el archivo en disco: `config-6c4a5bb5-b704-4a82-b1d0-54b3ab58aaca.json`.

**Pendiente menor:** cada servidor que una caja vea deja su archivo de caché
(2.6 KB). Acotado y sin consecuencia en producción —una caja ve un site— pero
una caja de pruebas los acumula.

**Visto de paso, sin tocar:** el inicio sigue pidiendo
`/LiveTv/Programs/Recommended` al Jellyfin, o sea la sección LiveTV **vieja**
del upstream sigue consultándose aunque sea inalcanzable (regla §4.5). No es
regresión de este bloque. Pendiente #27.

**Estado:** cerrada.

### Un servidor por site: la arquitectura cambia de forma — 2026-10-02

Hasta hoy los documentos describían **un** servidor de configuración, nuestro y
central, y una APK por ISP vía `productFlavors`. Edgar aclaró la topología real
y es otra:

```
EN EL SITE DE CADA ISP
  Satélite → Astra → Flussonic        ← headend propio del ISP
  Jellyfin                            ← VOD, lo alimentamos con Katalog
  Servidor de canales + EPG           ← lista, marca y guía
                 ↑ LAN
         APK (una sola, ficha nuestra en Play)
```

**Katalog no toca la app.** Lleva el VOD al Jellyfin local; la app solo ve
Jellyfin. Al lado se añade el servidor de canales para que la misma APK tenga
VOD y TV en vivo.

#### Lo que esto simplifica

**Los flavors desaparecen.** Los ISPs no quieren ficha propia —puede ser la
nuestra— así que una APK, una firma, una revisión de Google, un despliegue. El
precio aceptado: somos el editor de registro, y las reseñas, el soporte y
cualquier aviso de política caen sobre nosotros; y una APK mala rompe a todos a
la vez, lo que obliga a usar de verdad el despliegue por fases de Play.

**El registro central de marcas sobra.** Llegué a proponer un mapa
host → marca servido por nosotros. Con el servidor de canales en el site, la
marca sale de ahí junto con la lista: nada que mantener, nada que actualizar
cuando un ISP cambie de dominio. Dar de alta un proveedor es instalarle el
servidor.

**El huevo y la gallina se resuelve solo.** El abonado ya escribe la dirección
de Jellyfin; el servidor de canales se deriva de ese host. Cero configuración
añadida.

**El muro de la EPG cambia de lado.** B8 estaba parada en «aún no hay EPG
generado», que era producirla desde el EIT de Astra. Eso pasa a ser trabajo del
headend y de la tubería, igual que Katalog con el VOD. Lo que queda en la app
—bajar, interpretar, cachear, pintar actual y siguiente— es trabajo normal.

#### Lo que esto rompe, y es lo serio

**El AAC deja de ser una garantía.** `CLAUDE.md` §2 permite una sola excepción
—normalizar el audio a AAC en Flussonic— y §6 cuelga de ella la decisión de no
llevar decoders de MP2, MP3 ni AC-3. Eso valía con **un** headend nuestro. Con
uno por ISP es un requisito de despliegue, y se cumple donde lo configuremos
bien.

**Falla en silencio y caro.** Medido en la caja de pruebas:

```
audio/mp4a-latm  audio/mpeg  audio/ac3  audio/eac3  audio/vnd.dts …
```

La Skyworth decodifica MP2 y AC-3 por hardware. Un canal mal normalizado **se
oye perfecto aquí** y es silencio en una caja barata. Nadie se entera hasta que
llama un abonado de un site al que hay que ir — justo lo que advierte §9 sobre
desarrollar contra la mejor caja posible.

Tres defensas, las tres adoptadas: el generador del `config.json` no publica un
canal que no sea AAC; la app registra el códec recibido y avisa cuando no lo
es; y la guía de Flussonic pasa a ser el manual de despliegue de cada site. Lo
que **no** se hace es reintroducir decoders: la salida es arreglar el site, no
cargar en ~120 cajas el peso de un headend mal configurado.

**Los `deviceOverrides` no son del ISP.** «Este modelo no soporta tunneled» se
gana una vez mirando una pantalla y vale para todos. En el archivo de cada site
habría que copiarlo a N sitios a mano, y el día que se salte uno ese ISP
arranca sin imagen en un modelo que ya sabíamos que fallaba. La salida es
**generar** el archivo, no editarlo: la herramienta que lee la API de Flussonic
inyecta nuestra tabla de modelos al generarlo.

**El esquema tiene que sobrevivir a sus propios servidores.** La APK se
actualiza para todos a la vez por Play; los servidores, site por site. Una APK
nueva convivirá con servidores viejos durante meses. Y el cache hay que
indexarlo por servidor: hoy es un solo `files/livetv/config.json` y una caja
que cambie de servidor hereda la lista de la anterior.

**`CHANNELS.md` cambia de significado**: pasa de «los canales» a «el lineup de
referencia». Los de producción serán otros y nadie los habrá medido. Es
exactamente para lo que se escribió la cascada de M3, un día antes de saber que
hacía falta también para esto.

#### Una corrección

Dije que dónde vive Flussonic era «la pregunta que decide el resto». Exageré:
para el diseño de la APK da igual, la lista trae las URLs que traiga. Donde sí
importaba era en si lo medido valía, porque todo este repositorio está medido
contra una LAN. Con un headend por ISP, **es LAN** y las cifras valen.

#### Una APK o N: la decisión, y por qué esta

Edgar dudó entre una APK para todos y una por ISP. La duda venía de tratar como
una sola pregunta lo que son dos: **cuántas fichas de Play** y **cuántos
códigos fuente**. Se pueden tener N fichas desde un solo código — para eso
existen los `productFlavors`.

**N códigos fuente queda descartado y no se re-discute.** Todo §4 existe para
que los rebases contra upstream sean triviales; con forks divergentes, cada
arreglo del motor —como el de la constante del extractor de este mismo día— hay
que aplicarlo N veces, y a la tercera ya no son iguales.

Entre una ficha y N, decidió la **asimetría**, no el costo:

- Empezar con una y que un ISP exija la suya: se añade un flavor flaco
  —`applicationId`, nombre, icono, servidor por defecto— en un día, y la marca
  dinámica sigue funcionando dentro.
- Empezar con N y que nadie las necesitara: meses de N envíos a la tienda por
  cada versión, y consolidar exige migrar abonados entre `applicationId`, que
  **Play no permite**. Hay que reinstalar.

Las dos arquitecturas conviven. Una se amplía barato y la otra no se deshace.

**`vodEnabled` se retiró de las ranuras de marca:** siempre va a haber VOD.
Queda `VOD_ENABLED` en `build.gradle.kts`, a limpiar cuando se toque código.

**Y se añadieron los contenedores genéricos** (§6). Buena parte de lo que un ISP
querrá añadir no es comportamiento sino texto que se muestra; con una lista de
pares etiqueta/valor que la app pinta sin saber qué son, eso deja de costar una
versión. Hay que definirlos ahora: después, los primeros datos extra ya se
habrán pagado.

**Estado:** propuesta escrita en `CLAUDE.md` §1, §2, §6 y §8,
`LIVETV_PLAN.md` B4, B5, B6 y B8, y `CHANNELS.md`. Revisada y aceptada por
Edgar. Sin tocar código.

### [M3] La cascada decide el plan por canal y por caja — 2026-10-02

Hasta hoy el reproductor llevaba esto cableado:

```kotlin
reason = "M0: plan fijo, sin cascada"
```

Media3, hardware, sin desentrelazar, para todo. Funcionaba porque la caja de
pruebas es el mejor caso posible —trae MPEG-2 por hardware— y nunca hizo falta
el segundo paso. En la ZTE puede no haberlo.

**Tres fuentes en el orden de `CLAUDE.md` §6, y el servidor no manda sobre la
realidad.** Una orden de usar libVLC donde no está compilado se registra y se
ignora; obedecerla a ciegas convertiría una errata en el `config.json` en un
canal muerto en miles de casas. `enginesAllowed` es filtro duro: un motor fuera
de esa lista no se elige **nunca**, ni como último recurso, ni aunque lo pida
el servidor.

**El plan es ahora el único lugar donde se decide.** Los flags del extractor
los trae él, no los recalcula el motor; y el selector de códecs obedece
`plan.videoPath` en vez de volver a mirar el menú por su cuenta. Daban la misma
respuesta, pero con dos sitios decidiendo lo mismo basta un descuido para que
el log diga una cosa y la caja haga otra.

**Probado contra cajas que no tenemos.** Diecinueve pruebas con capacidades
sintéticas: sin MPEG-2, sin nada, con libVLC y sin él. Probar la cascada contra
la Skyworth no ejercita nada, porque resuelve los seis canales en el primer
paso.

**Medido en la caja, los seis canales:**

```
plan.construido canal=estrellashd  motor=media3 video=HW deint=NONE   motivo=hw para video/avc
plan.construido canal=beisbol      motor=media3 video=HW deint=NONE   motivo=hw para video/avc
plan.construido canal=discoveryhd  motor=media3 video=HW deint=VPU    motivo=hw para video/avc
plan.construido canal=hbohd        motor=media3 video=HW deint=NONE   motivo=hw para video/avc
plan.construido canal=mileniosd    motor=media3 video=HW deint=NONE   motivo=hw para video/avc
plan.construido canal=estrellassd  motor=media3 video=HW deint=NONE   motivo=hw para video/mpeg2
```

Idéntico al plan fijo. Lo único que cambia en esta caja es que el motivo dice
la verdad. Edgar los vio los seis y los declaró bien.

**Un canal sin camino de decodificación ya no es pantalla negra:** sale su
nombre y la razón por la que no se puede reproducir.

**§4.6, el códec declarado es una pista y el stream es la verdad.** Si lo
observado desmiente al `config.json`, el plan se rehace. Solo se vuelve a
preparar si el camino cambia de verdad: un códec distinto que lleva al mismo
sitio no justifica cortarle dos segundos al abonado. Se registra siempre,
coincida o no, porque «no hubo discrepancia» y «nunca se llegó a comprobar» se
veían igual en el log y son cosas distintas cuando un canal no arranca.

```
plan.codecObservado canal=estrellashd declarado=h264 observado=video/avc
```

#### El fallo que esto destapó, y era mío

Al mover los flags del extractor al plan copié las constantes a mano:

```kotlin
const val FLAG_ALLOW_NON_IDR_KEYFRAMES = 1 shl 2   // mal
```

El valor real es `1`. **`1 shl 2` es `FLAG_IGNORE_H264_STREAM`.** Como ese flag
viene activo de fábrica, le estaba diciendo al extractor que descartara el
vídeo de los cinco canales H.264: audio perfecto, pantalla negra. MPEG-2 se
salvó por ser otro códec, y eso fue lo que lo delató —el único canal con pista
de vídeo en el log era justo el raro—. Los subtítulos CEA-608 habían
desaparecido con él sin que nadie lo notara.

Nació y murió dentro de la misma sesión: no llegó a ningún commit ni a ninguna
APK de Edgar. **Las constantes ahora se importan de Media3.** No hay ninguna
razón para copiarlas: el módulo ya depende del extractor.

Verificado después:

```
tracks.crudo grupos=4  video[?/avc*] | audio[esl/mp4a-latm*] | texto[?/cea-608] | t5
decoder.video OMX.amlogic.avc.decoder.awesome2 initMs=67
```

#### Dos hallazgos de paso

**El cache de la caja llevaba un `deviceOverrides` de pruebas con
`"tunneling": false`**, del servidor temporal del 30-sep. Con `CONFIG_URL`
vacía la app no puede refrescarlo nunca, así que la caja llevaba horas
reproduciendo con tunneled apagado, contra la política del 01-oct. Sustituido
por el `config.json` del repo; arranca con `tunneled=true` y `degradacion=de
fábrica`. **Mientras no haya un `CONFIG_URL` real, el cache es un estado
congelado que nadie va a notar.**

**`engine.attach` se llama ~2 veces por segundo** mientras reproduce (206 veces
en 115 s). El bloque `update` del `AndroidView` corre en cada recomposición y
las estadísticas recomponen cada medio segundo. Es anterior a esta fase y no se
tocó —es render, o sea Modo A, y §3 prohíbe arreglar dos cosas de motor en el
mismo commit—. Inunda el log y rota el buffer de logcat en menos de un minuto,
lo que estorba para diagnosticar. Pendiente #25.

#### La mitad degradada del cierre no se puede probar, y el motivo importa

`LIVETV_PLAN.md` cierra M3 con «los seis canales funcionan en modo normal **y**
en modo degradado»: vetar el MPEG-2 de hardware y ver que `estrellassd` sigue
por el camino de respaldo. **Esa prueba no puede pasar en esta caja**, y al ir
a montarla salió por qué. Decoders de vídeo de la Skyworth:

```
video/avc     OMX.amlogic.avc.decoder.awesome2      (hardware)
video/mpeg2   OMX.amlogic.mpeg2.decoder.awesome2    (hardware)
c2.android.*  hevc, vp8, vp9, mpeg4, h263           (software)
```

**No hay `c2.android.avc.decoder` ni `c2.android.mpeg2.decoder`.** De los dos
códecs que este lineup usa de verdad, la caja no trae ningún decoder de
software. El paso 2 de la cascada —software de plataforma— es **inalcanzable
aquí para H.264 y para MPEG-2**; se salta directo al paso 3.

Dicho de otro modo: **libVLC no es un refinamiento, es el único respaldo que
existe.** Hasta M6, vetar el decoder de hardware de un canal lo deja sin camino
y la cascada lo marca como no reproducible — que es la respuesta correcta y la
que se ve en pantalla, pero no es «funciona en modo degradado».

Conviene no generalizarlo: es una caja, no la regla. La ZTE puede traer los
`c2.android` genéricos. Pero era justo lo que la cascada existía para descubrir,
y lo descubrió el primer día.

**Estado:** cerrada la mitad normal —Edgar vio los seis canales—. La mitad
degradada queda **bloqueada por M6**, no pendiente de prueba. Ver pendiente #26.

### Los ajustes por modelo de caja ya llegan al motor — 2026-10-02

Escribí el analizador de `deviceOverrides` el 30-sep, lo probé con catorce
pruebas, y **nunca lo conecté**. Estaban interpretados y ahí se quedaban. O
sea: la salida de emergencia que le prometí a Edgar —«si una caja no soporta
tunneled, lo excluyo desde el `config.json` sin recompilar»— **no existía**, y
estábamos a punto de probar una caja nueva sin ella.

**Tres capas, y el orden importa: fábrica → servidor → menú local.**

El menú gana porque es la herramienta con la que se depura una caja concreta;
si el servidor pudiera pisarlo, no habría forma de probar nada en campo. Pero
gana **solo si alguien lo tocó**: un valor sin tocar no es una opinión, y por
eso la resolución mira si la clave existe en preferencias, no su valor.

Eso arregla de paso el problema del 01-oct, cuando el nuevo valor de fábrica de
tunneled no entró porque había un `false` guardado: ahora un valor guardado
significa «el menú manda aquí», que es exactamente lo que era.

**Los ajustes se funden campo a campo**, no en bloque: se puede decir «todas
las cajas de este fabricante sin tunneled» y además «y este modelo tampoco con
nonIDR», sin repetir en el segundo lo que ya decía el primero.

**Verificado contra un servidor de configuración real**, levantado para la
prueba y apuntando a la caja de pruebas con `"tunneling": false`:

```
config.interpretada version=1 canales=6 grupos=4 ajustesPorCaja=1
config.desdeRed canales=6
dev.ajustesDelServidor tunneling=false
engine.prepare ... tunneled=false  degradacion=de fábrica
```

El motor obedeció al servidor, y la línea de degradación sigue diciendo «de
fábrica» — que es la semántica correcta: **un ajuste del servidor es
configuración, no una desviación.** Solo el menú local degrada.

**Y por primera vez la lista salió con los datos de verdad**: grupos
«Nacionales», «Películas», «Documentales» y números 101, 102, 103, 201. Hasta
hoy todo lo que se había visto eran los seis canales del `BuildConfig`
numerados del 1 al 6.

**Dos defectos de la lista, corregidos al mirar la captura:** los títulos de
grupo salían en el gris del tema, pensado para el fondo claro de la app, y
sobre el negro de esta sección eran ilegibles; y el número del canal quedaba
cortado por el borde superior de la tarjeta.

### `mono.m3u8` sí entrega las dos pistas de audio — 2026-10-01

Edgar vio dos audios en Flussonic y ninguno en la app, y yo diagnostiqué que el
endpoint `mono.m3u8` solo exponía el primero. **Era falso.** Lo medí leyendo el
log en un momento en que HBO llevaba una sola pista.

**La comparación, con los tres endpoints del mismo canal:**

| | mono.m3u8 | index.m3u8 |
|---|---|---|
| Pistas de audio | `spa, spa, eng` | `spa, spa, eng` |
| Primer fotograma | 2424 y 2457 ms | 2606 ms |
| Conexiones al servidor | 3–4 | 4 |
| Rebuffers en 110 s | 0 y 1 | 0 |

**No hay razón para cambiar de endpoint.** `mono.m3u8` entrega lo mismo, y la
decisión de `CLAUDE.md` §6 se queda como está.

**Lo que de verdad pasa:** el segundo audio **va y viene con el programa**. A
las 17:32 HBO emitía una sola pista; a las 18:08, tres —y las tres aparecen
antes incluso del primer fotograma—. Un canal de cine añade y quita el audio
original según lo que esté dando, y eso explica que Edgar lo viera en el
servidor y no en la app: miraba en momentos distintos.

**Consecuencia para la interfaz, y no es menor:** el control de audio tiene que
poder **aparecer y desaparecer a mitad de canal**. Ya lo hace —se recalcula con
las estadísticas— pero conviene saber que ese es el comportamiento correcto y
no un parpadeo.

**Verificado de punta a punta:** con tres pistas presentes, el control se
habilita y el cambio funciona — `pista.seleccionada que=audio idioma=eng`, sin
cortar el vídeo.

**Y un defecto encontrado de paso:** con siete canales, la fila **no se
desplaza con el gesto táctil** y el séptimo quedaba inalcanzable. Con el mando
debería ir, porque el desplazamiento lo dispara el foco, pero **está sin
comprobar con el control**. Queda anotado.

### Tunneled pasa a ser el valor de fábrica — 2026-10-01

Decisión de Edgar, y **invierte una decisión cerrada de `CLAUDE.md` §6**, que
decía «desactivado por defecto, se activa por override remoto tras validar».
El documento queda actualizado.

**Por qué.** Es lo único medido que elimina los microcortes del cine en H.264,
y hoy se agotaron las alternativas:

| Vía probada hoy | Resultado |
|---|---|
| `targetOffsetMs` a 12000, para que el control de velocidad deje de corregir | **254 de 256 tropiezos siguen midiendo exactamente 333 ms** |
| `FLAG_DETECT_ACCESS_UNITS` (probado el 25-sep) | el fps pasó de 50.40 a 49.85: nada |
| libVLC (medido el 26-sep) | 47.99 contra nuestros 48.07: tampoco |
| Forzar vídeo por software | no se llegó a probar: Edgar cortó, y con razón — su mejor resultado posible era confirmar un diagnóstico, no dar una solución usable |

**Y la causa quedó cerrada con aritmética.** El dato que faltaba lo dio Edgar:
*«el audio no se detiene pero el vídeo sí»*. Eso descarta red, buffer y reloj, y
lo encierra en el camino de vídeo:

```
en 1.585 s de cine hay 38 imágenes
el flujo pide          95 campos  (cadencia 3:2)
el decodificador da    76 campos  (2 fijos por imagen)
faltan                 19 campos = 317 ms   →   medido 333 ms (20 refrescos)
```

El decodificador AVC de Amlogic ignora el `repeat_first_field` y se queda corto
un tercio de segundo cada ciclo; ExoPlayer, que sí respeta los tiempos
correctos, **tiene que esperar**. El reloj lo lleva el audio, y por eso el audio
nunca se detiene.

**Es la misma causa que los 48 fps de `estrellashd`**: un solo defecto del
decodificador, dos síntomas distintos según cómo reaccione el reproductor.

**El modelo es de exclusión, no de inclusión.** Tunneled viene activo en todas
las cajas; los modelos que no deban usarlo se apagan por `deviceOverrides` del
`config.json` con `"tunneling": false`. Edgar asume el riesgo conocido: su
fallo da pantalla negra silenciosa y es la función más dependiente del
fabricante de toda la pila.

**Un detalle operativo que apareció al fijarlo:** un valor de fábrica nuevo
**no pisa una preferencia ya escrita**. La caja tenía `tunneled=false` guardado
de cuando Edgar lo apagó a mano, así que hizo falta restablecer para que el
nuevo defecto entrara. Lo mismo valdrá en campo para cualquier caja donde
alguien haya tocado el menú.

**Verificado con todo de fábrica, sin tocar un interruptor:** `tunneled=true`,
`degradacion=de fábrica`, HBO a 1920x1080→16:9, **0 entregas tardías, 0 frames
perdidos, 0 rebuffers**, primer fotograma en 1813 ms.

### El letrero de «sin señal» ya entra — 2026-10-01

Cierra el pendiente 7, abierto desde el 22 de septiembre, y quita la causa más
probable del congelamiento de anoche.

**Lo que costó el rato fue un detalle de sintaxis que la documentación de
Flussonic no explica.** En `backup vod/archivo.mp4`, el `vod/` **no es una
carpeta**: es el nombre de una ubicación VOD que se declara aparte. La de Edgar
se llama `fallback`, así que la línea correcta era
`backup fallback/h264.mp4`, y cualquier otro prefijo devuelve `enoent`.

De paso, dos diagnósticos míos que la evidencia corrigió:

1. Dije que su configuración «no se estaba aplicando», a partir de que el
   playlist seguía con 12 segmentos y `TARGETDURATION 4`. El `enoent` demostró
   lo contrario: el `backup` estaba aplicado y disparaba al cortar la señal.
   Lo que no había cambiado eran los parámetros de segmentación, que es otra
   cosa.
2. Generé el letrero de MPEG-2 en MPEG-TS porque el contenedor MPEG-PS no
   admite AAC, y su instalación parecía aceptar solo MP4. **MPEG-2 cabe en
   MP4**, verificado con `ffprobe`; el rodeo no hacía falta.

**Lo que esto cambia para el motor.** Con el letrero, el playlist **nunca deja
de avanzar**: cuando la fuente calla, Flussonic publica el letrero y sigue
emitiendo segmentos. El cliente no se descuelga, no sale de la ventana y no
acaba pidiendo segmentos borrados — que es exactamente la cadena que dejó la
imagen muerta siete horas el 30-sep.

**No sustituye al vigilante del motor.** Un corte de WiFi largo deja al cliente
descolgado igual, y ahí el headend no puede hacer nada. Sigue pendiente la
decisión de Edgar sobre si ese vigilante va activo por defecto.

**Lo siguiente que hay que probar, y es corto:** entrar y salir del letrero es
un **cambio de formato a mitad de emisión**. Hay que confirmar que el cliente
sobrevive a la transición en los dos sentidos, porque es justo el tipo de
cambio con el que este decodificador se ha mostrado frágil.

### `tunneled` arregla los microcortes de HBO, y mis instrumentos son ciegos en ese modo — 2026-09-30

Primera observación con el latido de diagnóstico ya instalado, y sirvió para lo
que se construyó.

#### El microcorte de HBO, medido por fin

Edgar miró `hbohd` 59 s de fábrica. El log lo capturó con hora:

```
10:13:18.503  frames.entregaTardia huecoMs=333
10:13:20.091  frames.entregaTardia huecoMs=333
10:13:21.676  frames.entregaTardia huecoMs=333
…21 veces en 31 s
```

**Un fotograma llega 333 ms tarde cada 1.585 s, con regularidad de metrónomo.**
Coincide con lo que Edgar describe desde el 24-sep: «cada 2 segundos se queda
pausado y luego continúa».

Queda descartado todo lo de fuera:

| Sospechoso | Medido |
|---|---|
| Red | buffer 9–13 s, offset clavado en 11.1 s, **0 rebuffers, 0 reintentos**, posición siempre avanzando |
| Frames perdidos | **0** en toda la observación |
| El flujo de origen | cadencia 3:2 de manual: 238 intervalos de 50 ms y 237 de 33 ms, **sin un solo salto de PTS** |
| Fotogramas clave | GOP de 1.168 s contra tropiezos cada 1.585 s: **no coinciden** |

El tropiezo **se fabrica dentro de la caja**, entre el decodificador y la
pantalla. Y encaja con el 27-sep, cuando `hbohd` emitía vídeo entrelazado y
salió limpio (59.86 fps, 3 tardías en 12 s): lo que cambia es el contenido.
Este decodificador AVC maneja mal el telecine de H.264.

#### Y un hallazgo nuevo al sintonizar

Tras el primer fotograma, la imagen se quedó **8.5 s congelada** mientras el
audio y el reloj seguían:

```
10:13:05.757  frames=1   buffer 11.4s  posición avanzando
10:13:07.764  frames=0   buffer 11.9s  posición avanzando
10:13:09.769  frames=0   buffer  9.9s  posición avanzando
10:13:11.778  frames=0   buffer 12.6s  posición avanzando
10:13:13.786  frames=10  ← arranca
```

Pendiente de que Edgar confirme si se ve en pantalla.

#### Tunneled lo arregla — y aquí viene la corrección

Edgar activó tunneled y **los microcortes desaparecieron**. Es la segunda vez
que lo observa; la primera fue el 26-sep, sin instrumento con que medirlo.

**Mi medición no lo corrobora, y no puede.** Los 27 latidos de esa sesión dicen
`frames=0 fps=0.0`: en tunneled el decodificador escribe directo al hardware de
pantalla y ExoPlayer nunca suelta los fotogramas, así que
`setVideoFrameMetadataListener` no dispara. Un contador ciego no cuenta
tropiezos. Los «0 huecos» no prueban nada.

**Y eso invalida el pendiente 23, que yo mismo escribí.** Concluí que tunneled
dejaba `estrellassd` y `estrellashd` «sin un solo fotograma, pantalla negra
silenciosa» a partir de esos mismos dos instrumentos —el contador del overlay y
`SurfaceFlinger --latency`—, **que son ciegos igual**. Edgar miró `estrellassd`
con tunneled activo: **se ve bien**. La pantalla negra no existía.

Es la tercera vez en esta bitácora que una conclusión sale de un instrumento
que no podía ver lo que yo le pedía. Regla que queda escrita: **antes de
afirmar que algo no ocurre, comprobar que el instrumento podría verlo si
ocurriera.**

#### Lo que sí está medido de tunneled

| | Sin tunneled | Con tunneled |
|---|---|---|
| Primer fotograma (zapping) | 1 421 ms | **3 909 ms** |
| Arranque | limpio | `ERROR_CODE_FAILED_RUNTIME_CHECK`, se recupera solo |

El zapping se triplica y no cumple ni el objetivo (2 s) ni el aceptable (3 s).
Pero **3.7 de esos 3.9 s transcurren entre el error y la recuperación**: el
coste puede no ser inherente a tunneled sino a cómo lo pedimos. Va a M5.

### Barrido completo de los seis canales, con fuente y pantalla pareadas — 2026-09-26

Bloque autónomo. `nonIDR=on` y todo lo demás de fábrica. Ritmo medido por
conteo incremental, no por promedio.

| Canal | Decoder | Resolución → aspecto | Ritmo real | Zapping | Rebuffers | Frames perdidos |
|---|---|---|---|---|---|---|
| Estrellas HD | avc | 1440x1080 → **16:9** | 48.09 / 47.66 | 1627 ms | 0 | 0 |
| Béisbol | avc | 1280x720 → 16:9 | 29.95 / 30.00 | 1048 ms | 0 | 0 |
| Discovery HD | avc | 1920x1080 → 16:9 | 59.96 / 59.99 | 1080 ms | 0 | 0 |
| HBO HD | avc | 1920x1080 → 16:9 | 59.86 / 59.86 | 1094 ms | 0 | 0 |
| Estrellas SD | **mpeg2** | 544x480 → **4:3** | 59.94 / 59.92 | 1444 ms | 0 | 0 |
| Milenio SD | avc | 1024x576 → 16:9 | 29.98 / 30.01 | 1033 ms | 0 | 0 |

**Los seis reproducen. Cero rebuffers y cero frames perdidos en los seis**, y
el zapping entre 1.03 y 1.63 s, por debajo del objetivo p50 de 2 s.
`mileniosd` se mide **por primera vez**: lo desbloqueó el arreglo del
desplazamiento de la fila.

Las cadencias salen donde deben: `beisbol` y `mileniosd` (progresivos 29.97)
presentan cada imagen **dos refrescos** —377 y 383 intervalos de 33.4 ms—, y
`discoveryhd`, `hbohd` y `estrellassd` presentan **un refresco** por campo.

#### El decodificador AVC de Amlogic ignora el pulldown de H.264

Medido con fuente y pantalla **en el mismo instante**, que es la única forma
válida: un canal generalista alterna cine y vídeo a lo largo del día.

| Canal | Fuente en ese momento | Pantalla | Desviación |
|---|---|---|---|
| **Estrellas HD** | **cine** 23.35 img/s → 58.29 campos/s | 48.07 | **−17.5 %** |
| Estrellas SD | **cine** 23.99 img/s → 60.02 campos/s | 59.90 | **−0.2 %** |
| HBO HD | entrelazado 29.59 → 59.19 | 59.96 | +1.3 % |
| Discovery HD | entrelazado 29.57 → 59.15 | 59.96 | +1.4 % |

**Los dos canales de cine se comportan al revés, y lo que los separa es el
códec.** `estrellassd` es MPEG-2 y sale perfecto; `estrellashd` es H.264 y sale
a 48 fps, que es exactamente **2 campos por imagen**: el pulldown ignorado.

La explicación encaja con el formato: en MPEG-2 el pulldown viaja en
`repeat_first_field`, un campo de la cabecera de imagen que el decodificador
lee siempre. En H.264 viaja en **SEI `pic_timing` / `pic_struct`**, que es
opcional y este decodificador no honra.

Confirmado en tres mediciones independientes de `estrellashd` con cine al aire:
**48.09, 47.71 y 47.47 fps**, entre −17.5 % y −19.7 % del ideal.

**Consecuencia:** 48 fps contra un panel de 59.94 Hz de modo único produce un
batido de ~1 s. Es lo que Edgar describió como «se ve extraño» en VLC —que mide
**47.99** en el mismo canal—, y afecta igual a los dos motores. **No es un
fallo del cliente ni se arregla en el cliente**: está por debajo de Media3 y de
libVLC, en el decodificador de la caja.

#### Tunneled **no** lo arregla: deja el canal sin imagen

Se probó porque en modo tunneled la cadencia la lleva el hardware de
presentación. Resultado: `estrellashd` con tunneled da **0 fps, ni un solo
fotograma**, igual que `estrellassd`. Son ya **dos canales de dos probados** en
los que tunneled produce pantalla negra silenciosa. Refuerza el pendiente 23 y
lo sube de aviso a prohibición práctica: no puede activarse sin validar canal
por canal en pantalla.

#### Lo que hace falta de Edgar

1. **Visto bueno a `FLAG_ALLOW_NON_IDR_KEYFRAMES` por defecto.** Sin él
   `estrellashd` no arranca; con él no perjudica a ninguno de los seis.
2. **Juzgar el tirón de `estrellashd` con cine al aire.** Es el único defecto
   visual que queda y no tiene arreglo en el cliente. La decisión es si se
   acepta o si el canal se trata en el headend.
3. **Validar con el mando** que la fila llega hasta Milenio SD. La
   automatización entra con un toque y no recorre el mismo camino de foco, así
   que esto no lo puedo comprobar yo.
4. **Comprobar los aspectos**: `estrellashd` a 16:9 y `estrellassd` a 4:3, que
   son los dos anamórficos.

### `estrellashd` también es cine: 23.976 progresivo con 3:2 señalizado — 2026-09-26

Edgar vio el canal «extraño» en VLC y preguntó por qué el ritmo salía
irregular. La respuesta no estaba en el reproductor.

**Primero, un error de método propio.** El ritmo de presentación se venía
midiendo promediando los intervalos de `dumpsys SurfaceFlinger --latency`. Ese
búfer guarda 128 entradas y **conserva restos antiguos**: en una lectura el
intervalo más viejo era de 400 s y crecía 5 s por lectura. La media salía
contaminada. Contando fotogramas **nuevos**, con muestreo más rápido que el
giro del búfer (~2 s a 60 fps), VLC da **47.99 fps sostenidos** en este canal,
no «46–52 irregulares».

Quedan afectadas por el método malo las cifras de `hbohd` de fábrica publicadas
hoy (45.69 / 52.09 / 46.05). Las de `estrellassd` y `beisbol` **no**: su media
salía exactamente 16.7 y 33.4 ms, lo que solo es posible sin valores atípicos.

**Y la causa, medida sobre 12 s del canal en vivo:**

| Dato | Valor |
|---|---|
| Imágenes | 286 en 11.912 s → **24.010 fps** |
| `interlaced_frame` | **0 en las 286** |
| `repeat_pict` | `1,0,1,0,…` sin una sola excepción |
| Campos pedidos | 715 → **60.02 campos/s** |

Es **telecine suave**: 24 imágenes progresivas por segundo con
`repeat_first_field` marcando cuáles duran tres campos. Un reproductor que
ignore ese marcador saca 2 campos por imagen = **48 fps**, y 48 no divide a
59.94: unas imágenes duran un refresco y otras dos, con un batido de ~1 s. Eso
es lo que Edgar está viendo. No es falta de CPU: VLC decodifica por hardware y
consume 1.1 de 4 núcleos, con 258 % de los 400 % ociosos.

**Comparación en el mismo canal, con el método bueno y a los pocos minutos uno
de otro:**

| Reproductor | fps reales | Cadencia |
|---|---|---|
| **Nuestro motor** (con `nonIDR`) | **59.90** | 709 intervalos de 1 refresco, 13 de 2 |
| VLC | **47.99** | 48 contra 59.94 → batido de ~1 s |

Nuestro overlay, que es un instrumento independiente del compositor, dice 59.79
en la misma ventana: los dos coinciden. La primera ventana dio 56.99 porque
incluía el arranque.

**Nuestro motor reconstruye los 59.94 campos/s que el flujo pide; VLC no.** En
este canal el nuestro es claramente mejor, al revés de lo que sugería la
impresión visual. Además: SAR 1.333 resuelto a 16:9, 0 frames perdidos, 1
rebuffer y 892 ms de zapping.

**Consecuencias:**

1. **Pendiente 14 cerrado.** La contradicción 60000/1001 vs 30000/1001 era
   falsa: los dos eran valores nominales del contenedor.
2. **`estrellashd` deja de ser «1080i por campos»** en los documentos. No está
   entrelazado en origen.
3. **Dos canales de seis transportan cine a 23.976**, no uno. En `hbohd` la
   cadencia viene aplicada en los campos; en `estrellashd` viene solo
   señalizada. El motor tiene que tratar los dos casos.
4. La salida correcta en un panel de 59.94 Hz es la cadencia 3:2 —intervalos
   alternando 50 y 33 ms—, que es justo la firma ya medida en `hbohd`. Es
   decir: **lo que en `hbohd` se anotó como defecto es el comportamiento
   correcto**, y habrá que separar cuánto de lo que Edgar ve ahí es el tirón
   propio del cine 24p en 60 Hz y cuánto es un fallo de verdad.

### La degradación pegada invalidó dos conclusiones — 2026-09-26

**Edgar preguntó si alguna configuración nuestra se queda pegada y afecta a
otras apps.** La respuesta tiene dos mitades opuestas, y la segunda obliga a
corregir dos entradas de esta bitácora.

#### Nada nuestro sale del sandbox

Auditoría del módulo y verificación en la caja:

| Vector | Resultado |
|---|---|
| Permisos de `livetv/` | **solo `INTERNET`** |
| `Settings.Global` / `Settings.System` | **0** entradas nuestras |
| `Settings.Secure` | **1**: `media_button_receiver` → `playback.media3.session.AndroidMediaService`. La escribe la plataforma al publicar una `MediaSession`, es del camino de VOD del upstream, y solo enruta las teclas de medios |
| Propiedades del sistema (`getprop`) | **0** |
| Cambio de modo de pantalla / `setFrameRate` | **imposible en esta caja**: `dumpsys display` reporta **un único modo**, 1920x1080 @ 59.94006 Hz |
| `AudioManager`, sesión de audio, foco | el módulo no los toca |
| Servicios declarados | `AuthenticatorService` y `LibraryDreamService`, ambos del upstream. El salvapantallas activo del sistema es `dreamx/.service.Backdrop` de Google, no el nuestro |
| Huella en disco | 780 KB en 28 volcados automáticos en `Descargas` |
| Carga de la caja | 5–6 con 4 núcleos A35 y 862 MB de 2 GB disponibles, con Netflix, Tubi, Mplay, `launcherx`, `gms` y otra app de IPTV residentes. **Es su estado normal, no residuo de las pruebas** |

Que la caja tenga **un solo modo de pantalla** cierra además una puerta: nadie
puede dejar el display en otra frecuencia, y el cine 23.976 de `hbohd`
**siempre** va a necesitar conversión de cadencia contra 59.94 Hz. No es
ajustable desde el cliente.

#### Lo que sí estaba pegado: nuestro propio menú

Al arrancar hoy con la caja recién reiniciada, el overlay decía:

```
degradación   video=software  stuck=3.5  sin resync  tunneled
```

Cuatro interruptores del menú de degradación **sobrevivieron al cierre de la
app y al reinicio de la caja**, porque viven en `SharedPreferences`. Con el
overlay oculto no hay ninguna señal de ello. Y la combinación
`video=software` + `tunneled` es incompatible — el decodificador por software
no puede entregar en modo túnel — así que el canal **no entregó un solo
fotograma**.

**Esto no afecta a otras apps. Afecta a nuestras mediciones, que es peor,**
porque se publican como hechos.

#### Consecuencia: `estrellassd` no presenta a la mitad

Tras devolver todo a fábrica y medir con el mismo procedimiento:

| Sintonía | SurfaceFlinger (3 lecturas) | Overlay | Frames perdidos |
|---|---|---|---|
| 1 | 58.55 · 59.75 · 59.46 | 55.98 | 20 |
| 2 | 59.94 · 58.54 · 57.22 | 59.58 | 0 |
| 3 | 59.94 · 59.94 · 59.94 | 60.12 | 22 |
| 4 | 59.94 · 58.54 · 57.22 | 60.29 | 1 |
| 5 | 59.94 · 59.94 · 59.94 | 59.82 | 18 |

**Cinco sintonías frescas, cinco veces el ritmo completo.** Y el barrido por
canal, también de fábrica:

| Canal | Contenido | Presentación | Lectura |
|---|---|---|---|
| Béisbol | 720p **progresivo** 29.97 | 29.97 / 29.73 / 28.83 | **1:1** |
| Estrellas SD | 480**i** 29.97 MPEG-2 | 59.94 / 59.94 / 59.94 | **2×** |
| HBO HD | 1080**i** con cine 23.976 | 45.69 / 52.09 / 46.05 | 2× irregular |
| Estrellas HD | 1080i H.264 | sin fotogramas | necesita el flag nonIDR |

El patrón es limpio: **lo progresivo se presenta 1:1 y lo entrelazado al doble
del ritmo de cuadro, es decir al ritmo de campo.**

#### Dos correcciones

1. **«El decodificador MPEG-2 presenta a la mitad» no se sostiene.** La entrada
   de hoy con ese título midió 14.99 fps y 66.7 ms en `estrellassd`; hoy el
   mismo canal, con el mismo decodificador `OMX.amlogic.mpeg2.decoder.awesome2`
   y de fábrica, mide 59.94 en ocho mediciones seguidas. La lectura de 14.99 no
   es reproducible. Aquella entrada afirmaba haber descartado la degradación
   «con las preferencias borradas», y el volcado de hoy demuestra que **no
   estaban borradas**.

2. **Queda sin premisa la nota «libVLC no sortea el problema del decodificador
   MPEG-2».** Se apoyaba en que VLC medía 14.98 en el mismo canal. Medido hoy en
   arranque limpio, antes de que nuestra app se ejecutara siquiera: **59.94 fps,
   16.7 ms**. No había nada que sortear en esa medición. Lo que libVLC aporta
   —decodificador MPEG-2 propio y desentrelazador por software— sigue siendo
   válido para cajas que no traigan decodificador MPEG-2, que es el alcance que
   `CLAUDE.md` §6 le da; pero **no** está justificado por esta medición.

#### Pendiente 1, respondido con evidencia

**¿Desentrelaza el VPU? Sí.** La prueba no es una lectura suelta sino el
contraste: el único canal progresivo del conjunto presenta 1:1, y los dos
entrelazados presentan al doble. Un decodificador que no desentrelazara
entregaría un cuadro por cuadro codificado en los tres casos.

#### Lo que se arregló para que no vuelva a pasar

El aviso de degradación ya no vive solo dentro del menú:

- En la lista de canales, una línea amarilla cuando hay algo fuera de fábrica.
- En el reproductor, la misma línea **cuando el overlay está oculto** — con el
  overlay visible ya aparecía.

Ambos se apagan solos al restablecer. Es interfaz de la sección (Modo B) y no
toca el motor.

#### Pendiente nuevo

`hbohd` de fábrica presenta **irregular**: 41.31 fps en el overlay, 45.69 /
52.09 / 46.05 en el compositor y **38 entregas tardías** con 0 rebuffers. Es el
cine 23.976 contra un panel de 59.94 Hz de modo único (pendiente 22), y sigue
siendo el caso real que la reproducción tunneled estabiliza.

#### El flag `nonIDR` queda limpio de la cámara lenta

Quedaba un hueco: en el barrido el único interruptor activo era `nonIDR=on` y
ya medía 14.93 fps. Tres sintonías frescas con **ese flag y nada más**:

| Sintonía | SurfaceFlinger | Overlay | Frames perdidos |
|---|---|---|---|
| 1 | 59.94 · 59.94 · 59.94 | 60.29 | 161 |
| 2 | 59.94 · 60.42 · 53.19 | 59.35 | 0 |
| 3 | 59.94 · 60.13 · 59.94 | 59.85 | 0 |

**El flag no tiene nada que ver con el ritmo de presentación**, que es lo que
decía el análisis del código: `FLAG_ALLOW_NON_IDR_KEYFRAMES` solo se consume al
construir el lector de H.264, y `estrellassd` es MPEG-2, así que sobre este
canal no puede hacer nada. Ahora está medido además de razonado.

Con esto son **once sesiones del mismo día a ritmo completo** (ocho de fábrica,
tres con el flag). El 14.93 del barrido sigue sin explicación mecánica, pero no
es del flag y no es reproducible.

#### Y la prueba cruzada, que era la pregunta literal

| Momento | VLC en el mismo canal |
|---|---|
| Arranque limpio, antes de que nuestra app se ejecutara | **59.94 fps / 16.7 ms** |
| Justo después de una sesión nuestra **con tunneled activo** | **59.94 · 59.94 · 59.94** |

**Nuestra app no le deja nada al de al lado.** Lo que sí salió de esa prueba es
un hallazgo propio: **con `tunneled` activo, `estrellassd` no entrega un solo
fotograma.** El decodificador elegido sigue siendo
`OMX.amlogic.mpeg2.decoder.awesome2`, el overlay marca `fps —` y el compositor
no ve nada. Es exactamente la «pantalla negra silenciosa» que `CLAUDE.md` §6
anticipa, y significa que **la reproducción tunneled no puede activarse de
forma global**: ayuda a `hbohd` (H.264) y mata al canal MPEG-2. Si entra, entra
por canal y por decodificador.

### Cámara lenta en `estrellassd` — el decodificador MPEG-2 presenta a la mitad — 2026-09-26 — **SUPERADA**

> **No sostener nada de esta entrada.** La sesión que la produjo llevaba cuatro
> interruptores de degradación pegados de pruebas anteriores, y la afirmación de
> haber medido «con las preferencias borradas» era falsa sin saberlo. De fábrica
> el canal mide 59.94 fps en ocho lecturas. Ver «La degradación pegada invalidó
> dos conclusiones», arriba. Se conserva porque el error, y cómo se detectó,
> valen más que la conclusión.

**Edgar vio dos canales «como en cámara lenta»: `estrellassd` y `hbohd`.**
Conecta con el dato que se había marcado como raro el mismo día: 14.93 fps
donde el contenido es 29.97.

**Medido con dos instrumentos independientes:**

| Canal | SurfaceFlinger | Overlay | Decoder | Aspecto visual |
|---|---|---|---|---|
| Béisbol | **29.73** | 29.38 | `avc` | correcto |
| Discovery HD | **29.97** | 29.94 | `avc` | correcto |
| **Estrellas SD** | **14.99** | 14.96 | **`mpeg2`** | cámara lenta |

El intervalo medido en `estrellassd` es de **66.7 ms**, exactamente **4
refrescos** de un panel a 59.94 Hz, cuando deberían ser 2. Cada fotograma se
presenta el doble de tiempo.

**El stream está bien:** 599 cuadros en 20 s = 29.95 fps, `field_order=tt`,
`avg_frame_rate` 29.97. No es la fuente.

**Y la línea de tiempo va a tiempo real:** el live offset se mantiene en
11 186 → 11 191 ms a lo largo de 100 s. No se está quedando atrás; presenta la
mitad de los cuadros a velocidad correcta.

**Descartado el flag.** Se sospechó de `FLAG_ALLOW_NON_IDR_KEYFRAMES`, pero con
las preferencias borradas y el motor **de fábrica** el canal sigue en 14.96
fps. El flag no tiene nada que ver.

**Lo que distingue a este canal es el decodificador:** es el único que usa
`OMX.amlogic.mpeg2.decoder.awesome2`. Los dos que van bien usan el de H.264.
`hbohd` es un caso aparte, con su cadencia 3:2.

**Dos cosas que corregir de lo dicho antes:**

1. Se declaró **respondido el pendiente 1** («¿desentrelaza el VPU?») a partir
   de una lectura de **59.91 fps** en este mismo canal. Hoy el mismo canal mide
   **14.99** con dos instrumentos. **Las dos lecturas no se pueden reconciliar**
   y no debió cerrarse un pendiente abierto desde el primer día con una sola
   medición. **Se reabre.**
2. El barrido de los seis canales concluyó que «el flag no rompe nada» mirando
   rebuffers y frames perdidos, que salían a cero. **El fps ya mostraba 14.93 y
   se anotó como “dato que no cuadra” sin perseguirlo.** La señal estaba y no
   se siguió.

**Va a M5.** Es render y desentrelazado, no red ni extractor.

**¿Lo sortearía libVLC? Medido: no.** Reproduciendo el mismo canal en VLC
sobre la misma caja, el compositor del sistema da **14.98 fps con intervalo de
66.7 ms** — idéntico a nuestros 14.99. El fallo ocurre **por debajo de ambos
reproductores**: es el decodificador MPEG-2 de hardware de Amlogic.

Eso acota el valor real de libVLC (fase M6): **no** es que sea mejor motor,
sino que **trae su propio decodificador MPEG-2 por software y su propio
desentrelazador**, que es justo lo que esta caja no tiene — se midió que su
único decodificador MPEG-2 es el de hardware. Coincide exactamente con el
alcance que `CLAUDE.md` §6 ya le daba: «MPEG-2 sin decoder en la caja, y
desentrelazado por software de SD».

**Prueba pendiente que decide si M6 merece la pena:** forzar decodificación por
software **en VLC** sobre este canal. Si entonces da 29.97, libVLC resuelve el
caso y M6 está justificado. Si sigue en 15, no lo resuelve nadie en el cliente.

### Barrido de los 6 canales con `FLAG_ALLOW_NON_IDR_KEYFRAMES` — 2026-09-26

El flag arregla `estrellashd`, pero era el tipo de ajuste que puede romper
otro canal. Barrido con el flag activo y **tunneled apagado**:

| Canal | Resolución | Aspecto | fps | Frames perd. | Rebuffers | Ratio | 1er frame |
|---|---|---|---|---|---|---|---|
| Estrellas HD (77W) | 1440x1080 | 16:9 | 29.91 | 0 | **0** | 0.000 % | 2241 ms |
| Estrellas SD (77W) | 544x480 | **4:3** | 14.93 | 0 | **0** | 0.000 % | 2120 ms |
| Discovery HD (70W) | 1920x1080 | 16:9 | 29.82 | 0 | **0** | 0.000 % | 2088 ms |
| **HBO HD (70W)** | 1920x1080 | 16:9 | 27.42 | **45** | **11** | **12.76 %** | 2077 ms |
| Béisbol | 1280x720 | 16:9 | 29.78 | 0 | 0 | 0.000 % | 2048 ms |
| Milenio SD | — | — | — | — | — | — | **no probado** |

**El flag no rompe nada.** Cuatro de cinco salen con cero rebuffers y cero
frames perdidos. Los aspectos son correctos en todos, incluido el anamórfico
20:17 de `estrellassd` resuelto a 4:3.

**Recomendación: activarlo por defecto.** Arregla un canal, no perjudica a
ninguno, y es lo que hace el reproductor comercial analizado. Queda pendiente
el visto bueno de Edgar, que es quien cambia un valor por defecto de Modo A.

**HBO necesita las dos cosas.** Con el flag solo se queda en 12.76 % de ratio;
es con **tunneled** cuando se estabiliza. Son problemas distintos: el flag
resuelve que no arranque, el tunneled resuelve la cadencia 3:2.

**Milenio SD no se pudo medir.** El D-pad no alcanza la última tarjeta de la
fila — es el defecto de foco anotado para **B2**, que ya no es solo estética:
**bloquea una medición**. Sube de prioridad.

**Dato que no cuadra y queda señalado:** `estrellassd` midió **14.93 fps**
donde antes dio **59.91** sobre la misma fuente de 29.97. Puede ser artefacto
de la ventana deslizante de 2 s, o que el VPU cambie de modo de desentrelazado.
No se da por bueno ninguno de los dos valores hasta entenderlo.

**Zapping:** el primer frame sale entre **2048 y 2241 ms** en los cinco. El
objetivo de §10 es p50 < 2 s, así que se queda **justo por encima**. Medido
con tunneled apagado; con tunneled la métrica no es fiable.

### Estrellas HD decodifica por primera vez — `FLAG_ALLOW_NON_IDR_KEYFRAMES` — 2026-09-26

**El fallo más antiguo del proyecto tiene causa.** `estrellashd` no arrancaba
desde el primer día: almacenaba datos, inicializaba los decoders y **nunca
reportaba un formato de vídeo**.

**La causa es que sus segmentos no empiezan en un IDR.** Por defecto ExoPlayer
espera un IDR y descarta todo lo anterior, así que nunca establecía el formato.
Con `FLAG_ALLOW_NON_IDR_KEYFRAMES` acepta I-frames con punto de recuperación y
arranca.

**Aislado a un solo flag.** Se activaron primero los dos que usa el reproductor
comercial más la búsqueda amplia; luego se fueron quitando uno a uno.
`FLAG_ALLOW_NON_IDR_KEYFRAMES` **por sí solo** basta:

```
resolución    1440x1080
SAR           1.333          ← el anamórfico 4:3 que CHANNELS.md documentaba
aspecto       1.778 (16:9)   ← correcto
1er frame     1381 ms
```

**Descartado en la misma sesión:** `setTsExtractorTimestampSearchBytes`
ampliado a 3000 paquetes **no** lo arregla. Se implementó
`WideSearchHlsExtractorFactory`, se verificó que la factory se invocaba
(`extractor.ventanaAmpliada`) y el canal seguía sin reportar formato. La
hipótesis era razonable y era falsa. `FLAG_DETECT_ACCESS_UNITS` tampoco aporta
nada por sí mismo.

**Pero no está resuelto, solo diagnosticado.** Con el flag, el canal
reproduce con **33 rebuffers en 1:44 y un ratio del 29 %**, frente a un
objetivo del 0.3 %. Pasa de «nunca decodifica» a «decodifica mal».

Lo más probable es que arrancar fuera de un IDR deje referencias incompletas
hasta el siguiente refresco real, y eso se traduzca en artefactos y
reinicios. Queda por comprobar si combinarlo con **tunneled** lo estabiliza:
**esa prueba no se ha hecho** — un intento salió inválido porque el
interruptor no llegó a activarse, y el dato se descartó en vez de darlo por
bueno.

**Lo que esto cambia:** el pendiente 5 y la fase **M4** dejan de ser una
sospecha («la medición dice OFF/OFF, la experiencia de campo sugiere lo
contrario») y pasan a tener una respuesta medida para un canal concreto. El
flag **no** debe activarse globalmente sin comprobar qué hace en los otros
cinco: es exactamente el tipo de ajuste que arregla un canal y rompe otro.

---

### Estrellas HD resuelto — eran **dos** causas — 2026-09-26

**Edgar aportó el dato que faltaba:** ese canal, aunque es de satélite, le
llegaba **por IP desde otro servidor con el enlace degradado**. Lo movió a un
servidor con mejor conexión.

Eso obligó a repetirlo todo, porque **las mediciones de inestabilidad estaban
contaminadas**: un enlace con pérdida destruye frames, y eso podía explicar
tanto los rebuffers como la ausencia de IDR.

**Verificado en el stream que no era el enlace.** Análisis de unidades NAL:

```
277  Coded slice of a non-IDR picture
  0  Coded slice of an IDR picture     ← ninguna, en absoluto
  4  Recovery Point (SEI)
```

**El canal no emite IDRs**, punto. Usa I-frames con punto de recuperación, que
es lo habitual en emisión para permitir empalmes. No es un daño del transporte:
es su codificación de origen.

**Con el enlace nuevo y el flag activo:**

```
En vivo · 1440x1080 · SAR 1.333 → 16:9
fps medido        29.86   (nominal 29.97)
frames perdidos   0
rebuffers         0
ratio             0.000 %
1er frame         2135 ms
```

**Control, con el enlace nuevo y SIN el flag:** sigue en «Almacenando…» con
`resolución —`. El flag es necesario **independientemente del enlace**.

**Las dos causas quedan separadas limpiamente:**

| Causa | Síntoma | Solución |
|---|---|---|
| Sin IDRs en el stream | nunca decodifica | `FLAG_ALLOW_NON_IDR_KEYFRAMES` |
| Enlace IP degradado | 33 rebuffers, 29 % de ratio | servidor con mejor conexión (Edgar) |

**Estrellas HD queda resuelto.** Van **6 de 6 canales**, por primera vez desde
que empezó el proyecto.

**Lección de método:** durante días se midió ese canal sin saber que su
transporte estaba degradado, y se construyeron hipótesis sobre datos sucios —
incluida la de que el decodificador de Amlogic «no podía» con él. Conviene
preguntar por la salud del transporte **antes** de atribuir un fallo al
cliente.

### Análisis comparativo de un reproductor IPTV comercial — 2026-09-26

Edgar aportó **StreamBox Mobile Pro** (CodeCanyon, v13.0, Java, 227 archivos).
Se analizó **para comparar técnicas y valores, nunca para copiar código**: su
licencia prohíbe redistribuir y este repositorio es GPL-2.0 y será público, así
que copiar de ahí violaría ambas licencias a la vez. El zip quedó excluido por
`.gitignore` — no estaba, y cualquier `git add -A` lo habría commiteado.

**Su motor es más simple que el nuestro.** No usa tunneling, ni
`LoadErrorHandlingPolicy` propia, ni configura `targetOffsetMs`. Reintenta
**5 veces con 600 ms** y se rinde — nuestra política de reintentos
efectivamente infinitos con backoff es mejor para el rain fade que exige
`CLAUDE.md` §6.

**Tres cosas que sí merece la pena probar:**

| Ajuste | Ellos | Nosotros |
|---|---|---|
| `setTsExtractorTimestampSearchBytes` | **3000 paquetes** (~564 kB) | por defecto (600, ~113 kB) |
| `FLAG_DETECT_ACCESS_UNITS` | **ON** | off |
| `FLAG_ALLOW_NON_IDR_KEYFRAMES` | **ON** | off |
| `bufferForPlaybackMs` | **1 000** | 2 000 |
| min / max buffer | 40 000 / 150 000 | 15 000 / 30 000 |
| Media3 | 1.9.1 | 1.8.0 |

1. **`setTsExtractorTimestampSearchBytes` es la pista más prometedora.** Buscan
   timestamps **cinco veces más lejos** que el valor por defecto. Si el
   extractor no encuentra referencias temporales dentro de su ventana, nunca
   establece el formato de vídeo — y **ése es exactamente el síntoma de
   `estrellashd`**: almacena datos, inicializa decoders y deja `resolución` en
   «—» para siempre. Merece probarse antes que cualquier otra cosa.
2. **Los dos flags de TS activados** son justo la «experiencia de campo» que
   cita el pendiente 5, ahora con una fuente concreta. Va a M4.
3. **`bufferForPlaybackMs` a la mitad** arrancaría antes; afecta directamente
   al zapping.

**Y una decisión de producto que conviene copiar como idea:** ofrecen al
usuario final un **interruptor de decodificación hardware/software**. Es una
salida pragmática para los canales donde el decodificador se atasca, sin
depender de un override remoto.

**Matiz sobre su configuración:** su modo «hardware» usa
`EXTENSION_RENDERER_MODE_PREFER`, que **prefiere** los renderers de extensión
sobre los de plataforma — lo contrario de lo que su propio comentario dice
(«try hardware first»). No es un modelo a seguir; `CLAUDE.md` §6 ya razonaba
mejor con `ON`.

**Lo que no aporta:** el tunneling que resolvió lo de HBO no lo usan. Ese
hallazgo es nuestro.

### Reproducción tunneled — la pregunta de Edgar que reabrió el caso — 2026-09-26

**Edgar preguntó: «si este canal va bien en otros reproductores, ¿por qué aquí
no?»** La pregunta era correcta y desmontaba la conclusión previa. Si otros
pueden, «no hay solución en el cliente» estaba mal: solo significaba que no se
había encontrado **el camino que ellos usan**.

**Lo estaba en nuestros propios documentos.** El decodificador declara:

```xml
<Feature name="adaptive-playback" />
<Feature name="tunneled-playback" />
<Feature name="low-latency" />
```

En modo **tunneled** el decodificador entrega directamente al hardware de
pantalla y el SoC gestiona sincronía, desentrelazado y cadencia en su propio
pipeline — que es para lo que Amlogic lo diseñó. Es el camino de las apps
nativas de TV. **El motor no lo usaba**, y `CLAUDE.md` §6 ya lo tenía anotado
como algo a activar tras validar.

**Implementado** como interruptor en el menú, apagado por defecto (§6: su fallo
produce pantalla negra silenciosa). Se pide por el selector de pistas con
`setTunnelingEnabled`.

**Medido con HBO puro, hardware + tunneled:**

```
decoder video     OMX.amlogic.avc.decoder.awesome2
1er frame         1346 ms
rebuffers         0
frames perdidos   0
fps medido        —
entregas tardías  —
```

**Las dos métricas vacías no son un fallo: son la firma del tunneled.** Los
frames van del decodificador a la pantalla sin pasar por la app, así que
`setVideoFrameMetadataListener` no dispara.

**Contrapartida seria:** en tunneled **el diagnóstico se queda ciego**
precisamente en las métricas que costó construir — fps medido y entregas
tardías, que son las que midieron este fallo. Si el tunneled se adopta, hay que
aceptar que el overlay pierde sus dos señales más finas, o encontrar otra vía
para obtenerlas.

**Error de método propio:** la primera medición salió contaminada porque quedó
activo el forzado por software de un experimento anterior. La degradación
mostrada en el overlay (`video=software tunneled`) fue lo que lo delató — que
es exactamente para lo que se puso ahí.

**Validado en pantalla por Edgar:** con tunneled, **los microcortes de HBO
desaparecen**. Ése es el dato fiable de que el tunneled produce buena imagen.

**Barrido de los cinco canales con tunneled:**

| Canal | Resultado |
|---|---|
| Estrellas HD (77W) | ✗ **sigue sin arrancar** |
| Estrellas SD (77W) | ✓ 1416 ms |
| Discovery HD (70W) | ✓ |
| HBO HD (70W) | ✓ (falló 1 vez de 9) |
| Béisbol | ✓ |

**Que Estrellas HD siga fallando confirma que son dos fallos distintos.** El
tunneled no toca su causa: High profile con transformada 8x8 sobre entrelazado.

**Repetibilidad de HBO: 8 de 8, dos veces** — antes y después de reiniciar la
caja.

**Pero la medición tiene un límite serio que hay que dejar escrito.** En
tunneled los frames no pasan por la app, y eso rompe tres cosas:

1. `fps medido` y `entregas tardías` quedan **siempre a cero**. Son las dos
   métricas que sirvieron para medir este mismo fallo.
2. `onRenderedFirstFrame` llega **tarde y de forma errática** — se midieron
   28 413 ms y 35 365 ms en canales que estaban reproduciendo con normalidad.
   **El tiempo de zapping no es medible en tunneled con la instrumentación
   actual**, y ése es el criterio de M8.
3. El estado «En vivo» viene de `onIsPlayingChanged`, **no de que haya
   imagen**. En tunneled los dos se separan, así que el «8 de 8» mide que el
   reproductor se declara reproduciendo, no que se vea algo.

**Corrección a una conclusión propia.** Antes del reinicio los tiempos crecían
de forma monótona (1.6 → 8.0 s) y se interpretó como degradación acumulativa.
Tras reiniciar **no se reprodujo**: salieron erráticos (2.1, 1.6, 28.4, 2.8,
3.8, 2.4). La interpretación era incorrecta.

**Dato de contexto medido:** la caja se estabiliza en **carga ~5.5 y ~200 MB
libres de 2 GB** recién reiniciada y sin reproducir nada. No era residuo de las
pruebas: es su estado normal. Durante la sesión larga llegó a 99 MB libres con
441 MB en swap, así que las pruebas **sí** añaden presión sobre una base ya
justa.

**Pendiente antes de adoptar el tunneled:** recuperar la medición de zapping y
de presencia de imagen por otra vía, o M8 se queda sin criterio.

### Qué atasca al decodificador de Amlogic — análisis del transcodificado — 2026-09-26

**Idea de Edgar:** transcodificar HBO en Flussonic hace desaparecer los
microcortes. Se analizó el transcodificado a fondo y se comparó contra las
capturas del canal puro guardadas de días anteriores.

**El dato que lo cambia todo:** el transcodificado se reproduce **con el mismo
decodificador de hardware** que se atascaba —
`OMX.amlogic.avc.decoder.awesome2`— en 1087 ms, a 23.86 fps, con 0 frames
perdidos. **El decodificador sí puede. Lo que lo atasca es cómo viene
codificado el contenido.**

**Comparación de los parámetros de secuencia (SPS):**

| | Transcodificado ✓ | HBO puro ✗ | Discovery ✓ | Estrellas HD ✗ |
|---|---|---|---|---|
| `profile_idc` | 77 Main | 77 Main | 77 Main | **100 High** |
| `level_idc` | **31** | 40 | 40 | 40 |
| `frame_mbs_only_flag` | **1** | 0 | 0 | 0 |
| `transform_8x8_mode_flag` | — | — | — | **1** |
| `pic_struct_present_flag` | **0** | 1 | 1 | 1 |
| `max_dec_frame_buffering` | **4 explícito** | ausente | ausente | ausente |

Los SPS de los **tres streams puros son idénticos entre sí** salvo Estrellas HD.
La cabecera no distingue a HBO-que-falla de Discovery-que-va.

**Donde sí está la diferencia: la estructura de imagen.**

| Stream | Imágenes de cuadro | Imágenes de campo | Resultado |
|---|---|---|---|
| HBO puro, **falla** | 488 | **3** | ✗ **mezclado** |
| HBO puro, funcionaba | 717 | 0 | ✓ uniforme |
| Discovery | 0 | 897 | ✓ uniforme |
| Transcodificado | 960 | 0 | ✓ uniforme |

**Los que funcionan son uniformes; el que falla mezcla.** Tres imágenes de campo
entre 488 de cuadro bastan para atascarlo. Eso es **PAFF**, permitido por
`frame_mbs_only_flag = 0`, y explica por qué HBO funcionó 31 minutos seguidos y
dejó de arrancar tras un cambio de programa: cambió el patrón de codificación,
no el canal.

**Estrellas HD es un caso distinto.** Es **uniforme** (61 imágenes de campo) y
aun así falla. Su rasgo único es **High profile con `transform_8x8_mode_flag`
sobre contenido entrelazado**: es el único canal que no es Main.

**Dos disparadores, no uno:**

1. **PAFF** — alternar imágenes de cuadro y de campo dentro del stream (HBO)
2. **High profile con transformada 8x8 + entrelazado** (Estrellas HD)

**Y aparte, la explicación de los microcortes.** El HBO puro transporta cine
23.976 mediante cadencia 3:2 dentro de un contenedor de 29.97. El
transcodificado hace **telecine inverso** y entrega 23.976 progresivo nativo
—medido, 23.86 fps en el motor—, así que no queda cadencia que malinterpretar.

**Nivel de certeza.** Está **probado** que el mismo decodificador reproduce el
transcodificado y no el puro, y están **medidas** las diferencias de
codificación. Que el disparador concreto sea el PAFF es una **correlación
fuerte sobre cinco streams**, no un aislamiento causal: haría falta construir
un stream de prueba que solo varíe eso.

**Confirmado al quitar el transcode — 2026-09-26.** Mismo canal, mismo
decodificador, misma caja, en cuestión de minutos:

| | Transcodificado | Puro |
|---|---|---|
| fps medido | **23.86** (= el contenido) | **49.85** |
| frames perdidos | 0 | 25 |
| **entregas tardías** | 2 (máx 250 ms) | **34 (máx 2268 ms)** |
| rebuffers | 1 | 2 |
| 1er frame | 1087 ms | 1524 ms |

**Las «entregas tardías» son la medida del síntoma de Edgar.** Un hueco máximo
de **2.3 segundos** entre frames presentados es, literalmente, la pausa cada
dos segundos que describió. La métrica se añadió el día anterior precisamente
porque los contadores de rebuffer y frames perdidos no veían nada, y ha
resultado ser la que mide este fallo.

El stream puro de esta captura: **955 imágenes de cuadro + 1 de campo**,
cadencia 3:2 perfecta (478 de 33 ms, 477 de 50 ms), 956 cuadros en 40.05 s =
23.87 fps. **Una sola imagen de campo entre 956** basta.

El motor rinde **49.85 fps sobre contenido de 23.87**: el VPU desentrelaza la
cadencia hacia ~60 fps y **no la sostiene**, quedándose en 50 y dando tirones.
Con el transcodificado entrega 23.86, exactamente el contenido, sin nada que
desentrelazar.

**Corrección a una corrección.** El día anterior se «corrigió» `CHANNELS.md`
porque decía `bb` y se midió `tt`. Esta captura vuelve a dar **`bb`**: el orden
de campo **varía con el contenido**. El documento no estaba mal — capturó otro
momento. La lección es que en este canal las propiedades no son estables, y
anotarlas como fijas es el error.

**Severidad variable.** Ayer el canal **no arrancaba**; hoy arranca con
tirones. El mismo canal, el mismo decodificador: lo que cambia es el contenido
emitido.

### El decodificador de hardware de Amlogic se atasca con cierto contenido — 2026-09-25

**Es el hallazgo más importante hasta ahora y reordena varias fases.**

**Cómo empezó.** Edgar vio microcortes en HBO. Persiguiéndolo, HBO dejó de
arrancar del todo — y con **la misma firma exacta que `estrellashd`**: almacena
datos sin problema, inicializa los decoders, **nunca reporta formato de vídeo**,
nunca entrega un frame, y **no registra ni un error**.

**La prueba decisiva**, hecha con el menú de degradación de M1:

| | Hardware (de fábrica) | Software forzado |
|---|---|---|
| Estado | «Almacenando…» para siempre | **«En vivo» en 730 ms** |
| Decoder | `OMX.amlogic.avc.decoder.awesome2` | `OMX.google.h264.decoder` |
| Resolución reportada | **—** | 1920x1080 |

**El stream es perfectamente decodificable. Lo que falla es el decodificador de
hardware.**

El registro del propio decodificador lo confirma:

```
15:17:39  AmlogicVideoDecoder: setOutputBuf ... :15   ← reserva búferes
          (silencio absoluto del decodificador de vídeo)
15:17:43  c2.android.aac.decoder: procesando
15:18:04  c2.android.aac.decoder: procesando          ← el audio sigue vivo
```

Coge sus búferes de salida y enmudece. El audio sigue decodificando, y como
ExoPlayer no arranca hasta que **todos** los renderers tienen datos, el
reproductor se queda esperando un vídeo que no llega.

**Es dependiente del contenido, no del canal.** HBO funcionó **31 minutos
seguidos** esta misma tarde y dejó de arrancar tras un cambio de programa. Los
parámetros declarados no distinguen a los que fallan de los que van:

```
HBO-ahora-FALLA     Main, 2 B-frames, nivel 40, refs 1
HBO-antes-OK        Main, 2 B-frames, nivel 40, refs 1
Discovery-OK        Main, 2 B-frames, nivel 40, refs 1
EstrellasHD-FALLA   High, 2 B-frames, nivel 40, refs 1
```

**El disparador no se ve leyendo la cabecera. Solo midiendo.**

**Lo que esto reordena:**

1. **`estrellashd` no es «un canal roto».** Es el mismo fallo de decodificador,
   y **la hipótesis de los flags del extractor (M4) queda muy debilitada**: ya
   se probó `FLAG_DETECT_ACCESS_UNITS` en HBO sin efecto alguno (fps 50.40 →
   49.85).
2. **No hay respaldo viable a 1080i en esta caja.** El software da **5.97 fps
   con 711 frames perdidos**: sirve para diagnosticar, no para ver televisión.
   **M6 (libVLC) pasa de opcional a crítico**, y aun así es dudoso que un
   Cortex-A35 sostenga 1080i por software.
3. **Riesgo de producto serio.** Si el decodificador se atasca con contenido
   real y emitido, el suscriptor ve pantalla negra sin aviso. No es un canal de
   pruebas raro: es HBO en emisión normal.

**Sin resolver:** qué tiene ese contenido que atasca al decodificador. Las
cabeceras no lo dicen.

**De regalo, el pendiente 1 queda respondido.** `estrellassd` mide **59.91 fps
sobre una fuente de 29.97**: el VPU de Amlogic **sí desentrelaza**, doblando la
cadencia. Era la pregunta abierta desde el primer día.

---

### Bucle de resincronización — fallo propio, corregido — 2026-09-25

Al perseguir lo de HBO apareció un fallo que **introduje yo** en M2. La vuelta
al borde de emisión se disparaba **mientras el canal todavía almacenaba**: el
salto reiniciaba el almacenamiento, el offset volvía a leer alto y disparaba
otra vez. Un salto cada 9 s que impedía arrancar.

**Y explica el `1er frame 240538 ms` de la prueba de 30 minutos, que descarté
como artefacto.** No lo era: eran cuatro minutos de bucle. Me lo salté
demasiado rápido.

Corregido con tres guardas: solo con imagen ya en pantalla, solo en estado
`READY`, y con 30 s de enfriamiento entre saltos.

**Nueva instrumentación:** «entregas tardías», que mide **cuándo sale cada
frame a pantalla** y no cuándo se decodifica. Es lo único que delata un tirón
cuando el stream está limpio, el refresco es correcto y los contadores de
rebuffer y frames perdidos están a cero.

### [M2] Medición y diagnóstico de estabilidad — 2026-09-24

**Medido, con la instrumentación de M1 y no con impresiones:**

| | `estrellassd` (77W) | `beisbol` (línea base) | Objetivo |
|---|---|---|---|
| Duración | **1 h 33 min** | 43 min | — |
| Rebuffers | 2 | 3 | — |
| Por hora | **1.3** | 4.2 | < 1 |
| Ratio | **0.035 %** | 0.264 % | < 0.3 % |
| Reintentos de red | **0** | 0 | — |
| Frames perdidos | 22 | 0 | — |
| 1er frame | — | **451 ms** | < 4000 |

**Los rebuffers no son inestabilidad continua.** A los 20 minutos `estrellassd`
ya llevaba sus 2; en los **73 minutos siguientes, cero**. Se agolpan al
arrancar y después el canal es sólido más de una hora.

**Dos correcciones a alarmas propias.** El «15 % de ratio» que se reportó al
construir el overlay estaba medido a los 30 s, con el denominador minúsculo;
sostenido baja a 0.035 %. Y el offset **no crece indefinidamente** como se dijo:
se estabiliza.

**Hallazgo principal: `targetOffsetMs` no se aplica.**

Comprobado con el menú de degradación de M1, que existe justo para esto:

```
pedido 8000 ms  → se estabiliza en 12380 ms
pedido 4000 ms  → 10180 → 10429 → 11509 → 11751 → 11752   (se aleja del objetivo)
```

El playlist es `#EXT-X-VERSION:3` con `#EXT-X-TARGETDURATION:4` y **sin
`EXT-X-SERVER-CONTROL`**. Sin esa etiqueta, la especificación HLS fija el
margen seguro en **3 × TARGETDURATION = 12 s**, y Media3 no baja de ahí por
mucho que se le pida. Los 12380 ms medidos son exactamente ese número.

Consecuencias:

1. **El `targetOffsetMs` por canal del `config.json` no va a funcionar como
   está diseñado** (`LIVETV_ENGINE.md` §5 y §8). El offset real lo fija el
   `TARGETDURATION` del playlist, que varía por canal (3 o 4 → 9 o 12 s).
2. **No es necesariamente malo.** Para los satelitales el documento pedía
   12000 ms por resiliencia ante lluvia, y 12380 es justo eso. El problema no
   es el valor, es que **no lo controlamos**.
3. **Para controlarlo hay que ir al headend:** que Flussonic emita
   `EXT-X-SERVER-CONTROL` con un `HOLD-BACK` explícito. Nuevo pendiente.
4. La regla de recortar el offset a la mitad de la ventana sigue siendo
   correcta, pero **no es la restricción que manda**: manda el suelo, no el
   techo.

**Implementado sobre ese diagnóstico:**

1. **Umbral de playlist detenido de 3.5 a 10** (vía `DefaultHlsPlaylistTracker`).
   Con 3.5 el error salta a los ~14 s y Flussonic tarda ~15 s en reconstruir el
   playlist: el defecto de Media3 saltaba **justo antes** de que el servidor se
   recuperase, convirtiendo un chubasco en un error de reproducción — lo que
   `CLAUDE.md` §6 prohíbe. Con 10 el margen sube a ~40 s. **Con interruptor en
   el menú para volver al 3.5 y comparar en pantalla.**
2. **El desajuste de offset deja de ser invisible.** El motor avisa una vez por
   sesión (`offset.noSeAplica pedidoMs=8000 realMs=10525 causa=...`) y el
   overlay lo marca en ámbar: `target offset 8000 ms (no se aplica)`.
3. **`LIVETV_ENGINE.md` §5 corregido.** Decía que el `targetOffsetMs` se
   controla por canal desde el `config.json`; ahora dice la verdad, que hay un
   suelo impuesto por HLS y que hace falta el pendiente 21 para controlarlo.

**Nota de método:** el constructor de `DefaultHlsPlaylistTracker` se comprobó
con `javap` sobre el `.aar` de Media3 1.8.0 en vez de suponerlo — el
coeficiente es el quinto parámetro, después del `CmcdConfiguration`, y las dos
suposiciones previas eran falsas.

**La prueba de corte de Edgar destapó un fallo mayor que el que arreglaba.**

Cortó la red ~15 s con el umbral nuevo y **el canal se recuperó solo**. Pero el
registro contaba otra cosa:

```
antes del corte   live offset ~10 500 ms
después           live offset  22 754 ms  → 22 754 → 22 754   (congelado)
ventana DVR       ~28 500 ms
```

Durante el corte el directo siguió avanzando y, al volver, el reproductor
retomó **donde estaba**, no donde está el directo. El offset pasó de 10.5 s a
22.75 s dentro de una ventana de 28, y **no vuelve solo**.

Es decir: **la recuperación funciona una vez.** Quedaban ~5 s de margen; otro
corte de más de 6 s habría tirado la posición fuera de la ventana. En una tarde
de lluvia con cortes repetidos, el canal acaba roto. Es justo el fallo que pasa
por bueno en una prueba de 15 segundos.

**Corregido:** el motor vuelve al borde de emisión cuando el offset supera la
mitad de la ventana. Reaccionar a `BEHIND_LIVE_WINDOW` cuando ya ocurrió
(`CLAUDE.md` §6) llega tarde; hay que volver **antes** de llegar ahí. Con
interruptor en el menú para comparar.

Verificado que **no se dispara sin motivo**: en operación normal el offset se
queda en 12.7 s sobre una ventana de 33 s —el 38 %— y hubo **0** resyncs.

**Lo que no pude verificar yo:** que el resync dispare durante un corte real. La
caja está en `eth0`, que es por donde va el `adb`: cortarle la red me corta a
mí. Esa prueba es de Edgar.

**Prueba de Edgar** (`LIVETV_PLAN.md` M2): 30 min de `estrellassd` (77W) y 30
de `hbohd` (70W) sin cortes ni saltos. El criterio es **< 1 rebuffer por hora**.

Y la que de verdad cierra lo nuevo: **cortar la red dos veces seguidas**, unos
15 s cada una. Antes, el offset se quedaba en ~22 s y el segundo corte habría
roto el canal. Ahora debe volver a ~12 s tras cada uno.

Conviene además probar el interruptor del umbral: con 3.5 y la red cortada unos
15 s debería aparecer error; con 10 debería aguantar y recuperarse solo.

**Estado:** **abierta** — falta la validación en pantalla.

### [M1] Diagnóstico y degradación — 2026-09-23 — **pendiente de validación**

**Objetivo:** poder ver qué pasa y poder simular cajas peores. Sin esto, M3 y
M4 se desarrollan a ciegas contra la única caja que lo tiene todo por hardware.

**Construido:**

- `DeviceCapabilities` — enumera con `MediaCodecList(ALL_CODECS)`, cachea por
  `Build.FINGERPRINT` e infiere hardware por prefijo por debajo de API 29.
- `DevOptions` — menú de degradación persistido. **Todo arranca en el valor de
  fábrica**: abrir el menú no cambia nada por sí solo.
- `DegradableCodecSelector` — veta decoders por nombre y descarta los de
  hardware bajo demanda. Es la pieza que ejercita los caminos de respaldo.
- Flags de TS en caliente vía `DefaultHlsExtractorFactory` — lo que M4 necesita
  para barrer las cuatro combinaciones sin recompilar.
- Overlay de estadísticas con el **motivo** de la decisión, decoders activos,
  buffer, bitrate, frames perdidos, live offset contra ventana DVR y
  degradación activa.
- Exportación del log a **Descargas**.

**Hallazgos durante la construcción:**

1. **`estrellassd` (MPEG-2 + MP2) reproduce**, con
   `OMX.amlogic.mpeg2.decoder.awesome2` y `OMX.amlogic.audio.decoder.mp2`,
   ambos por hardware. Era el sexto canal, hasta ahora sin probar. **Van 5 de
   6**; solo falla `estrellashd`.
2. **Esta caja no tiene decoder MPEG-2 por software.** Medido al forzar
   software: `antes=[OMX.amlogic.mpeg2.decoder.awesome2] despues=[]`. Para
   MPEG-2, el único camino alternativo es **libVLC**, lo que confirma que M6 no
   es opcional en cajas sin ese decoder por hardware.
3. **La exportación del log no servía.** Escribía en `getExternalFilesDir()`,
   que en Android 10+ no es accesible ni por `adb pull` ni por un gestor de
   archivos: el log quedaba encerrado en la caja. Rehecha contra `MediaStore`,
   y verificada extrayéndola. Nótese que MediaStore impone que la extensión
   concuerde con el tipo MIME.
4. **Dos métricas mentían y se corrigieron.** «Tiempo desde el último frame»
   se apoyaba en `onRenderedFirstFrame`, que dispara una sola vez, así que
   medía desde el arranque; ahora se mide el **avance de la posición**, que es
   la señal fiable de imagen congelada y la que M7 necesita. Y «bitrate»
   informaba la estimación de ancho de banda —52 Mbps en una LAN— en vez del
   bitrate del canal; ahora se miden los bytes realmente descargados (2893
   kbps en `estrellassd`, coherente con `CHANNELS.md`) y el ancho de banda se
   informa aparte.

**Prueba de Edgar** (`LIVETV_PLAN.md` M1): el overlay muestra datos correctos;
vetar un decoder desde el menú cambia visiblemente el comportamiento; el log se
exporta.

**Comprobado por instrumentos antes de entregar:** forzar software sobre
`estrellassd` deja el video sin candidatos y sin frames, con
`codec.sinCandidatos` en el registro; al restablecer, vuelve a reproducir por
hardware.

**Correcciones tras el primer intento de validación de Edgar:**

5. **El menú era inusable con el mando.** La lista de 54 decoders quedaba en
   medio, así que los controles útiles estaban a sesenta pulsaciones — con un
   mando, lo que está a sesenta pulsaciones no existe. Reordenado: estado,
   diagnóstico, degradación, flags, sintonía y restablecer **caben en la
   primera pantalla**; la lista de decoders va al final y plegada.
6. **La exportación pasa a ser automática.** Pedirle a un suscriptor que entre
   a un menú y pulse un botón no es un plan de diagnóstico. El log se vuelca
   **solo a Descargas en cuanto se registra un error**, con antirrebote de
   120 s para que una tormenta no genere cien archivos, y en un hilo aparte
   para no bloquear la reproducción. El botón manual se conserva.

   Verificado provocando un error real: `livetv-auto-20260923-213946.txt`,
   2314 bytes, con `codec.sinCandidatos mime=video/mpeg2
   degradacion=video=software` dentro y sin pulsar nada.

**Ampliación del overlay tras la validación de Edgar — 2026-09-24**

Edgar preguntó qué más convendría ver. Se revisó qué le hace falta a las fases
que vienen y aparecieron datos que **no son opcionales: son criterios de cierre
que no se podían medir**.

Añadidos: **ms hasta el primer frame** (zapping, §10), **rebuffers y su ratio**
(el cierre de M2 es «rebuffers por hora < 1»), **resolución, SAR y aspecto
resultante** (M5), **fps medido** (zanja la disputa de `estrellashd`),
**pistas de audio y cuál está activa** (M3), **reintentos de carga** (delata
lluvia antes de que se vea) y **tiempo en el canal** (maratón de 48 h).

Tres correcciones de honestidad sobre datos que habrían engañado:

- El **fps** se mide en ventana deslizante de 2 s, no como media acumulada:
  una media arrastra el hueco de cada rebuffer para siempre y nunca vuelve al
  valor real.
- El **PID** ya no se inventa. El `id` que expone Media3 en HLS es un índice de
  pista, y se estaba enseñando como PID: salía `pid=15` donde los PID medidos
  son `0xdd`/`0xde`. Ahora solo se muestra si cae en el rango válido.
- El **overlay sobrevive a «restablecer a fábrica»**: es instrumentación, no
  degradación, y apagarlo justo cuando el operador restablece para comparar
  sería quitarle el instrumento en mitad de la medición.

**Verificado en la caja:** `estrellassd` reporta `544x480 · SAR 1.176 ·
aspecto 1.333 (4:3)` — el anamórfico 20:17 resuelto exactamente — y **1400 ms
hasta el primer frame**, por debajo del objetivo de zapping.

**Tres hallazgos que el overlay sacó a la luz nada más existir:**

| Hallazgo | Va a |
|---|---|
| ExoPlayer expone **1 de las 2 pistas de audio** de `discoveryhd` y `hbohd`, aunque el TS crudo lleva `0xdd` (spa) y `0xde` (eng) | **M3** |
| `estrellassd`: **4 rebuffers y 15 % de ratio** en los primeros 30 s, contra un objetivo de 0.3 % | **M2** |
| `estrellassd` (480i) mide **60.2 fps**. Puede ser el VPU desentrelazando a 59.94 —lo que respondería el pendiente 1— o el listener contando campos. **No se concluye con un solo número** | **M5** |

**Estado:** **abierta** — falta la validación en pantalla.

### Retirada de `media3-ffmpeg-decoder` (GPL-3.0) — 2026-09-22

**Síntoma:** `CLAUDE.md` §6 prohibía `jellyfin-androidx-media` por GPL-3.0,
pero el fork base **ya la traía**, en `app/build.gradle.kts:161` y en
`playback/media3/exoplayer`.

**El motivo escrito era incorrecto.** Decía "incompatibles con la distribución
en Play"; en Play sí se distribuyen apps GPL-3.0, la tienda con ese conflicto
es la de Apple. El motivo real: este fork es **GPL-2.0 sin cláusula "or
later"** (README y `LICENSE`), y GPL-2.0 y GPL-3.0 se consideran mutuamente
incompatibles.

**Qué aportaba, verificado en el origen** (`build.sh` del repositorio
`jellyfin/jellyfin-androidx-media`, licencia confirmada en el POM de Maven
Central):

```
ENABLED_DECODERS=(flac alac pcm_mulaw pcm_alaw mp3 aac ac3 eac3 dca mlp truehd)
```

Todos de **audio**, ninguno de video — confirma que por esa vía nunca se iba a
decodificar MPEG-2. De ellos, solo **DTS/DCA, TrueHD, MLP y ALAC** dependían
realmente de la extensión; el resto los trae la plataforma.

**Por qué no era borrar una línea:** `deviceProfile.kt` declaraba DTS y TrueHD
en un **array fijo**, sin derivarlo de las capacidades de la caja, y
`VideoManager.java:190` activa la extensión como respaldo incluso con la
preferencia apagada. Quitar la librería sin recortar ese array habría dado
películas **sin sonido** en vez de transcodificación en el servidor.

**Datos que decidieron:** biblioteca de pruebas consultada por la API de
Jellyfin — **582 títulos, 1075 pistas de audio, 100 % AAC**, biblioteca de
música vacía. **Cero títulos afectados.** Confirmado además que las
bibliotecas de producción están normalizadas igual.

**Cambio:** dependencia retirada de los dos `build.gradle.kts`; ALAC, DCA,
DTS, MLP y TRUEHD fuera de `supportedAudioCodecs`. AC3 y EAC3 se conservan:
los decodifica la plataforma en cajas de TV y ya estaban tras `ac3Enabled`.

**Excepción registrada:** es el único cambio permitido dentro de `playback/`.
La verificación (b) de `CLAUDE.md` §4 lo contempla por nombre.

**Nota para el futuro:** estos decoders **no necesitan GPL**. El build de
Jellyfin no pasa `--enable-gpl`, así que su FFmpeg es LGPL; el GPL-3.0 sale de
la licencia de su repositorio envoltorio. Si alguna vez hace falta DTS o
TrueHD, la salida limpia es compilar la extensión LGPL propia.

**Estado:** cerrada.

---

### Desfase de audio que crece con las horas — 2026-09-23 — **abierta**

**Síntoma, observado por Edgar:** con un canal corriendo **~3 horas**, el audio
acabó **bastante** desfasado. **Desconectar y volver a conectar el cable HDMI
lo corrigió**, y quedó sincronizado **en todos los canales**.

**Por qué ese dato vale tanto.** Un ciclo de HDMI no reinicia la app, ni el
decodificador, ni el stream. Lo que sí hace es tirar y recrear la **ruta de
salida de audio**: Android reenumera el dispositivo, AudioFlinger rehace el
stream y el HAL vuelve a declarar su latencia. De ahí salen tres conclusiones:

1. **No es del stream ni del canal.** Es estado a nivel de caja, y por eso se
   arregló en todos los canales a la vez.
2. **No es el procesado de imagen de la tele.** Eso daría una latencia fija,
   no algo que crece durante tres horas.
3. **Crecer con el tiempo es la firma de una deriva de reloj** entre el DAC de
   audio y el reloj del sistema.

Encaja con lo observado antes: el desfase «ligero» del primer día y el
«bastante» de las tres horas son probablemente el mismo fenómeno en distintas
fases de acumulación. La caja llevaba **2 días y 10 horas encendida**.

**Evidencia medida:**

- `persist.sys.media.avsync = true` (sincronía AV de Amlogic activa).
- Latencia del bucle de escritura del HAL: **260 ms** antes del ciclo HDMI,
  **282 ms** después, con `min=-1383 ms` — ese pico negativo es la huella del
  propio tirón de cable.
- En el arranque de la reproducción, el HAL emite:
  `E audio_virtual_buf: ms12 system input underrun happens … diff=53389474951`
  — **53 segundos** entre los punteros de lectura y escritura del búfer
  interno de MS12, el pipeline de audio de Amlogic. Ocurre **por debajo de
  cualquier reproductor**.

**Lo que esto le exige al proyecto.** El objetivo de **48 h de uptime continuo**
(§10) es incompatible con un audio que se desfasa en tres horas. M8 ya preveía
una reconexión programada antes del rollover de PTS (~26.5 h); este hallazgo
dice que además hace falta **reiniciar la ruta de audio, y mucho más a menudo**.

**Hipótesis a confirmar, y es barata:** si recrear el player desde la app
(salir del canal con ATRÁS y volver a entrar) también limpia el desfase,
entonces el cliente puede corregirlo solo y nadie tiene que tocar un cable.
Si solo lo arregla el ciclo de HDMI, el estado vive más abajo que AudioTrack y
la salida es otra.

**Próxima prueba para Edgar:** la siguiente vez que aparezca el desfase,
**antes de tocar el HDMI**, salir del canal y volver a entrar. Ese único dato
decide si hay arreglo por software.

**No se ha tocado nada.** Sincronía es Modo A, y la causa todavía no está
confirmada. Medición de deriva en curso.

### Culpable identificado — 2026-09-23

**Prueba 2, la decisiva (Edgar).** Se generó un archivo local con destello a
pantalla completa y clic, verificado sincronizado en origen: destellos en
1.000/2.000/3.000 s y clics en 1.00002/2.00002/3.00002 s — desviación constante
de 0.02 ms y **cero deriva**. Se reprodujo **desde el almacenamiento local de
la caja, con VLC**.

**Resultado: salió desincronizado.** Un ciclo de HDMI lo corrigió, por segunda
vez.

Eso elimina de una sola prueba, y con certeza:

| Sospechoso | Por qué queda descartado |
|---|---|
| Satélite, Astra, Flussonic | el archivo es local, no pasó por ahí |
| La red | reproducción desde `/sdcard` |
| El stream y su muxado | archivo generado y verificado aquí |
| **El módulo `livetv` y Media3** | **se reprodujo con VLC, otro motor** |

**Prueba 1, confirmación independiente.** Capturados 6 minutos de `mileniosd`
y medido el avance de cada línea de tiempo:

```
video  10801 paquetes  span = 360.000 s   (10800 frames a 30 fps = 360.000 s)
audio  16875 paquetes  span = 359.979 s   (16875 x 1024 / 48000 = 360.000 s)
```

Los 21 ms de diferencia son exactamente una trama AAC: efecto de borde del
recorte, no deriva. **El stream no deriva.**

**Conclusión: el culpable es la ruta de salida de audio de la caja.**

Queda la tele como sospechoso residual, pero es poco verosímil: el retardo que
añade un televisor al procesar imagen es **fijo**, y no lo borraría un
reenchufe de cable. Lo que sí encaja es lo medido en el HAL —
`ms12 system input underrun` con 53 s entre punteros del búfer interno de
Amlogic — y que la cura sea precisamente destruir y recrear esa ruta.

**La pregunta que queda abierta, y es la que decide el proyecto:** ¿hasta qué
profundidad hay que reiniciar para limpiarlo? De eso depende que la app pueda
curarlo sola o que sea una limitación de hardware que haya que documentar.

**Escalera de prueba pendiente**, a ejecutar **con el desfase presente** y
parando en el primer paso que funcione:

1. Salir del canal y volver a entrar — la app suelta el `AudioTrack`
2. Cerrar la app del todo y reabrirla — muere el proceso, se cierra el stream
3. Suspender la caja y despertarla — normalmente cierra la salida HDMI
4. Reiniciar la caja
5. Ciclo de HDMI

Si funciona el 1 o el 2, **el cliente puede curarlo solo** y esto pasa a ser un
watchdog de audio en M7 más una reconexión periódica en M8. Del 3 en adelante,
queda fuera del alcance de la app.

### Escalera de reinicio — resultado — 2026-09-23

Ejecutada por Edgar **con el desfase presente**:

| Paso | Resultado |
|---|---|
| 1. Salir del canal y volver a entrar | **sigue** — y también en otras apps, **incluida YouTube** |
| 2. Cerrar la app del todo con ATRÁS | **sigue** — también en las demás apps |
| 3. Apagar/suspender la caja con el mando | **se corrige** |

**Dos conclusiones, y la primera es definitiva.**

**El desfase es del sistema, no de ninguna app.** Que YouTube lo tenga al mismo
tiempo lo confirma por tercera vía independiente, tras el archivo local y la
prueba con VLC.

**La app no puede curarlo.** Soltar el `AudioTrack` no basta; matar el proceso
tampoco. Ya se había medido que al salir la salida entra en `Standby` a los 3 s,
y el paso 2 demuestra que **el reposo no limpia el estado**: hace falta que la
salida se **cierre**, no que se duerma. Eso ocurre al suspender el aparato o al
reenchufar el HDMI, y ninguna de las dos cosas está al alcance de una app
normal.

**Consecuencia para el producto.** Esto deja de ser un asunto del módulo y pasa
a ser una **limitación del dispositivo**. El objetivo de 48 h de uptime
continuo (§10) **no es alcanzable en esta caja** sin intervención externa.

**Lo que hay que averiguar antes de diseñar nada:** si la **ZTE ZXV10 B866V2**
—la caja mayoritaria del primer cliente, mismo fabricante de SoC— tiene el
mismo fallo. El archivo `sync-test.mp4` ya está hecho: basta copiarlo y
reproducirlo. Si la ZTE sale limpia, es un modelo; si sale igual, afecta a todo
el parque y condiciona el diseño desde ahora.

**Mitigaciones a evaluar cuando se sepa eso**, ninguna bonita: apoyarse en que
la caja se suspenda sola por inactividad, negociar firmware con el fabricante,
o descartar el modelo. Compensar con un retardo fijo **no sirve**: el desfase
crece con las horas.

**Estado:** causa cerrada, responsabilidad fuera del cliente. Mitigación
pendiente de la medición en la ZTE.

---

### El audio seguía sonando al salir al HOME — 2026-09-23

**Síntoma, visto por Edgar:** con un canal sintonizado, salir al lanzador de la
caja con HOME dejaba **el audio sonando**. Con ATRÁS sí cortaba.

**Causa raíz:** la limpieza colgaba solo del `DisposableEffect`, que se dispara
cuando el reproductor sale de la composición. Con ATRÁS el fragmento se
destruye y limpia; con HOME **solo se detiene**, así que el motor seguía vivo
sonando por encima del lanzador y consumiendo ancho de banda de un stream que
nadie veía.

**Cambio:** la reproducción se ata al **ciclo de vida**. `ON_STOP` detiene el
motor; `ON_START` lo prepara y arranca. En vivo no se almacena en segundo
plano: al volver se va al borde de emisión, no a lo que se perdió.

**Verificado por instrumentos:** reproduciendo `Standby:no`; tras HOME,
`engine.stop` y `Standby:yes`; tras ATRÁS, `Release` y `Standby:yes`.

**Pendiente de mirar con el mando:** al volver a la app desde el lanzador, la
navegación reabre en Inicio y no en el canal. Puede ser artefacto de relanzar
por `adb` en vez de con el mando.

**Estado:** cerrada.

---

### Estrellas HD no arranca con Media3 — 2026-09-22 — **abierta**

**Síntoma:** `test-sat77w-estrellashd-mp4` se queda en «Almacenando…»
indefinidamente. El decoder de video se inicializa
(`OMX.amlogic.avc.decoder.awesome2`, 75 ms) y el de audio también
(`c2.android.aac.decoder`), pero **no sale ni un frame**, y el motor **no
registra ningún error ni reintento**. Falla en silencio.

**Aislamiento:** de los seis canales, **es el único que falla**.

| Canal | Resultado |
|---|---|
| `estrellashd` 1440x1080 High@4.0 tt | **atascado, 0 frames** |
| `beisbol` 1280x720 Main@3.1 progresivo | en vivo |
| `discoveryhd` 1920x1080 tt | en vivo |
| `hbohd` 1920x1080 bb | en vivo |
| `mileniosd` 1024x576 progresivo | en vivo |
| `estrellassd` MPEG-2 | sin probar (ver defecto de foco) |

Eso descarta de entrada varias hipótesis: **no es el entrelazado** —
`discoveryhd` y `hbohd` son 1080i y funcionan— ni la codificación por campos,
que `hbohd` también tiene.

**Lo que distingue a este canal:** perfil **High** (los demás son Main),
1440x1080 **anamórfico 4:3** (el único HD que lo es), y `ffprobe` reporta
sobre sus segmentos `number of reference frames (0+5) exceeds max (4)` y
`mmco: unref short failure`. Puede ser un artefacto de analizar un segmento
aislado, o un problema real de gestión de referencias que el decoder por
hardware no tolera.

**Contexto previo que encaja:** `CHANNELS.md` ya registraba que la captura de
este canal falló (pendiente 14), que su pista de audio es intermitente
(pendiente 11) y que sus fps están en disputa. Es el canal problemático del
lineup y ahora hay un síntoma concreto.

**Evidencia nueva del overlay de M1 (2026-09-24), y es la mejor que hay:**

```
resolución          —          ← nunca se reportó formato de video
buffer              31584 ms   ← 31 s de datos almacenados sin problema
1er frame           —          ← nunca llegó
rebuffers           0
```

Almacena treinta segundos de datos y **nunca reporta un formato de video**. La
red, el playlist y el demuxado funcionan; lo que no produce salida es el
**decodificador**. Eso descarta la mitad del espacio de búsqueda.

**Hipótesis principal, sin confirmar:** flags del extractor de TS
(`FLAG_DETECT_ACCESS_UNITS`, `FLAG_ALLOW_NON_IDR_KEYFRAMES`) — que es
exactamente el pendiente 5 y el objeto de la fase **M4**, y que en HLS hay que
pasar vía `DefaultHlsExtractorFactory`. No se ha tocado nada: M0 no incluye
flags configurables y arreglarlo a ciegas violaría el Modo A.

**Descartado como causa:** el stream **sí** lleva audio y video en este momento
(140 y 178 paquetes en un segmento), así que no es la pista intermitente.

**Prueba de control pendiente:** reproducir el mismo stream con libVLC en la
misma caja. VLC descarga y demuxa, pero no pude determinar por registro si
pinta imagen, y `screencap` no captura la capa de video por overlay. **Requiere
mirar la pantalla.**

**Estado:** abierta. Va a **M4**.

---

### Defecto de foco en la fila de canales — 2026-09-22 — **corregido 26-sep, pendiente de validar con el mando**

Con el control, el foco no siempre entra en la fila de canales al abrir la
sección: se queda en la barra principal. Cuatro intentos de arreglo fallaron
(foco en la primera tarjeta, `focusGroup` en la fila, quitar la petición de
foco, y el patrón de grupo de `HomeFragment`).

**Error de método propio:** las medidas automáticas entran a la sección con un
**toque**, que no recorre el mismo camino de foco que el mando. Edgar sí pudo
abrir canales con el control, así que la medición y la realidad no coinciden y
la medición es la sospechosa. Se revirtió a la variante que él validó.

**Mitigación aplicada:** las tarjetas pasaron de 220x124 dp a 136x92 dp para
que los **seis canales quepan en pantalla sin desplazamiento**. La fila tampoco
desplaza el foco más allá de lo visible, y eso con ~120 canales es inviable.

**No se persigue más aquí:** la lista definitiva es **B2**, con grupos,
favoritos, último canal y entrada por número. El foco y el desplazamiento se
resuelven allí, sobre la estructura real y no sobre este andamiaje.

**Estado:** abierta. Va a **B2**.

---

### [M0] Andamiaje — 2026-09-22 → **cerrada 2026-09-23**

**Síntoma:** no había código. Cinco documentos y un zip con esos documentos.

**Cambio:**

- Fork fijado en **v0.19.10** (`984181a`), tag `upstream-base`. Toolchain
  anotado arriba. Plataforma `android-36` instalada.
- **APK de referencia del upstream sin tocar**, compilada e instalada en la
  caja antes de escribir nada. Es el *antes* contra el que se juzga el VOD.
- Módulo `livetv`: `LiveEngine` como interfaz, `Media3LiveEngine`,
  `LiveTuning` con todas las constantes, `LiveLog` con buffer circular
  exportable, `ChannelProfile` y `LanguageNormalizer`.
- Interfaz en `app/.../ui/livetv/`: `LiveTvFragment` y `LiveTvPlayerFragment`,
  sobre `JellyfinTheme` y `ui/base/`.
- Enganches: botón "TV en vivo" en la barra principal junto a Inicio y Buscar,
  y la fila del inicio redirigida a la sección nueva. Reutiliza la cadena
  `pref_live_tv_cat`, ya traducida: cero cadenas nuevas.

**Prueba (automatizada, previa a la de Edgar):** en la caja Skyworth YDA,
`beisbol` reproduce; después, una película del Jellyfin de pruebas arranca por
`CustomPlaybackOverlayFragment` → `PlaybackController` → `VideoManager` en
*direct stream*, decodificando por `OMX.amlogic.avc.decoder.awesome2`.

**Resultado medido:**

| | |
|---|---|
| Decoder de video | `OMX.amlogic.avc.decoder.awesome2` (**hardware**), init 49 ms |
| Decoder de audio | `c2.android.aac.decoder` (software), init 59 ms |
| `prepare` → primer frame | **~1.0 s** |
| Live offset obtenido | 10 515 ms (se pidieron 8 000) |
| Camino de VOD vs upstream | **diff vacío** |
| Archivos existentes tocados | 5, 37 líneas, solo cableado |

**Defecto encontrado y corregido en la misma fase:** el motor se construía dos
veces y la primera instancia se liberaba de inmediato, porque el
`DisposableEffect` dependía del `SurfaceView`, que llega en una recomposición
posterior. Desperdiciaba ~100 ms en cada entrada a un canal, que se pagan
directamente en el zapping. Corregido atando el motor al canal y entregando la
superficie por el `update` del `AndroidView`.

**Segundo defecto, encontrado por Edgar en la validación:** a los 5 minutos el
salvapantallas de la app tapaba el canal. Causa raíz: el reproductor en vivo no
tomaba el bloqueo del `InteractionTrackerViewModel`. La app ya trae el helper
`ScreensaverLock`, que `VideoPlayerScreen` usa con `enabled = playing`;
`LiveTvPlayerFragment` simplemente no lo usaba. Ver televisión **es** la
condición que el temporizador de inactividad interpreta como estar ausente.

A diferencia del VOD, en vivo el bloqueo dura toda la pantalla y no solo
mientras `playing`: no hay pausa, y durante un rebuffer por lluvia lo último
que debe ocurrir es que la imagen se sustituya por un carrusel de carátulas.

Verificado: **7 min 40 s continuos** con el canal en pantalla, pasado el umbral
de 300 s, sin salvapantallas. En esa misma ventana, **cero** errores de player,
reintentos de carga, frames perdidos y `BEHIND_LIVE_WINDOW`.

**Observación para M2:** el offset real quedó en 10.5 s sobre una ventana de
18.59 s en `beisbol`. Por encima de la mitad de la ventana, que es el techo que
fija `LiveTuning.TARGET_OFFSET_MAX_WINDOW_FRACTION` —hoy
`TARGET_OFFSET_WINDOW_WARN_FRACTION`, y no fija nada: avisa (pendiente 44)—.
En `beisbol` no molesta;
en `hbohd`, con 13.88 s de ventana, sí. Refuerza el pendiente 17.

---

#### Cierre — declarado por Edgar el 2026-09-23

**Criterios de `LIVETV_PLAN.md` M0:**

| Criterio | Resultado |
|---|---|
| El canal reproduce | imagen correcta, arranque rápido |
| Películas y series como en la APK de referencia | verificado en pantalla |
| Versiones fijadas y anotadas | v0.19.10 · Media3 1.8.0 · Gradle 9.1.0 · Kotlin 2.2.21 |
| `git diff upstream-base..HEAD -- ':!livetv/'` | solo cableado, justificado abajo |

**Huella sobre el upstream al cerrar:**

```
camino de VOD .......... 1 archivo, 1 línea   (la excepción GPL-3.0 registrada)
cableado y navegación .. 7 archivos, 59 líneas
módulo + interfaz ...... 10 archivos, 1064 líneas  (todo nuevo)
```

Los 7 archivos son: registro del módulo, campos de `BuildConfig`, dos destinos
de navegación, el botón de la barra, la fila del inicio redirigida y el
recorte de códecs del perfil. Ninguno altera el comportamiento del VOD.

**Tres defectos encontrados durante la validación, corregidos y verificados:**

1. **El motor se construía dos veces** y la primera instancia se liberaba de
   inmediato, porque el efecto dependía del `SurfaceView`. ~100 ms
   desperdiciados en cada entrada a un canal, que se pagan en el zapping.
2. **El salvapantallas tapaba el canal a los 5 minutos.** El reproductor no
   tomaba el bloqueo del `InteractionTrackerViewModel`. Verificado: 7 min 40 s
   continuos sin salvapantallas, y en esa ventana cero errores, reintentos,
   frames perdidos y `BEHIND_LIVE_WINDOW`.
3. **El audio seguía sonando al salir al HOME.** La limpieza colgaba solo de la
   composición; ahora la reproducción va atada al ciclo de vida.

**Medido en la caja Skyworth YDA:**

| | |
|---|---|
| Decoder de video | `OMX.amlogic.avc.decoder.awesome2` (hardware) |
| Decoder de audio | `c2.android.aac.decoder` (plataforma) |
| `prepare` → primer frame | **~1.0 s** (objetivo de arranque: < 4 s) |
| Canales que reproducen | 5 de 6 |

**Lo que queda abierto y no es de M0:**

- **Estrellas HD no arranca** → **M4**. Único de los seis que falla; Discovery
  y HBO, también 1080i satelitales, van bien.
- **Desfase de audio creciente** → **fuera del cliente**. Demostrado del
  sistema con tres pruebas independientes; la app no puede curarlo.
- **Foco y desplazamiento de la fila de canales** → **B2**.

**Estado:** **cerrada.**

---

### [Previo a M0] Auditoría de documentos contra el Flussonic real — 2026-09-22

**Síntoma:** antes de escribir la primera línea de código se reverificaron los
seis canales contra el headend de pruebas. `CHANNELS.md`, que se declara
fuente de verdad, contenía cifras que no coinciden con lo que la app recibe.

**Hallazgos medidos:**

1. **Flussonic renumera los PIDs.** Los seis canales llegan con video `0xd3` y
   audio `0xdd` (+`0xde` el segundo). Los valores registrados — `0x3fd`/`0x3fe`
   en el mp2v, `0x101`/`0x102` en hbohd — eran del lado Astra. **Esto invalida
   la regla 5 de `CLAUDE.md` tal como estaba escrita:** el PID es un alias de
   la posición y no distingue el español del inglés en los canales de 70W. La
   clave de selección pasa a ser el idioma normalizado.
2. **Los conteos eran de cinco canales y son seis.** `hbohd-70w` entró al
   cerrar el pendiente #10 sin propagarse. Y el conteo de anamórficos estaba
   mal de origen: son **dos de seis**, no cuatro de cinco. Cambiaba el criterio
   de cierre de M5.
3. **La ventana DVR contradecía el `targetOffsetMs`.** Medida: 13.88 s en
   `hbohd` y 14.71 s en `discoveryhd`, los dos canales que llevaban
   `targetOffsetMs = 12000`. Quedaban 1.9 s antes de `BEHIND_LIVE_WINDOW`: el
   colchón contra la lluvia era lo que rompía el canal.
4. **El paso FFmpeg de la cascada de video nunca existió.** La extensión
   FFmpeg de Media3 es solo de audio.
5. **El fork base ya trae `media3-ffmpeg-decoder` (GPL-3.0)**, el mismo que
   `CLAUDE.md` §6 prohíbe, en `app/build.gradle.kts:161`. Viene de upstream y
   sirve al VOD.

**Decisiones tomadas:**

- **Audio a AAC en Flussonic, elevado a política.** Con ~120 canales la
  excepción caso por caso no escalaba. Caen la extensión FFmpeg, el NDK, la
  compilación nativa y el cumplimiento LGPL-2.1, y con ellos la preocupación
  por AC-3/E-AC-3 y la superficie de la prohibición de nombrar Dolby. M3 se
  reduce a la cascada de video.
- **`segment_count` de 6 a 12 en Flussonic.** Ventana de ~28 s, sin costo de
  CPU ni de latencia: el live edge no se mueve. Nueva regla: `targetOffsetMs`
  nunca por encima de la mitad de la ventana medida, verificada en runtime.
- **El GPL-3.0 heredado se decide en B7**, no antes: quitarlo choca con "el
  VOD queda intacto".

**Cambio:** los cinco `.md` corregidos. Sin código tocado — no había código.

**Resultado:** 31 correcciones. Pendientes 17 a 20 abiertos, #3 cerrado, #13
subido de B4 a M3, #14 y #16 ampliados.

**Estado:** cerrada.

---

### [M-7] Resiliencia ante lluvia — 2026-10-19

**Síntoma:** no había ninguno. La fase llevaba abierta desde el principio
porque sus tres ensayos nunca se habían hecho: todo lo que habíamos roto eran
cortes limpios, y la banda Ku no falla así.

**Hipótesis:** que el motor aguanta un camino degradado y una señal corrupta
sin cerrarse y sin que el abonado tenga que tocar nada.

**Cambio:** ninguno en el motor. Es una fase de medida. Lo único que se tocó es
utilería: `herramientas/lluvia.py`, que no podía apuntar la caja porque el
redirector de `sh -c "cat > …"` lo ejecutaba el shell de fuera —uid `shell`—
antes de que `run-as` cambiara de identidad (`e48a294`).

**Prueba:** la Skyworth, APK de depuración —`configUrlOverride` solo funciona
sobre un paquete depurable—, con la pasarela de `lluvia.py` en medio y el
golden sample servido en bucle. Edgar mirando la pantalla en cada ensayo.

**Resultado:**

| ensayo | medido | en pantalla (Edgar) |
|---|---|---|
| corte de 5 min, ×2 | 284 s atascado, escalón 11, imagen a los **7 s** de volver la señal. Idéntico las dos veces | congela unos segundos, negro, «sin señal, reconectando», vuelve sola. «No parece que haya que hacer nada» |
| golden sample, Media3 (H.264) | 0 rebuffers | bloques de basura, **sigue** |
| golden sample, libVLC (MPEG-2 SD) | 1 rebuffer; `playing silence`, buffers tirados, `pts_delay` a 1000 ms | se pixelea a ratos, audio **cortado**, **sin desfase**, sigue |
| tramo IP al 5 % | 1 segmento perdido en 2,5 min | — |
| tramo IP al 30 % | 19 caídas, 3 `load.retry` con `HttpDataSourceException`, 0 paradas | — |

El golden sample lleva 816 paquetes TS perdidos (1,53 %) en **7 ráfagas de
120**, más 168 con bits cambiados, PAT y PMT respetados, semilla `20261014`:
repetible byte a byte, así que cualquier versión futura se compara contra
exactamente la misma avería.

**Los 7 s no cumplen el objetivo de §10 y no hay que leerlos así.** La pasarela
deja de contestar con el headend sano detrás, así que al reabrir hay contenido
inmediato; un corte real de la fuente es más lento **por el lado del servidor**
—Flussonic tarda ~15 s en reconstruir el playlist, que es lo que §10 ya declara
inalcanzable—. Lo que estos 7 s demuestran es que **el cliente no añade retraso
propio**.

**Y el ensayo que pedía el plan no muerde.** `--perdida 5` sobre segmentos es
un segmento cada 2,5 minutos: con 13 s de buffer y reintentos infinitos, eso no
prueba resistencia, prueba que no pasó nada. Queda escrito para que nadie lo dé
por superado sin subir la dosis.

**Lo que esta fase descubrió sin buscarlo:**

1. **El aviso culpaba al clima de cualquier fallo.** Con la red cortada entera y
   el servidor apagado, la barra decía «Señal débil por condiciones
   climáticas». `CausaDeFallo.SENAL` es **cualquier** error de E/S. Cambiado a
   «Recuperando la señal…» por decisión de Edgar —un mensaje aplicable a
   situaciones generales— en `0a4c7fc`.
2. **La APK de depuración llevaba 92 h viva** latiendo cada 2 s en segundo
   plano. Sus líneas caen en el mismo `logcat` y `analizar-log.py` no mira el
   pid: habría mezclado dos sesiones en el remojo sin que nada lo delatara.
   Comprobación nueva antes de cualquier remojo:
   `grep -oE "livetv +\([0-9]+\)" crudo.log | sort -u` debe dar **una** línea.
   Pararla liberó 69 MB de RAM, así que la RAM libre del remojo del 14-oct
   estaba medida con la otra app encima.
3. **HBO HD real: 120 s, 0 rebuffers, 0 intervenciones del vigilante**, con
   `tunneled=true` y `bitrate=3,53 Mbps`. Es la primera medida continua de
   contenido de cine a 1080p en esta caja y sale limpia. Edgar: «funcionando
   excelente».

**El pendiente 12 sale de M7** y no se midió. Cuatro montajes seguidos
fingieron el fallo que buscaban —duración anunciada distinta de la real,
emisión agotada que Media3 lee como `PlaylistStuckException`, y una ventana que
miraba al futuro en vez de al pasado, que deja al reproductor sin un segundo de
margen—. Los cuatro los cazó el **canal de control**, no el experimento. El
número que lo zanjó fue externo: el HBO real da 0 rebuffers donde mi montaje
daba 6.

**Estado:** cerrada.

---

### [M-8] Zapping: 56 cambios de canal medidos, y el instrumento tenía una trampa — 2026-10-20

**Síntoma:** M8 pedía 50 zapeos y solo había **4 muestras**, de una tarde suelta.

**Hipótesis:** que el zapping cumple los objetivos de §10.

**Cambio:** ninguno. Medición.

**Prueba:** APK de **release** `0.1.0-rc.1` compilada del HEAD de hoy, contra el
site de pruebas por el registro —sin `configUrlOverride`, camino de producción—.
Zapeo real con las flechas **dentro del reproductor**, que es como zapea un
abonado, no volviendo a la lista. 56 cambios automatizados por `adb`, 7 s entre
cada uno.

**Resultado:**

| motor | qué mide su `frames.first` | n | p50 | p95 |
|---|---|---|---|---|
| Media3 | fotograma **pintado** (`onRenderedFirstFrame`) | 49 | **1 459 ms** | **1 744 ms** |
| libVLC | salida de vídeo **creada** (`Event.Vout`) | 7 | 226 ms | 610 ms |

**Contra §10, con los 49 comparables: p50 y p95 por debajo del _objetivo_**
—< 2 000 y < 3 000—, no solo del aceptable. Un único valor por encima de 2 s en
los 49: `canal22sd`, 3 055 ms. Por canal, medianas de 1 440 a 1 735 ms.

**Y la trampa, que es lo que más vale de esta medida.** El primer cálculo dio
p50 = 1 452 ms mezclando los dos motores, y era mentira por abajo: los 7 zapeos
de `estrellassd` —MPEG-2, que en esta caja va por libVLC porque su decoder está
vetado— aportaban valores de 185 a 721 ms que **no son el primer fotograma**.
Los dos motores emiten el mismo evento con el mismo nombre para momentos
distintos. Queda como pendiente **81**, y no es cosmético: los SD MPEG-2 de
cualquier site con cajas sin ese decoder van todos por libVLC, así que el
zapping del caso mayoritario está **sin medir** y el número que saldría parece
excelente.

**Lo que costó llegar hasta aquí, por si alguien repite el experimento:**

- **el primer intento midió 3 de 50.** Zapear hacia abajo llega al canal
  `universal`, que está marcado «sin señal», y eso **expulsa del reproductor**
  (pendiente **82**);
- **el segundo midió 0 de 90.** Al quedar fuera del reproductor, las flechas
  navegan la lista, salen de TV en vivo y acaban en el VOD: la caja terminó en
  la ficha de una película;
- el tercero funcionó acotando el recorrido a una ventana de canales sin
  ninguno no disponible. **El orden de zapeo es el del catálogo ordenado por
  número**, no el de los grupos de la pantalla, y eso hay que mirarlo antes de
  elegir la ventana.

**Lo que queda de M8:** el remojo de 48 h sobre la release, arrancado el 20-oct
a las 19:04 UTC con `mileniosd` —el mismo canal de los remojos de 9,3 h y
36,1 h, para que las tres series se comparen—. Se cumplen el 22-oct a las 19:04.
Comprobado antes de arrancar que **late un solo proceso**, que es la trampa que
casi arruina el remojo del 19-oct.

**Estado:** cerrada el 22-oct con el remojo de 51,0 h — ver la entrada
«El remojo de 48 h: cumplidas, y el instrumento que yo mismo elegí mal».

---

### [B-4] La sección gastaba el 49 % de la pantalla antes de enseñar un canal — 2026-10-21

**Síntoma:** medido en el emulador `api22tv` —1920×1080 a densidad 320, el
mismo lienzo de 960×540 dp que la Skyworth—, leyendo la captura fila por fila:
la primera tarjeta de canal empezaba en el **dp 264 de 540**. Entraban una fila
y media. Y con un site sin logos —el caso normal al arrancar— «Estrellas HD»
(101) y «Estrellas SD» (102) pintaban las dos `EST`, pegadas, indistinguibles
sin leer el nombre de abajo.

**Hipótesis:** no había una sola causa grande sino cuatro pequeñas sumadas:
24 dp de relleno superior que no separaban nada —la barra principal ocupa 95 dp
pero su tinta acaba en el 67, así que ya había 28 de aire—, una línea de
programación de dos renglones (52 dp), 26 dp entre filas con un paso de fila de
176, y 46 literales de color sin escala que hacían que nada se alineara.

**Cambio:** seis commits, todos Modo B, ninguno toca decodificación, red,
buffers, render ni recuperación.

| | qué | dónde |
|---|---|---|
| F0 | `LiveTvPaleta`: 46 literales y 18 valores → una escala con nombres | `LiveTvPaleta.kt` + 10 archivos |
| F1 | cabecera y programación en una banda; velo en el borde de la lista | `LiveTvFragment.kt`, `LiveTvChannelGrid.kt` |
| F2 | sin logo manda el número; estados; progreso con el acento | `LiveTvChannelCard.kt`, `LogoDeCanal.kt` |
| F3 | contraste contra el fondo real; el acento, un solo trabajo | `config/Brand.kt`, `LiveTvChannelGrid.kt` |
| F4 | vacío, error y carga con forma de pantalla | `LiveTvFragment.kt` |
| F5 | medir los seis caminos de foco y escribir esto | — |

**Prueba:** emulador `api22tv`, una captura por caso, leídas fila por fila con
el medidor de bandas (`scratchpad/medir_png.py`). Los seis caminos de foco, con
flechas del mando y localizando el borde blanco de la tarjeta enfocada por
píxel, no a ojo.

**Resultado:**

| | antes | ahora |
|---|---|---|
| primera tarjeta | 264,0 dp | **202,0 dp** |
| filas completas | 1,5 | **2 + el título de la 3.ª** |
| 101 contra 102 | las dos `EST` | **101 y 102**, 34 sp |
| literales de color | 46, 18 valores | 0 fuera de la paleta |

Los seis caminos de foco, medidos sobre la captura (dp de la tarjeta enfocada):

| camino | resultado |
|---|---|
| arriba desde la lista | «Buscar canal», ninguna tarjeta enfocada |
| abajo desde la cabecera | primera tarjeta, y=203,5 |
| derecha de más al final de fila corta | se queda en la 2.ª, x=238 |
| izquierda de más al principio | se queda en la 1.ª, x=54 |
| abajo desde el extremo derecho | 2.ª tarjeta de la fila de abajo, x=238 |
| volver a entrar | el último canal visto, 402, desplazado a la vista |

**Cuatro cosas más que la medida sacó a la luz, y no eran el objetivo:**

- **dos grises no pasaban el contraste.** `#7D8187` daba 4,86:1 sobre la
  sección y **4,34:1 sobre una tarjeta**; `#6E7278`, 3,93 y 3,52. El mínimo
  para texto es 4,5;
- **el acento validaba su contraste contra negro puro** y el fondo de la
  sección es `#101010`: un color que pasaba justo con 3,00 valía 2,72 donde se
  ve. Corregido, con prueba (`#5A5A5A` pasaba y ya no);
- **`unavailableMessage` llegaba del `config.json` y no se enseñaba nunca** en
  la sección, solo dentro del reproductor. Ahora se lee con el foco encima;
- **la pastilla decía «canales de prueba» sin ninguno.** Con la lista de
  arranque vacía —que es como se compila el APK de Play— aparecía encima de la
  pantalla que explica que no se pudo cargar la lista. Salió al provocar ese
  estado a mano.

**Lo que queda, y por qué no entró:** la parrilla, que es otra pantalla y ya
está diseñada en el sistema de diseño; los 95 dp de la barra principal, que es
la de Inicio y Buscar y tocarla cambia tres pantallas; y el velo de la lista,
que suaviza el corte de una fila al desplazarse pero **no alcanza a tapar el
nombre de un canal cuya tarjeta ya salió** —queda 20 dp por debajo del corte—,
visible al final de la lista, donde no se puede desplazar más.

**Una afirmación del plan era falsa y se corrige aquí.** El plan decía que la
escala de tipos del sistema de diseño estaba escrita en píxeles de pantalla y
que su título de programa, 18, eran 9 sp en la caja. **No.** Los números de ese
sistema son dp y sp: su `space3xl` de 48 es el margen de 48 dp de la sección y
su `shapeMedium` de 12 es el radio de 12 dp de la app. Salió al ir a corregirlo
y comprobar las unidades contra la fuente, que es donde debería haberse
comprobado antes de escribirlo. Lo que sí estaba por debajo del suelo de 16 sp
era `ltv-meta`, que lleva las horas, en 14. Corregido en el sistema y en el
plan publicado. De paso, la parrilla de ese sistema son **8 dp por minuto y una
columna de canales de 264 dp**, no la mitad.

**Lo que no puede validar el emulador:** cómo se siente recorrer 120 canales
con el pulgar en una flecha, y nada que pase encima de vídeo. Eso es pantalla
de Edgar.

**Estado:** cerrada

---

### [M-8] El remojo de 48 h: cumplidas, y el instrumento que yo mismo elegí mal — 2026-10-22

**Síntoma:** ninguno. §10 pedía **> 48 h de uptime continuo** y ningún remojo
había pasado de 36,1 h. Era la última fila de la tabla sin cumplir.

**Hipótesis:** que la release aguanta 48 h sin degradarse.

**Cambio:** ninguno. Medición.

**Prueba:** APK de **release** `0.1.0-rc.1`, el mismo canal `mileniosd` de los
remojos de 9,3 h y 36,1 h para que las tres series se comparen, arrancado el
20-oct a las 19:04 UTC en la Skyworth. Tres instrumentos a la vez: el logcat
filtrado (`capturar.sh`), tres cifras de `dumpsys meminfo` cada 10 min
(306 muestras) y el **volcado entero** de `muestrear-memoria.py` cada 5 min
(610 muestras). Cortado a las **51,0 h**.

**Resultado — los objetivos de §10:**

| métrica | medido en 51 h | objetivo |
|---|---|---|
| uptime continuo | **51,0 h**, un solo PID (14451) | > 48 h ✅ |
| cortes | 26 → **0,5/h** | < 1/h ✅ |
| ratio de rebuffer | **0,03 %** | < 0,3 % ✅ |
| primer fotograma | **1 496 ms** | < 4 s ✅ |
| recuperación tras corte | 14 s, 2 s, 2 s, 2 s | < 15 s aceptable ✅ |

91 679 latidos = 3 056 min de reproducción sin un hueco. CPU mediana 6 %, p95
6 %. Buffer mediana 13,8 s, p5 10,5. Cuatro atascos del vigilante, los cuatro
recuperados solos; uno llegó al escalón 2 (`rehacePreparacion`), los otros tres
se arreglaron con un salto al borde. Cero cuelgues, cero ANR, ningún
`lowmemorykiller` sobre nuestro proceso —los seis avisos del log son de otros
procesos del sistema (PIDs 20843, 2340, 15732)—.

**Lo que esto NO dice:** nada sobre «crash-free sessions > 99,5 %». Es **una**
sesión con cero cuelgues; de n=1 no sale un porcentaje. Y sigue siendo **un
solo modelo de caja** (§9).

**El pendiente 79 se confirma en una segunda serie independiente.** Su
enunciado —el heap nativo acumula ~1,7 MB/h de asignaciones vivas y frías— se
midió el 15-oct sobre 36,1 h. Aquí, 51 h después y con otra serie:
`NativeHeap.heapAlloc` **39,6 → 127,1 MB**, **+1,72 MB/h** (contra +1,77
entonces), `heapSize` 71 → 151 MB acompañando, y el `SwapPss` del proceso
**6,3 → 85,8 MB**: el kernel se lleva a zram lo que no se vuelve a tocar. La
proyección que el 79 escribió —«a 48 h serían ~120 MB»— salió **121,8 MB a la
hora 48**. Dos remojos, misma pendiente, predicción cumplida.

**Y el heap java se cierra: está acotado por construcción.**
`DalvikHeap.heapAlloc` sube de 14,8 a 34,5 MB y se **aplana en la hora 12**,
donde no se mueve ya de 34,4-34,8 en las 39 h restantes. Es el anillo de
diagnóstico de `LiveTuning.LOG_RING_CAPACITY` llenándose, exactamente como se
sospechaba el 15-oct: crecimiento con techo, no fuga.

**Dos lecturas mías de hace siete horas, a las 44 h, eran falsas. Las dos por
mirar la columna equivocada, y las dos las corrijo aquí porque es donde se
escribieron.**

- Dije que **«el heap nativo es un diente de sierra acotado, suelo 31-35 MB,
  +0,32 MB/h»**. Estaba leyendo `Native Heap` **PSS**, que es solo la parte
  residente: oscila porque el kernel swapea, no porque la app libere. La
  columna que manda es `heapAlloc`, que es la que el 79 ya decía que hay que
  leer, y esa no tiene diente ni techo en 51 h.
- Dije que **«los peldaños del PSS caen en los sucesos del vigilante, tres de
  tres, y el tamaño escala con el escalón»**. Miré las ventanas de los tres
  sucesos y nunca pregunté lo contrario: cuántos peldaños ocurren **sin**
  suceso. Son **15 peldaños de más de 3 MB en las 51 h, y 11 no tienen ni
  corte ni vigilante**; y al revés, solo **4 de los 26 cortes** caen en una
  ventana con peldaño. Con 15 ventanas de 10 min sobre 3 056 min, el azar ya
  daría ~1,3. No hay relación medida. El instrumento podía enseñármelo y no lo
  apunté ahí.

Lo que de verdad explica el PSS de 177 → 253 MB es aritmética de contabilidad:
en este build la fila `TOTAL` **suma el SwapPss** (167 MB residentes + 86 MB en
zram), y por debajo, `.so mmap` cae de 23,2 a 3,7 MB y `.dex mmap` de 30,8 a
13,4 porque las páginas de código se van desalojando. La app no ocupa 253 MB de
RAM: ocupa ~167 y tiene 86 comprimidos.

**Lo que no se pudo medir y por qué:** el sitio de la asignación nativa. En la
release, `/proc/<pid>/fd`, `/proc/<pid>/maps` y `smaps` no son legibles por el
shell sin root, y `--unreachable` ya dio 132 bytes el 15-oct: no hay nada
inalcanzable que buscar. Hace falta `libc.debug.malloc.options=backtrace` con el
proceso reiniciado, que es el experimento aparte que el 79 ya pide.

**La caja de Edgar queda restaurada** —`sleep_timeout` 28800000, salvapantallas
activo, `screen_off_timeout` 600000— y los dos muestreadores, parados.

**Y el vuelco de PTS deja de ser una inferencia.** El remojo cruzó las 26,5 h
y `pts.posibleVuelco` salió **cero veces**. El instrumento no estaba ciego: el
mismo `onPositionDiscontinuity` clasificó **25 discontinuidades** como
`salto.aterrizaje` en esas horas, así que se ejecutaba y ninguna tenía la firma
de los 33 bits. Lo que sigue sin decir es que el vuelco **ocurriera** —el PTS
crudo de Flussonic no se lee desde la API—: es la ausencia medida del síntoma,
no la presencia medida del suceso.

**Estado:** medida y completa en sus tres criterios, **pendiente del visto
bueno de Edgar**, que es lo que cierra una fase de Modo A (§3). Las dos pruebas
que M8 le pedía —un canal 48 h continuas y 50 cambios de canal seguidos— las
hizo `adb`, no él delante de la tele. Lo que queda sin medir de la fase es el
**zapeo repetido**: las dos series de memoria son de un canal fijo.


### [B] Un abonado suspendido veía la pantalla del código — 2026-10-28

**Síntoma:** la caja de un abonado suspendido enseña «Activa tu televisión» y
un código, una y otra vez. Lo vio el panel de abonados en la Skyworth (su
`PETICIONES.md`, A3) y de ahí salió su petición A4. El abonado lo lee como
«hay que activar la caja otra vez», llama a su proveedor a pedir un código en
vez de a pagar, y si se lo dan entra con **otra** sesión y el panel ve un
dispositivo de más.

**Hipótesis:** el servidor del ISP distingue tres cosas y la app las trataba
como una. `SessionRepository.setCurrentSession` atrapaba `ApiClientException` a
secas, así que un **403** —contrato suspendido, el token sigue vivo—, un
**401** —baja— y un **«no contesta»** acababan los tres en el mismo
`destroyCurrentSession()` y en la misma pantalla.

Y había una razón de fondo para que no se arreglara donde parecía:
`AuthenticationRepository.authenticateToken` **sí** separa `TimeoutException`,
pero su `catch` no llega a ejecutarse nunca, porque `setCurrentSession` hace la
misma llamada antes y se come el motivo.

**Medido antes de tocar código**, contra Jellyfin **10.11.11 y 12.0.0** —no
sólo la demo—, tres llamadas por estado y cuatro rutas (`/Users/Me`, `/Items`,
`/Sessions` y una pública), reutilizando el token de una caja ya autenticada,
sin volver a entrar:

| Estado del abonado | `GET /Users/Me` | su dispositivo |
|---|---|---|
| activo | 200 | registrado |
| suspendido (horario que no cubre ninguna hora) | **403** | sigue registrado |
| reactivado, con el mismo token | 200 | registrado |
| baja (`IsDisabled`) | **401**, también al reactivar | borrado |

Que el token se reutilice sin reautenticar es lo que prueba que la política se
evalúa **en cada petición**, y es lo que hace posible el pendiente 84.

**Dos cosas que la medición del panel no tenía:**

- **al administrador no le aplica.** Una muestra, 12.0.0: con el horario puesto,
  un token de administrador que ya existía siguió contestando 200, y sólo el
  inicio de sesión nuevo dio 403. Sólo mordería si un site diera permisos de
  administrador a un abonado — que es justo lo que evita dar de alta desde el
  panel. Obligó además a crear un abonado de prueba para medir en la caja: la
  Skyworth está dentro como `test`, que es el administrador;
- **el hueco del VOD es peor de lo anotado.** `GET /Videos/{id}/stream?static=true`
  contestó **206 sin ningún token**, 3 de 3, en **las dos versiones** y en los
  **tres** estados, baja incluida. Suspender no para una película, ni una ya
  empezada ni una nueva. No es algo que la APK pueda arreglar, y contesta por
  API la fila que A3 tenía como «sin medir».

**Cambio:** se propaga el motivo en vez de añadir otro `catch`.
`setCurrentSession` devuelve `SessionOutcome` en vez de `Boolean`;
`auth/model/SessionFailure.kt` clasifica la excepción; `ServiceSuspendedState`
es nuevo y `ServerUnavailableState` ya existía y ya se pintaba bien — lo que
faltaba era llegar a él. En `ServerFragment` el aviso es un diálogo que además
**vuelve a preguntar solo cada 2 min** mientras está en pantalla.

El mapeo de excepciones está **leído del bytecode** de
`jellyfin-api-okhttp-jvm` 1.7.1, no supuesto: `ConnectException`,
`InterruptedIOException` y `UnknownHostException` se convierten **las tres** en
`TimeoutException`, que hereda de `ApiClientException`. Por eso el segundo
arreglo —que nadie había pedido— importa: una caja encendida antes que su
router perdía la cuenta igual que una dada de baja.

Se sigue destruyendo la sesión también con el 403: con un token que el servidor
rechaza no se entra a nada. Lo que eso **no** hace es borrar el token guardado
—sólo «Cerrar sesión» lo borra—, y es la razón de que el abonado reactivado
vuelva a entrar sin código.

**Prueba:** en la Skyworth, con un abonado **no administrador** creado y
borrado para esto, contra el Jellyfin 12.0.0 de la oficina. Tres casos:

| Caso | Lo que hizo la caja |
|---|---|
| suspendido, elegir al abonado | **«Servicio suspendido. Comunícate con tu proveedor»**, sin pantalla de código |
| reactivar, sin tocar el mando | **entró sola a los 91 s** (el reintento es de 120 s) |
| baja (`IsDisabled`), elegir al abonado | **la pantalla del código**, que es lo que A4 pide que siga pasando |

Más seis pruebas unitarias de la clasificación
(`app/src/test/kotlin/auth/SessionFailureTests.kt`) y `comprobar.py` en verde
con la categoría nueva.

**Lo que no se midió:** el arranque automático. `restoreSession` sigue sin
emitir estado —descarta el `SessionOutcome`—, así que al encender, una caja
suspendida cae en la lista de usuarios **sin mensaje**, y el aviso aparece al
elegir al abonado. Es exactamente el flujo que A3 observó y lo que A4 pide, así
que se deja; si alguna vez molesta, el dato ya está disponible en ese punto.

**Resultado:** A4 cerrada y con ella el punto 3 de A2. El punto 2 queda como
pendiente 84, que es Modo A.

**Estado:** cerrada en lo medible por aquí, **pendiente del visto bueno de
Edgar para el VOD**. Es la primera vez que §4.7 admite lógica en una pantalla
compartida: el invariante no se rompe —las películas se reproducen igual— pero
el camino de **entrada** cambia para todos los usuarios en dos casos, y eso se
valida en pantalla, no por lectura.

---

### [A] El ABR deja de estar prohibido, y los valores de fábrica son de VOD — 2026-11-02 → **pendiente de validar en pantalla**

**Decisión de Edgar**, y revierte la prohibición de `CLAUDE.md` §6: el motor
debe elegir la calidad que la red del abonado aguante, como cualquier
reproductor.

**No había nada que implementar, y eso es el hallazgo.** Media3 hace ABR de
fábrica, y ya estaba ocurriendo en campo sin que nadie lo hubiera afinado. §6
prohibía *implementarlo* y encargaba al headend servir una sola calidad; el
primer lineup del site de los probadores no lo hizo y nadie se enteró hasta
mirar la caja.

**Instrumento y muestras.** Skyworth YDA, canal `estrellasabr` por **internet**
—primer dato del proyecto fuera de LAN—, build de **depuración** en primer
plano. Los latidos del anillo (42 retenidos de una sesión de 65,2 min, contador
en n=1957) y `dumpsys media.metrics`, que guarda las dimensiones de cada
decodificador al liberarlo. Las sesiones con resolución son del build de Play,
**tres**; la sesión en curso no se pudo leer porque con tunneled encendido ni
`dumpsys media.codec` ni la capa de SurfaceFlinger ven nada
(`geomBufferSize=[0 0 -1 -1]`) — el instrumento está ciego al fenómeno, §6
otra vez.

| hora | resolución | duró |
|---|---|---|
| 16:25:16 | **1280×720** | 11 s |
| 16:27:32 | **1024×576** | 124 s |
| 16:35:03 | **1024×576** | 319 s |

Con `maxwidth=1280 maxheight=720` en las dos de 576p: el decodificador
configurado para conmutar dentro de la misma instancia, **con tunneled
activo**. Es la prueba de que el camino existe en esta caja — una caja, un
modelo.

**Por qué no sube, con los números.** `AdaptiveTrackSelection` (leído en la
fuente de 1.8.0, no recordado) pide para subir
`min((hastaElDirecto − unSegmento) × 0,75 ; 10 s)`. Medido: 11,8 s hasta el
directo, segmentos de 2,8 s → **umbral 6,75 s**, y el buffer va en sierra de
**5,0 a 9,0 s, media 6,9**. Cruza la línea en los dos sentidos cada pocos
segundos. Bajar no tiene freno: aplazarlo pide 25 s de buffer. Y el ancho de
banda no era el límite — 6,8–10,6 Mbps medidos para un stream de 3,2 de pico,
del que el 0,7 de fábrica además descartaba el 30 %.

**El cambio:** fracción al directo 0,75 → **0,35** (umbral 3,15 s, bajo el valle
de la sierra) y fracción de ancho de banda 0,7 → **0,8**, por nuestra propia
`AdaptiveTrackSelection.Factory`. Detrás de `abrAfinadoEnabled`, **apagado de
fábrica**. Descartado subir el offset a 16–20 s: lo mismo a cambio de ~8 s de
retardo y peor zapeo.

**Y el instrumento que faltaba:** el latido añade `calidades` y `umbralSubirS`
—el **techo** del umbral, calculado sin la duración del segmento, que no está
disponible ahí— sólo en canales con varias calidades. `abr.variasVariantes`
pasa a `abr.variasCalidades` y de aviso a información, con los parámetros en
uso. `LiveTuning.umbralSubidaMs` reproduce la fórmula de Media3 y tiene seis
pruebas propias, porque un número mentiroso en el diagnóstico es peor que no
tenerlo.

**El otro defecto del mismo día, y es del lineup, no de la app.** El canal
publicaba `video.m3u8`: dos calidades y los **audios multiplexados**, así que
Media3 exponía una sola pista en un canal con español e inglés. Medido sobre
`estrellasabr`: `index.m3u8` a secas apunta las variantes a `tracks-v1a1` y
`tracks-v2a1` —vídeo más el primer audio— y suma la copia a las dos
renditions; con **`?separate_audio=true`** pasan a `tracks-v1`/`tracks-v2`,
sólo vídeo, y quedan exactamente dos pistas. El lineup del site quedó con esa
URL. `INTEGRACION_CANALES.md` reescrito: el `filter=tracks:…` que antes se
exigía **ya no debe usarse**, porque mata el ABR.

**Dato nuevo de ventana:** `estrellasabr` sirve **14 segmentos de 2,8 s (~39 s)**,
`TARGETDURATION 3`, sin `EXT-X-SERVER-CONTROL`. §6 dice que los streams de
producción sin `segment_count` propio dan 4 × 5,5 s (~22 s) y de ahí sale el
techo de ~11 s para `targetOffsetMs`. Con 39 s ese techo no aplica, y conviene
revisarlo cuando se sepa qué plantilla usan los ISPs de verdad.

**Comprobado por aquí:** `:livetv:test` 426 pruebas en verde, `comprobar.py` con
sus siete comprobaciones —la c) cazó el interruptor a medio cablear y se
corrigió—, `:app:compileDebugKotlin` limpio, y §4.7 b) con la única excepción
registrada.

**Lo que hay que mirar en una tele, y es el motivo de que esto sea Modo A:** no
qué calidad elige, sino que **conmutar de resolución con tunneled encendido no
deje pantalla negra**. El contador de fotogramas no lo verá; hay que verlo.

**Estado:** implementado y apagado de fábrica. **Pendiente del visto bueno de
Edgar en pantalla** antes de volverlo el comportamiento por defecto.

#### La primera medición del ABR afinado no enseña ninguna mejora — 2026-11-02

Dos brazos en la misma caja, el mismo canal, el mismo build —la APK de
depuración con el interruptor— y la misma duración, uno detrás de otro:

| | **afinado ENCENDIDO** | **apagado (fábrica)** |
|---|---|---|
| duración | 4,2 min (126 latidos) | 4,1 min (124 latidos) |
| cambios de resolución | **2** | **2** |
| secuencia | 576p → **720p a los 1,9 s** | 576p → **720p a los 1,9 s** |
| después | sin más cambios | sin más cambios |
| rebuffers | 1 | 1 |
| `directoS` | 10,5–16,0 | 10,5–15,9 |
| `bufferS` medio | 6,0 | 10,0 |
| ancho de banda medio | 11 903 kbps | 11 635 kbps |

**No hay diferencia.** Con los valores de fábrica el motor sube a la mejor
calidad igual de rápido y se queda igual de quieto. La predicción de la entrada
anterior —que el freno de fábrica impediría subir— **no se reprodujo**: en los
dos brazos la subida ocurre a los 1,9 s, cuando el buffer todavía es pequeño,
así que el freno no estaba atando en el arranque. El modelo con el que se
justificó el cambio está incompleto.

**Dos errores de instrumento que esto destapó, y el segundo es mío de hoy:**

1. **`dumpsys media.metrics` no sirve para esto.** Reporta la configuración con
   la que se creó el decodificador, no la que acabó usando: Media3 cambia de
   variante **reutilizando la instancia** (`reuso=2` en el log), así que el
   contador del sistema seguía diciendo 1024×576 con la pantalla ya en 720p.
   Las tres resoluciones que se apuntaron esta tarde con él medían la elección
   **inicial**, y la conclusión «dos de tres sesiones corrieron en la variante
   baja» no se sostiene. El instrumento bueno estaba ya en la app:
   `video.formato` y `player.videoSize`.
2. **El parpadeo observado antes no era el estado estable.** Los cuatro cambios
   en tres minutos salieron de la sesión larga del build viejo, que llevaba
   **8 rebuffers** y excursiones de `directoS` de 10,3 a 57,9 s: una sesión
   perturbada. Atribuirlo al freno de subida fue inferir una causa de una
   correlación con un solo tramo.

**Qué queda en pie del trabajo:** el diagnóstico, que es lo que ha permitido
decir esto. `abr.variasCalidades` con los parámetros en uso, `calidades` y
`umbralSubirS` en el latido, y la línea de resolución por cada cambio dan la
historia de calidad de una sesión, que antes no existía.

**Qué no queda en pie:** la justificación del cambio. Se queda **apagado de
fábrica y no se promueve**. Una muestra por brazo, en una red que daba 11,8
Mbps para un stream de 3,2 de pico — o sea, sin estrés ninguno, que es el único
sitio donde estos dos números podrían notarse. O se mide con el ancho de banda
limitado a propósito y entonces se decide, o se retira.

**Estado:** implementado, apagado, **sin evidencia a favor**.

### [B] El selector de proveedor, recorrido entero en la caja — 2026-11-03

Primera validación en pantalla de la **ruta 1** de `docs/selector-de-proveedor.md`,
la que reconoce al abonado por la IP pública desde la que llama. Hasta hoy sólo
se había probado con `curl` contra el contrato.

Con la app recién borrada (`pm clear`) y un site dado de alta en el registro con
su rango de IP, la pantalla de alta ofreció el proveedor **sin que nadie
tecleara nada**, y al confirmar entró al Jellyfin y pintó la sección de TV en
vivo con la marca de ese site:

```
proveedor.respuesta porCodigo=false encontrado=true proveedor=<site>
catalogo.listo origen=RED canales=1 grupos=1 marca=<marca> marcaOrigen=registro
```

`marcaOrigen=registro` es la confirmación en campo de lo que decide
`LiveTvCatalog.kt:336` —`autorizacion?.brand ?: config.brand`—: **la marca del
registro gana a la del servidor de canales.** Eso es lo que permite que dos
sites compartan el mismo Jellyfin y el mismo servicio de canales y se vean como
dos proveedores distintos, que es exactamente para lo que hizo falta hoy.

**Lo que costó media hora, y no era de la app.** Un nombre DNS recién creado
resolvía en los autoritativos y en los tres resolutores públicos, y la caja
seguía sin conectar. Son dos cachés negativas en serie —la del resolutor de esa
red y la de `netd` en la propia caja—, las dos con el TTL negativo del dominio.
Está escrito en §7 del diseño, con la tabla y con la forma de vaciarlas, porque
le va a pasar a quien dé de alta el primer ISP.

**Dos cegueras del instrumental, medidas hoy:**

- **`run-as` no sirve contra el APK instalado**, que es *release* y no
  depurable. Una orden con `|| echo` detrás da el mensaje tranquilizador sin
  haber leído nada: así di por comprobado que la caja no tenía apuntado un
  registro de pruebas, y no lo había comprobado. Lo que sí vale en release es
  `logcat -s livetv`, porque `LogInitializer` planta el árbol de Timber **sin
  mirar `BuildConfig.DEBUG`**.
- **El buffer de `logcat` se da la vuelta en minutos** con el ruido de Play
  Services y YouTube. Lo que no se lea en el momento se perdió; el anillo de la
  app sobrevive, pero sólo se saca por el menú de desarrollador.

**De paso, un pendiente cerrado sin escribir código.** Quedaba por explicar por
qué una vez la app apareció resuelta al Jellyfin de la oficina con 12 canales y marca
«pruebas» en vez de al site que tocaba. No era el registro: la pantalla de
bienvenida enseña **«Servidores descubiertos»** con ese Jellyfin de la oficina,
encontrado por descubrimiento en la LAN, y está a una pulsación. Se vio en la
captura de la caja recién borrada.

**Estado:** cerrada. Falta el visto bueno de Edgar sobre la entrada al **VOD**
por este camino, que es lo que `CLAUDE.md` §4.7 exige de una pantalla compartida.

---

### [B] El último grupo de la guía: un nombre cortado y otro pegado al borde — 2026-11-03

Lo vio Edgar en la caja, con los 53 canales del site de los probadores: «hay
algunas partes que no muestra bien el nombre del canal, el último grupo». Son
**dos defectos distintos en la misma fila**, y los dos se ven en la captura del
grupo «Documentales» (801 «Discovery Home & Health», 802 «History»).

**1. El nombre no cabía y se cortaba.** La tarjeta mide 168 dp y el nombre iba
a una línea con elipsis: se leía **«Discovery Home & Hea…»**. De los 53 canales
le pasaba a uno —el más largo que cabe justo es «El Financiero Bloomberg», con
los mismos 23 caracteres pero glifos más estrechos—, así que es un defecto que
depende del lineup y que un site con nombres largos vería por todas partes.
Ahora el nombre va a **dos líneas**; la fila crece solo si alguno de sus
canales lo necesita, porque las tarjetas se alinean por arriba.

**2. El último grupo acababa pegado al borde de abajo, con la cola de la «y»
cortada.** La lista llega a su tope de desplazamiento y lo que sobra del último
elemento ya no puede subir. El arreglo es `contentPadding` en el `LazyColumn`,
**no un `padding`**, y la distinción es la que importa: un relleno abajo encoge
el alto de la lista y recorta justo por donde ya estaba recortando —por eso se
quitó del contenedor de la sección en su día—, mientras que el `contentPadding`
añade espacio *dentro* de lo que se desplaza, detrás del último elemento.

**Por qué no había salido antes.** Con los seis canales de desarrollo en uno o
dos grupos la lista **no llega a desplazarse**, así que nunca hay un «último
grupo» en el borde. Hizo falta un lineup de verdad —53 canales en 8 grupos— para
que apareciera. Es el mismo argumento de `PLAY.md` §7: publicar —o en este caso
cargar datos reales— es un instrumento de medida.

**Medido en la caja** (Skyworth, 1920×1080, APK de depuración instalada junto a
la de Play, que no se tocó), una captura antes y otra después de cada arreglo.
Modo B: no toca decodificación, red, buffers ni render.

**Estado:** cerrada.

---

### [B] La guía pasa a fichas, y la barra de canal se reordena — 2026-11-04

Lo pidió Edgar después de ver las dos propuestas del lienzo de diseño
(`https://claude.ai/artifact/WXYGApPAaMYxhZVzGyjf4Q`): «puedes implementar la B
y la barra de zapeo nueva». La **A** —lista de canales con un panel de
escenario al lado— queda descartada por ahora; esta entrada implementa la **B**.

**Qué estaba mal, y no era un defecto.** La guía funcionaba: cincuenta y tres
mosaicos con el número grande, el nombre debajo y el programa contado **una
sola vez**, arriba, para el canal que tuviera el foco. El problema es lo que
esa pantalla dedica a cada cosa: toda su superficie trabaja para decir el
número —que es lo único que el abonado ya sabe, porque acaba de marcarlo— y una
línea para decir qué están dando. Y los grupos cortos —«Documentales» y
«Películas» tienen dos canales— dejaban tres cuartos de fila en negro, que se
lee como «esto no acabó de cargar».

**Tres cambios, y los tres son de reparto del espacio:**

1. **La tarjeta pasa a ficha de 198×162 dp, cuatro por fila en vez de cinco.**
   El ancho sale de una cuenta y no de un gusto: 864 dp útiles, cuatro fichas y
   tres huecos de 24 dan (864 − 72) / 4 = 198. Dentro van la identidad arriba
   (el logo si lo hay, y si no el número, que es el caso de 52 de los 53
   canales del site de los probadores), la pista de progreso en medio y, abajo,
   **el nombre en dos líneas fijas y el programa en una**.

   Las dos líneas son fijas, no «hasta dos»: si la caja del nombre creciera
   solo cuando hace falta, el programa de una ficha quedaría a distinta altura
   que el de la de al lado y la fila se leería como una escalera.

   La línea del programa **solo se reserva si el site publica guía**. Con un
   site sin EPG —lo normal mientras un ISP monta su tubería— diría «Sin guía»
   cincuenta y tres veces; sin ella la ficha mide 145 dp.

2. **El encabezado de grupo lleva una línea hasta el borde y la cuenta de
   canales.** La línea es lo que cierra las filas cortas. La cuenta no es
   adorno: con la fila desplazable, el número es lo único que dice si a la
   derecha quedan dos canales o quince sin tener que ir a mirar.

3. **La barra de canal se reordena.** Lo que había ponía el logo en un cuadro
   de 84 dp a la izquierda —que en 52 de 53 canales enseñaba tres iniciales que
   no distinguen nada, «Estrellas HD» y «Estrellas SD» dan las dos `EST`— y
   amontonaba a la derecha dos relojes distintos: la hora que es y las horas
   del programa. Ahora la izquierda es **el número**, en un bloque de tamaño
   fijo para que al zapear no se mueva el nombre; la derecha es **solo el
   reloj**; las horas del programa bajan a la línea del programa, que es a lo
   que pertenecen; el progreso cruza la barra entera en vez del 72 %, y su
   relleno lleva **el acento del ISP** en vez de blanco — es el mismo color que
   viste la pista de cada ficha, y es lo que hace que las dos pantallas se lean
   como la misma app. Se añade la hora de lo que viene luego: «Luego Rescata mi
   restaurante 10:15 p. m.» dice si eso es dentro de dos minutos o de hora y
   media, que es justo lo que alguien decide mirando esa línea.

**Lo que esto deja desfasado y se corrige en el mismo commit:** el comentario
de `QueDanAhora` sostenía que el programa no cabe en la tarjeta. Era verdad con
168 dp. La línea de arriba **se queda** y no por inercia: en la ficha el título
va recortado a una línea y sin horas, y arriba cabe entero con la hora de
inicio, la de fin y los minutos que quedan. Son dos niveles de detalle, no el
mismo dato dos veces.

**Lo que cuesta.** El paso de fila sube de ~193-211 dp a ~222: se ve algo menos
de la segunda fila. Es el precio de que cada ficha diga qué están dando, y es
lo que se eligió al elegir la B.

**Medido en la caja** (Skyworth, 1920×1080, APK de depuración instalada junto a
la de Play, que no se tocó), contra el site de los probadores: 53 canales, 8
grupos, EPG real. Cuatro capturas — la guía desde arriba, el último grupo, la
barra al sintonizar y la barra al volver a ella. **Una caja y un lineup**, que
es lo único que hay (§9).

- la ficha del canal 801 **«Discovery Home & Health» cabe entera en una sola
  línea**, que es el nombre que el 03-nov se cortaba en «Discovery Home & Hea…»;
- el último grupo —«Documentales», 2 canales— cierra con su línea y su «2
  canales», y el borde de abajo deja ~22 dp de aire;
- la barra sale con el bloque «801», HD y ES, el reloj a la derecha, «El socio
  9:27 p. m. – 10:15 p. m.», «quedan 31 min», el progreso cruzando la pantalla
  y «Luego Rescata mi restaurante 10:15 p. m.».

**Lo que NO está medido, y conviene que se sepa:**

- **el contraste del progreso de la barra sobre vídeo claro.** El velo no se
  tocó —sigue el del 30-oct, con sus siete filas de texto medidas— pero el
  relleno pasó de blanco al acento del ISP, y eso no se ha vuelto a medir
  contra vídeo blanco. El argumento por el que no debería bajar es indirecto:
  §8 valida el acento contra el fondo oscuro de la sección al cargarlo, así que
  un acento que pase esa validación es necesariamente claro. **Es un argumento,
  no una medida.** Y con el site de los probadores no se puede medir: su marca
  es la neutra, o sea el mismo gris de siempre;
- **cualquier cosa sobre el vídeo**, porque con tunneled puesto `screencap` no
  lo ve (§6). Las dos capturas de la barra salen con el fondo en negro y eso no
  significa que no hubiera imagen;
- **cómo se ve con logos de verdad.** 52 de 53 canales no traen `logoUrl`, así
  que el camino «con logo» de la ficha y de la barra —el número que se va a la
  esquina y al lado del nombre— está escrito y compilado, no visto.

Modo B: no toca decodificación, red, buffers, render ni recuperación.
`comprobar.py` en verde, las dos comprobaciones de §4.7 sin novedades.

**Estado:** cerrada, a reserva de lo que Edgar vea en pantalla.

#### Dos cosas que vio Edgar el mismo día

**1. El anillo de foco perdía el trazo del lado de fuera en la primera ficha de
cada fila.** Confirmado ampliando el borde izquierdo del canal 101 en la
captura: el anillo se dibuja arriba, abajo y en las dos esquinas redondeadas,
y **falta la vertical izquierda**. La ficha enfocada crece un 4 % —unos 8 dp
de 198—, o sea que asoma 4 dp por cada lado; la primera de una fila empieza
justo en el borde de la lista y una lista perezosa recorta lo que se sale.

No se arregla con un `padding`, que encogería la lista y movería las fichas
hacia dentro. La guía se mide ahora **8 dp más ancha** de lo que le dan y se
coloca 4 dp a la izquierda, y esos 4 dp se devuelven como `contentPadding` de
cada fila: el recorte se va hacia fuera y las fichas siguen donde estaban.
Comprobado con el mismo recorte ampliado, que ahora enseña la vertical entera.

El caso del borde derecho **no se llegó a ver y probablemente no existía**: la
fila se desplaza sola hasta centrar lo que tiene el foco, así que la última
ficha visible por la derecha nunca se queda enfocada pegada al borde. La
holgura lo cubre igual por los dos lados.

**2. «La pista del progreso sale gris, en el lienzo era de un color
llamativo.»** No es un defecto: ese color **es la marca del ISP** y el site de
los probadores **no publica `brand`** —verificado con `curl` contra su
`config.json`: devuelve `null`—, así que la app cae a
`Brand.NEUTRA` y su `ACENTO_NEUTRO`, que es el mismo gris de la tinta
secundaria. Un site sin marca se ve monocromo a propósito (ver `LiveTvPaleta`).

**Y de paso cierra uno de los «no medidos» de arriba: el camino del acento está
ahora recorrido de punta a punta.** Se sirvió desde esta máquina una copia del
`config.json` de los probadores con `"brand": {"displayName": "Fibranet",
"accent": "#17B9A8"}` y se apuntó la APK de depuración ahí con
`configUrlOverride` (`shared_prefs/livetv.dev.xml`, por `run-as`). El acento
sale en los tres sitios y en ninguno más: el nombre de la cabecera, **la pista
de cada ficha** y **el relleno del progreso de la barra**. El override se quitó
y el site no se tocó.

**Lo que esto sigue sin medir** es el contraste de esa pista sobre vídeo claro,
por lo de siempre: con tunneled, `screencap` no ve el vídeo (§6).

---

### [B] El semáforo del progreso, probado y retirado el mismo día — 2026-11-04

Edgar pidió por la mañana que la pista cambiara de color según el avance
—verde hasta el 30 %, naranja hasta el 70, rojo a partir de ahí—, se
implementó y se vio en la caja, y **al verlo lo descartó**: «no me gustó, me
gustó mejor la barra solo en el color» del lienzo de diseño, o sea el acento
único del proveedor. Revertido en el mismo día (`git revert` de `e8275fcda`).

Se anota porque **la idea es razonable y va a volver a aparecer**, y conviene
que quien la retome sepa lo que ya se midió:

- **el rojo no puede ser el del directo.** `#E53935` da 2,99 de contraste
  sobre el surco de una ficha en reposo y **2,33** sobre el de una enfocada,
  los dos por debajo del 3:1 que pide WCAG 1.4.11 para un elemento gráfico
  contra lo que tiene al lado. Hay que subirlo a algo como `#FF6B5E`, y
  entonces **chocan dos rojos en la barra**: el punto del directo y el
  progreso casi acabado salen en la misma línea significando cosas distintas;
- **tres colores que pasan** el 3:1 contra los tres surcos reales (`#333334`
  en una ficha, `#434346` en una enfocada, `#383838` en la barra): verde
  `#35C26A` (5,45 / 4,26 / 5,07), naranja `#F0883E` (4,99 / 3,90 / 4,63) y
  rojo `#FF6B5E` (4,52 / 3,53 / 4,20);
- **cuesta legibilidad sobre vídeo claro.** Con el velo de la barra y vídeo
  blanco debajo, el relleno se distingue de su surco con 3,17 / 2,90 / 2,63
  según el color, contra los 6,3 del relleno blanco;
- **y se lleva por delante el único sitio de la guía con el color del ISP**,
  que es el argumento del blanco de marca: color donde significa algo. Ese
  acabó siendo el motivo de peso, aunque la decisión la tomó Edgar mirando la
  pantalla y no leyendo esto.

Lo que **no** se midió y seguiría abierto si vuelve: si el semáforo ayuda de
verdad a decidir qué ver. Lo que se juzgó fue cómo se ve.

**Y con la vuelta al acento, el site de los probadores pasa a tener marca.**
Hasta hoy servía `brand: null`, así que la pista salía con el `ACENTO_NEUTRO`
—el mismo gris de la tinta secundaria— y por eso el color «no se veía». Con el
visto bueno de Edgar se publicó `{"accent": "#17B9A8"}` en
ese site, por el camino del propio servicio (`Borrador.guardar` +
`Borrador.publicar` dentro del contenedor, que valida el color y deja copia en
`datos/historial/`), no editando el `lineup.json` a mano. El servicio lo
aprobó con 8,54 de contraste contra negro, muy por encima del 3 que exige.

**No se puso `displayName`**, que es la otra mitad de la marca: la cabecera de
la sección sigue diciendo «TV en vivo» —el nombre de la marca neutra— pero ya
en el color del site. Es lo que Edgar autorizó y nada más.

Verificado en la caja con el APK revertido: las 53 pistas y el progreso de la
barra en `#17B9A8`, y el punto rojo del directo sigue siendo lo único rojo de
la barra, que era el choque que el semáforo había creado.

**Estado:** descartada.

---

### [B] Fuera la fila de TV en vivo del inicio — 2026-11-04

Lo vio Edgar: «en la pantalla de inicio, debajo de los catálogos, hay un
apartado de TV en vivo y debajo un botón de Guía de TV en vivo; si eso ya lo
tenemos en la parte superior, está de más».

Lo está. Esa fila gastaba un renglón completo del inicio —cabecera «TV en
vivo» y **un** botón— para llevar exactamente adonde lleva el botón de la
barra principal, que **se ve siempre**: está en el inicio, en la sección y en
la búsqueda, y no depende de permisos ni de cómo tenga configurado su Jellyfin
el ISP (`MainToolbar.kt`, comprobado leyendo el diff: el botón no lleva
condición ninguna). Dos caminos al mismo sitio en la misma pantalla no son dos
opciones: es uno que sobra, y que empujaba «Recientes en Películas» media
pantalla hacia abajo.

`HomeRowsFragment` deja de componer esa sección —`HomeSectionType.LIVE_TV ->
Unit`— y con eso `HomeFragmentLiveTVRow` se quedaba sin usar, así que **se
borra** en vez de quedarse pudriéndose con un escuchador que nadie dispara.
`CLAUDE.md` §4.7 se actualiza en el mismo commit: la lista de enganches de
navegación nombraba ese archivo y ahora nombra su eliminación.

**Medido en la caja**, dos capturas: el inicio ya abre con «Mis medios» y
«Recientes en Películas» sin desplazarse, y desde la barra de arriba se sigue
entrando a la guía con ARRIBA y OK. Una caja.

**Lo que se pierde: nada que no esté a una tecla ARRIBA.** Si algún día el
inicio tiene que enseñar televisión, lo que corresponde es una fila **con
canales** del catálogo propio —la del pendiente B8—, no un botón.

Modo B. `comprobar.py` en verde.

**Estado:** cerrada.

---

## Una revisión a fondo, y la puerta que seguía abierta — 2026-11-04

Lo pidió Edgar: «analiza todo, verifica si encuentras fallos, cosas que no
deberían estar allí, un buen análisis, enfócate en general y en más detalle en
la zona de TV en vivo». Lo que salió fueron dos cosas de peso y una docena de
detalles. Las dos de peso primero.

### 1. La LiveTV de Jellyfin no estaba inalcanzable, y la puerta era más ancha que la que se cerró esta mañana

§4 regla 5 dice que el código viejo «se queda en el árbol pero inalcanzable».
No lo estaba. El camino, leído entero:

```
Inicio → fila de bibliotecas (homesection0, la de fábrica)
  → tile «TV en vivo» del Jellyfin del ISP
    → BrowseViewFragment, caso LIVETV  (showViews = true)
      → fila «Vistas»: Guía · Grabaciones · Programación · Series
        → ItemLauncher → Destinations.liveTvGuide
          → LiveTvGuideFragment.java   ← la guía vieja
```

Tres cosas lo hacían real. **`UserViewsRepository` no filtra `LIVETV`**, así
que esa biblioteca aparece en el inicio como una más —`unsupportedCollectionTypes`
solo trae `BOOKS` y `FOLDERS`—. Los otros tres botones de esa fila son
**grabaciones, programación y series**, o sea DVR, que §7 pone fuera de
alcance: exactamente los tres que `9ce55cf36` quitó de la fila del inicio el
02-oct y que seguían enteros por aquí. Y el tile se llama **«TV en vivo»**,
igual que el botón de `MainToolbar`: dos entradas con el mismo nombre a dos
secciones distintas en la misma pantalla.

**Medido, no supuesto**, con una muestra y un instrumento que podía decir lo
contrario: se le preguntó por HTTP al Jellyfin de la oficina —el de §9, el que
se usa a diario— y devuelve una vista `livetv` llamada «TV en vivo» con
`LiveTv.IsEnabled: true` y dos usuarios habilitados. El tile existe hoy. **Lo
que no se hizo fue verlo en pantalla**: la caja está apuntando al site de los
probadores y su sesión está cerrada, y probar credenciales contra un servidor
con contenido real no es una medida, es otra cosa. Así que el camino está
**leído en el código y medido por la API**, y queda pendiente de verlo.

`ItemLauncher` manda ahora el caso `LIVETV` a `Destinations.liveTv`. Eso es
literalmente lo que pide la regla 5 —«la fila del inicio apunta a la sección
nueva»— y deja los cuatro botones sin ningún camino que los alcance.

**Se redirige en vez de esconder la biblioteca**, y la alternativa se consideró:
quitar `LIVETV` de `UserViewsRepository` cerraba la misma puerta en una línea,
pero le borra del inicio algo que su proveedor configuró a propósito. Redirigir
no quita nada y cierra lo que hacía daño.

**Esto es lógica en un camino compartido con el VOD**, así que vale lo mismo que
para la puerta de la sesión del 28-oct: el invariante se mantiene —`MOVIES`,
`TVSHOWS` y `MUSIC` no se tocan, y `b)` sigue vacía— pero **exige que Edgar
compruebe en pantalla que sus bibliotecas de películas y series siguen
abriéndose igual**. Sin eso, esta entrada no está cerrada.

De paso, la sección del inicio que ya no dibuja nada deja de poder elegirse:
`HomeSectionType.LIVE_TV` pasa a `hidden` —Preferencias → Inicio seguía
ofreciéndola, y elegirla no hacía nada, porque esa pantalla pinta el enum
entero— y `homesection4` deja de traerla de fábrica, que era una de las diez
ranuras gastada en una fila vacía. El valor serializado `livetv` **no se borra**:
lo escribe jellyfin-web y puede estar guardado en la configuración de cualquier
usuario, así que se queda para poder leerlo e ignorarlo.

### 2. La dirección del segundo site estaba escrita en el repositorio público

`docs/prueba-cerrada.md` §6 lo prohíbe con una razón que no es la de siempre: en
ese site hay **contenido real cuyos derechos responde Edgar**, y el revisor de
Google entra por el demo precisamente para no verlo. Escribir la dirección deja
sin sentido la frase «ningún material de terceros» de las notas de acceso.

La IP del site de los probadores aparecía **dos veces en este archivo**, en las
entradas de hoy sobre el color de su marca. Las escribí yo esta mañana, en
`dc29e7557` y `5e13b5916`. Las seis comprobaciones de `comprobar.py` salían en
verde las dos veces, porque esa regla llevaba desde el 31-oct **sin
instrumento**.

Lo bueno es que `main` iba diez commits por delante de `origin/main`, así que
nada estaba publicado y se arregla editando el texto. Se repasaron los diez
commits pendientes buscando además correos de probadores, contraseñas y el
código del proveedor: no había nada más.

Y ahora hay instrumento. `comprobar.py h)` falla si aparece **cualquier IPv4
enrutable** en un archivo versionado, con tres excepciones escritas con su
motivo —1.1.1.1, 8.8.8.8 y 9.9.9.9, resolutores citados como ejemplo—. **No
lleva escrita ninguna dirección**, y es deliberado: un comprobador que guarde el
dato que prohíbe publicar es el mismo fallo con otro nombre. Busca la forma, así
que también pillará el site del ISP siguiente, que nadie ha escrito todavía.

**Y la primera versión del instrumento no servía.** Enumeraba a mano lo que
había que dejar pasar —privada, loopback, multicast, reservada, link-local— y se
probó con `203.0.113.7`, que es la red de documentación de la RFC 5737: salió en
**verde** y pareció funcionar. No funcionaba; `ipaddress` cuenta las redes de
documentación como privadas y ninguna de las negaciones las nombraba. Ahora el
filtro es `is_global`, que es exactamente la pregunta que esto quiere hacer, y
se verificó al revés con una enrutable de verdad, viéndola salir en rojo.

### 3. Detekt llevaba desde el principio sin que nadie lo mirara

539 avisos el 04-nov. No rompe la compilación y no estaba en `comprobar.py`, así
que era un montón que nadie abre. La mayoría es **ruido legítimo** —332
`MagicNumber` que son `dp` de Compose y divisiones por 1000 para formatear un
log, no sintonía de §5.7—, y por eso la comprobación nueva **no pide detekt en
verde**: pedirlo obligaría a callar reglas útiles para que el montón bajara.

Lo que `i)` pide es que no quede **código muerto** en `livetv/` ni en
`ui/livetv/`, que es lo que de verdad se colaba. Enterrados en esos 539 avisos
estaban los cuatro de abajo, todos del día anterior o de antes:

| | qué era |
|---|---|
| `HomeRowsFragment.navigationRepository` | inyectado y sin usar desde `f18ad1141`, el commit de esta mañana — el mismo que se justificaba diciendo que la clase borrada «se borra en vez de pudrirse» |
| `LogoDeCanal(tamano = 84.dp)` | parámetro público que el cuerpo no mira; quien lo leyera creería que dimensiona el logo |
| `opcionesDe(…, aspecto, subtitulosActivos)` | dos parámetros pasados en cada recomposición y nunca leídos |
| `PlanBuilder.revisar(plan, …)` | recibía el plan anterior sin mirarlo. No revisa un plan: construye el del códec observado y devuelve `null` si no hay discrepancia. Quién compara —y decide si vale cortar la imagen dos segundos— es el llamante, que es el único que sabe si el canal está en marcha |

Se verificó al revés, igual que `h)`: con un parámetro muerto metido a
propósito, `i)` sale en rojo y lo nombra.

### 4. Dos saltos de la lista, y los dos venían de preguntar lo que no era

La ficha reserva la línea del programa solo en un site con guía, así que mide
162 dp o 145. Esa decisión se tomaba con `epg.canales > 0` —o sea, con la guía
**ya descargada**— y la guía viaja en un flujo aparte y pesa megas **a
propósito**: lo normal es que los canales aparezcan antes. Las fichas se
dibujaban a 145, llegaba el EPG y crecían todas de golpe. La línea de
programación de la cabecera tenía el mismo problema y empujaba la lista otros
26 dp.

La pregunta correcta no es «¿ha llegado la guía?» sino «¿este site **publica**
guía?», y eso viene en el mismo `config.json` que los canales. `LiveCatalog`
gana `publicaGuia` y con él la altura se acierta en el primer dibujado.

Y la **fila fantasma** dibujaba `ALTO_TARJETA` fijo, la ficha de un site *con*
guía, así que en un site sin EPG daba un salto de 17 dp justo al llegar la
lista — que es lo único que esa fila existe para evitar. Ahora recibe
`conGuia`.

**Inferido de la lectura, no visto**: los dos saltos salen de seguir el flujo en
el código, no de una captura.

### 5. El número del canal podía salir dos veces en la barra

`IdentidadDelCanal` decidía «hay logo» con `logoUrl != null` a secas y **no
escuchaba `alFallar`**. Con una URL que no carga, el bloque caía a su respaldo
—el número a 30 sp— y la línea del nombre lo repetía a 21 sp porque seguía
creyendo que había logo: dos cifras idénticas a 12 dp una de otra. La ficha de
la guía ya llevaba ese hilo; la barra se quedó sin él.

**Inferido**, y hoy no se puede ver: 52 de los 53 canales del site de los
probadores no traen `logoUrl`. Esto espera al primer ISP que escriba una mal.

### 6. Tres comentarios que decían lo contrario que el código

En este proyecto los comentarios son la fuente de verdad, así que cuentan como
defectos:

- el KDoc de `accent` en `LiveTvChannelGrid` sostenía que el acento va a **los
  títulos de grupo**. Va a la pista de cada ficha, y `CabeceraDeGrupo` explica
  tres párrafos más abajo por qué **no** lo lleva;
- el reloj de la guía se justificaba con «líneas de progreso de 168 dp» y «un
  minuto no llega a mover un píxel». El ancho se quedó viejo al pasar la ficha a
  198 dp, y la cuenta no salía ni con el viejo: en un programa de media hora la
  pista avanza 6,6 dp por minuto, o sea 3,3 dp en estos 30 s —6,6 px a densidad
  2— y en uno de dos horas, 1,65 px. **Los 30 s se quedan**, porque lo que los
  sostiene es el otro lado de la balanza —un reloj por segundo recompone 120
  fichas sesenta veces por minuto— pero el motivo escrito era falso;
- y el KDoc de `digitoDe` llevaba cincuenta líneas colgado encima de
  `QueDanAhora`, describiendo una función que no era.

### Lo demás

`LiveTvChannelGrid` aplicaba el `modifier` del parámetro al `LazyColumn` de
dentro en vez de al nodo raíz. Funcionaba porque lo único que se le pasa es un
`focusRequester`, y habría dejado de funcionar **en silencio** el día que
alguien le pasara un `padding`. Al subirlo al raíz hubo que subir con él el
`focusGroup()`: ese `focusRequester` es el destino de ABAJO desde la cabecera, y
en un nodo que no agrupa nada la tecla no tendría dónde aterrizar.

Y seis líneas de código indentadas con espacios donde todo el árbol usa
tabulador, más el `package` pegado al primer `import` en `LiveTvPlayerFragment`.

### Lo que se decidió NO arreglar, y por qué

La sección **`ACTIVE_RECORDINGS`** del inicio se señaló en el análisis como
«DVR, fuera de alcance (§7)» y **se queda**. Al seguirla hasta el final no lleva
a la guía vieja: son grabaciones del servidor del ISP que se abren por el camino
normal de items, o sea el de VOD. No está entre las secciones de fábrica, y
ocultarla sería quitarle a un ISP algo que funciona por una regla que habla de
lo que la **app** no implementa, no de lo que su servidor sirve.

### Lo que sigue sin medirse

- el camino del tile de TV en vivo, **en pantalla** (ver arriba);
- que las bibliotecas de películas y series sigan abriéndose igual: es el visto
  bueno que `ItemLauncher` exige;
- los dos saltos de la lista y el número duplicado de la barra, los tres
  inferidos de la lectura.

Modo B, salvo el visto bueno de VOD que pide `ItemLauncher`. `comprobar.py` en
verde con nueve comprobaciones, `:app:assembleDebug` y `:livetv:test` también.

**Visto bueno de Edgar el 04-nov, en la caja y con el APK de ese día:** «se ven
bien los VOD». Es el que `ItemLauncher` exigía — el invariante de §4 se declara
mirando una pantalla, no leyendo un diff—, así que con él queda cubierto el
único cambio de esta tanda que tocaba un camino compartido con películas y
series.

**Lo que sigue sin verse en pantalla, y se escribe para no darlo por hecho:** el
camino del tile de TV en vivo —ese servidor no tiene biblioteca de televisión,
así que no hay tile que pulsar—, los dos saltos de la lista y el número
duplicado de la barra, los tres inferidos de la lectura del código.

**Estado:** cerrada.

---

## Las direcciones salen del repositorio, todas — 2026-11-04

Decisión de Edgar, el mismo día y a raíz de la anterior: **«si me gustaría que
en escritos públicos no se revele direcciones de ningún tipo sobre todo de
servidores»**.

La entrada de arriba había sacado **una** dirección —la del site de los
probadores— porque `docs/prueba-cerrada.md` §6 la prohibía por el contenido de
terceros que hay detrás. Esto generaliza la regla, y al generalizarla aparece
el tamaño real del asunto: **68 apariciones de cinco máquinas**, repartidas por
`CLAUDE.md` §9 —que era la fuente—, seis herramientas, cuatro pruebas de unidad
y el `app/build.gradle.kts`.

Una dirección de la LAN de un cliente no es un secreto criptográfico, y la
regla no se escribe como si lo fuera. Es que **publicada dice qué hay montado,
en qué puerto y con qué versión**, y eso no se lo debemos a nadie.

### Dónde viven ahora

En **`herramientas/entorno.local`**, que el `.gitignore` deja fuera, con
`herramientas/entorno.ejemplo` como plantilla versionada que explica qué es
cada variable. Se cargan una vez por sesión:

```bash
set -a; . herramientas/entorno.local; set +a
```

Las seis herramientas las leen de ahí y **fallan con un mensaje que dice qué
falta y cómo cargarlo**, en vez de intentarlo contra una dirección por defecto
que ya no existe. Comprobado en `scan-canales.sh`, que es el único que aborta.

Gradle no lee ese archivo: la que necesita la lista de canales de arranque va
en `local.properties` —ignorado desde siempre— con la clave `livetv.headend`.
**Sin ella la lista queda vacía, que es exactamente lo que ya llevaba el APK de
release**, así que el caso «falta la clave» no es un fallo nuevo: es el
comportamiento de producción. Verificado en el `BuildConfig` generado: debug la
trae completa desde `local.properties`, release sigue en `""`.

De paso `propiedadDeFirma` pasa a llamarse `propiedadLocal`, porque ya no lee
sólo material de firma.

### Lo que se queda escrito, y por qué

**Los ejemplos ficticios.** Un esquema sin ejemplos es inservible, y ninguno de
éstos es la dirección de nadie:

| | de quién es |
|---|---|
| `192.168.1.10` | la pasarela típica de cualquier casa; sale en el texto de ayuda que lee el abonado y en los contratos |
| `10.0.0.5` | el ISP imaginario de los ejemplos de `CONFIG_SCHEMA.md`, que es un contrato con los otros dos proyectos |
| `192.0.2.*` y compañía | los rangos que la RFC 5737 reserva para documentación. Las pruebas de `ServiceUrl` y del registro usan éstos, que no se enrutan y no pueden ser la LAN de nadie |
| `127.0.0.1`, `0.0.0.0` | localhost y «todas las interfaces». No son máquinas |

Y dos marcadores que **no** son direcciones falsas, a propósito: `HEADEND` en
`headend/config.json` y `‹DEMO_HOST›` en `FICHA.md`. Una IP inventada se copia
y se sirve sin que nadie la mire, y entonces el fallo es «el canal no carga» en
vez de «esto hay que rellenarlo». Los dos llevan al lado quién los rellena
—`headend/README.md`, nuevo, y una nota en `FICHA.md`— y el de la ficha avisa
de que **el recuento de 500 caracteres hay que rehacerlo** sobre el texto ya
sustituido, porque el marcador ocupa menos que la dirección.

### El instrumento

`comprobar.py h)` pasa de «ninguna IP pública» a **«ninguna dirección de
servidor»**: falla con cualquier IPv4 que no sea de documentación ni esté en la
lista blanca, y además con cualquier host bajo un proveedor de DNS dinámico
—`ddns.net`, `duckdns.org`, `no-ip.*`, `dyndns.*` y cuatro más—, porque un
nombre así es por definición la dirección de una máquina concreta.

Sigue sin llevar escrita ninguna dirección: busca la forma, así que pillará el
site del ISP siguiente, que nadie ha escrito todavía.

**Y encontró dos que la búsqueda a mano no vio**: `10.0.0.5` en
`CONFIG_SCHEMA.md` —ficticia, se fue a la lista blanca con su motivo— y la del
Jellyfin de la oficina en una nota de `docs/auditoria-multioperador.md`, que
era real. Mis dos barridos previos filtraban por un patrón más estrecho y se la
saltaron. Es el argumento de siempre, otra vez: la comprobación ve lo que el
que la escribió no se acordó de buscar.

Verificada en cuatro condiciones, no en una: roja con una privada, roja con una
enrutable, roja con un `*.ddns.net`, y **verde** con `192.0.2.77` y
`192.168.1.10` juntos, que es el caso que no debe molestar.

**Y la quinta condición la puso esta misma entrada.** Al escribir el párrafo de
arriba teclé la dirección real para contar dónde estaba, y `h)` saltó antes del
commit. Es el fallo exacto que la regla previene —se cuela redactando, no
configurando— y es la demostración de que el instrumento hacía falta: las dos
veces que esto ha pasado hoy ha sido escribiendo una bitácora, no un servidor.

### Comprobado

Barrido independiente de la propia comprobación sobre todos los archivos
versionados: lo único que queda son las cuatro clases de ejemplo de la tabla.
`comprobar.py` con las nueve en verde, `:app:assembleDebug` y `:livetv:test`
también.

Modo B.

**Estado:** cerrada.

---

## La televisión se entera de la suspensión sin esperar a un reinicio — 2026-11-04

El **pendiente 84**, abierto desde que el panel de abonados lo pidió y
bloqueado esperando una decisión de Edgar sobre la imagen.

La sección sólo usaba la sesión de Jellyfin para sacar el host del servidor de
canales, así que una caja **encendida** seguía dando televisión después de que
el operador suspendiera al abonado: el corte esperaba al siguiente arranque y
una caja de salón pasa días sin reiniciarse. Para un ISP, eso es que el corte
por impago no sirva de nada.

### Lo que decidió Edgar, y lo que decidí yo

Él pidió la pantalla: **«una pantalla de color sólido que diga cuenta
suspendida, comuníquese con su proveedor para reactivar»**. Y me dejó el resto
—«confío en tu juicio»—, que era la parte Modo A: qué le pasa a la imagen que
está en marcha cuando llega el 403.

**No se corta nada.** Cortar en seco es apagarle la televisión a alguien que a
lo mejor pagó hace diez minutos y el panel todavía no se ha enterado; y
esperar al siguiente encendido es lo que ya pasaba y es justo lo que se viene
a arreglar. El punto medio: **el aviso sale encima del vídeo al instante**, lo
que se está viendo termina, y **la primera tecla devuelve a la guía**, donde
está la pantalla entera. Se entera en segundos, no se le corta la película, y
no hay forma de seguir zapeando sin verla. ATRÁS se deja pasar: va al mismo
sitio por su propio camino.

### El texto no es nuevo, y eso es lo que lo hace bueno

Son las cadenas `livetv_acceso_suspendido_*`, escritas el 28-oct para este
mismo caso al arrancar la app. Reusarlas no es ahorro: es que el abonado lea
**lo mismo** se entere al encender la caja o a media tarde. La frase que más
vale es la segunda —«no hace falta activar el aparato otra vez»—, porque sin
ella el abonado reactivado llama pidiendo un código nuevo, entra con otra
sesión y el panel del operador ve un dispositivo de más.

**La barra de arriba se queda** en la pantalla de suspendido. Sin ella el
abonado se queda mirando un mensaje sin ninguna salida a la vista, y el propio
texto le promete que sus películas siguen ahí.

### Tampoco hizo falta inventar el protocolo

El Jellyfin del ISP **ya contesta 403** a cualquier petición de un abonado
suspendido, medido el 28-oct contra 10.11.11 y 12.0.0. Así que esto es
preguntar por `GET /Users/Me` cada cuarto de hora y leer la respuesta con la
clasificación que ya existía (`SessionFailure`).

| respuesta | qué significa | qué hace |
|---|---|---|
| **403** | contrato suspendido, el token sigue vivo | **cierra la sección** |
| no contesta | el site apagado, sin red, reiniciándose | nada, y reintenta en 1 min en vez de 15 |
| 401 y lo demás | la credencial ya no sirve | nada: de eso se encarga la puerta de la sesión |

**Que un «no contesta» no cierre nada no es prudencia, es la regla de §6 otra
vez**: en el despliegue normal la caja llega a la LAN del ISP antes que a nada
más, y cortar la televisión porque un servidor tardó en responder convierte
cada hipo del site en una llamada a soporte. Y **401 tampoco cierra con este
texto**: quiere decir «hay que activar la caja otra vez», no «paga», y
enseñar «Servicio suspendido» mandaría al abonado a pagar lo que ya pagó.

Los quince minutos son los que pide el panel. No se baja más porque **el coste
no es la petición, es el corte de más**: preguntar cada minuto multiplica por
quince los encuentros con un servidor a medio reiniciar.

### Apagado de fábrica, que es lo que manda el Modo A

`vigilarSuspensionEnabled`, apagado: el valor por defecto es el comportamiento
anterior hasta que Edgar lo valide en pantalla (§3). Y con él viene
**`simularSuspension`**, porque sin un simulador la única forma de ver estas
pantallas sería suspender de verdad a un abonado de un site vivo — tocar
producción para mirar una maqueta. Es el mismo recurso que `simularDenegacion`.

### Comprobado

**Visto en la caja**, con el simulador y el APK de hoy: la sección enseña
«Servicio suspendido» con las dos frases y la línea del VOD, bajo la barra de
siempre. Queda la captura. Lo que **no** se ha visto todavía es el aviso sobre
el vídeo ni la vuelta a la guía al pulsar una tecla: hace falta un canal
reproduciendo, y eso entra en la sesión de validación de las cinco pantallas.

Seis pruebas nuevas en `app/src/test/kotlin/livetv/`, sobre la tabla de
decisiones y no sobre la petición: lo que no puede cambiar por descuido es que
un servidor lento apague la televisión de quien está al día. Las nueve
comprobaciones en verde, `:app:assembleDebug`, `:app:testDebugUnitTest` y
`:livetv:test` también.

### Validado en pantalla el mismo día, incluida la mitad difícil

**El aviso sobre el vídeo era lo que faltaba, y no se podía provocar desde
fuera**: cambiar la preferencia con la app abierta no la relee, y el Jellyfin
de un site vivo no contesta 403 por encargo. Por eso el simulador pasó de dos
estados a tres —`0` apagado, `1` suspendido ya, `2` dentro de 45 s—: el `2` da
tiempo a encenderlo, volver a la guía, entrar a un canal y verlo saltar con la
imagen en marcha, que es el caso que decide el diseño.

Medido en la caja, con un canal del site de los probadores:

| | |
|---|---|
| el aviso aparece sobre el vídeo | sí, con el punto ámbar y la frase corta |
| **¿se cortó la imagen?** | **no**: `reproduciendo=true`, `posS` avanzando |
| al pulsar ▼ | `abonado.suspendido.sale canal=estrellas` y la guía con la pantalla entera |

El fondo de esa captura sale negro porque el vídeo va en tunneled y
`screencap` no ve esa superficie (§6); lo que prueba que seguía habiendo
imagen no es la captura, es el latido.

**Estado:** cerrada en lo técnico — queda que Edgar decida encenderlo de
fábrica, que es lo único que lo pone en manos de un abonado.

---

## La vigilancia se enciende de fábrica y la interfaz queda congelada — 2026-11-04

Dos decisiones de Edgar el mismo día, y la segunda depende de la primera.

### La vigilancia, activa

`VIGILAR_SUSPENSION_DEFAULT` pasa a `true`. Nació apagado el mismo día porque
es Modo A y el valor por defecto tiene que ser el comportamiento anterior
hasta que alguien lo vea en una tele; eso ya está hecho, con el simulador «en
45 s» y un canal en marcha.

**Comprobado de fábrica, sin tocar un solo interruptor**: con el archivo de
preferencias limpio —sólo `abrAfinadoEnabled=false`, que es de otra cosa— la
sección abre normal con un abonado al día, y en el registro aparecen **dos
`GET /Users/Me`**. Esa es la prueba de que pregunta: no basta con que no
falle, porque un vigilante apagado tampoco falla.

El interruptor se queda, para poder reproducir el comportamiento anterior si
alguna vez hay que compararlo. Igual que el del rescate del tunneled.

### La interfaz, congelada

Escrito en `CLAUDE.md` §7, que es donde se lee antes de tocar código. A partir
de aquí un cambio en lo que se ve exige una razón de peso y se decide antes,
no «de paso» mientras se toca otra cosa.

**El motivo no es burocrático:** las capturas de la ficha de Play enseñan la
app y un revisor las compara con lo que ve al abrirla. Ya caducaron una vez
—las del 02-nov duraron dos días, hasta que la guía pasó a fichas— y volver a
tomarlas en mitad de una revisión no es gratis.

Sigue permitido sin discusión lo que no cambia lo que se ve: un texto que
miente, un contraste por debajo del suelo, o un defecto que rompe una pantalla
en un caso que no habíamos mirado.

**Y se congela sobre terreno mirado.** El 04-nov se validaron en la caja las
cinco variantes que ningún site vivo ejercitaba —ficha con logo, marca con
logo del ISP, canal «sin señal», site sin guía y las dos pantallas de
suspensión—, montando un `config.json` de prueba y apuntando la caja con
`configUrlOverride`. Sin esa pasada, congelar habría sido congelar a ciegas:
cero de 53 canales traían logo, cero estaban caídos y el site publica guía, o
sea que todo lo visto hasta entonces era **una sola combinación**.

Queda fuera del congelado, por ser pantalla nueva y no retoque: la fila de
canales propios en el inicio (B8).

**Estado:** cerrada.

---

## El AAB `0.1.0-rc.2`, y la etiqueta que no servía — 2026-11-05

**Síntoma:** el artefacto llamado `0.1.0-rc.1` se compiló el 04 y 05-nov, pero
la etiqueta `v0.1.0-rc.1` estaba empujada desde el 01-nov sobre `f2d888aa7`,
**cuatro commits antes**. `PLAY.md` §8.5 existe precisamente para que la
etiqueta identifique el código que produjo el binario, y no lo hacía.

**Cambio:** recompilado como `0.1.0-rc.2` sobre el árbol de `b7472f428`, con
`JELLYFIN_VERSION=0.1.0-rc.2 ./gradlew :app:bundleRelease :app:assembleRelease`.
`BUILD SUCCESSFUL in 2m 10s`. Etiquetado **después** de compilar y verificar,
que es el orden que la etiqueta anterior no siguió.

**Prueba:** leído, no supuesto. `aapt2 dump badging`: `versionCode='10002'`,
`versionName='0.1.0-rc.2'`, `minSdk 21`, `targetSdk 36`, etiqueta `Palomera`,
los dos lanzadores, cinco `uses-feature-not-required` y **ningún
`uses-implied-feature`**, `debuggable` ausente. `apksigner verify`: firma
`CN=Edgar Abel Martinez Camara, O=Kataliziador, C=MX`, SHA-256 `e70dc8df…`, la
misma huella del almacén de `PLAY.md` §1. Las **nueve** comprobaciones de
`herramientas/comprobar.py`, en verde.

**Resultado:** y aquí apareció lo que no se buscaba. `PLAY.md` afirmaba que el
AAB del 05-nov era «~5 MB menor que el del 29-oct (106,1 / 104,4)». **Es
falso, y el error era de unidades:** los `101,2 / 99,6` que la tabla daba en
«MB» son **MiB**, y son el mismo par de archivos. `104 457 641` bytes son 99,6
MiB y 104,5 MB a la vez.

Comparando los bytes del artefacto del 04-nov con los del `rc.2`:
`106 164 824` contra `106 164 861` en el APK y `104 457 641` contra
`104 457 656` en el AAB — **37 y 15 bytes**, el sello de tiempo y la firma. Y
las cinco cifras de descarga por ABI, idénticas: común 16,5 MiB,
`armeabi-v7a` 35,3, `arm64-v8a` 38,0, `x86` 36,2, `x86_64` 39,3.

**Lo que esto enseña no es aritmética.** La frase vieja decía «no se ha
buscado la causa» y eso la hacía parecer prudente, cuando **el fenómeno no
existía**: declarar ignorancia sobre la causa de algo que no ha ocurrido suena
honesto y no lo es. Antes de preguntarse por qué cambió un número, hay que
comprobar que cambió, y en bytes. Desde hoy esa tabla se escribe en MiB con
los bytes al lado.

Efecto lateral útil: como entre `rc.1` y `rc.2` sólo hay commits de
documentos, **las capturas de la ficha siguen valiendo sin rehacerlas**, y eso
es comprobable y no una suposición. Con una sola línea de interfaz en medio no
valdría.

**Estado:** cerrada. Etiqueta `v0.1.0-rc.2` empujada.

---

## [A] El escalón 1 del vigilante salta a donde pide el reloj, no a donde pide la ventana — 2026-11-06

**Síntoma:** ninguno visible, y eso es lo que hace a este pendiente del tipo
caro. Los tres mecanismos que mueven la posición cuestan lo mismo —un corte— y
no dejan al reproductor en el mismo sitio: medido sobre los 64 984 latidos del
remojo de 36,1 h, agrupando los 74 saltos en 42 incidentes y tomando el buffer
medio de 2 a 10 min después del último salto de cada uno, `offset.margenCorto`
deja **15,0 s** (n=7), `offset.vuelveAlBorde` **13,2 s** (n=12) y
`vigilante.saltaAlBorde` **9,4 s** (n=23). No se solapan por arriba: la mejor
meseta del vigilante es la peor de los otros dos. Y la meseta es la métrica
porque el reproductor aguanta tantos segundos de silencio del origen como
segundos de buffer tenga — 18,6 s de directo dieron 4 h 07 sin un corte y 8,5 s
murieron en 26 segundos.

**Hipótesis:** la que esta fila llevaba escrita desde el 11-oct era «la ventana
está transitoriamente inflada cuando el vigilante dispara, porque el origen
acaba de volver». **Era falsa**, y se vio leyendo la fuente en vez de midiendo
más.

**Lo que dice la fuente de Media3 1.8.0:**

- `HlsMediaSource.getLiveWindowDefaultStartPositionUs` pone la posición por
  defecto en `playlist.durationUs + liveEdgeOffsetUs − targetOffset`,
  redondeada hacia atrás al principio de segmento;
- `getLiveEdgeOffsetUs` es `ahora − playlist.getEndTimeUs()` cuando el playlist
  trae `PROGRAM-DATE-TIME`, que es nuestro caso — los 3,75 s de retraso de
  publicación de Flussonic del pendiente 74 son justo ese término;
- y `ExoPlayerImplInternal` remata la diferencia: un `seekTo` a una posición
  concreta llama a `setTargetLiveOffsetOverrideUs` con el offset del destino,
  mientras un `seekToDefaultPosition()` llega con `requestedContentPositionUs =
  C.TIME_UNSET` y **borra** la anulación. El comentario de esa rama lo dice con
  sus palabras: *«Reset overridden target live offset to media values if window
  changes or if seekTo default live position»*.

O sea: **ese `liveEdgeOffsetUs` se resta del objetivo y crece con el reloj de
pared mientras la lista no avanza.** El vigilante dispara por definición tras
`WATCHDOG_STALL_MS` = 10 s sin avanzar, así que al llegar al escalón 1 el borde
ya se ha comido los 14 s enteros del objetivo y la posición por defecto
aterriza pegada al final de los datos que existen, con el suelo de un segmento
que devuelve `findClosestPrecedingSegment`. `VueltaAlBorde.destino` no mira el
reloj —es `ventana − objetivo`—, y por eso los dos mecanismos que lo usan dejan
mesetas de 13-15 s donde éste deja 9,4.

**No es la ventana y no es porque el origen vuelva: es el offset al borde, y
está inflado porque el origen se calló** — es decir, en la condición exacta en
que este escalón actúa y en ninguna otra.

**Cambio:** `VueltaAlBorde.rescateDelVigilante(calculado, ventanaMs,
objetivoMs)`, función pura, devuelve `Calculado(destinoMs)` con el mismo destino
que los otros dos mecanismos o `PosicionPorDefecto(motivo)` con uno de cuatro
motivos. El escalón 1 de `Media3LiveEngine.vigilar` la usa; va detrás de
`LiveTuning.VIGILANTE_DESTINO_CALCULADO_DEFAULT`, **apagado de fábrica**, con
fila en el menú de desarrollador. Es Modo A y el valor de fábrica es el
comportamiento anterior, así que de serie no cambia nada.

El log del salto pasa a llevar `via`, `ventanaMs`, `posAntesMs`, `destinoMs` y
un `offset.trasElSalto` propio —antes el escalón 1 no registraba dónde
aterrizaba—, y `herramientas/analizar-log.py` separa `vigilante` de
`vigilante+destino` en la tabla de mesetas y mete el escalón 1 en la tabla de
saltos. **Sin esa columna las dos variantes se mezclarían en una sola serie**,
que es exactamente el error que esa sección existe para no repetir.

**Prueba:** siete casos nuevos en `VueltaAlBordeTest` —de 9 a 16; la suite del
módulo pasa de 213 a **220 en verde**—, cada regla en los dos sentidos: el
interruptor apagado, el destino igualado, la ventana desconocida, el objetivo
desconocido, la ventana que no da para apartarse (con el límite a un
milisegundo, para que esté escrito y no en el aire) y las ventanas de 29-36 s
que los seis canales miden desde el pendiente 17.

Y la contraprueba del que de verdad protege algo: con
`VIGILANTE_DESTINO_CALCULADO_DEFAULT` puesto a `true`, «el valor de fábrica es
el comportamiento anterior» **falla**, y con él a `false` pasa. Las nueve
comprobaciones de `comprobar.py` en verde, 32 interruptores cableados.

El analizador se probó contra tres volcados sintéticos —uno por variante y uno
mixto—, porque una herramienta que nunca ha visto el caso no se puede usar para
leer el experimento. Con el mixto imprime las dos filas separadas y avisa de
que el interruptor se movió a mitad de sesión.

**Resultado:** el mecanismo queda **leído** donde antes había una sospecha, y
la sospecha era otra cosa. El arreglo está escrito y **sin medir**: lo que
queda es correrlo.

**Estado:** abierta. El pendiente 77 no se cierra con esto.

**Lo que esto NO dice**, y conviene separarlo:

- **que el escalón 1 falle.** Recuperó **30 de 30** veces en el remojo. Lo que
  deja es una meseta más fina, no una avería;
- **que el destino sea la causa.** La asociación está medida; el mecanismo
  ahora está leído, pero sigue sin separarse del **estado de partida** —el
  vigilante salta con el reproductor ya atascado y `margenCorto` salta antes—.
  Igualar el destino es el experimento que los separa, y hasta correrlo esto es
  una hipótesis con lectura detrás, no un resultado;
- **el tamaño del hueco.** La fuente explica el signo. Los 5,6 s dependen de
  cuánto llevaba callado el origen en cada incidente;
- **nada sobre pantalla.** Esto se mide en el latido, y son **dos remojos
  completos** con el interruptor en cada posición. Dos tramos de un mismo
  remojo no valen, y el analizador lo avisa.

**Y puede quedar sin sentido:** si se cierra el 74 —declarando `HOLD-BACK` en
Flussonic, que enciende la corrección por velocidad de Media3 sin tocar la
app—, la meseta la corrige el reproductor solo y da igual dónde aterrice cada
salto.

---

## Desarrollo congelado — 2026-11-06

**Decisión de Edgar.** El trabajo de Android se para aquí y la atención pasa al
proyecto de televisores (`/home/proyectos/Palomera-TV`). Esto no es una fase
cerrada ni un pendiente: es el punto de parada, escrito para que retomarlo no
cueste una tarde de arqueología.

### Dónde queda

| | |
|---|---|
| rama | `main` limpia, al día con `origin/main` en `a92e969a4` |
| binario publicable | `0.1.0-rc.2`, compilado, leído y etiquetado sobre `b7472f428` |
| comprobaciones | las nueve de `herramientas/comprobar.py` en verde |
| pruebas | 220 casos del módulo en verde |
| interfaz | congelada desde el 04-nov (§7 de `CLAUDE.md`); las tres capturas de la ficha siguen valiendo |

**El último commit no cambia nada de serie.** El arreglo del pendiente 77 va
detrás de `VIGILANTE_DESTINO_CALCULADO_DEFAULT`, apagado de fábrica, así que el
comportamiento del árbol congelado es el mismo que el del binario etiquetado
salvo lo que alguien encienda a mano en el menú.

### Lo primero al volver

1. **Nada del código.** Para subir `rc.2` a Play faltan tres cosas y las tres
   son de Edgar: la copia de la clave de firma fuera de este contenedor, los
   cinco datos del aviso de privacidad y el título libre en la Play Console
   (`PLAY.md` §8).
2. **El experimento del 77**, que es lo único listo y sin correr: dos remojos
   completos con el interruptor en cada posición, leídos con
   `herramientas/analizar-log.py`. Se mide en el latido, sin pantalla, y son
   horas de Skyworth — que es la tele de Edgar y hay que devolverle los ajustes
   de energía y teclado.
3. **La decisión que sigue sin tomar:** la etiqueta `v0.1.0-rc.1` sigue
   publicada apuntando a `f2d888aa7`, un commit que nunca produjo un binario.
   Se dejó documentada en vez de borrarla, porque borrar una etiqueta pública
   sin que lo pida nadie es peor que explicarla.

### Y lo que no se para

**Los contratos los sigue escribiendo este repositorio** —`CONFIG_SCHEMA.md`,
`REGISTRY_SCHEMA.md` y los dos `INTEGRACION_*.md`—, y ya los leen tres
clientes: el servicio de canales, el autorizador y ahora Palomera-TV, que lleva
una copia con su procedencia y la comprueba con `herramientas/contratos.py
--comprobar`. Congelar el desarrollo de la app **no congela la regla de
sincronía de `CLAUDE.md` §1**: si cambia un contrato, se actualiza el documento
de integración en el mismo commit, aquí, aunque la app no se toque.

Y los once pendientes abiertos siguen abiertos, con su estado escrito arriba.
Ninguno se cierra por congelar; cuatro necesitan a Edgar en pantalla, tres el
headend, dos la ZTE y el satélite, uno tsduck con buen clima.

---

## [B] Al salir de una cuenta, la caja ya avisa a Jellyfin — 2026-11-09

**Síntoma, medido en producción y no aquí.** El 09-nov, en el site de Palomera
Probadores, una caja **Roku** activada para `testroku` perdió su sesión local.
Al reactivarla, el panel de abonados contestó tres veces «No se pudo activar:
la clave no tiene permiso». Borrar a mano el dispositivo de esa cuenta en el
panel de Jellyfin la dejó entrar **a la primera**.

**Causa.** El panel fija un límite de teles por cuenta en `MaxActiveSessions`.
Jellyfin **cuenta antes de limpiar**: `AuthenticateNewSessionInternal` cuenta
las sesiones del usuario y lanza `SecurityException` → 403 **antes** de llamar
a `GetAuthorizationToken`, que es lo que cerraría la sesión vieja **del mismo
aparato**. Y una sesión no se va sola. Así que **la misma caja chocaba contra
su propio fantasma**, y como el cuerpo del 403 en producción es «Error
processing request.», el panel lo traducía como un problema de la clave.

Esta app tenía el mismo hueco que tenía Roku: al cerrar sesión o borrar un
servidor, olvidaba el token **sólo en la caja** y nunca avisaba al servidor.

**Cambio.** Las dos salidas llaman a `POST /Sessions/Logout` **antes** de
olvidar el token —después no habría con qué autenticar la llamada—, con un
plazo de 5 s (`LiberadorDeTele.ESPERA_MS`, los mismos que Roku). Si no
contesta, se registra con su código y **se sale igual**: una caja que no deja
cerrar sesión no la desbloquea nadie, y un cupo atascado sí lo desbloquea el
proveedor desde el panel.

Qué libera y qué no vive en `decidirLiberarTele`, una función pura con cinco
casos de prueba, porque equivocarse cuesta caro en los dos sentidos: **liberar
de menos** deja al abonado sin poder reactivar su caja, y **liberar de más**
echa de Jellyfin a una que seguía en uso. **Cambiar de usuario conservando el
perfil no libera**, y hay una prueba que lo fija.

`logout` pasa a suspender, y de ahí salen los dos cambios de interfaz:
`EditUserScreen` y el adaptador de `ServerFragment` esperan esa llamada.

**Prueba — la mitad que no necesita pantalla, medida hoy.** El documento de la
petición describía el mecanismo **leyendo la fuente de `release-10.11.z`**, no
midiéndolo. Se midió contra el **Jellyfin de la oficina, versión 12.0.0**, con
un `DeviceId` inventado para no tocar ningún dispositivo real:

| paso | resultado |
|---|---|
| autenticar y pedir `/Devices` | el dispositivo **está** |
| `POST /Sessions/Logout` con ese token | **HTTP 204** |
| pedir `/Devices` desde otra sesión | el dispositivo **ya no está** |

**Lo que esto NO mide, y hay que decirlo:** se midió en **12.0.0**, y los sites
de producción corren **10.11.11**. La lectura de la fuente es de la rama 10.11
y el comportamiento coincide, pero *medido* sólo está el tronco nuevo. Medir
10.11.11 exigiría credenciales del site de demostración que no están en este
repositorio ni deben estar.

**Y tampoco mide la app.** Lo anterior prueba que el servidor hace lo que
decimos; no prueba que la app lo llame bien.

**Prueba en la caja — hecha el 09-nov, y pasó.** Skyworth YDA con el APK de
depuración, apuntando a su site. Las dos líneas del registro de la caja:

```
13:00:35  tele.liberada    salida=CERRAR_SESION servidor=… usuario=5815379a…
13:00:40  tele.noLiberada  salida=CERRAR_SESION … motivo=sin token que liberar
```

La primera liberó: `tele.liberada` sólo se escribe si la llamada volvió sin
excepción, y el SDK lanza con cualquier código que no sea 2xx. Edgar confirmó
en pantalla que **el dispositivo desapareció solo** de su Jellyfin.

La segunda línea es de una segunda pulsación cinco segundos después, y es el
guardián funcionando: ya no quedaba token. Sin buscarlo, quedó ejercitado en
hardware el caso que cubre la prueba `sin token no hay nada que liberar`.

**Y esa segunda pulsación destapó un defecto anterior al arreglo.** En el menú
de la tarjeta, «Borrar» recarga la lista de usuarios y «Desconectar» **no**, así
que tras desconectar la tarjeta se quedaba igual y su menú seguía ofreciendo
«Desconectar» sobre un usuario sin sesión: la pantalla mentía. Edgar pulsó otra
vez porque nada se movía. El arreglo de la sesión lo empeoraba —ahora hay hasta
5 s de espera sin que nada cambie—, así que se añade la recarga que «Borrar» ya
hacía. **Esa recarga todavía no está validada en pantalla**: la caja quedó
desconectada y comprobarla pide otro ciclo de entrar y salir.

**Estado: abierta.** Falta lo del punto 6 de la petición, que es de Edgar y es
en pantalla:

1. ~~caja activada → «Desconectar»; en el log, `tele.liberada`~~ **hecho el 09-nov**;
2. ~~en Jellyfin, el dispositivo desaparece solo~~ **hecho el 09-nov**;
3. el panel reactiva la caja con un código nuevo **sin borrar nada a mano**;
4. y, porque esto es lógica en el camino de entrada compartido (`CLAUDE.md`
   §4.7), **que el VOD siga entrando igual**: películas y series como siempre.

**La otra mitad no es de las apps.** Las cajas que se van sin avisar —reseteo,
reinstalación, aparato roto— sólo las resuelve el panel de abonados, y eso se
está haciendo allí: contar las teles antes de autorizar, ofrecer cuál se
reemplaza, un botón para quitar una tele y mensajes con la causa real.

---

## El AAB `0.1.0-rc.3` — 2026-11-10

**Síntoma:** la `rc.2` que están usando los 12 probadores lleva dentro el
defecto de la sesión que no se devuelve, y eso en una prueba cerrada de 14 días
no es una molestia: **es el final de la prueba para quien lo pise**. Las siete
cuentas de probador del site tienen `MaxActiveSessions: 2` —leído del servidor,
no supuesto—, así que a un probador le bastan **dos** salidas de cuenta para
dejar sus dos cupos ocupados por fantasmas de su propia caja y no poder volver
a entrar. Nadie lo desbloquea desde la caja.

**Cambio:** recompilado como `0.1.0-rc.3` sobre el árbol de `116e49e2b`, con
`JELLYFIN_VERSION=0.1.0-rc.3 ./gradlew :app:bundleRelease :app:assembleRelease`.

Lo que entra sobre la `rc.2` son dos cambios de comportamiento y cinco de
documentos o herramientas:

- **la liberación de la tele al salir de una cuenta** (`062282a03`), que es el
  motivo de esta versión, más la recarga de la lista al desconectar
  (`7cb7c427d`);
- **el escalón 1 del vigilante** (`a92e969a4`), que es Modo A y entra
  **apagado de fábrica**: `VIGILANTE_DESTINO_CALCULADO_DEFAULT = false`
  reproduce el comportamiento anterior, así que ningún probador lo ve. Está
  ahí para poder encenderlo por `adb` cuando se mida el pendiente 77, no para
  que se use.

**Leído del artefacto, no supuesto** (`aapt2 dump badging` sobre el APK de
release del mismo árbol y la misma variable):

| | leído |
|---|---|
| paquete | `mx.kataliziador.palomera` |
| versión | `versionCode='10003' versionName='0.1.0-rc.3'` |
| etiqueta | `Palomera` |
| `minSdk` / `targetSdk` | 21 / 36 |
| `uses-feature-not-required` | `leanback`, `touchscreen`, `faketouch`, `microphone` y `wifi` |
| `uses-implied-feature` | **ninguna** — sigue visible para una caja sólo-Ethernet (§4.7) |
| firma | `CN=Edgar Abel Martinez Camara, O=Kataliziador, C=MX`, SHA-256 `E7:0D:C8:DF:…:C0:B6`, la misma clave que `rc.2` |
| tamaño | 99,6 MB |

**Las nueve comprobaciones de `comprobar.py` en verde**, más las 30 pruebas de
`:app` y las de `:livetv`.

**El punto 6 de la lista de `PLAY.md` se cumple y es comprobable:** entre
`v0.1.0-rc.2` y este árbol hay **cero** líneas de diff en `app/src/main/res/` y
ninguna cadena visible cambiada. Los tres archivos de interfaz que se tocan son
`LiveTvDevMenuFragment` —detrás de `BuildConfig.DEBUG`, invisible en release—,
`ServerFragment` y `EditUserScreen`, y en los tres el cambio es lógica, no
texto ni disposición. Las cuatro capturas de la ficha siguen valiendo sin
rehacerse.

**Lo que esta versión NO cierra, y hay que decirlo.** El pendiente de la
liberación sigue **abierto**: de los cuatro puntos de validación, los dos
primeros están hechos y los dos últimos no —que el panel reactive la caja con
un código nuevo sin borrar nada a mano, y que el VOD siga entrando igual, que
es obligatorio por ser lógica en el camino compartido (`CLAUDE.md` §4.7)—. La
recarga de la lista al desconectar **tampoco está validada en pantalla**.

Se publica igualmente, y el criterio es el de §2 aplicado a la operación: el
daño de lo que ya está en campo es mayor y es seguro, y el de lo nuevo es menor
y es hipotético. Un probador con sus dos cupos atascados está bloqueado hoy;
el riesgo de la `rc.3` es un camino de entrada que se midió en una caja y que
Edgar todavía tiene que mirar. **No es un visto bueno de Modo A**, es una
decisión de despliegue, y la validación que falta sigue debiendo hacerse.

---

## Una sola APK para la caja y el teléfono — 2026-11-10

**Síntoma:** ninguno observado. Lo que había era una decisión a punto de
volverse irreversible: la app de teléfono era un `applicationId` aparte
—`mx.kataliziador.palomera.movil`—, o sea una **segunda ficha en Play**, y
Play fija el nombre de paquete en el primer envío. Publicarla una vez habría
cerrado la puerta para siempre.

**Hipótesis:** que unificarlas costaría tamaño y arranque. **Las dos eran
falsas y se midieron.**

**Cambio:** `movil` pasa de `com.android.application` a `com.android.library`
y `:app` la hospeda en `ui/tactil/PalomeraTactilActivity`. Quién abre qué lo
decide el lanzador —`LAUNCHER` para la táctil, `LEANBACK_LAUNCHER` para la de
siempre—, sin una rama que pueda equivocarse. Y aun así verifica: si la táctil
se abre en una caja que ignora la categoría de Leanback, cede a
`StartupActivity`.

**Medido:**

| | |
|---|---|
| arranque en frío, Skyworth | mediana **5353 ms antes, 5376 después**. Cinco muestras por condición, **una sola caja** (§9): es ruido |
| dex | 53,5 → 54,1 MB |
| código nativo compartido | **los mismos 16 archivos, 189 MB**, en las dos APKs de antes. Por eso una sola pesa casi lo mismo que una |
| `uses-implied-feature` | **ninguna** |

**Los dos `uses-feature` que hubo que soltar**, y el segundo no se veía venir:
el táctil obligatorio, y `android.hardware.screen.portrait`, que
`screenOrientation="portrait"` implicaba sin que nadie lo escribiera. Los dos
filtran el catálogo de Play y habrían dejado la ficha invisible para todas las
cajas de ISP — el mismo fallo que §4.7 cuenta que ya ocurrió con
`ACCESS_WIFI_STATE`. El vertical se fija ahora desde la actividad.

**Validado en pantalla por Edgar el 10-nov**, que es lo que faltaba:
`StartupActivity` no cambia una línea de código pero pierde una categoría del
manifiesto, y era justo esa categoría la que decide si la caja sigue
apareciendo en su lanzador. Abrió el debug en la Skyworth y la interfaz de TV
está como siempre.

**Y lo que esto destapó, que era lo más importante:** la rama `movil` iba
**seis commits por detrás de `main`** y no llevaba el arreglo de liberar la
tele. Se vio contando pruebas —`app` daba 25 donde `main` da 30, y las cinco
que faltaban eran `LiberarTeleTests`—, así que la primera APK unificada que se
instaló en la caja era, sin saberlo, un retroceso. `main` quedó fusionado y
las 30 vuelven.

**Estado: cerrada.** 140 pruebas en verde y las nueve comprobaciones.

---

## El AAB `0.1.0-rc.4`, porque el `rc.3` no llevaba las dos interfaces — 2026-11-11

**Síntoma, y lo vio Edgar:** instaló el `rc.3` desde el enlace de probadores de
Google **en un celular** y se abrió la interfaz de mando a distancia.

**Causa:** el `rc.3` se compiló de `main` el 10-nov **por la mañana**, antes de
unificar las dos apps. La unificación vivía en la rama `movil`, que ni siquiera
se había empujado. Leído del artefacto que se subió: `StartupActivity`
declaraba `launchable-activity` **y** `leanback-launchable-activity` a la vez,
así que en un teléfono el lanzador abría la interfaz de caja. El síntoma es
exactamente lo que el manifiesto decía que pasaría.

**Y el fallo de comunicación es anterior al técnico.** Al decidir sacarlo se
escribió «sacar el `rc.3` tal cual, sin esperar al móvil», que describe la
decisión pero **no dice lo que el artefacto no lleva**. Edgar lo leyó como que
ya iba dentro. Una versión se describe por lo que contiene, no por lo que se
decidió sobre ella.

**Cambio:** `movil` fusionada en `main` (26 commits) y recompilado como
`0.1.0-rc.4`.

**Leído del artefacto**, no supuesto:

| | `rc.3` | `rc.4` |
|---|---|---|
| versión | `10003` | `10004` |
| lanzador de TV | `StartupActivity` | `StartupActivity` |
| lanzador de teléfono | **`StartupActivity`** ← el fallo | **`PalomeraTactilActivity`** |
| `uses-implied-feature` | ninguna | ninguna |

**Probado en release, que es lo que no estaba probado.** Hasta ahora la
unificación sólo se había visto en compilaciones de depuración, y R8 podía
haberse llevado por delante el enrutado:

- en un emulador de teléfono, el lanzador abre la **táctil** y la puerta del
  abonado se pinta entera;
- en un emulador de Android TV, el lanzador abre **`StartupActivity`**;
- y forzando la táctil en el aparato de TV, **cede** y acaba en la interfaz de
  siempre. Sin `ClassNotFound` ni `NoSuchMethod`: R8 no tocó la cascada.

**Estado: cerrada.** Las nueve comprobaciones en verde. El AAB del `rc.3` se
borró de la carpeta, que es el punto 1 de la lista de `PLAY.md` y existe para
no subir el archivo equivocado — hoy, por segunda vez, eso habría importado.

---

## El AAB `0.1.0-rc.5`, con el reproductor del teléfono — 2026-11-11

**Síntoma:** lo vio Edgar al probar el `rc.4` en un celular — «la reproducción
se quedaba en vertical, eso no es lo óptimo», y pidió además «controles
básicos».

**Las dos cosas eran ciertas y detrás había una tercera.** El vertical estaba
fijado para toda la app, así que el reproductor no podía girar: un 16:9 en una
pantalla 9:20 ocupa menos de un tercio del alto. La barra de avance sólo
pintaba, no se arrastraba — en una película de dos horas, setecientos toques de
diez segundos para llegar al final. Y no se podía **cambiar la pista de audio**,
que §6 convierte en casi obligatoria: «en algunos satélites la etiqueta de
idioma miente… poder cambiar de audio no es un lujo del canal de cine: es el
único remedio cuando el headend etiqueta mal».

**Cambio:** recompilado como `0.1.0-rc.5` sobre el árbol de `2ce14005e`.

**Leído del artefacto:**

| | |
|---|---|
| versión | `versionCode='10005' versionName='0.1.0-rc.5'` |
| lanzador de TV | `StartupActivity` |
| lanzador de teléfono | `PalomeraTactilActivity` |
| `uses-feature-not-required` | `faketouch`, `microphone`, `touchscreen`, `wifi`, `leanback` |
| `uses-implied-feature` | **ninguna** |
| firma | `CN = Edgar Abel Martinez Camara, O = Kataliziador, C = MX`, SHA-256 `E7:0D:C8:DF:…` |

**Probado en release, que es donde no estaba probado.** El selector de pistas
usa `Tracks` y `C` de Media3 y R8 podía habérselos llevado por delante:

- la captura sale **2400×1080** —apaisada— sin barras del sistema;
- el botón de audio abre la lista con **Español** e **Inglés**, y la que suena
  sale resaltada;
- sin `ClassNotFound`, `NoSuchMethod` ni `NoClassDef`.

**Estado: cerrada.** El AAB del `rc.4` borrado de la carpeta — punto 1 de la
lista de `PLAY.md`, que ya importó dos veces esta semana.

---

## El AAB `0.1.0-rc.6`, para que la app y su captura coincidan — 2026-11-12

**Síntoma:** ninguno en campo. Lo que había era un desfase entre lo que se iba
a subir y lo que se iba a enseñar: las capturas de teléfono de la ficha salen
**con los logos de canal**, y el `rc.5` se compiló antes de ese arreglo. Un
revisor que compare la foto con la app vería ocho cuadros grises donde la
tienda promete ocho logos de color.

**Causa del desfase:** el arreglo de los logos salió **de sacar las capturas**,
no de una prueba, así que nació después del binario. Es `PLAY.md` §7 otra vez
—preparar lo que se publica es un instrumento de medida— y el precio de que lo
sea es que a veces encuentra algo cuando el AAB ya está hecho.

**Cambio:** recompilado como `0.1.0-rc.6` sobre el árbol de `91ddd77e2`.

**Leído del artefacto:** `versionCode='10006'`, lanzador de TV
`StartupActivity`, lanzador de teléfono `PalomeraTactilActivity`, ninguna
`uses-implied-feature`, firmado con la clave de producción
(`CN = Edgar Abel Martinez Camara`, SHA-256 `E7:0D:C8:DF:…`).

**Verificado en pantalla**, que es lo único que cerraba esto: instalado el APK
de **release** en el emulador de teléfono, la lista de canales de la demo sale
con sus ocho logos de color. Lo que se sube y lo que enseña la foto son ya la
misma cosa.

**Estado: cerrada.** El AAB del `rc.5` borrado de la carpeta — punto 1 de la
lista de `PLAY.md`, por tercera vez esta semana.

## El AAB `0.1.0-rc.7`, con R8 — 2026-12-04

**Síntoma:** ninguno en campo. Play Console, en la versión de producción
`0.1.0-rc.6`, marcó «La optimización de código DEX está por debajo de nuestro
umbral»: **ofuscación 1 %**, con fecha límite **feb 2027**. Por debajo del
25 % puede afectar a la visibilidad y a la capacidad de publicar. Al subir el
AAB salía además la advertencia de que no había archivo de desofuscación.

**Causa:** `isMinifyEnabled = false` en la compilación de producción, heredado
del upstream. Sin R8 no hay ofuscación ni mapeo.

**Cambio** (diseño en `docs/superpowers/specs/2026-12-04-r8-design.md`):
R8 completo —`proguard-android-optimize.txt`, `isShrinkResources`— con
`app/proguard-rules.pro`, cada regla con el código que la pide:

| regla | por qué |
|---|---|
| `-keep class org.videolan.libvlc.** { *; }` | `DeviceCapabilities` busca `LibVLC` con `Class.forName`, y `libvlcjni.so` busca por nombre clases y métodos del paquete al cargarse (ver abajo) |
| `-keepnames class * extends java.lang.Throwable` | el diagnóstico escribe el nombre de cada error (`Media3LiveEngine`, `ConfigRepository`, `LiveLog`, `LiberadorDeTele`) |
| `-keepattributes SourceFile,LineNumberTable` + `-renamesourcefileattribute SourceFile` | trazas con línea, legibles con el mapeo |
| `-dontwarn …gfm.strikethrough.Strikethrough` | extensión opcional de markwon-html que la app no lleva; la única clase que pidió `missing_rules.txt` |

Y `herramientas/comprobar-aab.py`, que mira el AAB antes de subirlo (punto
3 bis de `PLAY.md` §8). Con el `rc.6` sale en rojo: no trae mapeo.

**Leído del artefacto** (una compilación de cada, mismo árbol):

| | sin R8 | con R8 |
|---|---|---|
| AAB | 104,7 MB | 100,5 MB |
| DEX (suma de `base/dex/*.dex`) | 44,3 MB | 10,7 MB (−76 %) |
| APK de `assembleRelease` | 106,4 MB | 95,4 MB |

El resto del AAB son las bibliotecas nativas de libVLC y Media3, que R8 no
toca. `versionCode 10007`, firmado con la clave de producción
(`CN=Edgar Abel Martinez Camara`, SHA-256 `E7:0D:C8:DF:…`).
`comprobar-aab.py`: mapeo dentro, código nuestro ofuscado, `LibVLC` y
`HttpDataSourceException` con su nombre, y tres muestras de lo que busca el
código nativo de libVLC.

**Lo que encontró la revisión final, y casi se sube.** La primera versión
conservaba solo la clase `LibVLC`. El AAR de libVLC 3.6.5 no trae reglas
propias, y `libvlcjni.so` busca por nombre al cargarse `MediaPlayer$Title`,
`IMedia$Track`, `dispatchEventFromNative`, `mInstance` y otros: R8 los había
quitado. **Medido en el emulador** forzando libVLC: `JNI_ERR returned from
JNI_OnLoad` y `System.exit(1)` —la app se cierra sin excepción, y ACRA no lo
ve—. Con `-keep class org.videolan.libvlc.** { *; }`, el mismo paso da
`vlc.evento Playing` y vídeo de 1920×1080 en Discovery HD. Y
`comprobar-aab.py` daba verde con el AAB roto: ahora exige también esas
muestras (`NOMBRES_JNI`).

**Visto en el emulador de Android TV API 22**, APK de release, una pasada:
arranca hasta la bienvenida; el selector consulta el registro; el código de
activación se autorizó desde el panel de abonados de la oficina por su API y
la app entró sola; inicio con catálogo; TV en vivo con registro autorizado,
`config.json` (12 canales, 4 grupos) y guía. Sin `ClassNotFoundException`,
`NoSuchMethodException` ni `SerializationException` de la app (sale un
`ClassNotFoundException` de `GcmScheduler` en nivel D: WorkManager prueba una
dependencia opcional que la app no lleva; no se comprobó si también sale sin
R8, pero la clase no existe en ninguna de las dos compilaciones).

**Lo que el emulador no pudo medir, y por qué no es de R8:**

- **HBO HD (1080p)**: `ERROR_CODE_DECODING_FAILED` en `OMX.google.h264.decoder`
  y la app cae con `SIGSEGV` en el hilo de ExoPlayer. **El rc.7 sin R8, en el
  mismo emulador y el mismo canal, falla igual**, con el mismo `SIGSEGV`. Es
  el decodificador por software del emulador con 1080p.
- **VOD**: el emulador declara un nivel H.264 bajo, así que hasta una película
  720p pide transcodificación (`VideoLevelNotSupported`), y el Jellyfin 12 de
  la oficina contesta **500** al primer segmento — también pidiéndolo con
  `curl` desde la máquina, sin la app. **No es fallo del servidor** (Edgar,
  04-dic): los Jellyfin de los proveedores tienen la transcodificación
  apagada a propósito, porque Katalog entrega todo en H.264 + AAC para que se
  reproduzca directo. Lo que falló es que el decodificador del emulador no
  llega al nivel H.264 del archivo. Lo mismo le pasaría a una caja real con un
  decodificador por debajo de ese nivel. **Katalog respondió el mismo día**
  (medido por su sesión, 11 209 archivos): todo es H.264 High `yuv420p` +
  AAC-LC estéreo, nivel ≤ 4.0 (los 495 en 1080p medidos al 100 %, el resto
  por muestra de 400), salvo **5 archivos con nivel 5.0/4.1 en la etiqueta**,
  cuyo contenido cabe en 4.0; Katalog los va a reetiquetar. El nivel que la
  app declara sale de `getAVCMainLevel()` (`deviceProfile.kt:97`, perfil
  *Main* también para *High*). **Inferido, sin medir:** que el emulador pidiera
  transcodificar hasta un 720p (nivel 3.1) apunta a que su decodificador por
  software no declara el perfil *Main* y el nivel sale 0. En la caja: mirar
  en logcat que la película va directa, sin `TranscodeReasons`.

**Una consecuencia de R8 que no es un fallo pero se nota:** las etiquetas de
logcat que Timber saca del nombre de la clase salen ofuscadas (`I/i`,
`D/u0`). El diagnóstico propio de la sección (`livetv`) no cambia, porque
lleva su etiqueta fija; para lo demás, el mapeo del AAB (o el de
`app/build/outputs/mapping/release/`) y `retrace` lo devuelven a su nombre.

**Estado:** ver abajo. El recorrido, con el APK o el
AAB de release:

- activar con el código de 6 dígitos;
- catálogo, una película y una serie;
- TV en vivo, zapeo y cambio de audio;
- forzar libVLC en un canal (en el emulador ya reproduce; falta verlo en la caja);
- suspender y reactivar desde el panel;
- abrir cada pantalla de Preferencias.

Si pasa, se sube el `rc.7`. El AAB del `rc.6` sale de la carpeta (punto 1 de
`PLAY.md` §8): ya está en Play y se reconstruye desde su etiqueta.

**En la caja, 2026-12-05** (Skyworth YDA, Android 11; el APK release
`palomera-v0.1.0-rc.7-release.apk`, mismo código y R8 que el AAB; instrumentos:
`adb logcat`, capturas, `uiautomator dump` y `/Sessions` de Jellyfin leído
desde el panel). El rc.6 de la caja venía de Play, firmado con la llave de
Google: se desinstaló (pierde datos) y se instaló el rc.7. Una pasada por punto:

- **Activar:** código `412 447` en pantalla, activado por la API del panel →
  «Entró Palomera 0.1.0-rc.7 en 4K Google TV Box».
- **Catálogo, película y serie:** «13 días, 13 noches» y «Dra. Lucía» T1E1,
  las dos `Play method: Direct` y `DirectPlay` en Jellyfin; la posición avanza
  (1601 → 1612 s en 10 s). La búsqueda devuelve películas y episodios.
- **TV en vivo:** registro autorizado, 12 canales, guía. Media3 por hardware;
  `frames.first` 945 ms al entrar y **536–950 ms** en 4 zapeos (canal 22,
  HBO HD, Discovery HD, Béisbol). Un rebuffer al principio por
  `offset.vuelveAlBorde`, no de R8.
- **Audio:** HBO HD con 2 pistas; elegida la inglesa →
  `pista.seleccionada que=audio idioma=eng`.
- **libVLC forzado:** en release no hay menú de desarrollador, así que se puso
  `engine: "libvlc"` para la Skyworth en un `nuestro.json` temporal (serie 4)
  en el servidor de canales de la oficina, y **se borró al terminar**. 3 canales:
  `vlc.evento tipo=Playing`, `frames.first` 345–1016 ms `motor=libvlc`, la app
  viva. Es el cierre por JNI que tenía la primera regla, visto ya en la caja.
- **Suspender y reactivar** (API del panel): al arrancar suspendida, Jellyfin
  contesta 403 y la app vuelve a «¿Quién está mirando?» con el perfil; tras
  reactivar, el perfil entra **sin otro código** (el token se conserva). La
  pantalla de «suspendido» al arrancar es la petición A5, no R8.
- **Preferencias:** Acceso, Personalización, Reproducción (y Avanzado, Video,
  TV en vivo, Audio), Reporte de fallos, Opciones de desarrollador, Acerca de y
  Licencias (lista y detalle) abren con sus textos. Ningún `FATAL`, ni
  `ClassNotFound`/`NoSuchMethod`/`NotFoundException` en toda la sesión.

**Visto de paso, no de R8:**
- el menú de audio enseña las pistas como «spa a1 / eng a2», con el id de
  Flussonic;
- tras activar, la caja usa **dos `DeviceId`**: el del código (`bd36…`, el que
  queda en `/Devices`) y otro para la sesión que reproduce (`ddcb…`, sin
  dispositivo). **Inferido, sin medir en el rc.6:** viene del original, que
  mezcla el usuario en el id. El panel de abonados la cuenta como sesión
  «huérfana».

**Estado: cerrada (2026-12-05)** — el `rc.7` se puede subir a Play.

## La caja ocupaba dos teles de la cuenta: el `DeviceId` del token — 2026-12-05

**Modo B** (identidad de sesión; no toca motor, red de reproducción ni render).

**El fallo (medido, una muestra: la Skyworth con el rc.7, cuenta
`prueba.api.oficina` de la oficina, `MaxActiveSessions: 2`).** Instrumento:
`GET /Sessions` y `GET /Devices` con el cliente del panel de abonados, que ve
una fila por `DeviceId` y por eso puede ver lo contrario. Había **3 sesiones
activas** para dos teles físicas: la Samsung y **dos de la misma caja**
(`bd36…`, la del dispositivo que entró por código, y `ddcb…`, la que
reproducía). Un código de Quick Connect pedido como tele nueva y autorizado por
el panel: `POST /QuickConnect/Authorize` → **403**. Un abonado con plan de 2 y
una caja así no podría activar su segunda tele.

**La causa, leída en la fuente.** Al entrar por código, la app pedía el código
(`Initiate`) con `forUser(UUID aleatorio)`, se autenticaba con el id base y
después hablaba con `forUser(userId)`. Con usuario y contraseña, igual:
`forUser(username)` al entrar y `forUser(userId)` después. Jellyfin abre una
sesión por `DeviceId`, así que cada caja dejaba una sesión de más.

**El arreglo.** La sesión habla con el `DeviceId` **del token**, que se guarda
con la cuenta (`AuthenticationStoreUser.deviceId`, `device_id`, opcional: las
cuentas guardadas antes se siguen leyendo). Con Quick Connect ese id es el de
la petición `Initiate` (`dispositivoDeQuickConnect`); con contraseña,
`forUser(username)`. Lo usan `SessionRepository` y `LiberadorDeTele` (cerrar
sesión y borrar el servidor avisan a la sesión buena). Pruebas:
`DispositivoDeSesionTests` (8); `:app:testDebugUnitTest` y
`:livetv:testDebugUnitTest`, 260 pruebas, en verde.

**Un primer intento falló, y se dice:** guardaba el id de la llamada de
autenticación (el base). En la caja salieron otra vez dos aparatos: `029fa…`
(el base) y `71cdb…` (un hash por usuario). De ahí lo de `Initiate`:
**inferido** de esa medida que Jellyfin crea el token al autorizar el código,
con el id de la petición que lo pidió; no se leyó en la fuente del servidor.

**Medido con el rc.8 final (una muestra, la Skyworth, APK de release con R8):**
quitada la caja desde el panel, la caja pidió código, el panel la activó
(«Entró Palomera 0.1.0-rc.8…»), y `GET /Sessions` de la cuenta dio **2
sesiones**: la caja **una vez** (`ede38789`) y la Samsung. Igual tras
reiniciar la app (entra sin código, por el token guardado). Con ese id:
biblioteca de series y de películas cargan; TV en vivo, `402 ESPN`: Flussonic
sirve `espnsur1abr` a la IP de la caja; «13 días, 13 noches» se reanudó en
`DirectPlay` y Jellyfin lo apunta en la **misma** sesión `ede38789`. El panel
la enseña una sola vez en «En línea».

**No medido:** el inicio con usuario y contraseña (mismo cambio, sin probar en
la caja); varios perfiles en la misma caja; otras cajas Android. Que las cajas
**ya activadas** se queden con la sesión de más hasta que Jellyfin se
reinicie, y luego con una sola, es **inferido** (la sesión vieja `bd36…` nació
al autenticar y seguía 8 h después); por eso no se intenta «adivinar» su id,
que crearía una sesión nueva de más.

**Para Play:** el AAB es
`app/build/outputs/bundle/release/palomera-v0.1.0-rc.8-release.aab`
(`versionCode 10008`, clave de producción). **Sustituye al rc.7**: el rc.7
tiene este fallo y no debería salir a abonados.


## Los tres canales del Flussonic de oficina, y dos fallos intermitentes del 301 — 2026-12-22

**Qué se midió.** Los tres canales que el 8095 de oficina sirve desde el
Flussonic de la oficina —**201 HBO HD**, **301 Discovery HD** (`interlaced:
true`) y **3040 Food PURO 1080p**—, **tres aperturas por canal y dos minutos
cada una**, en la Skyworth con la APK del PR #13. **Una apertura = un arranque
de app**, no un zapeo, y eso es deliberado: el 21-dic quedó medido que
sintonizar justo detrás de otro canal infla el primer cuadro hasta 8 s por el
relevo del decodificador, así que midiendo así el número es del canal.

| Canal | Apertura | 1er cuadro | Al vivo | Cortes | Audios |
|---|---|---|---|---|---|
| **201** HBO HD | 1 / 2 / 3 | 2 284 / 2 097 / 2 064 ms | 16,3 / 16,5 / 15,8 s | 0 / 0 / 0 | 2 — `spa`+`eng` en las tres |
| | **mediana** | **2 097 ms** | | | |
| **301** Discovery HD | 1 | **26 565 ms** | 19,1 s | **5** (4 en régimen) | 2 — `spa`+`eng` |
| | 2 | 2 026 ms | 17,5 s | 0 | **1 — solo `spa`** |
| | 3 | — perdida — | | | |
| **3040** Food PURO | 1 / 2 / 3 | 1 967 / 2 179 / 2 157 ms | 17,7 / 16,9 / 17,0 s | 0 / 0 / 0 | 2 — `spa`+`eng` en las tres |
| | **mediana** | **2 157 ms** | | | |

**El 201 y el 3040 cumplen §10 con holgura:** seis aperturas entre 1 967 y
2 284 ms —objetivo p50 < 2 s, aceptable < 3— y **cero rebuffers en doce minutos
de reproducción**.

**Visto bueno de Edgar, 22-dic:** «Ya los veo bien, cambié entre canales y
funcionan». Con eso queda validado en pantalla que **el desentrelazado por VPU
del 301 se ve bien** —el motor elige `deint=VPU` por el `interlaced: true` del
panel, así que el contrato hace su trabajo— y que **el zapeo entre canales va
bien en TS**, que es dato nuevo: la penalización de ~8 s por relevo del
decodificador se midió sobre fMP4 de Kabecera y aquí no aparece.

### El hallazgo que invierte la recomendación de perfil del 21-dic

**El TS de Flussonic expone las dos pistas de audio.** El de Kabecera no lo
conseguía con ningún parámetro —medido el 21-dic: `separate_audio=true`,
`separate_audio=1` y `filter=tracks:` daban **cero** `EXT-X-MEDIA`, y sólo
`index.fmp4.m3u8` declaraba dos—. Aquí sale de fábrica, y se ve en la caja:
`audio.pistas cuantas=2 idiomas=[spa, eng]` en ocho de las nueve aperturas.

Así que el perfil común recomendado pasa de **fMP4** a **TS (`index.m3u8`), una
sola calidad, audios por `EXT-X-MEDIA`**, con `audioUrls` encima sólo para
Samsung, cuyo AVPlay no sabe cambiar de pista (medido el 04-dic en una TU8200).
Con TS se conservan además los CEA-608, que el fMP4 de Kabecera no declaraba, y
se evita el canal que no daba imagen en fMP4 (el 3035, 3 de 3).

Leído de los playlists el 22-dic, sin reproducir: los tres traen
`TARGETDURATION` **3 o 4** —oscila, porque es el techo redondeado del segmento
más largo de la ventana—, segmentos reales de **2,04 a 3,00 s**, **15 en la
lista**, ventana de **37–38 s**, **ningún `EXT-X-SERVER-CONTROL`**, dos
`EXT-X-MEDIA` (`spa` por defecto y `eng`) y **una sola calidad** 1920×1080 con
`mp4a.40.2`, o sea AAC-LC. Existen además `index.fmp4.m3u8` y `index.ll.m3u8`;
el segundo es el único con `EXT-X-SERVER-CONTROL`, y trae `PART-HOLD-BACK` pero
**no `HOLD-BACK`**, así que leído como lista normal su suelo sería
3 × `TARGETDURATION` = 18 s. La app **no consume LL-HLS** todavía.

**Por qué los segmentos no salen de 2 s aunque se pidieran:** los tres son pase
directo, así que Flussonic sólo puede cortar donde el origen pone un keyframe.
El `segment_duration` y el GOP mandan al transcodificar, y transcodificar vídeo
es lo que §2 prohíbe.

### Los dos fallos intermitentes del 301, y a qué hora ocurrieron

Se abren como pendientes **88** y **89**.

**Edgar cree que vinieron de que él intervino en la caja durante la prueba**, y
conviene dejar escrito que **las horas no lo sostienen para dos de los tres
casos**. El reloj de la caja va 6 h por detrás del de este servidor, comprobado
contra el avance de la campaña:

| | hora de la caja | hora real | ¿coincide con su uso? |
|---|---|---|---|
| r1 301: rescate de tunneled | 21:35:50 → 21:36:16 | 03:35:50 → 03:36:16 | **no**, ~15 min antes |
| r2 301: un solo audio | 21:44:07 | 03:44:07 | **no**, ~7 min antes |
| r3 301: no se pudo entrar | — | 03:53:28 | **sí** |

Su aviso llegó después de que `r3 201` cerrara a las 03:51:37, así que su uso
explica **la apertura perdida del r3** —mi guion reinicia la app en cada
apertura y chocamos por la misma pantalla— y **no** el arranque de 26,5 s ni la
pérdida de la pista de inglés. Queda anotado así porque un pendiente cerrado
con el enunciado equivocado reaparece con otro número tres semanas después.

**Lo que su prueba visual sí cierra** es que, cuando el canal arranca bien, se
ve bien y se zapea bien. Los dos fallos son **intermitentes** —uno de cada dos
en una muestra de dos—, así que verlos funcionar es la muestra buena, no la
ausencia del problema.

### Dos columnas que no deben leerse como mérito

En el 201 y el 3040 los fotogramas descartados salen **0** y los fps **vacíos**,
y eso **no** significa que vayan perfectos: con tunneled encendido el contador
de fotogramas no ve nada (`CLAUDE.md` §6). El único canal con cifras ahí es el
301, y sólo porque el rescate le apagó el tunneled. Antes de leer esos ceros
como un resultado hay que recordar que el instrumento es ciego en ese modo.

### No medido

La distancia real al vivo salió de **16–17 s con 14 000 ms pedidos**,
consistente en los tres canales y las ocho aperturas buenas. No es el suelo de
3 × `TARGETDURATION` —serían 9–12 s—, así que son otros ~2–3 s de origen **sin
identificar**. Con 37 s de ventana sobra margen y no se tocó nada.

Tampoco se midió: el cambio manual a inglés desde la barra (sólo se comprobó que
las dos pistas **se exponen**), ni ninguna otra caja — todo esto sale de **una
sola**, la Skyworth, que §9 advierte que es el mejor caso posible.
