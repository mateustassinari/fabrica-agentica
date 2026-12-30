#!/bin/sh
# Claude Code de mentira para os testes: devolve uma gravação e anota como foi chamado.
# O cenário e as gravações ficam na pasta do próprio script, porque o adaptador não repassa
# variáveis de ambiente da máquina.
dir=$(dirname "$0")
if [ "$1" = "--version" ]; then
    cat "$dir/version"
    exit 0
fi
printf '%s\n' "$@" > "$dir/args"
env > "$dir/env"
pwd > "$dir/cwd"
case "$(cat "$dir/scenario")" in
    success) sed "s#/workspace#$(pwd)#g" "$dir/success.jsonl" ;;
    checks)
        # Faz o que o Claude Code faria: roda o script do fim, primeiro vermelho e depois verde.
        folder=$(grep -o '/[^"]*fabrica-checks-[^"/]*' "$dir/args" | head -1)
        echo "$folder" > "$dir/checks-folder"
        export CLAUDE_PROJECT_DIR="$(pwd)"
        for command in false true; do
            echo '{}' | bash "$folder/check.sh" BEFORE_FINISH "$folder" 3 10 "$command" > /dev/null 2>&1
        done
        cat "$dir/success.jsonl" ;;
    root)
        echo "{\"type\": \"assistant\", \"message\": {\"content\": [{\"type\": \"tool_use\", \"name\": \"Glob\", \"input\": {\"path\": \"$(pwd)\"}}]}}"
        cat "$dir/success.jsonl" ;;
    noisy) echo "aviso que não é JSON"; cat "$dir/success.jsonl" ;;
    limit) cat "$dir/usage-limit.jsonl"; exit 1 ;;
    crash) echo "falha ao iniciar" >&2; exit 3 ;;
    error) cat "$dir/error.jsonl"; exit 1 ;;
    slow) sleep 60 & echo $! > "$dir/child"; wait ;;
esac
