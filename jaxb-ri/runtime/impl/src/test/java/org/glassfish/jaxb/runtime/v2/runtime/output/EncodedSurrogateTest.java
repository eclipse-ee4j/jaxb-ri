/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.glassfish.jaxb.runtime.v2.runtime.output;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A code unit in the surrogate range that is not part of a pair has no UTF-8 encoding, so
 * {@link Encoded} must substitute for it exactly like the charset encoders the other output
 * paths use, and must not consume the character that follows it.
 */
public class EncodedSurrogateTest {

    /** Unpaired surrogates in every position, and the pairs they can be confused with. */
    private static final String[] TEXTS = {
        "\uD83D", "\uDE00", "ab\uD83D", "ab\uDE00", "a\uD83Dbc", "a\uDE00bc",
        "\uD83D\uD83D\uDE00", "\uD83D\uDE00\uDE00", "\uDE00\uD83D", "\uD83Da\uDE00",
        "a\uD83D\uDE00b", "\u00E9\u20AC\uD83D\uDE00\uD83D", "", "plain"
    };

    private static byte[] set(String text) {
        Encoded e = new Encoded();
        e.set(text);
        return Arrays.copyOf(e.buf, e.len);
    }

    private static byte[] setEscape(String text, boolean attribute) {
        Encoded e = new Encoded();
        e.setEscape(text, attribute);
        return Arrays.copyOf(e.buf, e.len);
    }

    @Test
    public void encodingMatchesTheJdk() {
        for (String text : TEXTS) {
            byte[] expected = text.getBytes(StandardCharsets.UTF_8);
            assertArrayEquals(expected, set(text), () -> "set " + describe(text));
            assertArrayEquals(expected, setEscape(text, false), () -> "text " + describe(text));
            assertArrayEquals(expected, setEscape(text, true), () -> "attribute " + describe(text));
        }
    }

    @Test
    public void escapingIsUnaffected() {
        assertEquals("&lt;&amp;?b", new String(setEscape("<&\uD83Db", false), StandardCharsets.UTF_8));
        assertEquals("&quot;?&#x9;", new String(setEscape("\"\uDE00\t", true), StandardCharsets.UTF_8));
        assertEquals("\uD83D\uDE00&amp;", new String(setEscape("\uD83D\uDE00&", false), StandardCharsets.UTF_8));
    }

    @XmlRootElement(name = "root")
    public static class Root {
        @XmlAttribute
        public String att;
        @XmlElement
        public String item;
    }

    private static byte[] marshal(Root root, boolean stream) throws Exception {
        Marshaller m = JAXBContext.newInstance(Root.class).createMarshaller();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (stream) {
            m.marshal(root, out);
        } else {
            m.marshal(root, new OutputStreamWriter(out, StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    /**
     * Marshalling to a stream and to a UTF-8 writer differ only in who encodes the characters,
     * so an unpaired surrogate must come out the same either way instead of throwing
     * {@link StringIndexOutOfBoundsException} or swallowing the next character.
     */
    @Test
    public void marshallingAgreesWithTheWriterPath() throws Exception {
        for (String text : TEXTS) {
            Root root = new Root();
            root.att = text;
            root.item = text;
            assertEquals(new String(marshal(root, false), StandardCharsets.UTF_8),
                    new String(marshal(root, true), StandardCharsets.UTF_8),
                    () -> describe(text));
        }
    }

    private static String describe(String text) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++)
            sb.append(String.format("\\u%04X", (int) text.charAt(i)));
        return sb.toString();
    }
}
