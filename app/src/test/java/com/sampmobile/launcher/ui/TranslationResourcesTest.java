package com.sampmobile.launcher.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

/** Every translatable string must exist in all languages with the same placeholders. */
public class TranslationResourcesTest {
    private static final Pattern PLACEHOLDER = Pattern.compile("%(\\d+\\$)?(\\.\\d+)?[a-zA-Z%]");

    private static Map<String, List<String>> read(String dir) throws Exception {
        Map<String, List<String>> result = new TreeMap<>();
        for (String file : new String[]{"strings.xml", "strings_ui.xml", "strings_java.xml", "strings_gamedata.xml", "strings_redesign.xml"}) {
            NodeList nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(new File("src/main/res/" + dir + "/" + file))
                    .getElementsByTagName("string");
            for (int i = 0; i < nodes.getLength(); i++) {
                Element element = (Element) nodes.item(i);
                if ("false".equals(element.getAttribute("translatable"))) {
                    continue;
                }
                List<String> placeholders = new ArrayList<>();
                Matcher matcher = PLACEHOLDER.matcher(element.getTextContent());
                while (matcher.find()) {
                    placeholders.add(matcher.group());
                }
                Collections.sort(placeholders);
                result.put(element.getAttribute("name"), placeholders);
            }
        }
        return result;
    }

    @Test
    public void englishAndChineseMatchIndonesian() throws Exception {
        Map<String, List<String>> indonesian = read("values");
        assertEquals(indonesian, read("values-en"));
        assertEquals(indonesian, read("values-zh"));
    }
}
