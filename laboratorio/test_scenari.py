"""Prove delle trasformazioni degli scenari (nessuna rete, nessun database).
Uso:  python -m unittest test_scenari -v
"""
import tempfile
import unittest
from datetime import date
from pathlib import Path

import scenari as sc

VENDITE = [
    "00001;1;2026-11-09 09:04:00;2100000084258;1;9,00;0,00;CARTA;C01",
    "00001;2;2026-11-09 09:04:00;2100000023264;2;24,93;0,00;CARTA;C01",
    "00002;1;2026-11-09 09:10:00;2100000114023;1;24,93;0,00;CONTANTI;C02",
    "00003;1;2026-11-09 09:30:00;2100000088560;1;4,00;0,00;CARTA;C01",
    "00004;1;2026-11-09 10:00:00;2100000088560;3;4,00;0,00;CARTA;C02",
]
INGRESSI = ["9;27", "10;52", "11;60", "12;44"]


def numeri(righe):
    return {r.split(";")[0] for r in righe}


class TrasformazioniTest(unittest.TestCase):
    def test_calo_tiene_scontrini_interi(self):
        out = sc.scala_vendite(VENDITE, 0.6, 7)
        self.assertEqual(len(numeri(out)), round(4 * 0.6))
        for n in numeri(out):                       # ogni scontrino tenuto conserva tutte le sue righe
            self.assertEqual([r for r in out if r.startswith(n)], [r for r in VENDITE if r.startswith(n)])

    def test_calo_e_ripetibile(self):
        self.assertEqual(sc.scala_vendite(VENDITE, 0.6, 7), sc.scala_vendite(VENDITE, 0.6, 7))

    def test_picco_triplica_gli_scontrini_con_numeri_nuovi(self):
        out = sc.scala_vendite(VENDITE, 3, 1)
        self.assertEqual(len(out), 3 * len(VENDITE))
        self.assertEqual(len(numeri(out)), 12)
        chiavi = [(r.split(";")[0], r.split(";")[1]) for r in out]
        self.assertEqual(len(chiavi), len(set(chiavi)))        # scontrino + riga mai ripetuti
        self.assertTrue(all(int(n) <= 99999 for n in numeri(out)))

    def test_fattore_non_intero_oltre_uno_rifiutato(self):
        with self.assertRaises(ValueError):
            sc.scala_vendite(VENDITE, 1.5, 1)

    def test_ingressi(self):
        self.assertEqual(sc.scala_ingressi(INGRESSI, 3), ["9;81", "10;156", "11;180", "12;132"])
        self.assertEqual(sc.scala_ingressi(INGRESSI, 1.5), ["9;41", "10;78", "11;90", "12;66"])
        self.assertEqual(sc.scala_ingressi(INGRESSI, 0.6), ["9;16", "10;31", "11;36", "12;26"])

    def test_scontrino_isolato(self):
        (riga,) = sc.scontrino_isolato(VENDITE[:1])
        campi = riga.split(";")
        self.assertEqual(campi, ["99999", "1", "2026-11-09 09:04:00", "2100000084258", "2", "10000,00", "0,00", "CARTA", "C01"])
        self.assertEqual(int(campi[4]) * float(campi[5].replace(",", ".")), 20000.0)

    def test_scontrino_isolato_oltre_il_prezzo_massimo(self):
        with self.assertRaises(ValueError):
            sc.scontrino_isolato(VENDITE[:1], importo=30000)


class CartellaTest(unittest.TestCase):
    def prepara(self):
        tmp = Path(tempfile.mkdtemp())
        for negozio in ("MI01", "MI02", "WEB01"):
            for giorno in sc.GIORNI:
                if negozio != "WEB01":
                    sc.scrivi_file(tmp / sc.nome_file("vendite", negozio, giorno), "vendite", VENDITE)
                    sc.scrivi_file(tmp / sc.nome_file("ingressi", negozio, giorno), "ingressi", INGRESSI)
        (tmp / "funnel_WEB01_20261109.csv").write_text("sessioni;prodotti_visti;aggiunte_carrello;checkout;pagamenti;ordini\r\n1;2;3;4;5;6\r\n")
        (tmp / "vendite_WEB01_20261109.csv").write_text("x")
        return tmp

    def test_chiusura_toglie_solo_i_due_file_del_negozio_nel_giorno(self):
        tmp = self.prepara()
        s = sc.costruisci_scenari("MI01")["chiusura"]
        esito = sc.trasforma_cartella(tmp, s)
        self.assertEqual(esito["rimossi"], 2)
        self.assertFalse((tmp / sc.nome_file("vendite", "MI01", sc.GIORNO_DI_CHIUSURA)).exists())
        self.assertFalse((tmp / sc.nome_file("ingressi", "MI01", sc.GIORNO_DI_CHIUSURA)).exists())
        self.assertTrue((tmp / sc.nome_file("vendite", "MI02", sc.GIORNO_DI_CHIUSURA)).exists())
        self.assertEqual((tmp / "vendite_WEB01_20261109.csv").read_text(), "x")      # il negozio online non si tocca

    def test_senza_file_riguarda_solo_l_ultimo_giorno(self):
        tmp = self.prepara()
        sc.trasforma_cartella(tmp, sc.costruisci_scenari("MI01")["senza-file"])
        self.assertFalse((tmp / sc.nome_file("vendite", "MI01", sc.ULTIMO_GIORNO)).exists())
        self.assertTrue((tmp / sc.nome_file("vendite", "MI01", sc.GIORNI[0])).exists())

    def test_file_scritti_con_crlf_e_intestazione(self):
        tmp = self.prepara()
        sc.trasforma_cartella(tmp, sc.costruisci_scenari("MI01")["picco"])
        testo = (tmp / sc.nome_file("vendite", "MI01", sc.GIORNO_DI_PICCO)).read_bytes().decode("utf-8")
        self.assertTrue(testo.startswith(sc.intestazione("vendite") + "\r\n"))
        self.assertTrue(testo.endswith("\r\n"))
        self.assertEqual(len(sc.leggi_file(tmp / sc.nome_file("vendite", "MI01", sc.GIORNO_DI_PICCO))), 3 * len(VENDITE))
        self.assertEqual(len(sc.leggi_file(tmp / sc.nome_file("vendite", "MI01", sc.GIORNI[0]))), len(VENDITE))  # altri giorni uguali

    def test_conversione_e_calo_non_toccano_il_giorno_di_riempimento(self):
        for nome in ("calo", "conversione"):
            tmp = self.prepara()
            sc.trasforma_cartella(tmp, sc.costruisci_scenari("MI01")[nome])
            self.assertEqual(sc.leggi_file(tmp / sc.nome_file("vendite", "MI01", sc.ULTIMO_GIORNO)), VENDITE)


if __name__ == "__main__":
    unittest.main()
