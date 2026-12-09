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
import jakarta.xml.bind.UnmarshalException;
import jakarta.xml.bind.Unmarshaller;
import org.glassfish.jaxb.runtime.v2.runtime.PrimitiveElementTest;
import org.glassfish.jaxb.runtime.v2.runtime.reflect.Accessor;
import org.glassfish.jaxb.runtime.v2.runtime.reflect.DefaultTransducedAccessor;
import org.glassfish.jaxb.runtime.v2.runtime.unmarshaller.UnmarshallingContext;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

import java.io.StringReader;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The loader of a primitive property bound through a primitive field accessor converts and sets in
 * one call. A real field cannot be made to fail with an IllegalAccessError, so a stub accessor
 * stands in for it. The bean is taken from PrimitiveElementTest because the model package of this
 * test is not open to JAXB.
 */
public class PrimitiveLeafLoaderTest {

    @Test
    public void illegalAccessFromAFieldAccessorIsReportedNotThrown() throws Exception {
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Unmarshaller u = JAXBContext.newInstance(PrimitiveElementTest.R.class).createUnmarshaller();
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
        UnmarshalException e = assertThrows(UnmarshalException.class,
                () -> u.unmarshal(new StringReader("<r><i>1</i></r>")));
        // reported as a validation event, i.e. as a SAXException, and not thrown as the Error itself
        assertTrue(thrown.get() instanceof SAXException, String.valueOf(thrown.get()));
        assertTrue(thrown.get().getMessage().contains("no access"), thrown.get().getMessage());
        StringBuilder chain = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause() != null ? t.getCause() : (t instanceof UnmarshalException ue ? ue.getLinkedException() : null))
            chain.append(t.getMessage()).append('|');
        assertTrue(chain.toString().contains("no access"), chain.toString());
    }
}
