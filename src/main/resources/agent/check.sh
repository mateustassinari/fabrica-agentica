#!/bin/bash
# Verificação que o Claude Code roda sozinho (hook): depois de alterar um arquivo e antes de terminar.
# Saída 2 devolve o erro ao agente; saída 0 deixa seguir. Cada verificação vira uma linha do diário.
#
# Uso: check.sh <AFTER_EDIT|BEFORE_FINISH> <pasta do diário> <máximo de voltas> <segundos> <comando...>
kind=$1; folder=$2; max=$3; seconds=$4
shift 4
input=$(cat)

# Só código Java precisa compilar: mudar um texto ou uma migração não faz o agente esperar.
if [ "$kind" = AFTER_EDIT ] && ! grep -qE '"file_path": ?"[^"]*\.java"' <<< "$input"; then
    exit 0
fi

cd "$CLAUDE_PROJECT_DIR" || exit 1
start=$(date +%s%3N)
output=$(timeout "$seconds" "$@" 2>&1 < /dev/null)
code=$?
took=$(($(date +%s%3N) - start))

if [ $code -eq 0 ]; then
    echo "$kind PASSED $took" >> "$folder/journal"
    exit 0
fi
if [ "$kind" = BEFORE_FINISH ]; then
    returns=$(grep -c '^BEFORE_FINISH RETURNED ' "$folder/journal" 2> /dev/null)
    if [ "${returns:-0}" -ge "$max" ]; then
        echo "$kind GAVE_UP $took" >> "$folder/journal"
        exit 0
    fi
fi
echo "$kind RETURNED $took" >> "$folder/journal"
# Com a saída padrão vazia, o Claude Code confunde um erro que cita "No such file" com script ausente.
echo "Verificação falhou."
{
    echo "A verificação automática falhou (saída $code): $*"
    echo "Corrija o problema na pasta de trabalho. Fim da saída do comando:"
    tail -c 6000 <<< "$output"
} >&2
exit 2
