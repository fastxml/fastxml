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

/**
 * Created by weager on 2016/06/08.
 */
public class ByteUtils {

    /**
     * to valid a char.
     * <li>1st bit: tagName\attribute name char</li>
     * <li>2st bit: useless char, such as whitespace\tab\return\newline</li>
     */
    private final static byte[] byteType = new byte[256];

    static {
        for (int c = '0' ; c <= '9'; c++) {
            byteType[c] = 1;
        }
        for (int c = 'A'; c <= 'Z'; c++) {
            byteType[c] = 1;
        }
        for (int c = 'a'; c <= 'z'; c++) {
            byteType[c] = 1;
        }
        byteType['-'] = 1;
        byteType['.'] = 1;
        byteType[':'] = 1;
        byteType['_'] = 1;
        byteType['\t'] = 2;
        byteType['\n'] = 2;
        byteType['\r'] = 2;
        byteType[' '] = 2;
    }

    /**
     * check whether the byte is a char of tag name or attribute name.
     *
     * @param b a byte to be valid
     * @return true if valid, otherwise false
     */
    public final static boolean isValidTokenChar(final byte b) {
        return (byteType[b & 0xFF] & 1) != 0;
    }

    /**
     * check whether the byte is ' ' or '\t' or '\r' or '\n'
     *
     * @param b a byte to be valid
     * @return
     */
    public final static boolean isWhiteSpaceOrNewLine(final byte b) {
        return (byteType[b & 0xFF] & 2) != 0;
    }

}
