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

package org.glassfish.jaxb.runtime.v2.runtime.output;

import java.io.IOException;

import org.glassfish.jaxb.core.marshaller.InvalidXmlCharacterPolicy;

/**
 * Buffer for UTF-8 encoded string.
 *
 * See http://www.cl.cam.ac.uk/~mgk25/unicode.html#utf-8 for the UTF-8 encoding.
 *
 * @author Kohsuke Kawaguchi
 */
public final class Encoded {

    /**
     * Policy for characters illegal in serialized XML 1.0 (JAXB-614), applied by
     * {@link #setEscape}. This is the low-level fallback used when no
     * {@link org.glassfish.jaxb.core.marshaller.CharacterEscapeHandler} is in
     * play; the {@link InvalidXmlCharacterPolicy#WRITE} default leaves the hot
     * path untouched. Resolved once from the system property because this code
     * path has no access to the per-marshaller configuration.
     */
    private static final InvalidXmlCharacterPolicy INVALID_CHAR_POLICY = InvalidXmlCharacterPolicy.resolveDefault();

    public byte[] buf;

    public int len;

    public Encoded() {}

    public Encoded(String text) {
        set(text);
    }

    public void ensureSize(int size) {
        if(buf==null || buf.length<size)
            buf = new byte[size];
    }

    public void set(String text ) {
        int length = text.length();

        ensureSize(length*3+1); // +1 for append

        int ptr = 0;

        for (int i = 0; i < length; i++) {
            final char chr = text.charAt(i);
            if (chr > 0x7F) {
                if (chr > 0x7FF) {
                    if(Character.MIN_HIGH_SURROGATE<=chr && chr<=Character.MAX_LOW_SURROGATE) {
                        if(!isSurrogatePairAt(text,i)) {
                            buf[ptr++] = UNENCODABLE;
                            continue;
                        }
                        // surrogate
                        int uc = (((chr & 0x3ff) << 10) | (text.charAt(++i) & 0x3ff)) + 0x10000;

                        buf[ptr++] = (byte)(0xF0 | ((uc >> 18)));
                        buf[ptr++] = (byte)(0x80 | ((uc >> 12) & 0x3F));
                        buf[ptr++] = (byte)(0x80 | ((uc >> 6) & 0x3F));
                        buf[ptr++] = (byte)(0x80 + (uc & 0x3F));
                        continue;
                    }
                    buf[ptr++] = (byte)(0xE0 + (chr >> 12));
                    buf[ptr++] = (byte)(0x80 + ((chr >> 6) & 0x3F));
                } else {
                    buf[ptr++] = (byte)(0xC0 + (chr >> 6));
                }
                buf[ptr++] = (byte)(0x80 + (chr & 0x3F));
            } else {
                buf[ptr++] = (byte)chr;
            }
        }

        len = ptr;
    }

    /**
     * Fill in the buffer by encoding the specified characters
     * while escaping characters like &lt;
     *
     * @param isAttribute
     *      if true, characters like \t, \r, and \n are also escaped.
     */
    public void setEscape(String text, boolean isAttribute) {
        int length = text.length();
        ensureSize(length*6+1);     // in the worst case the text is like """""", so we need 6 bytes per char

        int ptr = 0;

        for (int i = 0; i < length; i++) {
            final char chr = text.charAt(i);

            if (INVALID_CHAR_POLICY != InvalidXmlCharacterPolicy.WRITE
                    && InvalidXmlCharacterPolicy.isInvalid(chr)) {
                if (INVALID_CHAR_POLICY == InvalidXmlCharacterPolicy.REPLACE) {
                    // U+FFFD encodes to the three UTF-8 bytes EF BF BD.
                    buf[ptr++] = (byte) 0xEF;
                    buf[ptr++] = (byte) 0xBF;
                    buf[ptr++] = (byte) 0xBD;
                }
                // STRIP: drop the character entirely.
                continue;
            }

            int ptr1 = ptr;
            if (chr > 0x7F) {
                if (chr > 0x7FF) {
                    if(Character.MIN_HIGH_SURROGATE<=chr && chr<=Character.MAX_LOW_SURROGATE) {
                        if(!isSurrogatePairAt(text,i)) {
                            buf[ptr++] = UNENCODABLE;
                            continue;
                        }
                        // surrogate
                        int uc = (((chr & 0x3ff) << 10) | (text.charAt(++i) & 0x3ff)) + 0x10000;

                        buf[ptr++] = (byte)(0xF0 | ((uc >> 18)));
                        buf[ptr++] = (byte)(0x80 | ((uc >> 12) & 0x3F));
                        buf[ptr++] = (byte)(0x80 | ((uc >> 6) & 0x3F));
                        buf[ptr++] = (byte)(0x80 + (uc & 0x3F));
                        continue;
                    }
                    buf[ptr1++] = (byte)(0xE0 + (chr >> 12));
                    buf[ptr1++] = (byte)(0x80 + ((chr >> 6) & 0x3F));
                } else {
                    buf[ptr1++] = (byte)(0xC0 + (chr >> 6));
                }
                buf[ptr1++] = (byte)(0x80 + (chr & 0x3F));
            } else {
                byte[] ent;

                if((ent=attributeEntities[chr])!=null) {
                    // the majority of the case is just printed as a char,
                    // so it's very important to reject them as quickly as possible

                    // check again to see if this really needs to be escaped
                    if(isAttribute || entities[chr]!=null)
                        ptr1 = writeEntity(ent,ptr1);
                    else
                        buf[ptr1++] = (byte)chr;
                } else
                    buf[ptr1++] = (byte)chr;
            }
            ptr = ptr1;
        }
        len = ptr;
    }

    /**
     * Fills in the buffer with exactly the bytes that
     * {@link org.glassfish.jaxb.core.marshaller.MinimumEscapeHandler} followed by {@link #set(String)}
     * would produce, without the intermediate {@code char[]}, {@code StringBuilder} and {@code String}.
     *
     * <p>
     * {@code &}, {@code <}, {@code >} and {@code \r} are always escaped; {@code "} and {@code \n}
     * only in attribute values. The character references use the decimal form ({@code &#13;},
     * {@code &#10;}) that {@code MinimumEscapeHandler} writes, which differs from
     * {@link #setEscape(String, boolean)}.
     *
     * @return
     *      {@code false} if the text contains a surrogate code unit. The buffer content is then
     *      undefined and the caller must use the generic escape handler path, which is what
     *      keeps the output for malformed surrogate pairs identical to it.
     *      Also {@code false} if the text is so long that the worst-case buffer size would overflow
     *      an {@code int}, see {@link #exceedsMinimumEscapeCapacity(int, boolean)}.
     */
    boolean setMinimumEscape(String text, boolean isAttribute) {
        int length = text.length();
        if (exceedsMinimumEscapeCapacity(length, isAttribute))
            return false;
        // worst case: every char is '"' ("&quot;", 6 bytes) in an attribute value; in text it is
        // '&' ("&amp;") or '\r' ("&#13;"), 5 bytes. Other characters need at most 3 bytes.
        ensureSize(length*(isAttribute ? 6 : 5)+1);
        byte[][] table = isAttribute ? minimumAttributeEntities : minimumEntities;
        byte[] buf = this.buf;

        int ptr = 0;
        for (int i = 0; i < length; i++) {
            final char chr = text.charAt(i);
            if (chr < 0x80) {
                byte[] ent = table[chr];
                if (ent == null) {
                    buf[ptr++] = (byte)chr;
                } else {
                    System.arraycopy(ent,0,buf,ptr,ent.length);
                    ptr += ent.length;
                }
            } else if (chr < 0x800) {
                buf[ptr++] = (byte)(0xC0 + (chr >> 6));
                buf[ptr++] = (byte)(0x80 + (chr & 0x3F));
            } else if (Character.MIN_HIGH_SURROGATE<=chr && chr<=Character.MAX_LOW_SURROGATE) {
                return false;
            } else {
                buf[ptr++] = (byte)(0xE0 + (chr >> 12));
                buf[ptr++] = (byte)(0x80 + ((chr >> 6) & 0x3F));
                buf[ptr++] = (byte)(0x80 + (chr & 0x3F));
            }
        }
        len = ptr;
        return true;
    }

    /**
     * Whether the worst-case buffer size of {@link #setMinimumEscape(String, boolean)}
     * for a text of the given length does not fit in an {@code int}.
     */
    static boolean exceedsMinimumEscapeCapacity(int length, boolean isAttribute) {
        return length > (Integer.MAX_VALUE-1)/(isAttribute ? 6 : 5);
    }

    /**
     * Whether a well-formed surrogate pair starts at the given index.
     * A code unit in the surrogate range that is not part of one has no UTF-8 encoding.
     */
    private static boolean isSurrogatePairAt(String text, int i) {
        return Character.isHighSurrogate(text.charAt(i))
            && i+1 < text.length()
            && Character.isLowSurrogate(text.charAt(i+1));
    }

    /**
     * Written in place of a code unit that cannot be encoded, which is what the charset
     * encoders behind {@link java.io.Writer} and {@link String#getBytes(java.nio.charset.Charset)}
     * substitute for it.
     */
    private static final byte UNENCODABLE = '?';

    private int writeEntity( byte[] entity, int ptr ) {
        System.arraycopy(entity,0,buf,ptr,entity.length);
        return ptr+entity.length;
    }

    /**
     * Writes the encoded bytes to the given output stream.
     */
    public void write(UTF8XmlOutput out) throws IOException {
        out.write(buf,0,len);
    }

    /**
     * Appends a new character to the end of the buffer.
     * This assumes that you have enough space in the buffer.
     */
    public void append(char b) {
        buf[len++] = (byte)b;
    }

    /**
     * Reallocate the buffer to the exact size of the data
     * to reduce the memory footprint.
     */
    public void compact() {
        byte[] b = new byte[len];
        System.arraycopy(buf,0,b,0,len);
        buf = b;
    }

    /**
     * UTF-8 encoded entities keyed by their character code.
     * e.g., entities['&amp;'] == AMP_ENTITY.
     *
     * In attributes we need to encode more characters.
     */
    private static final byte[][] entities = new byte[0x80][];
    private static final byte[][] attributeEntities = new byte[0x80][];

    static {
        add('&',"&amp;",false);
        add('<',"&lt;",false);
        add('>',"&gt;",false);
        add('"',"&quot;",true);
        add('\t',"&#x9;",true);
        add('\r',"&#xD;",false);
        add('\n',"&#xA;",true);
    }

    /**
     * The replacements {@link org.glassfish.jaxb.core.marshaller.MinimumEscapeHandler} uses,
     * for text and for attribute values.
     */
    private static final byte[][] minimumEntities = new byte[0x80][];
    private static final byte[][] minimumAttributeEntities = new byte[0x80][];

    static {
        addMinimum('&',"&amp;",false);
        addMinimum('<',"&lt;",false);
        addMinimum('>',"&gt;",false);
        addMinimum('\r',"&#13;",false);
        addMinimum('"',"&quot;",true);
        addMinimum('\n',"&#10;",true);
    }

    private static void addMinimum(char c, String s, boolean attOnly) {
        byte[] image = UTF8XmlOutput.toBytes(s);
        minimumAttributeEntities[c] = image;
        if(!attOnly)
            minimumEntities[c] = image;
    }

    private static void add(char c, String s, boolean attOnly) {
        byte[] image = UTF8XmlOutput.toBytes(s);
        attributeEntities[c] = image;
        if(!attOnly)
            entities[c] = image;
    }
}
