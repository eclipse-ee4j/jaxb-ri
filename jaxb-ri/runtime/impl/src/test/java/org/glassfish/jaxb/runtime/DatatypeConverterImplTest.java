/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved.
 * Copyright (c) 2023 Oracle and/or its affiliates. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.glassfish.jaxb.runtime;

import org.junit.Assert;
import org.junit.Test;

public class DatatypeConverterImplTest {

    @Test
    @SuppressWarnings({"deprecation"})
    public void testParseBoolean() {
        Assert.assertNull(DatatypeConverterImpl._parseBoolean(null));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean(""));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("11"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("1A"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("non"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("fals"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("falses"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("false s"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("falst"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("tru"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("trux"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("truu"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("truxx"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("truth"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("truelle"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("truec"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("true c"));
        Assert.assertNull(DatatypeConverterImpl._parseBoolean("oui"));

        Assert.assertFalse(DatatypeConverterImpl._parseBoolean("0"));
        Assert.assertFalse(DatatypeConverterImpl._parseBoolean(" 0"));
        Assert.assertFalse(DatatypeConverterImpl._parseBoolean(" 0 "));
        Assert.assertFalse(DatatypeConverterImpl._parseBoolean("0 "));
        Assert.assertTrue(DatatypeConverterImpl._parseBoolean("1"));
        Assert.assertTrue(DatatypeConverterImpl._parseBoolean(" 1"));
        Assert.assertTrue(DatatypeConverterImpl._parseBoolean(" 1 "));
        Assert.assertTrue(DatatypeConverterImpl._parseBoolean("1 "));
        Assert.assertFalse(DatatypeConverterImpl._parseBoolean("false"));
        Assert.assertFalse(DatatypeConverterImpl._parseBoolean(" false"));
        Assert.assertFalse(DatatypeConverterImpl._parseBoolean("false "));
        Assert.assertFalse(DatatypeConverterImpl._parseBoolean(" false "));
        Assert.assertTrue(DatatypeConverterImpl._parseBoolean("true"));
        Assert.assertTrue(DatatypeConverterImpl._parseBoolean(" true"));
        Assert.assertTrue(DatatypeConverterImpl._parseBoolean("true "));
        Assert.assertTrue(DatatypeConverterImpl._parseBoolean(" true "));
    }

    @Test
    @SuppressWarnings({"deprecation"})
    public void testParseIntOutOfRange() {
        Assert.assertEquals(Integer.MAX_VALUE, DatatypeConverterImpl._parseInt("2147483647"));
        Assert.assertEquals(Integer.MAX_VALUE, DatatypeConverterImpl._parseInt(" +2147483647 "));
        Assert.assertEquals(Integer.MIN_VALUE, DatatypeConverterImpl._parseInt("-2147483648"));
        Assert.assertThrows(NumberFormatException.class, () -> DatatypeConverterImpl._parseInt("2147483648"));
        Assert.assertThrows(NumberFormatException.class, () -> DatatypeConverterImpl._parseInt("-2147483649"));
        Assert.assertThrows(NumberFormatException.class, () -> DatatypeConverterImpl._parseInt("4294967295"));
        Assert.assertThrows(NumberFormatException.class, () -> DatatypeConverterImpl._parseInt("99999999999999999999"));

        Assert.assertEquals(Short.MAX_VALUE, DatatypeConverterImpl._parseShort("32767"));
        Assert.assertEquals(Short.MIN_VALUE, DatatypeConverterImpl._parseShort("-32768"));
        Assert.assertThrows(NumberFormatException.class, () -> DatatypeConverterImpl._parseShort("32768"));
        Assert.assertThrows(NumberFormatException.class, () -> DatatypeConverterImpl._parseShort("65535"));

        Assert.assertEquals(Byte.MAX_VALUE, DatatypeConverterImpl._parseByte("127"));
        Assert.assertEquals(Byte.MIN_VALUE, DatatypeConverterImpl._parseByte("-128"));
        Assert.assertThrows(NumberFormatException.class, () -> DatatypeConverterImpl._parseByte("128"));
        Assert.assertThrows(NumberFormatException.class, () -> DatatypeConverterImpl._parseByte("256"));
    }
}
