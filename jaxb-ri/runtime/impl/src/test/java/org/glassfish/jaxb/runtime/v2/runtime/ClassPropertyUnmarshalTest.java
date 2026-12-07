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

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.annotation.XmlRootElement;
import org.junit.jupiter.api.Test;

import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Unmarshalling a {@code java.lang.Class} property must load the named class
 * without running its static initializer.
 */
public class ClassPropertyUnmarshalTest {

    @XmlRootElement(name = "holder")
    public static class Holder {
        public Class<?> type;
    }

    static volatile boolean withTcclInitialized;
    static volatile boolean withoutTcclInitialized;

    public static class WithTccl {
        static {
            withTcclInitialized = true;
        }
    }

    public static class WithoutTccl {
        static {
            withoutTcclInitialized = true;
        }
    }

    private static Holder unmarshal(Class<?> target) throws Exception {
        JAXBContext ctx = JAXBContext.newInstance(Holder.class);
        String xml = "<holder><type>" + target.getName() + "</type></holder>";
        return (Holder) ctx.createUnmarshaller().unmarshal(new StringReader(xml));
    }

    @Test
    public void contextClassLoaderDoesNotInitialize() throws Exception {
        Holder h = unmarshal(WithTccl.class);
        assertEquals(WithTccl.class.getName(), h.type.getName());
        assertFalse(withTcclInitialized, "static initializer must not run");
    }

    @Test
    public void fallbackWithoutContextClassLoaderDoesNotInitialize() throws Exception {
        Thread t = Thread.currentThread();
        ClassLoader orig = t.getContextClassLoader();
        JAXBContext ctx = JAXBContext.newInstance(Holder.class);
        String xml = "<holder><type>" + WithoutTccl.class.getName() + "</type></holder>";
        Holder h;
        t.setContextClassLoader(null);
        try {
            h = (Holder) ctx.createUnmarshaller().unmarshal(new StringReader(xml));
        } finally {
            t.setContextClassLoader(orig);
        }
        assertEquals(WithoutTccl.class.getName(), h.type.getName());
        assertFalse(withoutTcclInitialized, "static initializer must not run");
    }
}
