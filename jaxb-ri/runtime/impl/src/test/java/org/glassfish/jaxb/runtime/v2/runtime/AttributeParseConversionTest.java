/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.glassfish.jaxb.runtime.v2.runtime;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.UnmarshalException;
import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.ValidationEvent;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlRootElement;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * An attribute value that cannot be converted is reported as a validation event,
 * like element content, instead of terminating unmarshalling with a
 * NumberFormatException (<a href="https://github.com/eclipse-ee4j/jaxb-ri/issues/1885">#1885</a>).
 */
public class AttributeParseConversionTest {

    @XmlRootElement(name = "r")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class R {
        @XmlAttribute
        int number = 5;

        @XmlAttribute
        byte small = 3;

        @XmlAttribute
        String text;
    }

    @Test
    public void notANumberIsReported() throws Exception {
        List<ValidationEvent> events = new ArrayList<>();
        R r = unmarshal("<r number='x' text='kept'/>", events);

        assertEquals(1, events.size());
        assertEquals(ValidationEvent.ERROR, events.get(0).getSeverity());
        assertEquals(1, events.get(0).getLocator().getLineNumber());
        // the property keeps its value and the other attributes are still read
        assertEquals(5, r.number);
        assertEquals("kept", r.text);
    }

    @Test
    public void outOfRangeValuesAreReported() throws Exception {
        List<ValidationEvent> events = new ArrayList<>();
        R r = unmarshal("<r number='2147483648' small='128' text='kept'/>", events);

        assertEquals(2, events.size());
        assertEquals(5, r.number);
        assertEquals(3, r.small);
        assertEquals("kept", r.text);
    }

    @Test
    public void validValuesAreUnchanged() throws Exception {
        List<ValidationEvent> events = new ArrayList<>();
        R r = unmarshal("<r number='-2147483648' small='-128'/>", events);

        assertEquals(0, events.size());
        assertEquals(Integer.MIN_VALUE, r.number);
        assertEquals(-128, r.small);
    }

    @Test
    public void handlerCanStopUnmarshalling() throws Exception {
        Unmarshaller u = JAXBContext.newInstance(R.class).createUnmarshaller();
        u.setEventHandler(event -> false);

        assertThrows(UnmarshalException.class, () -> u.unmarshal(new StringReader("<r number='x'/>")));
    }

    private static R unmarshal(String xml, List<ValidationEvent> events) throws Exception {
        Unmarshaller u = JAXBContext.newInstance(R.class).createUnmarshaller();
        u.setEventHandler(event -> {
            events.add(event);
            return true;
        });
        return (R) u.unmarshal(new StringReader(xml));
    }
}
