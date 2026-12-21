#!/bin/sh
# Ricrea il database da zero con i tuoi file e controlla il risultato.
# Con l'argomento "soluzioni" usa i file della cartella soluzioni.
cartella=/lavoro/${1:-esercizi}
export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
esegui() { mysql -uroot --default-character-set=utf8mb4 "$@"; }

esegui -e "DROP DATABASE IF EXISTS junior; CREATE DATABASE junior;" || exit 1
for file in "$cartella/01-schema.sql" /lavoro/seed/dati.sql "$cartella/02-viste.sql" "$cartella/03-indice.sql"; do
    echo "--- eseguo $file"
    esegui junior < "$file"
done
echo "--- controlli"
esegui -t < /lavoro/strumenti/verifica.sql
