#!/usr/bin/env bash
set -e

if [ -z "$1" ]; then
    echo "Uso: ./postc.sh <arquivo.postc>"
    exit 1
fi

INPUT="$1"
BIN="${2:-programa}"

echo "=== [1/3] Compilando $INPUT para RISC-V ==="
mvn -q compile exec:java -Dexec.mainClass="postc.Main" -Dexec.args="$INPUT"

echo "=== [2/3] Montando e linkando binário RISC-V ==="
podman run --rm -v "$PWD:/work:Z" -w /work localhost/postc-riscv \
    riscv64-linux-gnu-gcc -static output.s runtime/runtime.c -lm -o "$BIN"

echo "=== [3/3] Executando no QEMU ==="
qemu-riscv64 "./$BIN"