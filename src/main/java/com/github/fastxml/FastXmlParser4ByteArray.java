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
package com.github.fastxml;

import com.github.fastxml.exception.NumberFormatException;
import com.github.fastxml.exception.ParseException;
import com.github.fastxml.util.ByteUtils;
import com.github.fastxml.util.ParseUtils;

import java.nio.charset.Charset;


/**
 * A simple, pull based XML parser for byte array which contain the whole document.
 * FastXml suppose the document is valid, and does not do full validation for best performance, just valid when necessary.
 * FastXml focus on xml content. DECLARE, comment and DOCTYPE will be ignored.
 * for example, no validation for end tag name and the first char of tag name, etc.
 * Notice:
 * <li>1. Text content should not contain comments.</li>
 * <li>2. TagName should not contain white space, tab or newline</li>
 * <li>3. both tag name and attribute name only contain ascii chars: number,alphabet,'-','_',':','.'</li>
 * Created by weager on 2016/06/07.
 */
public class FastXmlParser4ByteArray extends AbstractFastXmlParser {

    /**
     * Set input bytes, and set charset if no charset specified in document.
     *
     * @param bytes   byte array need to be parsed
     * @param charset if param charset is null, then encoding in document will be used;
     *                if both param charset and encoding in document is empty, then AbstractFastXmlParser.defaultCharset will be used
     * @throws ParseException
     */
    public void setInput(byte[] bytes, Charset charset) throws ParseException {
        if (bytes == null || bytes.length == 0) {
            throw ParseException.emptyDocument();
        }
        // init
        this.docBytes = bytes;
        this.cursor = 0;
        this.currentIndex = 0;
        this.currentBytesLength = 0;
        this.currentEvent = END_DOCUMENT;
        this.nextEvent = START_DOCUMENT;
        this.currentDepth = 0;
        this.charset = charset;
        this.docBytesLength = bytes.length;
    }

    public int next() throws ParseException {
        try {
            currentEvent = nextEvent;
            currentInDoubleQuote = false;
            currentHasEntityReference = false;

            if (currentEvent != END_TAG_WITHOUT_TEXT) {
                resetCurrent();
            }
            switch (currentEvent) {
                case START_DOCUMENT:
                    nextEvent = processStartDocument();
                    break;
                case END_DOCUMENT:
                    nextEvent = -1;
                    break;
                case START_TAG:
                    currentDepth++;
                    nextEvent = processStartTag();
                    break;
                case END_TAG:
                    currentDepth--;
                    nextEvent = processEndTag();
                    break;
                case END_TAG_WITHOUT_TEXT:
                    currentDepth--;
                    nextEvent = processEndTagWithoutText();
                    break;
                case ATTRIBUTE_NAME:
                    nextEvent = processAttributeName();
                    break;
                case ATTRIBUTE_VALUE:
                    nextEvent = processAttributeValue();
                    break;
                case TEXT:
                    nextEvent = processText();
                    break;
                default:
                    throw ParseException.otherError(this);
            }
            return currentEvent;
        } catch (ArrayIndexOutOfBoundsException e) {
            throw ParseException.documentEndUnexpected(this);
        }
    }

    /**
     * read the beginning bytes of document, parse the charset, and return next event
     *
     * @return next event
     * @throws ParseException
     */
    private int processStartDocument() throws ParseException {
        skipUselessChar();
        if (docBytes[cursor] == '<') {
            if (docBytes[cursor + 1] == '?'
                    && (docBytes[cursor + 2] == 'x' || docBytes[cursor + 2] == 'X')
                    && (docBytes[cursor + 3] == 'm' || docBytes[cursor + 3] == 'M')
                    && (docBytes[cursor + 4] == 'l' || docBytes[cursor + 4] == 'L')) {
                cursor += 5;
                skipUselessChar();

                if (charset != null) {// if charset has been set, then just finish declaration.
                    return processEndDeclaration();
                } else { // charset has not been set, then find out encoding
                    for (; cursor < docBytesLength; cursor++) {
                        if ((docBytes[cursor] == 'e' || docBytes[cursor] == 'E')
                                && (docBytes[cursor + 1] == 'n' || docBytes[cursor + 1] == 'N')
                                && (docBytes[cursor + 2] == 'c' || docBytes[cursor + 2] == 'C')
                                && (docBytes[cursor + 3] == 'o' || docBytes[cursor + 3] == 'O')
                                && (docBytes[cursor + 4] == 'd' || docBytes[cursor + 4] == 'D')
                                && (docBytes[cursor + 5] == 'i' || docBytes[cursor + 5] == 'I')
                                && (docBytes[cursor + 6] == 'n' || docBytes[cursor + 6] == 'N')
                                && (docBytes[cursor + 7] == 'g' || docBytes[cursor + 7] == 'G')) {
                            cursor += 8; // skip "encoding"
                            skipUselessChar();
                            if (docBytes[cursor] == '=') {
                                cursor++;
                                skipUselessChar();
                                byte currentCursor = docBytes[cursor];
                                if (currentCursor == '\"' || currentCursor == '\'') {
                                    processEncodingValue(); // parse encoding="xxx"
                                    return processEndDeclaration();
                                } else {
                                    throw ParseException.formatError("need '\"' or '\'' here", this);
                                }
                            } else {
                                throw ParseException.formatError("need '=' here", this);
                            }
                        } else if (docBytes[cursor] == '?' && docBytes[cursor + 1] == '>') {
                            cursor += 2;
                            skipUselessChar();
                            return _processEndDeclaration();
                        }
                    }
                    throw ParseException.formatError("xml declaration should contain encoding, or specify charset on method setInput(byte[], Charset)", this);
                }
            } else { // no declaration, no specified charset, so use the default charset, next event should be START_TAG
                cursor++;
                if (charset == null) {
                    charset = DEFAULT_CHARSET;
                }
                return START_TAG; // next event: start tag
            }
        } else {
            throw ParseException.formatError("document should begin with '<'", this);
        }
    }

    /**
     * process end of declaration at the beginning of the document
     *
     * @return next event
     * @throws ParseException
     */
    private int processEndDeclaration() throws ParseException {
        for (; cursor < docBytesLength; cursor++) {
            if (docBytes[cursor] == '?' && docBytes[cursor + 1] == '>') {
                cursor += 2;
                skipUselessChar();
                return _processEndDeclaration();
            }
        }
        throw ParseException.documentEndUnexpected(this);
    }

    /**
     * to find the first start tag in the document and set default charset if no encoding is set
     *
     * @return <code>START_TAG</code> event
     * @throws ParseException
     */
    private int _processEndDeclaration() throws ParseException {
        if (charset == null) {
            charset = DEFAULT_CHARSET;
        }
        if (docBytes[cursor] == '<') {
            cursor++;
            return START_TAG;
        } else {
            throw ParseException.formatError("should be a <tagName here", this);
        }
    }

    /**
     * process encoding value
     *
     * @throws ParseException
     */
    private void processEncodingValue() throws ParseException {
        // check doubleQuote or singleQuote
        currentInDoubleQuote = docBytes[cursor] == '\"';
        cursor++;
        currentIndex = cursor;
        for (; cursor < docBytesLength; cursor++) {
            byte cursorByte = docBytes[cursor];
            if ((currentInDoubleQuote && cursorByte == '\"') || (!currentInDoubleQuote && cursorByte == '\'')) {// found another quotation, it's the end of attribute value
                currentBytesLength = cursor - currentIndex; // length of attribute value
                try {
                    charset = Charset.forName(this.getString());
                } catch (Exception e) {
                    throw ParseException.formatError("encoding is not found or charset is not correct", this);
                }
                cursor++; // skip another '\'' or '\"'
                return;
            }
        }
        throw ParseException.formatError("need another quotation", this);
    }

    /**
     * process start tag, and find out next event
     *
     * @return next event
     * @throws ParseException
     */
    private int processStartTag() throws ParseException {
        // the first char has bean validated in previous event, so just skip it.
        // to see: processAfterEndTag() and processStartDocument()
        final byte[] doc = docBytes;
        final int len = docBytesLength;
        int c = cursor;
        for (; c < len; c++) {
            byte b = doc[c];
            if (!ByteUtils.isValidTokenChar(b)) {
                if (b == '>') { // start tag
                    currentBytesLength = c - currentIndex;
                    cursor = c + 1;
                    return processAfterStartTag();
                } else {
                    cursor = c;
                    int skipCharCount = skipUselessChar();
                    // tagName should not contain whitespace
                    currentBytesLength = cursor - skipCharCount - currentIndex;
                    if (doc[cursor] == '/') { // tag end immediately
                        cursor++;
                        return END_TAG_WITHOUT_TEXT;
                    } else if (skipCharCount > 0) { // found attribute name
                        return ATTRIBUTE_NAME;
                    } else {
                        throw ParseException.formatError("should be '/' or attribute here", this);
                    }
                }
            }
        }
        cursor = c;
        throw ParseException.documentEndUnexpected(this);
    }

    /**
     * process end tag such like "</tagName>", and find out next event
     *
     * @return next event
     * @throws ParseException
     */
    private int processEndTag() throws ParseException {
        final byte[] doc = docBytes;
        final int len = docBytesLength;
        int c = cursor;
        for (; c < len; c++) {
            byte b = doc[c];
            if (b == '>') {// the tag end
                currentBytesLength = c - currentIndex;
                cursor = c + 1;
                return processAfterEndTag();
            } else if (!ByteUtils.isValidTokenChar(b)) {
                cursor = c;
                throw ParseException.formatError("tag name should not contain invalid char", this);
            }
        }
        cursor = c;
        throw ParseException.documentEndUnexpected(this);
    }

    /**
     * process end tag without text, such like "<tagName name='aaa' />", and find out next event
     *
     * @return next event
     * @throws ParseException
     */
    private int processEndTagWithoutText() throws ParseException {
        if (docBytes[cursor] == '>') {
            cursor++;
            return processAfterEndTag();
        } else {
            throw ParseException.tagNotClosed(this);
        }
    }

    /**
     * process bytes after a start tag, and find out next event.
     * There are three possibility for next event:
     * <li>another tag starts</li>
     * <li>this tag end</li>
     * <li>text for this tag</li>
     *
     * @return next event
     * @throws ParseException
     */
    private int processAfterStartTag() throws ParseException {
        int tempCursor = cursor;
        skipUselessChar();
        // continue to find out next event: another start tag or end tag or text
        if (docBytes[cursor] == '<') {
            byte nextByte = docBytes[cursor + 1];
            if (ByteUtils.isValidTokenChar(nextByte)) { // found out another start tag
                cursor++; // skip "<"
                return START_TAG;
            } else if (nextByte == '/') { // found out end tag
                cursor += 2; // skip "</"
                return END_TAG;
            } else { // so it should be text CDATA block
                // restore
                cursor = tempCursor;
                return TEXT;
            }
        } else {
            // restore
            cursor = tempCursor;
            return TEXT;
        }
    }

    /**
     * process bytes after end tag.
     * There are two possibilities:
     * <li>another end tag</li>
     * <li>another start tag</li>
     * <li>end document</li>
     *
     * @return next event
     * @throws ParseException
     */
    private int processAfterEndTag() throws ParseException {
        skipUselessChar();
        // continue to find out next event: end tag or another start tag or end document
        if (cursor == docBytesLength) {
            return END_DOCUMENT;
        } else if (docBytes[cursor] == '<') {
            if (docBytes[cursor + 1] == '/') { // found another end tag
                cursor += 2; // skip "</"
                return END_TAG;
            } else { // found a start tag
                cursor++;
                return START_TAG;
            }
        } else {
            throw ParseException.formatError("need a start tag or end document here", this);
        }
    }

    /**
     * process attribute name, and find out next event
     *
     * @return next event
     * @throws ParseException
     */
    private int processAttributeName() throws ParseException {
        final byte[] doc = docBytes;
        final int len = docBytesLength;
        int c = cursor + 1; // the first char has been checked in previous event, so here just skip it
        for (; c < len; c++) {// read tag bytes
            if (!ByteUtils.isValidTokenChar(doc[c])) {// this attribute name end
                currentBytesLength = c - currentIndex;
                cursor = c;
                skipUselessChar(); // skip ' ' and '\t' between attribute name and '='
                // read "=\"", '\'' should be ok
                if (doc[cursor] == '=') {
                    cursor++;
                    skipUselessChar(); // skip ' ' and '\t' between '=' and attribute value
                    if (doc[cursor] == '\"' || doc[cursor] == '\'') { // found the quotation at the beginning of attribute value
                        return ATTRIBUTE_VALUE; //  found attribute value
                    } else {
                        throw ParseException.formatError("need '\"' or '\'' here", this);
                    }
                } else {
                    throw ParseException.formatError("need '=' here", this);
                }
            }
        }
        cursor = c;
        throw ParseException.documentEndUnexpected(this);
    }

    /**
     * process attribute value, and find out next event
     *
     * @return next event
     * @throws ParseException
     */
    private int processAttributeValue() throws ParseException {
        // check doubleQuote or singleQuote
        final byte[] doc = docBytes;
        final int len = docBytesLength;
        final byte quote = doc[cursor];
        currentInDoubleQuote = quote == '\"';
        final int index = cursor + 1;
        currentIndex = index;
        int c = index;
        for (; c < len; c++) {
            byte cursorByte = doc[c];
            if (cursorByte == quote) {// found another quotation, it's the end of attribute value
                currentBytesLength = c - index; // length of attribute value
                cursor = c + 1;
                // continue to read byte until find next event
                skipUselessChar();
                cursorByte = doc[cursor];
                if (ByteUtils.isValidTokenChar(cursorByte)) {// next attributeName
                    return ATTRIBUTE_NAME;
                } else if (cursorByte == '>') { // the start tag
                    cursor++;
                    return processAfterStartTag();
                } else if (cursorByte == '/') {// found end tag
                    cursor++;
                    return END_TAG_WITHOUT_TEXT;
                } else {
                    throw ParseException.formatError("should be space or '>' or '/>' or another attribute here", this);
                }
            } else if (cursorByte == '&') { // attribute value contains entity reference
                currentHasEntityReference = true;
            }
        }
        cursor = c;
        throw ParseException.formatError("need another quotation", this);
    }

    /**
     * Text wrapped by a pair of tag.
     * this method will not get rid of CDATA block, because it will break the order of docBytes.
     * The exact text will be extract in getString() or getString(boolean) or getInt() or getLong() or getDouble() or getFloat() method etc.
     *
     * @return next event
     * @throws ParseException
     */
    private int processText() throws ParseException {
        final byte[] doc = docBytes;
        final int len = docBytesLength;
        final int index = currentIndex;
        int c = cursor;
        boolean inCDATA = false;
        for (; c < len; c++) {
            byte currentCursor = doc[c];
            if (inCDATA) { // in CDATA block, then find out "]]>"
                if (currentCursor == ']' && c + 2 < len && doc[c + 1] == ']' && doc[c + 2] == '>') {
                    c += 2;
                    inCDATA = false;
                }
            } else { // not in CDATA block
                if (currentCursor == '<') {
                    if (c + 1 < len) {
                        byte nextByte = doc[c + 1];
                        if (nextByte == '!' && c + 8 < len && doc[c + 2] == '[' && doc[c + 3] == 'C'
                                && doc[c + 4] == 'D' && doc[c + 5] == 'A' && doc[c + 6] == 'T'
                                && doc[c + 7] == 'A' && doc[c + 8] == '[') { // found CDATA block
                            c += 8;
                            inCDATA = true;
                        } else if (nextByte == '/') { // found end tag
                            currentBytesLength = c - index;
                            cursor = c + 2; // skip "</"
                            return END_TAG;
                        }
                    }
                } else if (currentCursor == '&') { // text content contains entity reference
                    currentHasEntityReference = true;
                }
            }
        }
        cursor = c;
        throw ParseException.documentEndUnexpected(this);
    }

    /**
     * skip useless chars, such as ' ', '\t', '\n', '\r', comment, DOCTYPE
     *
     * @return count of useless chars
     * @throws ParseException
     */
    private int skipUselessChar() throws ParseException {
        final byte[] doc = docBytes;
        final int len = docBytesLength;
        final int beginIndex = cursor;
        int c = cursor;
        for (; c < len; c++) {
            byte cursorByte = doc[c];
            if (ByteUtils.isWhiteSpaceOrNewLine(cursorByte)) { // found useless character: ' ','\t','\r','\n'
                // continue
            } else if (cursorByte == '<') {
                if (c + 1 >= len) {
                    cursor = c;
                    throw ParseException.documentEndUnexpected(this);
                }
                if (doc[c + 1] == '!') {
                    cursor = c;
                    skipOtherUselessChar();
                    c = cursor;
                } else { // found valid char
                    break;
                }
            } else { // found valid char
                break;
            }
        }
        cursor = c;
        return c - beginIndex;
    }

    /**
     * skip comment and DTA DOCTYPE
     *
     * @throws ParseException
     */
    private void skipOtherUselessChar() throws ParseException {
        if (docBytes[cursor + 2] == '-' && docBytes[cursor + 3] == '-') { // found comment
            cursor += 4; // skip "<!--"
            skipComment();
            // continue
        } else if (docBytes[cursor + 2] == 'D' && docBytes[cursor + 3] == 'O' && docBytes[cursor + 4] == 'C'
                && docBytes[cursor + 5] == 'T' && docBytes[cursor + 6] == 'Y' && docBytes[cursor + 7] == 'P'
                && docBytes[cursor + 8] == 'E') { // found DTD DOCTYPE
            cursor += 8; // skip "<!DOCTYPE"
            skipDocType();
            // continue
        }
    }

    /**
     * skip DTD DOCTYPE block
     * <p>
     * DOCTYPE define in external file:
     * <!DOCTYPE customer SYSTEM "http://www.myserver.com/xml/custemer.dtd">
     * <p>
     * DOCTYPE define in doc:
     * <!DOCTYPE message [
     * <!ELEMENT message (header, body, (signature | footer))>
     * <!ElEMENT header (data, from, to+, subject, banner?)>
     * ......
     * ]>
     *
     * @throws ParseException
     */
    private void skipDocType() throws ParseException {
        boolean docTypeDefineInDoc = false;
        for (; cursor < docBytesLength; cursor++) {
            if (!docTypeDefineInDoc && docBytes[cursor] == '[') { // DTD DOCTYPE defined in document
                docTypeDefineInDoc = true;
            } else if (docTypeDefineInDoc) {
                boolean foundEndBracket = false;
                for (; cursor < docBytesLength; cursor++) {
                    if (!foundEndBracket && docBytes[cursor] == ']') {
                        foundEndBracket = true;
                    } else if (foundEndBracket && docBytes[cursor] == '>') { // doctype end
                        return;
                    }
                }
            } else if (docBytes[cursor] == '>') { // doctype end
                return;
            }
        }
        throw ParseException.formatError("DTD DOCTYPE does not closed", this);
    }

    /**
     * skip comment block
     *
     * @throws ParseException
     */
    private void skipComment() throws ParseException {
        for (; cursor < docBytesLength; cursor++) {
            if (docBytes[cursor] == '-' && docBytes[cursor + 1] == '-' && docBytes[cursor + 2] == '>') { // comment end
                cursor += 2; // skip "-->"
                return;
            }
        }
        throw ParseException.formatError("comment does not closed", this);
    }

    /**
     * Skip current tag and its descendants。
     * This method should be called after next()==START_TAG.
     */
    public void skipCurrentTag() throws ParseException {
        int event; // temp
        int tempDepth = currentDepth - 1; // the depth before this tag
        for (; ; ) {
            event = next();
            if (currentDepth == tempDepth && event == END_TAG) { // this tag and its descendants is skipped
                return;
            }
        }
    }

    /**
     * reset currentIndex and currentBytesLength when traverse to another element
     */
    private void resetCurrent() {
        currentIndex = cursor;
        currentBytesLength = 0;
    }

    public boolean isMatch(byte[] expectBytes) {
        final int length = expectBytes.length;
        if (length != currentBytesLength) {
            return false;
        }
        final byte[] doc = docBytes;
        final byte[] expect = expectBytes;
        final int index = currentIndex;
        for (int j = 0; j < length; j++) {
            if (doc[index + j] != expect[j]) {
                return false;
            }
        }
        return true;
    }

    public byte[] getRawBytes() {
        byte[] bytes = new byte[currentBytesLength];
        System.arraycopy(docBytes, currentIndex, bytes, 0, currentBytesLength);
        return bytes;
    }

    public String getString() throws ParseException {
        try {
            return ParseUtils.parseString(docBytes, currentIndex, currentBytesLength);
        } catch (ParseException e) {
            e.setRowAndColumn(this);
            throw e;
        }
    }

    public String getStringWithDecoding() throws ParseException {
        try {
            return ParseUtils.parseStringWithDecoding(docBytes, currentIndex, currentBytesLength, charset);
        } catch (ParseException e) {
            e.setRowAndColumn(this);
            throw e;
        }
    }

    public short getShort() throws NumberFormatException {
        try {
            return (short) ParseUtils.parseInt(docBytes, currentIndex, currentBytesLength);
        } catch (NumberFormatException e) {
            e.setRowAndColumn(this);
            throw e;
        }
    }

    public int getInt() throws NumberFormatException {
        try {
            return ParseUtils.parseInt(docBytes, currentIndex, currentBytesLength);
        } catch (NumberFormatException e) {
            e.setRowAndColumn(this);
            throw e;
        }
    }

    public long getLong() throws NumberFormatException {
        try {
            return ParseUtils.parseLong(docBytes, currentIndex, currentBytesLength);
        } catch (NumberFormatException e) {
            e.setRowAndColumn(this);
            throw e;
        }
    }

    public float getFloat() throws NumberFormatException {
        try {
            return ParseUtils.parseFloat(docBytes, currentIndex, currentBytesLength);
        } catch (NumberFormatException e) {
            e.setRowAndColumn(this);
            throw e;
        }
    }

    public double getDouble() throws NumberFormatException {
        try {
            return ParseUtils.parseDouble(docBytes, currentIndex, currentBytesLength);
        } catch (NumberFormatException e) {
            e.setRowAndColumn(this);
            throw e;
        }
    }
}
