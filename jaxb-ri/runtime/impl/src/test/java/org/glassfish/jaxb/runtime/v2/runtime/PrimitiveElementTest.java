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
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.UnmarshalException;
import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlSeeAlso;
import jakarta.xml.bind.annotation.XmlType;
import jakarta.xml.bind.annotation.XmlValue;
import org.glassfish.jaxb.runtime.AccessorFactory;
import org.glassfish.jaxb.runtime.XmlAccessorFactory;
import org.glassfish.jaxb.runtime.api.JAXBRIContext;
import org.glassfish.jaxb.runtime.v2.runtime.property.Property;
import org.glassfish.jaxb.runtime.v2.runtime.reflect.Accessor;
import org.junit.jupiter.api.Test;

import javax.xml.stream.XMLInputFactory;
import java.io.StringReader;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Single-valued primitive element properties are bound as leaf properties. The expected values
 * below are what the element node path, used for them before, produces: including the reset to
 * the default value after a recovered conversion error, the handling of empty elements, xsi:nil
 * and xsi:type, and the reported events.
 */
public class PrimitiveElementTest {

    private static final String XSI = "xmlns:xsi='http://www.w3.org/2001/XMLSchema-instance'";

    @XmlRootElement(name = "r")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class R {
        public int i = 5;
        public double d = 2.5;
        @XmlElement(nillable = true) public int n = 7;
        public boolean z = true;
        @XmlElement(defaultValue = "11") public long dl = 1;
        public int[] arr;
    }

    private static String run(String doc, boolean stax) throws Exception {
        JAXBContext c = JAXBContext.newInstance(R.class);
        Unmarshaller u = c.createUnmarshaller();
        List<String> events = new ArrayList<>();
        u.setEventHandler(e -> {
            events.add(e.getMessage() + "@" + e.getLocator().getLineNumber() + ":" + e.getLocator().getColumnNumber());
            return true;
        });
        R r = (R) (stax
                ? u.unmarshal(XMLInputFactory.newFactory().createXMLStreamReader(new StringReader(doc)))
                : u.unmarshal(new StringReader(doc)));
        Marshaller m = c.createMarshaller();
        m.setProperty(Marshaller.JAXB_FRAGMENT, true);
        StringWriter w = new StringWriter();
        m.marshal(r, w);
        return r.i + " " + r.d + " " + r.n + " " + r.z + " " + r.dl + " " + (stax ? "" : events + " ") + w;
    }

    @Test
    public void primitiveElementsAreLeafProperties() throws Exception {
        JAXBContextImpl c = (JAXBContextImpl) JAXBContext.newInstance(R.class);
        ClassBeanInfoImpl<?> bi = (ClassBeanInfoImpl<?>) c.getBeanInfo(R.class);
        int leaves = 0;
        for (Property<?> p : bi.properties)
            if (p.getClass().getSimpleName().equals("SingleElementLeafProperty")) leaves++;
        assertEquals(5, leaves);
    }

    @Test
    public void sameOutcomeAsTheNodePath() throws Exception {
        for (boolean stax : new boolean[] {false, true}) {
            assertEquals("0 0.0 0 false 1 " + (stax ? "" : "[Not a number: abc@1:14, x@1:22] ")
                            + "<r><i>0</i><d>0.0</d><n>0</n><z>false</z><dl>1</dl></r>",
                    run("<r><i>abc</i><d>x</d><n xsi:nil='true' " + XSI + "/><z>maybe</z></r>", stax));
            assertEquals("4 2.5 7 true 1 " + (stax ? "" : "[] ") + "<r><i>4</i><d>2.5</d><n>7</n><z>true</z><dl>1</dl></r>",
                    run("<r><i xsi:type='xs:short' xmlns:xs='http://www.w3.org/2001/XMLSchema' " + XSI + ">3</i><i>4</i></r>", stax));
            assertEquals("0 0.0 7 true 11 " + (stax ? "" : "[@1:15] ") + "<r><i>0</i><d>0.0</d><n>7</n><z>true</z><dl>11</dl></r>",
                    run("<r><i/><d></d><dl/></r>", stax));
            assertEquals("9 2.5 7 true 1 " + (stax ? "" : "[] ") + "<r><i>9</i><d>2.5</d><n>7</n><z>true</z><dl>1</dl></r>",
                    run("<r><i xsi:nil='true' " + XSI + ">9</i></r>", stax));
            assertTrue(run("<r><i> -12 </i><d> 1e3 </d><z> 1 </z><dl>-9223372036854775808</dl></r>", stax)
                    .startsWith("-12 1000.0 7 true -9223372036854775808 "));
        }
    }

    @XmlType(name = "w")
    public static class W {
        @XmlValue public String v;
    }

    @XmlRootElement(name = "h")
    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlSeeAlso(W.class)
    public static class Holder {
        public int i;
    }

    /**
     * An int cannot hold the value of a class with a transducer, so xsi:type is ignored for it, as
     * it is when the property is bound through the element node path.
     */
    @Test
    public void xsiTypeOfAValueClassIsIgnoredForAPrimitive() throws Exception {
        Unmarshaller u = JAXBContext.newInstance(Holder.class).createUnmarshaller();
        List<String> events = new ArrayList<>();
        u.setEventHandler(e -> {
            events.add(e.getMessage());
            return true;
        });
        Holder h = (Holder) u.unmarshal(new StringReader("<h><i xsi:type='w' " + XSI + ">3</i></h>"));
        assertEquals(List.of(), events);
        assertEquals(3, h.i);
    }

    @XmlRootElement(name = "g")
    @XmlAccessorType(XmlAccessType.PROPERTY)
    public static class Getters {
        static int primitiveReads, boxedReads;
        private int p = 1;
        private Integer b = 1;
        public int getP() { primitiveReads++; return p; }
        public void setP(int x) { p = x; }
        public Integer getB() { boxedReads++; return b; }
        public void setB(Integer x) { b = x; }
    }

    /**
     * Marshalling a primitive leaf property reads its getter once, as the element node path did
     * before primitive elements were bound as leaves: no hasValue (a primitive always has a value)
     * and no read for the xsi:type check, which can never be needed. The boxed Integer leaf
     * (hasValue, xsi:type check, write: three reads) is unchanged by this.
     */
    @Test
    public void primitiveGetterIsReadOnceWhenMarshalling() throws Exception {
        JAXBContext c = JAXBContext.newInstance(Getters.class);
        Marshaller m = c.createMarshaller();
        m.setProperty(Marshaller.JAXB_FRAGMENT, true);
        Getters.primitiveReads = 0;
        Getters.boxedReads = 0;
        StringWriter w = new StringWriter();
        m.marshal(new Getters(), w);
        assertEquals("<g><b>1</b><p>1</p></g>", w.toString());
        assertEquals(1, Getters.primitiveReads);
        assertEquals(3, Getters.boxedReads);
    }

    public static class SetterRejected extends RuntimeException {
        SetterRejected(String m) { super(m); }
    }

    @XmlRootElement(name = "s")
    @XmlAccessorType(XmlAccessType.PROPERTY)
    public static class Strict {
        static int setterCalls;
        private int age;
        public int getAge() { return age; }
        public void setAge(int x) {
            setterCalls++;
            if (x < 0) throw new SetterRejected("negative age");
            age = x;
        }
    }

    /**
     * An exception thrown by the user's setter is not a conversion error: it must reach the caller,
     * and the setter must not be called a second time with the default value.
     */
    @Test
    public void exceptionFromASetterIsNotAConversionError() throws Exception {
        Unmarshaller u = JAXBContext.newInstance(Strict.class).createUnmarshaller();
        u.setEventHandler(e -> true);
        Strict.setterCalls = 0;
        assertThrows(SetterRejected.class, () -> u.unmarshal(new StringReader("<s><age>-1</age></s>")));
        assertEquals(1, Strict.setterCalls);
    }

    public static class FailingAccessors implements AccessorFactory {
        @Override
        public Accessor createFieldAccessor(Class bean, Field f, boolean readOnly) {
            return new Accessor.FieldReflection(f, readOnly);
        }

        @Override
        public Accessor createPropertyAccessor(Class bean, Method getter, Method setter) {
            return new Accessor<Object, Integer>(int.class) {
                @Override public Integer get(Object o) { return 0; }
                @Override public void set(Object o, Integer v) { throw new IllegalAccessError("no access"); }
            };
        }
    }

    @XmlRootElement(name = "f")
    @XmlAccessorType(XmlAccessType.PROPERTY)
    @XmlAccessorFactory(FailingAccessors.class)
    public static class Inaccessible {
        public int getV() { return 0; }
        public void setV(int x) { }
    }

    /** An IllegalAccessError from the accessor is reported as an UnmarshalException, not thrown as an Error. */
    @Test
    public void illegalAccessIsReportedAsUnmarshalException() throws Exception {
        JAXBContext c = JAXBContext.newInstance(new Class[] {Inaccessible.class},
                Map.of(JAXBRIContext.XMLACCESSORFACTORY_SUPPORT, true));
        Unmarshaller u = c.createUnmarshaller();
        UnmarshalException e = assertThrows(UnmarshalException.class,
                () -> u.unmarshal(new StringReader("<f><v>1</v></f>")));
        StringBuilder chain = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause() != null ? t.getCause() : (t instanceof UnmarshalException ue ? ue.getLinkedException() : null))
            chain.append(t.getMessage()).append('|');
        assertTrue(chain.toString().contains("no access"), chain.toString());
    }
}
