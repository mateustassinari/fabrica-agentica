package br.com.fabrica.adapter.model;

import br.com.fabrica.application.port.AgentPort;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Agente pelo Claude Code em modo de linha de comando ({@code claude -p}), como define o ADR 8.
 *
 * <p>O agente roda isolado do uso pessoal de quem opera a Fábrica: pasta de configuração própria,
 * sem memória automática, sem {@code CLAUDE.md}, sem skills, sem servidores MCP, sem sessão salva e
 * sem as ferramentas de internet. As variáveis de ambiente da máquina não passam, a não ser as
 * poucas que o programa precisa para rodar.
 *
 * <p>As ferramentas de arquivo só alcançam a pasta de trabalho ({@code --restricted}), e as
 * configurações que o alvo trouxer em {@code .claude} são ignoradas. As verificações automáticas são
 * hooks do Claude Code, com o script e o diário fora da pasta de trabalho.
 */
public final class ClaudeCodeAgent implements AgentPort {

    /** Variáveis da máquina que passam para o agente. Nenhuma tem segredo. */
    private static final List<String> INHERITED =
            List.of("PATH", "HOME", "LANG", "LC_ALL", "USER", "TMPDIR", "SHELL", "JAVA_HOME");

    /** Ferramentas que o agente nunca recebe, mesmo se pedidas. */
    private static final List<String> NEVER = List.of("WebFetch", "WebSearch");

    private static final Duration VERSION_TIMEOUT = Duration.ofSeconds(30);
    private static final int MAX_DIAGNOSTIC = 2_000;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Settings settings;

    public ClaudeCodeAgent(Settings settings) {
        this.settings = settings;
    }

    /**
     * Configuração fixa do adaptador.
     *
     * @param executable o programa {@code claude}
     * @param configDirectory pasta de configuração só da Fábrica, com o login feito uma vez
     * @param version versão exigida: outra versão pode mudar o comportamento, então a execução não começa
     * @param apiKey chave da API, se houver; sem ela, vale o login da pasta de configuração
     */
    public record Settings(String executable, Path configDirectory, String version, @Nullable String apiKey) {
    }

    @Override
    public Result work(Request request) {
        String installed = installedVersion();
        if (!installed.equals(settings.version())) {
            return failed(request, installed, "Versão do Claude Code instalada (" + installed
                    + ") diferente da exigida (" + settings.version() + ")");
        }
        if (request.checks() == null) {
            return run(request, installed, command(request, null));
        }
        try (var hooks = CheckHooks.install(request.checks())) {
            return run(request, installed, command(request, hooks)).withChecks(hooks.runs());
        } catch (IOException e) {
            return failed(request, installed, "Não foi possível preparar as verificações: " + e.getMessage());
        }
    }

    @Override
    public String setup() {
        return settings.version() + "\n" + CheckHooks.script();
    }

    private Result run(Request request, String installed, List<String> command) {
        Process process;
        try {
            process = processBuilder(command).directory(request.workspace().toFile()).start();
        } catch (IOException e) {
            return failed(request, installed, "Não foi possível iniciar o Claude Code: " + e.getMessage());
        }
        try {
            process.getOutputStream().close();
            CompletableFuture<String> stderr = CompletableFuture.supplyAsync(() -> tail(process.getErrorStream()));
            CompletableFuture<Stream> stdout = CompletableFuture.supplyAsync(
                    () -> Stream.read(process.getInputStream(), request.workspace()));
            if (!process.waitFor(request.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                kill(process);
                return failed(request, installed, "O agente passou do tempo máximo de " + request.timeout());
            }
            Stream stream = stdout.get(VERSION_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            return stream.toResult(request, installed, process.exitValue(), stderr.getNow(""));
        } catch (InterruptedException e) {
            kill(process);
            Thread.currentThread().interrupt();
            return failed(request, installed, "Interrompido enquanto o agente trabalhava");
        } catch (Exception e) {
            kill(process);
            return failed(request, installed, "Falha ao ler a resposta do agente: " + e.getMessage());
        } finally {
            kill(process);
        }
    }

    /**
     * O comando inteiro como lista: nada passa por um shell, então nenhum texto da tarefa vira comando.
     *
     * <p>Cada item de {@code tools} é uma regra de permissão do Claude Code, como {@code Edit} ou
     * {@code Bash(./gradlew test:*)}. O nome antes do parêntese libera a ferramenta, e a regra inteira
     * libera o uso sem perguntar. O que não estiver nas regras é recusado.
     *
     * <p>A tarefa vem por último, depois de {@code --}: um texto que começa com {@code -} seria lido como
     * opção e poderia mudar as permissões do agente.
     */
    List<String> command(Request request, @Nullable CheckHooks hooks) {
        List<String> rules = request.tools().stream().filter(rule -> !NEVER.contains(toolName(rule))).toList();
        List<String> tools = rules.stream().map(ClaudeCodeAgent::toolName).distinct().toList();
        List<String> command = new ArrayList<>(List.of(settings.executable(),
                "--print",
                "--output-format", "stream-json", "--verbose",
                "--model", request.model(),
                "--append-system-prompt", request.instructions(),
                "--tools", String.join(",", tools),
                "--allowedTools", String.join(",", rules),
                "--disallowedTools", String.join(",", NEVER),
                "--permission-mode", "dontAsk",
                "--no-session-persistence",
                "--strict-mcp-config",
                "--disable-slash-commands",
                "--restricted",
                "--settings", JSON.writeValueAsString(settings(request, hooks)),
                "--", request.task()));
        return command;
    }

    /**
     * Configuração desta execução. {@code //} no começo de uma regra é um caminho absoluto: sem ele, a
     * regra valeria a partir de outra pasta. {@code Edit} cobre todas as ferramentas que alteram arquivos.
     */
    private static Map<String, Object> settings(Request request, @Nullable CheckHooks hooks) {
        String workspace = request.workspace().toAbsolutePath().normalize().toString();
        List<String> denied = request.protectedPaths().patterns().stream()
                .map(pattern -> "Edit(/" + workspace + "/" + pattern + ")").toList();
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("permissions", Map.of(
                "blockReadsOutsideWorkingDirectories", true,
                "blockWritesOutsideWorkingDirectories", true,
                "deny", denied));
        if (hooks != null) {
            settings.put("hooks", hooks.settings());
        }
        return settings;
    }

    private static String toolName(String rule) {
        int parenthesis = rule.indexOf('(');
        return (parenthesis < 0 ? rule : rule.substring(0, parenthesis)).strip();
    }

    Map<String, String> environment() {
        Map<String, String> environment = new LinkedHashMap<>();
        for (String name : INHERITED) {
            String value = System.getenv(name);
            if (value != null) {
                environment.put(name, value);
            }
        }
        environment.put("CLAUDE_CONFIG_DIR", settings.configDirectory().toString());
        environment.put("CLAUDE_CODE_DISABLE_AUTO_MEMORY", "1");
        environment.put("CLAUDE_CODE_DISABLE_CLAUDE_MDS", "1");
        environment.put("DISABLE_AUTOUPDATER", "1");
        // Sem daemon do Gradle: um build do agente não deixa um processo pesado vivo depois do trabalho.
        environment.put("GRADLE_OPTS", "-Dorg.gradle.daemon=false");
        if (settings.apiKey() != null && !settings.apiKey().isBlank()) {
            environment.put("ANTHROPIC_API_KEY", settings.apiKey());
        }
        return environment;
    }

    private ProcessBuilder processBuilder(List<String> command) {
        var builder = new ProcessBuilder(command);
        builder.environment().clear();
        builder.environment().putAll(environment());
        return builder;
    }

    private String installedVersion() {
        try {
            Process process = processBuilder(List.of(settings.executable(), "--version")).start();
            process.getOutputStream().close();
            String output = tail(process.getInputStream()).strip();
            if (!process.waitFor(VERSION_TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                kill(process);
                return "desconhecida";
            }
            // Formato: "2.1.354 (Claude Code)".
            int space = output.indexOf(' ');
            return space < 0 ? output : output.substring(0, space);
        } catch (IOException e) {
            return "não encontrada";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "desconhecida";
        }
    }

    private Result failed(Request request, String version, String reason) {
        return new Result(Outcome.FAILED, "", Usage.NONE, request.model(), version, 0, Map.of(), reason);
    }

    /** Fecha o agente e tudo o que ele abriu, como um build que ficou rodando. */
    private static void kill(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    private static String tail(InputStream stream) {
        try (stream) {
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return text.length() <= MAX_DIAGNOSTIC ? text : text.substring(text.length() - MAX_DIAGNOSTIC);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** O que interessa da saída em linhas JSON: o início da sessão, o limite de uso e o resultado. */
    private record Stream(@Nullable JsonNode init, @Nullable JsonNode result, boolean limitRejected,
            List<String> steps, List<String> transcript) {

        static Stream read(InputStream input, Path workspace) {
            JsonNode init = null;
            JsonNode result = null;
            boolean limitRejected = false;
            List<String> steps = new ArrayList<>();
            List<String> transcript = new ArrayList<>();
            try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    JsonNode event = parse(line);
                    if (event == null) {
                        continue;
                    }
                    transcript.add(line);
                    String type = event.path("type").asString("");
                    if (type.equals("system") && event.path("subtype").asString("").equals("init")) {
                        init = event;
                    } else if (type.equals("rate_limit_event")) {
                        String status = event.path("rate_limit_info").path("status").asString("");
                        limitRejected = limitRejected || status.equals("rejected");
                    } else if (type.equals("result")) {
                        result = event;
                    } else if (type.equals("assistant")) {
                        event.path("message").path("content").forEach(block -> {
                            if (block.path("type").asString("").equals("tool_use")) {
                                steps.add(step(block, workspace));
                            }
                        });
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return new Stream(init, result, limitRejected, List.copyOf(steps), List.copyOf(transcript));
        }

        /** Um passo legível: a ferramenta e o alvo dela, com o caminho relativo à pasta de trabalho. */
        private static String step(JsonNode toolUse, Path workspace) {
            String tool = toolUse.path("name").asString("?");
            JsonNode input = toolUse.path("input");
            String target = "";
            for (String field : List.of("command", "file_path", "path", "pattern")) {
                if (input.path(field).isString()) {
                    target = input.path(field).asString();
                    break;
                }
            }
            String prefix = workspace.toAbsolutePath().normalize() + "/";
            if ((target + "/").equals(prefix)) {
                target = ".";
            } else if (target.startsWith(prefix)) {
                target = target.substring(prefix.length());
            }
            String line = target.isEmpty() ? tool : tool + " " + target.replace('\n', ' ');
            return line.length() <= 200 ? line : line.substring(0, 200) + "…";
        }

        private static @Nullable JsonNode parse(String line) {
            if (line.isBlank()) {
                return null;
            }
            try {
                return JSON.readTree(line);
            } catch (RuntimeException e) {
                // Linha que não é JSON (aviso do programa): fica de fora, sem derrubar a leitura.
                return null;
            }
        }

        Result toResult(Request request, String installed, int exitCode, String stderr) {
            Map<String, List<String>> environment = new LinkedHashMap<>();
            String version = installed;
            String model = request.model();
            if (init != null) {
                version = init.path("claude_code_version").asString(installed);
                model = init.path("model").asString(model);
                environment.put("tools", names(init.path("tools"), null));
                environment.put("plugins", names(init.path("plugins"), "name"));
                environment.put("mcpServers", names(init.path("mcp_servers"), "name"));
            }
            if (result == null) {
                Outcome outcome = limitRejected ? Outcome.USAGE_LIMIT : Outcome.FAILED;
                return new Result(outcome, "", Usage.NONE, model, version, 0, environment,
                        "O Claude Code terminou com " + exitCode + " sem resultado. " + stderr.strip(), steps,
                        transcript);
            }
            environment.put("denied", denied(result.path("permission_denials")));
            Usage usage = usage(result);
            int turns = result.path("num_turns").asInt(0);
            String text = result.path("result").asString("");
            boolean error = result.path("is_error").asBoolean(false) || exitCode != 0;
            if (limitRejected || result.path("api_error_status").asInt(0) == 429) {
                return new Result(Outcome.USAGE_LIMIT, text, usage, model, version, turns, environment,
                        "Limite de uso da conta atingido", steps, transcript);
            }
            if (error) {
                return new Result(Outcome.FAILED, text, usage, model, version, turns, environment,
                        "O Claude Code terminou com erro (" + result.path("subtype").asString("?") + ", saída "
                                + exitCode + ")", steps, transcript);
            }
            return new Result(Outcome.COMPLETED, text, usage, model, version, turns, environment, "", steps,
                    transcript);
        }

        private static Usage usage(JsonNode result) {
            JsonNode usage = result.path("usage");
            BigDecimal cost = result.path("total_cost_usd").isNumber()
                    ? result.path("total_cost_usd").decimalValue()
                    : BigDecimal.ZERO;
            return new Usage(usage.path("input_tokens").asLong(0), usage.path("cache_creation_input_tokens").asLong(0),
                    usage.path("cache_read_input_tokens").asLong(0), usage.path("output_tokens").asLong(0),
                    cost.signum() < 0 ? BigDecimal.ZERO : cost);
        }

        /**
         * O que o agente tentou e as regras recusaram: a ferramenta e, no Bash, o comando. O resto da
         * entrada fica de fora, porque pode ter o conteúdo inteiro de um arquivo.
         */
        private static List<String> denied(JsonNode denials) {
            List<String> denied = new ArrayList<>();
            denials.forEach(denial -> {
                String tool = denial.path("tool_name").asString("?");
                String command = denial.path("tool_input").path("command").asString("");
                String line = command.isEmpty() ? tool : tool + ": " + command;
                denied.add(line.length() <= 200 ? line : line.substring(0, 200) + "…");
            });
            return List.copyOf(denied);
        }

        private static List<String> names(JsonNode array, @Nullable String field) {
            List<String> names = new ArrayList<>();
            array.forEach(item -> names.add(field == null ? item.asString("") : item.path(field).asString("")));
            return List.copyOf(names);
        }
    }
}
