# Reglas de R8 para la compilación de producción (encendida el 2026-12-04).
#
# Cada regla dice qué código la necesita. No se añade ninguna sin motivo, ni un
# -dontwarn en bloque: una regla de más esconde justo el fallo que solo aparece
# en release. El AAB se comprueba con herramientas/comprobar-aab.py.

# livetv/.../capabilities/DeviceCapabilities.kt busca el reproductor de
# respaldo con Class.forName("org.videolan.libvlc.LibVLC"). Renombrada, la app
# concluye que no hay libVLC y los canales que lo necesitan quedan sin imagen,
# sin ningún error.
-keep class org.videolan.libvlc.LibVLC

# El diagnóstico escribe el nombre de cada error: Media3LiveEngine.kt
# ("cause"), ConfigRepository.kt ("causa"), LiveLog.kt y LiberadorDeTele.kt.
# Ofuscado diría «a» y el registro dejaría de servir para operar.
-keepnames class * extends java.lang.Throwable

# Trazas de fallo con archivo y línea, legibles con el mapeo que viaja en el
# AAB. El nombre del archivo se reduce a «SourceFile» para no publicarlo.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# markwon-html 4.6.2 (util/MarkdownRenderer.kt, del upstream) referencia el
# tachado de commonmark-ext-gfm-strikethrough, una extensión opcional que la
# app no incluye. StrikeHandler comprueba si existe antes de usarla, así que
# su ausencia es la situación prevista, no un fallo. Lo pidió R8 en
# missing_rules.txt; es la única clase ausente.
-dontwarn org.commonmark.ext.gfm.strikethrough.Strikethrough
