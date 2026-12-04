#!/usr/bin/env python3
"""¿Este AAB se puede subir a Play? Lo que R8 tiene que haber dejado.

    python3 herramientas/comprobar-aab.py app/build/outputs/bundle/release/palomera-v<versión>-release.aab

Sale con 0 si cumple y con 1 si no, con una línea por cosa que falte.

Existe por el aviso de Play del 04-dic sobre el `0.1.0-rc.6`: «la
optimización de código DEX está por debajo de nuestro umbral», ofuscación
1 %, porque la compilación de producción no pasaba por R8
(`docs/superpowers/specs/2026-12-04-r8-design.md`). Mira tres cosas:

1. **El mapeo va dentro del AAB.** Sin él Play no puede desofuscar los
   informes de fallo, y es la señal de que R8 no corrió.
2. **R8 ofuscó código nuestro**: el mapeo renombra al menos una clase de
   `org.jellyfin.androidtv`. Un mapeo que no cambia nada es R8 con la
   ofuscación apagada, y el aviso volvería.
3. **Lo que se busca por nombre sigue con su nombre**: `LibVLC`, que
   `DeviceCapabilities` busca con `Class.forName` —renombrado, la app cree
   que no hay reproductor de respaldo y no lo dice—, y una excepción de
   Media3 como muestra de que las excepciones conservan el nombre que
   escribe el diagnóstico; y lo que `libvlcjni.so` busca por nombre al
   cargarse (`NOMBRES_JNI`), que es lo que la revisión final encontró roto.
"""

import sys
import zipfile
from pathlib import Path

MAPEO = "BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map"
CLASES_CON_NOMBRE = (
	"Lorg/videolan/libvlc/LibVLC;",
	"Landroidx/media3/datasource/HttpDataSource$HttpDataSourceException;",
)
# Lo que `libvlcjni.so` busca por nombre al cargarse (FindClass/GetMethodID,
# leído con `strings` en libvlc-all 3.6.5). Si R8 lo quita o renombra, la
# carga falla y `LibVLC.loadLibraries()` hace `System.exit(1)`: la app se
# cierra sin excepción al primer canal que vaya por libVLC. Es una muestra,
# no la lista entera: la regla que lo protege es
# `-keep class org.videolan.libvlc.** { *; }`.
NOMBRES_JNI = (
	"dispatchEventFromNative",
	"Lorg/videolan/libvlc/MediaPlayer$Title;",
	"Lorg/videolan/libvlc/interfaces/IMedia$Track;",
)
NUESTRO = "org.jellyfin.androidtv."


def _renombra_algo_nuestro(mapeo: str) -> bool:
	for linea in mapeo.splitlines():
		if not linea.startswith(NUESTRO) or " -> " not in linea:
			continue
		original, nuevo = linea.rstrip(":").split(" -> ", 1)
		if original.strip() != nuevo.strip():
			return True
	return False


def comprobar(aab: Path) -> list[str]:
	"""Lo que le falta a `aab` para subirse; vacío si cumple."""
	fallos: list[str] = []
	with zipfile.ZipFile(aab) as z:
		nombres = set(z.namelist())
		if MAPEO not in nombres or z.getinfo(MAPEO).file_size == 0:
			fallos.append(f"no trae el mapeo de R8 ({MAPEO}): R8 no corrió o no se empaquetó")
		elif not _renombra_algo_nuestro(z.read(MAPEO).decode("utf-8", "replace")):
			fallos.append("el mapeo no renombra ninguna clase de org.jellyfin.androidtv: "
			              "R8 corrió sin ofuscar, y Play volverá a dar el aviso")

		dex = b"".join(z.read(n) for n in sorted(nombres)
		               if n.startswith("base/dex/") and n.endswith(".dex"))
		if not dex:
			fallos.append("no hay base/dex/*.dex: esto no parece un AAB de la app")
		for descriptor in CLASES_CON_NOMBRE:
			if descriptor.encode() not in dex:
				clase = descriptor[1:-1].replace("/", ".")
				fallos.append(f"{clase} no está con su nombre en el DEX: R8 la renombró o la quitó "
				              "y falta una regla en app/proguard-rules.pro")
		for nombre in NOMBRES_JNI:
			if nombre.encode() not in dex:
				fallos.append(f"{nombre} no está en el DEX: el código nativo de libVLC lo busca por nombre "
				              "y sin él la app se cierra al reproducir con libVLC "
				              "(falta -keep class org.videolan.libvlc.** { *; })")
	return fallos


def main(argv: list[str]) -> int:
	if len(argv) != 2:
		print(__doc__.strip().splitlines()[0])
		print(f"uso: {argv[0]} <archivo.aab>")
		return 2
	aab = Path(argv[1])
	fallos = comprobar(aab)
	if fallos:
		for f in fallos:
			print(f"✗ {f}")
		print(f"\n{aab.name}: NO se sube")
		return 1
	print(f"✓ mapeo de R8 dentro\n✓ código nuestro ofuscado")
	for descriptor in CLASES_CON_NOMBRE:
		print(f"✓ {descriptor[1:-1].replace('/', '.')} con su nombre")
	print(f"✓ lo que el código nativo de libVLC busca por nombre ({len(NOMBRES_JNI)} muestras)")
	print(f"\n{aab.name}: cumple")
	return 0


if __name__ == "__main__":
	sys.exit(main(sys.argv))
