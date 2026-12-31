#!/bin/sh
set -eu
exec docker exec -i "${DB_CONTAINER:?}" "$(basename "$0")" -U postgres "$@"
