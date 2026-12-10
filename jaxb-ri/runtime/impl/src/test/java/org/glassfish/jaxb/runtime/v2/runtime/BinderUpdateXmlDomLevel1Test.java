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

import javax.xml.parsers.DocumentBuilderFactory;

import jakarta.xml.bind.Binder;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.adapters.XmlAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@code Binder.updateXML} for an object that is not an element (no {@code @XmlRootElement})
 * takes the element name from the DOM node. Nodes created by a DOM Level 1 method
 * ({@code createElement}, or a parser that is not namespace aware) have no local name,
 * which used to fail with an {@code IllegalArgumentException} from the {@code QName}
 * constructor (<a href="https://github.com/eclipse-ee4j/jaxb-ri/issues/1807">#1807</a>).
 */
public class BinderUpdateXmlDomLevel1Test {

    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Item {
        String name;
    }

    private static Document parse(String xml, boolean namespaceAware) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(namespaceAware);
        return dbf.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
    }

    @Test
    public void testNotNamespaceAwareDocument() throws Exception {
        Document doc = parse("<root><item><name>a</name></item><last/></root>", false);
        Element root = doc.getDocumentElement();
        Element item = (Element) root.getFirstChild();
        assertNull(item.getLocalName());

        Binder<Node> binder = JAXBContext.newInstance(Item.class).createBinder();
        Item bean = binder.unmarshal(item, Item.class).getValue();
        assertEquals("a", bean.name);
        bean.name = "b";
        Element updated = (Element) binder.updateXML(bean);

        assertSame(root, updated.getParentNode());
        assertSame(updated, root.getFirstChild());
        assertEquals("last", ((Element) updated.getNextSibling()).getTagName());
        assertEquals("item", updated.getTagName());
        assertNull(updated.getNamespaceURI());
        assertEquals("b", updated.getElementsByTagName("name").item(0).getTextContent());
    }

    @Test
    public void testLevel1ElementWithPrefix() throws Exception {
        Document doc = parse("<root xmlns:p='urn:test'/>", true);
        Element root = doc.getDocumentElement();
        Element item = doc.createElement("p:item");
        root.appendChild(item);
        Element name = doc.createElement("name");
        name.setTextContent("a");
        item.appendChild(name);
        assertNull(item.getLocalName());

        Binder<Node> binder = JAXBContext.newInstance(Item.class).createBinder();
        Item bean = binder.unmarshal(item, Item.class).getValue();
        bean.name = "b";
        Element updated = (Element) binder.updateXML(bean);

        assertSame(root, updated.getParentNode());
        assertEquals("urn:test", updated.getNamespaceURI());
        assertEquals("item", updated.getLocalName());
        assertEquals("b", updated.getElementsByTagName("name").item(0).getTextContent());
    }

    @Test
    public void testLevel1ElementWithUnboundPrefix() throws Exception {
        Document doc = parse("<root/>", true);
        Element root = doc.getDocumentElement();
        Element item = doc.createElement("q:item");
        root.appendChild(item);

        Binder<Node> binder = JAXBContext.newInstance(Item.class).createBinder();
        Item bean = binder.unmarshal(item, Item.class).getValue();
        bean.name = "b";
        assertThrows(JAXBException.class, () -> binder.updateXML(bean));
        // the DOM is left untouched
        assertSame(item, root.getFirstChild());
    }

    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Failing {
        @XmlJavaTypeAdapter(FailingAdapter.class)
        String value;
    }

    public static class FailingAdapter extends XmlAdapter<String, String> {
        @Override
        public String unmarshal(String v) {
            return v;
        }

        @Override
        public String marshal(String v) {
            throw new IllegalStateException("marshal failure");
        }
    }

    @Test
    public void testDomUntouchedWhenMarshalFails() throws Exception {
        Document doc = parse("<root><failing><value>a</value></failing><last/></root>", true);
        Element root = doc.getDocumentElement();
        Element failing = (Element) root.getFirstChild();

        Binder<Node> binder = JAXBContext.newInstance(Failing.class).createBinder();
        Failing bean = binder.unmarshal(failing, Failing.class).getValue();
        assertThrows(JAXBException.class, () -> binder.updateXML(bean));
        assertSame(failing, root.getFirstChild());
        assertEquals(2, root.getChildNodes().getLength());
        assertEquals("last", ((Element) failing.getNextSibling()).getTagName());
    }
}
