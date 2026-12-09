/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 * Copyright (c) 1997, 2022 Oracle and/or its affiliates. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.glassfish.jaxb.runtime.v2.runtime.property;

import org.glassfish.jaxb.runtime.api.AccessorException;
import org.glassfish.jaxb.core.v2.model.core.ID;
import org.glassfish.jaxb.core.v2.model.core.PropertyKind;
import org.glassfish.jaxb.runtime.v2.model.impl.RuntimeModelBuilder;
import org.glassfish.jaxb.runtime.v2.model.runtime.RuntimeElementPropertyInfo;
import org.glassfish.jaxb.runtime.v2.model.runtime.RuntimeTypeRef;
import org.glassfish.jaxb.runtime.v2.runtime.JAXBContextImpl;
import org.glassfish.jaxb.runtime.v2.runtime.Name;
import org.glassfish.jaxb.runtime.v2.runtime.Transducer;
import org.glassfish.jaxb.runtime.v2.runtime.XMLSerializer;
import org.glassfish.jaxb.runtime.v2.runtime.reflect.Accessor;
import org.glassfish.jaxb.runtime.v2.runtime.reflect.TransducedAccessor;
import org.glassfish.jaxb.runtime.v2.util.QNameMap;
import jakarta.xml.bind.JAXBElement;
import org.glassfish.jaxb.runtime.v2.runtime.unmarshaller.*;
import org.xml.sax.SAXException;

import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.lang.reflect.Modifier;

/**
 * {@link Property} that contains a leaf value.
 *
 * @author Kohsuke Kawaguchi (kk@kohsuke.org)
 */
final class SingleElementLeafProperty<BeanT> extends PropertyImpl<BeanT> {

    private final Name tagName;
    private final boolean nillable;
    private final Accessor acc;
    private final String defaultValue;
    private final TransducedAccessor<BeanT> xacc;
    private final boolean improvedXsiTypeHandling;
    private final boolean idRef;
    private final RuntimeTypeRef ref;

    public SingleElementLeafProperty(JAXBContextImpl context, RuntimeElementPropertyInfo prop) {
        super(context, prop);
        ref = prop.getTypes().get(0);
        tagName = context.nameBuilder.createElementName(ref.getTagName());
        assert tagName != null;
        nillable = ref.isNillable();
        defaultValue = ref.getDefaultValue();
        this.acc = prop.getAccessor();

        xacc = TransducedAccessor.get(context, ref);
        assert xacc != null;

        improvedXsiTypeHandling = context.improvedXsiTypeHandling;
        idRef = ref.getSource().id() == ID.IDREF;
    }

    @Override
    public void reset(BeanT o) throws AccessorException {
        acc.set(o, null);
    }

    @Override
    public String getIdValue(BeanT bean) throws AccessorException, SAXException {
        CharSequence id = xacc.print(bean);
        return id == null ? null : id.toString();
    }

    @Override
    public void serializeBody(BeanT o, XMLSerializer w, Object outerPeer) throws SAXException, AccessorException, IOException, XMLStreamException {
        Class valueType = acc.getValueType();
        // a primitive always has a value; asking would read the property getter a second time
        boolean hasValue = valueType.isPrimitive() || xacc.hasValue(o);

        Object obj = null;

        // xsiTypeNeeded() is always false for a primitive property, so don't read
        // (and box) the value just to check it
        if (!valueType.isPrimitive()) {
            try {
                obj = acc.getUnadapted(o);
            } catch (AccessorException ae) {
                // noop
            }
        }

        // check for different type than expected. If found, add xsi:type declaration
        if (xsiTypeNeeded(o, w, obj, valueType)) {
            w.startElement(tagName, outerPeer);
            w.childAsXsiType(obj, fieldName, w.grammar.getBeanInfo(valueType), false);
            w.endElement();
        } else {  // current type is expected
            if (hasValue) {
                xacc.writeLeafElement(w, tagName, o, fieldName);
            } else if (nillable) {
                w.startElement(tagName, null);
                w.writeXsiNilTrue();
                w.endElement();
            }
        }
    }

    /**
     * Checks if xsi type needed to be specified
     */
    private boolean xsiTypeNeeded(BeanT bean, XMLSerializer w, Object value, Class valueTypeClass) {
        if (!improvedXsiTypeHandling) // improved xsi type set
            return false;
        if (acc.isAdapted()) // accessor is not adapted
            return false;
        if (value == null) // value is not null
            return false;
        if (value.getClass().equals(valueTypeClass)) // value represented by different class
            return false;
        if (idRef) // IDREF
            return false;
        if (valueTypeClass.isPrimitive()) // is not primitive
            return false;
        return acc.isValueTypeAbstractable() || isNillableAbstract(bean, w.grammar, value, valueTypeClass);
    }

    /**
     * Checks if element is nillable and represented by abstract class.
     */
    private boolean isNillableAbstract(BeanT bean, JAXBContextImpl context, Object value, Class valueTypeClass) {
        if (!nillable) // check if element is nillable
            return false;
        if (valueTypeClass != Object.class) // required type wasn't recognized
            return false;
        if (bean.getClass() != JAXBElement.class) // is JAXBElement
            return false;
        JAXBElement jaxbElement = (JAXBElement) bean;
        Class valueClass = value.getClass();
        Class declaredTypeClass = jaxbElement.getDeclaredType();
        if (declaredTypeClass.equals(valueClass)) // JAXBElement<class> is different from unadapted class)
            return false;
        if (!declaredTypeClass.isAssignableFrom(valueClass)) // and is subclass from it
            return false;
        if (!Modifier.isAbstract(declaredTypeClass.getModifiers())) // declared class is abstract
            return false;
        return acc.isAbstractable(declaredTypeClass); // and is not builtin type
    }

    @Override
    public void buildChildElementUnmarshallers(UnmarshallerChain chain, QNameMap<ChildLoader> handlers) {
        Loader l = acc.getValueType().isPrimitive()
                ? new PrimitiveLeafLoader(xacc, acc, ref)
                : new LeafPropertyLoader(xacc);
        if (defaultValue != null)
            l = new DefaultValueLoaderDecorator(l, defaultValue);
        if (nillable || chain.context.allNillable)
            l = new XsiNilLoader.Single(l, acc);

        // LeafPropertyXsiLoader doesn't work well with nillable elements.
        // A primitive property cannot hold the value of another type, so xsi:type is ignored for it
        if (improvedXsiTypeHandling && !acc.getValueType().isPrimitive())
            l = new LeafPropertyXsiLoader(l, xacc, acc);

        handlers.put(tagName, new ChildLoader(l, null));
    }


    @Override
    public PropertyKind getKind() {
        return PropertyKind.ELEMENT;
    }

    @Override
    public Accessor getElementPropertyAccessor(String nsUri, String localName) {
        if (tagName.equals(nsUri, localName))
            return acc;
        else
            return null;
    }

    /**
     * Loader for a primitive property, which {@link PropertyFactory#isLeaf} binds as a leaf.
     *
     * <p>
     * Such properties used to be bound through the element node path, where a value that fails
     * to convert leaves the bean receiving {@code null}, i.e. the primitive's default value, once
     * the error has been reported and recovered from. Keep that outcome.
     */
    private static final class PrimitiveLeafLoader extends Loader {
        private final TransducedAccessor xacc;
        private final Accessor acc;
        /**
         * Only for the generic accessor, whose parse() converts and calls the setter in one go:
         * a RuntimeException thrown by a user's setter must not be taken for a conversion error,
         * so the conversion and the setting are done apart, as the element node path did.
         * {@code null} for any other accessor, in particular the primitive field accessors, whose
         * set cannot throw one.
         */
        private final Transducer xducer;

        PrimitiveLeafLoader(TransducedAccessor xacc, Accessor acc, RuntimeTypeRef ref) {
            super(true);
            this.xacc = xacc;
            this.acc = acc;
            this.xducer = xacc instanceof TransducedAccessor.CompositeTransducedAccessorImpl
                    ? RuntimeModelBuilder.createTransducer(ref) : null;
        }

        @Override
        @SuppressWarnings("unchecked")
        public void text(UnmarshallingContext.State state, CharSequence text) throws SAXException {
            if (xducer == null) {
                try {
                    xacc.parse(state.getPrev().getTarget(), text);
                } catch (AccessorException e) {
                    handleGenericException(e, true);
                } catch (RuntimeException e) {
                    handleParseConversionException(state, e);
                    acc.receive(state.getPrev(), null);
                } catch (IllegalAccessError e) {
                    handleGenericError(e);
                }
                return;
            }
            Object value = null;
            try {
                value = xducer.parse(text);
            } catch (AccessorException e) {
                handleGenericException(e, true);
            } catch (RuntimeException e) {
                handleParseConversionException(state, e);
            }
            // received right here, not at the end of the element: text split by a child element
            // sets the property for each piece, as the boxed leaf loader already does
            acc.receive(state.getPrev(), value);
        }
    }
}
