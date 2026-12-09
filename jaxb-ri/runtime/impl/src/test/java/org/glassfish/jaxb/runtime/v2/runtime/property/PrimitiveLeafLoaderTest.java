/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.glassfish.jaxb.runtime.v2.runtime.property;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import org.glassfish.jaxb.runtime.v2.runtime.reflect.Accessor;
import org.glassfish.jaxb.runtime.v2.runtime.reflect.DefaultTransducedAccessor;
import org.glassfish.jaxb.runtime.v2.runtime.unmarshaller.UnmarshallingContext;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

import java.io.StringReader;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The loader of a primitive property bound through a primitive field accessor converts and sets in
 * one call. A real field cannot be made to fail with an IllegalAccessError, so a stub accessor
 * stands in for it.
 */
public class PrimitiveLeafLoaderTest {

    @XmlRootElement(name = "r")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class R {
        public int i;
    }

    @Test
    public void illegalAccessFromAFieldAccessorIsReportedNotThrown() throws Exception {
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Unmarshaller u = JAXBContext.newInstance(R.class).createUnmarshaller();
        u.setListener(new Unmarshaller.Listener() {
            @Override
            public void beforeUnmarshal(Object target, Object parent) {
                DefaultTransducedAccessor<Object> failing = new DefaultTransducedAccessor<>() {
                    @Override public void parse(Object bean, CharSequence lexical) {
                        throw new IllegalAccessError("no access");
                    }
                    @Override public String print(Object bean) { return ""; }
                    @Override public boolean hasValue(Object bean) { return true; }
                };
                // the state is that of the element r, which has a previous (root) state, as text() needs
                UnmarshallingContext.State state = UnmarshallingContext.getInstance().getCurrentState();
                try {
                    new SingleElementLeafProperty.PrimitiveLeafLoader(failing, (Accessor) null, null)
                            .text(state, "1");
                } catch (Throwable t) {
                    thrown.set(t);
                }
            }
        });
        u.unmarshal(new StringReader("<r><i>1</i></r>"));
        assertNotNull(thrown.get(), "the error must be reported as an event, which stops the unmarshal");
        assertTrue(thrown.get() instanceof SAXException, String.valueOf(thrown.get()));
    }
}
