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

package org.glassfish.jaxb.runtime.v2.runtime.unmarshaller;

import com.sun.istack.Nullable;
import org.glassfish.jaxb.runtime.DatatypeConverterImpl;
import org.glassfish.jaxb.runtime.v2.runtime.XMLSerializer;
import org.glassfish.jaxb.runtime.v2.runtime.output.Pcdata;
import org.glassfish.jaxb.runtime.v2.runtime.output.UTF8XmlOutput;
import org.glassfish.jaxb.runtime.v2.util.ByteArrayOutputStreamEx;
import jakarta.activation.DataHandler;
import jakarta.activation.DataSource;
import org.xml.sax.ContentHandler;
import org.xml.sax.SAXException;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Fed to unmarshaller when the 'text' data is actually
 * a virtual image of base64 encoding of the binary data
 * transferred on the wire.
 *
 * Used for the MTOM support.
 *
 * This object is mutable and the owner of this object can
 * reuse it with new data.
 *
 * Also used by the marshaller to write out the binary data
 * that could be possibly attached.
 *
 * @see XmlVisitor#text(CharSequence)
 * @see XMLSerializer#text(Pcdata,String)
 *
 * @author Kohsuke Kawaguchi, Martin Grebac
 */
public final class Base64Data extends Pcdata {

    /**
     * Number of bytes read and encoded at once when the data is written out
     * directly from a {@link DataHandler}.
     *
     * <p>
     * Must be a multiple of 3, so that only the last chunk can need padding.
     */
    private static final int CHUNK_SIZE = 3 * 1024 * 8;

    // either dataHandler or (data,dataLen,mimeType?) must be present
    private DataHandler dataHandler;
    private byte[] data;
    /**
     * Length of the valid data in {@link #data}.
     */
    private int dataLen;
    /**
     * Optional MIME type of {@link #data}.
     *
     * Unused when {@link #dataHandler} is set.
     * Use {@link DataHandler#getContentType()} in that case.
     */
    private @Nullable
    String mimeType;

    /**
     * Default constructor.
     */
    public Base64Data() {}

    /**
     * Fills in the data object by a portion of the byte[].
     *
     * @param len
     *      data[0] to data[len-1] are treated as the data.
     */
    public void set(byte[] data, int len, @Nullable String mimeType) {
        this.data = data;
        this.dataLen = len;
        this.dataHandler = null;
        this.mimeType = mimeType;
    }

    /**
     * Fills in the data object by the byte[] of the exact length.
     *
     * @param data
     *      this buffer may be owned directly by the unmarshaleld JAXB object.
     */
    public void set(byte[] data, @Nullable String mimeType) {
        set(data, data.length, mimeType);
    }

    /**
     * Fills in the data object by a {@link DataHandler}.
     */
    public void set(DataHandler data) {
        assert data != null;
        this.dataHandler = data;
        this.data = null;
    }

    /**
     * Gets the raw data.
     */
    public DataHandler getDataHandler() {
        if (dataHandler == null) {
            dataHandler = new DataHandler(new DataSource() {

                @Override
                public String getContentType() {
                    return getMimeType();
                }

                @Override
                public InputStream getInputStream() {
                    return new ByteArrayInputStream(data, 0, dataLen);
                }

                @Override
                public String getName() {
                    return null;
                }

                @Override
                public OutputStream getOutputStream() {
                    throw new UnsupportedOperationException();
                }
            });
        }

        return dataHandler;
    }

    /**
     * Gets the byte[] of the exact length.
     */
    public byte[] getExact() {
        get();
        if (dataLen != data.length) {
            byte[] buf = new byte[dataLen];
            System.arraycopy(data, 0, buf, 0, dataLen);
            data = buf;
        }
        return data;
    }

    /**
     * Gets the data as an {@link InputStream}.
     */
    public InputStream getInputStream() throws IOException {
        if (dataHandler != null) {
            return dataHandler.getInputStream();
        } else {
            return new ByteArrayInputStream(data, 0, dataLen);
        }
    }

    /**
     * Returns false if this object only has {@link DataHandler} and therefore
     * {@link #get()} operation is likely going to be expensive.
     */
    public boolean hasData() {
        return data != null;
    }

    /**
     * Gets the raw data. The size of the byte array maybe larger than the actual length.
     */
    public byte[] get() {
        if (data == null) {
            try {
                ByteArrayOutputStreamEx baos = new ByteArrayOutputStreamEx(1024);
                InputStream is = dataHandler.getDataSource().getInputStream();
                baos.readFrom(is);
                is.close();
                data = baos.getBuffer();
                dataLen = baos.size();
            } catch (IOException e) {
                // TODO: report the error to the unmarshaller
                dataLen = 0;    // recover by assuming length-0 data
            }
        }
        return data;
    }

    public int getDataLen() {
        return dataLen;
    }

    public String getMimeType() {
        if (mimeType == null) {
            return "application/octet-stream";
        }
        return mimeType;
    }

    /**
     * Gets the number of characters needed to represent
     * this binary data in the base64 encoding.
     */
    @Override
    public int length() {
        // for each 3 bytes you use 4 chars
        // if the remainder is 1 or 2 there will be 4 more
        get();  // fill in the buffer if necessary
        return ((dataLen + 2) / 3) * 4;
    }

    /**
     * Encode this binary data in the base64 encoding
     * and returns the character at the specified position.
     */
    @Override
    @SuppressWarnings({"deprecation"})
    public char charAt(int index) {
        // we assume that the length() method is called before this method
        // (otherwise how would the caller know that the index is valid?)
        // so we assume that the byte[] is already populated

        int offset = index % 4;
        int base = (index / 4) * 3;

        byte b1, b2;

        switch (offset) {
            case 0:
                return DatatypeConverterImpl.encode(data[base] >> 2);
            case 1:
                if (base + 1 < dataLen) {
                    b1 = data[base + 1];
                } else {
                    b1 = 0;
                }
                return DatatypeConverterImpl.encode(
                        ((data[base] & 0x3) << 4)
                        | ((b1 >> 4) & 0xF));
            case 2:
                if (base + 1 < dataLen) {
                    b1 = data[base + 1];
                    if (base + 2 < dataLen) {
                        b2 = data[base + 2];
                    } else {
                        b2 = 0;
                    }

                    return DatatypeConverterImpl.encode(
                            ((b1 & 0xF) << 2)
                            | ((b2 >> 6) & 0x3));
                } else {
                    return '=';
                }
            case 3:
                if (base + 2 < dataLen) {
                    return DatatypeConverterImpl.encode(data[base + 2] & 0x3F);
                } else {
                    return '=';
                }
        }

        throw new IllegalStateException();
    }

    /**
     * Internally this is only used to split a text to a list,
     * which doesn't happen that much for base64.
     * So this method should be smaller than faster.
     */
    @Override
    public CharSequence subSequence(int start, int end) {
        StringBuilder buf = new StringBuilder();
        get();  // fill in the buffer if we haven't done so
        for (int i = start; i < end; i++) {
            buf.append(charAt(i));
        }
        return buf;
    }

    /**
     * Returns the base64 encoded string of this data.
     */
    @Override
    @SuppressWarnings({"deprecation"})
    public String toString() {
        get();  // fill in the buffer
        return DatatypeConverterImpl._printBase64Binary(data, 0, dataLen);
    }

    @Override
    @SuppressWarnings({"deprecation"})
    public void writeTo(char[] buf, int start) {
        get();
        DatatypeConverterImpl._printBase64Binary(data, 0, dataLen, buf, start);
    }

    @Override
    public void writeTo(UTF8XmlOutput output) throws IOException {
        if (isStreamable()) {
            // encode the data as it is read, so that big attachments
            // are never held in memory as a whole
            try (InputStream is = dataHandler.getDataSource().getInputStream()) {
                byte[] buf = new byte[CHUNK_SIZE];
                int len;
                while ((len = is.readNBytes(buf, 0, buf.length)) > 0) {
                    output.text(buf, len);
                }
            }
            return;
        }
        get();
        output.text(data, dataLen);
    }

    @SuppressWarnings({"deprecation"})
    public void writeTo(XMLStreamWriter output) throws IOException, XMLStreamException {
        if (isStreamable()) {
            try (InputStream is = dataHandler.getDataSource().getInputStream()) {
                byte[] buf = new byte[CHUNK_SIZE];
                char[] chars = new char[CHUNK_SIZE / 3 * 4];
                int len;
                while ((len = is.readNBytes(buf, 0, buf.length)) > 0) {
                    output.writeCharacters(chars, 0,
                            DatatypeConverterImpl._printBase64Binary(buf, 0, len, chars, 0));
                }
            }
            return;
        }
        get();
        DatatypeConverterImpl._printBase64Binary(data, 0, dataLen, output);
    }

    /**
     * Writes the base64 encoding of this binary data to the given {@link ContentHandler},
     * possibly by calling {@link ContentHandler#characters(char[], int, int)} more than once.
     */
    @SuppressWarnings({"deprecation"})
    public void writeTo(ContentHandler output) throws IOException, SAXException {
        if (isStreamable()) {
            try (InputStream is = dataHandler.getDataSource().getInputStream()) {
                byte[] buf = new byte[CHUNK_SIZE];
                char[] chars = new char[CHUNK_SIZE / 3 * 4];
                int len;
                while ((len = is.readNBytes(buf, 0, buf.length)) > 0) {
                    output.characters(chars, 0,
                            DatatypeConverterImpl._printBase64Binary(buf, 0, len, chars, 0));
                }
            }
            return;
        }
        char[] chars = new char[length()];
        writeTo(chars, 0);
        output.characters(chars, 0, chars.length);
    }

    /**
     * Returns true if the data is available only through the {@link DataHandler}
     * and can therefore be encoded while it is read, instead of being
     * loaded in memory first.
     */
    private boolean isStreamable() {
        return data == null && dataHandler != null;
    }

}
