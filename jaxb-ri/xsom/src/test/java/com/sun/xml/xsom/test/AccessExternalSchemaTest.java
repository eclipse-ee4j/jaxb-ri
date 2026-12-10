/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package com.sun.xml.xsom.test;

import com.sun.xml.xsom.XSSchemaSet;
import com.sun.xml.xsom.parser.XSOMParser;
import com.sun.xml.xsom.parser.XmlFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link XSOMParser#setAccessExternalSchema(String)}.
 */
public class AccessExternalSchemaTest {

    private static final String XS = "http://www.w3.org/2001/XMLSchema";

    @TempDir
    Path dir;

    private static final class Errors implements ErrorHandler {
        final List<SAXParseException> errors = new ArrayList<>();
        @Override public void warning(SAXParseException e) { }
        @Override public void error(SAXParseException e) { errors.add(e); }
        @Override public void fatalError(SAXParseException e) { errors.add(e); }
    }

    private static XSOMParser parser(String access, Errors errors) {
        XSOMParser p = new XSOMParser(XmlFactory.createParserFactory(false));
        p.setErrorHandler(errors);
        if (access != null) {
            p.setAccessExternalSchema(access);
        }
        return p;
    }

    private Path write(String name, String content) throws IOException {
        Path f = dir.resolve(name);
        Files.writeString(f, content);
        return f;
    }

    @Test
    public void testDefaultIsAll() {
        if (System.getProperty(XSOMParser.ACCESS_EXTERNAL_SCHEMA_PROPERTY) == null) {
            assertEquals("all", new XSOMParser(XmlFactory.createParserFactory(false)).getAccessExternalSchema());
        }
    }

    @Test
    public void testFileIncludeAllowed() throws Exception {
        write("other.xsd", "<xs:schema xmlns:xs='" + XS + "'><xs:element name='b' type='xs:int'/></xs:schema>");
        Path main = write("main.xsd", "<xs:schema xmlns:xs='" + XS + "'>"
                + "<xs:include schemaLocation='other.xsd'/>"
                + "<xs:element name='a' type='xs:string'/></xs:schema>");
        Errors errors = new Errors();
        XSOMParser p = parser("file", errors);
        p.parse(main.toFile());
        XSSchemaSet result = p.getResult();
        assertTrue(errors.errors.isEmpty(), errors.errors.toString());
        assertNotNull(result);
        assertNotNull(result.getElementDecl("", "b"));
    }

    @Test
    public void testEmptyDeniesInclude() throws Exception {
        write("other.xsd", "<xs:schema xmlns:xs='" + XS + "'><xs:element name='b' type='xs:int'/></xs:schema>");
        Path main = write("main.xsd", "<xs:schema xmlns:xs='" + XS + "'>"
                + "<xs:include schemaLocation='other.xsd'/>"
                + "<xs:element name='a' type='xs:string'/></xs:schema>");
        Errors errors = new Errors();
        XSOMParser p = parser("", errors);
        p.parse(main.toFile());
        assertEquals(1, errors.errors.size(), errors.errors.toString());
        assertTrue(errors.errors.get(0).getMessage().contains("accessExternalSchema"));
        assertNull(p.getResult());
    }

    @Test
    public void testHttpImportDenied() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            server.setSoTimeout(500);
            AtomicBoolean connected = new AtomicBoolean();
            Thread t = new Thread(() -> {
                try (Socket s = server.accept()) {
                    connected.set(true);
                } catch (SocketTimeoutException e) {
                    // expected
                } catch (IOException e) {
                    // ignore
                }
            });
            t.start();

            String schema = "<xs:schema xmlns:xs='" + XS + "'>"
                    + "<xs:import namespace='urn:x' schemaLocation='http://127.0.0.1:"
                    + server.getLocalPort() + "/x.xsd'/>"
                    + "<xs:element name='a' type='xs:string'/></xs:schema>";
            Errors errors = new Errors();
            XSOMParser p = parser("file,jar", errors);
            InputSource is = new InputSource(new ByteArrayInputStream(schema.getBytes(StandardCharsets.UTF_8)));
            is.setSystemId(dir.resolve("main.xsd").toUri().toString());
            p.parse(is);
            t.join();

            assertFalse(connected.get(), "XSOM connected to a denied location");
            assertEquals(1, errors.errors.size(), errors.errors.toString());
            assertTrue(errors.errors.get(0).getMessage().contains("'http'"), errors.errors.get(0).getMessage());
        }
    }
}
