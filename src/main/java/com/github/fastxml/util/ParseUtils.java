/**
 * Copyright 2016 FastXml author(https://github.com/fastxml/fastxml)
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * <p>
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.github.fastxml.util;

import com.github.fastxml.exception.NumberFormatException;
import com.github.fastxml.exception.ParseException;
import java.nio.charset.Charset;

/**
 * utils for parse raw byte array to readable value, such as short,int,long,float,double,string
 * Created by weager on 2016/06/08.
 */
public class ParseUtils {

    /**
     * parse bytes to string with specific encoding charset, remove "<![CDATA[" and "]]>" and replace entity reference if necessary
     *
     * @param bytes  the byte array
     * @param begin  the beginning index, inclusive.
     * @param length the length of bytes need to be parsed
     * @return string parse from bytes. if the length of string is 0, then return null
     */
    private final static Charset ISO_8859_1 = Charset.forName("ISO-8859-1");

    public final static String parseString(final byte[] bytes, int begin, int length) throws ParseException {
        final int last = begin + length;
        int i = begin;
        for (; i < last; i++) {
            byte b = bytes[i];
            if (b == '&' || b == '<' || b < 0) {
                break;
            }
        }
        if (i == last) {
            return length == 0 ? null : new String(bytes, begin, length, ISO_8859_1);
        }
        final FastStringBuilder sb = new FastStringBuilder(length);
        for (; begin < last; begin++) { // found CDATA block
            if (bytes[begin] == '<' && bytes[begin + 1] == '!' && bytes[begin + 2] == '['
                    && bytes[begin + 3] == 'C' && bytes[begin + 4] == 'D' && bytes[begin + 5] == 'A'
                    && bytes[begin + 6] == 'T' && bytes[begin + 7] == 'A' && bytes[begin + 8] == '[') {
                begin += 9;
                begin = parseCDATA4Byte(bytes, begin, last, sb);
            } else if (bytes[begin] == '&') { // found entity reference
                begin = parseEntityReference4Byte(bytes, ++begin, last, sb);
            } else {
                sb.append((char) bytes[begin]);
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private final static int parseCDATA4Byte(final byte[] bytes, int begin, final int last, final FastStringBuilder sb) throws ParseException {
        for (; begin < last; begin++) {
            if (bytes[begin] == ']' && bytes[begin + 1] == ']' && bytes[begin + 2] == '>') {
                begin += 2;
                return begin;
            } else {
                sb.append((char) bytes[begin]);
            }
        }
        throw ParseException.formatError("CDATA is not closed");
    }

    private final static int parseEntityReference4Byte(final byte[] bytes, int begin, final int last, final FastStringBuilder sb) throws ParseException {
        if (begin >= last) {
            throw ParseException.entityError("Errors in Entity: unexpected end");
        }
        switch (bytes[begin]) {
            case '#':
                return parseNumericEntity4Byte(bytes, begin + 1, last, sb);
            case 'a': {
                int remaining = last - begin;
                if (remaining >= 4 && bytes[begin + 1] == 'm' && bytes[begin + 2] == 'p' && bytes[begin + 3] == ';') { // &amp; --> &
                    sb.append('&');
                    return begin + 3;
                }
                if (remaining >= 5 && bytes[begin + 1] == 'p' && bytes[begin + 2] == 'o'
                        && bytes[begin + 3] == 's' && bytes[begin + 4] == ';') { // &apos; --> '
                    sb.append('\'');
                    return begin + 4;
                }
                throw ParseException.entityError("Errors in Entity: should be '&amp;' or '&apos;' here");
            }
            case 'q':
                if (last - begin >= 5 && bytes[begin + 1] == 'u' && bytes[begin + 2] == 'o'
                        && bytes[begin + 3] == 't' && bytes[begin + 4] == ';') { // &quot; --> "
                    sb.append('"');
                    return begin + 4;
                }
                throw ParseException.entityError("Errors in Entity: should be '&quot;' here");
            case 'l':
                if (last - begin >= 3 && bytes[begin + 1] == 't' && bytes[begin + 2] == ';') { // &lt; --> <
                    sb.append('<');
                    return begin + 2;
                }
                throw ParseException.entityError("Errors in Entity: should be '&lt;' here");
            case 'g':
                if (last - begin >= 3 && bytes[begin + 1] == 't' && bytes[begin + 2] == ';') { // &gt; --> >
                    sb.append('>');
                    return begin + 2;
                }
                throw ParseException.entityError("Errors in Entity: should be '&gt;' here");
            default:
                throw ParseException.entityError("Errors in Entity: Illegal entity char");
        }
    }

    private final static int parseNumericEntity4Byte(final byte[] bytes, int begin, final int last, final FastStringBuilder sb) throws ParseException {
        if (begin >= last) {
            throw ParseException.entityError("Errors in Entity: unexpected end");
        }
        boolean hex = bytes[begin] == 'x';
        if (hex) {
            begin++;
        }
        int radix = hex ? 16 : 10;
        int val = 0;
        for (; begin < last; begin++) {
            byte b = bytes[begin];
            if (b == ';') {
                appendCodePoint(sb, val);
                return begin;
            }
            int d = digit((char) b, hex);
            if (d < 0) {
                throw ParseException.entityError(hex
                        ? "Errors in Entity: Illegal char following &#x"
                        : "Errors in char reference: Illegal char following &#");
            }
            val = val * radix + d;
            if (val > 0x10FFFF) {
                throw ParseException.entityError("Errors in Entity: Illegal char reference");
            }
        }
        throw ParseException.entityError("Errors in Entity: char reference is not closed");
    }

    public final static String parseStringWithDecoding(final byte[] bytes, final int begin, final int length, final Charset charset) throws ParseException {
        if (length == 0) {
            return null;
        }
        final String strNeedDecoding = new String(bytes, begin, length, charset);
        if (strNeedDecoding.indexOf('&') < 0 && strNeedDecoding.indexOf('<') < 0) {
            return strNeedDecoding;
        }
        final char[] chars = strNeedDecoding.toCharArray();
        final int last = chars.length;
        final FastStringBuilder sb = new FastStringBuilder(length);
        for (int i = 0; i < last; i++) { // found CDATA block
            if (chars[i] == '<' && chars[i + 1] == '!' && chars[i + 2] == '['
                    && chars[i + 3] == 'C' && chars[i + 4] == 'D' && chars[i + 5] == 'A'
                    && chars[i + 6] == 'T' && chars[i + 7] == 'A' && chars[i + 8] == '[') {
                i += 9;
                i = parseCDATA4String(chars, i, last, sb);
            } else if (chars[i] == '&') { // found entity reference
                i = parseEntityReference4String(chars, ++i, last, sb);
            } else {
                sb.append(chars[i]);
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private final static int parseCDATA4String(final char[] chars, int begin, final int last, final FastStringBuilder sb) throws ParseException {
        for (; begin < last; begin++) {
            if (chars[begin] == ']' && chars[begin + 1] == ']' && chars[begin + 2] == '>') {
                begin += 2;
                return begin;
            } else {
                sb.append(chars[begin]);
            }
        }
        throw ParseException.formatError("CDATA is not closed");
    }

    private final static int parseEntityReference4String(final char[] chars, int begin, final int last, final FastStringBuilder sb) throws ParseException {
        if (begin >= last) {
            throw ParseException.entityError("Errors in Entity: unexpected end");
        }
        switch (chars[begin]) {
            case '#':
                return parseNumericEntity4String(chars, begin + 1, last, sb);
            case 'a': {
                int remaining = last - begin;
                if (remaining >= 4 && chars[begin + 1] == 'm' && chars[begin + 2] == 'p' && chars[begin + 3] == ';') { // &amp; --> &
                    sb.append('&');
                    return begin + 3;
                }
                if (remaining >= 5 && chars[begin + 1] == 'p' && chars[begin + 2] == 'o'
                        && chars[begin + 3] == 's' && chars[begin + 4] == ';') { // &apos; --> '
                    sb.append('\'');
                    return begin + 4;
                }
                throw ParseException.entityError("Errors in Entity: should be '&amp;' or '&apos;' here");
            }
            case 'q':
                if (last - begin >= 5 && chars[begin + 1] == 'u' && chars[begin + 2] == 'o'
                        && chars[begin + 3] == 't' && chars[begin + 4] == ';') { // &quot; --> "
                    sb.append('"');
                    return begin + 4;
                }
                throw ParseException.entityError("Errors in Entity: should be '&quot;' here");
            case 'l':
                if (last - begin >= 3 && chars[begin + 1] == 't' && chars[begin + 2] == ';') { // &lt; --> <
                    sb.append('<');
                    return begin + 2;
                }
                throw ParseException.entityError("Errors in Entity: should be '&lt;' here");
            case 'g':
                if (last - begin >= 3 && chars[begin + 1] == 't' && chars[begin + 2] == ';') { // &gt; --> >
                    sb.append('>');
                    return begin + 2;
                }
                throw ParseException.entityError("Errors in Entity: should be '&gt;' here");
            default:
                throw ParseException.entityError("Errors in Entity: Illegal entity char");
        }
    }

    private final static int parseNumericEntity4String(final char[] chars, int begin, final int last, final FastStringBuilder sb) throws ParseException {
        if (begin >= last) {
            throw ParseException.entityError("Errors in Entity: unexpected end");
        }
        boolean hex = chars[begin] == 'x';
        if (hex) {
            begin++;
        }
        int radix = hex ? 16 : 10;
        int val = 0;
        for (; begin < last; begin++) {
            char b = chars[begin];
            if (b == ';') {
                appendCodePoint(sb, val);
                return begin;
            }
            int d = digit(b, hex);
            if (d < 0) {
                throw ParseException.entityError(hex
                        ? "Errors in Entity: Illegal char following &#x"
                        : "Errors in char reference: Illegal char following &#");
            }
            val = val * radix + d;
            if (val > 0x10FFFF) {
                throw ParseException.entityError("Errors in Entity: Illegal char reference");
            }
        }
        throw ParseException.entityError("Errors in Entity: char reference is not closed");
    }

    private static int digit(final char c, final boolean hex) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (hex) {
            if (c >= 'a' && c <= 'f') {
                return c - 'a' + 10;
            }
            if (c >= 'A' && c <= 'F') {
                return c - 'A' + 10;
            }
        }
        return -1;
    }

    private static void appendCodePoint(final FastStringBuilder sb, final int val) throws ParseException {
        if (val <= 0xFFFF) {
            if (!(val == 0x9 || val == 0xA || val == 0xD
                    || (val >= 0x20 && val <= 0xD7FF)
                    || (val >= 0xE000 && val <= 0xFFFD))) {
                throw ParseException.entityError("Errors in Entity: Illegal char reference");
            }
            sb.append((char) val);
        } else {
            int v = val - 0x10000;
            sb.append((char) (0xD800 + (v >> 10)));
            sb.append((char) (0xDC00 + (v & 0x3FF)));
        }
    }

    /**
     * parse bytes to integer
     *
     * @param bytes  the byte array
     * @param begin  the beginning index, inclusive.
     * @param length the length of bytes need to be parsed, if length == 0, a NumberFormatException will thrown
     * @return integer number parsed from bytes
     * @throws NumberFormatException
     */
    public final static int parseInt(final byte[] bytes, final int begin, final int length) throws NumberFormatException {
        if (length <= 0) {
            throw NumberFormatException.formatException("can't convert null to integer", null);
        }
        int result = 0;
        boolean negative = false;
        int i = 0;
        int limit = -Integer.MAX_VALUE;
        char firstChar = (char) bytes[begin];
        if (firstChar < '0') { // Possible leading "+" or "-"
            if (firstChar == '-') {
                negative = true;
                limit = Integer.MIN_VALUE;
            } else if (firstChar != '+') {
                throw NumberFormatException.formatException(toString(bytes, begin, length), null);
            }
            if (length == 1) { // Cannot have lone "+" or "-"
                throw NumberFormatException.formatException(toString(bytes, begin, length), null);
            }
            i++;
        }
        int multmin = limit / 10;
        for (; i < length; i++) {
            int digit = bytes[begin + i] - '0';
            if (digit < 0 || digit > 9) {
                throw NumberFormatException.formatException(toString(bytes, begin, length), null);
            }
            if (result < multmin) {
                throw NumberFormatException.formatException(toString(bytes, begin, length), null);
            }
            result *= 10;
            if (result < limit + digit) {
                throw NumberFormatException.formatException(toString(bytes, begin, length), null);
            }
            result -= digit;
        }
        return negative ? result : -result;
    }

    /**
     * parse bytes to long
     *
     * @param bytes  the byte array
     * @param begin  the beginning index, inclusive.
     * @param length the length of bytes need to be parsed
     * @return long number parsed from bytes
     * @throws NumberFormatException
     */
    public final static long parseLong(final byte[] bytes, final int begin, final int length) throws NumberFormatException {
        if (length <= 0) {
            throw NumberFormatException.formatException("can't convert null to long", null);
        }
        long result = 0;
        boolean negative = false;
        int i = 0;
        long limit = -Long.MAX_VALUE;
        char firstChar = (char) bytes[begin];
        if (firstChar < '0') { // Possible leading "+" or "-"
            if (firstChar == '-') {
                negative = true;
                limit = Long.MIN_VALUE;
            } else if (firstChar != '+') {
                throw NumberFormatException.formatException(toString(bytes, begin, length), null);
            }
            if (length == 1) { // Cannot have lone "+" or "-"
                throw NumberFormatException.formatException(toString(bytes, begin, length), null);
            }
            i++;
        }
        long multmin = limit / 10;
        for (; i < length; i++) {
            int digit = bytes[begin + i] - '0';
            if (digit < 0 || digit > 9) {
                throw NumberFormatException.formatException(toString(bytes, begin, length), null);
            }
            if (result < multmin) {
                throw NumberFormatException.formatException(toString(bytes, begin, length), null);
            }
            result *= 10;
            if (result < limit + digit) {
                throw NumberFormatException.formatException(toString(bytes, begin, length), null);
            }
            result -= digit;
        }
        return negative ? result : -result;
    }

    /**
     * parse bytes to float
     *
     * @param bytes  the byte array
     * @param begin  the beginning index, inclusive.
     * @param length the length of bytes need to be parsed
     * @return float number parsed from bytes
     * @throws NumberFormatException
     */
    public final static float parseFloat(final byte[] bytes, final int begin, final int length) throws NumberFormatException {
        try {
            return Float.parseFloat(parseString(bytes, begin, length));
        } catch (Exception e) {
            throw NumberFormatException.formatException(e.getMessage(), e);
        }
    }

    /**
     * parse bytes to double
     *
     * @param bytes  the byte array
     * @param begin  the beginning index, inclusive.
     * @param length the length of bytes need to be parsed
     * @return double number parsed from bytes
     * @throws NumberFormatException
     */
    public final static double parseDouble(final byte[] bytes, final int begin, final int length) throws NumberFormatException {
        try {
            return Double.parseDouble(parseString(bytes, begin, length));
        } catch (Exception e) {
            throw NumberFormatException.formatException(e.getMessage(), e);
        }
    }

    /**
     * parse byte to char one by one
     *
     * @param bytes  the byte array
     * @param begin  the beginning index, inclusive.
     * @param length the length of bytes need to be parsed, should > 0
     * @return string parse from bytes
     */
    final static String toString(final byte[] bytes, int begin, final int length) {
        int last = begin + length;
        final FastStringBuilder sb = new FastStringBuilder(length);
        for (; begin < last; begin++) {
            sb.append(bytes[begin]);
        }
        return sb.toString();
    }
}
