"""Connessione a MySQL. Stesse variabili dell'applicazione (DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD),
ma DB_PASSWORD è obbligatoria: lo script non ha una password predefinita."""
import os

from sqlalchemy import create_engine
from sqlalchemy.engine import URL


def motore():
    password = os.environ.get("DB_PASSWORD")
    if not password:
        raise SystemExit("Manca DB_PASSWORD: esporta la password dell'utente del database "
                         "(export DB_PASSWORD=...). Se il database non è su 127.0.0.1:3310 imposta anche DB_HOST e DB_PORT.")
    url = URL.create("mysql+pymysql",
                     username=os.environ.get("DB_USER", "retail"),
                     password=password,
                     host=os.environ.get("DB_HOST", "127.0.0.1"),
                     port=int(os.environ.get("DB_PORT", "3310")),
                     database=os.environ.get("DB_NAME", "retail_analytics"))
    return create_engine(url, pool_pre_ping=True)
