"""Controlla che i file prodotti dagli scenari rispettino le regole formali dell'import (fase 8).

Replica in Python le regole di SalesFileParser (non e' il codice vero dell'import): serve a scoprire un file
sbagliato prima di vederlo scartato dall'applicazione. Usa file reali gia' importati, se la cartella esiste:
    $env:RETAIL_CSV_REALI = "C:\\dev\\spring-boot-retail-analytics\\dati\\csv\\importati"
    python -m unittest test_formato_import -v
"""
import os
import re
import shutil
import tempfile
import unittest
from datetime import datetime
from pathlib import Path

import scenari as sc

CARTELLA = Path(os.environ.get("RETAIL_CSV_REALI", Path(__file__).resolve().parents[2] / "dati" / "csv" / "importati"))
DECIMALE = re.compile(r"^\d{1,7}(,\d{1,2})?$")


def ean_valido(ean: str) -> bool:
    if len(ean) != 13 or not ean.isdigit():
        return False
    somma = sum(int(c) * (1 if i % 2 == 0 else 3) for i, c in enumerate(ean[:12]))
    return str((10 - somma % 10) % 10) == ean[12]


def errori_vendite(righe, giorno):
    errori, viste, testate = [], set(), {}
    for n, riga in enumerate(righe, start=2):
        f = riga.split(";")
        if len(f) != 9:
            errori.append((n, "colonne")); continue
        if not re.fullmatch(r"\d{1,5}", f[0].strip()): errori.append((n, "scontrino"))
        if not re.fullmatch(r"\d{1,3}", f[1]) or not 1 <= int(f[1]) <= 999: errori.append((n, "riga"))
        try:
            quando = datetime.strptime(f[2], "%Y-%m-%d %H:%M:%S")
            if quando.date() != giorno: errori.append((n, "data diversa dal file"))
        except ValueError:
            errori.append((n, "data_ora")); continue
        if not ean_valido(f[3]): errori.append((n, "ean"))
        if not re.fullmatch(r"\d{1,9}", f[4]) or not 1 <= int(f[4]) <= 99: errori.append((n, "quantita"))
        if not DECIMALE.match(f[5]) or not 0 < float(f[5].replace(",", ".")) <= 10000: errori.append((n, "prezzo"))
        if not DECIMALE.match(f[6]) or float(f[6].replace(",", ".")) > float(f[5].replace(",", ".")) * int(f[4]): errori.append((n, "sconto"))
        if f[7] not in ("CONTANTI", "CARTA"): errori.append((n, "pagamento"))
        if not re.fullmatch(r"C\d{2}", f[8]): errori.append((n, "cassa"))
        if (f[0], f[1]) in viste: errori.append((n, "riga ripetuta"))
        viste.add((f[0], f[1]))
        testata = testata_di = (f[2], f[7], f[8])
        if testate.setdefault(f[0], testata) != testata_di: errori.append((n, "testata dello scontrino diversa"))
    return errori


def errori_ingressi(righe):
    errori = []
    for n, riga in enumerate(righe, start=2):
        f = riga.split(";")
        if len(f) != 2 or not f[0].isdigit() or not 0 <= int(f[0]) <= 23 or not f[1].isdigit():
            errori.append((n, riga))
    return errori


@unittest.skipUnless(CARTELLA.exists(), "cartella dei file reali non trovata (imposta RETAIL_CSV_REALI)")
class FileRealiTrasformatiTest(unittest.TestCase):
    def test_ogni_scenario_produce_file_validi(self):
        origini = sorted(CARTELLA.glob("vendite_MI01_*.csv"))[:3]
        self.assertTrue(origini, "nessun file vendite_MI01 di esempio")
        for scenario in sc.costruisci_scenari("MI01").values():
            for origine in origini:
                giorno_file = datetime.strptime(origine.stem.split("_")[2], "%Y%m%d").date()
                for tipo in sc.TIPI:
                    righe = sc.leggi_file(CARTELLA / origine.name.replace("vendite", tipo))
                    for giorno in (sc.GIORNO_DI_CHIUSURA, sc.GIORNO_DI_PICCO, sc.GIORNI[0], sc.ULTIMO_GIORNO):
                        nuove = scenario.trasforma(tipo, "MI01", giorno, righe)
                        if nuove is None:
                            continue
                        errori = errori_vendite(nuove, giorno_file) if tipo == "vendite" else errori_ingressi(nuove)
                        self.assertEqual(errori[:3], [], f"{scenario.nome} {tipo} {giorno}")

    def test_scontrino_isolato_valido(self):
        origine = sorted(CARTELLA.glob("vendite_MI01_*.csv"))[0]
        giorno = datetime.strptime(origine.stem.split("_")[2], "%Y%m%d").date()
        riga = sc.leggi_file(origine)[0]
        self.assertEqual(errori_vendite(sc.scontrino_isolato([riga]), giorno), [])


if __name__ == "__main__":
    unittest.main()
