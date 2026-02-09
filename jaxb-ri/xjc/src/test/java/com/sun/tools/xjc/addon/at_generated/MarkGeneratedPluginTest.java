/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package com.sun.tools.xjc.addon.at_generated;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import com.sun.tools.xjc.Driver;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Code generated with {@code -mark-generated} must be marked as {@code @Generated}.
 *
 * @see <a href="https://github.com/eclipse-ee4j/jaxb-ri/issues/1440">issue 1440</a>
 */
public class MarkGeneratedPluginTest {

    private static final String GENERATED = "@Generated(value = \"com.sun.tools.xjc.Driver\", comments = \"JAXB RI v";

    @Rule
    public TemporaryFolder tmpFolder = new TemporaryFolder();

    @Test
    public void testMarkGenerated() throws Exception {
        Path tmp = tmpFolder.newFolder().toPath();
        Path xsd = Paths.get(MarkGeneratedPluginTest.class.getResource("/schemas/issue1440/schema.xsd").toURI());
        Path xjb = Paths.get(MarkGeneratedPluginTest.class.getResource("/schemas/issue1440/binding.xjb").toURI());

        ByteArrayOutputStream log = new ByteArrayOutputStream();
        PrintStream ps = new PrintStream(log, true, StandardCharsets.UTF_8);
        int rc = Driver.run(new String[]{"-mark-generated", "-noDate", "-no-header",
                "-d", tmp.toString(), "-b", xjb.toString(), xsd.toString()}, ps, ps);
        assertEquals(log.toString(StandardCharsets.UTF_8), 0, rc);

        // adapters for <javaType> conversions end up in the package of the built-in XML Schema type
        // used by a property...
        String adapter1 = read(tmp, "org/w3/_2001/xmlschema/Adapter1.java");
        assertContains(adapter1, "public class Adapter1 extends XmlAdapter<String, Long>");
        assertGenerated(adapter1, "public class Adapter1");
        assertGenerated(adapter1, "public Long unmarshal(String value)");
        assertGenerated(adapter1, "public String marshal(Long value)");
        assertEquals(adapter1, 3, count(adapter1));

        // ...or by a global element only
        String adapter2 = read(tmp, "org/w3/_2001/xmlschema/Adapter2.java");
        assertContains(adapter2, "public class Adapter2 extends XmlAdapter<String, Integer>");
        assertGenerated(adapter2, "public class Adapter2");
        assertGenerated(adapter2, "public Integer unmarshal(String value)");
        assertGenerated(adapter2, "public String marshal(Integer value)");
        assertEquals(adapter2, 3, count(adapter2));

        // enum class
        String gh1440Enum = read(tmp, "org/example/document/Gh1440Enum.java");
        assertGenerated(gh1440Enum, "public enum Gh1440Enum");
        assertEquals(gh1440Enum, 1, count(gh1440Enum));

        // bean classes with their fields and methods
        String gh1440Type = read(tmp, "org/example/document/Gh1440Type.java");
        assertGenerated(gh1440Type, "public class Gh1440Type");
        assertGenerated(gh1440Type, "protected Long value;");
        assertGenerated(gh1440Type, "public Long getValue()");
        assertGenerated(gh1440Type, "public void setValue(Long value)");
        assertGenerated(gh1440Type, "protected Gh1440Enum enumValue;");
        assertGenerated(gh1440Type, "public Gh1440Enum getEnumValue()");
        assertGenerated(gh1440Type, "public void setEnumValue(Gh1440Enum value)");
        // Gh1440Type: class, 2 fields, 4 methods
        assertEquals(gh1440Type, 7, count(gh1440Type));

        // bean classes, including nested ones, with their fields and methods
        String root = read(tmp, "org/example/document/Root.java");
        assertGenerated(root, "public class Root");
        assertGenerated(root, "public static class Item");
        assertGenerated(root, "protected String v;");
        assertGenerated(root, "public String getV()");
        assertGenerated(root, "public void setV(String value)");
        assertGenerated(root, "protected Long u;");
        assertGenerated(root, "public Long getU()");
        // Root: class, 3 fields, 5 methods; Root.Item: class, 1 field, 2 methods
        assertEquals(root, 13, count(root));

        String color = read(tmp, "org/example/document/Color.java");
        assertGenerated(color, "public enum Color");
        assertEquals(color, 1, count(color));

        String of = read(tmp, "org/example/document/ObjectFactory.java");
        assertGenerated(of, "public class ObjectFactory");
        assertEquals(of, 1, count(of));

        // the package is not marked
        String pkg = read(tmp, "org/example/document/package-info.java");
        assertEquals(pkg, 0, count(pkg));
    }

    private static String read(Path dir, String file) throws IOException {
        // drop javadoc and normalize whitespace
        return Files.readString(dir.resolve(file), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("\\s+", " ");
    }

    private static int count(String src) {
        return src.split("@Generated\\(", -1).length - 1;
    }

    private static void assertGenerated(String src, String declaration) {
        int idx = src.indexOf(declaration);
        assertTrue("'" + declaration + "' not found in:\n" + src, idx > 0);
        // the annotation immediately precedes the declaration
        int ann = src.lastIndexOf("@Generated(", idx);
        assertTrue("'" + declaration + "' is not marked as @Generated in:\n" + src,
                ann >= 0 && src.startsWith(GENERATED, ann)
                        && src.indexOf("\")", ann) + 3 == idx);
    }

    private static void assertContains(String src, String expected) {
        assertTrue("'" + expected + "' not found in:\n" + src, src.contains(expected));
    }
}