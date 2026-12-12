package br.com.fabrica.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Caminhos do alvo que o agente não pode alterar (constituição, F7): CI, instruções dos agentes,
 * build, regras de arquitetura e tudo o que fica fora da tarefa.
 *
 * <p>A lista muda de um alvo para outro, por isso vem de um arquivo de configuração, um padrão por linha:
 *
 * <ul>
 *   <li>{@code *} vale qualquer trecho dentro de uma pasta ({@code docs/*.md});
 *   <li>{@code **} atravessa pastas ({@code .github/**}, {@code **}{@code /src/test/**});
 *   <li>{@code ?} vale um caractere;
 *   <li>linha vazia e texto depois de {@code #} são ignorados.
 * </ul>
 */
public final class ProtectedPaths {

    private final List<String> patterns;
    private final List<Pattern> compiled;

    private ProtectedPaths(List<String> patterns) {
        this.patterns = List.copyOf(patterns);
        this.compiled = this.patterns.stream().map(ProtectedPaths::toRegex).toList();
    }

    public static ProtectedPaths of(List<String> patterns) {
        patterns.forEach(ProtectedPaths::validate);
        return new ProtectedPaths(patterns);
    }

    /** Lê o conteúdo do arquivo de configuração. */
    public static ProtectedPaths parse(String text) {
        var patterns = new ArrayList<String>();
        for (String line : text.lines().toList()) {
            int comment = line.indexOf('#');
            String pattern = (comment < 0 ? line : line.substring(0, comment)).strip();
            if (!pattern.isEmpty()) {
                patterns.add(pattern);
            }
        }
        return of(patterns);
    }

    public List<String> patterns() {
        return patterns;
    }

    public boolean protects(WorkspacePath path) {
        return compiled.stream().anyMatch(pattern -> pattern.matcher(path.value()).matches());
    }

    /** Os caminhos protegidos entre os alterados, na mesma ordem. Vazio quando a mudança é permitida. */
    public List<WorkspacePath> touchedBy(Collection<WorkspacePath> changedFiles) {
        return changedFiles.stream().filter(this::protects).toList();
    }

    /** Mesmas regras do {@link WorkspacePath}: um padrão nunca aponta para fora da pasta de trabalho. */
    private static void validate(String pattern) {
        boolean absolute = pattern.startsWith("/") || pattern.contains("\\") || pattern.contains(":");
        boolean invalidSegment = List.of(pattern.split("/", -1)).stream()
                .anyMatch(segment -> segment.isBlank() || segment.equals(".") || segment.equals(".."));
        if (absolute || invalidSegment) {
            throw new IllegalArgumentException("Padrão de caminho protegido inválido: " + pattern);
        }
    }

    private static Pattern toRegex(String glob) {
        var regex = new StringBuilder();
        int i = 0;
        while (i < glob.length()) {
            char c = glob.charAt(i);
            if (glob.startsWith("**/", i)) {
                regex.append("(?:.*/)?");
                i += 3;
            } else if (glob.startsWith("**", i)) {
                regex.append(".*");
                i += 2;
            } else if (c == '*') {
                regex.append("[^/]*");
                i++;
            } else if (c == '?') {
                regex.append("[^/]");
                i++;
            } else {
                regex.append(Pattern.quote(String.valueOf(c)));
                i++;
            }
        }
        return Pattern.compile(regex.toString());
    }

    @Override
    public String toString() {
        return "ProtectedPaths" + patterns;
    }
}
