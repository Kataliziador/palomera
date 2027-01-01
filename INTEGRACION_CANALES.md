# INTEGRACION_CANALES.md

**Para quien desarrolla el servicio de canales** (`/home/proyectos/servidor-canales`).

`CONFIG_SCHEMA.md` dice **qué** emitir. Este documento dice **cómo se comporta
la APK de verdad** cuando lo recibe: cuándo pregunta, qué hace con cada cosa,
cómo se degrada y qué no va a hacer nunca.

Leerlo antes de implementar algo que toque la salida.

---

## 1. Si el contrato cambió

```bash
git -C /home/proyectos/jellyfin-livetv-v1 log --oneline -1 -- CONFIG_SCHEMA.md
```

Si no coincide con el commit de la cabecera de tu `docs/CONTRATO.md`, cambió.
Mira el diff antes de copiar:

```bash
git -C /home/proyectos/jellyfin-livetv-v1 log -p <tu-commit>..HEAD -- CONFIG_SCHEMA.md
```

**Los cambios de contrato son siempre compatibles hacia atrás**: campos nuevos,
nunca significados distintos para campos existentes. Si alguna vez hace falta lo
segundo, sube `version` y se avisa aquí.

---

## 2. Cuándo pregunta la APK, y cuántas veces

**Al entrar a la sección, y después cada 15 minutos mientras siga abierta.**
También cuando la caja cambia de servidor.

**Esto cambió el 03-oct y antes aquí decía otra cosa.** Decía «una vez por
entrada a la sección», y era falso: se bajaba **una sola vez por proceso**. Una
caja de salón tiene la app viva días, así que lo que publicabas no llegaba a
nadie que no la reiniciara, y un `message` con `until` podía caducar sin que lo
viera nadie. Lo encontró este proyecto probándolo en un site; está corregido en
la app, no solo en el documento.

Consecuencia para la interfaz del operador: **un cambio tarda hasta 15 minutos
en verse en una caja encendida**, o lo que tarde en reabrirse la app. Conviene
decirlo donde se publica.

- Tiempo de espera: **5 s para conectar, 10 s para leer**. Un servicio que tarde
  más se trata como caído.
- **No hay reintentos inmediatos.** Si falla, se usa la caché y se vuelve a
  intentar en el siguiente ciclo de 15 minutos, o cuando alguien vuelva a
  entrar a la sección.
- **Un documento idéntico no se vuelve a dibujar.** La app compara lo que baja
  con lo que ya tenía y, si no cambió, no toca la pantalla: a quien esté
  navegando la guía no se le mueve el foco cada cuarto de hora. Para ti esto
  solo significa que servir el mismo archivo no cuesta nada.
- Límite de **2 MB**, comprobado **dos veces**: contra la longitud declarada
  antes de leer, y contra lo leído de verdad. Una respuesta troceada ya no se lo
  salta. Pasado el tope **se descarta la descarga entera**, no se trunca: un JSON
  cortado por la mitad daría un error que no diría la causa.
- No se envía ninguna cabecera especial. No hay autenticación (v1).

**Consecuencia para el diseño:** generar el `config.json` **a demanda** es mala
idea. Si tardas 12 s en consultar Flussonic, la app ya se rindió. Genera por tu
cuenta, sirve un archivo ya hecho.

### La cabecera `Authorization`: el contrato ya está escrito, la app aún no la manda

**Nuevo el 2026-12-17, y aquí vais por delante vosotros.** El servidor de
canales atiende la cabecera desde el 13-dic (`1.12.0` y `1.12.1`); **esta app
todavía no la manda** —`ConfigRepository` envía sólo `Accept`—, así que en campo
sigue recibiendo la lista común. El formato y las respuestas quedan en
`CONFIG_SCHEMA.md` §1 para que programarlo no exija volver a decidir nada.

Lo que esto significa para vosotros, en una línea: **nada que cambiar.** Lo que
hay hecho es lo que el contrato describe. Está documentado para que las tres
apps —ésta, la de teléfono y las de LG y Samsung— lo implementen igual.

**Tres cosas del comportamiento actual que conviene no cambiar sin avisar**,
porque la app va a confiar en ellas:

- **sin cabecera, la lista común.** Es lo único que hay en campo hoy y lo que
  reciben todas las cajas instaladas. Si eso dejara de valer, dejarían de
  funcionar;
- **un 503 no vacía la sección**: la app se queda con la caché de ese site. Por
  eso el panel que no contesta acaba en 503 y no en lista vacía, y está bien
  así;
- **el 401 y el 403 llegan tal cual del panel.** La app los va a distinguir
  —uno manda a la pantalla del código, el otro a «servicio suspendido»—, así
  que cambiar cuál se devuelve en qué caso cambia lo que ve el abonado.

**Y una que está marcada como no probada:** la respuesta a `OPTIONS` para los
navegadores de LG y Samsung es código del 13-dic con pruebas de unidad y
**nadie la ha ejercitado desde una tele**. Mientras eso no se haga, que un 403
se pueda leer desde el navegador de una LG es una suposición, no un hecho.

### Lo que cambia para vosotros el 19-dic, y es una cosa

**Un secreto mal configurado deja de servir la lista común: ahora es 401.**
Hasta hoy, un site con el secreto del panel mal puesto se comportaba igual que
uno con un panel antiguo —los dos servían la lista común— y nada lo avisaba.
Quien desplegaba un site no tenía cómo notar que la lista firmada no estaba
funcionando.

Son **dos** de las filas de la tabla del contrato, y las dos pasan a 401:

| situación | antes | ahora |
|---|---|---|
| con cabecera y el site sin el secreto configurado | la lista común | **401** |
| el panel no firma, o el secreto no coincide | la lista común | **401** |

**Sin cabecera sigue siendo la lista común**, y eso no se toca: es lo que
reciben todas las cajas instaladas hoy.

**El precio, dicho claro:** con la lista común un site mal configurado deja a
todos viendo de más y puede durar meses; con el 401 deja a todos sin ver y se
nota el primer día. Edgar eligió el fallo ruidoso a sabiendas. Para vosotros
significa que **el 401 por secreto mal puesto tiene que ser distinguible en
vuestros registros** de un 401 por sesión vencida: el primero lo arregla quien
instaló el site, el segundo el abonado. El cuerpo que sugiere el contrato es
`{"error": "el site no está configurado"}`.

### Y qué hace la app con cada código, que antes no estaba escrito

Decidido el 19-dic. El contrato decía qué contestáis y no qué hace quien lo
lee, así que cada app podía elegir distinto:

| código | la app |
|---|---|
| 200 | usa esa lista y **no la guarda en caché** |
| 401 | vuelve a la pantalla del código |
| 403 | enseña «Servicio suspendido» |
| 503 | **sigue con lo que tenía** y reintenta |

**En esta app el 401 cierra sólo la televisión y deja las películas**, porque
el VOD tiene su propia sesión contra el Jellyfin del ISP. Para vosotros no
cambia nada; se dice para que no os extrañe ver la app viva tras un 401.

**Pero el 403 que vais a devolver casi nunca se va a ver, y conviene que lo
sepáis** (medido el 19-dic en una caja, decidido por Edgar el mismo día). Cuando
el panel suspende a un abonado, **deshabilita su cuenta entera en Jellyfin**, y
entonces la app se para una puerta antes: Jellyfin contesta 403 al abrir y sale
«Servicio suspendido» **sin pedir el `config.json`**. Medido: cero peticiones al
servicio de canales con el abonado suspendido.

Para vosotros esto **no cambia nada de lo que tenéis que implementar** —el 403
sigue siendo obligatorio y es el único aviso que recibe un abonado cuyo site
tenga el panel configurado y la cuenta de Jellyfin viva—, pero sí cambia **cómo
se prueba**: que una tele enseñe «Servicio suspendido» no demuestra que vuestro
403 funcione. Puede venir de Jellyfin. Lo que lo distingue es el registro de la
app, donde el vuestro deja `config.accesoDenegado`.

Y se eligió deliberadamente dejarlo así en esta versión, en vez de añadir al
panel una suspensión que cierre sólo los canales: eso queda para cuando se
quieran vender canales y películas por separado.

**Y al 401 le pasa lo mismo.** Medido el mismo día con la tele borrada del
panel: Jellyfin revoca el token y contesta 401 al abrir, la app vuelve a la
pantalla del código y **tampoco pide el `config.json`**. Así que los dos
códigos vuestros que echan a alguien se disparan hoy desde Jellyfin. Lo que
tenéis que implementar no cambia; lo que no se puede dar por probado en campo,
tampoco.

**Y la cabecera entra en la 1.0.1 de las tres apps, no en lo ya construido.**
La `rc.8` de ésta y las 1.0.0 de Roku y Samsung no la mandan. Lo que lo hace
posible sin coordinar un despliegue es justo la fila que no cambia: sin
cabecera, lista común.

### Lo que os pedimos ahora, y es una línea de JSON

**Decidido el 28-dic.** Poned en la raíz del `config.json` **común** —el que
servís cuando no hay cabecera— este campo cuando el site tenga configurado el
secreto del panel:

```json
"listaPorAbonado": true
```

**Qué hace la app con él:** si dice que sí, vuelve a pedir el `config.json`
firmado y a partir de ahí ese abonado ve su lista y sus perfiles. Si dice que
no, o si este site nunca dijo nada, la app se comporta **exactamente como hoy**
y pide sin firmar. Nada de lo que ya funciona cambia.

**Y para apagarlo hay que decir que no: `"listaPorAbonado": false`.**
Corregido el 01-ene, porque este párrafo decía «si el campo no está … como
hoy» y eso sólo vale para un site que nunca lo declaró. **Quitar el campo no
apaga nada** en un site que ya había dicho que sí: la app conserva lo que cada
site declaró la última vez, y lo hacen igual Android TV y Roku.

Eso es a propósito. El campo lo calculáis en tiempo de ejecución desde el
secreto del panel, así que un `config.json` sin él suele ser una versión vieja
del servicio y no un site que se quedó sin panel; si lo tratáramos como un «no»,
un redespliegue le devolvería a todos vuestros abonados la lista completa, y el
síntoma —ver **más** canales— no lo reporta nadie.

**Lo que esto os pide:** cuando un site deje de servir listas por abonado,
emitid `false` durante un tiempo en vez de quitar el campo de golpe. Y mientras
tanto, **entregad la lista común aunque os llegue la cabecera**: así una caja
que aún no se ha enterado no recibe un 401, que es lo que la mandaría a la
pantalla del código.

**Por qué os lo pedimos a vosotros y no lo encendemos nosotros.** Hasta hoy lo
decidía un interruptor dentro de cada caja, así que los perfiles sólo
funcionaban donde alguien hubiera ido a encenderlo. Y no podíamos encenderlo de
fábrica: en un site sin el secreto puesto, la respuesta firmada es un **401**, y
un 401 manda al abonado a la pantalla de «activa tu televisión». O sea que
equivocarse aquí no deja a nadie con la lista común: deja a todo un site
llamando a su proveedor.

**Vosotros sois los únicos que lo sabéis sin que nadie os lo diga.** El
servicio ya decide con `if sesion and config.panel_secreto:`; el campo es
publicar algo que ya tenéis a mano.

**Y la versión que de verdad queremos:** no lo declaréis porque el secreto
*esté puesto*, sino porque *funciona*. Una comprobación contra el panel al
arrancar —como las que ya hacéis con Flussonic y con la guía en `/health`— y el
campo sale de ahí. La diferencia importa: hoy un secreto **mal** puesto da el
mismo 401 que uno ausente, y ése es el caso que este campo no cubre.

**Ausente y `false` no son lo mismo para nosotros**, aunque hagan lo mismo: el
primero es «esta versión del servicio no habla de esto» y el segundo «este site
dice que no». Un `config.json` **sin** el campo no apaga lo que el site ya
había declarado, para que una vuelta atrás vuestra no le quite los perfiles a
un site que los tenía.

---

## 3. La escalera de respaldo

La app nunca se queda sin lista. Por orden:

```
1. Registro de sites (channelsUrl)   → si dice dónde estás
2. Derivar: host de Jellyfin, :8097  → la convención
3. Caché de ese servidor             → lo último bueno que bajó
4. Lista de arranque del BuildConfig → los seis canales de desarrollo
```

Dos cosas que esto implica y conviene tener presentes:

- **Una lista vieja gana a ninguna.** Si tu servicio responde con un documento
  roto, la app **conserva** la caché y sigue con ella. No se "limpia".
- **Si la app acaba en el escalón 4, está enseñando canales de desarrollo**, con
  URLs del Flussonic de pruebas. Sale en el log como `catalogo.desdeArranque`.
  Si lo ves en un site de cliente, algo va muy mal.

La caché se guarda **por servidor** (`config-<uuid>.json`). Una caja que cambie
de site no hereda la lista de la anterior.

**Y desde el 01-ene, también por abonado** cuando el site declara
`listaPorAbonado`: `config-<uuid>_<abonado>.json`. Con una sola lista por
servidor, dos perfiles del mismo contrato compartían archivo, así que una
petición que fallara devolvía desde disco la lista del **otro** perfil.

Lo que eso significa para vosotros, y es lo único que cambia de lo que ya
sabíais:

- si vuestra respuesta firmada no llega, cada perfil se queda con **su** última
  lista, no con la común;
- si ese perfil nunca llegó a bajar ninguna, la caja se queda **sin canales** y
  dice que no pudo hablar con el servidor. No se inventa una lista;
- con **401** o **403** no se usa ninguna copia, como ya estaba escrito.

Misma regla en la app de Roku, acordada el mismo día.

### Podéis servir por HTTPS, y desde el 28-oct también a las cajas viejas

Lo normal es `http` dentro de la LAN del ISP y ahí no hay nada que decidir. Pero
si publicáis el `config.json` o el XMLTV **hacia fuera con un certificado de
Let's Encrypt**, hasta el 28-oct eso rompía en silencio una parte del parque:

**Android no trae ninguna raíz de ISRG hasta la 7.1.1.** En una caja de Android
5.0 a 7.1.0 la descarga fallaba por certificado, y el síntoma no se parecía a un
problema de TLS: la caja entraba a Jellyfin, conseguía autorización y la sección
de canales aparecía **vacía**, o con la guía vacía, mientras las cajas modernas
del mismo site funcionaban. `minSdk` de la APK es 21, así que ese parque existe.

Ahora la app lleva dentro las raíces **ISRG Root X1, X2, YR y YE** y las usa
para sus tres descargas propias —registro, `config.json` y XMLTV— además de las
del sistema. Para vosotros significa:

- **un certificado de Let's Encrypt vale**, sin hacer nada por vuestra parte;
- **un certificado autofirmado sigue sin valer**, y seguirá: la verificación es
  completa, lo que se añadió es una autoridad legítima más, no una excepción.
  Si lo probáis con uno autofirmado, falla en todas las cajas, no solo en las
  viejas;
- si usáis **otra** autoridad, comprobadlo en una caja anterior a 7.1.1 antes de
  desplegar, porque ahí solo valen las del sistema.

---

## 4. Qué hace la app con cada cosa, de verdad

### Lo que descarta en silencio y lo que tira entero

| Situación | Qué pasa |
|---|---|
| Falta `version` | **se rechaza el documento entero**, se conserva la caché |
| No hay ni un canal utilizable | **se rechaza el documento entero** |
| Un canal sin `id`, `name` o `url` | se descarta ese canal, el resto sigue |
| URL que no empieza por `http`/`https` | se descarta ese canal |
| `id` repetido | se descarta el segundo |
| Grupo no declarado | el canal queda suelto, bajo «Otros» |
| `version` mayor de la que entiende | **se usa igual**, ignorando lo que no reconoce |
| Campo desconocido | se ignora en silencio |

**Que un canal se descarte no es visible en pantalla.** Solo en el log
(`config.canalDescartado indice=N motivo=…`). Un lineup con tres canales mal
formados se ve como un lineup de tres canales menos, sin más.

### El orden de la guía

`number`, luego `order`, luego el nombre. Un canal sin `number` va después de
todos los que sí lo traen.

«Favoritos» no se declara: la app lo construye con lo que marque el abonado y va
siempre primero. Un canal favorito aparece **dos veces**, arriba y en su grupo.

### `defaultChannel` solo decide la **primera** vez

La app recuerda el último canal que se sintonizó en esa caja y le da el foco al
volver a la guía. `defaultChannel` es el respaldo para cuando **no hay
historia** —una caja recién instalada— y para cuando el último canal ya no está
en el lineup.

O sea: no sirve para «empujar» a los abonados a un canal. Elígelo pensando en el
primer arranque, que es cuando alguien se forma una opinión del servicio.

### El aviso del operador se dibuja en la sección, no sobre el vídeo

Es información del ISP, no del canal, y taparle la imagen al abonado con el
recado de su proveedor no sería un intercambio justo. Va bajo la marca, discreto.

**Pon siempre `until`.** El fallo previsible no es el texto: es el aviso que
nadie quitó.

### Un canal caído: márcalo, no lo quites

`unavailable: true` **está implementado y completo**:

- **En la guía**, la tarjeta lleva una etiqueta roja de «sin señal» en lugar
  del distintivo HD. El abonado lo ve **antes** de entrar, que es cuando
  sirve.
- **Al sintonizarlo**, se enseña su nombre y `unavailableMessage` en vez de
  intentar reproducir. No se abre decodificador ni se toca la red.

**Hecho el 07-oct en vuestro proyecto** (`9c13b50`): los cinco motivos que
venían de Flussonic publican ahora el canal marcado en vez de retirarlo.

Lo que la app pone de su parte: **a un canal marcado no se le exige `url`.** No
se va a abrir nunca, así que inventarle una dirección que no lleva a ninguna
parte —el caso del stream que ya no existe— sobraba. Un canal **sin** marcar
sigue necesitándola.

Hoy un stream apagado desaparece del `config.json`, y eso en la caja se ve como
**un canal que se esfuma del listado sin explicación**. Pasó de verdad el
07-oct: `estrellashd` cayó en origen y la app pasó de 10 canales a 9 en el
siguiente refresco. La app hizo lo correcto —enseña lo que publicáis— y aun así
desconcierta a quien lo mira. Un hueco en la numeración es peor que un canal
marcado: el abonado cree que lo perdió.

**El motivo por el que lo descartasteis ya no existe.** Vuestra bitácora dice
que un canal marcado «no disponible» seguiría sin poder verse días después de
volver, porque *«la APK baja la lista una vez por arranque»*. Eso era cierto y
dejó de serlo: **la lista se recarga cada 15 minutos** mientras la sección está
abierta, y entera al arrancar la app. Un canal que vuelve se destapa solo en el
siguiente ciclo, igual de rápido que se marcaría.

Los dos relojes, para que el cálculo esté a la vista:

| | Cadencia |
|---|---|
| Vosotros leéis Flussonic | cada 30 s |
| La app recarga la lista | cada 15 min, con la sección abierta |

O sea: **como mucho ~15 min desde que el stream vuelve hasta que el abonado lo
ve normal**, y lo mismo para marcarlo cuando cae. Retirarlo no es más rápido
—usa exactamente los mismos dos relojes—, solo es más desconcertante.

**Si aun así preferís retirarlo** en algún caso, lo que pedimos es histéresis:
no retirar hasta que lleve caído un buen rato. Un corte de un minuto no debería
borrar un canal del listado durante quince.

### El endpoint es `index.m3u8`, y no es un detalle

**`mono.m3u8` solo expone una pista de audio a Media3.** Medido el 02-oct sobre
un segmento de `discoveryhd` con dos PIDs (`0xdd` spa, `0xde` eng): por el media
playlist la app veía **una** pista; por el master, **tres**.

La causa es cómo se declaran: el master publica los audios como `EXT-X-MEDIA`
separadas y Media3 los trata como renditions; multiplexados en el mismo TS, el
extractor solo saca uno.

**Importa más de lo que parece:** en algunos satélites la etiqueta de idioma
miente —una pista marcada `spa` trae inglés— y si la app solo expone una, el
abonado no tiene salida.

**Emite siempre `audioDefault`**, en todos los canales. La app lo usa como valor
por defecto y el abonado puede cambiarlo; su elección manda para el resto de la
sintonía.

### fMP4: `cmafUrl`, otra dirección más, y la app la prefiere

**Nuevo el 2026-12-19.** Si un canal puede servirse también empaquetado en
CMAF/fMP4 —el `index.fmp4.m3u8` de Flussonic—, emítelo **además** de `url`:

```json
"url":     "http://10.0.0.5:8181/kab/index.m3u8",
"cmafUrl": "http://10.0.0.5:8181/kab/index.fmp4.m3u8"
```

Va **solo**, sin offset de pareja: es el mismo directo con el mismo retardo,
así que el `targetOffsetMs` del canal sirve para los dos.

**Qué hace la app de Android TV con él, y esto es lo que cambia para vosotros.**
A diferencia de `lowLatencyUrl`, que se lee y no se usa, **`cmafUrl` se
prefiere**: si viene, la app reproduce esa dirección en vez de `url`. Hoy va
detrás de un interruptor apagado de fábrica y pendiente de validación en
pantalla, así que mientras tanto se comporta como antes; cuando se encienda, el
canal que traiga `cmafUrl` se verá por ahí.

**Si falla, la app vuelve sola al `url`** y lo registra como
`cmaf.descartado` — pero **solo cuando el error habla del formato** (contenedor
que no se interpreta o no se soporta, decoder que no arranca). Un error de red
no descarta nada: un canal caído por lluvia es un estado temporal y no puede
dejar a la caja en TS hasta que alguien la reinicie.

**No lo pongas en `url`.** Vale entero el aviso de la sección siguiente: hay
tres clientes leyendo el mismo `config.json` y copiar H.264 en fMP4 falla en
varios firmwares de Samsung Tizen. Sustituir la `url` le quita el canal a ese
cliente; añadir el campo no le quita nada.

**Y hay una contrapartida que conviene que sepáis antes de emitirlo.** Medido
el 19-dic sobre el canal de Kabecera 0.29.0, en una sola caja: el fMP4 da el
primer fotograma en ~0,8 s contra ~1,25 del TS y expone **dos pistas de audio
donde el TS expone una**, pero **pierde los subtítulos CEA-608**, que viajan
incrustados en el vídeo del TS. En un canal que los emita, emitir `cmafUrl` es
cambiar subtítulos por idiomas de audio. En uno que no, es ganancia limpia.

**Una `cmafUrl` mal escrita no tira el canal**: si no empieza por `http://` o
`https://` la app la ignora, avisa y sigue con `url`.

**Un canal MPEG-2 no puede llevarla**, por lo mismo que no puede llevar el par
de baja latencia: CMAF no transporta MPEG-2 y falla de la peor forma —el
master contesta `200` y lo muerto es el playlist de vídeo—. Comprobadlo
pidiendo la pista, no el master.

**Si el canal lleva token de Kabecera, la `cmafUrl` lo lleva también.** Es la
misma regla que ya vale para `url`, `lowLatencyUrl` y `audioUrls`: **todas** las
direcciones del canal o ninguna. Una dirección opcional sin token no da la cara
hasta que un cliente la prefiere, y la app de Android TV la prefiere.

### Baja latencia: un par de campos aparte, y nunca en lugar de `url`

**Nuevo el 2026-11-22.** Si un canal puede servirse también por LL-HLS
—segmentos partidos en trozos de ~0,44 s, el `index.ll.m3u8` de Flussonic—,
emítelo **además** de `url`:

```json
"url": "http://10.0.0.5:8181/tudn/index.m3u8?separate_audio=true",
"targetOffsetMs": 10080,
"lowLatencyUrl": "http://10.0.0.5:8181/tudn/index.ll.m3u8",
"lowLatencyTargetOffsetMs": 3000
```

**No lo pongas en `url`.** Hoy hay tres clientes leyendo el mismo
`config.json` y **uno no puede con ese transporte**: medido el 22-nov sobre el
mismo canal, Android lo reproduce, Roku lo abre y una Samsung Tizen muestra
«sin señal». LL-HLS empaqueta en CMAF, y copiar H.264 en fMP4 falla en varios
firmwares de Tizen. Sustituir la `url` le quita el canal a ese cliente; añadir
el par no le quita nada, porque sigue leyendo `url` como siempre.

Por eso mismo **puedes desplegarlo cuando quieras**: un cliente que no conozca
los campos los ignora. No hay que coordinar nada con nosotros.

**Los dos campos van juntos.** Si emites la URL sin su offset, la app pide el
transporte rápido con el objetivo de latencia del lento y **la mejora no
aparece** — el `targetOffsetMs` que la app manda al reproductor tiene
precedencia sobre el `PART-HOLD-BACK` del playlist. No da ningún otro síntoma,
así que es un error que se descubre tarde.

**El valor: el doble del `PART-HOLD-BACK` que declare ese playlist.** Con el
1,5 s habitual de Flussonic, 3000. Menos es operar en el borde de lo que el
servidor garantiza.

**No lo emitas en un canal MPEG-2**, y no te fíes del master para decidirlo:
CMAF no transporta MPEG-2, y Flussonic responde `200` al `index.ll.m3u8` con su
`EXT-X-STREAM-INF` mientras el playlist de la pista de vídeo va vacío. Pide la
**pista**, comprueba que trae `EXT-X-PART`, y solo entonces emite el par. Si
no, el canal se vería negro y los demás perfectos — el fallo más caro de
diagnosticar que hay.

**El `?separate_audio=true` no va en la URL de baja latencia.** Medido el
22-nov: `index.ll.m3u8` ya apunta la variante a `tracks-v1`, que es vídeo puro
con los audios como `EXT-X-MEDIA`, así que hace de fábrica lo que el parámetro
conseguía en el normal. Los dos declaran las mismas pistas.

**Y conserva el ABR:** medido sobre un stream de dos calidades, el master de
baja latencia trae las dos (1024×576 y 1280×720). No hay que elegir entre
baja latencia y calidad adaptativa.

### Lo que la app mide y prefiere sobre lo que digas

- **La insignia HD** es `hd || alturaMedida >= 720`. Tu campo ayuda antes de
  abrir el canal; después manda la medición.
- **El códec** es una pista. Si el stream lo desmiente, manda el stream, la app
  rehace su plan de decodificación y registra `plan.codecDiscrepante`. **Emítelo
  igual**: la cascada decide antes de abrir el stream.
- **El aspecto** sale del SAR del stream, nunca del `config.json`.

### `targetOffsetMs`: no mandéis 8000 a ciegas, calculadlo de la ventana

Nuestro valor de fábrica es 8000 y **es un último recurso, no una
recomendación**. Medido en la caja el 09-oct sobre un canal con ventana DVR de
32 s, misma caja y mismo origen en las dos columnas:

| `targetOffsetMs` | Dónde se asienta la app | Buffer | Cortes |
|---|---|---|---|
| 8000 | **11,3 s** del directo | 3,6 a 10 s | **15 por hora** |
| 14000 | 15,9 s | 6,9 a 13,5 s | **0 en 38 minutos** |

Dos cosas que explican la tabla:

1. **Lo que pidáis no es donde se asienta: siempre sale algo más.** Medido dos
   veces —8000 → 11,3 s el 09-oct, 14000 → 16,7 s el 10-oct— y confirmado en la
   fuente del reproductor:

   ```
   real ≈ pedido + hasta un segmento
   ```

   El arranque se calcula como `duración − pedido` y luego **se redondea hacia
   atrás al principio del segmento que lo contiene**, así que cuanto más largos
   sean vuestros segmentos, más se aleja del valor pedido. Con segmentos de
   2,8 s, pedir 14 000 puede dar 16 800.

   Consecuencia para el generador: **el margen hay que dejarlo en el cálculo**,
   restando una duración de segmento, no esperando que el cliente lo ajuste.
   Lo veréis en `offset.noSeAplica`.
2. **El techo del buffer es la distancia al directo**, no la configuración de la
   app: no se puede tener cargado más de lo que hay publicado por delante. Un
   offset pequeño es un colchón pequeño, y entonces cualquier jitter del origen
   —medido: uno de cada cinco segmentos llega ~1 s tarde— se nota.

Así que el generador debería publicarlo **por canal, calculado de la ventana que
mida**. El servicio de canales lo hace desde el 09-oct: el 45 % de la ventana,
con suelo en 8000 y techo en 14000. El 45 % y no la mitad porque **la app vuelve
al borde por encima de media ventana más tres segundos**: un valor pegado a ese
límite lo dispara cualquier parpadeo, y entonces sale `offset.vuelveAlBorde`.

> **Y ese 45 % no basta, por el segmento de más.** Medido el 10-oct en
> `mileniosd`: ventana 33,6 s, pedido 14 000 —el techo—, real **19,0-19,5 s**, y
> el umbral de la vuelta al borde en 16,8 + 3 = 19,8. Quedan entre 300 y 800 ms.
> **No bajéis el offset por esto:** subirlo a 14 000 es lo que llevó los cortes
> de 15 por hora a cero, y estrecharlo para esquivar nuestro umbral cambiaría un
> problema real por uno nuestro. **El arreglo es de la app** y está apuntado
> (pendiente 72 de `LIVETV_LOG.md`): el umbral debe medirse contra el offset
> alcanzable, no contra una fracción de la ventana.

### Un decoder que existe y entrega mal: `blockedDecoders`

Nuevo el 09-oct, en los `deviceOverrides` (`CONFIG_SCHEMA.md` §7). Es **nuestro**,
no del ISP, y lo inyecta el generador como el resto de esa tabla.

Sale de medir la Skyworth: su único decoder de MPEG-2 declara estar ahí y
entrega **la mitad de la cadencia** —15,0 fps sobre una fuente de 29,97, con
cero fotogramas perdidos—, que en pantalla se ve como peine e imagen lenta.
Nada en `MediaCodecList` lo delata, así que la caja no lo puede descubrir sola.

Vetado por nombre, ese códec se queda sin decoder de plataforma y la cascada
cae al reproductor de respaldo por el camino que ya existía. **Lo que no se usa
para esto es `vpuDeinterlaces: false`**, y conviene entender por qué, porque es
el error que parecía la solución: el chip de esa caja **sí** desentrelaza el
H.264 1080i, y declararlo al revés se llevaría a software tres canales que van
perfectos por hardware — medido, del 14 % de CPU al 63 %.

La regla general: **`vpuDeinterlaces` habla de una capacidad del modelo;
`blockedDecoders` habla de una pieza concreta que funciona mal.** Un defecto de
un códec se nombra por el decoder.

### `interlaced` es el único campo que no podéis calcular

Y es el único que la app **no puede medir ni corregir por su cuenta**, al
contrario que los tres de arriba. Si llega mal, se queda mal.

**Qué significa, exactamente:** «este canal necesita que alguien lo
desentrelace». No es el `field_order` del flujo. Lo decimos así porque son
cosas distintas y lo tenemos medido: de los seis canales de desarrollo, tres
declaran entrelazado y llevan cine progresivo con cadencia 3:2 —`CHANNELS.md`
§3.quinquies, 286 imágenes analizadas por canal—. El flujo dice una cosa y el
contenido es otra.

**Para qué lo usa la app.** Es la única entrada que hace que la cascada pida
desentrelazado, y con ella que un canal vaya al reproductor de respaldo
(libVLC, por software) en las cajas cuyo chip no desentrelaza —nivel 2 de
`LIVETV_ENGINE.md` §4.4, gobernado por `vpuDeinterlaces: false` en
`deviceOverrides`—. **Publicado como progresivo, ese respaldo no se activa
nunca**, y en esas cajas el abonado ve peine en los movimientos.

**No lo saquéis solo de la API de Flussonic.** Medido el 09-oct contra el
headend de pruebas, con `select=stats.media_info`:

```
test-sat77w-estrellassd-mp2v  mp2v 480   is_progressive=true    ← medido 480i tt
test-sat77w-estrellashd-mp4   h264 1080  is_progressive=false   ← cine progresivo 3:2
```

No es que el dato falte y se pueda tratar como «no se sabe»: **afirma lo
contrario de lo que hay**, y en MPEG-2 pasa siempre. `field_order` no viene en
la respuesta de la API v3.

**Lo que pedimos, y ya está hecho:** que el operador pueda corregir ese campo a
mano en el lineup de su site, aunque el canal salga de un `stream`. El servicio
de canales lo implementó el 09-oct —en el panel es «Barrido», dentro de «La
señal»— y lo escrito gana sobre Flussonic; vacío sigue siendo lo que diga la
API. Los otros tres campos calculados (`url`, `videoCodec`, `audioCodec`) siguen
siendo un error escritos a mano, y ahí tienen razón: Flussonic sí los sabe.

**La regla para decidirlo es de pantalla:** si en la tele se ve peine, va
entrelazado. No hay forma de contestarlo desde una API, y por eso es la primera
pregunta del `config.json` que exige mirar un canal.

Si falta, sigue siendo `false` y no cambia nada de lo que ya funciona: la app
lee el campo igual que antes y no hay que subir `version`.

---

## 4.bis La guía (EPG): sí, y con gzip

**Implementado el 05-oct.** Preguntabais en `PETICION_APK` §3.2 si la app
acepta `Content-Encoding: gzip`: **sí, y lo pide siempre**. Podéis activarlo.

Lo que la app hace con `epg: { url, refreshMinutes }`:

- **Descarga el XMLTV a disco, no a memoria.** Por eso el tope es alto —24 MB
  ya descomprimidos— y no el de 2 MB del `config.json`. Ese límite no os afecta
  porque la guía **no viaja dentro** del `config.json`, que era el motivo de
  separarlos.
- **Respeta `refreshMinutes`.** Con 1440 es una descarga al día, no una por
  entrada a la sección. Lo pedíais en §3.1 y está así.
- **La caché se indexa por servidor.** Una caja que cambia de site no hereda la
  parrilla del anterior.
- **Relee lo guardado cuando el tiempo sale de la ventana** que tiene en
  memoria, sin volver a la red. Una caja encendida toda la noche sigue
  enseñando programación por la mañana aunque la guía del servidor no haya
  cambiado.
- **Esa ventana pasa de 6 h a 14 h, y hoy está en borrador** (01-ene, detrás de
  un interruptor del menú de desarrollador y apagado de fábrica). No os pide
  nada nuevo: la app interpreta más de lo que ya emitís. Lo que sí se vuelve
  exigible es que el XMLTV **llegue hasta el final del día** y no hasta dentro
  de seis horas; quien emita menos se degrada sin error, enseñando lo que haya.
  Medido el 01-ene sobre 153 canales simulados: de 1 675 a 2 695 programas, que
  son **≈116 KB más de memoria** en la caja (el coste por programa está
  calculado, no medido). Detalle y método en `CONFIG_SCHEMA.md` §5.

### Lo que se descarta, y lo que eso significa para vosotros

Nada de esto tira la guía entera: se descarta la entrada y se cuenta.

| Qué | Por qué |
|---|---|
| `<programme>` sin `stop` | sin fin no se sabe cuánto queda, y la barra de progreso mentiría. **Emitidlo siempre** |
| `<programme>` sin título, sin `start` o con fechas ilegibles | no hay nada que enseñar |
| Un `channel` que no está en `channels` | normal si servís la guía de un lineup mayor. Si **no casa ninguno**, se registra `epg.canalesSinCorrespondencia` y eso significa que la clave no es la que creemos |
| Lo que cae fuera de la ventana | se cuenta como `fueraDeVentana`, no es un error |

**Las horas sin desfase se toman como UTC.** La especificación de XMLTV dice
que sin él son hora local del generador, y eso no se puede saber desde la caja:
puede estar en otro huso que el site. Vuestro `+0000` es lo correcto —**seguid
emitiéndolo siempre**—; sin él, la guía saldría corrida unas horas, que es
visible pero molesto.

**`desc`, `icon` y `category` se ignoran** por ahora y no estorban. Emitidlos si
ya los tenéis.

### Cómo comprobar que llegó

```
epg.descargada bytes=90078 comprimido=false
epg.interpretada canales=7 programas=59 descartados=0 fueraDeVentana=142 canalesDesconocidos=0
epg.lista origen=RED canales=7 programas=59 antiguedadMin=0
```

`descartados=0` y `canalesDesconocidos=0` son lo que queréis ver. Si
`canales=0` con `canalesDesconocidos` alto, los `id` no casan.

---

## 5. Lo que se interpreta pero todavía no se usa

Emítelo de todas formas: el día que se implemente, los sites ya lo traerán y no
habrá que volver a pasar por ellos.

| Campo | Estado | Pendiente |
|---|---|---|
| `logoUrl` | **implementado**: guía y barra, con iniciales de respaldo | — |
| `audioDefault` | **implementado**: elige la pista al sintonizar | — |
| `message` | **implementado**: se dibuja en la sección y caduca solo | — |
| `brand` | **implementado**: nombre, logo y acento | — |
| `defaultChannel` | **implementado**: decide el foco la primera vez | — |
| `extras` | **implementado**: barra del canal y cabecera de la sección | — |
| `aliases` | **implementado**: la búsqueda de la sección los usa | — |
| `cmafUrl` | **se prefiere a `url`** tras un interruptor apagado de fábrica | encenderlo de fábrica, tras validar en pantalla |
| `rating`, `backupUrl` | se leen; sin comportamiento por diseño | — |
| `epg` | **implementado**: programa actual y siguiente en la barra (§4.bis) | la guía por canal en rejilla, no |
| `unavailable` | **implementado y completo**: etiqueta «sin señal» en la tarjeta y aviso al entrar | — |

**Los `aliases` ya se buscan.** La sección tiene búsqueda: se abre con «Buscar
canal», filtra mientras se escribe y casa contra el nombre **y** los alias,
ignorando acentos, mayúsculas, signos y espacios. Un alias **exacto** gana a un
nombre que solo empieza igual —«canal 2» enseña «Estrellas HD» antes que «Canal
22»—, y una consulta de solo dígitos busca el número.

No hay corrección de erratas: si a un canal se le llama de una forma concreta,
esa forma va en `aliases`. Son el único sitio donde cabe el nombre que usa el
abonado y no el comercial.

**`audioDefault` ya elige la pista al sintonizar.** Emítelo en **todos** los
canales: es la única clave que sirve, porque los PIDs los renumera Flussonic. Y
es un valor por defecto — si la etiqueta del satélite miente, el abonado lo
cambia y su elección manda.

**Los `extras` ya se dibujan, y en dos sitios distintos.** Los del canal, en la
barra, bajo «Luego»; los de la raíz, en la cabecera de la sección, bajo el
nombre del proveedor. Los primeros hablan del canal, los segundos del servicio,
y **no hay un tercer sitio**: las tarjetas de la guía no los enseñan, porque con
120 canales una tarjeta tiene que leerse de un vistazo.

Los topes son **6 entradas, 24 caracteres de etiqueta y 40 de valor**, y lo que
sobra **se recorta en silencio**: sin `label` o sin `value` la entrada
desaparece, y una etiqueta larga se publica cortada. El abonado no ve ningún
aviso —leería media palabra y nada más—, así que el único rastro es
`config.extrasRecortados de=<canal|raíz> recibidos=N publicados=M`. **Si lo ves
en tu log, el texto que escribiste no es el que sale en pantalla.**

**`logoUrl` se dibuja en la guía y en la barra**, con las iniciales del canal
como respaldo cuando falta **o cuando la imagen no carga**. La imagen se ajusta
dentro sin recortarse, así que un logo apaisado se ve entero.

Una URL rota no deja un hueco: cae a las iniciales. **Una errata en el logo no
se nota en pantalla** — se nota mirando que el logo no sale. Y los nombres de
archivo deben ser inmutables: la app cachea por URL y no invalida.

---

## 5.bis Perfiles: dos campos nuevos, y ninguno os obliga a nada hoy

**Añadido el 21-dic con la fase 3 de perfiles.** El contrato creció con
`audiencia` por canal (`CONFIG_SCHEMA.md` §4) y `capacidades` en la raíz (§8).
**Los dos se suman: un servicio que no los emita se comporta exactamente como
hoy**, y eso no es cortesía, es la condición que hace esto desplegable.

### `audiencia`: lo que la app hace con él

| lo que emitís | lo que la app hace **hoy** | lo que hará con perfiles |
|---|---|---|
| nada | nada: todos los canales se ven | igual |
| `general` | nada | igual |
| `infantil` | nada | es lo **único** que ve un perfil infantil |
| `adultos` | nada | se esconde hasta que el abonado desbloquee con PIN |
| algo que no conoce | — | lo trata como `general` y lo registra |

**Un valor desconocido cae a `general`, nunca a `adultos`.** Si cayera a
`adultos`, una errata en vuestra grilla escondería un canal de la señal abierta
detrás de un PIN y nadie sabría por qué.

### Y hay una regla que os toca a vosotros, no a la app

**El servicio de canales no manda canales `adultos` a una app que no declare
que entiende `audiencia`.** No es una sugerencia: es lo que impide que las
versiones ya publicadas —la `rc.8` de Android TV y las `1.0.0` de Roku y
Samsung, que son casi todo el parque— reciban esos canales **sin ningún PIN
delante** en cuanto un site marque su grilla.

**Cómo sabéis si la entiende: lo dice en la petición**, con un parámetro:

```
GET /config.json?entiende=audiencia
```

Lista separada por comas; lo que no esté, no se entiende. Sin el parámetro,
**omitidlos**.

**Corregido el 21-dic, y antes decía otra cosa:** que lo dedujerais del `Client`
y la `Version` de la cabecera. **No sirve**, y lo demostró la revisión de la app
de Samsung mirando su propio código: manda `Client="Palomera"` y
`Version="3.1.1"`, que es la versión de **Moonfin**, la base sobre la que está
hecha, no la de Palomera. Una lista de «apps que saben» por ese número le habría
dado permiso a quien no lo tiene, y ése es el único sitio de esta fase donde
equivocarse enseña contenido de adultos sin PIN.

**No hace falta que mantengáis ninguna lista**, que es la otra ventaja: la
pregunta deja de ser «¿qué versión es ésta y qué sabe?» y pasa a ser «¿trae el
parámetro?».

### `capacidades`: decidlo, aunque todavía no sirva de nada

```json
"capacidades": { "perfiles": 1, "marca": 2, "audiencia": true, "jellyfin": "12.4.0" }
```

La app aún no lee nada de esto. Emitirlo igual **cuesta cuatro líneas** y evita
el único fallo feo de esta fase: una app nueva que enseñe un selector de
perfiles contra un site cuyo panel todavía no los sirve. Sin el campo, la app no
tiene forma de saberlo más que probando y fallando.

**Si no ponéis `perfiles`, la app esconde los perfiles enteros.** Ése es el
valor por defecto, y es el correcto: ningún site queda a medias por omisión.

### Jellyfin 12.4 en el site, y ya hacía falta antes de los perfiles

**Medido el 21-dic por la sesión del panel**, en servidores vacíos y aparte: en
Jellyfin 12.0 el arranque de la app crece con el número de usuarios del
**servidor entero** —13 s con 1 000 usuarios, 67 s con 5 000—, porque al armar
el menú carga a todos para ver si el que pregunta tiene TV en vivo. Desde 12.1
mira sólo a ese usuario; en 12.4 con 5 000 usuarios el arranque es de 0,23 s.

Con un usuario por contrato, **un ISP de 1 000 abonados en 12.0 ya tarda 13 s
hoy**. Si vuestro site está en 12.0 o en 10.x, eso se nota antes que cualquier
cosa de este documento.

---

## 6. Lo que la APK no va a hacer

No lo pidas ni lo diseñes esperándolo:

- **No transcodifica nada.** Ni vídeo ni audio. Si llega en un códec que la caja
  no decodifica, no suena.
- **No lleva decoders de MP2, MP3 ni AC-3**, y no los va a llevar. Por eso la
  regla del AAC no es una preferencia.
- **Sí hace ABR, y desde el 02-nov es lo que se quiere.** El endpoint sigue
  siendo `index.m3u8`, y el master puede traer **varias calidades**: el motor
  elige la que aguante la red del abonado.

  **Esto cambió el 02-nov** (`CLAUDE.md` §6). Antes esta línea decía «no hace
  ABR» y te pedía publicar `index.m3u8?filter=tracks:v<N>a<M>…` para dejar una
  sola calidad. **Ese filtro ya no debe usarse**: quita el ABR que ahora se
  busca.

  **`video.m3u8` sigue sin valer, y es la trampa.** Trae las dos calidades
  —así que parece correcto— pero multiplexa los audios en la variante, y
  entonces Media3 expone **una sola pista**. Medido el 02-nov en el site de los
  probadores: el canal traía español e inglés y en la caja había uno.

  La app registra `abr.variasCalidades` con cuántas calidades declaró el master
  y con qué parámetros se está decidiendo, y el latido añade `calidades` y
  `umbralSubirS`. No es un aviso de error: es el único rastro de por qué un
  abonado vio peor imagen que su vecino.
- **Con más de un audio, añade `separate_audio=true`.** Sin él, Flussonic
  declara los audios como renditions `EXT-X-MEDIA` **y además** apunta la
  variante a `tracks-v1a1`, que los lleva multiplexados dentro del TS: la
  primera pista llega **dos veces** y el abonado ve «Español, Español, Inglés».

  Medido el 11-oct con `ffprobe` sobre los masters reales de HBO y Discovery:
  **3 pistas de audio sin el parámetro, 2 con él**, y `tracks-v1/mono.m3u8`
  entrega solo vídeo.

  **Y desde el 02-nov, con ABR, este parámetro es el que hace la URL correcta,
  no un extra.** Medido ese día sobre `estrellasabr`: `index.m3u8` a secas
  apunta las variantes a `tracks-v1a1` y `tracks-v2a1` —vídeo **más** el primer
  audio dentro—, así que a las dos renditions se les suma la copia multiplexada.
  Con `?separate_audio=true` las variantes pasan a `tracks-v1` y `tracks-v2`,
  solo vídeo, y quedan exactamente dos pistas. La URL de un canal con varias
  calidades y varios audios es:

  ```
  index.m3u8?separate_audio=true
  ```

  Sin `filter`, que es lo que mataba el ABR.

  **La app no puede arreglarlo** y es deliberado: distinguir cuál de las dos
  pistas `spa` es la copia sería adivinar, y una regla que se equivoque esconde
  la pista que el abonado necesitaba —el caso que obligó a pasar de `mono.m3u8`
  a `index.m3u8`, porque en algunos satélites la etiqueta de idioma miente—. Lo
  único que la app deja es el rastro: `audio.pistas cuantas=3 idiomas=[spa,
  spa, eng]`.

  Con un solo audio **no lo añadas**: no arregla nada y cuesta una conexión
  más, porque la variante se queda sin audio.
- **No ejecuta nada que venga del servidor.** Ni código, ni plantillas, ni hojas
  de estilo. Texto, números, listas e imágenes.
- **No graba, no hace catch-up, no tiene DVR.**
- **No consulta a Jellyfin para nada** relacionado con canales.

---

## 7. Cómo se prueba contra una caja

### Apuntar una caja a tu máquina

```bash
D="$PALOMERA_CAJA"
adb connect $D

cat > /tmp/livetv.dev.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="configUrlOverride">http://TU_IP:8097/config.json</string>
    <int name="overlayMode" value="1" />
</map>
XML

P=mx.kataliziador.palomera.debug
adb -s $D shell am force-stop $P
adb -s $D push /tmp/livetv.dev.xml /data/local/tmp/d.xml
adb -s $D shell run-as $P sh -c \
  "'cat /data/local/tmp/d.xml > /data/data/$P/shared_prefs/livetv.dev.xml'"
adb -s $D shell rm /data/local/tmp/d.xml
```

**El paquete es `mx.kataliziador.palomera.debug`** — lo fue `…palco.debug`
hasta el 27-oct, y antes del 11-oct este bloque decía `org.jellyfin.androidtv.debug`,
que es el del upstream y no está instalado en ninguna caja nuestra desde que §8
fijó el `applicationId`. Quien copiara esto
perdía media hora con un `run-as` que falla sin decir por qué.

**Esto sobreescribe el archivo entero**, así que borra cualquier otra opción que
el menú tenga puesta. Para cambiar una sola, hay que leerlo primero:

```bash
adb -s $D shell run-as $P cat /data/data/$P/shared_prefs/livetv.dev.xml
```

El `force-stop` no es opcional: la app mantiene las preferencias en memoria y al
salir las vuelve a escribir, así que sin él el cambio se pierde.

**Una clave presente ya marca la instalación como degradada**, aunque su valor
sea el de fábrica: `isDegraded` mira si la clave existe, no qué vale. Para
volver de verdad a fábrica se **quita** la clave, no se pone en `false`.

`overlayMode 1` enciende el overlay compacto, que enseña decodificadores y
códecs en pantalla. Quitar el override es borrar ese archivo.

El override **usa su propia clave de caché**, así que apuntar una caja a tu
portátil no le envenena la caché del site real.

### El veredicto está en el log

```bash
adb -s $D logcat -v time | grep -i livetv
```

| Línea | Qué significa |
|---|---|
| `catalogo.destino url=… procedencia=…` | de dónde está leyendo |
| `config.interpretada version=1 canales=6 grupos=4` | **lo entendió** |
| `config.desdeRed canales=6` | lo bajó de ti, no de su caché |
| `catalogo.listo origen=RED` | lo está enseñando |
| `config.canalDescartado indice=N motivo=…` | un canal mal formado |
| `config.grupoDesconocido canal=X grupo=Y` | grupo no declarado |
| `config.malformada` | no se pudo interpretar; se quedó con la caché |
| `config.desdeCache antiguedadHoras=N` | **no te llegó a leer** |
| `audio.noNormalizado canal=X observado=…` | **se coló un canal sin AAC** |
| `config.extrasRecortados de=… recibidos=N publicados=M` | tus `extras` no salen enteros |

**Si no aparece `config.interpretada`, tu documento no sirve**, por bien que se
vea en un navegador.

### Sin caja

El parser tiene pruebas y el esquema es estable, así que casi todo se caza
validando el JSON contra el contrato en tus propias pruebas. La caja es para
confirmar, no para iterar.

---

## 8. Si el contrato se te queda corto

No lo amplíes por tu cuenta: la app ignoraría el campo nuevo y acabaríais con
dos contratos.

Pídelo en el proyecto de la APK, con el caso de uso concreto. Lo que se añade
fácil: campos nuevos opcionales, `extras` para texto que solo se muestra. Lo que
cuesta: cualquier cosa que necesite comportamiento nuevo en la app, que es una
versión — una, para todos los ISPs.
