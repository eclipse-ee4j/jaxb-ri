/*
 * Copyright (c) 2025, 2026 Contributors to the Eclipse Foundation. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Distribution License v. 1.0, which is available at
 * http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * SPDX-License-Identifier: BSD-3-Clause
 */

package com.sun.codemodel.util;

import java.util.Locale;
import java.util.Set;

/**
 * This class aims to provide some util methods used in codemodel and dependencies project.
 * <br><br>
 * For now, it allows user to escape some dangerous characters for javadoc generation processing
 */
public class Util {

    /**
     * HTML elements which are kept as markup by {@link #escapeXML(String)}.
     */
    private static final Set<String> HTML_TAGS = Set.of(
            "a", "abbr", "address", "article", "aside", "b", "bdi", "bdo", "blockquote", "br",
            "caption", "cite", "code", "col", "colgroup", "dd", "del", "dfn", "div", "dl", "dt",
            "em", "figcaption", "figure", "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header",
            "hr", "i", "img", "ins", "kbd", "li", "main", "mark", "nav", "ol", "p", "pre", "q",
            "s", "samp", "section", "small", "span", "strong", "sub", "sup", "table", "tbody",
            "td", "tfoot", "th", "thead", "time", "tr", "u", "ul", "var", "wbr");

    private Util() {}

    /**
     * Escapes the XML tags for Javadoc compatibility.
     * <p>
     * {@code <}, {@code >} and {@code &} are escaped, so plain text such as
     * {@code age <> 18} renders as written, and {@code @} is escaped so it cannot
     * start a block tag. Javadoc formatting is preserved:
     * <ul>
     *     <li>start, end and empty tags of the HTML elements allowed in javadoc,
     *     such as {@code <p>}, {@code <ul>} or {@code <a href="...">},</li>
     *     <li>character and entity references, such as {@code &lt;} or {@code &#064;},</li>
     *     <li>inline tags; the content of {@code {@code ...}} and {@code {@literal ...}}
     *     is kept as is, because javadoc prints it literally.</li>
     * </ul>
     *
     * @param s text to escape, may be {@code null}
     * @return escaped text, {@code null} if {@code s} is {@code null}
     */
    public static String escapeXML(String s) {
        if (s == null) {
            return s;
        }
        int len = s.length();
        StringBuilder sb = new StringBuilder(len + 16);
        int i = 0;
        while (i < len) {
            char c = s.charAt(i);
            int end;
            switch (c) {
                case '<':
                    end = htmlTagEnd(s, i);
                    if (end > 0) {
                        sb.append(s.substring(i, end).replace("@", "&#064;"));
                        i = end;
                        continue;
                    }
                    sb.append("&lt;");
                    break;
                case '>':
                    sb.append("&gt;");
                    break;
                case '&':
                    end = referenceEnd(s, i);
                    if (end > 0) {
                        sb.append(s, i, end);
                        i = end;
                        continue;
                    }
                    sb.append("&amp;");
                    break;
                case '@':
                    sb.append("&#064;");
                    break;
                case '{':
                    if (s.startsWith("{@", i)) {
                        end = literalTagEnd(s, i);
                        if (end > 0) {
                            sb.append(s, i, end);
                            i = end;
                        } else {
                            // other inline tags, ie {@link ...}
                            sb.append("{@");
                            i += 2;
                        }
                        continue;
                    }
                    sb.append(c);
                    break;
                default:
                    sb.append(c);
            }
            i++;
        }
        return sb.toString();
    }

    /**
     * Returns the index after the start, end or empty tag of an allowed HTML element
     * starting at {@code start}, or -1 if there is none.
     */
    private static int htmlTagEnd(String s, int start) {
        int len = s.length();
        int i = start + 1;
        if (i < len && s.charAt(i) == '/') {
            i++;
        }
        int nameStart = i;
        while (i < len && isAsciiLetterOrDigit(s.charAt(i))) {
            i++;
        }
        if (i == nameStart || !HTML_TAGS.contains(s.substring(nameStart, i).toLowerCase(Locale.ROOT))) {
            return -1;
        }
        if (i < len && s.charAt(i) == '>') {
            return i + 1;
        }
        if (i < len && (s.charAt(i) == '/' || Character.isWhitespace(s.charAt(i)))) {
            // attributes, quoted values may contain '>'
            char quote = 0;
            for (; i < len; i++) {
                char c = s.charAt(i);
                if (quote != 0) {
                    if (c == quote) {
                        quote = 0;
                    }
                } else if (c == '"' || c == '\'') {
                    quote = c;
                } else if (c == '>') {
                    return i + 1;
                } else if (c == '<') {
                    return -1;
                }
            }
        }
        return -1;
    }

    /**
     * Returns the index after the character or entity reference starting at {@code start},
     * or -1 if there is none.
     */
    private static int referenceEnd(String s, int start) {
        int len = s.length();
        int i = start + 1;
        if (i < len && s.charAt(i) == '#') {
            i++;
            boolean hex = i < len && (s.charAt(i) == 'x' || s.charAt(i) == 'X');
            if (hex) {
                i++;
            }
            int digitsStart = i;
            while (i < len && (hex ? Character.digit(s.charAt(i), 16) >= 0 : isAsciiDigit(s.charAt(i)))) {
                i++;
            }
            if (i == digitsStart) {
                return -1;
            }
        } else {
            if (i >= len || !isAsciiLetter(s.charAt(i))) {
                return -1;
            }
            while (i < len && isAsciiLetterOrDigit(s.charAt(i))) {
                i++;
            }
        }
        return i < len && s.charAt(i) == ';' ? i + 1 : -1;
    }

    /**
     * Returns the index after the {@code {@code ...}} or {@code {@literal ...}} inline tag
     * starting at {@code start}, or -1 if there is none.
     */
    private static int literalTagEnd(String s, int start) {
        int i = start + 2;
        if (s.startsWith("code", i)) {
            i += 4;
        } else if (s.startsWith("literal", i)) {
            i += 7;
        } else {
            return -1;
        }
        int len = s.length();
        if (i >= len || !(s.charAt(i) == '}' || Character.isWhitespace(s.charAt(i)))) {
            return -1;
        }
        // javadoc ends the inline tag at the matching brace
        int depth = 1;
        for (; i < len; i++) {
            char c = s.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i + 1;
            }
        }
        return -1;
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isAsciiLetterOrDigit(char c) {
        return isAsciiLetter(c) || isAsciiDigit(c);
    }
}
