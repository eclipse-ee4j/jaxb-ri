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

package com.sun.xml.xsom.parser;

import com.sun.xml.xsom.XSSchemaSet;
import com.sun.xml.xsom.impl.parser.NGCCRuntimeEx;
import com.sun.xml.xsom.impl.parser.ParserContext;
import com.sun.xml.xsom.impl.parser.state.Schema;
import org.xml.sax.ContentHandler;
import org.xml.sax.EntityResolver;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.parsers.SAXParserFactory;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;

/**
 * Parses possibly multiple W3C XML Schema files and compose
 * them into one grammar.
 *
 * <h2>Security considerations</h2>
 * <p>
 * Following the W3C XML Schema specification, XSOM loads the documents
 * referenced by the {@code schemaLocation} attribute of
 * {@code <xs:include>}, {@code <xs:import>} and {@code <xs:redefine>}.
 * Unless told otherwise, it will open any URL found there, including
 * {@code http(s)} URLs and local {@code file} URLs. This is the same
 * default as the JDK's {@link javax.xml.validation.SchemaFactory}.
 * <p>
 * XSOM is meant to read trusted schemas, typically at build time. When an
 * application parses a schema that may come from an untrusted source, it
 * should restrict which documents XSOM may load, by one or both of:
 * <ul>
 *   <li>setting an {@link EntityResolver} with {@link #setEntityResolver(EntityResolver)}
 *       that resolves allowed references (e.g. from a catalog or local copies)
 *       and rejects the others by throwing a {@link org.xml.sax.SAXException},</li>
 *   <li>limiting the allowed protocols with {@link #setAccessExternalSchema(String)}
 *       or the {@code javax.xml.accessExternalSchema} system property,
 *       for example to {@code "file,jar"}, or to {@code ""} to disallow
 *       loading any referenced document that the entity resolver
 *       did not supply.</li>
 * </ul>
 * <p>
 * The {@link SAXParserFactory} given to XSOM should also have
 * {@link javax.xml.XMLConstants#FEATURE_SECURE_PROCESSING} turned on and DOCTYPE
 * declarations disallowed; {@link XmlFactory#createParserFactory(boolean)} does that.
 *
 * @author Kohsuke Kawaguchi (kohsuke.kawaguchi@sun.com)
 */
public final class XSOMParser {

    /**
     * Name of the system property that sets the default value of
     * {@link #setAccessExternalSchema(String)}. It is the same property that
     * {@link javax.xml.XMLConstants#ACCESS_EXTERNAL_SCHEMA} uses in the JDK.
     */
    public static final String ACCESS_EXTERNAL_SCHEMA_PROPERTY = "javax.xml.accessExternalSchema";

    private EntityResolver entityResolver;
    private ErrorHandler userErrorHandler;
    private String accessExternalSchema = defaultAccessExternalSchema();

    private AnnotationParserFactory apFactory;

    private final ParserContext context;

    /**
     * Creates a new XSOMParser that uses the given SAXParserFactory
     * for creating new SAX parsers.
     * <p>
     * The caller needs to configure
     * it properly with security features initialized by setting
     * XMLConstants.FEATURE_SECURE_PROCESSING feature.
     * Also don't forget to call <code>setNamespaceAware(true)</code>
     * or you'll see some strange errors.
     */
    public XSOMParser(SAXParserFactory factory) {
        this(new JAXPParser(factory));
    }

    /**
     * Creates a new XSOMParser that reads XML Schema from non-standard
     * inputs.
     * <p>
     * By implementing the {@link XMLParser} interface, XML Schema
     * can be read from something other than XML.
     *
     * @param parser This parser will be called to parse XML Schema documents.
     */
    public XSOMParser(XMLParser parser) {
        context = new ParserContext(this, parser);
    }

    /**
     * Parses a new XML Schema document.
     *
     * <p>
     * When using this method, XSOM does not know the system ID of
     * this document, therefore, when this stream contains relative
     * references to other schemas, XSOM will fail to resolve them.
     * To specify an system ID with a stream, use {@link InputSource}
     */
    public void parse(InputStream is) throws SAXException {
        parse(new InputSource(is));
    }

    /**
     * Parses a new XML Schema document.
     *
     * <p>
     * When using this method, XSOM does not know the system ID of
     * this document, therefore, when this reader contains relative
     * references to other schemas, XSOM will fail to resolve them.
     * To specify an system ID with a reader, use {@link InputSource}
     */
    public void parse(Reader reader) throws SAXException {
        parse(new InputSource(reader));
    }

    /**
     * Parses a new XML Schema document.
     */
    public void parse(File schema) throws SAXException, IOException {
        parse(schema.toURI().toURL());
    }

    /**
     * Parses a new XML Schema document.
     */
    public void parse(URL url) throws SAXException {
        parse(url.toExternalForm());
    }

    /**
     * Parses a new XML Schema document.
     */
    public void parse(String systemId) throws SAXException {
        parse(new InputSource(systemId));
    }

    /**
     * Parses a new XML Schema document.
     *
     * <p>
     * Note that if the {@link InputSource} does not have a system ID,
     * XSOM will fail to resolve them.
     */
    public void parse(InputSource source) throws SAXException {
        context.parse(source);
    }


    /**
     * Gets the parser implemented as a ContentHandler.
     * <p>
     * One can feed XML Schema as SAX events to this interface to
     * parse a schema. To parse multiple schema files, feed multiple
     * sets of events.
     *
     * <p>
     * If you don't send a complete event sequence from a startDocument
     * event to an endDocument event, the state of XSOMParser can become
     * unstable. This sometimes happen when you encounter an error while
     * generating SAX events. Don't call the getResult method in that case.
     *
     * <p>
     * This way of reading XML Schema can be useful when XML Schema is
     * not available as a stand-alone XML document.
     * For example, one can feed XML Schema inside a WSDL document.
     */
    public ContentHandler getParserHandler() {
        NGCCRuntimeEx runtime = context.newNGCCRuntime();
        Schema s = new Schema(runtime, false, null);
        runtime.setRootHandler(s);
        return runtime;
    }

    /**
     * Gets the parsed result. Don't call this method until
     * you parse all the schemas.
     *
     * @return If there was any parse error, this method returns null.
     * To receive error information, specify your error handler
     * through the setErrorHandler method.
     * @throws SAXException This exception will never be thrown unless it is thrown
     *                      by an error handler.
     */
    public XSSchemaSet getResult() throws SAXException {
        return context.getResult();
    }

    /**
     * Gets the set of {@link SchemaDocument} that represents
     * parsed documents so far.
     *
     * @return can be empty but never null.
     */
    public Set<SchemaDocument> getDocuments() {
        return new HashSet<>(context.parsedDocuments.keySet());
    }

    public EntityResolver getEntityResolver() {
        return entityResolver;
    }

    /**
     * Set an entity resolver that is used to resolve things
     * like {@code <xsd:import>} and {@code <xsd:include>}.
     *
     * <p>
     * When the resolver returns {@code null}, XSOM loads the referenced
     * location itself, subject to {@link #setAccessExternalSchema(String)}.
     * To reject a reference, throw a {@link org.xml.sax.SAXException}
     * from the resolver.
     */
    public void setEntityResolver(EntityResolver resolver) {
        this.entityResolver = resolver;
    }

    /**
     * Restricts the protocols XSOM may use to load documents referenced by
     * {@code <xs:include>}, {@code <xs:import>} and {@code <xs:redefine>}.
     *
     * <p>
     * The value has the same syntax and meaning as
     * {@link javax.xml.XMLConstants#ACCESS_EXTERNAL_SCHEMA}:
     * <ul>
     *   <li>{@code "all"} allows any protocol (the default),</li>
     *   <li>{@code ""} (empty) allows none,</li>
     *   <li>a comma-separated list of protocols, such as {@code "file,jar"}, allows those
     *       protocols only. A location without a protocol counts as {@code file}.</li>
     * </ul>
     *
     * <p>
     * The restriction applies only to locations that XSOM would load itself,
     * that is when no {@link EntityResolver} is set or it returns {@code null}.
     * An {@link InputSource} returned by the {@link EntityResolver} is used as is.
     * The schema documents passed to the {@code parse} methods directly are not
     * restricted either.
     *
     * <p>
     * A reference that is not allowed is reported to the {@link ErrorHandler}
     * as an error, and the referenced document is not loaded.
     *
     * <p>
     * When not set, the default is the value of the
     * {@code javax.xml.accessExternalSchema} system property,
     * or {@code "all"} if that is not set.
     *
     * @param value the allowed protocols, {@code null} means {@code "all"}
     * @since 4.0.10
     */
    public void setAccessExternalSchema(String value) {
        this.accessExternalSchema = value == null ? "all" : value;
    }

    /**
     * Returns the protocols XSOM may use to load referenced schema documents.
     *
     * @return the current value, never {@code null}
     * @see #setAccessExternalSchema(String)
     * @since 4.0.10
     */
    public String getAccessExternalSchema() {
        return accessExternalSchema;
    }

    private static String defaultAccessExternalSchema() {
        try {
            String v = System.getProperty(ACCESS_EXTERNAL_SCHEMA_PROPERTY);
            return v == null ? "all" : v;
        } catch (SecurityException e) {
            return "all";
        }
    }

    public ErrorHandler getErrorHandler() {
        return userErrorHandler;
    }

    /**
     * Set an error handler that receives all the errors encountered
     * during the parsing.
     */
    public void setErrorHandler(ErrorHandler errorHandler) {
        this.userErrorHandler = errorHandler;
    }

    /**
     * Sets the annotation parser.
     * <p>
     * Annotation parser can be used to parse application-specific
     * annotations inside a schema.
     *
     * <p>
     * For each annotation, new instance of this class will be
     * created and used to parse {@code <xs:annotation>}.
     */
    public void setAnnotationParser(final Class<? extends AnnotationParser> annParser) {
        setAnnotationParser(new AnnotationParserFactory() {
            public AnnotationParser create() {
                try {
                    return

                            annParser.getConstructor().newInstance();
                } catch (IllegalAccessException e) {
                    throw new IllegalAccessError(e.getMessage());
                } catch (ReflectiveOperationException e) {
                    throw new InstantiationError(e.getMessage());
                }
            }
        });
    }

    /**
     * Sets the annotation parser factory.
     *
     * <p>
     * The specified factory will be used to create AnnotationParsers.
     */
    public void setAnnotationParser(AnnotationParserFactory factory) {
        this.apFactory = factory;
    }

    public AnnotationParserFactory getAnnotationParserFactory() {
        return apFactory;
    }
}
