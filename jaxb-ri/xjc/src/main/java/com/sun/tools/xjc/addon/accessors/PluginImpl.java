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

package com.sun.tools.xjc.addon.accessors;

import com.sun.codemodel.JAnnotationArrayMember;
import com.sun.codemodel.JAnnotationUse;
import com.sun.codemodel.JAnnotationValue;
import com.sun.codemodel.JClass;
import com.sun.codemodel.JDefinedClass;
import com.sun.codemodel.JFieldVar;
import com.sun.codemodel.JMethod;
import com.sun.codemodel.JMod;
import com.sun.codemodel.JType;
import com.sun.tools.xjc.Options;
import com.sun.tools.xjc.Plugin;
import com.sun.tools.xjc.model.CAttributePropertyInfo;
import com.sun.tools.xjc.model.CPropertyInfo;
import com.sun.tools.xjc.model.CReferencePropertyInfo;
import com.sun.tools.xjc.outline.ClassOutline;
import com.sun.tools.xjc.outline.FieldOutline;
import com.sun.tools.xjc.outline.Outline;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;
import org.xml.sax.ErrorHandler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Switches generated classes to {@link XmlAccessType#PROPERTY} access.
 *
 * <p>
 * Besides changing {@link XmlAccessorType}, the mapping annotations XJC puts
 * on fields are moved to the corresponding getters, since an annotated field
 * would otherwise be bound in addition to its getter/setter pair.
 * Element and attribute names and {@link XmlType#propOrder()} are adjusted
 * where the JavaBean property name derived from the getter differs from
 * the field name.
 *
 * @author
 *     Martin Grebac (martin.grebac@sun.com)
 */
public class PluginImpl extends Plugin {

    private static final String JAXB_ANNOTATION_PKG = "jakarta.xml.bind.annotation.";

    @Override
    public String getOptionName() {
        return "Xpropertyaccessors";
    }

    @Override
    public String getUsage() {
        return "  -Xpropertyaccessors :  Use XmlAccessType PROPERTY instead of FIELD for generated classes";
    }

    @Override
    public boolean run(Outline model, Options opt, ErrorHandler errorHandler ) {
        for (ClassOutline co : model.getClasses()) {
            JDefinedClass clazz = co.implClass;
            JAnnotationUse accessorType = findAnnotation(clazz.annotations(), XmlAccessorType.class);
            if (accessorType == null) {
                continue;
            }
            accessorType.param("value", XmlAccessType.PROPERTY);

            // Java field name -> JavaBean property name of its getter
            Map<String, String> renamed = new HashMap<>();
            for (FieldOutline fo : co.getDeclaredFields()) {
                CPropertyInfo prop = fo.getPropertyInfo();
                String fieldName = prop.getName(false);
                JFieldVar field = clazz.fields().get(fieldName);
                if (field == null || (field.mods().getValue() & JMod.STATIC) != 0) {
                    continue;
                }
                JMethod getter = findGetter(clazz, prop.getName(true));
                JMethod setter = findSetter(clazz, prop.getName(true));
                if (getter == null || (setter != null
                        && !setter.params().get(0).type().fullName().equals(getter.type().fullName()))) {
                    // No usable getter/setter pair, ie. 'int getX()' with 'setX(Integer)' generated
                    // for an attribute with a default value. The runtime would only see a read-only
                    // property, so keep the field bound; it is bound regardless of the access type
                    // as long as it is annotated.
                    if (!hasJaxbAnnotation(field)) {
                        field.annotate(XmlElement.class);
                    }
                    continue;
                }
                String propertyName = decapitalize(getter.name().substring(getter.name().startsWith("is") ? 2 : 3));
                moveAnnotations(field, getter, fieldName, !propertyName.equals(fieldName), setter != null);
                if (!propertyName.equals(fieldName)) {
                    renamed.put(fieldName, propertyName);
                }
            }

            if (!renamed.isEmpty()) {
                updatePropOrder(co, renamed);
            }
        }
        return true;
    }

    private static void moveAnnotations(JFieldVar field, JMethod getter, String xmlName,
                                        boolean nameDiffers, boolean hasSetter) {
        List<JAnnotationUse> jaxb = new ArrayList<>();
        for (JAnnotationUse a : field.annotations()) {
            if (a.getAnnotationClass().fullName().startsWith(JAXB_ANNOTATION_PKG)) {
                jaxb.add(a);
            }
        }

        if (jaxb.isEmpty()) {
            // An unannotated field maps to an element named after the field.
            // Getter-only properties are bound only if annotated.
            if (nameDiffers || !hasSetter) {
                JAnnotationUse xe = getter.annotate(XmlElement.class);
                if (nameDiffers) {
                    xe.param("name", xmlName);
                }
            }
            return;
        }

        for (JAnnotationUse a : jaxb) {
            JAnnotationUse copy = getter.annotate(a.getAnnotationClass());
            for (Map.Entry<String, JAnnotationValue> e : a.getAnnotationMembers().entrySet()) {
                copy.param(e.getKey(), e.getValue());
            }
            if (nameDiffers && !copy.getAnnotationMembers().containsKey("name")
                    && (isA(copy, XmlElement.class) || isA(copy, XmlAttribute.class))) {
                // the default name would now be derived from the getter
                copy.param("name", xmlName);
            }
            field.removeAnnotation(a);
        }
    }

    /**
     * {@code propOrder} lists Java field names under FIELD access,
     * but JavaBean property names under PROPERTY access.
     */
    private static void updatePropOrder(ClassOutline co, Map<String, String> renamed) {
        JAnnotationUse xmlType = findAnnotation(co.implClass.annotations(), XmlType.class);
        if (xmlType == null || !co.target.isOrdered()) {
            return;
        }
        JAnnotationArrayMember propOrder = xmlType.paramArray("propOrder");
        // mirrors BeanGenerator
        for (CPropertyInfo p : co.target.getProperties()) {
            if (p instanceof CAttributePropertyInfo
                    || (p instanceof CReferencePropertyInfo && ((CReferencePropertyInfo) p).isDummy())) {
                continue;
            }
            String name = p.getName(false);
            propOrder.param(renamed.getOrDefault(name, name));
        }
    }

    private static JMethod findGetter(JDefinedClass clazz, String publicName) {
        JMethod m = clazz.getMethod("get" + publicName, new JType[0]);
        if (m == null) {
            m = clazz.getMethod("is" + publicName, new JType[0]);
        }
        return m;
    }

    private static JMethod findSetter(JDefinedClass clazz, String publicName) {
        String name = "set" + publicName;
        for (JMethod m : clazz.methods()) {
            if (m.name().equals(name) && m.params().size() == 1) {
                return m;
            }
        }
        return null;
    }

    private static boolean hasJaxbAnnotation(JFieldVar field) {
        for (JAnnotationUse a : field.annotations()) {
            if (a.getAnnotationClass().fullName().startsWith(JAXB_ANNOTATION_PKG)) {
                return true;
            }
        }
        return false;
    }

    private static JAnnotationUse findAnnotation(Iterable<JAnnotationUse> annotations, Class<?> type) {
        for (JAnnotationUse a : annotations) {
            if (isA(a, type)) {
                return a;
            }
        }
        return null;
    }

    private static boolean isA(JAnnotationUse a, Class<?> type) {
        JClass c = a.getAnnotationClass();
        return c.fullName().equals(type.getName());
    }

    /**
     * Same as {@code java.beans.Introspector.decapitalize}, which is what
     * the JAXB runtime uses to derive a property name from a getter.
     */
    private static String decapitalize(String s) {
        if (s.isEmpty() || (s.length() > 1 && Character.isUpperCase(s.charAt(1))
                && Character.isUpperCase(s.charAt(0)))) {
            return s;
        }
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }
}
