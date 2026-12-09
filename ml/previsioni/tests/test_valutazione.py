import math

from previsioni.valutazione import mape, scegli, wape


def test_mape_esclude_gli_zeri():
    m, esclusi = mape([100, 200, 0], [110, 180, 5])
    assert math.isclose(m, (0.10 + 0.10) / 2) and esclusi == 1


def test_wape():
    assert math.isclose(wape([100, 200, 0], [110, 180, 5]), 35 / 300)


def test_tutti_zero():
    m, esclusi = mape([0, 0], [1, 1])
    assert math.isnan(m) and esclusi == 2

def test_scelta_richiede_di_vincere_su_mape_e_wape():
    assert scegli(0.17, 0.1766, 0.15, 0.16) == "modello"
    # caso reale delle vendite a 7 giorni con meteo (8/12/2026): MAPE a favore del modello, WAPE no
    assert scegli(0.1700, 0.1766, 0.1609, 0.1518) == "riferimento"
    assert scegli(0.18, 0.1766, 0.15, 0.16) == "riferimento"
    assert scegli(0.1766, 0.1766, 0.15, 0.15) == "riferimento"  # a parita' si tiene il riferimento
