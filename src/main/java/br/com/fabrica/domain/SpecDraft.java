package br.com.fabrica.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * O rascunho de uma spec. Cada regra termina com a origem, como {@code *(pedido)*}, para a pessoa ver
 * logo o que foi completado sem ela dizer.
 *
 * @param text a spec inteira, em Markdown
 */
public record SpecDraft(String text, List<Rule> rules) {

    static final List<String> SECTIONS = List.of("Objetivo", "Regras", "Exemplos", "Fora do escopo");

    private static final Pattern RULE = Pattern.compile("- \\*\\*(R-\\d{2,})\\*\\* (.+)");
    /** Uma regra no formato errado, que passaria despercebida. */
    private static final Pattern RULE_LIKE = Pattern.compile("[-*] .*");
    private static final Pattern ORIGINS = Pattern.compile("\\*\\(([^()]*)\\)\\*");
    private static final Pattern ORIGIN = Pattern.compile("pedido|projeto|suposição|correção|(resposta|suposição) (\\d{1,3})");

    public SpecDraft {
        rules = List.copyOf(rules);
    }

    /**
     * Uma regra da spec.
     *
     * @param origins de onde ela veio; nunca vazio em um rascunho válido
     */
    public record Rule(String id, String text, List<String> origins) {

        public Rule {
            origins = List.copyOf(origins);
        }

        /** Alguma parte da regra não foi dita pela pessoa nem está no projeto. */
        public boolean assumed() {
            return origins.stream().anyMatch(origin -> origin.startsWith("suposição"));
        }
    }

    /** As regras que a pessoa precisa conferir com mais atenção. */
    public List<Rule> assumptions() {
        return rules.stream().filter(Rule::assumed).toList();
    }

    /** Suposições escritas fora das regras, como a escolha de um endereço ou algo deixado de fora. */
    public List<String> otherAssumptions() {
        return text.lines().map(String::strip).filter(line -> !RULE.matcher(line).matches()
                && ORIGINS.matcher(line).results().flatMap(match -> split(match.group(1)).stream())
                        .anyMatch(origin -> origin.startsWith("suposição"))).toList();
    }

    /**
     * Lê a resposta do Planner e confere o que dá para conferir sem entender o assunto: as seções, a
     * origem de cada regra e se nenhuma resposta da pessoa ficou de fora. Se as regras estão certas é
     * com quem aprova.
     *
     * @param answers as respostas, na ordem das perguntas; a primeira é a de número 1
     * @param corrected a pessoa recusou uma versão anterior, e a origem {@code correção} pode aparecer
     */
    public static Reading<SpecDraft> read(String answer, List<Answer> answers, boolean corrected) {
        String text = document(answer);
        List<String> problems = new ArrayList<>();
        if (!text.startsWith("# ")) {
            problems.add("Falta o título, em uma linha que começa com \"# \"");
        }
        for (String section : SECTIONS) {
            if (section(text, section).isBlank()) {
                problems.add("Seção \"## " + section + "\" ausente ou vazia");
            }
        }
        List<Rule> rules = rules(section(text, "Regras"), problems);
        Set<String> cited = new HashSet<>();
        Matcher origins = ORIGINS.matcher(text);
        while (origins.find()) {
            cited.addAll(split(origins.group(1)));
        }
        checkOrigins(cited, answers, problems);
        if (!corrected && cited.contains("correção")) {
            problems.add("A origem \"correção\" só existe depois de uma recusa");
        }
        return new Reading<>(new SpecDraft(text, rules), problems);
    }

    private static List<Rule> rules(String section, List<String> problems) {
        List<Rule> rules = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (String line : section.lines().map(String::stripTrailing).toList()) {
            Matcher matcher = RULE.matcher(line);
            if (!matcher.matches()) {
                if (RULE_LIKE.matcher(line).matches()) {
                    problems.add("Regra fora do formato: " + line);
                }
                continue;
            }
            String id = matcher.group(1);
            String body = matcher.group(2);
            Matcher origin = ORIGINS.matcher(body);
            List<String> found = List.of();
            int start = body.length();
            while (origin.find()) {
                // Só vale no fim da linha: no meio, seria parte do texto da regra.
                if (origin.end() == body.length()) {
                    found = split(origin.group(1));
                    start = origin.start();
                }
            }
            if (found.isEmpty()) {
                problems.add(id + " não termina com a origem, como *(pedido)*");
            }
            if (!ids.add(id)) {
                problems.add(id + " aparece mais de uma vez");
            }
            rules.add(new Rule(id, body.substring(0, start).strip(), found));
        }
        if (rules.isEmpty()) {
            problems.add("Nenhuma regra no formato \"- **R-01** texto *(origem)*\"");
        }
        return rules;
    }

    private static void checkOrigins(Set<String> cited, List<Answer> answers, List<String> problems) {
        for (String origin : cited.stream().sorted().toList()) {
            Matcher matcher = ORIGIN.matcher(origin);
            if (!matcher.matches()) {
                problems.add("Origem desconhecida: " + origin);
            } else if (matcher.group(2) != null) {
                int number = Integer.parseInt(matcher.group(2));
                if (number < 1 || number > answers.size()) {
                    problems.add("A origem \"" + origin + "\" cita uma pergunta que não existe");
                } else if (matcher.group(1).equals("resposta") && !answers.get(number - 1).known()) {
                    problems.add("A origem \"" + origin + "\" deveria ser \"suposição " + number
                            + "\": a pessoa não soube responder");
                }
            }
        }
        for (int number = 1; number <= answers.size(); number++) {
            String expected = origin(number, answers.get(number - 1));
            // Quem respondeu só uma parte pode ter a outra completada: as duas citações valem.
            if (!cited.contains(expected) && !cited.contains("suposição " + number)) {
                problems.add("Nada na spec cita \"" + expected + "\": a pergunta " + number + " ficou de fora");
            }
        }
    }

    /** A citação esperada de uma pergunta. O que a pessoa não respondeu nunca aparece como resposta dela. */
    public static String origin(int number, Answer answer) {
        return (answer.known() ? "resposta " : "suposição ") + number;
    }

    private static List<String> split(String origins) {
        return Arrays.stream(origins.split(",", -1)).map(String::strip).filter(origin -> !origin.isEmpty()).toList();
    }

    /** O texto de uma seção de segundo nível, sem o título dela. */
    private static String section(String text, String name) {
        var content = new StringBuilder();
        boolean inside = false;
        for (String line : text.lines().toList()) {
            if (line.startsWith("## ")) {
                inside = line.substring(3).strip().equals(name);
            } else if (inside) {
                content.append(line).append('\n');
            }
        }
        return content.toString();
    }

    /** Só a spec, sem uma frase de abertura nem o bloco de código em que o modelo às vezes a coloca. */
    private static String document(String answer) {
        List<String> lines = answer.strip().lines().toList();
        int start = 0;
        while (start < lines.size() && !lines.get(start).startsWith("# ")) {
            start++;
        }
        if (start == lines.size()) {
            return answer.strip();
        }
        int end = lines.size();
        if (start > 0 && lines.get(start - 1).startsWith("```")) {
            for (int line = lines.size() - 1; line > start; line--) {
                if (lines.get(line).equals("```")) {
                    end = line;
                    break;
                }
            }
        }
        return String.join("\n", lines.subList(start, end)).strip() + "\n";
    }
}
