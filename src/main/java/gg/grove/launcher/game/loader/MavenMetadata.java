package gg.grove.launcher.game.loader;

import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class MavenMetadata {

    private MavenMetadata() {
    }

    public static List<String> versions(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setExpandEntityReferences(false);
            Document document = factory.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            NodeList nodes = document.getElementsByTagName("version");
            List<String> versions = new ArrayList<>(nodes.getLength());
            for (int i = 0; i < nodes.getLength(); i++) {
                Node node = nodes.item(i);
                String value = node.getTextContent();
                if (value != null && !value.isBlank()) {
                    versions.add(value.trim());
                }
            }
            return versions;
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not read maven metadata", e);
        }
    }

    public static int compare(String left, String right) {
        String[] a = left.split("[^0-9A-Za-z]+");
        String[] b = right.split("[^0-9A-Za-z]+");
        int length = Math.max(a.length, b.length);
        for (int i = 0; i < length; i++) {
            String x = i < a.length ? a[i] : "";
            String y = i < b.length ? b[i] : "";
            int comparison;
            if (x.matches("\\d+") && y.matches("\\d+")) {
                comparison = Integer.compare(Integer.parseInt(x), Integer.parseInt(y));
            } else {
                comparison = x.compareToIgnoreCase(y);
            }
            if (comparison != 0) {
                return comparison;
            }
        }
        return 0;
    }
}
