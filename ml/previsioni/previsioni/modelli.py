"""Modello Keras: rete piccola che prevede il rapporto tra il valore del giorno target e la scala (media 28 giorni).

Ingressi del SavedModel (il contratto che userà TensorFlow Serving):
  store  int32   [n, 1]   indice del negozio (0..n-1, vedi contratto.json)
  x      float32 [n, F]   variabili grezze, nell'ordine di contratto.json; la normalizzazione è DENTRO il modello
  scala  float32 [n, 1]   media degli ultimi 28 giorni all'origine
Uscita:
  previsione float32 [n, 1]  valore previsto del giorno target (stessa unità della serie: euro o visitatori)
"""
from __future__ import annotations

import json
import shutil
from pathlib import Path

import numpy as np

import keras


def costruisci(n_negozi: int, n_x: int, x_addestramento: np.ndarray):
    """Restituisce (modello_completo, nucleo). Il nucleo prevede il rapporto; il completo lo moltiplica per la scala."""
    ingresso_negozio = keras.Input(shape=(1,), dtype="int32", name="store")
    ingresso_x = keras.Input(shape=(n_x,), dtype="float32", name="x")
    ingresso_scala = keras.Input(shape=(1,), dtype="float32", name="scala")
    normalizzazione = keras.layers.Normalization(axis=-1, name="normalizza_x")
    normalizzazione.adapt(x_addestramento)
    incastro = keras.layers.Flatten()(keras.layers.Embedding(n_negozi, 4, name="negozio")(ingresso_negozio))
    h = keras.layers.Concatenate()([normalizzazione(ingresso_x), incastro])
    h = keras.layers.Dense(32, activation="relu")(h)
    h = keras.layers.Dense(16, activation="relu")(h)
    rapporto = keras.layers.Dense(1, activation="softplus", name="rapporto")(h)
    nucleo = keras.Model([ingresso_negozio, ingresso_x], rapporto, name="nucleo")
    previsione = keras.layers.Multiply(name="previsione")([rapporto, ingresso_scala])
    completo = keras.Model([ingresso_negozio, ingresso_x, ingresso_scala], previsione, name="previsione")
    return completo, nucleo


def addestra(n_negozi: int, negozio, x, scala, y, epoche: int = 200, seme: int = 1, giorni_convalida: int = 28,
             date_target=None, verboso: int = 0):
    """Addestra il nucleo sul rapporto y/scala con MAE. Convalida e arresto anticipato sugli ultimi
    `giorni_convalida` giorni dell'addestramento (sempre prima delle 8 settimane di prova). Restituisce il modello completo."""
    keras.utils.set_random_seed(seme)
    scala, y = np.asarray(scala, dtype="float32").reshape(-1), np.asarray(y, dtype="float32").reshape(-1)
    if not (len(y) == len(scala) == len(x) == len(negozio)):
        raise ValueError("negozio, x, scala e y devono avere lo stesso numero di righe")
    completo, nucleo = costruisci(n_negozi, x.shape[1], x)
    nucleo.compile(optimizer=keras.optimizers.Adam(1e-3), loss="mae")
    rapporto = y / scala
    if date_target is not None and giorni_convalida:
        soglia = date_target.max() - np.timedelta64(giorni_convalida, "D")
        conv = date_target > soglia
    else:
        conv = np.zeros(len(y), dtype=bool)
    callback = [keras.callbacks.EarlyStopping(monitor="val_loss" if conv.any() else "loss", patience=15,
                                              restore_best_weights=True)]
    nucleo.fit([negozio[~conv], x[~conv]], rapporto[~conv], epochs=epoche, batch_size=128, verbose=verboso,
               validation_data=([negozio[conv], x[conv]], rapporto[conv]) if conv.any() else None, callbacks=callback)
    return completo


def prevedi(modello, negozio, x, scala) -> np.ndarray:
    return modello.predict({"store": negozio, "x": x, "scala": scala}, verbose=0).ravel()


def esporta(modello, cartella_orizzonte: Path, radice: Path, contratto: dict) -> Path:
    """SavedModel in <cartella_orizzonte>/1/ (struttura attesa da TensorFlow Serving) e contratto.json accanto."""
    cartella_orizzonte = cartella_orizzonte.resolve()
    if radice.resolve() not in cartella_orizzonte.parents:
        raise ValueError(f"{cartella_orizzonte} non è dentro {radice}")
    versione = cartella_orizzonte / "1"
    if versione.exists():
        shutil.rmtree(versione)
    cartella_orizzonte.mkdir(parents=True, exist_ok=True)
    keras.config.disable_interactive_logging()      # export stampa l'elenco di tutti i tensori: qui è solo rumore
    try:
        modello.export(str(versione))
    finally:
        keras.config.enable_interactive_logging()
    (cartella_orizzonte / "contratto.json").write_text(json.dumps(contratto, indent=2, ensure_ascii=False), encoding="utf-8")
    return versione
