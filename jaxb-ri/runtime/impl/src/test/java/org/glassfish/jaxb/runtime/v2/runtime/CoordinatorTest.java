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
import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.ValidationEvent;
import jakarta.xml.bind.ValidationEventLocator;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import org.glassfish.jaxb.runtime.v2.runtime.unmarshaller.UnmarshallingContext;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.spec.PSource;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The active {@link Coordinator} is published through a thread local for the duration of each
 * unmarshalling / marshalling callback. These tests pin down the observable contract: the
 * coordinator is visible inside callbacks, nested episodes restore the outer one, and nothing
 * is left visible on the thread afterwards.
 */
public class CoordinatorTest {

    @XmlRootElement(name = "item")
    public static class Item {
        @XmlAttribute
        public int id;
        @XmlElement
        public List<Item> child = new ArrayList<>();
    }

    @Test
    public void noCoordinatorIsVisibleAfterUnmarshalAndMarshal() throws Exception {
        JAXBContext context = JAXBContext.newInstance(Item.class);
        Item item = (Item) context.createUnmarshaller().unmarshal(
                new StringReader("<item id='1'><child id='2'/><child id='3'/></item>"));
        assertEquals(2, item.child.size());
        assertNull(Coordinator._getInstance());

        context.createMarshaller().marshal(item, new ByteArrayOutputStream());
        assertNull(Coordinator._getInstance());
    }

    @Test
    public void nestedUnmarshalRestoresTheOuterCoordinator() throws Exception {
        JAXBContext context = JAXBContext.newInstance(Item.class);
        Unmarshaller outer = context.createUnmarshaller();
        Unmarshaller inner = context.createUnmarshaller();
        List<String> seen = new ArrayList<>();

        outer.setListener(new Unmarshaller.Listener() {
            @Override
            public void afterUnmarshal(Object target, Object parent) {
                UnmarshallingContext before = UnmarshallingContext.getInstance();
                if (((Item) target).id == 2) {
                    try {
                        Item nested = (Item) inner.unmarshal(new StringReader("<item id='9'/>"));
                        seen.add("nested:" + nested.id);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
                // the outer episode must see its own context again after the nested one
                assertSame(before, UnmarshallingContext.getInstance());
                seen.add("after:" + ((Item) target).id);
            }
        });

        Item item = (Item) outer.unmarshal(
                new StringReader("<item id='1'><child id='2'/><child id='3'/></item>"));

        assertEquals(List.of("nested:9", "after:2", "after:3", "after:1"), seen);
        assertEquals(3, item.child.get(1).id);
        assertNull(Coordinator._getInstance());
    }

    @Test
    public void coordinatorIsNotLeakedAfterAFailedUnmarshal() throws Exception {
        JAXBContext context = JAXBContext.newInstance(Item.class);
        try {
            context.createUnmarshaller().unmarshal(new StringReader("<item id='1'><child id='2'></item>"));
        } catch (Exception expected) {
            // malformed document
        }
        assertNull(Coordinator._getInstance());
    }

    /** Minimal coordinator used to drive push/pop directly. */
    private static final class TestCoordinator extends Coordinator {
        void push() {
            pushCoordinator();
        }

        void pop() {
            popCoordinator();
        }

        @Override
        protected ValidationEventLocator getLocation() {
            return null;
        }

        @Override
        public boolean handleEvent(ValidationEvent event) {
            return true;
        }
    }

    /**
     * The unmarshaller pushes and pops the coordinator once per event. Removing the thread local
     * on every pop forces the next push to allocate a new ThreadLocalMap.Entry (a WeakReference
     * subclass, 32 bytes with compressed oops, more without). Keeping the entry alive makes the
     * steady-state push/pop allocation free, so the allocation per cycle must stay far below
     * the size of one Entry.
     */
    @Test
    public void pushAndPopDoNotAllocateAThreadLocalEntryPerCycle() throws Exception {
        Object bean = null;
        Method allocated = null;
        boolean available = false;
        String reason = "";
        try {
            Class<?> factory = Class.forName("java.lang.management.ManagementFactory");
            bean = factory.getMethod("getThreadMXBean").invoke(null);
            Class<?> type = Class.forName("com.sun.management.ThreadMXBean");
            if (!type.isInstance(bean)) {
                reason = "com.sun.management.ThreadMXBean not available";
            } else if (!(Boolean) type.getMethod("isThreadAllocatedMemorySupported").invoke(bean)) {
                reason = "thread allocation accounting not supported";
            } else if (!(Boolean) type.getMethod("isThreadAllocatedMemoryEnabled").invoke(bean)) {
                reason = "thread allocation accounting disabled";
            } else {
                allocated = type.getMethod("getThreadAllocatedBytes", long.class);
                available = true;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            reason = "thread allocation accounting not accessible: " + e;
        }
        if (!available) {
//            Assumptions.assumeTrue(available, reason);
            System.out.printf(reason);
            return;
        }

        TestCoordinator coordinator = new TestCoordinator();
        long threadId = Thread.currentThread().getId();
        int cycles = 100_000;

        // warm up: JIT, and creation of the thread's ThreadLocalMap and of the entry
        for (int i = 0; i < 200_000; i++) {
            coordinator.push();
            coordinator.pop();
        }

        long minBytes = Long.MAX_VALUE;
        for (int round = 0; round < 7; round++) {
            long before = (Long) allocated.invoke(bean, threadId);
            for (int i = 0; i < cycles; i++) {
                coordinator.push();
                coordinator.pop();
            }
            long after = (Long) allocated.invoke(bean, threadId);
            minBytes = Math.min(minBytes, after - before);
        }

        // Threshold: 16 bytes per cycle. The retained entry gives ~0 (only the reflective
        // measurement calls allocate, amortised over 100000 cycles); remove() gives >= 32.
        long limit = 16L * cycles;
        assertTrue("push/pop allocated " + minBytes + " bytes in " + cycles + " cycles (limit " + limit + ")",
                minBytes < limit);
        assertNull(Coordinator._getInstance());
    }
}
