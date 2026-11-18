# REGISTRY_SCHEMA.md

**Contrato entre el registro de sites y la APK.**

El registro es un servicio nuestro, en la nube, con una fila por site. Hace dos
cosas a la vez, y conviene no confundirlas:

1. **Autoriza.** Dice si el servidor que el abonado escribió pertenece a un ISP
   con contrato vigente.
2. **Liga.** Dice dónde está el servicio de canales de ese site y con qué marca
   se viste la app.

Documentos hermanos: `CONFIG_SCHEMA.md` (lo que sirve el site), `CLAUDE.md` §6
(cómo encaja con lo demás) y §8 (marca).

---

## 1. Por qué existe, y por qué no es lo que parece

**Lo que de verdad compra** no es el control de acceso, es **quitar la
convención del puerto**. Sin registro, la APK encuentra el servicio de canales
cambiando el puerto de Jellyfin por una constante compilada: moverlo obliga a
tocar todos los sites a la vez que una versión de la app. Con registro, cada
site dice dónde está el suyo y cambiarlo es editar una fila.

| | Sin registro | Con registro |
|---|---|---|
| Dar de alta un ISP | instalarle el servicio | **+ una fila** |
| Quitarle el acceso | ir a su site | una fila |
| Mover el servicio de canales | imposible sin publicar versión | una fila |

**Lo que no es: un candado técnico.** Este fork es GPL-2.0, el código es público
por obligación, la comprobación se ve a simple vista y cualquiera puede compilar
una versión sin ella. Una APK de Play se decompila en minutos.

Lo que sí es: **un interruptor operativo sobre gente que coopera.** Un ISP con
contrato al que se deja de autorizar queda fuera sin visitar su site, y evita
que alguien apunte la app a un Jellyfin cualquiera por descuido. Para eso basta.
Lo que no hará es impedir que alguien decidido la use sin pagar; si eso llega a
importar, el control tiene que estar donde está el valor —el acceso al
contenido— y eso es autenticación de abonado, hoy fuera de alcance (§7).

**No escribas este documento como si fuera seguridad.** Es logística.

---

## 2. La pregunta

```
POST https://<registro>/v1/resolve
Content-Type: application/json

{
  "host": "redtv.ispjelly.net",
  "appVersion": "1.4.2",
  "installId": "…",
  "device": {
    "manufacturer": "SkyworthDigital", "model": "4K Google TV Box",
    "device": "YDA", "sdkInt": 30,
    "abis": ["armeabi-v7a", "armeabi"], "ramMb": 1990,
    "decoders": ["OMX.amlogic.avc.decoder.awesome2|video/avc|hw", "…"]
  },
  "diagnostico": {
    "sesiones": 128, "conImagen": 126,
    "msPrimerFotogramaMedia": 1480, "msPrimerFotogramaMax": 4100,
    "rebuffers": 9, "minutosReproducidos": 740,
    "tunneledPedido": 128, "tunneledRescatado": 0,
    "fallosPorCausa": { "SENAL": 2 },
    "fallosPorCanal": { "estrellassd": 2 },
    "audioSinNormalizar": { "canal207:mp2": 4 }
  }
}
```

| Campo | Para qué |
|---|---|
| `host` | **la clave.** El host que el abonado escribió, normalizado |
| `appVersion` | para saber qué versiones hay en campo antes de cambiar el esquema |
| `installId` | identificador opaco por instalación, para contar cajas |
| `device` | soporte: saber qué cajas hay en cada ISP sin preguntar |
| `device.decoders` | **el inventario de vídeo**, `nombre\|mime\|hw o sw` |
| `diagnostico` | cómo se ha reproducido en esa caja, acumulado |
| `diagnostico.audioSinNormalizar` | **el canal cuyo audio no era AAC**, `canal:códec` |

**`device.decoders` y `diagnostico` se añadieron el 05-oct**, y son campos
nuevos: un registro que los ignore sigue funcionando igual.

**`audioSinNormalizar` se añadió el 11-oct** (`a968e58`) y **llevaba desde
entonces en el código sin estar en este documento**, que es exactamente lo que
la regla de sincronía de `CLAUDE.md` existe para evitar: quien escribe el
registro mira aquí, y un contrato que se queda corto es peor que no tenerlo
porque se cree. Se corrige al detectarlo, el 15-oct.

### `audioSinNormalizar` es la defensa 2 de §2, y va aquí porque el fallo es mudo

El audio se normaliza a AAC en el Flussonic de cada site, y con un headend por
ISP eso pasó de garantía a requisito de despliegue. **La forma en que falla es
silenciosa:** la caja de pruebas decodifica `audio/mpeg` y `audio/ac3` por
hardware, así que un canal mal normalizado **se oye perfecto en desarrollo** y
es silencio en una caja barata sin esos decoders. Nadie se entera hasta que
llama un abonado de un site al que hay que ir.

La clave es `canal:códec` y el valor, cuántas sesiones. Con eso, «un abonado no
tiene sonido» se convierte en «el canal 207 de este site no pasó por la
normalización», sin viajar.

### Por qué el inventario de decoders va aquí

Porque es el único sitio donde cabe. La caja mayoritaria del cliente **solo
admite instalaciones desde la ficha de Play**, así que la primera vez que
sepamos qué decoders tiene será cuando una nos lo cuente por esta vía. De ahí
sale el `deviceOverrides` que el generador del `config.json` publica a todos
los sites **sin tocar la APK**.

Van solo los de vídeo: son los que deciden la cascada, y la lista completa de
una caja moderna pasa de cien entradas.

### `diagnostico` es técnico, y está construido para no dejar de serlo

Es la capa de **diagnóstico técnico** de `CLAUDE.md` §8, no la de datos de
abonado, y la frontera está en el diseño, no en la intención:

- Se cuenta **cuántas sesiones fallaron en un canal**, nunca qué se vio ni
  cuándo. Un canal que no falla no aparece.
- No hay marcas de tiempo por sesión, ni orden, ni duraciones individuales.
  **De aquí no se reconstruye un historial de visionado**, que es lo que lo
  movería bajo la LFPDPPP.
- Es acumulativo desde la instalación y **no se vacía al enviarse**: el total
  llega cada vez y la diferencia la calculas tú. Así una caja con mala
  conexión no pierde lo acumulado cuando un envío falla.
- Las listas van acotadas —12 causas, 40 canales—: pasado el tope se dejan de
  descubrir claves nuevas, pero las que ya están siguen contando.

**`host` se normaliza con `ServiceUrl.hostDeServidor`:** se descartan esquema,
puerto, ruta, consulta, ancla y credenciales; se baja a minúsculas; y **se quita
el punto final** del FQDN absoluto, así que `tv.isp.mx.` y `tv.isp.mx` son el
mismo nombre. Un IPv6 literal conserva sus corchetes. `https://RedTV.ispjelly.net:8096/web`
y `redtv.ispjelly.net` son el mismo site.

El esquema aquí es **opcional**, a diferencia de la derivación de la URL de
canales: ahí hace falta para saber si el site va por TLS, y aquí solo hay un
nombre que comparar.

**Un site puede tener varios alias.** El abonado puede escribir el DNS público,
la IP local o un dominio alternativo, y las tres tienen que resolver al mismo
site. Esto es del registro, no de la app: la app pregunta por lo que le
escribieron.

### `installId` y datos personales

Es un identificador **opaco y por instalación**, no del abonado ni de la caja.
Sirve para contar, no para identificar. Aun así sale del dispositivo hacia un
servidor nuestro, así que entra en el aviso de privacidad y en el formulario de
Seguridad de los datos de Play. Es la capa de **diagnóstico técnico** de
`CLAUDE.md` §8, no la de datos de abonado.

---

## 3. La respuesta

```json
{
  "authorized": true,
  "until": "2026-11-15T00:00:00Z",
  "site": {
    "id": "redtv",
    "channelsUrl": "http://redtv.ispjelly.net:8097/config.json"
  },
  "brand": {
    "displayName": "RedTV",
    "accent": "#E8A33D",
    "logoUrl": "https://<registro>/marca/redtv.png"
  }
}
```

| Campo | Obligatorio | Si falta |
|---|---|---|
| `authorized` | **sí** | la respuesta se descarta |
| `until` | **sí** si `authorized` | se descarta: una autorización sin caducidad no se guarda |
| `site.channelsUrl` | no | la app deriva por convención (§5) |
| `brand` | no | la marca sale del site, y si no, la neutra |
| `message` | no | — |

**`until` es obligatorio a propósito.** Una autorización sin fecha es una
autorización eterna: basta un fallo del registro para que una caja quede
autorizada para siempre sin que nadie pueda retirarlo.

### Denegar

```json
{
  "authorized": false,
  "message": "Este servidor no está dado de alta. Contacta a tu proveedor."
}
```

El `message` lo escribe quien opera el registro y **se enseña tal cual**. Sin él
la app pone un texto genérico, que es peor: el abonado llama a soporte a
preguntar qué hizo mal.

**Denegar no puede parecer que la app está rota.** Es una pantalla que explica,
no un error.

### Lo que el registro nunca envía

Ni código, ni plantillas, ni hojas de estilo, ni disposiciones. `CLAUDE.md`
regla 13: el servidor **elige entre** lo que ya trae el APK, nunca entrega
capacidades. El registro envía texto, fechas y URLs.

---

## 4. Qué hace la app con la respuesta

### Se guarda, y mientras no caduque no se vuelve a preguntar

Una consulta por site, no por arranque. La respuesta se guarda indexada por host
junto con su `until`.

### Si el registro no contesta y la autorización sigue viva, **se entra**

No negociable. **Un fallo nuestro no puede apagar televisiones**, y hay
despliegues donde la caja llega a la red del ISP pero no a internet.

### Si caducó y el registro no contesta, hay periodo de gracia

Cortarle a un cliente que paga por un problema de red nuestro es peor que
tardar en cortarle a uno que no paga. Pasada la gracia sin respuesta, se cierra
la sección y se dice por qué.

```
registro contesta  → se usa y se guarda
no contesta + vigente  → se entra
no contesta + caducada + dentro de gracia  → se entra, y se avisa
no contesta + caducada + fuera de gracia   → se cierra, explicando
no contesta + nunca contestó               → se entra, y se avisa
contesta «no autorizado»  → se cierra con su mensaje
```

**La última fila se añadió el 04-oct, al implementarlo.** Faltaba, y es el caso
de una caja recién instalada que alcanza la red de su ISP pero no la nube —el
mismo despliegue que §6 nombra como el que algún día exigiría firmar la
autorización dentro del `config.json`—. Si ahí se cerrara, ese escenario
estaría muerto desde el primer día y un corte de internet del ISP dejaría sin
televisión a cajas que nunca llegaron a preguntar.

Se entra, se avisa y se registra. Encaja con lo que esto es: un interruptor
operativo sobre gente que coopera, no un candado.

**La gracia son 14 días** (`LiveTuning.REGISTRY_GRACE_MS`), sobre la ventana
que ya emite el registro. Generoso a propósito.

**La caducidad se cuenta en semanas, no en horas.** Es el compromiso entre
velocidad de corte y daño por fallo propio, y el daño de cortar de más es mucho
peor. Empezar generoso.

### La puerta cubre **solo la sección de canales**

El VOD no se toca. Bloquear el login de Jellyfin bloquearía también las
películas y series que se sirven por Katalog, y convertiría cualquier fallo del
registro en un ISP entero sin nada. El corte tiene que ser quirúrgico y caer
donde está el producto diferencial.

Consecuencia: la comprobación vive donde se entra a TV en vivo, no en el
arranque de la app.

---

## 5. Dónde encaja con lo que ya hay

El registro **no sustituye** la derivación por convención: la precede.

```
1. El registro dice dónde está el servicio de canales   → se usa eso
2. No contestó, o no lo dice                            → derivar: host de Jellyfin, puerto 8097
3. Tampoco                                              → caché de ese site
4. Tampoco                                              → lista de arranque del BuildConfig
```

Cada escalón es más viejo y menos exacto que el anterior, y ninguno deja la
sección vacía. La marca sigue el mismo orden: registro, site, neutra.

---

## 5.bis El selector de proveedor: `POST /v1/proveedor`

**Añadido el 30-oct.** Es la pregunta **anterior** a la de §2: ahí se pregunta
«¿este host está autorizado?», y para eso hay que saber ya la dirección. Ésta
la hace una caja recién estrenada, que no sabe ninguna, y por eso va en un
endpoint aparte en vez de ser un campo opcional del otro —mezclarlas haría que
el campo obligatorio de una fuera opcional en la otra—.

El diseño completo, con lo que se descartó y por qué, está en
`docs/selector-de-proveedor.md`.

### La pregunta

```
POST https://<registro>/v1/proveedor
{
  "appVersion": "0.1.0-rc.1",
  "installId": "…",
  "codigo": "517039"
}
```

**Formato: seis dígitos, desde el 18-nov.** Antes era `PREFIJO-1234` con el
nombre del site delante —`REDTV-4821`—, y se cambió por dos motivos a la vez:

- **dónde se teclea.** El abonado lo escribe con el mando de una caja o con el
  pulgar en un teléfono. Cada letra y el guion obligan a cambiar de teclado;
  con sólo dígitos sale el numérico y ya;
- **el prefijo era media puerta abierta.** Quien quisiera la lista de ISPs sólo
  tenía que probar nombres —son públicos y pocos— y rematar cuatro dígitos. Sin
  prefijo el espacio entero es el millón, y los seis dígitos son la defensa, no
  el adorno.

**El registro sigue aceptando los códigos del formato viejo** mientras queden
sites que los usen, porque cambiar un código rompe a quien ya lo tenga
apuntado. El generador ya no los produce.

| Campo | Obligatorio | Para qué |
|---|---|---|
| `appVersion` | no | saber qué versiones hay en campo |
| `installId` | no | el mismo identificador opaco de §2 |
| `codigo` | **no** | sin él se resuelve por la **IP de origen**; con él, la IP ni se mira |

**No lleva `device` ni `diagnostico`**, a diferencia de §2: en este punto no hay
site al que apuntarlos, y mandarlos sería entregar el inventario de la caja
antes de saber si el registro siquiera la conoce.

### La respuesta

```json
{
  "proveedor": {
    "id": "redtv",
    "nombre": "RedTV",
    "serverUrl": "https://tv.redtv.mx:8096"
  },
  "brand": { "displayName": "RedTV", "accent": "#E8A33D", "logoUrl": "…" }
}
```

| Campo | Obligatorio | Si falta |
|---|---|---|
| `proveedor` | **sí**, o `null` | un cuerpo sin él se trata como «no se supo» |
| `proveedor.id`, `nombre`, `serverUrl` | **los tres** | falta uno y se descarta entero: un proveedor sin dirección no es medio proveedor, es un nombre que no lleva a ninguna parte |
| `brand` | no | la marca la pone el site, o la neutra |

Sin coincidencia:

```json
{ "proveedor": null }
```

`serverUrl` **lleva esquema y puerto**, y se valida como `channelsUrl`: lo que
no empieza por `http://` o `https://` se descarta y se registra.

**Y es un solo campo con dos posibles contenidos, que elige el registro.**
Añadido el 31-oct. El registro guarda dos direcciones del mismo Jellyfin y
entrega la que corresponde a cómo acertó:

| acertó | la caja está | entrega |
|---|---|---|
| **por IP** | **dentro** de la red del ISP, por definición: su IP de origen cuadró con los rangos de ese ISP | la dirección **de LAN**, si el site la tiene; si no, la pública |
| **por código** | en cualquier parte: su casa, la oficina, datos móviles | la **pública**, siempre |

La app no sabe que existe la distinción, y no tiene por qué: recibe una
dirección que funciona desde donde está. **Cero cambios en la APK.**

**El fallo que esto evita** es total y silencioso. A una caja dentro de la red
del ISP, la dirección pública sólo le sirve si ese ISP tiene *hairpin NAT* o
DNS de horizonte partido, y muchos no: sin eso la caja no alcanza su propio
Jellyfin y enseña «no se pudo conectar» en la primera pantalla, en **todas**
las cajas de ese ISP a la vez. Y no se detecta probando desde fuera, que es
como se prueba: un probador en su casa llega por código, recibe la pública, y
para él es la correcta.

**Un site sólo con dirección de LAN no se ofrece por código.** Darle la
dirección interna del ISP a quien puede estar en cualquier red sería mandarlo
a una máquina que en la suya no existe; es mejor no ofrecer nada y que escriba
la dirección a mano, que es un camino que funciona.

### Tres reglas que no se negocian

1. **Nunca más de un proveedor, y no existe ningún endpoint que liste.** Una
   lista de sites es la cartera de clientes y un inventario de servidores
   Jellyfin, y la app es pública. Lo que no se puede enumerar no se puede
   filtrar.
2. **El código no es un secreto**, y está escrito aquí para que nadie lo trate
   como si lo fuera. Es un tope de velocidad: los cuatro dígitos y el límite de
   peticiones por IP están para que recorrer la lista probando nombres de ISP
   deje de ser una tarde. Es la misma honestidad de §1 sobre que el registro no
   es un candado técnico.
3. **`429` cuando el límite corta**, y no «sin proveedor». Un código bueno
   rechazado por el límite tiene que distinguirse de uno malo, o el abonado lo
   reescribe diez veces y llama a soporte.

### La IP, y por qué la cabecera no se cree sola

Quien sirve esto detrás de un proxy **sólo puede creerse `X-Forwarded-For` si
el que habla es un proxy propio**. Esa IP decide qué proveedor se ofrece, así
que creerse la cabecera es dejar que cualquiera elija —y convierte la ruta por
IP en el endpoint de enumeración que la regla 1 evita—. Sin proxys declarados,
no se cree ninguna cabecera y el selector cae al código: falla hacia el lado
seguro.

---

## 5.ter Cada servicio en su dirección: el mapa de un site

**Definido el 31-oct, a petición de Edgar.** Un ISP no tiene *un* servidor:
tiene varios, y nada obliga a que estén en la misma máquina. Esta sección dice
**de dónde sale cada dirección**, porque hasta ahora estaba repartido entre §5,
§5.bis y el `config.json`, y repartido se contradice.

| servicio | de quién es | la app lo aprende de | si no se sabe |
|---|---|---|---|
| **Jellyfin** (VOD y sesión) | del ISP | `proveedor.serverUrl` del selector, o lo teclea el abonado | no hay app: es la puerta |
| **servicio de canales** (lista, grupos, marca, `deviceOverrides`) | del ISP, con nuestra tabla de modelos inyectada | `site.channelsUrl` de `/v1/resolve` | se **deriva** del host de Jellyfin, puerto 8097 (§5) |
| **EPG** | del ISP | el puntero `epg.url` **dentro del `config.json`** | la guía sale vacía; la sección funciona |
| **panel de abonados** (activar por QuickConnect) | del ISP | **nada: la app no lo consulta nunca** | — |

Cuatro consecuencias, y las cuatro importan más en cuanto los servicios dejan
de compartir máquina.

### 1. Si el servicio de canales no vive en el Jellyfin, `channelsUrl` deja de ser opcional

La tabla de §3 dice que `site.channelsUrl` es opcional y que sin él la app
deriva por convención. Eso es verdad **y es una trampa para un site repartido**:
la convención es «el host de Jellyfin, puerto 8097», así que derivar apunta a
una máquina que no sirve canales.

**Regla: para un site cuyo servicio de canales no esté en el host de su
Jellyfin, `channelsUrl` es obligatorio.** No lo puede comprobar el registro
—no sabe qué hay detrás de cada dirección—, así que es una condición de alta,
y el panel es donde tiene que verse.

### 2. El host de `servidor_url` tiene que ser alias del site

Esto es la trampa de verdad, y **hoy nada lo valida**.

El selector entrega `serverUrl` y la app da de alta ese servidor. Más tarde,
al entrar a la sección de canales, pregunta `/v1/resolve` **con el host de esa
misma dirección**. Si ese host no es alias del site, el registro no lo
reconoce y deniega.

El síntoma es el peor posible: **el abonado entra, el VOD funciona, y TV en
vivo le dice que su servidor no está dado de alta.** No se parece a una errata
de configuración; se parece a que no tiene contratada la televisión. Y aparece
días después del alta, en su sala.

```
servidor_url  http://tv.redtv.mx:8096      ← lo que recibe la caja
alias         redtv.ispjelly.net           ← lo único que el registro reconoce
                                             → resolve deniega
```

**Regla: el host de `servidor_url`, normalizado, tiene que estar entre los
alias del site.** Un site repartido necesita por tanto **el alias de su
Jellyfin**, aunque sus canales estén en otra máquina: el alias identifica la
puerta por la que entra la caja, no dónde están los canales.

### 2.bis La dirección de LAN se escribe con un nombre, no con una IP privada

Consecuencia de la regla anterior y de que `alias.host` sea clave primaria: la
dirección de LAN **también** la va a usar la caja para preguntar `resolve`, así
que **también** tiene que ser alias del site. Y un alias es único en todo el
registro.

Con `http://192.168.1.10:8096`, el primer ISP que lo use se queda la cadena y
**el segundo no se puede dar de alta** — y `192.168.1.x` lo usan todos. Con
`http://tv.redtv.lan:8096` el problema desaparece: es único como cadena, y
resolverlo es un registro en el resolutor del propio ISP, que un ISP sabe
hacer.

**La alternativa que se descartó, escrita para que nadie la reintroduzca:**
mandar el `id` del site en la pregunta de `/v1/resolve`, para no depender de un
host único. Resolvería la colisión y **abriría el agujero que todo el diseño
del selector evita**: los ids son `demo`, `redtv`, `pruebas` —se adivinan—, así
que resolver por id convierte el registro en el endpoint de enumeración que §2
del diseño prohíbe y que una prueba del autorizador vigila. Si algún día un ISP
exige una IP privada desnuda, la salida limpia no es el `id` sino una **clave
opaca por site** que el selector entregue y la app guarde; cuesta un campo en
la base, uno en la pregunta y persistencia en la app, y **hoy no hace falta**.

### 3. La dirección que importa es la que ve la caja

Las tres direcciones las resuelve **la caja del abonado**, no el registro ni el
servicio de canales. Una dirección correcta desde el site y equivocada desde la
caja —`localhost`, una IP de una LAN distinta, un nombre que solo resuelve
dentro— pasa todas las validaciones y falla en el único sitio donde cuenta.

Vale para `channelsUrl`, para `servidor_url` y para el `epg.url` que el
servicio de canales declara dentro de su propio documento.

### 4. El panel de abonados no es dirección de la app, y es a propósito

El panel lo usa **el operador del ISP**, no la caja: el abonado dicta su código
de activación por teléfono y alguien lo aprueba ahí. La app nunca lo consulta,
así que su dirección no está en el registro y no tiene por qué estarlo.

Lo que el panel sí necesita es alcanzar el **Jellyfin de su propio site**, que
es un asunto interno de esa LAN.

**Lo que esto deja pendiente, y es decisión de producto:** la primera pantalla
le dice al abonado «llama a tu proveedor» **sin decirle a quién**. El registro
ya manda `brand.displayName`; mandar también un teléfono o un horario
convertiría esa pantalla en algo accionable. Es una ranura más, con su
validación, y no está decidido.

---

## 6. Lo que queda fuera, y por qué está escrito

**Cajas que nunca alcanzan internet.** Si ese escenario existe, la autorización
tiene que poder viajar **dentro del `config.json` del site, firmada**, porque la
caja sí alcanza su site aunque no alcance la nube. Exige firmar y verificar, que
es bastante más trabajo.

**No se construye hasta que el escenario sea real**, pero el diseño no lo
impide: es un campo más en el documento del site y una verificación en la app.
Queda escrito para que nadie cierre esa puerta sin darse cuenta.

**Firmar la respuesta del registro.** Hoy basta HTTPS. Haría falta el día que la
autorización viaje por el site.
