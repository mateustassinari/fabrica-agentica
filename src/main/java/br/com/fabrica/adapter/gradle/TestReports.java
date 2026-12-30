package br.com.fabrica.adapter.gradle;

import br.com.fabrica.application.port.BuildPort.Tests;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Os relatórios em XML que o Gradle grava em {@code build/test-results}. É neles que aparece o motivo de
 * uma falha: a saída do terminal traz só o nome da exceção.
 *
 * @param failures um teste que falhou por linha, com a causa
 * @param details o texto inteiro de cada falha
 */
record TestReports(Tests tests, List<String> failures, List<String> details) {

    private static final int MAX_REASON = 300;

    static TestReports read(Path workspace) throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(workspace)) {
            files = walk.filter(TestReports::isReport).filter(Files::isRegularFile).sorted().toList();
        }
        int total = 0;
        int skipped = 0;
        List<String> failures = new ArrayList<>();
        List<String> details = new ArrayList<>();
        for (Path file : files) {
            for (Element test : testCases(file)) {
                total++;
                skipped += test.getElementsByTagName("skipped").getLength() > 0 ? 1 : 0;
                Element failure = (Element) test.getElementsByTagName("failure").item(0);
                if (failure != null) {
                    String message = failure.getAttribute("message");
                    String className = test.getAttribute("classname");
                    failures.add(className.substring(className.lastIndexOf('.') + 1) + " > "
                            + test.getAttribute("name") + ": " + reason(message, failure.getTextContent()));
                    details.add(message + "\n" + failure.getTextContent());
                }
            }
        }
        return new TestReports(new Tests(total, failures.size(), skipped), failures, details);
    }

    /** A causa mais funda da pilha: as de cima costumam só dizer que o Spring não subiu. */
    private static String reason(String message, String stack) {
        String reason = stack.lines().map(String::strip).filter(line -> line.startsWith("Caused by: "))
                .reduce((first, second) -> second)
                .orElseGet(() -> message.lines().findFirst().orElse(""));
        return reason.length() <= MAX_REASON ? reason : reason.substring(0, MAX_REASON) + "…";
    }

    boolean mentions(String text) {
        return details.stream().anyMatch(detail -> detail.contains(text));
    }

    private static boolean isReport(Path file) {
        String path = file.toString().replace('\\', '/');
        return path.contains("/build/test-results/") && path.endsWith(".xml");
    }

    /**
     * O arquivo foi escrito durante um build que roda código do agente: nenhuma entidade externa é lida, e
     * um relatório pela metade ou inválido fica de fora. Quem decide é o código de saída do build.
     */
    private static List<Element> testCases(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(null);
            NodeList cases = builder.parse(input).getElementsByTagName("testcase");
            return IntStream.range(0, cases.getLength()).mapToObj(i -> (Element) cases.item(i)).toList();
        } catch (SAXException e) {
            return List.of();
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("O leitor de XML do JDK aceita esta configuração", e);
        }
    }
}
