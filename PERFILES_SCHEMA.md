# PERFILES_SCHEMA.md

**Contrato entre el panel de abonados de cada site y las apps, para perfiles.**

Este documento es la frontera entre desarrollos separados. El **panel de
abonados produce** y manda; las apps consumen y obedecen. Nada de lo que hay
aquí se codifica en una app (`CLAUDE.md` regla 12).

Lo escriben cuatro clientes a la vez —Android TV, la app de teléfono, Roku y
Samsung/LG—, así que lo que aquí se decida distinto en cada uno es un fallo del
contrato, no de la app.

Documentos hermanos: `CONFIG_SCHEMA.md` (la lista de canales, y el campo
`audiencia` que este documento necesita), `REGISTRY_SCHEMA.md` (la marca del
ISP), `CLAUDE.md` §6 (quién es dueño de qué) y §8 (la marca).

**Versión de este contrato: `1`.** Las versiones viejas siguen sirviéndose: ver
§10.

---

## 0. Cómo leer este documento

Cada campo lleva su estado, con el mismo significado que en `CONFIG_SCHEMA.md`:

| Marca | Significado |
|---|---|
| **implementado** | alguna app lo lee **y lo usa** hoy |
| **interpretado** | el cliente lo lee, pero nada lo consume todavía |
| **acordado** | decidido, aún no está en ningún cliente |

**Hoy, el 2026-12-21, todo este documento está en «acordado».** Ninguna app
tiene perfiles. Se escribe primero el contrato porque son cinco proyectos que
tienen que coincidir, y descubrir en la fase 7 que cada uno entendió otra cosa
cuesta cuatro veces más.

### De dónde sale cada afirmación

Este documento **no mide nada por sí mismo**. Lo que afirma viene de tres
sitios, y conviene saber de cuál:

| origen | qué aporta |
|---|---|
| **medido por la sesión del panel**, 20 y 21-dic | que QuickConnect acepta `userId`, que un cambio de política se aplica al momento, que quitar una biblioteca da 401, que dos perfiles con el mismo `DeviceId` se expulsan juntos, que un contrato suspendido todavía deja activar una caja, y la carga por número de usuarios |
| **leído del código** de Jellyfin y del panel | cómo cierra sesiones por `DeviceId`, y qué contesta el 8095 con y sin cabecera (`CONFIG_SCHEMA.md` §1) |
| **decidido** por Edgar el 20 y el 21-dic | los topes, los tiempos y qué va por plan |

Lo que **no** está medido se dice en su sitio. En particular: **nada de esto se
ha probado en una tele**, y el número de intentos, los 15 minutos de bloqueo y
las 2 horas de desbloqueo son decisiones, no mediciones.

---

## 1. Qué es un perfil

**Un perfil es una cuenta de Jellyfin dentro del contrato del abonado.** No es
un perfil simulado dentro de una cuenta: Jellyfin no tiene subperfiles, y
fingirlos obligaría a rehacer avances, «Continuar viendo», favoritos y control
parental en las cuatro apps, con una segunda base de avances en el panel.

De ahí salen gratis, porque ya son de Jellyfin:

- avances y «Continuar viendo» separados de verdad;
- favoritos de VOD y «Siguiente episodio» por perfil;
- control parental con la política del propio Jellyfin, que el servidor aplica
  —no la pantalla de la app.

### El panel es la única fuente de verdad

El perfil **vive en el panel**. El usuario de Jellyfin es una **copia** que el
panel crea y corrige: nombre visible, avatar, orden, si es principal, si es
infantil, su PIN y su estado.

Una tarea de conciliación del panel revisa cada cierto tiempo que cada perfil
tenga su usuario, su política, su imagen y su estado de suspensión, y repara lo
que falte. Las apps **nunca** crean usuarios de Jellyfin.

### El panel no está en el camino de la reproducción

**Si el panel se cae, el perfil activo sigue viendo**: VOD y canales funcionan
con el token de Jellyfin que la app ya tiene. Lo único que falla es cambiar de
perfil, el PIN y el desbloqueo de adultos, y eso se dice en pantalla con un
aviso, no con una pantalla de error.

Es la misma regla que `CLAUDE.md` §6 fija para el registro: que un servicio
nuestro falle no puede apagarle la televisión a un abonado que está al día.

### Cuántos perfiles

**Hasta 5 por contrato**, y el número lo fija el plan — no está compilado en
ninguna app. El panel lo publica en `maxPerfiles` (§3) y las apps lo obedecen:
una app que traiga su propio tope se equivocará el día que se venda un plan de
3 o de 8.

**El límite de teles es otra cosa y va aparte** (§5). Un contrato de 5 perfiles
con un plan de 2 teles son 5 perfiles y 2 teles, no 10 sesiones.

El usuario de Jellyfin **se crea cuando alguien crea el perfil**, no al dar de
alta el contrato. Un site de 500 contratos llega como mucho a 2 500 usuarios, y
en la práctica a bastante menos.

---

## 2. Dónde vive, y qué cambia con él

```
config.json      http://<host>:8097/config.json        ← solo lectura, como hoy
perfiles         http://<host>:8097/v1/perfiles        ← lectura y escritura
```

**El mismo servicio y el mismo puerto que la lista de canales**
(`LiveTuning.CHANNEL_SERVICE_PORT`, hoy 8097; el panel lo sirve internamente en
su 8095). La app no necesita una dirección nueva ni el abonado tiene que
escribir nada: sale del mismo sitio que ya resolvió para los canales
(`CLAUDE.md` §6).

**Y es un cambio de naturaleza que hay que decir:** hasta hoy ese servicio era
**de solo lectura**. Con perfiles pasa a recibir escrituras —crear un perfil,
cambiar un PIN, desbloquear adultos—, así que:

- **solo acepta tokens válidos del mismo contrato.** El token viaja en la
  cabecera `Authorization` de Jellyfin, igual que para el `config.json`
  (`CONFIG_SCHEMA.md` §1), y el panel comprueba contra su Jellyfin a quién
  pertenece;
- **nunca devuelve nombres de usuario de Jellyfin ni contraseñas.** Un perfil se
  identifica por su `id`, y el nombre que viaja es el **visible**, el que el
  abonado escribió;
- **limita los intentos de PIN** (§6), porque un PIN de cuatro cifras sin
  límite no es un PIN.

Todas las rutas de este documento cuelgan de `/v1/`, que es la versión del
contrato (§10).

---

## 3. Listar los perfiles: `GET /v1/perfiles`

Es la primera llamada de cualquier app que vaya a enseñar «¿Quién está viendo?».

```json
{
  "version": 1,
  "contrato": "c_8f21",
  "maxPerfiles": 5,
  "maxTeles": 2,
  "telesEnUso": 1,
  "adultosIncluidos": true,
  "tienePinAdultos": true,
  "perfiles": [
    {
      "id": "p_1",
      "nombre": "Edgar",
      "avatar": "zorro",
      "avatarUrl": "http://10.0.0.5:8096/Users/4a1.../Images/Primary",
      "orden": 0,
      "principal": true,
      "infantil": false,
      "tienePin": false,
      "adultos": "oculto"
    },
    {
      "id": "p_2",
      "nombre": "Sofía",
      "avatar": "nutria",
      "orden": 1,
      "principal": false,
      "infantil": true,
      "tienePin": false,
      "adultos": "oculto"
    }
  ]
}
```

| Campo | Tipo | Obligatorio | Si falta |
|---|---|---|---|
| `version` | entero | **sí** | la respuesta se descarta entera |
| `contrato` | texto | **sí** | se descarta |
| `maxPerfiles` | entero | no | **1**: sin tope conocido no se ofrece crear |
| `maxTeles` | entero | no | no se enseña el contador de teles |
| `telesEnUso` | entero | no | no se enseña el contador |
| `adultosIncluidos` | booleano | no | **`false`**: la sección de adultos no existe |
| `tienePinAdultos` | booleano | no | **`false`**: se ofrece *poner* PIN, no cambiarlo |
| `perfiles` | lista | **sí**, con al menos uno | se descarta |

Y por perfil:

| Campo | Tipo | Obligatorio | Si falta |
|---|---|---|---|
| `id` | texto | **sí** | **el perfil se descarta** |
| `nombre` | texto | **sí** | **el perfil se descarta** |
| `avatar` | texto | no | **se ignora** desde el 22-dic (§13): la imagen es la inicial |
| `avatarUrl` | texto | no | **se ignora** desde el 22-dic (§13) |
| `orden` | entero | no | ordena por nombre |
| `principal` | booleano | no | `false` |
| `infantil` | booleano | no | `false` |
| `tienePin` | booleano | no | `false` |
| `adultos` | `oculto` \| `conPin` \| `visible` | no | `oculto` |

**Un perfil mal formado se descarta solo, no tira la lista.** Es la misma regla
que para los canales (`CONFIG_SCHEMA.md` §4): perder un perfil por una errata
sería malo, perder la televisión entera es peor.

### Un **404 a esta llamada** quiere decir «este site no tiene perfiles»

**No es el 404 de §9**, y confundirlos cuesta un bucle infinito. Son dos cosas
con el mismo código y remedios opuestos:

| dónde | qué significa | qué hace la app |
|---|---|---|
| `GET /v1/perfiles` (**aquí**) | el site no sirve perfiles | **entrar como hoy**, sin pantalla de perfiles, y no volver a preguntar en esta sesión |
| `GET`/`POST` de **un** perfil (§9) | ese perfil no existe en este contrato | volver a pedir **esta** lista y enseñarla otra vez |

Si una app aplica aquí la regla de §9, pide la lista, recibe 404, vuelve a pedir
la lista, recibe 404 — y así para siempre. **Medido el 21-dic** contra el
servicio de canales de un site sin panel de perfiles: el 8097 contesta **404** a
`/v1/perfiles`, que es lo que va a contestar **todo site que no haya desplegado
el panel todavía** — o sea la mayoría, durante meses.

Esto no es una excepción: es el caso **normal** mientras los sites se van
actualizando, y es el mismo principio que §10 ya fija para las versiones viejas
—una app nueva convive con servidores viejos—. Un site sin perfiles tiene que
comportarse como el día antes de que existieran.

**Vale igual para un `204`, para un `perfiles` vacío y para una respuesta que no
se puede leer:** todos significan «no hay perfiles que enseñar», se registran, y
la app entra como hoy. Lo que **no** se hace nunca es dejar al abonado delante
de una pantalla de perfiles vacía ni retenerlo reintentando.

**Un 401 o un 403 sí son otra cosa** y siguen mandando lo que dice §9: el token
no vale o el contrato está suspendido, y eso cierra la sesión. La diferencia es
que esos dos hablan del **abonado**, y el 404 de aquí habla del **site**.

**Los valores por defecto son todos los restrictivos.** Si el panel no dice
`adultosIncluidos`, no hay adultos; si no dice `maxPerfiles`, no se puede crear
nada. Un campo ausente nunca abre una puerta.

### `tienePinAdultos`: si ya hay PIN puesto

**Añadido el 22-dic**, y lo pidió el panel de oficina al implementar §7.bis.
Dice si el contrato **ya tiene** PIN de adultos, no cuál es.

Hace falta porque sin él la app no puede dibujar bien la pantalla: poner un PIN
por primera vez **no** pide el actual y cambiarlo **sí** (§7.bis), así que la app
tiene que saber en cuál de los dos casos está **antes** de pedir nada. Sin este
campo sólo le quedaba intentarlo y leer el error, que es pedirle al abonado que
teclee un PIN para descubrir que no hacía falta.

**Va en la raíz y no por perfil, por lo mismo que `adultosIncluidos`**: el PIN de
adultos es **uno por contrato**, no uno por persona. Ponerlo dentro de cada perfil
habría sugerido que cada uno tiene el suyo, y la primera app que lo leyera así
habría construido una pantalla que el panel no puede sostener.

**No dice cuál es el PIN, y no debe.** Un booleano no se puede probar; un hash sí.

### Por qué `adultosIncluidos` va aquí y no por perfil

Lo decide el **plan o el contrato**, no el abonado: es lo que el ISP vendió. Si
está en `false`, esa biblioteca **nunca** se habilita para ningún perfil del
contrato y la opción no aparece en ninguna pantalla de ninguna app.

**Va por plan**, y así lo escribe el panel. Eso significa que el ISP lo vende
con el paquete, no abonado por abonado: todos los contratos de un plan con
adultos lo tienen, y ninguno de un plan sin adultos.

**Confirmado por Edgar el 21-dic**, preguntado directamente. Llevaba tres
relatos de otras sesiones y ninguna palabra suya, así que estuvo escrito con esa
procedencia a la vista hasta que la dio. Queda anotado porque el campo es el
mismo en los dos casos —un booleano por contrato (§3)— y lo único que
distinguiría «por plan» de «por contrato» es dónde lo edita el operador: leído
dentro de un año, nada en el esquema diría cuál se decidió.

---

## 4. Entrar a otro perfil: `POST /v1/perfiles/entrar`

**Sin teclear un código y sin que viaje ninguna contraseña.** La app pide a
Jellyfin un código de Quick Connect, **no lo enseña**, y le pide al panel que lo
autorice para el perfil elegido.

```json
{
  "secret": "<el secreto de QuickConnect/Initiate>",
  "perfil": "p_2",
  "pin": "1234",
  "deviceId": "<el DeviceId que la app usará para ese perfil>",
  "caja": "<identificador de esta caja>"
}
```

| Campo | Obligatorio | Para qué |
|---|---|---|
| `secret` | **sí** | lo que el panel autoriza contra Jellyfin |
| `perfil` | **sí** | a cuál se entra |
| `pin` | solo si el perfil `tienePin` | se valida contra el hash del panel |
| `deviceId` | **sí** | el `DeviceId` con el que la app hablará como ese perfil (§5) |

**Y ese mismo `DeviceId` va en `QuickConnect/Initiate`, no sólo después.**
Jellyfin liga el token al `DeviceId` de la cabecera con la que se **recoge**, así
que iniciar con el id de la caja y recoger con el del perfil reproduce la
expulsión doble que se midió el 20-dic. Las tres llamadas —iniciar, preguntar y
recoger— van con el `DeviceId` del perfil al que se entra. **Lo encontró la
revisión de Roku del 21-dic**, y es el tipo de detalle que, sin escribirlo,
cada app resuelve distinto.
| `caja` | **sí** | con qué se cuentan las teles (§5) |

El panel, en este orden:

1. **comprueba que el token de quien pide y el perfil pedido son del mismo
   contrato.** Si no, **403** — y no dice cuál de las dos cosas falló;
2. **comprueba que el contrato no está suspendido.** Si lo está, **403**;
3. **valida el PIN**, con su límite de intentos (§6). Si está bloqueado, **423**;
4. **comprueba el límite de teles** contando cajas distintas (§5). Si se pasa,
   **409**;
5. **autoriza el código** para ese usuario (`POST /QuickConnect/Authorize`
   acepta `userId`, **medido el 20-dic por la sesión del panel**).

La app entonces recoge su token nuevo de Jellyfin y **cierra la sesión
anterior** (`POST /Sessions/Logout`) **antes** de olvidar el token viejo —
después ya no habría con qué autenticar la llamada.

**Si ese cierre falla, se sigue adelante igual.** Por red, o con un 401 porque el
token viejo ya venció: se registra y se entra al perfil nuevo. **No se reintenta
en bucle y nunca se retiene al abonado** — es la misma regla que ya rige en
Android TV desde el 09-nov (`LiberadorDeTele`): una caja que no deja cambiar de
perfil no la desbloquea nadie, y una sesión huérfana la limpia el panel en su
revisión (§5). Lo pidieron las revisiones de Roku y de Samsung del 21-dic.

### Por qué así, y no con una contraseña

Tres cosas se consiguen a la vez, y ninguna es decorativa:

- **no viajan contraseñas.** La app nunca tiene la de otro perfil, así que el
  PIN protege de verdad y no es solo una pantalla que se puede saltar;
- **la app solo guarda el token del perfil activo.** Quien saque el token de la
  caja no se lleva los demás perfiles;
- **una tele ocupa una sesión.** Esto es lo que hoy no pasa: cerrar sesión en
  Android TV y en Roku no liberaba la sesión en Jellyfin, y una caja acababa
  ocupando un hueco en cada perfil. Esa salida ya existe en Android TV desde el
  09-nov (`LiberadorDeTele`), y aquí se vuelve obligatoria para las cuatro.

### No se activan cajas en contratos suspendidos

**Medido el 20-dic por la sesión del panel**, y es el paso 2 de arriba: hasta
ese día el panel autorizaba el código sin mirar la suspensión, así que una caja
nueva de un contrato suspendido **entraba** y recibía el 403 después. El abonado
veía una activación que parecía funcionar y luego no funcionaba.

Vale igual para el alta de una caja y para entrar a un perfil.

---

## 5. Teles: se cuentan por caja, no por sesión

**El límite de teles es el punto delicado de todo este diseño**, y conviene
decir por qué: hoy vive en `MaxActiveSessions` de **cada usuario** de Jellyfin.
Con varios usuarios por contrato, 4 perfiles con 2 teles cada uno darían hasta 8
teles. Jellyfin no sabe contar por contrato, así que lo cuenta el panel.

### Un `DeviceId` propio por perfil

**Medido el 20-dic por la sesión del panel:** con dos perfiles compartiendo el
mismo `DeviceId`, «quitar tele» echa a los dos. Jellyfin cierra sesiones **por
`DeviceId`**, no por usuario.

Así que cada perfil usa **su propio `DeviceId`** en la misma caja, derivado de
forma estable para que sobreviva a los reinicios. En Android TV ya existe la
pieza que lo hace —`DispositivoDeSesion`, del 05-dic— y hace exactamente esto:
el id con el que se sacó el token es el id con el que se habla después.

### Y entonces las teles se cuentan por `caja`

Si los `DeviceId` son distintos por perfil, contarlos daría **5 teles para una
sola caja**. Por eso el campo `caja` de §4 existe: es el identificador del
aparato, uno por caja y común a todos sus perfiles.

#### Qué es `caja`, exactamente

**Un identificador opaco y estable por instalación.** Ni el número de serie, ni
el DUID en claro, ni nada que identifique el aparato fuera de este contrato.

Y lleva una consecuencia que hay que decir porque no se puede evitar: **al
reinstalar la app, `caja` cambia**. En Roku el identificador de canal cambia si
se reinstala o se restablece la caja, y en Samsung/LG es uno por instalación
guardado al azar. Así que una reinstalación **cuenta como tele nueva** y el
abonado chocaría contra el 409 por haber reinstalado.

**Por eso el panel libera solo las cajas que llevan 30 días sin conectarse.**
Sin esa limpieza, el límite de teles se degrada solo con el uso normal. Lo
encontraron las dos revisiones del 21-dic, cada una desde su plataforma, y el
plazo lo decidió Edgar ese mismo día: **30 días cubren unas vacaciones** sin
dejar lugares ocupados para siempre.

**Y el abonado no tiene que esperarlos:** puede liberar la tele él mismo desde
§9.bis, que es el camino rápido. El plazo es la red por debajo, para la caja que
se reinstaló, se vendió o se rompió y nadie va a quitar a mano.

| momento | qué cuenta el panel |
|---|---|
| al activar una caja | cajas distintas del contrato, no sesiones |
| al entrar a un perfil | lo mismo |
| en su revisión periódica | lo mismo, **y limpia las sesiones huérfanas** que dejó un cierre fallido (§4) |

**«Quitar tele» cierra las sesiones de esa caja en todos los perfiles**, que es
lo que el abonado cree que hace.

### Lo que esto concede, y hay que decirlo

El conteo lo hace el panel, **no Jellyfin**. Si el conteo falla o llega tarde,
un contrato puede ver más teles de las pagadas **durante un rato** en VOD. No es
un agujero de seguridad; es un límite comercial que se aplica con un poco de
retraso. Cerrarlo del todo exigiría que Jellyfin contase por contrato, y no
sabe.

---

## 6. PIN de perfil y PIN de adultos: son dos

Se confunden con facilidad y hacen cosas distintas:

| | PIN de perfil | PIN de adultos |
|---|---|---|
| ¿de quién? | de cada perfil, opcional | **uno por contrato**, lo pone el titular |
| ¿para qué? | entrar a ese perfil | abrir la biblioteca Adultos |
| ¿quién lo pone? | quien usa el perfil, o el titular | el titular |
| ¿dónde se guarda? | panel, como **hash** | panel, como **hash** |

### La forma del PIN: cuatro cifras, sólo números

**Lo fija el contrato y el panel rechaza cualquier otra cosa.** No es un detalle
de interfaz: cada app tiene que pintar su propio teclado numérico, porque **la
mayoría de los controles de Roku no tienen cifras** y en Tizen y webOS el
teclado del sistema tapa media pantalla y no se maneja con el mando.

Con una longitud fija de 4, el teclado de cada plataforma puede entrar solo al
cuarto dígito y manejarse con las flechas, y Roku puede usar su `PinPad`, que
necesita saber la longitud de antemano. Lo pidieron las dos revisiones del
21-dic, cada una con el mismo número.

**Los dos se guardan como hash y los dos los valida el panel**, nunca la app.
Una comprobación en la app es una pantalla que se salta apagando y encendiendo.

### Los PIN nacen en `0000`

**Decisión de Edgar del 26-dic.** Un perfil de adulto que se crea, el perfil
principal y el PIN de adultos **nacen con `0000`**, y ni el panel ni ninguna app
obligan a cambiarlo ni lo piden al entrar. Quien quiera otro lo cambia desde
«Ajustes → Control parental» o desde la pantalla de edición del perfil, con las
rutas de §7.bis.

**Qué cambia, en concreto:**

- `POST /v1/perfiles` **sin** `pin` crea el perfil de adulto con `0000`, no sin
  PIN. En la lista de §3 ese perfil sale con `tienePin: true`, porque lo tiene.
- el perfil principal y el PIN de adultos de un contrato nuevo salen igual.
- **el infantil no, nunca** (§8).

**Los PIN que ya existen no se tocan.** Esto es un valor de nacimiento, no una
migración: a un contrato en marcha no se le cambia el PIN que su titular puso, y
tampoco se le pone uno a quien hoy no tiene. Lo contrario dejaría fuera de su
propio perfil a gente que no ha pedido nada.

**Para qué sirve, y para qué no.** Un PIN que todo el mundo conoce no guarda un
secreto: lo que hace es que la regla del principal con PIN (§7.bis) se cumpla
sola, de modo que crear un perfil infantil no choque contra un 409 el primer día
y la puerta de la calle no se quede abierta por omisión. Como barrera frente a
alguien de la casa que sepa el valor por defecto, **no vale nada**, y así hay que
leerlo: el que la quiera, cambia el suyo. Queda escrito para que nadie lo
confunda con una protección.

**Por qué no se obliga a cambiarlo.** Obligar cuesta una pantalla en el camino de
toda alta, en cuatro apps, con mando a distancia; y el abonado que no entiende
por qué se la piden teclea `0000` otra vez o `1111`. La decisión es que la
protección de verdad la pide quien la quiere.

### Intentos y bloqueo

**Cinco intentos fallidos bloquean 15 minutos**, y durante el bloqueo la
respuesta es **423** con los segundos que faltan. Los dos números son
**decisiones de Edgar del 20-dic, no mediciones**: están puestos para que un PIN
de cuatro cifras no se pueda adivinar por fuerza bruta desde una tele, y para
que un abonado que se equivoca tres veces no se quede fuera media tarde.

El bloqueo es **por perfil y por contrato**, no por caja: si no, bastaría con
cambiar de aparato.

**Y en los cuatro primeros la respuesta es `422`, con los que quedan dentro:**

```json
{ "error": "pinIncorrecto", "intentosRestantes": 3 }
```

- **La cuenta la lleva el panel y la app no la calcula nunca.** No puede: el
  contador es por perfil y por contrato, así que una caja no sabe cuántas veces
  se ha fallado desde otra. Una app que lleve su propio contador enseñará un
  número falso en cuanto haya dos teles.
- **`intentosRestantes` es lo que falta para el bloqueo, y en un 422 siempre es
  1 o más.** El fallo que agota la cuenta no es un 422: es el **423** con su
  `Retry-After`. Un `0`, un negativo o un valor ilegible se tratan como si el
  campo **no viniera**.
- **Si no viene, la app dice «PIN incorrecto» y ya.** No se inventa el número,
  por lo mismo que en §3 un campo ausente nunca abre una puerta: aquí un número
  inventado es peor que ninguno, porque el abonado se fía de él y se queda
  bloqueado contándose dos intentos que no tenía.
- **El teclado se queda abierto**, al revés que en el 423. Es la diferencia que
  hace útil distinguirlos: con un 422 el abonado tiene que poder volver a
  intentarlo sin salir de la pantalla.
- **`Retry-After` no viaja en un 422.** No hay nada que esperar, y mandarlo
  invitaría a una app a tratarlo como un bloqueo.
- **Es el mismo código para los dos PIN**, el de perfil y el de adultos. Cuál
  era se sabe por el endpoint al que se llamó, no por el código.
- **Un `503` no gasta intento.** Si el panel no pudo decidir —no alcanza a su
  Jellyfin, por ejemplo— no ha comprobado ningún PIN, así que no puede haber
  fallado uno. Gastarlo acercaría al abonado a un bloqueo por una avería del
  site, que es justo lo que §9 evita contestando 503 y no 401.
- **Un acierto pone la cuenta a cero.**

**Y mientras dure, la app no vuelve a ofrecer el teclado.** Enseñarlo otra vez
invita a teclear algo que ya no se va a validar, y el abonado cree que falló él.
Los segundos que faltan llegan en la respuesta (§9), así que la pantalla puede
decir cuánto queda en vez de pedir otro intento.

### Quién lo restablece

**El ISP, desde el panel.** El abonado lo pide por el contacto de soporte de la
marca (`REGISTRY_SCHEMA.md` §3, ranura `soporte`), que existe en parte para
esto. Ninguna app puede restablecer un PIN: el que puede quitarlo sin saberlo no
es un PIN.

Cambiarlo, activarlo o quitarlo desde «Ajustes → Control parental» de cualquier
app **pide el actual**, y **la ruta que lo hace es `POST /v1/perfiles/adultos/pin`
(§7.bis)**.

**Esa ruta faltaba hasta el 22-dic**, y era una contradicción escrita: este
párrafo mandaba a las cuatro apps ofrecer un cambio de PIN para el que no había
con qué. Queda anotado en vez de corregido en silencio, porque alguna app pudo
haberlo leído y no haber encontrado dónde llamar.

---

## 7. Adultos: lo aplica Jellyfin, no la pantalla

Los títulos para adultos viven en una **biblioteca de Jellyfin aparte**, llamada
`Adultos`. Es el filtro más confiable que hay, porque no depende de que cada
título traiga bien su clasificación.

Tres estados por perfil, en `adultos` (§3):

| estado | qué ve el perfil |
|---|---|
| `oculto` | nada. **Es el valor por defecto** |
| `conPin` | la sección aparece y pide el PIN de adultos al entrar |
| `visible` | la sección aparece sin pedir nada |

**Un perfil infantil siempre está en `oculto`**, y el panel no acepta otra cosa.

### Desbloquear: `POST /v1/perfiles/adultos/desbloquear`

```json
{ "pin": "1234" }
```

El panel valida el PIN y **agrega la biblioteca `Adultos` a la política de
Jellyfin de ese perfil** durante **2 horas**. Se vuelve a bloquear:

- al vencer el plazo. **Es lo único que manda**: los otros tres son ayudas;
- al cambiar de perfil;
- **al cerrar la app, si la plataforma avisa.** En Tizen no hay aviso
  garantizado al pulsar Inicio o apagar la tele, así que esto es «si se puede» y
  no una garantía. Lo señaló la revisión de Samsung del 21-dic, y conviene que
  esté escrito: una app que no pueda cumplirlo no está incumpliendo el contrato;
- con el botón «Bloquear», que necesita su propia ruta:

```
POST /v1/perfiles/adultos/bloquear
```

Sin cuerpo. Vuelve a quitar la biblioteca de la política. **Faltaba**, y lo
encontró la revisión de Samsung: el contrato pedía un botón «Bloquear» y sólo
tenía ruta para desbloquear.

#### Al desbloquear, la app tiene que olvidar que la biblioteca estaba vedada

**Lo encontró la revisión de Samsung del 21-dic, mirando su propio código.**
Moonfin marca una carpeta como denegada cuando da 401 o 403 al listarla, y esa
marca **dura hasta el próximo inicio de sesión**. Así que tras un desbloqueo la
biblioteca `Adultos` seguiría escondida hasta cambiar de perfil o reiniciar — el
PIN correcto y nada que enseñar.

Así que: **al desbloquear, cada app limpia su propia caché de accesos
denegados** antes de recargar. Vale para las cuatro, porque las cuatro tienen
alguna forma de ese recuerdo.

#### Y qué ve el abonado cuando el desbloqueo vence con la sección abierta

**Vuelve al inicio con un aviso, no se queda en una pantalla vacía.** Lo pidió la
revisión de Roku, y es justo: a los 120 minutos Jellyfin deja de entregar esos
títulos, así que la pantalla que estaba abierta se queda sin contenido. Sin esta
regla, cada app elegiría entre una lista vacía, un error o un cierre de sesión.

**Un cambio de política se aplica al momento, medido el 20-dic** por la sesión
del panel. Y como lo aplica el servidor, **no hay fugas por otras pantallas**:
mientras está bloqueado, Jellyfin no entrega esos títulos en la búsqueda, ni en
«Continuar viendo», ni en recomendaciones. Ninguna app tiene que filtrar nada.

### Lo que se cede, a sabiendas

**Mientras un perfil está desbloqueado, ese mismo perfil en otra tele del
contrato también ve la sección.** La política de Jellyfin es por usuario, no por
sesión. La alternativa —filtrar solo en la app— quedó descartada el 20-dic:
obliga a tocar decenas de pantallas en cada una de las cuatro apps y el
contenido seguiría alcanzable por búsqueda, que es justo lo que no puede pasar.

### Y un desbloqueo que no se revierte

Si el panel se cae con un perfil desbloqueado, la biblioteca **queda abierta**
hasta que vuelva. Por eso la tarea que revierte tiene que **revisar al arrancar
los desbloqueos vencidos**, no solo esperar su temporizador.

---

## 7.bis Administrar perfiles desde la app

**Hasta el 22-dic este contrato no tenía con qué.** Definía seis rutas —listar,
entrar, los dos botones de adultos y las dos de teles— y **ninguna** para crear,
editar o borrar un perfil, ni para cambiar el PIN de adultos. No estaban
aparcadas en §11 ni excluidas en §12: faltaban. Así que «el abonado administra
sus perfiles desde la app» no se podía implementar en ninguna de las cuatro, y
los perfiles de prueba del contrato 2 los tuvo que crear el panel.

**Va en `7.bis` y no como sección nueva numerada a propósito**, igual que `9.bis`:
renumerar obligaría a corregir cada referencia cruzada en cuatro proyectos a la
vez, que es justo el coste que §10 existe para evitar.

### Procedencia

| qué | de dónde sale |
|---|---|
| que el abonado administre sus perfiles desde la app, y el operador desde el panel | **decisión de Edgar del 20-dic** |
| que el tope de perfiles salga del plan y lo haga cumplir el panel | igual que `adultosIncluidos` (§3), confirmado el 21-dic |
| **la forma de las cuatro rutas**: cuerpos, códigos y quién puede llamarlas | escritas el 22-dic y **aprobadas por Edgar ese mismo día**, revisadas una por una |
| que el perfil principal sólo se cambie desde el panel del ISP | **decisión de Edgar del 22-dic** |
| que borrar un perfil borre todo lo suyo | **decisión de Edgar del 22-dic** |
| que restablecer un PIN olvidado siga siendo sólo del ISP | **ya estaba** en §6 y no cambia |

Todo esto está en **«acordado»** en el sentido de §0: decidido, sin cliente
todavía. Panel-Abonados programa estas rutas primero; las cuatro apps van
detrás.

### Quién puede llamarlas

| perfil | qué puede administrar |
|---|---|
| **principal** | cualquier perfil del contrato, y el PIN de adultos |
| cualquier otro | **sólo su propio PIN de perfil** |
| **infantil** | **nada.** Ni perfiles ni PIN |

**Un perfil infantil no administra nada, y eso se defiende dos veces.** La app no
le enseña la opción —sabe que es `infantil` por §3—, y el panel la rechaza
igualmente. La primera defensa es la que ve el niño; la segunda es la que importa,
porque una app vieja o reescrita no cuenta como control parental.

### Crear: `POST /v1/perfiles`

```json
{ "nombre": "Ana", "avatar": "zorro", "infantil": false, "pin": "1234" }
```

| Campo | Obligatorio | Notas |
|---|---|---|
| `nombre` | **sí** | recortado, 1–24 caracteres |
| `avatar` | no | uno de los 24 del catálogo (§13). Si no, el respaldo de iniciales |
| `infantil` | no | por defecto `false` |
| `pin` | no | cuatro cifras (§6). Sin él, un perfil de adulto nace con `0000` y uno infantil **sin PIN** (§6, §8) |

Devuelve **201** con el perfil ya creado, en la forma de §3, para que la app no
tenga que volver a pedir la lista entera.

### Editar: `PATCH /v1/perfiles/{id}`

**`PATCH` y no `PUT`, y no es cosmético:** con `PUT` un cliente que no conociera
un campo nuevo lo borraría al guardar, que es exactamente el fallo contra el que
§10 protege —una APK vieja conviviendo con un panel nuevo durante meses—.

```json
{ "nombre": "Ana María", "avatar": "lince" }
```

Sólo viajan los campos que cambian. Se pueden cambiar `nombre`, `avatar`,
`infantil` y `pin`.

**Cambiar o quitar un `pin` que ya existe pide el actual**, en el mismo cuerpo:

```json
{ "pin": "5678", "pinActual": "1234" }
```

Para quitarlo, `"pin": null` con su `pinActual`. **Poner uno por primera vez no
pide nada**, porque no hay nada que saber. Un `pinActual` equivocado es un
**422** con sus intentos, igual que en todas partes (§6).

**Marcar un perfil como `infantil` le quita los adultos a la fuerza**: §7 dice que
un perfil infantil está siempre en `oculto` y el panel no acepta otra cosa, así
que el cambio arrastra eso sin preguntar. Y **el perfil principal no puede
volverse infantil** — se quedaría un contrato sin nadie que lo administre.

### Si hay un perfil infantil, el principal tiene que tener PIN

**Decisión de Edgar del 22-dic**, y la pidió él después de que Samsung y Android
TV vieran lo mismo el mismo día: desde «Peques» se entraba a «Oficina» sin que
nadie pidiera nada.

**Las dos apps estaban bien.** Las dos respetan `tienePin` y piden el teclado
cuando el perfil lo tiene. Lo que pasaba es que **el perfil principal no tenía
PIN**, y nada en este documento obligaba a que lo tuviera. Con eso, todo lo que
§7 dice sobre un perfil infantil —que no ve adultos, que no administra, que está
siempre en `oculto`— **no es exigible**: el peque sale del suyo en dos
pulsaciones y entra en uno que lo ve todo.

Es el agujero clásico del control parental: la puerta del cuarto cerrada y la de
la calle abierta.

**La regla, y son dos mitades que no se separan:**

1. el panel **no crea** un perfil infantil, ni marca `infantil` uno que ya
   existe, mientras el principal no tenga PIN → **409
   `elPrincipalNecesitaPin`**;
2. el panel **no quita** el PIN del principal mientras exista algún perfil
   infantil → el mismo 409, en el `PATCH` que manda `"pin": null`.

Sin la segunda, la primera no vale nada: se pone el PIN, se crea el peque y se
quita el PIN a los diez segundos.

**Qué hacen las apps.** La de crear un infantil **lleva primero a poner el PIN
del principal** y sólo después crea, en un trámite seguido — no un 409 que el
abonado tiene que interpretar. El 409 es la red por debajo, para el caso de dos
teles a la vez.

**Y los contratos que ya están mal no se rompen.** Hoy mismo hay uno así: el de
la oficina tiene «Peques» infantil y «Oficina» sin PIN. El panel aplica la regla
a lo que **cambia**, no a lo que ya existe, porque romper la lista dejaría a esa
casa sin poder ver nada. Lo que sí hacen las apps es **decirlo**: con un infantil
en la lista y el principal en `tienePin: false`, la pantalla de administrar
avisa de que el control parental no está cerrado y ofrece cerrarlo. Un aviso que
se puede resolver en el sitio donde aparece, no un error.

**El dato ya está en la lista** (`tienePin` por perfil, §3), así que esto no
añade ningún campo: lo que añade es quién tiene que mirarlo.

### Borrar: `DELETE /v1/perfiles/{id}`

Devuelve **204**. El panel borra también el usuario de Jellyfin y **cierra sus
sesiones**, o la tele de otra habitación se quedaría viendo con un perfil que ya
no existe.

**Se va todo lo suyo: favoritos y «seguir viendo» incluidos.** Es **decisión de
Edgar del 22-dic**, preguntada a propósito porque la alternativa era posible:
guardar esos datos por si el perfil vuelve. Se descartó porque obliga al panel a
arrastrar restos de perfiles que ya no existen, y **si alguien se equivoca,
volver a crearlo cuesta cuatro pulsaciones**. Lo que no se puede es prometer que
se conservan y que luego no estén.

Así que la app **avisa de que es definitivo** antes de borrar, y nombra el perfil
en el aviso: con un mando, «¿Seguro?» y un botón de aceptar están a la misma
distancia que cualquier otra cosa.

**El perfil principal no se borra.** No es una regla de cortesía: es el único que
puede administrar los demás y el que ancla el contrato, así que borrarlo dejaría
un contrato sin administrador y sin forma de recuperarlo desde ninguna app.
**Cambiar quién es el principal se hace sólo desde el panel del ISP**, y es
**decisión de Edgar del 22-dic**, no un hueco. El motivo es concreto: si se
pudiera traspasar desde la tele, cualquiera de la casa se lo quedaría sin que el
titular se entere, y **sólo el ISP podría devolvérselo**. Una pantalla que
traspasa el mando a tres metros y con un solo mando no tiene forma de comprobar
quién la está usando.

**Borrar el perfil que estás usando sí se puede**, y entonces la app vuelve a
«¿Quién está viendo?». Es lo que pasaría de todas formas al cerrarse su sesión.

### El PIN de adultos: `POST /v1/perfiles/adultos/pin`

Uno por contrato (§6), así que no lleva id de perfil.

```json
{ "nuevo": "5678", "actual": "1234" }
```

- **ponerlo por primera vez**: sólo `nuevo`;
- **cambiarlo**: los dos;
- **quitarlo**: `"nuevo": null` con `actual`.

Un `actual` equivocado es **422** con sus intentos, y cinco fallos lo bloquean
quince minutos igual que en cualquier otro sitio (§6) — si no, este sería el
agujero por el que probar un PIN sin límite.

**Quitarlo no abre la biblioteca**: deja los perfiles que estaban en `conPin` tal
cual, y el titular tiene que ponerlos en `visible` a mano si eso es lo que quiere.
Un botón que de paso destapa los adultos en todas las teles de la casa es
exactamente lo que un control parental no puede hacer.

### Cambiar un PIN no son dos pantallas sueltas

**Añadido el 22-dic, y lo encontró Edgar probando en Samsung**: metió a propósito
un PIN actual equivocado, la app **pasó igual a la pantalla del PIN nuevo**, y
allí se quedó atascado — ya no podía hacer nada.

**El contrato no permite comprobarlo antes, y es a propósito.** `actual` y `nuevo`
viajan en la **misma** petición, así que no hay un momento intermedio en el que
preguntar. Las dos rutas que sí validan un PIN —`adultos/desbloquear` y
`perfiles/entrar`— **tienen efecto**: una destapa los adultos y la otra cambia de
perfil. Usarlas para comprobar sería hacer algo que el abonado no pidió.

**Y no se añade una ruta para comprobar.** Sería un sitio más donde probar PINes
sin consecuencia, que es justo lo que §6 limita con sus cinco intentos; tendría
que llevar su propio contador y entonces son dos contadores que pueden
desincronizarse. El coste de no tenerla es que un `actual` equivocado obliga a
teclear el nuevo otra vez, y eso es barato.

**Así que la regla es de las apps, y vale para las cuatro:**

- las dos pantallas son **un solo trámite**: nada se manda hasta tener los dos;
- un **422** por `actual` equivocado devuelve a la pantalla del **PIN actual**,
  con el mensaje y los intentos que quedan. **Nunca deja al abonado parado en la
  del PIN nuevo**, que es el fallo que se vio;
- un **423** cierra el trámite entero y no vuelve a ofrecer teclado (§6).

Lo mismo vale para el PIN de un perfil (`PATCH /v1/perfiles/{id}`), que tiene la
forma idéntica con `pinActual`.

**Restablecer un PIN olvidado sigue siendo sólo del ISP, desde el panel** (§6).
Esta ruta pide el actual **siempre**, así que no sirve para olvidarlo: el que se
puede quitar sin saberlo no es un PIN.

### Los errores de estas cuatro rutas

Valen los de §9, con una fila propia:

| código | qué significa | qué hace la app |
|---|---|---|
| **409** | **el panel no permite ese cambio** | enseñar el motivo y **no cambiar nada** |

El cuerpo dice cuál:

```json
{ "error": "limiteDePerfiles", "maxPerfiles": 5 }
```

Los valores de `error`: `limiteDePerfiles`, `noSeBorraElPrincipal`,
`elPrincipalNoEsInfantil`, `soloElPrincipalAdministra`, `nombreNoValido`,
`avatarDesconocido`, `elPrincipalNecesitaPin`, `elInfantilNoLlevaPin` (§8).

**`soloElPrincipalAdministra` sustituye a `perfilInfantilNoAdministra`**, que
estuvo escrito aquí unas horas el 22-dic y lo propuso el panel de oficina al
implementarlo. Es mejor, y no por estilo: el mío decía que un perfil **infantil**
no administra, y la regla de verdad —la de Edgar del 20-dic— es que **administra
el principal**. Entre las dos queda un hueco por el que cabe un perfil adulto que
no es el principal: con mi enunciado podía borrar a sus hermanos, y nada lo
impedía. El del panel no tiene ese hueco y cubre al infantil de paso, porque un
infantil tampoco es el principal.

Se cambia en vez de añadirse **porque las dos piden a la app exactamente lo
mismo** —decir qué pasó y no tocar nada—, y dos motivos para una acción son dos
ramas que se separan. Nadie había implementado el mío: cuesta cero ahora y
costaría cuatro proyectos en enero.

**Por qué un solo código con un motivo dentro, cuando este documento lleva todo
el día separando códigos que significaban dos cosas.** Porque lo que hace daño no
es que un código signifique dos cosas: es que la app tenga que **hacer cosas
distintas** y no pueda saber cuál. Los tres casos del 21-dic mandaban al abonado
a tres pantallas distintas —el código de activación, «Servicio suspendido», la
lista otra vez—. Aquí la acción es **la misma en los seis**: decir qué pasó y
dejarlo todo como estaba. Un `error` que la app no conozca se enseña como un
mensaje genérico y se registra, igual que todo lo demás que no conoce (§10).

**El 409 de aquí no es el de §9.** Allí es «no quedan teles» y la app ofrece
quitar una; aquí es «no se puede hacer eso». **Lo distingue la ruta**, que es la
misma solución que §3 usa para los dos 404: `GET /v1/teles` habla de teles y
`POST /v1/perfiles` habla de perfiles, y ninguna app tiene que adivinar.

### El tope de perfiles lo hace cumplir el panel

Sale del **plan**, igual que `adultosIncluidos` (§3), y viaja en `maxPerfiles`.
La app lo usa para **no ofrecer** el botón de crear cuando ya no caben, pero
**quien lo hace cumplir es el panel**: el tope es por contrato y dos teles pueden
estar creando a la vez, así que una comprobación hecha sólo en la app se salta
con dos mandos.

---

## 8. El perfil infantil

**Decisión de Edgar del 20-dic: solo televisión infantil.** Un perfil con
`infantil: true`:

- ve **solo la biblioteca `Infantil`** de VOD;
- ve **solo los canales con `audiencia: "infantil"`** (`CONFIG_SCHEMA.md` §4);
- está siempre en `adultos: "oculto"`, sin excepción;
- lleva activado «bloquear títulos sin clasificación» en su política de
  Jellyfin, porque el control parental por clasificación solo vale si los
  títulos la traen.

**No es «lo mismo pero con menos»:** un perfil infantil al que la lista de
canales le llegue entera se queda sin protección, aunque la app no los dibuje.
Por eso el filtro de canales lo hace el 8095 cuando la cabecera va encendida, y
solo lo hace la app cuando va apagada (`CONFIG_SCHEMA.md` §4).

### El perfil infantil no lleva PIN

**Decisión de Edgar del 26-dic.** Un perfil con `infantil: true` **no tiene PIN
de perfil, y ninguna de las cuatro apps ofrece ponérselo.** En la lista de §3
sale siempre con `tienePin: false`.

**Y se defiende dos veces, como todo lo del infantil:**

1. **las apps no enseñan la opción.** Ni «Poner PIN» ni «Cambiar PIN» ni «Quitar
   PIN» aparecen en la pantalla de edición de un perfil infantil, ni el teclado
   de PIN al entrar en él;
2. **el panel la rechaza igualmente.** Un `POST /v1/perfiles` con
   `"infantil": true` y un `pin`, o un `PATCH` que le ponga uno, es un **409
   `elInfantilNoLlevaPin`** — 409 y no 422, porque es un cambio que el panel no
   permite, no un PIN equivocado (§7.bis). Marcar como `infantil` un perfil que
   ya tenía PIN **se lo quita**, igual que le quita los adultos.

**Por qué, y no es una comodidad:** el PIN de un perfil es lo que impide que
**otro** entre en él. En el infantil no hay nada que proteger hacia dentro —es
el perfil con menos acceso del contrato— y un PIN ahí sólo sirve para que el
peque no pueda entrar **en el suyo**, que es lo contrario de lo que se busca.
Lo que protege es el PIN del **principal**, y esa regla sigue en pie sin cambio:
mientras exista un perfil infantil, el principal tiene que tener PIN
(§7.bis). Con los PIN naciendo en `0000` (§6), esa condición se cumple desde el
primer día en vez de aparecer como un 409.

**Esto contradice lo que hoy hace al menos una app.** Medido el 26-dic en
Android TV: la pantalla de edición ofrece «Poner PIN», «Cambiar PIN» y «Quitar
PIN» para **cualquier** perfil ya creado, sin mirar `infantil`. Queda escrito
aquí porque el contrato dice lo que tiene que pasar, no lo que pasa; la app es
la que cambia.

---

## 9. Errores

Los mismos códigos para las cuatro apps. Que cada una eligiese el suyo es
exactamente lo que este documento viene a impedir.

| código | qué significa | qué hace la app |
|---|---|---|
| **200** | hecho | seguir |
| **401** | **el token no vale**, y nada más que eso | volver a la pantalla del código de activación |
| **403** | el contrato está **suspendido** | «Servicio suspendido». Un código nuevo no lo arregla |
| **404** | **ese perfil no existe** en este contrato | volver a pedir la lista y enseñarla otra vez — **salvo si el 404 lo dio la lista misma**, que es «este site no sirve perfiles» (§3) |
| **409** | **límite de teles** alcanzado | enseñar las teles y ofrecer quitar una (§9.bis) |
| **422** | **el PIN es incorrecto**, y todavía no bloquea | decirlo, **dejar el teclado abierto** y enseñar los intentos que quedan |
| **423** | **PIN bloqueado** | decir cuánto falta, con `Retry-After`. **No volver a ofrecer el teclado** |
| **503** | el panel **no pudo decidir** | **seguir con el perfil activo**, con un aviso discreto |

**Tres de estas filas cambiaron el 21-dic con las revisiones de Roku y
Samsung**, y las tres mandaban al abonado a la pantalla equivocada. Conviene
decir cada una, porque el error era el mismo: un código que significaba dos
cosas.

#### El 403 ya no significa «perfil desconocido»: eso es un 404

Un perfil que el titular borró desde el panel mientras una tele tenía la lista en
caché daba **403**, y la app enseñaba **«Servicio suspendido» a un abonado al
día**. Las dos revisiones lo encontraron por separado.

Ahora es **404**, y no revela nada que quien pregunta no sepa ya: su token ya
demostró que es de ese contrato. La app vuelve a pedir la lista, que es lo que
de verdad ha pasado — se quedó vieja.

#### Un PIN equivocado es **422**, y no 401, 403 ni 423

**Lo encontró Roku**, y el hueco era que §6 fijaba «cinco fallos, quince
minutos, 423» sin decir **qué contesta el panel en los cuatro primeros**. Con
sólo la tabla de arriba, cualquier elección razonable mandaba al abonado a la
pantalla equivocada:

| si el panel eligiera… | lo que el abonado vería | lo que pasó de verdad |
|---|---|---|
| **401** | «pide un código de activación nuevo» | tecleó mal cuatro cifras |
| **403** | «Servicio suspendido» | tecleó mal cuatro cifras |
| **423** | «espera 15 minutos» sin teclado | le quedan cuatro intentos |

Los tres son el mismo error que las tres filas de arriba: un código que
significa dos cosas. Y el tercero es el peor de los tres, porque **cierra el
teclado**: §6 manda no volver a ofrecerlo durante un bloqueo, así que un 423
prematuro deja al abonado esperando un cuarto de hora que nadie le impuso.

**422 porque es el único que describe lo que pasó.** La petición está bien
formada —cuatro cifras, como exige §6— y el servidor no puede procesarla. `400`
diría que está malformada, que no lo está; `429` habla de demasiadas peticiones,
que es trabajo del 423. El 422 no se usaba en este contrato.

#### El 401 es sólo «el token no vale»

**Si el panel no puede preguntar a su Jellyfin, contesta 503, no 401.** Lo
pidió Roku, y el daño que evita es grande: con un 401, una caída del Jellyfin del
site mandaría **a todas las teles del ISP a pedir un código nuevo** a la vez, y
ninguna lo necesitaba.

Es además lo que ya hace el servicio de canales con el `config.json`
(`CONFIG_SCHEMA.md` §1): ahí «el panel no contesta, o Jellyfin no contesta» es un
503 desde el 17-dic. Este contrato decía otra cosa, y era una incoherencia entre
dos documentos hermanos.

#### Y «no pudo decidir» es más que un 503 literal

Cuentan igual, y las cuatro apps hacen lo mismo con todos: **503, 502, 504, una
conexión rechazada y un tiempo de espera agotado**. Lo pidieron las dos
revisiones, y por la razón de siempre: sin escribirlo, cada app lo resolvería
distinto y sólo se notaría el día que un panel se caiga.

El tiempo de espera es el mismo que para el `config.json`: **5 s para conectar,
10 s para leer**.

#### El 423 lleva los segundos en una cabecera, no sólo en el cuerpo

```
423 Locked
Retry-After: 840
```

**Y también en el cuerpo**, para quien ya lo lea. La cabecera está porque **en
Roku leer el cuerpo de una respuesta de error obliga a configurarlo aparte** y es
fácil perderlo: una app que no lo lea no puede decir cuánto falta, y acaba
pidiendo el PIN otra vez — justo lo que §6 prohíbe. `Retry-After` es la cabecera
estándar para esto.

#### Cuánto falta se dice en minutos escritos, nunca en formato reloj

**Decisión de Edgar del 22-dic, y vale para las cuatro apps.** La fila del 423
dice «decir cuánto falta» y no decía cómo, así que cada app lo resolvía por su
cuenta —que es justo lo que este documento existe para evitar—.

Se dice **«Podrás volver a intentarlo en 15 minutos»**. No se dice **«15:00»**.

**Por qué:** esa pantalla no tiene reloj. Un «15:00» obliga al abonado a
averiguar si son quince minutos de espera o las tres de la tarde, y las dos
lecturas son razonables. Un número con su palabra al lado no tiene esa duda.

Tres reglas que van con ella, y las tres salieron de defectos reales:

- **se redondea hacia arriba, y nunca a cero.** `Retry-After: 40` son «1
  minuto», no «0 minutos»: decirle cero a quien tiene que esperar cuarenta
  segundos lo manda a teclear otra vez y a gastar el intento;
- **el singular se escribe aparte.** «en 1 minutos» es el defecto que tenía la
  app de Android TV hasta ese día, por tener una sola frase en plural;
- **sin `Retry-After` no se inventa un número.** Se dice «más tarde». Un plazo
  inventado que se queda corto es peor que no darlo: el abonado vuelve, falla y
  cree que el aparato miente.

**El límite de intentos no se cuenta en el cliente** (§6): quien sabe cuánto
falta es el panel, y la app sólo traduce su número a una frase.

**El 401 y el 403 no se confunden**, por la misma razón que en
`CONFIG_SCHEMA.md` §1: con un 401 la salida del abonado es pedir un código; con
un 403 es llamar a pagar. Mandarlo a pedir un código cuando debe pagar lo deja
dando vueltas, y ese daño ya se midió el 28-oct en la puerta de la sesión.

**El 503 no echa a nadie.** Si el panel no contesta, el perfil que ya está
dentro sigue viendo (§1).

### El 401 de una biblioteca no es un 401 de sesión

**Medido el 20-dic por la sesión del panel, y es el hallazgo que más barato sale
de arreglar ahora:** al quitar una biblioteca de la política de un usuario,
listarla devuelve **401**. Pasa exactamente al bloquear la biblioteca `Adultos`,
o sea cada vez que vence un desbloqueo.

Una app que lea ese 401 como «la sesión venció» **cierra la sesión del abonado**
por haber entrado a una carpeta.

La regla, para las cuatro: **ante un 401 al listar una biblioteca, preguntar
`GET /Users/Me`**. Si contesta 200, la sesión está viva: se vuelve al inicio sin
cerrar nada. Solo si `/Users/Me` también falla se trata como sesión vencida.

---

## 9.bis Las teles: `GET /v1/teles` y `DELETE /v1/teles/{caja}`

**Faltaban, y lo encontraron las dos revisiones del 21-dic.** §9 pedía que ante
un 409 la app «ofreciera quitar una tele», y no había forma de saber cuáles hay
ni de quitar ninguna. Sin esto, cada app inventaría su propia pantalla o, peor,
mandaría al abonado a llamar al ISP para algo que puede hacer él.

```json
{
  "maxTeles": 2,
  "teles": [
    { "caja": "b_7f2a", "nombre": "Sala", "ultimaConexion": "2026-12-21T09:40:00Z", "esta": true },
    { "caja": "b_19c4", "nombre": "Recámara", "ultimaConexion": "2026-11-02T21:05:00Z", "esta": false }
  ]
}
```

| Campo | Obligatorio | Para qué |
|---|---|---|
| `caja` | **sí** | lo que se manda al quitarla |
| `nombre` | no | lo que el abonado reconoce; si falta, el modelo |
| `ultimaConexion` | no | **es lo que deja elegir**: sin ella, todas las teles se parecen |
| `esta` | no | si es la caja desde la que se pregunta. La app la marca y **no la ofrece para quitar** |

`DELETE /v1/teles/{caja}` **cierra las sesiones de esa caja en todos los
perfiles** (§5) y libera el hueco. Devuelve **404** si esa caja no es del
contrato.

**La app no deja quitar la caja desde la que se está mirando.** Es un pie en el
que el abonado se dispararía solo: se quedaría fuera en el momento en que pulsa.

---

## 10. Versión, y qué pasa con las viejas

`version` empieza en **1**. Las reglas son las del `config.json`
(`CONFIG_SCHEMA.md` §2), por la misma razón: las apps se actualizan por las
tiendas, los sites uno a uno, y **una app nueva va a convivir con sites viejos
durante meses**.

- Una `version` **mayor** de la que la app entiende **no se rechaza**: se usa
  igual, ignorando lo que no reconoce, y se registra.
- Campos desconocidos se ignoran en silencio.
- Campos ausentes se resuelven con su valor por defecto, que en este documento
  es siempre **el restrictivo** (§3), **nunca** con un fallo.
- Se sube `version` solo al cambiar el significado de un campo que ya existe.
  Añadir campos no lo pide.

**Las rutas `/v1/` se siguen sirviendo** cuando exista `/v2/`. Un site que
actualice su panel no puede dejar sin perfiles a las cajas que aún no han
recibido la versión nueva de su app.

### Un site que no sabe de perfiles

Si el site no publica `perfiles` en sus capacidades (`CONFIG_SCHEMA.md` §8), la
app **esconde los perfiles enteros** y se comporta exactamente como hoy: una
cuenta, sin selector. No enseña una pantalla rota ni un menú que no lleva a
ningún sitio.

### Jellyfin 12.4 o más nuevo

Este contrato **exige Jellyfin 12.4** en el site. No es un capricho de perfiles:

**Y «12.4» es literal, no una abreviatura de 10.12.4.** Lo preguntó la revisión
de Roku el 21-dic, porque el Jellyfin que ellos prueban es un **10.11.11** y las
dos numeraciones conviven en campo. **Medido el 21-dic** contra el Jellyfin de la
oficina: `/System/Info/Public` devuelve `Version=12.0.0`, así que la línea 12.x
existe y es la que se compara en `capacidades.jellyfin` (`CONFIG_SCHEMA.md` §8).
**Un site en 10.x está en la línea vieja y se actualiza**, no se le aplica una
equivalencia.

**Medido el 21-dic por la sesión del panel**, en servidores vacíos y aparte, el
arranque de la app en Jellyfin **12.0** crece con el número de usuarios del
**servidor entero**, no del que pregunta:

| usuarios en el servidor | arranque de la app |
|---|---|
| 3 | 0,9 s |
| 500 | 6,4–6,9 s |
| 1 000 | 12,8–13,3 s |
| 2 500 | 32,8–33,7 s |
| 5 000 | 63,6–67,6 s |

La causa está **leída del código**, no deducida: en 12.0, al armar el menú de un
usuario, Jellyfin comprueba si tiene TV en vivo cargando a **todos** los
usuarios de la base (`UserViewManager.cs`), y «Continuar viendo» pasa por ahí
mismo. Desde **12.1** esa comprobación mira solo al usuario que pregunta. En
**12.4**, con 5 000 usuarios, el arranque vuelve a **0,23 s**.

**Ya hace falta hoy, sin perfiles:** con un usuario por contrato, un ISP de
1 000 abonados en 12.0 tarda unos 13 s en abrir la app.

Dos reglas más para el site, del mismo origen:

- **el panel nunca pide la lista completa de usuarios** (`GET /Users`), que es
  lenta en todas las versiones: trabaja con su base y consulta usuario por
  usuario;
- **los escaneos de biblioteca van de noche**, porque cargan a todos los
  usuarios en cada aviso de avance.

---

## 11. Lo que queda por decidir

No se escribe como si estuviera cerrado, porque no lo está:

| pendiente | de quién |
|---|---|
| cómo se cobran los perfiles | Edgar |
| si Kabecera cuenta teles por usuario y hay que pasarlo a contrato | **sin confirmar**: nadie preguntó a Kabecera |
| si Jellyfin devuelve **401 en `QuickConnect/Initiate`** con Quick Connect desactivado | **sin medir**: en la oficina está activado, y verlo pedía cambiar ese servidor |


**Tres salieron de esta lista el 21-dic**, preguntadas y contestadas por Edgar:
adultos va por plan (§3), el panel libera una caja a los **30 días** (§5) y
fuera de Android se empaquetan **dos pesos de Roboto**, normal y negrita.

**Y otras tres el 22-dic**, las de §7.bis: la forma de las cuatro rutas queda
como está, **el principal sólo se cambia desde el panel del ISP**, y **borrar un
perfil borra todo lo suyo**, favoritos y «seguir viendo» incluidos. Entraron y
salieron de esta lista el mismo día porque se escribieron y se preguntaron
seguidas — conviene que quede dicho, para que nadie lea «decidido el 22-dic»
como si llevara semanas asentado.

---

## 12. Lo que este contrato no hace

- **No manda nada al autorizador.** Los perfiles no salen del site. Mandarle
  datos de abonado rompería sus reglas 5 y 6 (`REGISTRY_SCHEMA.md` §2).
- **No acepta fotos.** Solo avatares del catálogo (§13). Una imagen de usuario
  de Jellyfin **se descarga sin sesión** si alguien conoce el id del usuario
  —medido el 20-dic—, así que una foto de un niño sería pública para quien
  tenga ese id.
- **No entrega código, ni plantillas, ni hojas de estilo.** `CLAUDE.md` regla
  13: el servidor elige entre lo que la app ya sabe hacer.
- **No cifra nada por su cuenta.** El PIN viaja en el cuerpo de una petición
  que, en un site sin TLS, es **HTTP en claro por la LAN del ISP** — como ya
  viajan el token de Jellyfin y las URLs de los canales. Lo señaló la revisión
  de Samsung del 21-dic y se escribe aquí para que nadie lo descubra después: un
  site con TLS lo protege, uno sin TLS no, y el esquema lo elige el site
  (`CLAUDE.md` §6). El PIN no es una credencial de acceso al contenido: es un
  control parental dentro de una casa.
- **No sirve para entrar desde fuera de la red del ISP.** Hoy todo esto es LAN.
  Los perfiles no dependen de la IP —usan el token de cada perfil—, así que el
  día que se abra el acceso desde fuera seguirán sirviendo sin cambios.

---

## 13. La imagen de un perfil es su inicial

**Decisión de Edgar del 22-dic, y vale para las cuatro apps.** La imagen de cada
perfil es **la letra inicial de su nombre**, sobre el círculo, como ya se veía al
abrir la app. Sus palabras: «más adecuada y simple a la vista».

**Esta sección decía otra cosa hasta hoy**, y conviene que quede escrito qué
decía: 24 avatares de catálogo —ilustraciones propias de animales, formas y
colores—, que el panel subiría a Jellyfin como imagen del usuario, y la inicial
como **respaldo** para quien no eligiera ninguno. Se retiran los 24. La inicial
deja de ser el respaldo y pasa a ser lo único.

Lo que se gana no es sólo trabajo de dibujo: eran 24 ilustraciones que había que
producir, revisar por derechos de terceros —«originales, sin personajes de marcas
conocidas», decía esta misma sección—, empaquetar en cuatro apps y mantener
iguales en las cuatro. La inicial no hay que producirla, no infringe nada y ya
está escrita.

### El campo `avatar` no se borra, se deja de mirar

**Sigue viajando en la lista (§3) y las apps lo ignoran.** No es pereza, son dos
razones:

- **los contratos sólo crecen hacia atrás compatible** (`CLAUDE.md` §1): quitar
  un campo que los paneles ya emiten obliga a desplegar panel y app a la vez en
  todos los sites, que es justo lo que este documento existe para no tener que
  hacer;
- **lo que ya está guardado se queda guardado.** El panel no borra los valores
  que tenga: borrarlos sería una migración destructiva para no ganar nada, y el
  día que se quiera una imagen de verdad —una foto, no un animal— el hueco
  sigue ahí.

**Lo que el panel sí hace es dejar de ofrecerlo**: la pantalla de crear y la de
editar de las cuatro apps **no enseñan selector de avatar**, y un `PATCH` no
manda `avatar` nunca. El 409 `avatarDesconocido` se queda en la lista de motivos
por lo mismo que el campo, y ninguna app debería provocarlo.

**`avatarUrl` corre la misma suerte**: si el panel lo da, hoy no se pinta. Nadie
ha construido la subida de imágenes todavía, así que esto no quita nada que
exista — pero queda dicho, porque «el panel lo manda» no es razón suficiente
para que una app lo enseñe.

---

## 14. Resumen para quien escribe el panel

1. `GET /v1/perfiles` con la cabecera de Jellyfin → la lista del contrato, con
   `maxPerfiles`, `maxTeles` y `adultosIncluidos`.
2. `POST /v1/perfiles/entrar` → valida contrato, suspensión, PIN y teles **en
   ese orden**, y autoriza el código de Quick Connect para ese usuario.
3. Cuenta teles por **`caja`**, nunca por `DeviceId` ni por sesión.
4. Guarda los dos PIN como hash. Un PIN equivocado es **422** con
   `intentosRestantes`; al quinto fallo, quince minutos y **423**. Un `503` no
   gasta intento y un acierto pone la cuenta a cero.
5. Desbloquear adultos añade la biblioteca por dos horas, y una tarea revisa los
   vencidos **al arrancar**.
6. No autorices nada en un contrato suspendido.
7. No devuelvas nunca nombres de usuario de Jellyfin ni contraseñas.
8. Sirve también `POST /v1/perfiles/adultos/bloquear`, `GET /v1/teles` y
   `DELETE /v1/teles/{caja}` (§7 y §9.bis).
9. Manda `Retry-After` en el 423 y **nunca** en el 422, y un **404** —no un
   403— cuando el perfil no existe.
10. Sirve también las cuatro de administración (§7.bis): `POST /v1/perfiles`,
   `PATCH /v1/perfiles/{id}`, `DELETE /v1/perfiles/{id}` y
   `POST /v1/perfiles/adultos/pin`. Haz cumplir **tú** el tope de perfiles —la
   app sólo esconde el botón— y rechaza que un perfil infantil administre nada.
   Al borrar un perfil, borra su usuario de Jellyfin y **cierra sus sesiones**.
11. Sirve `/v1/` aunque ya exista `/v2/`.
12. Anuncia `perfiles` en las capacidades del site (`CONFIG_SCHEMA.md` §8), o las
   apps no lo enseñarán.
13. **Un perfil de adulto nuevo, el principal y el PIN de adultos nacen con
   `0000`** (§6), y los PIN que ya existen no se tocan. **Un perfil infantil no
   lleva PIN** (§8): rechaza con **409 `elInfantilNoLlevaPin`** el que intente
   ponérselo, y quítaselo al marcar `infantil` uno que lo tuviera.
