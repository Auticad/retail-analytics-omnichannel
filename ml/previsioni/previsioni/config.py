"""Percorsi e parametri comuni. Nessuna password predefinita: la connessione legge le variabili d'ambiente."""
import os
from pathlib import Path

RADICE = Path(__file__).resolve().parents[1]                          # ml/previsioni
DATI = Path(os.environ.get("PREVISIONI_DATI", RADICE / "dati"))       # cache clima e meteo generato (non versionati)
MODELLI = Path(os.environ.get("PREVISIONI_MODELLI", RADICE.parent / "modelli"))  # SavedModel e risultati (non versionati)

CANALE = "STORE"                 # solo negozi fisici: il canale online (WEB01) non ha ingressi e non dipende dal meteo
ORIZZONTI = (7, 16, 28)          # giorni di anticipo con cui si fa la previsione
GIORNI_PROVA = 56                # ultime 8 settimane: fuori dall'addestramento, servono a confrontare modello e riferimento
FINESTRA_MEDIA = 28              # giorni della media mobile usata come scala
SEME = 20251201

# Coordinate dei capoluoghi delle sette province dei negozi (gradi decimali WGS84)
PROVINCE = {
    "MI": (45.4642, 9.1900),
    "MB": (45.5845, 9.2744),
    "BG": (45.6983, 9.6773),
    "BS": (45.5416, 10.2118),
    "CR": (45.1332, 10.0227),
    "TO": (45.0703, 7.6869),
    "NO": (45.4469, 8.6220),
}
