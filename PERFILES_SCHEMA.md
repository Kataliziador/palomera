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
| `perfiles` | lista | **sí**, con al menos uno | se descarta |

Y por perfil:

| Campo | Tipo | Obligatorio | Si falta |
|---|---|---|---|
| `id` | texto | **sí** | **el perfil se descarta** |
| `nombre` | texto | **sí** | **el perfil se descarta** |
| `avatar` | texto | no | iniciales del nombre |
| `avatarUrl` | texto | no | se arma con el `id` del usuario, o iniciales |
| `orden` | entero | no | ordena por nombre |
| `principal` | booleano | no | `false` |
| `infantil` | booleano | no | `false` |
| `tienePin` | booleano | no | `false` |
| `adultos` | `oculto` \| `conPin` \| `visible` | no | `oculto` |

**Un perfil mal formado se descarta solo, no tira la lista.** Es la misma regla
que para los canales (`CONFIG_SCHEMA.md` §4): perder un perfil por una errata
sería malo, perder la televisión entera es peor.

**Los valores por defecto son todos los restrictivos.** Si el panel no dice
`adultosIncluidos`, no hay adultos; si no dice `maxPerfiles`, no se puede crear
nada. Un campo ausente nunca abre una puerta.

### Por qué `adultosIncluidos` va aquí y no por perfil

Lo decide el **plan o el contrato**, no el abonado: es lo que el ISP vendió. Si
está en `false`, esa biblioteca **nunca** se habilita para ningún perfil del
contrato y la opción no aparece en ninguna pantalla de ninguna app.

**Va por plan**, y así lo escribe el panel. Eso significa que el ISP lo vende
con el paquete, no abonado por abonado: todos los contratos de un plan con
adultos lo tienen, y ninguno de un plan sin adultos.

**Origen de este dato, porque no es el mismo que el del resto:** llegó
**relatado por la sesión del panel el 21-dic**, que lo sitúa en el canal el
**20-dic a las 23:24 UTC**. No se pudo verificar desde aquí —lo que llegó fue el
relato, no el mensaje—, y el documento de la propuesta, en su revisión del
21-dic, todavía lo lista entre lo que queda por decidir. La fecha se escribe
para que comprobarlo sea mirar un sitio concreto y no reconstruir una
conversación. Si resultara ser por contrato, el campo no
cambia —el panel sigue mandando un booleano por contrato (§3)— y lo único que
cambia es dónde lo edita el operador.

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

| momento | qué cuenta el panel |
|---|---|
| al activar una caja | cajas distintas del contrato, no sesiones |
| al entrar a un perfil | lo mismo |
| en su revisión periódica | lo mismo |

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

**Los dos se guardan como hash y los dos los valida el panel**, nunca la app.
Una comprobación en la app es una pantalla que se salta apagando y encendiendo.

### Intentos y bloqueo

**Cinco intentos fallidos bloquean 15 minutos**, y durante el bloqueo la
respuesta es **423** con los segundos que faltan. Los dos números son
**decisiones de Edgar del 20-dic, no mediciones**: están puestos para que un PIN
de cuatro cifras no se pueda adivinar por fuerza bruta desde una tele, y para
que un abonado que se equivoca tres veces no se quede fuera media tarde.

El bloqueo es **por perfil y por contrato**, no por caja: si no, bastaría con
cambiar de aparato.

### Quién lo restablece

**El ISP, desde el panel.** El abonado lo pide por el contacto de soporte de la
marca (`REGISTRY_SCHEMA.md` §3, ranura `soporte`), que existe en parte para
esto. Ninguna app puede restablecer un PIN: el que puede quitarlo sin saberlo no
es un PIN.

Cambiarlo, activarlo o quitarlo desde «Ajustes → Control parental» de cualquier
app **pide el actual**.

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

- al vencer el plazo;
- al cambiar de perfil;
- al cerrar la app;
- con el botón «Bloquear».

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

---

## 9. Errores

Los mismos códigos para las cuatro apps. Que cada una eligiese el suyo es
exactamente lo que este documento viene a impedir.

| código | qué significa | qué hace la app |
|---|---|---|
| **200** | hecho | seguir |
| **401** | la sesión no vale | volver a la pantalla del código de activación |
| **403** | contrato **suspendido**, o el perfil no es de este contrato | «Servicio suspendido». Un código nuevo no lo arregla |
| **409** | **límite de teles** alcanzado | decir cuántas teles tiene el plan y ofrecer quitar una |
| **423** | **PIN bloqueado** | decir cuántos minutos faltan. No volver a pedir el PIN |
| **503** | el panel no contesta | **seguir con el perfil activo**, con un aviso discreto |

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
| confirmar que `adultosIncluidos` va por **plan** — escrito así en §3, pero llegó relatado, no de palabras suyas | Edgar |
| cómo se cobran los perfiles | Edgar |
| si Kabecera cuenta teles por usuario y hay que pasarlo a contrato | **sin confirmar**: nadie preguntó a Kabecera |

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
- **No sirve para entrar desde fuera de la red del ISP.** Hoy todo esto es LAN.
  Los perfiles no dependen de la IP —usan el token de cada perfil—, así que el
  día que se abra el acceso desde fuera seguirán sirviendo sin cambios.

---

## 13. Avatares

**24 avatares de catálogo, y nunca una foto.**

| | |
|---|---|
| cuántos | 24, con un grupo pensado para niños |
| qué son | ilustraciones propias: animales, formas y colores |
| formato | SVG de origen, PNG cuadrado de 300×300 |
| fondo | sólido, para que se recorten contra el fondo oscuro |
| respaldo | la inicial del nombre sobre un color fijo por perfil |

**Originales, sin personajes de marcas conocidas.** No es estética: es lo que
evita que una tienda rechace la app por derechos de un tercero.

Cómo llega a la tele: el panel guarda el catálogo y, al elegir uno, lo sube como
imagen del usuario de Jellyfin (`POST /Users/{id}/Images/Primary`). Las apps la
leen de Jellyfin como ya hacen hoy. **Ninguna app descarga el catálogo
completo**, y por eso `avatar` (§3) es un identificador y no una URL: sirve para
pintar la cuadrícula de elección con los recursos que la app ya trae.

---

## 14. Resumen para quien escribe el panel

1. `GET /v1/perfiles` con la cabecera de Jellyfin → la lista del contrato, con
   `maxPerfiles`, `maxTeles` y `adultosIncluidos`.
2. `POST /v1/perfiles/entrar` → valida contrato, suspensión, PIN y teles **en
   ese orden**, y autoriza el código de Quick Connect para ese usuario.
3. Cuenta teles por **`caja`**, nunca por `DeviceId` ni por sesión.
4. Guarda los dos PIN como hash. Cinco fallos, quince minutos, **423**.
5. Desbloquear adultos añade la biblioteca por dos horas, y una tarea revisa los
   vencidos **al arrancar**.
6. No autorices nada en un contrato suspendido.
7. No devuelvas nunca nombres de usuario de Jellyfin ni contraseñas.
8. Sirve `/v1/` aunque ya exista `/v2/`.
9. Anuncia `perfiles` en las capacidades del site (`CONFIG_SCHEMA.md` §8), o las
   apps no lo enseñarán.
