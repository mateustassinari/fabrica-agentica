package br.com.fabrica.application.port;

import java.util.Map;

/**
 * Traces da execução, emitidos só pelo orquestrador (constituição, F9). Prompts, respostas e código
 * não entram nos atributos.
 */
public interface TelemetryPort {

    /** Começa um trecho medido. Trechos abertos dentro de outro ficam ligados a ele. */
    Span start(String name, Map<String, String> attributes);

    /** Um trecho em andamento; fechar marca o fim. */
    interface Span extends AutoCloseable {

        void attribute(String key, String value);

        void fail(String reason);

        @Override
        void close();
    }
}
