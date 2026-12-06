import pytest

from previsioni import cli, clima as archivio, config, dati, meteo_sintetico


def test_fuori_tolleranza_il_csv_non_si_scrive(tmp_path, monkeypatch, clima, ingressi):
    import previsioni.db
    monkeypatch.setattr(config, "DATI", tmp_path)
    monkeypatch.setattr(config, "PROVINCE", {p: (0.0, 0.0) for p in ("MI", "MB", "TO")})
    monkeypatch.setattr(archivio, "leggi_cache", lambda provincia: clima)
    monkeypatch.setattr(dati, "ingressi_con_provincia", lambda motore, canale: ingressi)
    monkeypatch.setattr(previsioni.db, "motore", lambda: None)
    monkeypatch.setattr(meteo_sintetico, "entro_tolleranze", lambda confronto: False)
    (tmp_path / "meteo_sintetico.csv").write_text("precedente")

    with pytest.raises(SystemExit, match="fuori tolleranza"):
        cli.main(["meteo", "genera"])

    assert (tmp_path / "meteo_sintetico.csv").read_text() == "precedente"
