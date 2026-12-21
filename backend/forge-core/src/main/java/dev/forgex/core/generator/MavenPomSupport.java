package dev.forgex.core.generator;

import dev.forgex.core.resolver.PlanDiagnostic;
import dev.forgex.core.resolver.Resolver;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Secure, deterministic Maven POM dependency injection. Requires the POM namespace; unknown
 * existing dependencies with a different version block generation rather than being overwritten.
 */
public final class MavenPomSupport {

    private static final String NS = "http://maven.apache.org/POM/4.0.0";

    private MavenPomSupport() {}

    public static byte[] injectDependencies(byte[] pom, List<Resolver.PlanDependency> dependencies) {
        if (dependencies.isEmpty()) {
            return pom;
        }
        Document document = parse(pom);
        Element project = document.getDocumentElement();
        Map<String, String> existingVersions = new LinkedHashMap<>();
        Element dependenciesElement = firstChild(project, "dependencies");
        if (dependenciesElement != null) {
            NodeList children = dependenciesElement.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                if (children.item(i) instanceof Element dependency && "dependency".equals(dependency.getLocalName())) {
                    String key = childText(dependency, "groupId") + ":" + childText(dependency, "artifactId");
                    String version = childText(dependency, "version");
                    if (version != null && !version.isBlank()) {
                        existingVersions.put(key, version);
                    }
                }
            }
        }
        for (Resolver.PlanDependency dependency : dependencies) {
            String key = dependency.groupId() + ":" + dependency.artifactId();
            String existing = existingVersions.get(key);
            if (existing != null) {
                if (!existing.equals(dependency.version())) {
                    throw new GenerationException(
                            GenerationException.Kind.BLOCKED,
                            List.of(PlanDiagnostic.blocked(
                                    "POM_DEPENDENCY_CONFLICT",
                                    "Template POM pins '" + key + ":" + existing + "' but the plan resolved "
                                            + dependency.version() + ".",
                                    "Remove hard-coded dependency versions from the template POM.")));
                }
                continue;
            }
            if (dependenciesElement == null) {
                dependenciesElement = document.createElementNS(NS, "dependencies");
                Node build = firstChild(project, "build");
                if (build != null) {
                    project.insertBefore(dependenciesElement, build);
                } else {
                    project.appendChild(dependenciesElement);
                }
            }
            dependenciesElement.appendChild(buildDependency(document, dependency));
            existingVersions.put(key, dependency.version());
        }

        return serialize(document);
    }

    /**
     * Injects organization dependency mirrors (V2.1): a {@code <repositories>} block and a matching
     * {@code <pluginRepositories>} block listing each mirror, inserted before {@code <build>} when
     * present. A mirror id already present in the block is skipped so the injection is idempotent.
     */
    public static byte[] injectMirrors(byte[] pom, List<dev.forgex.core.resolver.DependencyMirrors.Mirror> mirrors) {
        if (mirrors == null || mirrors.isEmpty()) {
            return pom;
        }
        Document document = parse(pom);
        Element project = document.getDocumentElement();
        Element repositories = firstChild(project, "repositories");
        if (repositories == null) {
            repositories = document.createElementNS(NS, "repositories");
            insertBeforeBuild(project, repositories);
        }
        Element pluginRepositories = firstChild(project, "pluginRepositories");
        if (pluginRepositories == null) {
            pluginRepositories = document.createElementNS(NS, "pluginRepositories");
            insertBeforeBuild(project, pluginRepositories);
        }
        for (dev.forgex.core.resolver.DependencyMirrors.Mirror mirror : mirrors) {
            if (!containsRepository(repositories, mirror.id())) {
                repositories.appendChild(buildRepository(document, "repository", mirror));
            }
            if (!containsRepository(pluginRepositories, mirror.id())) {
                pluginRepositories.appendChild(buildRepository(document, "pluginRepository", mirror));
            }
        }
        return serialize(document);
    }

    private static Element buildRepository(
            Document document, String elementName, dev.forgex.core.resolver.DependencyMirrors.Mirror mirror) {
        Element element = document.createElementNS(NS, elementName);
        append(document, element, "id", mirror.id());
        append(document, element, "url", mirror.url());
        return element;
    }

    private static boolean containsRepository(Element parent, String id) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element element && id.equals(childText(element, "id"))) {
                return true;
            }
        }
        return false;
    }

    private static void insertBeforeBuild(Element project, Element block) {
        Element build = firstChild(project, "build");
        if (build != null) {
            project.insertBefore(block, build);
        } else {
            project.appendChild(block);
        }
    }

    private static Document parse(byte[] pom) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder().parse(new ByteArrayInputStream(pom));
        } catch (Exception e) {
            throw GenerationException.blocked(
                    "POM_INVALID",
                    "The generated pom.xml could not be parsed as XML.",
                    "Fix the template POM; it must be valid Maven XML.");
        }
    }

    private static byte[] serialize(Document document) {
        try {
            TransformerFactory transformerFactory = TransformerFactory.newInstance();
            transformerFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Transformer transformer = transformerFactory.newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            transformer.transform(new DOMSource(document), new StreamResult(output));
            String text = new String(output.toByteArray(), StandardCharsets.UTF_8);
            if (!text.endsWith("\n")) {
                text = text + "\n";
            }
            return text.getBytes(StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw GenerationException.failed("POM_INVALID", "Could not serialize the merged pom.xml.");
        }
    }

    private static Element buildDependency(Document document, Resolver.PlanDependency dependency) {
        Element element = document.createElementNS(NS, "dependency");
        append(document, element, "groupId", dependency.groupId());
        append(document, element, "artifactId", dependency.artifactId());
        append(document, element, "version", dependency.version());
        if (dependency.scope() != null && !"compile".equals(dependency.scope())) {
            append(document, element, "scope", dependency.scope());
        }
        if (dependency.type() != null && !"jar".equals(dependency.type())) {
            append(document, element, "type", dependency.type());
        }
        if (dependency.classifier() != null) {
            append(document, element, "classifier", dependency.classifier());
        }
        if (dependency.optional()) {
            append(document, element, "optional", "true");
        }
        if (dependency.exclusions() != null && !dependency.exclusions().isEmpty()) {
            Element exclusions = document.createElementNS(NS, "exclusions");
            List<Resolver.PlanDependency.Exclusion> sorted = new ArrayList<>(dependency.exclusions());
            sorted.sort(java.util.Comparator.comparing(Resolver.PlanDependency.Exclusion::groupId)
                    .thenComparing(Resolver.PlanDependency.Exclusion::artifactId));
            for (Resolver.PlanDependency.Exclusion exclusion : sorted) {
                Element exclusionElement = document.createElementNS(NS, "exclusion");
                append(document, exclusionElement, "groupId", exclusion.groupId());
                append(document, exclusionElement, "artifactId", exclusion.artifactId());
                exclusions.appendChild(exclusionElement);
            }
            element.appendChild(exclusions);
        }
        return element;
    }

    private static void append(Document document, Element parent, String name, String value) {
        Element child = document.createElementNS(NS, name);
        child.setTextContent(value);
        parent.appendChild(child);
    }

    private static Element firstChild(Element parent, String localName) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node instanceof Element element && localName.equals(element.getLocalName())) {
                return element;
            }
        }
        return null;
    }

    private static String childText(Element parent, String localName) {
        Element child = firstChild(parent, localName);
        return child == null ? null : child.getTextContent();
    }
}
