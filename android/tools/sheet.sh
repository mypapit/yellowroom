#!/bin/bash
# sheet.sh out cell cols names... (all in tools/out, no .png)
cd "$(dirname "$0")/out"; o=$1; c=$2; k=$3; shift 3; f=$(for i in "$@"; do printf "'%s'," "$(cygpath -w "$PWD/$i.png")"; done)
powershell -NoProfile -ExecutionPolicy Bypass -Command "& '../sheet.ps1' -Out '$(cygpath -w "$PWD/$o.png")' -Cell $c -Cols $k -Files ${f%,}"
