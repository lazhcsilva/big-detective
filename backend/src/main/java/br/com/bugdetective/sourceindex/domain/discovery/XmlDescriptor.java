package br.com.bugdetective.sourceindex.domain.discovery;

import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import static br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.*;

record XmlDescriptor(Draft module, String path) {
    static void read(Draft module, String path, String text) {
        try {
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setAttribute("jdk.xml.maxElementDepth", "96");
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            Element root = builder.parse(new InputSource(new StringReader(text))).getDocumentElement();
            var reader = new XmlDescriptor(module, path);
            switch (leaf(path) + "/" + root.getTagName()) {
                case "pom.xml/project" -> reader.maven(root);
                case "build.xml/project" -> reader.ant(root);
                case ".project/projectDescription" -> {
                    module.name = value(root, "name");
                    for (var ref : children(first(root, "projects"), "project"))
                        reader.dependency(ref.getTextContent().strip(), "project");
                }
                case ".classpath/classpath" -> reader.eclipse(root);
                default -> module.warn(Warning.INVALID_DESCRIPTOR, path);
            }
        } catch (ParserConfigurationException | IOException | SAXException e) {
            module.warn(Warning.INVALID_DESCRIPTOR, path);
        }
    }

    private static List<Element> children(Element parent, String tag) {
        var result = new ArrayList<Element>();
        if (parent != null) {
            for (var n = parent.getFirstChild(); n != null; n = n.getNextSibling())
                if (n instanceof Element e && tag.equals(e.getTagName())) result.add(e);
        }
        return result;
    }

    private static Element first(Element parent, String tag) {
        return children(parent, tag).stream().findFirst().orElse(null);
    }

    private static String value(Element parent, String tag) {
        var e = first(parent, tag);
        return e == null ? "" : e.getTextContent().strip();
    }

    private void dependency(String id, String scope) {
        if (id.contains("$") || scope.contains("$")) module.warn(Warning.DYNAMIC_CONFIGURATION, path);
        else if (!id.isBlank()) module.dependencies.add(new Dependency(id, scope, path));
    }

    private void maven(Element project) {
        module.name = value(project, "artifactId");
        for (var child : children(first(project, "modules"), "module"))
            module.child(child.getTextContent().strip(), path);
        var props = first(project, "properties");
        String java = value(props, "java.version");
        module.level(java, path);
        var build = first(project, "build");
        for (String tag : List.of("release", "source", "target")) {
            String level = value(props, "maven.compiler." + tag);
            if (!level.equals("${java.version}") || java.isEmpty()) module.level(level, path);
        }
        for (var plugin : children(first(build, "plugins"), "plugin")) {
            if ("maven-compiler-plugin".equals(value(plugin, "artifactId"))) {
                for (String tag : List.of("release", "source", "target"))
                    module.level(value(first(plugin, "configuration"), tag), path);
            }
        }
        String main = value(build, "sourceDirectory");
        String test = value(build, "testSourceDirectory");
        if (!main.isEmpty()) module.root(main, Scope.MAIN, path);
        if (!test.isEmpty()) module.root(test, Scope.TEST, path);
        for (var dep : children(first(project, "dependencies"), "dependency")) {
            String version = value(dep, "version");
            String scope = value(dep, "scope");
            dependency(value(dep, "groupId") + ":" + value(dep, "artifactId")
                    + (version.isEmpty() ? "" : ":" + version), scope.isEmpty() ? "compile" : scope);
        }
        if (first(project, "profiles") != null) module.warn(Warning.DYNAMIC_CONFIGURATION, path);
    }

    private void ant(Element project) {
        module.name = project.getAttribute("name");
        var nodes = project.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            var e = (Element) nodes.item(i);
            switch (e.getTagName()) {
                case "javac" -> {
                    for (String key : List.of("release", "source", "target")) module.level(e.getAttribute(key), path);
                    String src = e.getAttribute("srcdir");
                    if (!src.isBlank()) module.root(src, scope(src), path);
                }
                case "pathelement" -> dependency(e.getAttribute("location"), "classpath");
                case "import", "script" -> module.warn(Warning.DYNAMIC_CONFIGURATION, path);
            }
        }
    }

    private Scope scope(String src) {
        return src.matches("(.*/)?(test|tests|integrationTest)(/.*)?") ? Scope.TEST : Scope.MAIN;
    }

    private void eclipse(Element root) {
        for (var entry : children(root, "classpathentry")) {
            String src = entry.getAttribute("path");
            switch (entry.getAttribute("kind")) {
                case "src" -> {
                    if (src.startsWith("/")) dependency(src, "project");
                    else {
                        boolean test = children(first(entry, "attributes"), "attribute").stream()
                                .anyMatch(a -> "test".equals(a.getAttribute("name")) && "true".equals(a.getAttribute("value")));
                        module.root(src, test ? Scope.TEST : scope(src), path);
                    }
                }
                case "lib" -> dependency(src, "classpath");
                case "con" -> {
                    if (src.contains("JRE_CONTAINER") && leaf(src).startsWith("JavaSE-"))
                        module.level(leaf(src).substring(7), path);
                }
                case "var" -> module.warn(Warning.DYNAMIC_CONFIGURATION, path);
            }
        }
    }
}
