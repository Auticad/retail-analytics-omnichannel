import math

from previsioni.valutazione import mape, wape


def test_mape_esclude_gli_zeri():
    m, esclusi = mape([100, 200, 0], [110, 180, 5])
    assert math.isclose(m, (0.10 + 0.10) / 2) and esclusi == 1


def test_wape():
    assert math.isclose(wape([100, 200, 0], [110, 180, 5]), 35 / 300)


def test_tutti_zero():
    m, esclusi = mape([0, 0], [1, 1])
    assert math.isnan(m) and esclusi == 2
