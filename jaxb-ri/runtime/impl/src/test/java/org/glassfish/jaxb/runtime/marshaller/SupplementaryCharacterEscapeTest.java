/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.glassfish.jaxb.runtime.marshaller;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import org.glassfish.jaxb.core.marshaller.CharacterEscapeHandler;
import org.glassfish.jaxb.core.marshaller.DumbEscapeHandler;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.StringWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A character reference has to denote a single character, so the escape handlers used for the
 * non-UTF encodings must reference the code point of a supplementary character and not each of
 * its two surrogate code units.
 */
public class SupplementaryCharacterEscapeTest {

    /** U+1F600 GRINNING FACE, as the surrogate pair Java strings hold it. */
    private static final String SMILE = "😀";

    @XmlRootElement(name = "root")
    public static class Root {
        @XmlAttribute
        public String att;
        @XmlElement
        public String item;
    }

    private static String escape(CharacterEscapeHandler handler, String text, boolean attribute)
            throws Exception {
        StringWriter w = new StringWriter();
        handler.escape(text.toCharArray(), 0, text.length(), attribute, w);
        return w.toString();
    }

    @Test
    public void codePointIsReferencedOnce() throws Exception {
        CharacterEscapeHandler[] handlers = {
            DumbEscapeHandler.theInstance,
            new NioEscapeHandler("ASCII"),
            new NioEscapeHandler("ISO-8859-1")
        };
        for (CharacterEscapeHandler handler : handlers) {
            for (boolean attribute : new boolean[] {false, true}) {
                assertEquals("a&#128512;b", escape(handler, "a" + SMILE + "b", attribute),
                        () -> handler.getClass().getName() + " attribute=" + attribute);
            }
        }
    }

    /** A charset that covers the supplementary planes keeps the characters it can encode. */
    @Test
    public void encodablePairIsNotEscaped() throws Exception {
        Charset gb18030 = Charset.forName("GB18030");
        assumeTrue(gb18030.newEncoder().canEncode(SMILE));
        assertEquals("a" + SMILE + "b", escape(new NioEscapeHandler("GB18030"), "a" + SMILE + "b", false));
    }

    /** Lone surrogates are not characters at all; they keep being written one reference each. */
    @Test
    public void isolatedSurrogateIsUnchanged() throws Exception {
        assertEquals("&#55357;", escape(DumbEscapeHandler.theInstance, "\uD83D", false));
        assertEquals("&#56832;a", escape(new NioEscapeHandler("ASCII"), "\uDE00a", false));
    }

    @Test
    public void marshalledDocumentCanBeReadBack() throws Exception {
        Root root = new Root();
        root.att = "att " + SMILE;
        root.item = "item " + SMILE;

        JAXBContext context = JAXBContext.newInstance(Root.class);
        Marshaller m = context.createMarshaller();
        m.setProperty(Marshaller.JAXB_ENCODING, "US-ASCII");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        m.marshal(root, out);

        String xml = new String(out.toByteArray(), StandardCharsets.US_ASCII);
        assertTrue(xml.contains("&#128512;"), xml);

        Root back = (Root) context.createUnmarshaller()
                .unmarshal(new ByteArrayInputStream(out.toByteArray()));
        assertEquals(root.att, back.att);
        assertEquals(root.item, back.item);
    }
}
