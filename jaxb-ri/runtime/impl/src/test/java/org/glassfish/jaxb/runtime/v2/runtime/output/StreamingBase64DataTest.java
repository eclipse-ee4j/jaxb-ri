/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.glassfish.jaxb.runtime.v2.runtime.output;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamWriter;
import javax.xml.transform.dom.DOMResult;

import jakarta.activation.DataHandler;
import jakarta.activation.DataSource;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Binary data held by a {@link DataHandler} is base64 encoded as it is read,
 * instead of being loaded in memory first
 * (<a href="https://github.com/eclipse-ee4j/jaxb-ri/issues/1827">#1827</a>).
 */
public class StreamingBase64DataTest {

    /** Sizes around the boundaries of the chunks read from the data handler. */
    private static final int[] SIZES = {0, 1, 2, 3, 4, 8191, 24575, 24576, 24577, 49153, 100_000};

    /** Size of the data used to check that it is not loaded in memory as a whole. */
    private static final int BIG = 8 * 1024 * 1024;

    /** How far reading the data may get ahead of writing its encoding. */
    private static final long MAX_READ_AHEAD = 256 * 1024;

    @XmlRootElement(name = "doc")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Doc {
        DataHandler data;
    }

    private static JAXBContext context;

    @BeforeAll
    public static void createContext() throws Exception {
        context = JAXBContext.newInstance(Doc.class);
    }

    @Test
    public void outputStream() throws Exception {
        for (boolean formatted : new boolean[] {false, true}) {
            for (int size : SIZES) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                marshaller(formatted).marshal(doc(size, new Progress()), out);
                assertEncoded(size, out.toString(StandardCharsets.UTF_8));
            }
        }
    }

    @Test
    public void writer() throws Exception {
        for (boolean formatted : new boolean[] {false, true}) {
            for (int size : SIZES) {
                StringWriter out = new StringWriter();
                marshaller(formatted).marshal(doc(size, new Progress()), out);
                assertEncoded(size, out.toString());
            }
        }
    }

    @Test
    public void xmlStreamWriter() throws Exception {
        for (int size : SIZES) {
            StringWriter out = new StringWriter();
            XMLStreamWriter xsw = XMLOutputFactory.newFactory().createXMLStreamWriter(out);
            marshaller(false).marshal(doc(size, new Progress()), xsw);
            xsw.close();
            assertEncoded(size, out.toString());
        }
    }

    @Test
    public void domKeepsASingleTextNode() throws Exception {
        for (int size : SIZES) {
            DOMResult result = new DOMResult();
            marshaller(false).marshal(doc(size, new Progress()), result);
            Node data = ((Document) result.getNode()).getDocumentElement().getFirstChild();
            assertEquals("data", data.getNodeName());
            assertEquals(1, data.getChildNodes().getLength(), "size " + size);
            assertEquals(expected(size), data.getFirstChild().getNodeValue());
        }
    }

    @Test
    public void outputStreamDoesNotLoadAllData() throws Exception {
        for (boolean formatted : new boolean[] {false, true}) {
            Progress progress = new Progress();
            marshaller(formatted).marshal(doc(BIG, progress), new CountingOutputStream(progress));
            assertStreamed(progress);
        }
    }

    @Test
    public void writerDoesNotLoadAllData() throws Exception {
        for (boolean formatted : new boolean[] {false, true}) {
            Progress progress = new Progress();
            marshaller(formatted).marshal(doc(BIG, progress), new CountingWriter(progress));
            assertStreamed(progress);
        }
    }

    @Test
    public void xmlStreamWriterDoesNotLoadAllData() throws Exception {
        Progress progress = new Progress();
        XMLStreamWriter xsw = XMLOutputFactory.newFactory().createXMLStreamWriter(new CountingWriter(progress));
        marshaller(false).marshal(doc(BIG, progress), xsw);
        xsw.close();
        assertStreamed(progress);
    }

    private static Marshaller marshaller(boolean formatted) throws Exception {
        Marshaller m = context.createMarshaller();
        m.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, formatted);
        return m;
    }

    private static Doc doc(int size, Progress progress) {
        Doc doc = new Doc();
        doc.data = new DataHandler(new GeneratedDataSource(size, progress));
        return doc;
    }

    private static byte[] bytes(int size) {
        byte[] b = new byte[size];
        for (int i = 0; i < size; i++) {
            b[i] = value(i);
        }
        return b;
    }

    private static byte value(long i) {
        return (byte) (i * 31 + (i >> 8));
    }

    private static String expected(int size) {
        return Base64.getEncoder().encodeToString(bytes(size));
    }

    private static void assertEncoded(int size, String xml) {
        String content = xml.substring(xml.indexOf("<doc>"));
        if (size == 0) {
            assertTrue(content.matches("<doc>\\s*<data(></data>|/>)\\s*</doc>\\s*"), content);
        } else {
            assertTrue(content.matches("<doc>\\s*<data>" + Pattern.quote(expected(size)) + "</data>\\s*</doc>\\s*"),
                    "size " + size);
        }
    }

    private static void assertStreamed(Progress progress) {
        assertEquals(BIG, progress.read);
        assertTrue(progress.written >= (long) BIG / 3 * 4, "written " + progress.written);
        assertTrue(progress.maxReadAhead < MAX_READ_AHEAD,
                "the data was read " + progress.maxReadAhead + " bytes ahead of the output");
    }

    /**
     * Tracks how many bytes of the binary data have been read compared to how
     * much of their encoding has been written.
     */
    private static final class Progress {
        long read;
        long written;
        long maxReadAhead;

        void read(int n) {
            read += n;
            // 4 base64 characters represent 3 bytes
            maxReadAhead = Math.max(maxReadAhead, read - written / 4 * 3);
        }
    }

    private static final class GeneratedDataSource implements DataSource {
        private final int size;
        private final Progress progress;

        GeneratedDataSource(int size, Progress progress) {
            this.size = size;
            this.progress = progress;
        }

        @Override
        public InputStream getInputStream() {
            return new InputStream() {
                private long pos;

                @Override
                public int read() {
                    if (pos >= size) {
                        return -1;
                    }
                    progress.read(1);
                    return value(pos++) & 0xFF;
                }

                @Override
                public int read(byte[] b, int off, int len) {
                    if (pos >= size) {
                        return -1;
                    }
                    int n = (int) Math.min(len, size - pos);
                    for (int i = 0; i < n; i++) {
                        b[off + i] = value(pos++);
                    }
                    progress.read(n);
                    return n;
                }
            };
        }

        @Override
        public OutputStream getOutputStream() {
            throw new UnsupportedOperationException();
        }

        @Override
        public String getContentType() {
            return "application/octet-stream";
        }

        @Override
        public String getName() {
            return null;
        }
    }

    private static final class CountingOutputStream extends OutputStream {
        private final Progress progress;

        CountingOutputStream(Progress progress) {
            this.progress = progress;
        }

        @Override
        public void write(int b) {
            progress.written++;
        }

        @Override
        public void write(byte[] b, int off, int len) {
            progress.written += len;
        }
    }

    private static final class CountingWriter extends Writer {
        private final Progress progress;

        CountingWriter(Progress progress) {
            this.progress = progress;
        }

        @Override
        public void write(char[] cbuf, int off, int len) {
            progress.written += len;
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() throws IOException {
        }
    }
}
