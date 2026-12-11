package br.com.fabrica.domain;

import java.util.List;

/**
 * Caminho de um arquivo dentro da pasta de trabalho do alvo, relativo e com {@code /}.
 *
 * <p>O caminho vem do modelo, então é tratado como não confiável: caminho absoluto ou com {@code ..}
 * é recusado aqui, e nenhum adaptador precisa lembrar de conferir.
 */
public record WorkspacePath(String value) implements Comparable<WorkspacePath> {

    public WorkspacePath {
        boolean absolute = value.startsWith("/") || value.contains("\\") || value.contains(":");
        boolean invalidSegment = List.of(value.split("/", -1)).stream()
                .anyMatch(segment -> segment.isBlank() || segment.equals(".") || segment.equals(".."));
        if (absolute || invalidSegment || value.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Caminho fora da pasta de trabalho ou inválido: " + value);
        }
    }

    @Override
    public int compareTo(WorkspacePath other) {
        return value.compareTo(other.value);
    }

    @Override
    public String toString() {
        return value;
    }
}
