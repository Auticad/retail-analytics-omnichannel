#!/bin/sh
# Apre il client MySQL sul database del modulo.
export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
exec mysql -uroot --default-character-set=utf8mb4 junior
