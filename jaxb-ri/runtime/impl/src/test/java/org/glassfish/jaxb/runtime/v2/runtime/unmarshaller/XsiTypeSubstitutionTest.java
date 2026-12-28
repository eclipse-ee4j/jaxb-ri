/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.glassfish.jaxb.runtime.v2.runtime.unmarshaller;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.ValidationEvent;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlValue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An xsi:type may only name a type derived from the one the property declares.
 */
public class XsiTypeSubstitutionTest {

    private static final String XSI = " xmlns:xsi='http://www.w3.org/2001/XMLSchema-instance'";

    @XmlRootElement(name = "root")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Root {
        @XmlElement
        public Animal pet;
        @XmlElement
        public String label;
    }

    @XmlType(name = "animal")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Animal {
        public String name;
    }

    @XmlType(name = "dog")
    public static class Dog extends Animal {
    }

    @XmlType(name = "payment")
    @XmlAccessorType(XmlAccessType.PROPERTY)
    public static class Payment {
        static boolean populated;
        private String account;

        @XmlElement
        public String getAccount() {
            return account;
        }

        public void setAccount(String account) {
            populated = true;
            this.account = account;
        }
    }

    @XmlType(name = "amount")
    public static class Amount {
        @XmlValue
        public int value;
    }

    private final List<String> events = new ArrayList<>();

    @BeforeEach
    public void reset() {
        Payment.populated = false;
        events.clear();
    }

    private Unmarshaller unmarshaller() throws JAXBException {
        JAXBContext context = JAXBContext.newInstance(Root.class, Dog.class, Payment.class, Amount.class);
        Unmarshaller u = context.createUnmarshaller();
        u.setEventHandler(event -> {
            events.add(event.getMessage());
            return event.getSeverity() != ValidationEvent.FATAL_ERROR;
        });
        return u;
    }

    @Test
    public void unrelatedTypeIsNotSubstituted() throws Exception {
        Object o = unmarshaller().unmarshal(new StringReader(
                "<root><pet xsi:type='payment'" + XSI + "><account>attacker</account></pet></root>"));

        Root root = assertInstanceOf(Root.class, o);
        assertEquals(Animal.class, root.pet.getClass());
        assertFalse(Payment.populated, "the named type must not be instantiated or populated");
        assertTrue(events.stream().anyMatch(m -> m.contains("not a subtype")), events.toString());
    }

    @Test
    public void unrelatedTypeIsAnUnmarshalException() throws Exception {
        JAXBContext context = JAXBContext.newInstance(Root.class, Dog.class, Payment.class, Amount.class);
        Unmarshaller u = context.createUnmarshaller();
        u.setEventHandler(event -> false);

        assertThrows(JAXBException.class, () -> u.unmarshal(new StringReader(
                "<root><pet xsi:type='payment'" + XSI + "><account>attacker</account></pet></root>")));
    }

    @Test
    public void derivedTypeIsStillSubstituted() throws Exception {
        Object o = unmarshaller().unmarshal(new StringReader(
                "<root><pet xsi:type='dog'" + XSI + "><name>rex</name></pet></root>"));

        Root root = assertInstanceOf(Root.class, o);
        Dog dog = assertInstanceOf(Dog.class, root.pet);
        assertEquals("rex", dog.name);
        assertEquals(List.of(), events);
    }

    @Test
    public void unrelatedSimpleTypeIsIgnoredOnALeafProperty() throws Exception {
        Object o = unmarshaller().unmarshal(new StringReader(
                "<root><label xsi:type='amount'" + XSI + ">42</label></root>"));

        Root root = assertInstanceOf(Root.class, o);
        assertEquals("42", root.label);
        assertEquals(List.of(), events);
    }
}
