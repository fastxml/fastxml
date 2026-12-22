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
package function;

import com.github.fastxml.exception.NumberFormatException;
import com.github.fastxml.exception.ParseException;
import com.github.fastxml.util.ParseUtils;
import org.junit.Assert;
import org.junit.Test;

import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;
import java.nio.charset.UnsupportedCharsetException;

/**
 * Created by weager on 2016/07/06.
 */
public class ParseUtilsTest {
    @Test
    public void testParseString() throws UnsupportedEncodingException, UnsupportedCharsetException, ParseException {

        // CDATA block is the segment of a string
        String testString = "aaa<![CDATA[bbb]]>ccc";
        byte[] testBytes = testString.getBytes("utf-8");
        String expectString = "aaabbbccc";
        Assert.assertEquals(expectString, ParseUtils.parseStringWithDecoding(testBytes, 0, testBytes.length, Charset.forName("utf-8")));
        Assert.assertEquals(expectString, ParseUtils.parseString(testBytes, 0, testBytes.length));

        // CDATA contains the text content
        testString = "<![CDATA[这里是CDATA block]]>";
        testBytes = testString.getBytes("utf-8");
        expectString = "这里是CDATA block";
        Assert.assertEquals(expectString, ParseUtils.parseStringWithDecoding(testBytes, 0, testBytes.length, Charset.forName("utf-8")));

        // a xml tag in CDATA block
        testString = "<![CDATA[这里是<a href=\"#\">CDATA block</a>]]>";
        testBytes = testString.getBytes("utf-8");
        expectString = "这里是<a href=\"#\">CDATA block</a>";
        Assert.assertEquals(expectString, ParseUtils.parseStringWithDecoding(testBytes, 0, testBytes.length, Charset.forName("utf-8")));

        // utf-8 encoding
        testString = "人们都在干嘛aaaa。<![CDATA[我怎么知道呢?]]>你问我我问谁?";
        testBytes = testString.getBytes("utf-8");
        expectString = "人们都在干嘛aaaa。我怎么知道呢?你问我我问谁?";
        Assert.assertEquals(expectString, ParseUtils.parseStringWithDecoding(testBytes, 0, testBytes.length, Charset.forName("utf-8")));

        // multiple CDATA block
        testString = "人们都在干嘛aaaa。<![CDATA[我怎么知道呢?<li>test</li>]]>你问我.<![CDATA[我怎么知道呢?]]>我问谁?";
        testBytes = testString.getBytes("utf-8");
        expectString = "人们都在干嘛aaaa。我怎么知道呢?<li>test</li>你问我.我怎么知道呢?我问谁?";
        Assert.assertEquals(expectString, ParseUtils.parseStringWithDecoding(testBytes, 0, testBytes.length, Charset.forName("utf-8")));
    }

    @Test
    public void testParseInt() throws NumberFormatException, ParseException {
        byte[] testBytes = "123".getBytes();
        Assert.assertEquals(123, ParseUtils.parseInt(testBytes, 0, testBytes.length));

        testBytes = "".getBytes();
        try {
            ParseUtils.parseInt(testBytes, 0, testBytes.length);
            Assert.assertTrue(false);
        } catch (Exception e) {
            Assert.assertTrue(true);
        }

        testBytes = "asdf".getBytes();
        try {
            ParseUtils.parseInt(testBytes, 0, testBytes.length);
            Assert.assertTrue(false);
        } catch (Exception e) {
            Assert.assertTrue(true);
        }

        testBytes = "000123".getBytes();
        try {
            int result = ParseUtils.parseInt(testBytes, 0, testBytes.length);
            Assert.assertEquals(123, result);
        } catch (Exception e) {
            Assert.assertTrue(false);
        }
    }

    @Test
    public void testParseLong() throws NumberFormatException, ParseException {
        byte[] testBytes = "123".getBytes();
        Assert.assertEquals(123l, ParseUtils.parseLong(testBytes, 0, testBytes.length));

        testBytes = "".getBytes();
        try {
            ParseUtils.parseLong(testBytes, 0, testBytes.length);
            Assert.assertTrue(false);
        } catch (Exception e) {
            Assert.assertTrue(true);
        }

        testBytes = "asdf".getBytes();
        try {
            ParseUtils.parseLong(testBytes, 0, testBytes.length);
            Assert.assertTrue(false);
        } catch (Exception e) {
            Assert.assertTrue(true);
        }

        testBytes = "000123".getBytes();
        try {
            long result = ParseUtils.parseLong(testBytes, 0, testBytes.length);
            Assert.assertEquals(123l, result);
        } catch (Exception e) {
            Assert.assertTrue(false);
        }
    }

    @Test
    public void testParseDouble() throws NumberFormatException, ParseException {
        byte[] testBytes = "127.22".getBytes();
        Assert.assertEquals(127.22d, ParseUtils.parseDouble(testBytes, 0, testBytes.length), 0.00000000000001d);
    }

    public void testParseFloat() throws NumberFormatException, ParseException {
        byte[] testBytes = "127.22".getBytes();
        Assert.assertEquals(127.22f, ParseUtils.parseFloat(testBytes, 0, testBytes.length), 0.000000000000001f);
    }

    @Test
    public void testEntityReference() throws ParseException {
        byte[] testBytes = "&amp;c&#244;t&#233;".getBytes();
        Charset charset = Charset.forName("utf-8");
        Assert.assertEquals("&côté", ParseUtils.parseStringWithDecoding(testBytes, 0, testBytes.length, charset));
        Assert.assertEquals("&côté", ParseUtils.parseString(testBytes, 0, testBytes.length));

        testBytes = "-&amp;c&#244;t&#233;<![CDATA[ &amp;c&#244;t&#233; ]]>&amp;c&#244;t&#233;".getBytes();
        Assert.assertEquals("-&côté &amp;c&#244;t&#233; &côté", ParseUtils.parseStringWithDecoding(testBytes, 0, testBytes.length, charset));
        Assert.assertEquals("-&côté &amp;c&#244;t&#233; &côté", ParseUtils.parseString(testBytes, 0, testBytes.length));
    }

    @Test
    public void testEntityReferenceTruncated() throws UnsupportedEncodingException, ParseException {
        Charset charset = Charset.forName("utf-8");
        String[] truncatedRefs = {"&", "&a", "&amp", "&apos", "&quot", "&lt", "&gt",
                "&#", "&#x", "&#65", "&#x41", "&#;", "&#x;"};
        for (int i = 0; i < truncatedRefs.length; i++) {
            byte[] bytes = truncatedRefs[i].getBytes("utf-8");
            assertEntityError(bytes, 0, bytes.length, charset);
        }

        // token boundary must be respected when the token is a slice of a larger document
        byte[] docBytes = "&lt;abc".getBytes("utf-8");
        assertEntityError(docBytes, 0, 3, charset);
        docBytes = "&amp;abc".getBytes("utf-8");
        assertEntityError(docBytes, 0, 4, charset);
        docBytes = "&quot;abc".getBytes("utf-8");
        assertEntityError(docBytes, 0, 5, charset);
        docBytes = "&#65;abc".getBytes("utf-8");
        assertEntityError(docBytes, 0, 4, charset);
    }

    @Test
    public void testNumericEntityReference() throws UnsupportedEncodingException, ParseException {
        assertEntity("&#65;", "A");
        assertEntity("&#x41;", "A");
        assertEntity("&#9;", "\t");
        assertEntity("&#xA;", "\n");
        assertEntity("&#13;", "\r");
        assertEntity("&#128512;", "\uD83D\uDE00");
        assertEntity("&#x1F600;", "\uD83D\uDE00");
        assertEntity("&quot;&apos;&lt;&gt;&amp;", "\"'<>&");

        Charset charset = Charset.forName("utf-8");
        String[] invalidRefs = {"&#;", "&#x;", "&#0;", "&#xD800;", "&#xDFFF;", "&#x110000;",
                "&#1114112;", "&#4294967365;", "&#999999999999999999999999;", "&#xFFFFFFFFFFFFFFFF;"};
        for (int i = 0; i < invalidRefs.length; i++) {
            byte[] bytes = invalidRefs[i].getBytes("utf-8");
            assertEntityError(bytes, 0, bytes.length, charset);
        }
    }

    @Test
    public void testNumberFormatExceptionRawString() {
        byte[] bytes = "asdf".getBytes();
        try {
            ParseUtils.parseInt(bytes, 0, bytes.length);
            Assert.fail("expected NumberFormatException");
        } catch (NumberFormatException e) {
            Assert.assertEquals("asdf", e.getRawString());
            Assert.assertFalse(e.getMessage().contains("rawString:null"));
            Assert.assertTrue(e.getMessage().contains("[rawString:asdf]"));
        }
    }

    private void assertEntity(String entity, String expected) throws ParseException {
        byte[] bytes = entity.getBytes();
        Assert.assertEquals(expected, ParseUtils.parseString(bytes, 0, bytes.length));
        Assert.assertEquals(expected, ParseUtils.parseStringWithDecoding(bytes, 0, bytes.length, Charset.forName("utf-8")));
    }

    private void assertEntityError(byte[] bytes, int begin, int length, Charset charset) {
        try {
            ParseUtils.parseString(bytes, begin, length);
            Assert.fail("expected ParseException for byte parser: " + new String(bytes, begin, length));
        } catch (ParseException e) {
            // expected
        }
        try {
            ParseUtils.parseStringWithDecoding(bytes, begin, length, charset);
            Assert.fail("expected ParseException for string parser: " + new String(bytes, begin, length));
        } catch (ParseException e) {
            // expected
        }
    }
}
