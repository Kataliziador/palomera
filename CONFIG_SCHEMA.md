# CONFIG_SCHEMA.md

**Contrato entre el servicio de canales de cada site y la APK.**

Este documento es la frontera entre dos desarrollos separados. El servicio de
canales es el que **produce** este archivo; la APK solo lo consume y obedece.
Nada de lo que hay aquí se codifica en la app (`CLAUDE.md` regla 12).

Documentos hermanos: `CLAUDE.md` §6 (de dónde sale la URL y quién es dueño de
qué), `CHANNELS.md` (lineup de referencia), `LIVETV_ENGINE.md` (qué hace la
cascada con estos campos).

---

## Cambios

Lo más reciente arriba. Las demás piezas miran aquí para saber si su copia se
quedó atrás (`docs/coordinacion.md` de `palomera-apps`).

| Fecha | Qué cambia | Qué tiene que hacer cada pieza |
|---|---|---|
| 2027-01-01 | La ventana de EPG que la app interpreta pasa de 6 h a 14 h. **En borrador**, detrás de un interruptor apagado de fábrica (§5) | **Canales:** nada que programar; comprobar que el XMLTV llega al final del día. **Roku y smart TV:** nada, su `/epg.json?horas=` no cambia |

---

## 0. Cómo leer este documento

Cada campo lleva su estado:

| Marca | Significado |
|---|---|
| **implementado** | la app lo lee **y lo usa** hoy |
| **interpretado** | el parser lo lee, pero nada lo consume todavía. Emítelo igual: el día que se use, los sites ya lo traen |
| **acordado** | decidido en `CLAUDE.md`, aún no está ni en el parser |

Un servicio que emita solo lo **implementado** funciona completo. Lo
**acordado** se puede emitir desde ya: la app ignora lo que no entiende (§6) y
lo aprovechará cuando llegue la versión que lo lee.

---

## 1. Dónde se publica

```
Jellyfin        http://<host>:<puerto>/              ← lo escribe el abonado
config.json     http://<host>:8097/config.json       ← derivado por la app
```

La app toma el host de la dirección de Jellyfin y cambia el puerto a
`LiveTuning.CHANNEL_SERVICE_PORT` (hoy **8097**). Conserva el esquema: un site
servido por `https` pedirá el `config.json` por `https`.

Conviene servirlo con `Content-Type: application/json`, aunque **la app no lo
exige**: interpreta el cuerpo venga con el tipo que venga.

Límite de **2 MB** (`CONFIG_MAX_BYTES`), comprobado sobre la **longitud
declarada** en la respuesta; por encima, la app descarta la descarga y se queda
con su caché. Un servidor que responda sin declarar longitud —troceado— se salta
esa comprobación, así que **declara `Content-Length`**. Tiempos de espera: 5 s
para conectar, 10 s para leer.

**El EPG no va aquí** (§5). Va por puntero, con su propia URL y su propia
cadencia.

### `Authorization`: la misma lista para todos, o la del abonado

**Documentado el 2026-12-17; el servidor de canales ya lo hace desde el 13-dic
(`1.12.0`), y esta app todavía no manda la cabecera.** Hoy `ConfigRepository`
manda únicamente `Accept: application/json`, así que recibe la lista común. Lo
de abajo describe lo que el servidor hace cuando la cabecera llega, para que
quien la programe —en esta app, en la de teléfono o en las de LG y Samsung—
sepa qué esperar.

**Sin la cabecera no cambia nada.** La lista común de siempre, con todos los
canales publicados. Es el único comportamiento que hay hoy en campo.

**Con la cabecera, el abonado recibe su propia lista:** sólo los canales de su
plan, y los de Kabecera con un permiso firmado añadido a la URL. El servidor de
canales **no decide nada de eso**: se lo pregunta al panel de abonados, que es
quien conoce los planes y quien firma. Ese servicio está a la vista de las
cajas y no guarda ni la clave de Jellyfin ni la sesión.

#### El formato es el de Jellyfin, tal cual

```
Authorization: MediaBrowser Token="<token de la sesión>", DeviceId="<id del aparato>",
               Client="Palomera", Device="<modelo>", Version="<versión>"
```

Es **la misma cabecera que la app ya usa contra Jellyfin**, sin reescribir: el
servidor de canales la pasa entera al panel sin mirarla. De sus campos, el
panel lee sólo dos, con una expresión regular `\bCampo="([^"]*)"`:

| campo | para qué |
|---|---|
| `Token` | identificar al abonado contra su Jellyfin. **Sin él, 401** |
| `DeviceId` | entra en la firma del permiso, junto con `MaxActiveSessions` de su política |

Los demás campos viajan y no se usan. Mandar la cabecera completa es lo
sensato igualmente: es la que ya se construye para Jellyfin.

#### Qué contesta en cada caso

Leído del código el 17-dic (`canales/app.py` y `canales/firmada.py` de
`servidor-canales`, `abonados/firma.py` del panel), no de un resumen:

| situación | la app recibe |
|---|---|
| sin cabecera | **la lista común** |
| sesión correcta y abonado al día | **200** con su lista, `Cache-Control: no-store` |
| falta `Token=` en la cabecera | **401** `{"error": "falta la sesión"}` |
| Jellyfin rechaza la sesión (400 o 401) | **401** `{"error": "la sesión ya no vale"}` |
| Jellyfin responde 403 — contrato suspendido | **403** `{"error": "sin servicio"}` |
| con cabecera, pero el site no tiene configurado el secreto del panel | **401** `{"error": "el site no está configurado"}` |
| el panel es de una versión que no firma, **o el secreto no coincide** | **401**, el mismo |
| el panel no contesta, o Jellyfin no contesta | **503** |
| el panel contesta algo que no se entiende | **503** |

**Las dos filas del secreto cambiaron el 19-dic, por decisión de Edgar**, y
antes caían las dos a la lista común sin avisar. El motivo es el que este
mismo documento daba como pendiente: un site mal configurado y uno con el
panel antiguo se comportaban igual que uno sano, el abonado recibía todos los
canales en vez de los suyos y **nadie se enteraba**.

**Y tiene un precio que hay que decir:** con la lista común, un site con el
secreto mal puesto deja a todos viendo de más; con el 401, deja a todos sin
ver. Lo segundo se nota el primer día y lo arregla quien instaló el site —
nosotros—; lo primero puede durar meses. Se eligió el fallo ruidoso sobre el
silencioso a sabiendas, no por descuido.

**«Sin cabecera» no cambia, y es lo que sostiene el despliegue.** Las
versiones ya construidas —la `rc.8` de Android TV y las 1.0.0 de Roku y
Samsung— no mandan `Authorization`, así que tienen que seguir recibiendo la
lista común. Por eso la cabecera entra en la **1.0.1** de las tres y no en lo
que ya está hecho (ver abajo).

#### Quién decide si la app manda la cabecera: el site

**Añadido el 28-dic, y es el campo que hace utilizable todo lo de arriba.**
Hasta ese día lo decidía un interruptor del menú de desarrollador de cada caja,
apagado de fábrica — o sea que la lista por abonado y la pantalla de perfiles
**sólo funcionaban en una caja que alguien hubiera tocado a mano, de una en
una**. Eso no es una preferencia del abonado: es una decisión de despliegue
—«este site ya tiene panel»— guardada en el peor sitio posible, y es el mismo
argumento que `CLAUDE.md` §6 hace para los `deviceOverrides`, sólo que peor,
porque allí es por site y aquí era por caja.

La raíz del `config.json` **común** —el que se sirve sin cabecera— gana un
campo opcional:

```json
"listaPorAbonado": true
```

| lo que trae el config común | qué hace la app |
|---|---|
| `true` | vuelve a pedirlo **con** cabecera: su lista y sus perfiles |
| `false` | lista común, y **borra lo que este site hubiera declarado antes** |
| el campo no está | **lo que ese site declarara la última vez**; si nunca declaró nada, lista común |

**Corregida el 01-ene, y decía lo contrario de lo que hacen las apps.** Esta
tabla describía el **primer contacto** —una caja que llega a un site del que no
sabe nada— como si fuera el estado estable, así que su fila del campo ausente
decía «lista común» cuando lo que Android TV y Roku hacen, los dos, es
conservar lo aprendido. El error estaba sólo en el documento: el código de las
dos apps ya coincidía entre sí.

**Así se apaga: `listaPorAbonado: false` explícito.** Quitar el campo **no**
apaga nada en un site que ya lo había declarado. Es la única forma de volver a
la lista común sin esperar a que caduque nada, y es lo que el panel emite.

**Ausente y `false` no son lo mismo, y ahora se nota:** uno es «este servicio
todavía no habla de esto» y el otro «este site dice que no».

#### Qué ve el abonado cuando la lista no llega

Desde el 01-ene, y **acordado con el port de Roku para que las dos apps se
comporten igual**. Con lista por abonado, «la última lista que se bajó» deja de
ser una sola cosa: cada perfil tiene la suya, y servir la equivocada es peor que
no servir ninguna.

| situación | qué se enseña |
|---|---|
| la petición firmada falla por red | la última lista guardada **de ese mismo perfil** |
| ese perfil todavía no tiene copia | **sin canales**, con el aviso de que no se pudo hablar con el servidor |
| **401** o **403** | lo que ya dice este documento: no se usa ninguna copia |

**Nunca la lista común ni la de otro perfil.** El daño no es simétrico: de un
perfil infantil al del titular sobran canales que el control parental no filtra,
porque para la app están en su lista y se abren por número, por canal siguiente,
desde favoritos y desde el último visto.

**Consecuencia para quien escribe el servicio:** la caché de la app se indexa
ahora por servidor **y abonado**, así que un site puede servir listas distintas
a dos sesiones del mismo contrato sin que se pisen en la caja. Eso ya se
esperaba del contrato; lo que no estaba escrito es que la app lo cumpliera.

**Por qué ausente conserva y no borra.** El campo lo emite el servicio en
tiempo de ejecución desde algo que ya tiene (`if sesion and
config.panel_secreto:`), así que un `config.json` sin él es casi siempre una
versión vieja del servicio, no un site que se quedó sin panel. Borrar por eso
le quitaría a todos los abonados de ese site la lista de su plan mientras
alguien redespliega — y el síntoma sería **ver más canales**, que es un fallo
que no se parece a un fallo y que nadie reporta.

**El riesgo de conservar está tapado por el otro lado.** Lo que daba miedo era
un site que pierde el panel con cajas que siguen firmando: el 401 es
`SESION_NO_VALE` y manda a la pantalla del código. **El panel entrega la lista
común aunque le llegue la sesión**, así que ese camino ya no acaba en 401. El
que sigue abierto es el secreto *mal* puesto, que por la decisión del 19-dic
falla ruidosamente a propósito.

**La regla es una sola y vive en un sitio:** `recordarDeclarado(previo,
llegado)` en `livetv/config/SesionAlPedirConfig.kt`, con pruebas, porque es la
misma que leen Roku y las smart TV. Antes vivía dentro de la clase que toca el
almacenamiento de Android, donde no se podía ejercitar sin un `Context` — y por
eso el documento pudo desviarse sin que nada saltara.

**Por qué no se encendió de fábrica y ya.** Porque un site cuyo secreto de
panel no esté puesto contesta **401**, y un 401 manda al abonado a la pantalla
del código (tabla de arriba). Una APK que mandara siempre la cabecera no
dejaría a esos abonados con la lista común: los mandaría a pedirle un código a
su proveedor.

**Y lo declara quien lo sabe, no quien se lo creyó.** El servicio ya decide en
tiempo de ejecución con `if sesion and config.panel_secreto:` (`canales/app.py`,
leído el 28-dic): emitir el campo es publicar algo que ya tiene. Un campo en el
registro habría sido una línea que alguien teclea al dar de alta el site, y el
día que se olvidara, ese site mandaría a sus abonados a la pantalla del código.

**Lo que este campo no arregla:** el secreto *mal* puesto. El 401 es el mismo
para «no configurado» y «no coincide», a propósito y por la decisión del
19-dic, así que ése sigue fallando ruidosamente. La versión fuerte —que el
servicio **pruebe** el secreto contra el panel antes de declarar el campo,
igual que ya comprueba Flussonic y la guía en su `/health`— es trabajo de
`servidor-canales` y está pedida en `INTEGRACION_CANALES.md`.

**Coste: una petición de más, una sola vez por site.** La primera vez la app
pregunta sin firmar, lee el campo y vuelve a preguntar firmando. A partir de
ahí lo declarado está apuntado en la caja —por identificador de servidor, no
por dirección— y la primera petición ya lleva la cabecera.

**El 401 y el 403 los decide el panel, no el servidor de canales**, que sólo
los propaga con su cuerpo. Así que la diferencia entre «vencida» y «suspendido»
es la que Jellyfin le da al panel.

**Un 503 no vacía la sección:** la app se queda con la caché de ese site, igual
que ya hace cuando el `config.json` no responde.

#### Lo que cambia dentro del documento

Con sesión válida, sobre la lista común:

- **los canales que no están en su plan desaparecen.** Si el panel devuelve la
  lista de los suyos, se filtra; si devuelve `null`, el abonado los lleva todos;
- **los canales de Kabecera llevan `?token=<permiso>`** añadido a `url`, y
  también a `cmafUrl` (§4), a `lowLatencyUrl` (§4) y a cada una de las
  `audioUrls` (§4). **Son todas las direcciones del canal, sin excepción**: una
  que se quede sin token es una que devuelve 403 en cuanto alguien la use, y
  como las tres últimas son opcionales, el fallo no aparecería hasta que un
  cliente las prefiriese — que es justo lo que hace Android TV con `cmafUrl`;
- **los grupos que se quedan sin canales se van**, y `defaultChannel` se retira
  si apunta a uno que el abonado no lleva. Las dos cosas sólo cuando el plan
  recorta la lista.

El resto del documento —`brand`, `epg`, `deviceOverrides`, `message`— no cambia.

#### El permiso para pedir desde un navegador

Las apps de LG y Samsung son páginas web, así que el navegador de la tele pide
permiso antes de mandar la cabecera. El servidor responde a `OPTIONS` en
`/config.json`, `/epg.xml`, `/epg.json` y `/logos/`:

```
204 sin cuerpo
Access-Control-Allow-Origin: *
Access-Control-Allow-Methods: GET
Access-Control-Allow-Headers: Authorization
Access-Control-Max-Age: 86400
```

Y añade `Access-Control-Allow-Origin: *` a las respuestas de esas cuatro rutas.
La administración del servidor no lleva ese permiso.

**Sin probar en una tele.** Es código del 13-dic (`1.12.1`) con pruebas de
unidad, y nadie lo ha ejercitado desde el navegador de una LG ni de una
Samsung. Hasta que alguien lo haga, dar por bueno que un 403 se lee desde la
tele es una suposición.

#### Qué hace cada app con cada código

**Decidido el 19-dic por Edgar**, y es la parte que faltaba: el contrato decía
qué contesta el servidor y no qué hace quien lo lee, así que cada app podía
elegir distinto y ninguna estaba equivocada.

| código | las tres apps hacen |
|---|---|
| **200** | usar esa lista, y **no guardarla en caché** (`no-store`): es la de ese abonado, no la del site |
| **401** | volver a la pantalla del código de activación |
| **403** | enseñar «Servicio suspendido» — el contrato está al día pero sin pagar, y un código nuevo no lo arregla |
| **503** | **seguir con lo que ya se tenía**, sin molestar al abonado, y reintentar |

**El 401 y el 403 no se confunden, y ésa es la razón de que el panel los
distinga.** Con un 401 la salida del abonado es pedir un código; con un 403 es
llamar a pagar. Mandarlo a pedir un código cuando debe pagar lo deja dando
vueltas, y es exactamente el daño que ya se midió el 28-oct en la puerta de la
sesión de Jellyfin.

**El 503 no echa a nadie.** Que un servicio nuestro no conteste no puede
apagarle la televisión a un abonado que está al día — es la misma regla que
§6 de `CLAUDE.md` fija para el registro.

#### Cuándo ocurren de verdad el 401 y el 403, que hoy es casi nunca

**Decidido el 19-dic por Edgar, tras medirlo en la caja**, y hay que escribirlo
porque la tabla de arriba, leída sola, promete algo que no pasa.

Cuando el panel suspende a un abonado **deshabilita su cuenta entera en
Jellyfin**. Así que la app se para una puerta antes: al abrir, Jellyfin contesta
**403** a `/Users/Me` y sale «Servicio suspendido» **sin que nadie llegue a
pedir el `config.json`**. Medido ese día en la Skyworth con el abonado de prueba
suspendido: `config.accesoDenegado` = 0 y **cero peticiones** al servicio de
canales; el 403 venía del Jellyfin del site. La Roku se comporta igual.

**Consecuencia que conviene no descubrir en campo: se cierra la app entera,
películas incluidas.** Desde esa pantalla sólo hay «volver a probar», y ATRÁS
devuelve al selector de perfiles. Eso **no** contradice la regla de que la
puerta de los canales no toca el VOD (`CLAUDE.md` §6): ésa habla del 401 y del
403 **del `config.json`**. Un 403 **de Jellyfin** es otra puerta y siempre
cerró todo, desde el 28-oct.

**Y se queda así para esta versión.** Las dos salidas estaban sobre la mesa:

| | qué haría | por qué no / sí |
|---|---|---|
| **suspender cierra todo** | lo de hoy; nada que cambiar | **elegida**: las tres apps ya se comportan igual |
| suspender sólo los canales | el panel tendría una suspensión aparte que deja vivo Jellyfin | para cuando se quieran vender canales y películas por separado |

**Y al 401 le pasa lo mismo, medido el mismo día.** Con el abonado ya sin
suspender pero **su tele borrada del panel**, Jellyfin revoca el token y
contesta **401** a `/Users/Me` al abrir: la app vuelve a la pantalla del código
—que es justo lo que la tabla pide para un 401— pero otra vez **sin pedir el
`config.json`**: `config.accesoDenegado` = 0 y cero peticiones al 8095. Y otra
vez el VOD queda detrás: ATRÁS no sale de la pantalla del código.

O sea que **los dos códigos de la tabla que echan a alguien se disparan hoy
desde Jellyfin, no desde el servicio de canales**. La tabla sigue siendo el
contrato correcto; lo que hay que saber es que describe un camino que el
despliegue de hoy casi nunca recorre.

**El 403 del `config.json` no se retira: queda como respaldo.** Sigue siendo
obligatorio implementarlo —un site puede tener el panel configurado y la cuenta
de Jellyfin viva, y entonces es el único aviso que recibe el abonado—, pero
**no es el camino que se ejercita hoy**, y por eso no se puede dar por probado
en campo sólo porque una tele enseñe «Servicio suspendido». Para saber cuál de
los dos se disparó hay que mirar el registro: `config.accesoDenegado` lo dice.

##### Y en Android TV el 401 cierra la televisión, no la app

**También decidido el 19-dic.** Esta app es la única de las tres que además
sirve películas, y ésas tienen su propia sesión contra el Jellyfin del ISP. Un
401 del servidor de canales dice que la sesión no vale **para los canales**; no
dice nada del catálogo de Katalog.

Así que el 401 cierra la sección de TV en vivo y **deja las películas
funcionando**. Lo contrario convertiría un problema del servicio de canales en
un ISP entero sin nada, que es el mismo argumento con el que §6 impide que el
registro bloquee el login de Jellyfin.

#### Cuándo entra: en la 1.0.1, no en lo ya construido

**Decidido el 19-dic.** La `rc.8` de Android TV y las 1.0.0 de Roku y Samsung
ya están construidas y no mandan la cabecera. Meterla ahora retrasaría las
tres; en la 1.0.1 entra pareja.

Lo que lo hace posible sin coordinar nada es la fila «sin cabecera»: una app
que no la manda sigue recibiendo la lista común, así que **un site con el panel
nuevo y una app vieja siguen hablándose**. Es la regla de §6 de `CLAUDE.md`
—«una APK nueva va a convivir con servidores viejos durante meses»— leída al
revés, que también tiene que cumplirse.

#### Lo que sigue sin decidir, y no se decide aquí

- **Kabecera en el 8097.** Se dice que heredará este mismo formato de cabecera.
  Hoy no hay código suyo que lo confirme, así que queda como intención y no
  como contrato.
- **Qué manda esta app.** Nada todavía: el contrato está escrito y la app aún
  no envía la cabecera. Programarlo es trabajo aparte, y en el camino de la
  sección de canales, así que lleva su propia validación en pantalla.

---

## 2. Raíz del documento

```json
{
  "version": 1,
  "generatedAt": "2026-10-02T12:00:00Z",
  "groups": [ … ],
  "channels": [ … ],
  "deviceOverrides": [ … ],
  "brand": { … },
  "epg": { … },
  "extras": [ { "label": "Plan", "value": "Digital Total" } ]
}
```

| Campo | Tipo | Estado | Obligatorio |
|---|---|---|---|
| `version` | entero | implementado | **sí** |
| `generatedAt` | texto ISO-8601 | implementado | no |
| `groups` | lista | implementado | no |
| `channels` | lista | implementado | **sí**, con al menos uno utilizable |
| `deviceOverrides` | lista | implementado | no |
| `brand` | objeto | **implementado** | no |
| `epg` | objeto | acordado | no |
| `message` | objeto | **implementado** | no |
| `defaultChannel` | texto | **implementado** | no |
| `extras` | lista | **implementado** | no |
| `capacidades` | objeto | **acordado** | no |

**Si falta `version`, el documento se rechaza entero** y la app se queda con su
caché. Es el único campo de la raíz cuya ausencia es fatal, junto con no tener
ni un canal utilizable.

### `version` y la convivencia entre versiones

La APK se actualiza para todos a la vez por Play; los servicios de canales,
site por site. **Una APK nueva va a convivir con servicios viejos durante
meses**, y al revés.

- Una `version` **mayor** de la que la app entiende **no se rechaza**: se usa
  igual, ignorando lo que no reconoce, y se registra
  (`config.versionMasNueva`). El abonado no puede quedarse sin televisión
  porque el servidor vaya por delante de su app.
- Campos desconocidos se ignoran en silencio. Por eso se puede emitir lo
  **acordado** antes de que la app lo lea.
- Campos ausentes se resuelven con el valor de fábrica, **nunca** con un fallo.

Sube `version` cuando cambies el significado de un campo existente. Añadir
campos nuevos no lo requiere.

### `message` — el aviso del operador

```json
"message": {
  "text": "Mantenimiento el martes de 2:00 a 4:00",
  "until": "2026-10-08T04:00:00Z"
}
```

| Campo | Obligatorio |
|---|---|
| `text` | **sí**, si existe el objeto |
| `until` | no; pasado ese instante la app deja de enseñarlo |

Un texto que el ISP quiere que vean sus abonados. **Lo lee alguien en su sala**,
así que se escribe para esa persona.

Se dibuja bajo la marca, en la sección de canales — **no sobre el vídeo**: es
información del ISP, no del canal, y taparle la imagen al abonado con el recado
de su proveedor no sería un intercambio justo. Y discreto: un aviso que grita se
lee una vez y molesta las cien siguientes.

`until` existe porque el fallo previsible de esto es **el aviso que nadie quitó**:
un mantenimiento de hace tres meses sigue en pantalla porque quien lo puso se
olvidó. Con fecha, se retira solo.

Solo texto. Sin enlaces ni formato, por la misma razón que los `extras`.

### `defaultChannel` — qué se sintoniza la primera vez

```json
"defaultChannel": "estrellashd"
```

El `id` del canal que abre una caja **recién instalada**, antes de que haya un
«último canal visto». Sin esto la app abre el primero de la lista, que puede ser
cualquier cosa según cómo esté numerado el lineup.

Es el primer momento en que el abonado se forma una opinión del servicio, y
cuesta un campo. Un `id` que no exista se ignora y se registra.

**Solo decide la primera vez.** La app recuerda el último canal sintonizado en
esa caja y le da el foco al volver a la guía; `defaultChannel` es el respaldo
cuando no hay historia o cuando el último ya no está en el lineup.

No sirve, por tanto, para empujar a nadie a un canal: elígelo pensando en el
primer arranque.

---

## 3. `groups`

```json
{ "id": "nacionales", "name": "Nacionales", "order": 1 }
```

| Campo | Tipo | Estado | Obligatorio |
|---|---|---|---|
| `id` | texto | implementado | **sí** |
| `name` | texto | implementado | **sí** |
| `order` | entero | implementado | no (0 por defecto) |

Son las filas de la guía, en el orden que fije `order`. **«Favoritos» no se
declara**: lo construye la app con lo que el abonado marque, y va siempre
primero.

Un canal que apunte a un grupo que no está declarado **no se pierde**: queda
suelto, se agrupa bajo «Otros» y se registra `config.grupoDesconocido`. Perder
un canal por una errata en la guía sería desproporcionado.

---

## 4. `channels`

```json
{
  "id": "estrellashd",
  "number": 101,
  "name": "Estrellas HD",
  "group": "nacionales",
  "url": "http://10.0.0.5:8181/estrellashd/index.m3u8",
  "logoUrl": "http://10.0.0.5:8097/logos/estrellashd.png",
  "videoCodec": "h264",
  "audioCodec": "aac",
  "interlaced": false,
  "hd": true,
  "audioDefault": "spa",
  "targetOffsetMs": 8000,
  "enginesAllowed": ["media3"],
  "lowLatencyUrl": "http://192.168.1.10:8097/tudn/index.ll.m3u8",
  "lowLatencyTargetOffsetMs": 3000,
  "audioUrls": {
    "spa": "http://10.0.0.5:8181/hboabr/index.m3u8?filter=tracks:v1v2a1",
    "eng": "http://10.0.0.5:8181/hboabr/index.m3u8?filter=tracks:v1v2a2"
  },
  "extras": [ { "label": "Región", "value": "Norte" } ]
}
```

### Obligatorios

| Campo | Tipo | Estado | Qué pasa si falta o está mal |
|---|---|---|---|
| `id` | texto | implementado | **el canal se descarta** |
| `name` | texto | implementado | **el canal se descarta** |
| `url` | texto | implementado | **el canal se descarta**, salvo con `unavailable: true`; debe empezar por `http://` o `https://` |

**El orden de la guía es `number`, luego `order`, luego el nombre.** El número
manda: `order` solo desempata entre canales con el mismo número, o entre los que
no traen ninguno. Un canal sin `number` va después de todos los que sí lo traen.

Un `id` repetido descarta el segundo canal. **Un canal mal formado se descarta
solo, no tira la lista**, y se registra `config.canalDescartado` con el índice
y el motivo. Si no queda ni uno utilizable, el documento entero se rechaza.

El `id` es la identidad del canal para la app: favoritos, último canal visto y
diagnóstico cuelgan de él. **No lo reutilices para otro canal** ni lo cambies
al reorganizar el lineup, o los favoritos del abonado apuntarán a otra cosa.

### Presentación

| Campo | Tipo | Estado | Si falta |
|---|---|---|---|
| `number` | entero | implementado | el canal va al final de todo |
| `order` | entero | implementado | desempata por nombre |
| `group` | texto | implementado | queda suelto, bajo «Otros» |
| `logoUrl` | texto | **implementado** | iniciales del nombre |
| `hd` | booleano | implementado | se deduce de la altura medida |
| `extras` | lista | **implementado** | no se dibuja nada |
| `aliases` | lista de texto | **implementado** | solo se busca por el nombre |
| `unavailable` | booleano | **implementado** | el canal se trata como normal |
| `unavailableMessage` | texto | **implementado** | mensaje genérico |
| `audiencia` | texto | **acordado** | `general` |
| `rating` | texto | **interpretado** | — |
| `backupUrl` | texto | **interpretado** | — |

**`logoUrl` se dibuja en la guía y en la barra del canal.** Si falta, o si la
imagen no carga, se enseñan las iniciales del nombre — nunca un hueco. Una URL
rota por tanto **no se nota en pantalla**: se nota mirando que el logo no sale.

Formatos de imagen estándar. **Nombres inmutables**: la app cachea por URL y no
invalida, así que reemplazar un logo conservando el nombre deja a las cajas
enseñando el viejo durante días.

**`hd` se combina con la medición, no la sustituye:** la insignia dice HD si
este campo es `true` **o** si la altura medida llega a 720. Así un canal que
cambió de resolución no queda mal etiquetado por un `config.json` viejo, y uno
que aún no ha abierto se etiqueta con lo que diga el archivo.

### `extras`: información libre sin versión nueva

```json
"extras": [
  { "label": "Calidad", "value": "HD" },
  { "label": "Región",  "value": "Norte" }
]
```

Pares etiqueta/valor que la app pinta **sin saber qué son**. Es lo que permite
que un ISP añada información sin que haya que tocar la APK.

**Van en el canal y también en la raíz**, y no se dibujan en el mismo sitio:
los del canal salen en la barra, bajo «Luego»; los de la raíz salen en la
cabecera de la sección, bajo el nombre del proveedor. Los primeros hablan del
canal; los segundos, del servicio.

Las reglas que lo hacen seguro, y que conviene conocer al generarlos:

- **Solo texto.** Sin enlaces, sin acciones, sin formato. En cuanto algo
  necesita comportamiento, deja de ser dato y vuelve a ser código.
- **Acotado**: **6 entradas**, **24 caracteres de etiqueta** y **40 de valor**.
  Lo que sobre se recorta en silencio y se registra
  `config.extrasRecortados`. Un `config.json` no puede empujar la barra fuera
  de pantalla.
- **Una entrada mal formada se descarta, no tira el canal.** Sin `label` o sin
  `value` utilizable, esa entrada no existe; las demás siguen.

**El recorte no avisa en pantalla.** Una etiqueta de 40 caracteres se publica
cortada a 24 y el abonado lee media palabra. Es un descuido del generador, no
un fallo de la app, y la única pista está en el log.

**No se dibujan en las tarjetas de la guía**, solo en la barra y en la
cabecera. Con 120 canales, la tarjeta tiene que leerse de un vistazo.

### Un canal que está pero no se puede ver

```json
"unavailable": true,
"unavailableMessage": "Fuera de servicio por mantenimiento del headend"
```

**Hay dos formas de que un canal no se vea, y no son lo mismo:**

- **No publicarlo.** El servicio sencillamente no lo emite. Es lo correcto
  mientras se da de alta, o cuando se retira del lineup. La app no se entera.
- **Publicarlo como no disponible.** El canal sigue en la guía, con su número y
  su sitio, pero al sintonizarlo se enseña el motivo en vez de intentar
  reproducir.

La segunda existe porque **un canal que desaparece genera una llamada a
soporte** y uno que dice «fuera de servicio por mantenimiento» no. Si alguien ve
el 207 todos los días y un martes no está, llama.

**Un stream que deja de emitir va por la segunda, no por la primera.** Retirarlo
del lineup no llega antes al abonado —usa los mismos dos relojes: 30 s para que
el generador lo note, hasta 15 min para que la app recargue— y en pantalla se ve
como un hueco en la numeración. Medido el 07-oct con `estrellashd`, que cayó en
origen y desapareció del listado: la app hizo lo correcto y aun así desconcierta.

La primera forma es para dar de alta y para retirar de verdad, que son
decisiones de alguien, no accidentes de la señal.

**Un canal marcado no necesita `url`.** No se va a abrir nunca: la app enseña el
motivo sin tocar la red. Exigírsela obligaría a inventar una dirección que no
lleva a ninguna parte —el caso real es un stream que ya no existe en
Flussonic—, o a retirar el canal, que es justo lo que se quiere evitar. Un canal
**sin** marcar sigue necesitándola: ahí la falta de `url` es una errata, y
publicarlo daría pantalla negra sin motivo.

**Y una advertencia sobre no publicar: no borres el canal del servicio.** El
`id` es de donde cuelgan los favoritos y el último canal visto del abonado.
Quítalo de lo publicado, consérvalo en tu base.

### `aliases` — para que la búsqueda encuentre el canal

```json
"aliases": ["canal 2", "las estrellas", "xew"]
```

Con 120 canales nadie navega con flechas: busca. Y busca por lo que llama al
canal, no por su nombre comercial exacto. Sin alias, «canal 2» no encuentra
«Estrellas HD».

**La búsqueda de la sección ya los usa.** Están en la misma bolsa que el
nombre, así que basta con que uno de los dos case.

Cómo busca, para que los alias se escriban sabiendo qué hacen:

- **Se ignoran acentos, mayúsculas y signos**, y también los espacios: «canal
  5» encuentra «Canal-5» y «tnt» encuentra «T.N.T.». No hace falta duplicar un
  nombre solo por la puntuación.
- **Lo exacto gana a lo que empieza igual.** Si «Estrellas HD» lleva el alias
  `canal 2`, quien teclea «canal 2» lo ve **antes** que «Canal 22».
- **Una consulta de solo dígitos busca el número de canal**, no los nombres que
  lo contengan.
- **No hay corrección de erratas ni parecidos.** Un resultado aproximado, en una
  lista de 120, esconde el que sí casaba. Si un canal se conoce por un nombre
  mal escrito, el sitio de ese nombre es un alias.

### `rating` y `backupUrl` — datos sin comportamiento, todavía

| Campo | Para qué, el día que se use |
|---|---|
| `rating` | clasificación de contenido, para un control parental con PIN |
| `backupUrl` | segunda fuente del canal, para conmutar si la primera cae |

**Ninguno de los dos hace nada hoy**, y conmutar de fuente exige trabajo de
motor con validación en pantalla. Están en el contrato porque el sitio natural
de ese dato es el `config.json`, y meterlos después obligaría a volver a pasar
por todos los sites.

### `audiencia` — para quién es el canal

**Acordado el 2026-12-21 (fase 3 de perfiles), decidido por Edgar el 20-dic.**
Un campo por canal, con tres valores y nada más:

| valor | quién lo ve |
|---|---|
| `infantil` | todos, **y es lo único que ve un perfil infantil** |
| `general` | todos. **Es el valor por defecto** |
| `adultos` | solo un perfil con la sección de adultos desbloqueada |

**Lo pone el panel en su grilla**, da igual por dónde llegue el canal: satélite,
Kabecera o Flussonic. Un valor que la app no reconozca se trata como `general` y
se registra — nunca como `adultos`, porque equivocarse hacia el lado restrictivo
esconde un canal y equivocarse hacia el otro lo enseña a un niño.

#### Quién filtra depende de la cabecera, y no es un detalle

| `Authorization` | quién quita los canales |
|---|---|
| **encendida** | **el servicio de canales**: no viajan en el documento |
| apagada | **la app**, con los perfiles que conozca |

**Con la cabecera encendida es el único filtro que protege de verdad.** Un canal
que no viaja no se puede ver ni por búsqueda, ni por el último canal guardado,
ni tecleando su número. Con ella apagada, el filtro de la app es todo lo que
hay, y vale lo que vale: un fallo de la app lo deja al descubierto.

#### Y el servicio no manda adultos a quien no sabe lo que son

**Aprobado por Edgar el 20-dic**, y es la regla que hace esto seguro de
desplegar: el servicio de canales **omite los canales `adultos`** cuando la app
que pregunta **no declara que entiende `audiencia`**.

#### Y cómo lo declara: un parámetro en la petición

```
GET /config.json?entiende=audiencia
```

Lista separada por comas, para que quepa lo siguiente sin inventar otro
mecanismo. **Lo que no esté, no se entiende.**

**Corregido el 21-dic con las revisiones de Roku y Samsung**, y era el hueco más
grave de esta fase: este documento decía «declara que entiende» sin decir **cómo**,
y `INTEGRACION_CANALES.md` resolvía que por el `Client` y la `Version` de la
cabecera. **Eso no funciona, y Samsung lo demostró con su propio código:** su app
manda `Client="Palomera"` y `Version="3.1.1"`, que es **la versión de Moonfin**,
no la suya. Una lista de «apps que saben» indexada por ese número habría dado
permiso a quien no lo tiene.

**Por qué un parámetro y no una cabecera:** la lista común se sirve sin
`Authorization` y es cacheable, así que dos respuestas distintas —con y sin
canales de adultos— **no pueden compartir entrada de caché**. Un parámetro cambia
la URL, y con ella la clave de caché en todos los eslabones: el proxy del site,
cualquier intermediario y la caché de la propia app, que indexa por URL (§4,
`logoUrl`). Con una cabecera haría falta un `Vary` correcto en todos ellos, y
basta que uno se equivoque para servirle canales de adultos a una caja que no
los pidió.

**Y lo restrictivo sigue siendo el valor por defecto:** sin el parámetro, no se
mandan. Las versiones ya publicadas no lo mandan y por tanto están cubiertas sin
tocar nada, que es justo lo que se buscaba.

Sin esa regla, el despliegue tendría un agujero garantizado: las versiones ya
publicadas —la `rc.8` de Android TV y las `1.0.0` de Roku y Samsung— no saben
nada de audiencias, así que un site que marcara sus canales de adultos se los
serviría **sin ningún PIN delante** a cada caja que no se haya actualizado. Y
ésas son casi todas, durante meses.

Es la misma asimetría que gobierna la cabecera (§1): lo que ya está en campo
sigue viendo lo de siempre, y lo nuevo solo llega a quien sabe pedirlo.

### Lo que necesita el motor

| Campo | Tipo | Estado | Si falta |
|---|---|---|---|
| `videoCodec` | texto | implementado | la cascada asume hardware y se corrige al abrir el stream |
| `audioCodec` | texto | implementado | solo sirve para contrastar con lo recibido |
| `interlaced` | booleano | implementado | `false` |
| `audioDefault` | texto | **implementado** | la pista que elija Media3 |
| `targetOffsetMs` | entero | implementado | 8000 |
| `enginesAllowed` | lista de texto | implementado | sin filtro |
| `cmafUrl` | texto | **interpretado** | se usa `url` |
| `lowLatencyUrl` | texto | **interpretado** | se usa `url` |
| `lowLatencyTargetOffsetMs` | entero | **interpretado** | se usa `targetOffsetMs` |
| `audioUrls` | objeto idioma → texto | **no lo usa** (lo usa Smart TV) | se usa `url` |

**Los códecs son una pista, no la verdad.** Si el stream los desmiente, manda
el stream: la app rehace el plan de reproducción y registra
`plan.codecDiscrepante`. Emítelos igual — la cascada los necesita **antes** de
abrir el stream, cuando aún no hay pistas que inspeccionar.

### `lowLatencyUrl` — la misma señal, con un transporte que no todos aguantan

El par de baja latencia es **una segunda dirección del mismo canal**, servida
por LL-HLS: partes de ~0,44 s con recarga bloqueante en vez de segmentos
completos. Se emite **además** de `url`, nunca en su lugar.

```json
"url": "http://192.168.1.10:8097/tudn/index.m3u8?separate_audio=true",
"targetOffsetMs": 10080,
"lowLatencyUrl": "http://192.168.1.10:8097/tudn/index.ll.m3u8",
"lowLatencyTargetOffsetMs": 3000
```

**Un cliente lo usa solo si sabe reproducirlo, y si no lo ignora.** Eso es lo
que hace el campo seguro de desplegar: un site que lo emita sigue funcionando
con cualquier cliente que no lo conozca, porque todos siguen leyendo `url`. No
hay que coordinar el despliegue de un servidor con el de las apps.

**Y hace falta precisamente porque no todos pueden.** Medido el 2026-11-22
sobre el mismo canal y el mismo stream:

| cliente | reproductor | LL-HLS |
|---|---|---|
| Android | Media3 | **sí**, y entra igual de rápido |
| Roku | nativo | abre; si aprovecha las partes o las ignora, sin medir |
| Samsung Tizen | AVPlay | **no**: «sin señal» |

Lo de Samsung no es un fallo que se arregle: LL-HLS empaqueta en **CMAF**, y
copiar H.264 en fMP4 **falla en varios firmwares de Tizen** — está escrito en
el `deviceProfile` de esa app, que pide TS para H.264 a propósito.

**Los dos campos van juntos o no van.** Emitir `lowLatencyUrl` sin su offset
deja al cliente pidiendo el transporte rápido con el objetivo de latencia del
lento, y entonces no gana nada: el `targetOffsetMs` que la app manda al
reproductor **pisa** el `PART-HOLD-BACK` del playlist. Es un error que no da
ningún síntoma salvo que la mejora no aparece.

**Qué valor darle al offset:** el doble del `PART-HOLD-BACK` que declare el
playlist. No menos: ese mínimo es el borde de lo que el servidor garantiza, no
un sitio donde operar.

**Un canal MPEG-2 no puede llevar este par.** CMAF no transporta MPEG-2, y la
forma en que falla es la peor: el master responde `200` con su
`EXT-X-STREAM-INF` y lo que está muerto es el playlist de la pista de vídeo.
Un lineup servido así se vería perfecto en los canales H.264 y dejaría sin
imagen justo a los MPEG-2. Quien genere el `config.json` lo comprueba pidiendo
la pista, no el master.

**El día que un canal tenga de verdad dos códecs, esto crece a una lista.**
Queda escrito para que nadie lo rediseñe desde cero: la forma sería un
`sources` ordenado por prioridad —cada elemento con su `url`, su `videoCodec`,
su transporte y su offset—, con `url` quedándose como la fuente que cualquier
cliente puede. `lowLatencyUrl` es exactamente un `sources` de dos elementos con
los nombres puestos a mano, así que los dos conviven y el viejo se muere solo.
**No se ha hecho así ahora porque no hay ningún canal en dos códecs**, y un
mecanismo general para un caso que no existe se diseña a ciegas.

### `cmafUrl` — el mismo directo empaquetado en fMP4

Añadido el 2026-12-19. Es **una segunda dirección del mismo canal**, con el
mismo contenido y el mismo retardo, empaquetado en CMAF/fMP4 en vez de en
MPEG-TS. Se emite **además** de `url`, nunca en su lugar.

```json
"url":     "http://192.168.1.10:8097/kab/index.m3u8",
"cmafUrl": "http://192.168.1.10:8097/kab/index.fmp4.m3u8"
```

**Va solo, sin pareja.** A diferencia de `lowLatencyUrl`, no lleva un offset
propio: no cambia el retardo, solo el contenedor, así que el `targetOffsetMs`
del canal vale igual para los dos.

**Por qué se quiere.** Medido el 2026-12-19 en la caja de pruebas contra el
canal de Kabecera 0.29.0 —cuatro corridas de 194 s, **una sola caja**
(`CLAUDE.md` §9)—:

| | TS | fMP4 |
|---|---|---|
| primer fotograma, sin tunneled | 1 248 y 1 274 ms | **791 y 801 ms** |
| primer fotograma, con tunneled | 1 524 – 1 896 ms | **971 ms** |
| rebuffers en 194 s | 0 | 0 |
| pistas de audio expuestas | **1** (`spa`) | **2** (`spa`, `eng`) |
| subtítulos | CEA-608 | ninguno |

**Lo que de verdad decide es la fila del audio, no la del arranque.** Medio
segundo al sintonizar se agradece; que el abonado pueda cambiar de idioma es
lo único que le da salida cuando el satélite etiqueta mal una pista, que es un
caso real y escrito en `CLAUDE.md` §6. La contrapartida está en la última
fila: ese mismo canal **pierde los subtítulos CEA-608** en fMP4, porque van
incrustados en el vídeo del TS. En un canal que los emita, el cambio no es
gratis.

**Un cliente lo usa solo si sabe reproducirlo, y si no lo ignora.** Es lo que
hace el campo seguro de desplegar: un site que lo emita sigue sirviendo a
cualquier app que no lo conozca, porque todas siguen leyendo `url`. No hay que
coordinar el despliegue del servidor con el de las apps.

**Y hace falta precisamente porque no todos pueden.** Vale aquí entera la
advertencia de `lowLatencyUrl`: copiar H.264 en fMP4 **falla en varios
firmwares de Samsung Tizen**, cuya app pide TS a propósito en su
`deviceProfile`. Por eso ningún cliente debe tratar `cmafUrl` como obligatorio
ni como mejor por definición.

**Un canal MPEG-2 no puede llevar este campo**, por lo mismo que no puede
llevar `lowLatencyUrl`: CMAF no transporta MPEG-2. Y falla igual de mal —el
master contesta `200` y lo que está muerto es el playlist de vídeo—, así que
quien genere el `config.json` lo comprueba pidiendo la pista, no el master.

**Una `cmafUrl` mal escrita descarta la mejora, no el canal.** Si no empieza
por `http://` o `https://`, la app la ignora, registra
`config.mejoraDescartada` y reproduce el `url` de siempre. Perder un canal por
una errata en un campo opcional sería desproporcionado.

**Cuando esto crezca, crece a `sources`.** Vale lo escrito arriba para
`lowLatencyUrl`: `cmafUrl` es otro elemento de ese `sources` que todavía no
existe, con el nombre puesto a mano.

### `audioUrls` — una URL por idioma, para quien no sabe cambiar de pista

Pedido el 2026-12-04 por Palomera-SmartTV (`docs/PETICION_AUDIO_POR_IDIOMA.md`
de ese proyecto). Como `lowLatencyUrl`: **va además de `url`, nunca en su
lugar**, y un cliente que no lo conozca lo ignora.

```json
"url": "http://10.0.0.5:8181/hboabr/index.m3u8?separate_audio=true",
"audioUrls": {
  "spa": "http://10.0.0.5:8181/hboabr/index.m3u8?filter=tracks:v1v2a1",
  "eng": "http://10.0.0.5:8181/hboabr/index.m3u8?filter=tracks:v1v2a2"
}
```

**Por qué hace falta.** AVPlay, el reproductor de Samsung, ve las dos pistas
del master con `separate_audio=true` pero no cambia de una a otra en HLS: medido
en una TU8200 (Tizen 5.5) el 04-dic, `setSelectTrack('AUDIO', 1)` no da error y
sigue sonando la primera. La única forma medida de oír otro idioma es abrir una
URL que sólo traiga ese audio. Android (Media3) y Roku cambian de pista sin
problema: siguen con `url` y con `audioDefault`.

- **Clave:** el idioma de la pista tal como lo declara el stream (ISO 639-2,
  como `audioDefault`). **Valor:** una URL http(s) con **todo el vídeo y sólo
  ese audio**.
- **Sólo en canales con más de un audio**, en el orden en que se ofrecen. Una
  pista sin idioma no entra; dos con el mismo, la primera.
- **Todo el vídeo, no una calidad.** Con Flussonic la forma es
  `index.m3u8?filter=tracks:` con **todas** las pistas de vídeo y un audio.
  Medido el 04-dic sobre `estrellasabr` (576 y 720): `filter=tracks:v1v2a2`
  conserva las dos `EXT-X-STREAM-INF`, y un segmento de 720 leído con `ffprobe`
  trae vídeo y un solo audio, `eng`. Es lo contrario del
  `filter=tracks:v2a1a2` retirado el 03-nov, que nombraba **una** calidad y
  mataba el ABR.
- **Una entrada mal formada se descarta sin tirar el canal**, como
  `lowLatencyUrl`.
- `audioDefault` sigue mandando al sintonizar: el cliente que use `audioUrls`
  arranca con la URL de ese idioma si la hay.

**`interlaced` quiere decir «este canal necesita desentrelazado»**, no el
`field_order` del flujo; son cosas distintas y está medido que discrepan en tres
de los seis canales de referencia (`CHANNELS.md` §3.quinquies). Es el único
campo de esta tabla que la app no puede medir ni corregir por su cuenta, y la
única entrada que manda un canal al reproductor de respaldo en las cajas cuyo
chip no desentrelaza. **No se puede derivar de la API de Flussonic**, que
declara progresivo todo el MPEG-2: tiene que poder corregirlo quien ve el canal
en una tele (`INTEGRACION_CANALES.md` §4).

Valores que la app reconoce en `videoCodec`: `h264`/`avc`, `hevc`/`h265`,
`mpeg2video`/`mpeg2`, `mpeg4`, `vp9`, `av1`. También acepta el MIME directo
(`video/avc`). Lo que no reconoce se trata como «sin declarar».

**`audioDefault` elige la pista al sintonizar**, activo de fábrica desde el
02-oct. El idioma es la **única** clave que sirve, porque Flussonic renumera los
PIDs al remuxar (`CHANNELS.md` §2.bis), y la comparación usa **nuestra**
normalización —`spa`, `esp`, `esl`, `es`, `spanish`, `castellano`— y no la de
Media3, que no casaría `esl` con `spa`.

**Es un valor por defecto, no una imposición.** En algunos satélites la etiqueta
miente: una pista marcada `spa` trae inglés. El abonado puede cambiarla, y su
elección manda para el resto de la sintonía. Emítelo en **todos** los canales.

`targetOffsetMs` tiene **un suelo que no se puede bajar y un techo**, y el que
manda casi siempre es el suelo.

- **Suelo: `3 × EXT-X-TARGETDURATION` del playlist de ese canal.** Es la
  especificación HLS, no una decisión de Media3: sin `EXT-X-SERVER-CONTROL`, el
  margen seguro son tres duraciones-objetivo, y pedir menos no hace nada.
  Emitir la etiqueta **no ayuda**, porque su `HOLD-BACK` tampoco puede valer
  menos que eso.
- **Techo: la mitad de la ventana DVR**, que con `segment_count 12` ronda los
  30 s y rara vez aprieta.

**Calcúlalo por canal desde su `TARGETDURATION` real**, no desde el
`segment_duration` que pediste: Flussonic corta en keyframes, así que el
segmento sale más largo que lo configurado y `TARGETDURATION` redondea hacia
arriba. Medido el 06-oct sobre los seis de desarrollo con `segment_duration 2`:

| `TARGETDURATION` | Suelo | Canales |
|---|---|---|
| 3 | 9 s | `beisbol`, `mileniosd`, `discoveryhd`, `hbohd` |
| 4 | 12 s | `estrellashd` |
| 5 | 15 s | `estrellassd` |

Pedir 8000 en un canal cuyo suelo son 9000 no rompe nada —la app registra
`offset.noSeAplica` y sigue—, pero deja un aviso que nadie puede atender. Pide
el suelo o más.

`enginesAllowed` es un **filtro duro**: un motor ausente de la lista no se elige
nunca, ni como último recurso, ni aunque lo pida un `deviceOverride`. Úsalo solo
cuando sepas que un canal concreto no funciona con un motor concreto.

**Y desde el 10-oct lo es de verdad en los dos sentidos.** Hasta entonces la app
respetaba la lista para descartar `libvlc` pero no para descartar `media3`: un
canal con `enginesAllowed: ["libvlc"]` recibía Media3 igual si la caja tenía
decoder de hardware. Si lo habías usado así, antes no hacía nada; ahora sí.

Prohibir `media3` deja el canal en manos del respaldo, y el respaldo decodifica
por software: en 1080i cuesta **63 % de CPU** en la caja medida frente al 14 % de
un SD (`INTEGRACION_CANALES.md` §4). Si no queda ningún motor permitido que la
caja pueda cumplir, el canal sale como no reproducible y la app registra
`plan.sinCamino` **con la lista**, para que se distinga «esta caja no puede» de
«este canal no lo permite».

### El audio tiene que llegar en AAC

`CLAUDE.md` §2: **todo el audio se normaliza a AAC en Flussonic.** La app no
lleva decoders de MP2, MP3 ni AC-3, y no los va a llevar.

**El generador debe comprobarlo y no publicar un canal cuyo audio no sea AAC**,
o marcarlo. El dato lo da la API de Flussonic y es el momento más barato de
detectarlo.

Si se cuela uno, la app lo dice —`audio.noNormalizado`, o `audio.sinDecoder` si
además está mudo en esa caja— pero para entonces el canal ya está desplegado. Y
falla en silencio: una caja con decoders de sobra lo reproduce perfecto y una
caja barata se queda sin sonido.

---

## 5. `epg` *(implementado)*

```json
"epg": {
  "url": "http://10.0.0.5:8097/epg.xml",
  "refreshMinutes": 360
}
```

| Campo | Tipo | Obligatorio |
|---|---|---|
| `url` | texto | **sí**, si existe el objeto |
| `refreshMinutes` | entero | no |

**Puntero, no contenido.** La lista de canales cambia cuando alguien la cambia;
la guía cambia cada día y pesa megas. Metidas en el mismo archivo, cada caja se
bajaría la guía entera para comprobar si cambió un canal.

Formato **XMLTV**. La correspondencia con los canales va por el `id` del canal:
el `channel id` del XMLTV debe coincidir con el `id` de `channels`.

**Un site sin EPG es normal, no un error.** Si `epg` falta, la barra se degrada
y enseña el canal sin programación. Es el estado esperado mientras la tubería
de guía de ese site no esté lista. Lo mismo vale para un canal que está en
`channels` y no en el XMLTV, y para un objeto `epg` sin `url`: se registra y se
sigue sin guía, nunca se tira la configuración.

**`refreshMinutes` manda sobre la descarga, y se respeta.** La caja guarda el
XMLTV y no vuelve a pedirlo hasta que caduque: una petición al día con el valor
de 1440, no una por entrada a la sección. Si falta, se usan 6 h.

**La correspondencia es por `id`, exacta.** El `channel id` del XMLTV tiene que
ser igual que el `id` de `channels`. Lo que no case se descarta, y si **nada**
casa se registra `epg.canalesSinCorrespondencia`, que es la pista de que el
generador está usando otra clave.

**Se acepta `Content-Encoding: gzip`** y se pide siempre. Un XMLTV comprime a
una décima parte, y es tráfico que cruza la LAN del ISP en cada refresco de
cada caja.

Detalles que el generador conviene que sepa:

| | |
|---|---|
| Formato de las horas | `YYYYMMDDHHMMSS ±HHMM`. Sin desfase se asume UTC y la guía saldría corrida: **emítelo siempre** |
| `stop` | **obligatorio en la práctica**: sin él no se sabe cuándo acaba y la barra de progreso mentiría, así que ese programa se descarta |
| `title` | se usa el primero; los demás idiomas se ignoran |
| `desc`, `icon`, `category` | se ignoran hoy. No estorban |
| Tope de descarga | 24 MB **descomprimidos** |
| Qué se conserva | una ventana de unas horas alrededor de ahora, acotada por canal. El fichero entero se guarda en disco |

**La ventana que se interpreta pasa de 6 h a 14 h — en borrador, no desplegado
(01-ene).** La pantalla nueva de TV en vivo enseña, junto al canal en el que
está el foco, **lo que le queda al día**: no el programa de ahora y el
siguiente, sino diez títulos por delante con su corte de medianoche. Con 6 h
esa columna se quedaba corta por la tarde.

**Para el generador no cambia nada que tenga que hacer**, y ése es el punto:
la app interpreta más de lo mismo que ya emitís. Lo único que se vuelve
exigible es lo que ya decía este documento — que el XMLTV llegue **hasta el
final del día**, no hasta dentro de seis horas. Un site que emita menos se
degrada sin error: se enseña lo que haya.

**Lo que cuesta, medido el 01-ene** en la tele virtual sobre un lineup
simulado de 153 canales: de **1 675 a 2 695 programas** interpretados, +1 020.
El coste por programa está **calculado, no medido** —cabecera, dos `long`, la
referencia y el título, con una media de 16,1 caracteres sobre los 4 733
títulos del propio archivo—: **116 B**, o sea **≈116 KB**. Con títulos de 30
caracteres serían 131 KB. El `dumpsys meminfo` **no puede arbitrarlo**: leyó
19 MB con 14 h y 22 MB con 6 h, porque entre las dos lecturas cambiaba también
la pantalla. Es el instrumento el que no ve la diferencia, no la diferencia la
que no existe.

**El techo no se mueve**, que es lo que lo hace seguro: lo fijan los topes por
canal y por lineup, no la ventana. Ensanchar la ventana acerca un site real a
ese techo; no lo levanta.

El tope de descarga de 24 MB tampoco cambia: el archivo que se baja es el
mismo, y lo que cambia es cuánto de él se interpreta.

---

## 6. `brand`

```json
"brand": {
  "displayName": "GarraTV",
  "accent": "#E8A33D",
  "logoUrl": "http://10.0.0.5:8097/marca/logo.png"
}
```

| Campo | Tipo | Estado | Si falta |
|---|---|---|---|
| `displayName` | texto | **implementado** | «TV en vivo», la marca neutra |
| `accent` | texto `#RRGGBB` | **implementado** | gris neutro |
| `logoUrl` | texto | **implementado** | se enseña `displayName` |

**El logo sustituye al nombre, no lo acompaña.** Si hay logo se ve el logo; si
no carga o no hay, se ve el nombre. Nunca los dos: un logo con su nombre al lado
es una cabecera de ISP, y esta es la cabecera de la sección.

**Dónde se ve el acento:** en el nombre de la marca y en los **títulos de grupo**
de la guía. No repinta la app entera: el VOD conserva el tema de siempre
(`CLAUDE.md` §4, regla 2).

**Ranuras fijas, no tema libre** (`CLAUDE.md` §8). No hay forma de enviar un
tema, una hoja de estilos ni una disposición: el servicio **elige entre** lo que
la APK ya sabe hacer, nunca entrega capacidades nuevas (regla 13).

**Y desde el 2026-12-21 el registro lleva más ranuras que esto.** La marca v2
—fondo, segundo acento, logo de apertura, animación y contacto de soporte— vive
en `REGISTRY_SCHEMA.md` §3, no aquí. El orden que manda es el de `CLAUDE.md`
§8: **registro, luego site, luego la marca neutra**. Un site puede seguir
mandando estas tres ranuras y no necesita saber nada de las nuevas; si el
registro trae marca, la suya gana.

**El contraste se valida al cargar.** Se exige **3:1 contra el negro de la
sección** —el umbral de WCAG para texto grande y elementos de interfaz, que es
lo que el acento va a ser—. Un color que no llegue cae al neutro y se registra
con su medición:

```
marca.colorIlegible accent=#101840 contraste=1.23 minimo=3.0
```

**El resto de la marca se conserva**: un acento malo no tira el nombre ni el
logo. Y pedir 4.5 descartaría colores de marca perfectamente legibles a tres
metros, así que no se pide.

El logo se cachea. Formatos de imagen estándar; nada que pueda ejecutar algo.

---

## 7. `deviceOverrides` — **esto no lo pone el ISP**

```json
{
  "match": { "manufacturer": "Skyworth", "model": "4K Google TV Box" },
  "tunneling": false
}
```

**Son conocimiento nuestro, no del ISP.** «Este modelo de caja no soporta
tunneled» se gana una vez, mirando una pantalla, y vale para todos los sites.

**El generador los inyecta; nadie los edita por site.** Si viven en el archivo
de cada ISP hay que copiarlos a N sitios a mano, y el día que se salte uno ese
ISP arranca sin imagen en un modelo que ya sabíamos que fallaba.

### `match`

| Campo | Compara contra |
|---|---|
| `manufacturer` | `Build.MANUFACTURER` |
| `model` | `Build.MODEL` |
| `device` | `Build.DEVICE` |
| `sdkInt` | `Build.VERSION.SDK_INT` |

Igualdad exacta, insensible a mayúsculas, **sin comodines**. Un patrón que casa
de más es peor que uno que no casa, porque rompe cajas que nadie estaba mirando.
Un `match` vacío no casa con nada y se registra `config.ajusteSinCriterios`.

**Gana el más específico**: el que imponga más criterios. Los ajustes se funden
campo a campo, así que se puede decir «todas las cajas de este fabricante sin
tunneled» y además «y este modelo tampoco con nonIDR», sin repetir en el
segundo lo que ya decía el primero.

### Ajustes disponibles

| Campo | Tipo | Para qué |
|---|---|---|
| `tunneling` | booleano | **modelo de exclusión**: viene activo de fábrica; aquí se apaga en los modelos que no deban usarlo |
| `engine` | texto | `"media3"` o `"libvlc"` |
| `forceSoftwareVideo` | booleano | descarta los decoders de hardware |
| `tsAllowNonIdrKeyframes` | booleano | flag del extractor TS |
| `tsDetectAccessUnits` | booleano | flag del extractor TS |
| `targetOffsetMs` | entero | pisa el del canal |
| `vpuDeinterlaces` | booleano | si el VPU del modelo desentrelaza; se valida en pantalla, no por API |
| `blockedDecoders` | lista de texto | nombres exactos de decoders que este modelo **no debe usar** |

**`blockedDecoders` es para un decoder que existe y funciona mal**, que no es lo
mismo que uno que falta. La caja declara su decoder por `MediaCodecList` y la
cascada se lo cree; cuando el decoder está ahí y entrega mal —medido en la
Skyworth: `OMX.amlogic.mpeg2.decoder.awesome2` da la mitad de la cadencia en
MPEG-2— no hay nada en la API que lo delate, así que se nombra aquí.

Quitado ese decoder, la cascada sigue su curso normal: busca otro de plataforma
y, si no hay, cae al reproductor de respaldo. **No fuerza un motor**, que es la
diferencia con `engine`: dice qué no sirve, no qué usar.

Es la misma lista que el veto del menú de desarrollador, y se suman: lo que
nombre el servidor no se puede «desvetar» desde la caja. Los nombres son
exactos e insensibles a mayúsculas; uno que no exista en ese modelo no hace
nada y se registra.

**El servidor sugiere, la caja verifica.** Nada de esto se obedece a ciegas:
pedir `libvlc` donde no está compilado se registra y se ignora, y la cascada
sigue pudiendo descartar lo que el hardware no pueda cumplir. Obedecer a ciegas
convertiría una errata en un canal muerto en miles de casas.

El menú de desarrollador de una caja concreta **pisa** lo que diga el servidor,
pero solo si alguien lo tocó. Un valor sin tocar no es una opinión.

---

## 8. `capacidades` — qué sabe hacer este site

**Acordado el 2026-12-21 (fase 3 de perfiles).** Cada ISP actualiza su stack
cuando le toca, así que una app nueva se va a encontrar sites viejos y al revés.
En lugar de que la app lo adivine probando, **el site lo dice**:

```json
"capacidades": {
  "perfiles": 1,
  "marca": 2,
  "audiencia": true,
  "jellyfin": "12.4.0"
}
```

| Campo | Tipo | Estado | Si falta |
|---|---|---|---|
| `perfiles` | entero | **acordado** | **no hay perfiles**: la app no enseña el selector |
| `marca` | entero | **acordado** | **1**: solo las tres ranuras de siempre |
| `audiencia` | booleano | **acordado** | **`false`** |
| `jellyfin` | texto | **acordado** | no se comprueba |

**Todos los valores por defecto son el comportamiento de hoy.** Un site que no
publique nada de esto se comporta exactamente como se comporta ahora, que es lo
que hace que este campo se pueda añadir sin romper nada.

### Qué hace la app con cada uno

- **`perfiles` ausente o 0** → la app **esconde los perfiles enteros**: una sola
  cuenta, sin selector, como hoy. No enseña un menú que no lleva a ningún sitio,
  que es el fallo que este campo evita.
- **`marca`** → cuántas ranuras entiende el site. No cambia lo que la app pide
  al registro (`REGISTRY_SCHEMA.md` §3); sirve para el `brand` del propio
  `config.json` (§6).
- **`audiencia`** → si el site sabe clasificar sus canales. **La app no lo usa
  para decidir si filtra**: eso lo decide la cabecera (§4). Sirve para saber que
  un site sin audiencias no tiene canales de adultos que esconder.
- **`jellyfin`** → la versión del Jellyfin del site, para el diagnóstico.
  **Tal cual la devuelve `/System/Info/Public`**, sin normalizar. Las dos
  numeraciones conviven: **medido el 21-dic**, la oficina devuelve `12.0.0` y el
  site que prueba Roku es un `10.11.11`. «12.4» de este documento es literal, no
  una forma corta de 10.12.4 — lo preguntó la revisión de Roku, y leído sin esta
  nota el campo se compara mal.

### Jellyfin 12.4 es el mínimo, y ya hacía falta

**Medido el 21-dic por la sesión del panel**, en servidores vacíos y aparte: en
Jellyfin **12.0** el arranque de la app crece con el número de usuarios del
**servidor entero**, no del que pregunta —0,9 s con 3 usuarios, 13 s con 1 000,
67 s con 5 000—. La causa está **leída del código**: al armar el menú, 12.0
carga a todos los usuarios de la base para comprobar si el que pregunta tiene TV
en vivo. Desde **12.1** mira solo a ese usuario, y en **12.4** con 5 000
usuarios el arranque vuelve a **0,23 s**.

**Esto no lo trae el perfil: ya pasa hoy.** Con un usuario por contrato, un ISP
de 1 000 abonados en 12.0 abre la app en unos 13 s. Así que la plantilla de
instalación de los sites fija **12.4 o más nuevo**, y los sites en 12.0 o en
10.x se actualizan **antes** de encender perfiles.

El detalle completo, con las dos reglas que lo acompañan —el panel no pide nunca
la lista completa de usuarios, y los escaneos de biblioteca van de noche— está
en `PERFILES_SCHEMA.md` §10.

---

## 9. Resumen para quien escribe el generador

Lo mínimo para que un site funcione completo:

```json
{
  "version": 1,
  "generatedAt": "<ahora, ISO-8601>",
  "groups":   [ { "id": …, "name": …, "order": … } ],
  "channels": [ { "id": …, "name": …, "url": …, "number": …, "group": …,
                  "videoCodec": …, "audioCodec": "aac" } ],
  "deviceOverrides": [ … inyectados por la herramienta … ]
}
```

Y las cinco cosas que más fácil se hacen mal:

1. **Comprobar que el audio es AAC** antes de publicar un canal. Es la defensa
   más barata contra la avería que no se ve.
2. **No reutilizar un `id`** para otro canal: los favoritos del abonado cuelgan
   de él.
3. **Emitir `videoCodec`**, aunque el stream mande: la cascada decide antes de
   abrirlo.
4. **`targetOffsetMs` por debajo de la mitad de la ventana DVR** del canal.
5. **No editar `deviceOverrides` a mano por site**: inyectarlos al generar.
6. **No borrar un canal para ocultarlo**: dejar de publicarlo. El `id` sostiene
   los favoritos del abonado.
