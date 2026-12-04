"""Pruebas de `comprobar-aab.py`.

    python3 -m unittest herramientas/test_comprobar_aab.py -v

Los AAB son zips armados aquí: lo que mira la herramienta es dónde está el
mapeo y qué cadenas trae el DEX, y eso se arma en dos líneas. La última prueba
usa el `rc.6` de verdad si sigue en la carpeta de salida.
"""

import importlib.util
import tempfile
import unittest
import zipfile
from pathlib import Path

AQUI = Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("comprobar_aab", AQUI / "comprobar-aab.py")
comprobar_aab = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(comprobar_aab)

RC6 = AQUI.parent / "app/build/outputs/bundle/release/palomera-v0.1.0-rc.6-release.aab"

DEX_BUENO = b"dex\n035\0" + b"\0".join(
    d.encode() for d in comprobar_aab.CLASES_CON_NOMBRE + comprobar_aab.NOMBRES_JNI)
MAPEO_BUENO = "org.jellyfin.androidtv.Foo -> a.b:\n    void bar() -> c\n"


class ComprobarAab(unittest.TestCase):
    def setUp(self):
        self._dir = tempfile.TemporaryDirectory()
        self.dir = Path(self._dir.name)

    def tearDown(self):
        self._dir.cleanup()

    def aab(self, dex: bytes = DEX_BUENO, mapeo: str | None = MAPEO_BUENO) -> Path:
        ruta = self.dir / "prueba.aab"
        with zipfile.ZipFile(ruta, "w") as z:
            z.writestr("base/dex/classes.dex", dex)
            if mapeo is not None:
                z.writestr(comprobar_aab.MAPEO, mapeo)
        return ruta

    def test_un_aab_sin_mapeo_falla(self):
        fallos = comprobar_aab.comprobar(self.aab(mapeo=None))
        self.assertTrue(any("mapeo" in f for f in fallos), fallos)

    def test_libvlc_renombrado_falla(self):
        dex = DEX_BUENO.replace(b"Lorg/videolan/libvlc/LibVLC;", b"La/b;")
        fallos = comprobar_aab.comprobar(self.aab(dex=dex))
        self.assertTrue(any("LibVLC" in f for f in fallos), fallos)

    def test_excepcion_renombrada_falla(self):
        dex = DEX_BUENO.replace(b"HttpDataSourceException", b"c")
        fallos = comprobar_aab.comprobar(self.aab(dex=dex))
        self.assertTrue(any("HttpDataSourceException" in f for f in fallos), fallos)

    def test_lo_que_llama_el_jni_de_libvlc_renombrado_falla(self):
        """El hallazgo de la revisión final del 04-dic: `libvlcjni.so` busca por
        nombre clases y métodos de `org.videolan.libvlc` (`MediaPlayer$Title`,
        `dispatchEventFromNative`…). Con solo `LibVLC` conservada, la comprobación
        daba verde y la app se cerraba al reproducir con libVLC."""
        dex = DEX_BUENO.replace(b"dispatchEventFromNative", b"a")
        fallos = comprobar_aab.comprobar(self.aab(dex=dex))
        self.assertTrue(any("dispatchEventFromNative" in f for f in fallos), fallos)

    def test_mapeo_sin_ofuscar_nada_falla(self):
        mapeo = "org.jellyfin.androidtv.Foo -> org.jellyfin.androidtv.Foo:\n"
        fallos = comprobar_aab.comprobar(self.aab(mapeo=mapeo))
        self.assertTrue(any("ofusc" in f for f in fallos), fallos)

    def test_un_aab_bueno_pasa(self):
        self.assertEqual(comprobar_aab.comprobar(self.aab()), [])

    @unittest.skipUnless(RC6.exists(), "el AAB rc.6 ya no está en la carpeta de salida")
    def test_el_rc6_real_falla(self):
        self.assertNotEqual(comprobar_aab.comprobar(RC6), [])


if __name__ == "__main__":
    unittest.main()
