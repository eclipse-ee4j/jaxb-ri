/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package com.sun.tools.xjc.addon.accessors;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Pattern;

import com.sun.tools.xjc.Driver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Classes generated with {@code -Xpropertyaccessors} must be usable by the JAXB runtime.
 *
 * @see <a href="https://github.com/eclipse-ee4j/jaxb-ri/issues/1285">issue 1285</a>
 */
public class PropertyAccessorsPluginTest {

    private static final String XML =
            "<Model xmlns=\"urn:issue1285\" id=\"i1\" vErsion=\"3\" level=\"7\">"
                    + "<Code>c</Code>"
                    + "<FOO>f</FOO>"
                    + "<aBc>a</aBc>"
                    + "<class>k</class>"
                    + "<flag>true</flag>"
                    + "<item>1</item>"
                    + "<item>2</item>"
                    + "</Model>";

    @Test
    public void testAnnotationsOnGetters(@TempDir Path tmp) throws Exception {
        Path xsd = Paths.get(PropertyAccessorsPluginTest.class.getResource("/schemas/issue1285/accessors.xsd").toURI());

        ByteArrayOutputStream log = new ByteArrayOutputStream();
        PrintStream ps = new PrintStream(log, true, StandardCharsets.UTF_8);
        int rc = Driver.run(new String[]{"-extension", "-Xpropertyaccessors", "-npa", "-no-header",
                "-p", "issue1285", "-d", tmp.toString(), xsd.toString()}, ps, ps);
        assertEquals(0, rc, log.toString(StandardCharsets.UTF_8));

        // drop javadoc and normalize whitespace
        String src = Files.readString(tmp.resolve("issue1285/Model.java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("\\s+", " ");

        assertContains(src, "@XmlAccessorType(XmlAccessType.PROPERTY)");
        // propOrder lists JavaBean property names derived from getters
        assertContains(src, "propOrder = { \"code\", \"FOO\", \"ABc\", \"clazz\", \"flag\", \"item\" }");

        // fields are not annotated...
        for (String field : List.of("String code;", "String foo;", "String aBc;", "String clazz;",
                "Boolean flag;", "List<Integer> item;", "String id;", "Integer vErsion;")) {
            assertContains(src, "protected " + field);
            assertFalse(Pattern.compile("@\\w+(\\([^)]*\\))? protected " + Pattern.quote(field)).matcher(src).find(),
                    () -> "annotated field '" + field + "' in:\n" + src);
        }
        // ...getters are, with an explicit name where the getter derived one differs
        assertContains(src, "@XmlElement(name = \"Code\", namespace = \"urn:issue1285\", required = true) public String getCode()");
        assertContains(src, "@XmlElement(name = \"FOO\", namespace = \"urn:issue1285\", required = true) public String getFOO()");
        assertContains(src, "@XmlElement(namespace = \"urn:issue1285\", name = \"aBc\") public String getABc()");
        assertContains(src, "@XmlElement(name = \"class\", namespace = \"urn:issue1285\") public String getClazz()");
        assertContains(src, "@XmlElement(namespace = \"urn:issue1285\") public Boolean isFlag()");
        assertContains(src, "@XmlElement(namespace = \"urn:issue1285\", type = Integer.class) public List<Integer> getItem()");
        assertContains(src, "@XmlAttribute(name = \"id\") public String getId()");
        assertContains(src, "@XmlAttribute(name = \"vErsion\") public Integer getVErsion()");

        // 'int getLevel()' does not pair with 'setLevel(Integer)', the field stays bound
        assertContains(src, "@XmlAttribute(name = \"level\") protected Integer level;");
        assertContains(src, "} public int getLevel()");
    }

    private static void assertContains(String src, String expected) {
        assertTrue(src.contains(expected), () -> "'" + expected + "' not found in:\n" + src);
    }
}
