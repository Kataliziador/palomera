# INTEGRACION_REGISTRO.md

**Para quien desarrolla el autorizador** (`/home/proyectos/autorizador`).

`REGISTRY_SCHEMA.md` dice **qué** responder. Este documento dice **cómo se
comporta la APK de verdad**: cuándo pregunta, qué guarda, cómo se degrada
cuando no contestas y qué pasa exactamente al denegar.

Leerlo antes de implementar algo que toque la respuesta.

---

## 1. Si el contrato cambió

```bash
git -C /home/proyectos/jellyfin-livetv-v1 log --oneline -1 -- REGISTRY_SCHEMA.md
```

Si no coincide con el commit de la cabecera de tu `docs/CONTRATO.md`, cambió.
Mira el diff antes de copiar:

```bash
git -C /home/proyectos/jellyfin-livetv-v1 log -p <tu-commit>..HEAD -- REGISTRY_SCHEMA.md
```

---

## 2. La normalización del host: no la inventes

Es el punto donde más fácil se rompe la integración, porque falla **para unos
clientes y no para otros**, que es el síntoma más caro de diagnosticar.

La APK normaliza el host que escribió el abonado **antes** de preguntarte, con
`livetv/src/main/kotlin/config/ServiceUrl.kt`. Las reglas:

- Se descartan **esquema, puerto, ruta, consulta, ancla y credenciales**
- Se baja **a minúsculas**
- **Se quita el punto final** del FQDN absoluto: `tv.isp.mx.` → `tv.isp.mx`.
  Lo pediste tú en tu `HALLAZGOS.md` y está hecho desde el 04-oct, en
  `ServiceUrl.hostDeServidor`
- **El esquema es opcional**: la app lo acepta con o sin él
- `https://RedTV.ispjelly.net:8096/web?x=1` y `redtv.ispjelly.net` son **el
  mismo site**
- Un IPv6 literal conserva sus corchetes: `[fd00::1]`

**La especificación ejecutable son las doce pruebas de
`livetv/src/test/kotlin/config/ServiceUrlTest.kt`.** Cópialas como pruebas tuyas:
barra final, sin puerto, TLS, Jellyfin bajo una ruta, credenciales, IPv6, sin
esquema, espacios alrededor.

**Si normalizas distinto, habrá hosts que la app pregunte y tú no encuentres.**
El reporte que te llegará es «a este cliente no le funciona y a los demás sí».

### Un site tiene varios alias, y eso es cosa tuya

El abonado puede escribir el DNS público, la IP local de su caja o un dominio
alternativo. Los tres tienen que resolver al mismo site. **La app pregunta por
lo que le escribieron**, sin inventar variantes.

---

## 3. Cuándo pregunta, y cuántas veces

**Una vez por site, no por arranque.** La respuesta se guarda indexada por host
junto con su `until`, y mientras no caduque no se vuelve a preguntar.

Eso fija la carga: con 10 ISPs de 5.000 cajas y ventana de tres semanas, son
**0,03 peticiones por segundo**. Dos por minuto. No dimensiones para tráfico.

Y fija también tu única métrica de disponibilidad real: **un fin de semana caído
es invisible**. Lo que duele es estar caído muchos días seguidos, cuando empiecen
a caducar autorizaciones.

---

## 4. Cómo se degrada la app cuando no contestas

Esto es lo que te permite ser un servicio modesto:

```
contestas                                  → se usa y se guarda
no contestas + autorización vigente        → se entra
no contestas + caducada + dentro de gracia → se entra, avisando
no contestas + caducada + fuera de gracia  → se cierra, explicando
no contestas + nunca contestaste           → se entra, avisando
contestas «no autorizado»                  → se cierra con tu mensaje
```

**La penúltima fila es nueva del 04-oct** y faltaba en el contrato: una caja
recién instalada que alcanza la red de su ISP pero no la nube. Cerrar ahí
dejaría muerto ese despliegue desde el primer día. **La gracia son 14 días**
sobre tu ventana.

**La puerta cubre solo la sección de canales.** El VOD de Jellyfin no se toca:
bloquear el login dejaría a un ISP sin las películas que Katalog le sirve, y
convertiría un fallo tuyo en un cliente sin nada.

Consecuencia operativa que conviene decir en voz alta y poner en la
administración: **dar de baja a un ISP tarda lo que dure la ventana.** Si alguien
pulsa «desautorizar» esperando efecto inmediato, se va a llevar una sorpresa.

---

## 5. Qué hace la app con cada campo

| Campo | Qué hace la app |
|---|---|
| `authorized: false` | cierra la sección y **enseña tu `message` tal cual** |
| `until` ausente en respuesta autorizada | **descarta la respuesta entera** |
| `until` en el pasado | se trata como caducada |
| `site.channelsUrl` | **pisa** a la convención del puerto 8097 |
| `site.channelsUrl` ausente | se deriva por convención |
| `brand` | pisa a la marca que sirva el site |
| `brand` ausente | marca del site; si tampoco, la neutra |
| campo desconocido | se ignora en silencio |

### `until` es obligatorio, y por qué

Una autorización sin caducidad es **eterna**. Bastaría un fallo tuyo —un campo
que se olvida, un valor nulo— para dejar una caja autorizada para siempre sin
forma de retirarlo. Por eso la app prefiere descartar la respuesta entera.

### `message` lo lee un abonado en su sala

No el operador del registro. «Este servidor no está dado de alta. Contacta a tu
proveedor» sirve; «site_not_found» o «403» no. Sin `message`, la app pone un
texto genérico, que es peor: el abonado llama a soporte a preguntar qué hizo mal.

**Denegar no puede parecer que la app está rota.**

### `channelsUrl`: valídalo al guardarlo

Es tu oportunidad de cazar la errata. Si apuntas mal un site, el síntoma no
aparece aquí: aparece en la sala de un abonado, semanas después, como una
sección sin canales. Comprueba al guardar que responde y que parece un
`config.json`.

---

## 5.bis El selector de proveedor, y cómo se comporta la app

**Añadido el 30-oct**, con `POST /v1/proveedor` (`REGISTRY_SCHEMA.md` §5.bis).

La pantalla de alta de la app ya no pide sólo una dirección. Pregunta por tres
vías, en este orden, y **la tercera no se esconde nunca**:

| | cuándo | lo que haces tú |
|---|---|---|
| 1. por IP | al abrirse la pantalla, sin código | mirar la IP de origen y devolver ese proveedor o `null` |
| 2. por código | si no hubo coincidencia | resolver el código, y **429** si cortas por límite |
| 3. a mano | siempre disponible | nada: no pasa por ti |

**Lo que la app hace con cada respuesta**, y conviene que lo sepas porque
determina qué ve el abonado:

| respuesta | pantalla |
|---|---|
| `proveedor` con los tres campos | «¿Eres cliente de RedTV?» y un botón que conecta |
| `proveedor: null` | «No reconocimos tu red», y pide el código |
| **cuerpo ilegible, error HTTP o nada** | «No pudimos consultar», y pide el código **sin decir que el proveedor no existe** |
| `429` | «Demasiados intentos seguidos», que no es lo mismo que un código malo |

**Las dos últimas filas son la parte que más fácil se rompe desde tu lado.** Si
devuelves `{"proveedor": null}` cuando lo que pasa es que tu base no está
disponible, le estás diciendo a un abonado que su ISP no existe, y lo mandas a
buscar un código a alguien que no sabe de qué le habla. Un fallo tuyo se
contesta con **503**, igual que en `/v1/resolve`.

**`serverUrl` es el campo que se le mete a la caja.** La app lo pone tal cual
en el campo de la dirección y lo envía por el mismo camino que si el abonado lo
hubiera escrito: el selector produce una dirección, no un camino de alta nuevo.
Una errata en ese campo no la ve nadie hasta que una caja no encuentra su
servidor, que son semanas y una llamada.

**Lo que la app no manda aquí:** ni `device` ni `diagnostico`. En este punto no
hay site al que apuntarlos.

---

## 5.ter Un site con sus servicios en direcciones distintas

**Añadido el 31-oct** (`REGISTRY_SCHEMA.md` §5.ter, que es el contrato; esto es
lo que tienes que hacer tú).

Cada ISP puede tener su Jellyfin en una máquina y su servicio de canales en
otra. La app lo soporta sin cambios, porque `channelsUrl` siempre fue una URL
completa y no un sufijo. Pero hay **dos cosas que el registro tiene que
garantizar** y que hoy no comprueba.

### 1. `channelsUrl` obligatorio en los sites repartidos

Si el servicio de canales **no** está en el host del Jellyfin del site,
`channelsUrl` deja de ser opcional. Sin él la app deriva por convención —el
host del Jellyfin, puerto 8097— y eso apunta a una máquina que no sirve
canales. El abonado entra y la sección se queda con la caché, o vacía.

El registro no puede saber qué hay detrás de cada dirección, así que esto no es
una validación: es una condición de alta que **el panel tiene que hacer
visible**.

### 2. El host de `servidor_url` tiene que ser alias del site

La app usa `proveedor.serverUrl` para dar de alta el servidor, y después
pregunta `/v1/resolve` **con el host de esa misma dirección**. Si ese host no
es alias del site, deniegas tu propio alta.

El síntoma, y por eso insisto: **el abonado entra, el VOD funciona y TV en vivo
le dice que su servidor no está dado de alta.** Parece una baja de contrato, no
una errata, y se descubre días después en su sala.

Lo que recomiendo, y es lo que el panel ya hace con `channels_url` —comprobarlo
y guardar el resultado—:

- al guardar `servidor_url`, **avisar** si su host normalizado no está entre los
  alias del site. Aviso y no error: al crear un site, los alias se añaden
  después, así que un rechazo duro rompería el orden normal de trabajo;
- recalcular ese aviso **también al añadir o quitar un alias**, que es el otro
  lado por donde se descuadra;
- usar la **misma normalización** de §2 para comparar. Comparar cadenas crudas
  daría por distinto `TV.REDTV.MX:8096` de `tv.redtv.mx`.

### 2.bis Dos direcciones del mismo Jellyfin, y tú eliges cuál mandas

**Añadido el 31-oct, y ya está implementado en el autorizador.** Guarda dos
direcciones por site y manda una según cómo acertaste:

- **acertaste por IP** → la caja está **dentro** de la red de ese ISP, porque
  eso es lo que significa que su IP de origen cuadre con sus rangos. Mándale la
  dirección **de LAN**;
- **acertaste por código** → puede estar en cualquier parte. Mándale la
  **pública**.

La app recibe un solo `serverUrl` y no sabe que había dos. No necesita saberlo,
y por eso esto no costó una versión de la APK.

**Si mandas la pública a una caja interna**, sólo funciona cuando ese ISP tiene
hairpin NAT o DNS de horizonte partido. Cuando no: «no se pudo conectar» en la
primera pantalla, en todas sus cajas, con todo bien dado de alta. Es el fallo
más caro de los que puede causar el registro, y el que menos se parece a un
fallo del registro.

**Y la dirección de LAN se escribe con un nombre**, no con una IP privada:
`http://tv.redtv.lan:8096`. Tiene que ser alias del site —la caja preguntará
`resolve` con ese host— y los alias son únicos en todo el registro, así que con
`192.168.1.10` el segundo ISP que lo intente no se puede dar de alta.

**Un site sólo con dirección de LAN no se ofrece por código.** Es deliberado:
mandar la dirección interna de un ISP a quien está fuera lo lleva a una máquina
que en su red no existe.

### 3. Lo que las tres direcciones tienen en común

Las resuelve **la caja del abonado**. Una dirección buena desde el site y mala
desde la caja —`localhost`, una IP de otra LAN, un nombre que solo resuelve
dentro— pasa todas tus validaciones y falla en el único sitio que cuenta. Vale
para `channelsUrl`, para `servidor_url` y para el `epg.url` que el servicio de
canales declara en su propio documento.

### 4. El panel de abonados no entra aquí

La app **nunca** consulta el panel de activación: lo usa el operador para
aprobar el código que el abonado le dicta. Su dirección no va en el registro y
no hace falta que vaya.

---

## 5.quater La marca v2: más ranuras, y lo que la app hace con ellas

**Añadido el 21-dic con la fase 3 de perfiles.** `brand` creció
(`REGISTRY_SCHEMA.md` §3). **Las tres ranuras de siempre siguen valiendo tal
cual**: si mandáis sólo `displayName`, `accent` y `logoUrl`, nada cambia.

### Lo que la app hace con cada ranura nueva

| ranura | qué hace la app | si la mandáis mal |
|---|---|---|
| `fondo` | pinta la sección con ese fondo | uno que no conoce → **el neutro**, y lo registra |
| `accent2` | detalles pequeños | no llega a 3:1 → **se descarta solo**, el resto de la marca se queda |
| `logoAperturaUrl` | la apertura al arrancar | pasa de 1280×720 o 512 KB → **se descarta**, la apertura cae al nombre |
| `simboloAperturaUrl` | el símbolo solo, para los efectos que lo mueven aparte | **opcional**: sin él el efecto se aplica al logo entero |
| `nombreAperturaUrl` | el nombre solo, para lo mismo | **opcional**, igual |

**Trece efectos desde el 28-dic**, no cinco: a `ninguna`, `aparecer`,
`acercar`, `deslizar` y `pulso` se añaden `destello`, `rebote`, `cortina`,
`impacto`, `particulas`, `orbita`, `neon` y `moneda`. Los tiempos exactos de
cada uno están en `REGISTRY_SCHEMA.md` §3; el color siempre es el `accent` de
esa marca.

**Y un `animacion` que una APK vieja no conozca ya no se ignora: se funde.**
Cae a `aparecer`, que es lo más parecido a lo que pedisteis. Lo que no mandéis
sigue siendo `ninguna`.

**Ojo con una cosa que cambia lo que ve el abonado:** con el ISP reconocido, el
logo de Palomera **ya no sale primero**. Sale el vuestro, y Palomera queda en
una firma pequeña debajo. Si no os reconocemos, sale Palomera —desde el 29-dic
animada con `destello` y **sin esa firma**, porque bajo nuestro propio logo
diría dos veces lo mismo—.

**Y desde el 29-dic esto os pide una cosa más, que es la que de verdad puede
morderos:** si vuestros sites se resuelven **por código** y no por IP, mandad
el `brand` con los campos de apertura **también en la respuesta al código**.
Hasta ese día la app sólo guardaba las piezas de apertura de la consulta por
IP, así que un site con la marca perfectamente configurada tenía a todos sus
abonados viendo Palomera en cada arranque. La app ya guarda por los dos
caminos; lo que falta es que la respuesta las traiga.

Si no las trae no se rompe nada: se ve la apertura de Palomera, igual que
antes.
| `animacion` | la anima | una que no conoce → **`ninguna`** |
| `soporte` | teléfono en las pantallas de suspensión y sin conexión | se recorta en silencio si no cabe |

**Nada de esto tira la marca entera.** Una ranura mala cae a su valor neutro y
se registra; las demás siguen pintando. Es la misma regla que ya rige para
`accent`.

### Dos catálogos cerrados, y por qué os conviene

`fondo` y `animacion` **no son valores libres**: son nombres de un catálogo que
la app ya trae (`REGISTRY_SCHEMA.md` §3). No es burocracia nuestra —es
`CLAUDE.md` regla 13— pero además os ahorra el problema: **un vídeo o una
animación libre por ISP se descarga en el arranque**, y en un Roku Express o una
Samsung vieja eso traba justo el momento más visible de la app. Las del catálogo
las programa cada app una vez, con vuestro logo y vuestros colores, y no pesan
nada.

Si un ISP pide una apertura que el catálogo no tiene, **pedidla** (§9): es un
nombre nuevo en una lista, no un formato nuevo.

### Nombres con hash, o las cajas enseñarán el logo viejo durante días

**La app cachea los archivos de marca por URL y no invalida.** Reemplazar
`redtv.png` conservando el nombre deja a las cajas con el anterior hasta que su
caché caduque. Servid `redtv-abc123.png`, como ya hacéis con el logo de hoy.

Y por eso `brand.version`: la app pregunta en segundo plano si la marca cambió y
**se guarda lo nuevo para el arranque siguiente**, no para el actual.

### La marca se guarda, y eso cambia qué veis vosotros

La app enseña la apertura **con la marca guardada de la última vez, sin esperar
a la red**. Consecuencias para quien opera el registro:

- **un cambio de marca no se ve en el arranque en el que lo mandáis**, sino en
  el siguiente. No es un fallo: es lo que evita que una caja sin red arranque
  genérica;
- **la marca se guarda por host**, igual que la autorización. Una caja que
  cambia de site no hereda la marca del anterior;
- **en la primera instalación la app os pregunta por la IP.** Esto cambió el
  28-dic, y antes aquí decía que un abonado nuevo no podía ver su marca en el
  primer arranque. Sí puede: mientras se ve el logo de Palomera, la app llama a
  `POST /v1/proveedor` **sin código** —se resuelve por la IP de origen, §5.bis—
  y, si la respuesta trae `brand.logoAperturaUrl`, baja el PNG y lo enseña en
  ese mismo arranque.

  **Lo que eso os pide a vosotros es una cosa sola: que el `brand` de
  `/v1/proveedor` lleve también los campos de apertura.** Ya era un campo
  opcional de esa respuesta y sigue siéndolo; lo que se añade es que puede traer
  `logoAperturaUrl` y `animacion`, exactamente con los mismos límites y el mismo
  catálogo que en la autorización.

  **Y hay un plazo corto, de 1,2 s.** No es un tope de cortesía: es lo que separa
  «la marca aparece desde el primer día» de «la app tarda más en abrir en todas
  las cajas». Si no contestáis dentro, el abonado ve sólo Palomera, el PNG se
  guarda igual y la marca sale en el siguiente arranque. Un registro lento no
  rompe nada; sólo retrasa la marca un encendido.

  **Y contad con que ese encendido perdido es el caso normal, no el raro.**
  Medido el 28-dic en una caja de verdad contra el registro de producción, la
  respuesta llegó a los **3,1 s** desde que arranca la app —tres arranques en
  frío, una sola caja—, muy por encima del plazo. El registro no es el lento:
  contestó en 1,05 s medido por separado. Lo que no cabe es todo junto dentro
  del arranque. Así que **en la primera instalación se verá Palomera**, y
  vuestra marca a partir del segundo arranque. Si eso os importa, lo que lo
  arregla no es contestar más rápido.

---

## 6. Lo que la APK no va a hacer

- **No reintenta.** Un fallo es un fallo hasta la próxima vez que alguien entre
  a la sección.
- **No sigue pidiendo mientras la autorización esté viva.** No esperes un
  latido ni poder empujar cambios: lo que digas vale hasta que caduque.
- **No ejecuta nada que venga de ti.** Ni código, ni plantillas, ni estilos.
- **No manda datos de abonado.** `installId` es opaco y por instalación.
- **No verifica firmas** (todavía). Hoy basta HTTPS. Haría falta el día que la
  autorización viaje dentro del `config.json` del site, para cajas sin internet.
- **No pide la lista de proveedores, porque no existe.** Si alguna vez te
  parece buena idea añadir un `GET /v1/proveedores` para que la app enseñe un
  desplegable: no. Esa lista es la cartera de clientes y un inventario de
  servidores Jellyfin, y la app es pública (`REGISTRY_SCHEMA.md` §5.bis).

---

## 7. La dirección del registro va compilada en la APK

La app tiene que saber a quién preguntar antes de preguntar nada, así que **tu
dirección no puede venir de ti**. Va en el APK.

**Cambiarla después del primer despliegue exige una versión nueva para todos los
ISPs a la vez.** Elige el dominio antes de salir a producción, y uno que no te
ate a un proveedor concreto.

---

## 8. Cómo se prueba contra una caja

**Ya se puede apuntar la app a un registro de pruebas.** Se empuja el archivo
de preferencias con `adb`, igual que el override del `config.json`:

```bash
D="$PALOMERA_CAJA"
cat > /tmp/livetv.dev.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="registryUrlOverride">http://TU_IP:8098</string>
</map>
XML
adb -s $D shell am force-stop mx.kataliziador.palomera.debug
adb -s $D push /tmp/livetv.dev.xml /data/local/tmp/d.xml
adb -s $D shell run-as mx.kataliziador.palomera.debug sh -c \
  "'cat /data/local/tmp/d.xml > /data/data/mx.kataliziador.palomera.debug/shared_prefs/livetv.dev.xml'"
```

La app compone `/v1/resolve` sobre lo que pongas ahí. Una caja apuntada a un
registro de pruebas **lo anuncia en pantalla** (`degradación: registro=manual`),
porque una caja con ese estado pegado y olvidada ya costó dos conclusiones
falsas en este proyecto.

**Y hay que saber esto para probar:** mientras la autorización guardada siga
viva, la app **no vuelve a preguntar**, así que apuntarla a otro registro no
hace nada. En el menú de diagnóstico hay «Olvidar la autorización guardada»,
que la tira y obliga a preguntar de nuevo. Sirve también en operación: un
técnico que acaba de dar de alta un site no tiene por qué esperar semanas.

### El veredicto está en el log

```bash
adb -s $D logcat -v time | grep -i livetv
```

| Línea | Qué significa |
|---|---|
| `registro.respuesta host=… autorizado=… hasta=… channelsUrl=… marca=…` | **te contestó y se entendió** |
| `registro.acceso host=… resultado=permitido motivo=…` | la decisión que se tomó |
| `registro.vigente host=… hasta=…` | **no te preguntó**: la guardada sigue viva |
| `registro.sinRespuesta host=… motivo=…` | no se pudo hablar contigo |
| `registro.fechaIlegible` / `registro.channelsUrlIlegible` | algo de tu respuesta no sirvió |
| `catalogo.destino … procedencia=registro` | **tu `channelsUrl` ganó** a la convención |
| `catalogo.listo … marcaOrigen=registro` | tu marca ganó a la del site |

Medido contra el registro de producción el 2026-10-04 desde la caja de pruebas:
las tres primeras salen como deben, y el TLS de `authjelly.satmx.net` funciona
en Android 11 sin tocar nada.

Lo que se puede copiar como pruebas tuyas:

| Qué | Dónde |
|---|---|
| Normalización del host | `ServiceUrl.hostDeServidor` + 6 casos en `ServiceUrlTest` |
| Interpretación de tu respuesta | `RegistryParser` + 11 casos en `RegistryParserTest` |
| La escalera de degradación entera | `DecisorDeAcceso` + 9 casos en `DecisorDeAccesoTest` |

Los dos últimos son la especificación ejecutable de lo que esta página
describe. Si quieres saber qué hace la app con una respuesta tuya concreta,
ese es el sitio donde mirarlo sin preguntarme.

### Desde el 05-oct recibes el inventario de la caja y su diagnóstico

Dos campos nuevos en la petición, compatibles hacia atrás: ignóralos y todo
sigue igual.

**`device.decoders`** es la lista de decoders de vídeo, `nombre|mime|hw o sw`.
Existe porque la caja mayoritaria del cliente solo se instala desde la ficha de
Play: la primera vez que sepamos qué trae será cuando una te lo cuente. **Si
guardas una fila por modelo, con eso se alimenta la tabla de
`deviceOverrides`** que el generador del `config.json` reparte a todos los
sites.

**`diagnostico`** es cómo se ha reproducido esa caja, acumulado desde la
instalación: sesiones, cuántas dieron imagen, ms al primer fotograma,
rebuffers, si el tunneled hizo falta rescatarlo, y los fallos por causa y por
canal.

**Y desde el 11-oct trae `audioSinNormalizar`**, con claves `canal:códec` y
cuántas sesiones cada una. **Es el campo que más te conviene mirar**, porque
delata un fallo de despliegue que nadie puede ver de otra forma: el audio se
normaliza a AAC en el Flussonic de cada site, y un canal que se quedó sin
normalizar **se oye perfecto en una caja buena** —decodifica MP2 y AC-3 por
hardware— y es silencio en una barata. Si ves `canal207:mp2` subiendo en un
site, ese canal hay que renormalizarlo, y te has enterado sin que llame nadie.
Llevaba desde entonces en el código sin estar en el contrato; se corrigió el
15-oct.

**No se vacía al enviarlo.** Recibes el total cada vez y la diferencia la
calculas tú. Es deliberado: vaciar en la caja significaría perder lo acumulado
cada vez que un envío falla, justo en las cajas con mala conexión, que son las
que más interesa medir.

**Y no es un historial de visionado, por construcción.** Solo se cuentan los
canales que **fallaron**, sin marcas de tiempo, sin orden y sin duraciones
individuales. Es la capa de diagnóstico técnico de `CLAUDE.md` §8, no la de
datos de abonado, y conviene que al guardarlo no lo conviertas en la otra.

### Las cajas viejas ya validan tu certificado

**Hecho el 05-oct y medido en un emulador de Android TV API 22.** La app
empaqueta ISRG Root X1, X2, Root YR e YE y las usa **solo** para hablar
contigo, nunca para el resto de su tráfico.

Antes, en esa caja: `CertPathValidatorException: Trust anchor for certification
path not found`, y la sección entraba por la escalera de degradación sin saber
nada de ti. Ahora: `registro.respuesta autorizado=true`.

**Lo que esto te permite:** cambiar de autoridad de certificados algún día sin
dejar fuera a nadie, porque la app acepta por el almacén del sistema **o** por
las raíces que lleva. Lo que **no** te permite es servir un certificado que no
encadene a una raíz pública: un autofirmado se sigue rechazando, y hay una
prueba que lo comprueba con tu propio nombre de dominio.

**Lo que sigue roto en esas cajas, y es cosmético:** el `logoUrl` de tu
respuesta **no carga** por debajo de Android 7.1.1, porque lo pide otro cliente
HTTP. La marca cae al `displayName`, que es su respaldo. Si te importa que el
logo se vea en cajas viejas, la salida más barata es servirlo desde el site por
HTTP, no desde el registro.

---

Falta por ver en pantalla la pantalla de denegación; su lógica está cubierta
por las pruebas, pero nadie la ha mirado en una tele todavía.

---

## 9. Si el contrato se te queda corto

No lo amplíes por tu cuenta: la app ignoraría el campo nuevo. Pídelo en el
proyecto de la APK con el caso de uso concreto.

Y antes de pedirlo, comprueba que no choca con la regla 6 de tu propio
`CLAUDE.md`: **nada más puede depender de este servicio.** Toda su virtud es que
puede estar caído sin que se note.
