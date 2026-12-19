/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.glassfish.jaxb.runtime.unmarshaller;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Companion to {@link CrLfMarshalUnmarshalTest} for the tab character. XML attribute-value
 * normalization (XML 1.0 3.3.3) turns a literal tab in an attribute value into a space on parse,
 * so a tab must be written as {@code &#9;} to survive a round trip, the same reason CR and LF are
 * already escaped there. The default UTF-8 marshaller left the tab unescaped.
 */
public class TabAttributeEscapeMarshalTest {

    private static final String VALUE = "a\tb\tc";
    private Bean elem;
    private Marshaller marshaller;
    private Unmarshaller unmarshaller;

    @BeforeEach
    public void setUp() throws Exception {
        JAXBContext ctx = JAXBContext.newInstance(Bean.class);
        marshaller = ctx.createMarshaller();
        unmarshaller = ctx.createUnmarshaller();

        elem = new Bean();
        elem.setAttributeString(VALUE);
        elem.setElementString(VALUE);
    }

    @Test
    public void writer() throws Exception {
        StringWriter sw = new StringWriter();
        marshaller.marshal(elem, sw);
        String xml = sw.toString();
        assertTrue(xml.contains("&#9;"), xml);

        Bean back = (Bean) unmarshaller.unmarshal(new StringReader(xml));
        assertEquals(VALUE, back.getAttributeString());
        assertEquals(VALUE, back.getElementString());
    }

    @Test
    public void stream() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        marshaller.marshal(elem, bos);
        String xml = bos.toString(StandardCharsets.UTF_8);
        assertTrue(xml.contains("&#9;"), xml);

        Bean back = (Bean) unmarshaller.unmarshal(new ByteArrayInputStream(bos.toByteArray()));
        assertEquals(VALUE, back.getAttributeString());
        assertEquals(VALUE, back.getElementString());
    }

    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(name = "", propOrder = {"elementString", "attributeString"})
    @XmlRootElement(name = "Bean")
    public static class Bean {

        @XmlElement(name = "ElementString")
        protected String elementString;

        @XmlAttribute(name = "AttributeString")
        protected String attributeString;

        public String getElementString() {
            return elementString;
        }

        public void setElementString(String elementString) {
            this.elementString = elementString;
        }

        public String getAttributeString() {
            return attributeString;
        }

        public void setAttributeString(String attributeString) {
            this.attributeString = attributeString;
        }
    }
}
