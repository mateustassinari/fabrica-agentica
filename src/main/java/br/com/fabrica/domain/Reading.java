package br.com.fabrica.domain;

import java.util.List;

/**
 * O que se entendeu de um texto escrito pelo modelo.
 *
 * @param problems o que não segue o formato combinado; vazio quando o texto está certo
 */
public record Reading<T>(T value, List<String> problems) {

    public Reading {
        problems = List.copyOf(problems);
    }

    public boolean valid() {
        return problems.isEmpty();
    }
}
