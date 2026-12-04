# PLAY.md

**Lo que hace falta para publicar Palomera en Google Play, y quién lo hace.**

Este documento existe porque el primer envío tiene una propiedad incómoda: la
caja mayoritaria del cliente —la ZTE B866V2— **solo admite instalaciones desde
la ficha pública**, así que publicar no es el final del trabajo sino el
instrumento para empezar a medirla (`LIVETV_LOG.md`, entrada de B6).

---

## 1. Lo irreversible, antes de nada

Dos cosas no se pueden deshacer, y las dos se fijan en el primer envío.

**El nombre de paquete: `mx.kataliziador.palomera`.** Play lo fija para siempre.
Cambiarlo después es publicar otra app y perder instalaciones, reseñas y
posición. Ya está puesto (`app/build.gradle.kts`), y ya no es el del upstream
—con aquél el envío se rechazaba, porque `org.jellyfin.androidtv` está
publicado por el proyecto Jellyfin.

**La clave de firma.** Perderla es perder la ficha: no se puede volver a
publicar una actualización nunca más. Dos decisiones:

- **Dónde se guarda**, con copia en un segundo sitio que no sea la misma
  máquina ni la misma cuenta.
- **Si se usa Play App Signing**, que es lo recomendable: Google guarda la
  clave de firma y tú conservas solo la de subida, que sí se puede sustituir
  si se pierde. Sin esto, una clave perdida es una ficha muerta.

El repositorio **no lleva ninguna clave** y no debe llevarla. La compilación
las lee de cuatro propiedades, y **estos son los nombres exactos que el código
busca** (`app/build.gradle.kts:82`, verificado el 14-oct; este documento daba
dos de los cuatro mal —`keystore.alias` y `keystore.alias.password`— y con esos
nombres la firma no se aplica):

| propiedad | variable de entorno equivalente |
|---|---|
| `keystore.file` | `KEYSTORE_FILE` |
| `keystore.password` | `KEYSTORE_PASSWORD` |
| `signing.key.alias` | `SIGNING_KEY_ALIAS` |
| `signing.key.password` | `SIGNING_KEY_PASSWORD` |

Van en `local.properties`, que está en `.gitignore`, o en el entorno
(`Properties.kt` convierte el punto en subrayado y pasa a mayúsculas).

**Y hasta el 01-nov la mitad de esa frase era falsa: Gradle no lee
`local.properties`.** `findProperty` ve `gradle.properties`, los `-P` y las
`ORG_GRADLE_PROJECT_*`; `local.properties` es un archivo del plugin de Android,
pensado para `sdk.dir`, y nada lo exponía como propiedad del proyecto. Medido
con el mismo archivo y el mismo keystore, antes y después del arreglo: sin él
`assembleRelease` se detenía diciendo que faltaban las cuatro propiedades —y el
propio mensaje devolvía a `local.properties`—; con él compila. Ahora
`app/build.gradle.kts` lo lee explícitamente, y **una propiedad en blanco cuenta
como ausente**, para que dejar el archivo preparado con las contraseñas vacías
falle con el mensaje de las cuatro en vez de crear una firma con contraseña
vacía.

El arreglo vive en `app/build.gradle.kts` y no en `buildSrc/Properties.kt`, que
es donde está el ayudante, para no abrir territorio nuevo en §4.7. Consecuencia:
**`jellyfin.version` sigue sin leerse de `local.properties`** y va por el entorno
o por `-P`, que es como la documenta §8.

**Y si falta alguna, la compilación de release ahora se detiene** con los cuatro
nombres en el mensaje. Antes no: `signingConfigs` solo crea la configuración
cuando están las cuatro, `findByName("release")` devolvía `null` sin decir nada
y salía un AAB de 100 MB sin firmar que parecía bueno y moría en la consola de
Play media hora después.

**La clave se genera con 25 años de validez como mínimo**, que es lo que
recomienda la documentación oficial de Android: con la misma clave se firman
todas las actualizaciones durante la vida de la app, y una clave caducada no se
puede sustituir si no hay Play App Signing. El comando lo ejecuta Edgar, para
que la contraseña no pase por aquí:

```bash
keytool -genkeypair -v -keystore palomera-subida.jks -storetype PKCS12 \
  -alias palomera -keyalg RSA -keysize 4096 -validity 10950 \
  -dname "CN=Edgar Abel Martinez Camara, O=Kataliziador, C=MX"
```

**Hecho el 01-nov: la clave de producción existe.** Lo ejecutó Edgar y la
contraseña no ha pasado por ningún chat. Leído del propio almacén el 04-nov con
`keytool -list -v`, no supuesto:

| | leído |
|---|---|
| alias | `palomera` |
| titular | `CN=Edgar Abel Martinez Camara, O=Kataliziador, C=MX` |
| creada | 01-nov-2026 |
| vigencia | hasta el **24-oct-2056** — 30 años, por encima de los 25 que pide la documentación de Android |
| clave | **RSA de 4096 bits**, firma `SHA384withRSA` |
| las cuatro propiedades | puestas en `local.properties`, que está en `.gitignore` |

Con eso, `assembleRelease` ya no se detiene en la guarda de firma y el AAB sale
firmado con la clave de verdad.

**Lo que esto convierte en urgente, y no está hecho:** el archivo vive en
**una sola máquina**, que es un contenedor. §1 pide «copia en un segundo sitio
que no sea la misma máquina ni la misma cuenta» y esa copia **no existe
todavía**. Hasta que exista, un disco perdido es la ficha perdida.

Lo que la rescata es la segunda decisión de §1: **con Play App Signing esta
clave es la de *subida*, y una clave de subida sí se puede sustituir.** El
nombre del archivo —`palomera-subida.jks`— ya dice que ésa es la intención.
Conviene activarlo en el primer envío, que es cuando se decide; después
también se puede, pero entonces hay que pedirlo.

**Y el keystore desechable sigue existiendo para lo que servía:** las
compilaciones de verificación se firmaban con uno
—`CN=solo-para-validar-local, O=NO-PUBLICAR`, un año de validez— que vivía en el
directorio temporal de la sesión y desaparecía con ella. Era imposible
confundirlo con la de producción, que es justo por lo que la tabla de §8 del
29-oct lo nombra: aquel AAB **no era publicable y lo decía en su certificado**.
El que se construya ahora sí lo es, y por eso hay que leer la firma otra vez
antes de subir.

### Y un dato de la consola decide cuándo hace falta la clave

**Escrito el 30-oct porque hasta hoy no estaba en ningún sitio**, y es lo que
más manda sobre el calendario de todo el proyecto.

Google exige a los desarrolladores **con cuenta personal creada después del 13
de noviembre de 2023** completar una **prueba cerrada con 12 probadores
inscritos durante 14 días seguidos** antes de poder pedir acceso a producción
(verificado el 30-oct en la ayuda de Play Console, `answer/14151465`; la página
acota el requisito a las cuentas personales y **no menciona las de
organización**, así que la exención es por omisión y no por una frase que lo
diga).

El dato que lo decide es **el tipo de cuenta**, y se lee en un minuto:
Play Console → *Configuración* → *Detalles de la cuenta de desarrollador*.

| si la cuenta es | lo que implica |
|---|---|
| **de organización** | nada está en reloj. La clave puede ser lo último, y el orden es: validar en pantalla → clave → envío |
| **personal** | hay **14 días de calendario que no se pueden comprar**, y 12 personas con cuenta de Google que tienen que inscribirse y dejar la app puesta. La clave pasa a ser lo **primero**, porque sin ella no hay AAB que subir y el reloj no arranca |

**El reloj corre sobre la vía, no sobre el producto acabado.** Una prueba
cerrada se puede ir actualizando mientras los 14 días pasan, así que esperar a
tener el motor afinado para subir la primera versión a la prueba cerrada es
regalar días. Lo que sí conviene afinar antes es el **envío a producción**
(§7), que es otra cosa.

**La regla aplica, y las dos mitades de la condición están comprobadas.** La
cuenta es **personal** y se creó el **2 de junio de 2026** —fecha del cargo de
la cuota de registro, que se paga una sola vez el día del alta—, o sea
posterior al 13-nov-2023. Así que hay 12 probadores y 14 días por delante.

### Y los 14 días son el instrumento que llevamos un mes echando de menos

**Esto es lo que invierte el signo del requisito.** §7 de este documento dice
que publicar es el instrumento de medida de la ZTE B866V2, y §9 de `CLAUDE.md`
dice que **todo lo medido en el proyecto viene de un solo modelo**. La prueba
cerrada **se reparte por Play**, así que una ZTE puede instalarla: los 14 días
no son espera, son la primera medida en el hardware mayoritario del cliente, y
llegan **antes** del envío a producción en vez de después.

La condición es que la cuenta de Google **que esté iniciada en la caja** sea
una de las inscritas. No vale inscribir un correo y probar con otro.

**Conviene inscribir 14 o 15, no 12 justos.** Las fuentes no se ponen de
acuerdo en si una bajada momentánea por debajo de 12 reinicia la ventana —unas
dicen que sí y otras que no—, y el precio de no averiguarlo por las malas son
dos correos más.

### Pasar la cuenta a organización: sí, pero no para ahorrar los 14 días

Preguntado el 30-oct, y la respuesta corta es que **convertir es más lento que
cumplir**. Los números, leídos ese día en las fuentes oficiales:

| | plazo |
|---|---|
| prueba cerrada de 12 probadores | **14 días de calendario**, en paralelo con todo lo demás |
| D-U-N-S por la vía gratuita | hasta **30 días hábiles** (~6 semanas), según Dun & Bradstreet |
| D-U-N-S acelerado | **8 días hábiles** garantizados, de pago (~229 USD, sin confirmar en la web de D&B) |
| verificación de Google tras enlazar el perfil | **sin plazo publicado** |

Y hay un hueco que ninguna fuente cierra: **nadie documenta si una cuenta
convertida queda exenta.** Leídas el 30-oct las tres páginas que podrían
decirlo —el requisito (`answer/14151465`), la de elegir tipo de cuenta
(`13634885`) y la de mantener los datos al día (`13634888`)—, el requisito
**sólo nombra a las cuentas personales creadas después del 13-nov-2023**, no
menciona las de organización, **no enuncia ninguna exención** y no dice una
palabra sobre cambiar de tipo. La de elegir tipo de cuenta ni menciona las
pruebas, y además afirma que «las cuentas personales y de organización tienen
acceso a la misma funcionalidad básica».

**Con ese texto caben dos lecturas, y las dos son defendibles:**

- que la regla describe **el estado** de la cuenta, y al dejar de ser personal
  deja de aplicar;
- que describe **su origen** —«cuentas personales *creadas* después de…»—, y la
  fecha de creación no se puede cambiar: esta cuenta se creó personal el
  2-jun-2026 y eso ya no se deshace.

**Y la pregunta no la cierra ningún documento, la cierra Console**, que es
quien pone la puerta al pedir acceso a producción y lleva la cuenta de los
probadores. O sea que la respuesta se ve **después** de convertir, y convertir
son 4 a 8 semanas: **no se puede usar para planificar.** Por eso la decisión no
es «¿queda exenta?» sino «¿apuesto 4 a 8 semanas a una lectura de una frase,
cuando la alternativa son 14 días que puedo arrancar hoy y que además traen la
medida de la ZTE que no tengo?».

**Las dos estrategias no se estorban:** los días ya acumulados no se pierden al
convertir, y si al convertir la puerta desaparece, se pide producción antes y
el test hecho no se tira —Google pregunta por la interacción de los probadores
en ese mismo formulario—. Arrancar la prueba hoy domina en los dos escenarios.

**Lo que sí justifica la conversión por su cuenta**, independientemente del
reloj: la razón social existe, la ficha publica el **nombre legal y el correo**
del desarrollador —el domicilio es obligatorio y las páginas de Google no
dicen con claridad si se publica, aunque hay desarrolladores que lo han visto
en «Acerca del desarrollador»—, y una organización **sobrevive a que una
persona se vaya**, que es el mismo argumento que §8 ya usa para que la oferta
de código de la GPL-2.0 viva bajo una organización en GitHub y no bajo una
cuenta personal.

**Dos cuidados.** El cambio es **de un solo sentido**: no se puede volver a
individual sin crear otra cuenta y transferir las apps. Y toca el perfil de
pagos, así que conviene **no hacerlo durante la revisión del primer envío**,
donde una verificación pendiente puede bloquear.

**Cuánto tarda la conversión, por tramos** (preguntado el 30-oct). El total es
**inferido**: dos tramos tienen plazo oficial y los otros dos no lo publica
nadie, así que la suma es una estimación y no una medida.

| tramo | plazo | de dónde sale |
|---|---|---|
| que la cuenta individual esté verificada y sin avisos pendientes | previo, hoy desconocido | guía de terceros |
| **D-U-N-S, vía gratuita** | «**hasta 30 días**, planifica con antelación» | la ayuda de Play, oficial |
| D-U-N-S, vía acelerada | **8 días hábiles** garantizados, de pago | Dun & Bradstreet, oficial |
| perfil de pagos de organización, verificado | «unos días, hasta ~5» | blogs, **no oficial** |
| que Google lo enlace y reverifique | **sin plazo publicado** | — |
| que el dato de D&B llegue a Google | «de días a semanas» | fuente de terceros |

Sumando: **4 a 8 semanas por la vía gratuita, 2 a 3 pagando.** Las dos son más
que los 14 días, así que la conversión **no está en el camino crítico** una vez
la prueba cerrada esté corriendo.

**Lo que hay que acertar no es la velocidad, es el nombre.** Los datos del
perfil de pagos tienen que **coincidir con el registro de Dun & Bradstreet**; si
divergen, Console enseña un aviso con fecha límite y la cuenta puede quedar
restringida.

### Y la entidad está decidida: la cuenta se queda personal

**Decidido el 30-oct.** Edgar tributa en México **con su propio nombre**, como
persona física; no hay sociedad mexicana detrás de «Kataliziador».

Eso deshace el motivo por el que valía la pena convertir. La cuenta de
organización exige el **nombre legal de la organización**, y si el nombre legal
es el suyo, **la ficha publica su nombre igual**. Se pagaría de 4 a 8 semanas y
la decisión de un solo sentido por un cambio de etiqueta, sin ganar lo único
que de verdad compraba: sacar el nombre personal de una página pública.

Lo que queda, entonces:

- **la cuenta se queda personal**, y los 14 días se cumplen. No hay apuesta que
  hacer sobre las dos lecturas de arriba;
- **«Kataliziador» es un nombre comercial, no una sociedad.** Sirve como
  nombre visible de desarrollador y como `O=` del certificado de subida —ese
  campo es una etiqueta de un certificado autofirmado, no una afirmación
  registral— pero **no sirve donde hace falta una persona identificable**.
  **Comprobado el 30-oct: Console lo aceptó.** El «Nombre del desarrollador»
  de una cuenta **personal** puede ser un nombre comercial distinto del nombre
  legal; eso no lo decía ninguna de las páginas que leí, lo contestó la propia
  consola al ponerlo. Lo que **sigue sin saberse** es si el nombre legal asoma
  además en «Acerca del desarrollador» de la ficha, y eso sólo se ve con una
  ficha publicada — se mira en el primer envío;
- **y de ahí salió un defecto que no era de Play, ya corregido:** el aviso de
  privacidad nombraba responsable a «**Kataliziador LLC**», que no existe. El
  propio documento ya avisaba de que había que revisar si «LLC» era la figura
  correcta para una responsable domiciliada en México; no lo era. Ahora dice
  **Edgar Abel Martínez Cámara, quien opera bajo el nombre comercial
  Kataliziador**, con su domicilio, que es lo que la LFPDPPP pide de una
  persona física. **Se cambió en los dos sitios**: `AVISO_PRIVACIDAD.md` y
  `docs/privacidad.md`, que es de donde sale la página publicada que la ficha
  exige — corregir sólo el primero habría dejado la mentira en la URL que lee
  el revisor;
- **si algún día existe una sociedad**, convertir sigue estando disponible y
  entonces sí compra algo. No hay que decidirlo hoy.

El `-dname` de la clave de firma lleva por tanto
`CN=Edgar Abel Martinez Camara, O=Kataliziador, C=MX` —**sin acentos a
propósito**: ese campo viaja en un certificado X.509 y un acento mal codificado
ahí es un problema que no se puede arreglar después—, no una sociedad que no
existe. Y da menos miedo de lo que parece: con
Play App Signing ese certificado es el de **subida**, no el que ven los
usuarios, y es sustituible si se pierde. Lo que no se puede perder es el acceso
a la cuenta.

Nota: la ayuda de Play advierte de **terceros que cobran por conseguir el
número**, que es gratis. La vía acelerada de D&B no es uno de esos
intermediarios —es D&B— pero tampoco hace falta pagarla si la conversión ya no
compra calendario.

**Decisión:** correr los 14 días ya —lo que adelanta la clave de firma a hoy—
y pedir el D-U-N-S por la vía gratuita en paralelo. Cuando llegue, convertir;
a esas alturas la conversión ya no compra calendario, compra identidad. Una
prueba cerrada ya cumplida no se invalida por convertir después, y conviene
**no** convertir durante la revisión del primer envío.

---

## 2. Lo que ya está hecho en el código

No hay que volver a tocarlo. Está aquí para no repetir trabajo ni dudar.

| | Estado |
|---|---|
| `applicationId` propio | `mx.kataliziador.palomera` |
| Nombre e icono propios | «Palomera», logotipo, icono y banner en vector, sin rastro de Jellyfin (§8) |
| PNG de icono, banner y logo de marca | generados desde esos vectores (`herramientas/marca/`) |
| `LEANBACK_LAUNCHER` | declarado, junto al `LAUNCHER` normal |
| `leanback`, `touchscreen`, `faketouch`, `microphone` | los cuatro `required="false"` |
| `targetSdk` | 36 |
| `minSdk` | 21 |
| 64 bits | el AAB trae las cuatro ABIs, `arm64-v8a` entre ellas |
| `debuggable` en release | ausente |
| Avisos legales | «no afiliado al proyecto Jellyfin» y licencia GPL-2.0, en Información |

**Sobre las ABIs:** no hay NDK ni compilación nativa **propia** —se fue con la
extensión FFmpeg (§6)—, así que el bundle reparte las cuatro arquitecturas solo
y el requisito de 64 bits se cumple por construcción. No hay nada que
configurar.

**Pero sí viaja código nativo ajeno, y pesa.** Este documento decía hasta el
14-oct que «la única nativa es `libandroidx.graphics.path`», y eso dejó de ser
cierto el 09-oct, cuando **libVLC** entró con M6. Medido sobre el AAB del
14-oct, contando el tamaño comprimido de cada entrada del bundle:

| | comprimido |
|---|---|
| AAB entero (las cuatro ABIs) | 104,2 MB |
| común, sin `lib/` | 17,2 MB |
| `lib/armeabi-v7a/` | 19,8 MB — de los cuales **19,5 son `libvlc.so`** |
| `lib/arm64-v8a/` | 22,6 MB |
| `lib/x86` / `lib/x86_64` | 20,7 / 23,9 MB |

**Lo que se descarga una caja es común + su ABI**, porque Play entrega un solo
split de arquitectura: **37,0 MB** en la Skyworth y en cualquier `armeabi-v7a`,
**39,8 MB** en una de 64 bits. El AAB de 104 MB no es lo que nadie baja.

Conviene tenerlo escrito porque el número asusta al verlo en la consola y
porque, si algún día se discute quitar libVLC, **ese es el ahorro real: 19,5 MB
de los 37** — y a cambio se perdería el MPEG-2 sin decoder de plataforma y el
desentrelazado por software, que es justo lo que hace funcionar `estrellassd`
en esta caja.

---

## 3. La versión, antes del primer envío

Hoy el proyecto compila como `0.0.0-dev.1`, `versionCode 1`. **Eso no se
publica.** Hay que fijarlo antes del primer AAB, porque el `versionCode` solo
puede subir: un número alto por accidente quema todos los menores para siempre.

**Y el peligro era el contrario del que parece.** Un AAB sin versión no falla
al construirse ni al subirse: Play acepta el `versionCode 1` tan contento, y lo
que se rompe es el envío *siguiente*, cuando ya no hay forma de volver a los
números por debajo de 100 ni de usar la convención `MAMIPAPR`. Desde el 16-oct
**el build se niega**: cualquier tarea con «Release» en el nombre y
`versionCode < 100` para la compilación con el mensaje que dice cómo fijarla
(`app/build.gradle.kts`, al lado de la guarda de la clave de firma, que lleva
ahí desde el 14-oct por el mismo motivo). Comprobado las dos ramas: sin la
variable el `bundleRelease` se detiene; con `-Pjellyfin.version=0.1.0-rc.1`
pasa de largo y llega a la guarda de firma.

**El esquema no hay que inventarlo: ya está escrito y comprobado.**
`buildSrc/.../VersionUtils.kt` deriva `versionCode = MAMIPAPR` de un semver, y
el semver sale de la propiedad `jellyfin.version` o de la variable de entorno
`JELLYFIN_VERSION` (en ese orden; `Properties.kt` mapea una a otra). Medido el
14-oct compilando de verdad y leyendo el manifiesto con `aapt2`:

```
JELLYFIN_VERSION=0.1.0-rc.1  ->  versionCode='10001' versionName='0.1.0-rc.1'
```

| candidato | `versionCode` |
|---|---|
| `0.1.0-rc.1` | 10001 |
| `0.1.0` | 10099 |
| `1.0.0-rc.1` | 1000001 |
| `1.0.0` | 1000099 |

**Lo único que decide Edgar es el número.** La recomendación es `0.1.0-rc.1`:
deja sitio por debajo para candidatas y por encima para todo lo demás.

**Y la trampa que parecía haber no existe.** `app/build.gradle.kts:142` define
`DEVELOPMENT = versionCode < 100`, así que al fijar una versión real se apaga
**también en depuración**, y durante un tiempo se temió perder con él el menú
de Diagnóstico en la caja de Edgar. Comprobado leyendo los tres usos que
quedan:

- el menú de Diagnóstico ya no depende de él, sino de `BuildConfig.DEBUG`
  (`LiveTvFragment.kt:334`, con el comentario que lo explica);
- `TelemetryService.kt:142` deja de añadir el volcado JSON crudo a los informes
  de fallo, que además van al Jellyfin del ISP y no a nosotros;
- `DeveloperPreferencesScreen.kt:43` esconde la casilla que activa el **módulo
  de reproducción nuevo**, que es justo lo que `CLAUDE.md` §4.4 prohíbe usar.

O sea que fijar la versión no cuesta nada y el tercer efecto es deseable.
Verificado en el `BuildConfig` generado: con `0.1.0-rc.1` sale `DEBUG = true`
y `DEVELOPMENT = false`, que es exactamente lo que se quiere.

---

## 4. Formulario de Seguridad de los datos

**Esto no es trámite: es una declaración y es nuestra responsabilidad**, porque
el editor somos nosotros (`CLAUDE.md` §8). Lo que la app manda hoy, y a dónde:

| Qué | A dónde | Para qué |
|---|---|---|
| `installId` — identificador opaco **por instalación** | registro propio | contar cajas |
| Informe de fallo si la app se cierra sola | **el Jellyfin del ISP**, no nosotros | diagnóstico |
| Modelo, fabricante, ABIs, RAM, versión de Android | registro propio | soporte |
| Inventario de decoders de vídeo | registro propio | elegir el motor por modelo |
| Diagnóstico de reproducción acumulado | registro propio | operar: qué falla y dónde |
| Canales cuyo audio no llegó normalizado, con su códec | registro propio | avisar al ISP de que ese canal se va a quedar mudo en algunas cajas (§2 del `CLAUDE.md`) |
| Host del servidor que escribió el abonado | registro propio | saber de qué ISP es |

Cómo se declara, y por qué:

- **Se recoge, no se comparte.** Va a un servicio nuestro y a nadie más —con
  una excepción que hay que declarar y que no habíamos mirado: **los informes
  de fallo del upstream van al servidor Jellyfin del propio ISP**
  (`clientLogApi.logFileUrl()`), activados de fábrica y desactivables en
  Ajustes. No llegan a nosotros, pero salen de la caja.
- Es **«Identificadores del dispositivo u otros»** por el `installId`, con
  finalidad de **funcionalidad de la app** y **análisis**.
- **No es opcional**: va siempre, así que se declara como obligatorio.
- **No hay datos personales ni actividad del abonado.** Está construido para
  que no los haya: se cuentan los canales que **fallaron**, sin marcas de
  tiempo, sin orden y sin duraciones individuales. De ahí no se reconstruye un
  historial de visionado. Esa frontera está en el diseño, no en la intención, y
  conviene no cruzarla sin volver a mirar este formulario.

### Los permisos que el formulario va a preguntar, y la tabla de arriba no cubre

La tabla dice lo que la app **manda**. El formulario pregunta además por lo que
los **permisos** permiten, y el manifiesto declara tres que no estaban escritos
aquí. Medidos el 14-oct sobre el AAB de `0.1.0-rc.1` con `aapt2 dump badging`, y
los tres **se usan de verdad**, así que ninguno se quita:

| permiso | quién lo usa | qué contestar |
|---|---|---|
| `RECORD_AUDIO` | la búsqueda por voz del upstream (`SearchVoiceInput.kt`, vía `SpeechRecognizer`) | **no se recoge**: el audio va al reconocedor del sistema y no llega a nosotros ni al Jellyfin del ISP |
| `WRITE_EPG_DATA` | `LeanbackChannelWorker.kt`, que escribe las filas «Siguiente» y los canales de vista previa del inicio de Android TV | **no se recoge**: se escribe en el proveedor de TV **de la propia caja** y no sale de ella |
| `READ_EPG_DATA` | lo añade `androidx.tvprovider` al fusionar manifiestos, para leer lo que acaba de escribir | igual que el anterior |

**Ninguno se puede quitar**, y la razón es el invariante de `CLAUDE.md` §4: los
tres sirven a funciones de VOD del upstream —buscar por voz y aparecer en el
inicio de Android TV—, así que retirarlos cambiaría el comportamiento de
películas y series. Que `android.hardware.microphone` esté declarado
`required="false"` es coherente: la voz es opcional, y en una caja sin micrófono
la app funciona igual.

Los otros permisos son de infraestructura y no tocan datos personales:
`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `WAKE_LOCK`,
`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`,
`RECEIVE_BOOT_COMPLETED` y el `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` que
genera AndroidX.

**Y las respuestas, pantalla por pantalla, están en `FICHA.md` §7**, listas
para marcar. Este apartado explica **por qué** cada una es la que es; aquél
dice **qué** se marca. Igual para el cuestionario de clasificación de
contenido, en `FICHA.md` §8.

**La política de privacidad es obligatoria** y necesita una URL pública
permanente. **Publicada el 29-oct** en
<https://kataliziador.github.io/palomera/privacidad>, desde el propio
repositorio con `herramientas/publicar-aviso.py`. **Redactada el 08-oct en
`AVISO_PRIVACIDAD.md`**, verificada campo
por campo contra el código y con un apéndice que liga cada frase a la línea que
la sostiene. Le faltan cinco datos que solo puede poner Edgar —razón social,
domicilio, plazo de conservación, correo de contacto y la fecha de
publicación— y publicarla. Tiene que decir, en español y sin rodeos, qué se recoge de lo de
arriba, para qué, cuánto se conserva y a quién escribir para pedir su
eliminación — eso último lo exige la LFPDPPP, y el `installId` basta para
identificar un envío.

Si algún día entra la capa de **datos de abonado** —quién vio qué—, este
formulario y esa política cambian, y hace falta contrato con el ISP. Hoy no
existe.

---

## 5. GPL-2.0: la oferta de código fuente

El fork es GPL-2.0, así que distribuirlo obliga a ofrecer el código. Lo más
barato y lo que ya hace todo el mundo: **un repositorio público** y su
dirección en la pantalla de Información y en la ficha.

No es opcional ni es un detalle legal menor: es la condición bajo la que se
puede distribuir esto.

**Cumplido el 29-oct.** Hasta ese día la pantalla de Información decía que el
código **existe** sin decir **dónde** —«disponible bajo sus respectivos
términos»—, y una oferta sin dirección no es una oferta.

El repositorio público es **<https://github.com/Kataliziador/palomera>**, con
el historial completo y el README reescrito: el que venía del upstream decía
«Jellyfin Android TV / Part of the Jellyfin Project» con su logotipo, y ésa
iba a ser la primera página que viera quien siguiera el enlace desde la app.

La dirección **no se escribió en la cadena**. Vive en
`BuildConfig.CLIENT_REPOSITORY` (`app/build.gradle.kts`) y la leen los tres
sitios que la necesitan: el aviso de licencias y la cabecera de los dos
informes que se suben al servidor del ISP, que hasta ese día apuntaban al
upstream. Ver `CLAUDE.md` §8.

**Está bajo una organización y no bajo una cuenta personal** porque la oferta
escrita de la GPL-2.0 debe seguir siendo válida **tres años** por cada binario
distribuido, y la dirección queda impresa dentro de cada APK instalado en una
caja que nadie va a actualizar a mano.

Lo que **sigue pendiente** de este apartado: etiquetar en el repositorio el
commit exacto de cada versión que se publique en Play. La oferta es del código
*correspondiente al binario*, y sin etiqueta nadie puede saber cuál es.

---

## 6. La ficha, y una decisión que no es técnica

- **Título: 30 caracteres, y el que este documento proponía no cabía.**
  «Palco — TV en vivo de tu proveedor» son **34**, y aquí ponía que cabe
  (corregido el 27-oct, contados con `len()` y el límite confirmado contra la
  [ayuda de Play Console](https://support.google.com/googleplay/android-developer/answer/113469);
  bajó de 50 a 30 en 2021, así que una guía de ASO que diga 50 está vieja).

  La cuenta que hay que hacer es: con un nombre de N caracteres y « — » de
  separador, quedan **27 − N** para el descriptor. Con un nombre de 8, eso son
  19: «TV de tu proveedor» entra, «TV en vivo de tu proveedor» no.

  **Y el descriptor va aquí, no en el nombre de la app.** El título de la ficha
  es donde se explica qué es esto; la etiqueta del lanzador es solo el nombre,
  y es la que no puede truncarse (§8).
- **Icono** 512×512 y **banner de TV** 1280×720: **ya generados**, en
  `herramientas/marca/png/`. Salen de los mismos vectores del APK con
  `herramientas/marca/generar.sh`, así que no hay una copia del dibujo que se
  pueda quedar atrás.

  Del icono hay **dos**, y hay que elegir. `palomera-icono-512.png` es el
  adaptativo tal cual: su símbolo vive en la zona segura **circular** de 66 dp
  sobre 108, porque un lanzador puede recortarlo en círculo. Play no recorta
  así, y ese icono se ve encogido en la tienda. `palomera-icono-512-ficha.png`
  es el mismo con el dibujo escalado hasta el cuadrado que Play respeta, y **es
  el que conviene subir**. El del APK no se toca: ahí la zona segura es real.
- **Capturas de TV**, mínimo una, 16:9. **No pueden ser de un canal
  reproduciendo.** Lo que se vería es emisión de un tercero —Milenio, Estrellas,
  HBO— y publicarla en una ficha de tienda es usar contenido ajeno en nuestro
  material comercial. Es el mismo motivo por el que las grabaciones de pruebas
  viven fuera del repositorio. Las capturas tienen que ser de **la interfaz**:
  la lista de canales con sus nombres y logos, la guía, la barra de canal sobre
  un fondo propio. Eso además se hace con la caja libre, no durante un remojo.
- **`fastlane/metadata/` no es nuestra ficha, y no hay que tocarla.** Son los
  títulos, descripciones y tres capturas **del upstream**, en cuarenta idiomas,
  que dicen «Jellyfin para Android TV» y enseñan la app de Jellyfin con su
  logotipo. No viajan en el APK, ningún flujo las usa y el único que publicaría
  está vetado por `repository_owner` (§8). Se quedan por el mismo motivo que la
  guía vieja de `CLAUDE.md` §4.5: borrarlas agranda el diff contra upstream sin
  ganar nada. **Lo que no se puede hacer es confundirlas con la ficha**: la
  nuestra está en `FICHA.md` y las capturas en `/home/proyectos/palomera-ficha/`.
- **Clasificación de contenido** y **público objetivo**: la app no tiene
  contenido propio, lo sirve el ISP.
- **Países**: México.
- **Instrucciones de acceso para el revisor — obligatorias, y ahora más.**
  Desde el 27-oct la primera pantalla pide **llamar al proveedor y dictarle un
  código** (§8 de `CLAUDE.md`). Un revisor de Google no puede hacer eso, así
  que si no se le dice cómo entrar, rechaza la app por no poder probarla.

  En el campo de instrucciones del envío va, literalmente: la dirección del
  servidor de pruebas, y que **pulse «Usar contraseña»** en la pantalla de
  activación para escribir usuario y clave. Ese botón está ahí a propósito y no
  se quita (§8): mientras un site no tenga panel de abonados instalado, es
  también el único camino de alta que no mete la caja como administrador.

**La decisión que no es técnica, y el 01-nov dejó de ser una incógnita.** El
nombre estaba verificado **solo contra el buscador de las tiendas** —Play México
y App Store México, las dos limpias—, y eso no es una búsqueda de marcas. Hecha
ya la del IMPI, en MARCANET (`acervomarcas.impi.gob.mx:8181`), por denominación
y **por fonética**, que es como examina el Instituto:

| | leído el 01-nov-2026 |
|---|---|
| «PALOMERA» por denominación | **10 registros**, en clases 21, 29, 30, 35 y 44. **Ninguno en 38 ni 41** |
| fonética en clase 38 | 285 resultados; **dos** contienen la raíz |
| fonética en clase 41 | 298 resultados; seis contienen la raíz, **ninguno es «Palomera» a secas** |

**El que importa: «LA PALOMERA», expediente 3666237, clase 38.**

| | |
|---|---|
| servicios | **«SERVICIOS DE TELECOMUNICACIONES.»** — el encabezado entero de la clase, la reclamación más ancha posible |
| presentada | **16/07/2026**; publicada el 23/07/2026 |
| número de registro | **vacío** |
| fecha de concesión | **vacía** → es una **solicitud en trámite**, no un registro concedido |
| titular | CONSORICIO GARLAV S.A. DE C.V., Mérida, Yucatán |
| códigos de Viena | claquetas, palomitas de maíz, películas → una marca de cine |

El correo de contacto del expediente es del dominio `sipse.com.mx`, que es un
grupo de medios yucateco; **que el titular sea ese grupo es inferido del
dominio, no leído del expediente**.

**El segundo, «CINE PALOMERO» (registro 1567228, clase 38), está vencido:**
presentado el 26/06/2015, concedido el 26/08/2015 y con **vigencia hasta el
26/06/2025**, o sea hace más de un año. Una renovación tardía todavía cabría y
MARCANET podría no reflejarla, así que se da por caído **con esa reserva**.

**Qué significa y qué no**, y conviene separarlo porque son dos riesgos
distintos:

- **No hay hoy ningún derecho concedido que impida usar el nombre.** Google
  actúa sobre quejas de titulares de marcas **registradas**; una solicitud en
  trámite no da esa palanca. Publicar hoy no choca con nada vigente.
- **Pero «Palomera» probablemente ya no es registrable en clase 38 en México.**
  La solicitud de GARLAV es anterior a cualquiera nuestra y el IMPI cita de
  oficio. Y ahí se cae el motivo por el que `CLAUDE.md` §8 eligió este nombre:
  «arbitraria para un servicio de televisión, que es la clase más fácil de
  registrar y de defender». Si no se puede registrar, esa ventaja desaparece.
- **Y si a GARLAV se la conceden**, un grupo de medios tendrá «LA PALOMERA»
  para servicios de telecomunicaciones en México y entonces sí podría quejarse
  a Play. El nombre visible se cambia; **el paquete no**.

**Esto no es una opinión legal.** Es una búsqueda en el registro público, hecha
con el instrumento que usa el examinador, y dice dónde mirar; quién gana un
conflicto lo decide el IMPI. La clase 41 —entretenimiento— sí parece libre para
«Palomera» a secas, y si hay que pelear o registrar algo, ése es el dato que un
abogado querrá primero.

**Decidido el 01-nov, por Edgar, con el hallazgo delante: se sigue con Palomera
y se envía.** El razonamiento, para que no se vuelva a discutir sin dato nuevo:

- hoy **no hay ningún derecho concedido** que lo impida, así que el envío no
  choca con nada;
- el peor caso realista —que a GARLAV se la concedan y se queje a Play— se
  arregla **cambiando el nombre visible**, que sí se puede cambiar. El paquete
  no, y el paquete no es lo que un titular de marca hace valer: no se le enseña
  a nadie salvo en la URL de la ficha;
- lo que se pierde es registrarlo en clase 38, y eso **no bloquea publicar**;
- y el reloj de los 14 días es la restricción que manda (§2). Parar días por un
  riesgo recuperable, para ganar un registro que no hace falta para enviar, sale
  caro.

**Lo que queda abierto a propósito, y no bloquea:** preguntar a un abogado de
marcas por el registro en **clase 41**, que la búsqueda de arriba deja libre
para «Palomera» a secas, y si conviene vigilar u oponerse al expediente 3666237.
Eso se hace en paralelo al envío, no antes.

Falta todavía que el título esté libre en la Play Console, y a mano en
Samsung, LG y Roku, que no tienen buscador público alcanzable. Si estuviera
tomado se cambia el nombre visible sin tocar el paquete, pero el paquete ya
lleva la palabra: `mx.kataliziador.palomera` es irreversible desde el primer
envío (§1).

---

## 7. Cómo publicar sin exponer a nadie

La ficha es pública, pero **nadie instala lo que nadie conoce**. El primer
envío puede funcionar como prueba privada: se publica, se instala en una ZTE,
se mira lo que reporta, se corrige —por `deviceOverrides` si basta, o con otra
versión— y solo entonces el ISP empieza a mandar gente.

Dos cosas a tener presentes:

- **Cada iteración pasa por revisión**, días en vez de segundos por `adb`. Eso
  cambia cómo hay que trabajar: conviene llegar al primer envío con el motor
  afinado, no iterar contra Play.
- Cuando el ISP empiece a repartir, el **despliegue escalonado** limita la
  exposición.

---

## 8. Lista de comprobación de cada envío

```bash
JELLYFIN_VERSION=0.1.0-rc.2 ./gradlew :app:bundleRelease
```

La variable es obligatoria y **el build la exige**: sin ella el
`bundleRelease` se detiene antes de compilar nada, en vez de entregar un
`versionCode 1` publicable (§3).

1. El AAB sale en `app/build/outputs/bundle/release/` y se llama
   `palomera-v<versión>-release.aab`. **Si hay otro AAB más viejo al lado, se
   borra**: el riesgo real de este paso es subir el archivo equivocado
2. `versionCode` mayor que el del envío anterior
3. `python3 herramientas/comprobar.py` sale en verde. Son **nueve**
   comprobaciones, no las dos de §4.7: el territorio `a)`, el camino de VOD
   `b)`, el cable de los interruptores `c)`, las pruebas de unidad `d)`, la
   confianza TLS de cada conexión `e)`, que ningún idioma llame Jellyfin a la
   app `f)`, que no lo haga tampoco un literal del código ni una cadena viva
   de `values/` `g)` **(nueva el 30-oct)**, que no haya ninguna dirección de
   servidor escrita en el repositorio `h)` y que no quede código muerto en lo
   nuestro `i)` **(las dos nuevas el 04-nov)**.

   **Aquí ponía «siete» y se quedó atrás el mismo día en que se añadieron las
   dos últimas.** Importa más de lo que parece: esta lista es lo que alguien
   lee antes de subir, y una lista que nombra menos comprobaciones de las que
   hay enseña a dar por bueno un verde incompleto.
3 bis. **`python3 herramientas/comprobar-aab.py <el AAB>` sale en verde**
   **(nuevo el 04-dic)**. Mira el artefacto, no el árbol: que traiga el mapeo
   de R8, que R8 haya ofuscado código nuestro, que `LibVLC` y las
   excepciones del diagnóstico sigan con su nombre, y que esté lo que el
   código nativo de libVLC busca por nombre. Existe porque Play avisó
   sobre el `rc.6` de que el DEX iba sin optimizar (ofuscación 1 %); si sale
   en rojo, el AAB **no se sube**: o R8 no corrió, o falta una regla en
   `app/proguard-rules.pro`, y eso es un canal sin imagen o un diagnóstico
   ilegible que sólo aparecería en producción
4. La entrada correspondiente está escrita en `LIVETV_LOG.md`
5. **El commit se etiqueta en el repositorio público** con la misma versión
   (`v0.1.0-rc.1`). La oferta de la GPL-2.0 es del código **correspondiente al
   binario**, y sin etiqueta nadie puede saber cuál lo produjo (§5).

   **Empujar esa etiqueta no dispara nada, y conviene saberlo antes de
   dudarlo:** el upstream trae un flujo `app-publish.yaml` que arranca con
   `push: tags: v*`, pero lleva `if: contains(github.repository_owner,
   'jellyfin')` y el nuestro es `Kataliziador`. Comprobado leyéndolo el 04-nov
6. **Las capturas de la ficha corresponden a esta versión.** Para `rc.2` se
   cumple sin rehacerlas, y es comprobable y no una suposición: su árbol de
   código es el mismo que el de `rc.1` —entre los dos sólo hay commits de
   documentos— y los artefactos se diferencian en 37 y 15 bytes de sello de
   tiempo y firma. Si entre dos versiones hubiera **una** línea de interfaz,
   esto no valdría. Es nuevo en la
   lista y está aquí porque ya falló una vez: tres de las cuatro se quedaron
   describiendo una interfaz que había cambiado dos días antes, y el revisor
   compara la foto con lo que ve. Se rehacen con
   `python3 -I herramientas/capturar-ficha.py` (`FICHA.md` §5)

### Lo verificado el 05-nov sobre `0.1.0-rc.2`, árbol de `b7472f428`

**Reemplaza a la tabla del 29-oct**, que describía un artefacto firmado con el
keystore desechable. Ésta es la primera lectura de un AAB **publicable**.

Construido de verdad —`assembleRelease` y `bundleRelease` con
`JELLYFIN_VERSION=0.1.0-rc.2`— y leído con `aapt2 dump badging`,
`aapt2 dump strings` y `apksigner verify`, no supuesto:

| | leído |
|---|---|
| paquete | `mx.kataliziador.palomera` |
| versión | `versionCode='10002' versionName='0.1.0-rc.2'` |
| etiqueta | `Palomera` |
| `minSdk` / `targetSdk` | 21 / 36 |
| lanzadores | `LAUNCHER` y `leanback-launchable-activity`, los dos |
| `uses-feature-not-required` | `leanback`, `touchscreen`, `faketouch`, `microphone` y `wifi` |
| `uses-implied-feature` | **ninguna** — es lo que mantiene la ficha visible para una caja sólo-Ethernet (§4.7) |
| ABIs | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` |
| `debuggable` | ausente |
| **firma** | **`CN=Edgar Abel Martinez Camara, O=Kataliziador, C=MX`**, SHA-256 `e70dc8df…` — la misma huella que el almacén de §1 |
| APK / AAB | 101,2 MiB / 99,6 MiB  (`106 164 861` / `104 457 656` bytes) |

**Lo que de verdad se baja una caja**, medido sumando el tamaño comprimido de
cada entrada del bundle, porque Play entrega común + un solo split de
arquitectura:

| | se baja |
|---|---|
| común, sin `lib/` | 16,5 MiB |
| `armeabi-v7a` (la Skyworth) | **35,3 MiB** |
| `arm64-v8a` | **38,0 MiB** |
| `x86` / `x86_64` | 36,2 / 39,3 MiB |

El AAB de ~100 MiB no es lo que nadie baja, y conviene recordarlo porque el
número asusta en la consola.

**Aquí decía «y es ~5 MB menor que el del 29-oct (106,1 / 104,4)». Era falso,
y el error era de unidades** (corregido el 05-nov al compilar `rc.2`). Los
`101,2 / 99,6` de la tabla de arriba son **MiB** y los `106,1 / 104,4` del
29-oct son **MB**: son el mismo par de archivos contados de dos maneras.
`104 457 641` bytes son 99,6 MiB **y** 104,5 MB a la vez. No bajó nada.

Medido comparando los bytes del artefacto del 04-nov con los del `rc.2`:
`106 164 824` contra `106 164 861` en el APK y `104 457 641` contra
`104 457 656` en el AAB — **37 y 15 bytes**, que son el sello de tiempo y la
firma. Las cinco cifras de la tabla de descarga salieron idénticas.

**La lección no es la aritmética, es la forma de la afirmación.** La frase
vieja decía «no se ha buscado la causa» y se daba por prudente, cuando el
fenómeno **no existía**: declarar ignorancia sobre la causa de algo que no ha
pasado suena honesto y no lo es. Antes de preguntarse por qué cambió un
número, hay que comprobar que cambió, y en bytes. **De aquí en adelante los
tamaños de esta tabla se escriben en MiB y con los bytes al lado.**

**Cuatro cadenas comprobadas dentro del artefacto**, porque un arreglo sólo
vale si llega al APK que se publica:

| | en el release |
|---|---|
| «Bienvenido a Jellyfin» | **0 apariciones**, en los 65 idiomas |
| «Te damos la bienvenida a Palomera» | presente |
| «De quién es el contenido» | presente |
| «Código fuente» | presente |

**Lo que falta para que este AAB se pueda subir**, y no es del artefacto:

1. **la copia de la clave de firma fuera de esta máquina** (§1). Hoy vive sólo
   aquí, y aquí es un contenedor;
2. ~~empujar el código y etiquetar este commit~~ **hecho el 05-nov**:
   `v0.1.0-rc.2` sobre `b7472f428`, empujada. La oferta de la GPL-2.0 va
   impresa dentro del APK y apunta a `github.com/Kataliziador/palomera`: es
   una oferta del código **correspondiente al binario**, válida tres años por
   cada caja, y sin etiqueta nadie puede saber cuál lo produjo.

   **Y así se descubrió que la etiqueta `v0.1.0-rc.1` no servía para eso.**
   Estaba empujada desde el 01-nov sobre `f2d888aa7`, un commit que **nunca
   produjo un AAB**: el artefacto llamado `rc.1` se compiló el 04 y 05-nov
   sobre un árbol cuatro commits posterior. No se distribuyó nada, así que no
   se incumplió nada; pero la etiqueta decía ser lo que no era, y es
   exactamente el fallo que este apartado existe para evitar. La regla, dicha
   del revés: **se etiqueta después de compilar y verificar, nunca antes**;
3. **los cinco datos del aviso de privacidad** (§4), que sólo puede poner
   Edgar;
4. **el título libre en la Play Console** (§6).
