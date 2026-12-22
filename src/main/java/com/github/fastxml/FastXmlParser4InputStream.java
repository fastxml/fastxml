package com.github.fastxml;

import com.github.fastxml.exception.NumberFormatException;
import com.github.fastxml.exception.ParseException;
import com.github.fastxml.util.ByteUtils;
import com.github.fastxml.util.ParseUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;

/**
 * Created by weager on 2016/08/026.
 */
public class FastXmlParser4InputStream extends AbstractFastXmlParser {

    /**
     * default buffer size for initialing buffer
     */
    public final static int DEFAULT_BUFFER_SIZE = 8192;
    /**
     * input stream
     */
    private InputStream is;
    /**
     * the last index of buffer
     */
    private int bufferEnd;
    /**
     * the last readable index of buffer
     */
    private int lastReadableIndex;
    /**
     * current line number: starting from 1
     */
    private int row;
    /**
     * cursor position of the beginning of current row
     */
    private int lineStartCursor;
    /**
     * the index of EOF byte(-1)
     */
    private int indexOfEOF = -1;

    /**
     * Set input steam, the encoding in document declaration will be used
     *
     * @param is input steam
     * @throws ParseException
     */
    public void setInput(InputStream is) throws ParseException {
        this.setInput(is, DEFAULT_BUFFER_SIZE, null);
    }

    /**
     * Set input steam, and set set charset
     *
     * @param is      input steam
     * @param charset if param charset is null, then encoding in document will be used;
     *                if both param charset and encoding in document is empty, then AbstractFastXmlParser.defaultCharset will be used
     * @throws ParseException
     */
    public void setInput(InputStream is, Charset charset) throws ParseException {
        this.setInput(is, DEFAULT_BUFFER_SIZE, charset);
    }

    /**
     * Set input stream, byte buffer, and set charset.
     *
     * @param is         input steam
     * @param bufferSize size of buffer
     * @param charset    if param charset is null, then encoding in document will be used;
     *                   if both param charset and encoding in document is empty, then AbstractFastXmlParser.defaultCharset will be used
     * @throws ParseException
     */
    public void setInput(InputStream is, int bufferSize, Charset charset) throws ParseException {
        try {
            if (is == null || is.available() == 0) {
                throw ParseException.emptyDocument();
            }
        } catch (IOException e) {
            throw ParseException.ioException(e);
        }
        if (bufferSize < 1024) { // if the buffer is so small
            bufferSize = DEFAULT_BUFFER_SIZE;
        }
        this.is = is;
        this.charset = charset;
        this.docBytes = new byte[bufferSize];
        this.bufferEnd = bufferSize - 1; // for reuse
        this.cursor = 0;
        this.row = 0;
        this.lineStartCursor = 0;
        this.lastReadableIndex = -1;
        this.indexOfEOF = -1;
        read(); // prefetch a byte for parser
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
        if (readAndCheck(cursor, '<')) {
            if (readAndCheck(cursor + 1, '?')
                    && readAndCheck(cursor + 2, 'x', 'X')
                    && readAndCheck(cursor + 3, 'm', 'M')
                    && readAndCheck(cursor + 4, 'l', 'L')) {
                moveCursor(5);
                skipUselessChar();

                if (charset != null) {// if charset has been set, then just finish declaration.
                    return processEndDeclaration();
                } else { // charset has not been set, then find out encoding
                    for (; notEnd(); moveCursor()) {
                        if (readAndCheck(cursor, 'e', 'E')
                                && readAndCheck(cursor + 1, 'n', 'N')
                                && readAndCheck(cursor + 2, 'c', 'C')
                                && readAndCheck(cursor + 3, 'o', 'O')
                                && readAndCheck(cursor + 4, 'd', 'D')
                                && readAndCheck(cursor + 5, 'i', 'I')
                                && readAndCheck(cursor + 6, 'n', 'N')
                                && readAndCheck(cursor + 7, 'g', 'G')) {
                            moveCursor(8); // skip "encoding"
                            skipUselessChar();
                            if (readAndCheck(cursor, '=')) {
                                moveCursor(1);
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
                        } else if (readAndCheck(cursor, '?') && readAndCheck(cursor + 1, '>')) {
                            moveCursor(2);
                            skipUselessChar();
                            return _processEndDeclaration();
                        }
                    }
                    throw ParseException.formatError("xml declaration should contain encoding, or specify charset on method setInput(byte[], Charset)", this);
                }
            } else { // no declaration, no specified charset, so use the default charset, next event should be START_TAG
                moveCursor(1);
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
        for (; notEnd(); moveCursor()) {
            if (readAndCheck(cursor, '?') && readAndCheck(cursor + 1, '>')) {
                moveCursor(2);
                skipUselessChar();
                return _processEndDeclaration();
            }
        }
        throw ParseException.documentEndUnexpected(this);
    }

    /**
     * process end of declaration at the beginning of the document
     *
     * @return
     * @throws ParseException
     */
    private int _processEndDeclaration() throws ParseException {
        if (charset == null) {
            charset = DEFAULT_CHARSET;
        }
        if (readAndCheck(cursor, '<')) {
            moveCursor(1);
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
        final byte quote = docBytes[cursor];
        currentInDoubleQuote = quote == '\"';
        moveCursor(1);
        currentIndex = cursor;
        for (; notEnd(); moveCursor()) {
            byte cursorByte = docBytes[cursor];
            if (cursorByte == quote) {// found another quotation, it's the end of attribute value
                currentBytesLength = cursor - currentIndex; // length of attribute value
                try {
                    charset = Charset.forName(this.getString());
                } catch (Exception e) {
                    throw ParseException.formatError("encoding is not found or charset is not correct", this);
                }
                moveCursor(1); // skip another '\'' or '\"'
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
        int c = cursor;
        for (; ; ) {
            byte[] doc = docBytes;
            int limit = lastReadableIndex;
            for (; c <= limit; c++) {
                byte b = doc[c];
                if (!ByteUtils.isValidTokenChar(b)) {
                    cursor = c;
                    if (b == '>') { // start tag
                        currentBytesLength = c - currentIndex;
                        cursor = c + 1;
                        return processAfterStartTag();
                    } else {
                        int skipCharCount = skipUselessChar();
                        // tagName should not contain whitespace
                        currentBytesLength = cursor - skipCharCount - currentIndex;
                        if (docBytes[cursor] == '/') { // tag end immediately
                            cursor++;
                            return END_TAG_WITHOUT_TEXT;
                        } else if (skipCharCount > 0) { // found attribute name
                            return ATTRIBUTE_NAME;
                        } else {
                            throw ParseException.formatError("should be '/' or attribute here", this);
                        }
                    }
                }
                if (c < limit && doc[c + 1] == '\n') {
                    row++;
                    lineStartCursor = c + 1;
                }
            }
            int newC = ensureReadable(c, 0);
            if (newC > lastReadableIndex) {
                cursor = newC;
                throw ParseException.documentEndUnexpected(this);
            }
            c = newC;
            if (docBytes[c] == '\n') {
                row++;
                lineStartCursor = c;
            }
        }
    }

    /**
     * process end tag such like "</tagName>", and find out next event
     *
     * @return next event
     * @throws ParseException
     */
    private int processEndTag() throws ParseException {
        int c = cursor;
        for (; ; ) {
            byte[] doc = docBytes;
            int limit = lastReadableIndex;
            for (; c <= limit; c++) {
                byte b = doc[c];
                if (b == '>') {// the tag end
                    currentBytesLength = c - currentIndex;
                    cursor = c + 1;
                    return processAfterEndTag();
                } else if (!ByteUtils.isValidTokenChar(b)) {
                    cursor = c;
                    throw ParseException.formatError("tag name should not contain invalid char", this);
                }
                if (c < limit && doc[c + 1] == '\n') {
                    row++;
                    lineStartCursor = c + 1;
                }
            }
            int newC = ensureReadable(c, 0);
            if (newC > lastReadableIndex) {
                cursor = newC;
                throw ParseException.documentEndUnexpected(this);
            }
            c = newC;
            if (docBytes[c] == '\n') {
                row++;
                lineStartCursor = c;
            }
        }
    }

    /**
     * process end tag without text, such like "<tagName name='aaa' />", and find out next event
     *
     * @return next event
     * @throws ParseException
     */
    private int processEndTagWithoutText() throws ParseException {
        if (readAndCheck(cursor, '>')) {
            moveCursor(1);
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
        int count = skipUselessChar();
        tempCursor = cursor - count; // resetBuffer() may be called, so recaculate tempCursor
        // continue to find out next event: another start tag or end tag or text
        if (readAndCheck(cursor, '<')) {
            byte nextByte = (byte) read(cursor + 1);
            if (ByteUtils.isValidTokenChar(nextByte)) { // found out another start tag
                moveCursor(1); // skip "<"
                return START_TAG;
            } else if (nextByte == '/') { // found out end tag
                moveCursor(2); // skip "</"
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
        if (!notEnd()) {
            return END_DOCUMENT;
        } else if (readAndCheck(cursor, '<')) {
            if (readAndCheck(cursor + 1, '/')) { // found another end tag
                moveCursor(2); // skip "</"
                return END_TAG;
            } else { // found a start tag
                moveCursor(1);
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
        int c = cursor + 1; // the first char has been checked in previous event, so here just skip it
        for (; ; ) {
            byte[] doc = docBytes;
            int limit = lastReadableIndex;
            for (; c <= limit; c++) {// read tag bytes
                if (!ByteUtils.isValidTokenChar(doc[c])) {// this attribute name end
                    cursor = c;
                    currentBytesLength = c - currentIndex;
                    skipUselessChar(); // skip ' ' and '\t' between attribute name and '='
                    // read "=\"", '\'' should be ok
                    if (docBytes[cursor] == '=') {
                        cursor++;
                        skipUselessChar(); // skip ' ' and '\t' between '=' and attribute value
                        if (docBytes[cursor] == '\"' || docBytes[cursor] == '\'') { // found the quotation at the beginning of attribute value
                            return ATTRIBUTE_VALUE; // found attribute value
                        } else {
                            throw ParseException.formatError("need '\"' or '\'' here", this);
                        }
                    } else {
                        throw ParseException.formatError("need '=' here", this);
                    }
                }
                if (c < limit && doc[c + 1] == '\n') {
                    row++;
                    lineStartCursor = c + 1;
                }
            }
            int newC = ensureReadable(c, 0);
            if (newC > lastReadableIndex) {
                cursor = newC;
                throw ParseException.documentEndUnexpected(this);
            }
            c = newC;
            if (docBytes[c] == '\n') {
                row++;
                lineStartCursor = c;
            }
        }
    }

    /**
     * process attribute value, and find out next event
     *
     * @return next event
     * @throws ParseException
     */
    private int processAttributeValue() throws ParseException {
        // check doubleQuote or singleQuote
        final byte quote = docBytes[cursor];
        currentInDoubleQuote = quote == '\"';
        currentIndex++;
        int c = cursor + 1;
        for (; ; ) {
            byte[] doc = docBytes;
            int limit = lastReadableIndex;
            for (; c <= limit; c++) {
                byte cursorByte = doc[c];
                if (cursorByte == quote) {// found another quotation, it's the end of attribute value
                    currentBytesLength = c - currentIndex; // length of attribute value
                    cursor = c + 1;
                    // continue to read byte until find next event
                    skipUselessChar();
                    cursorByte = docBytes[cursor];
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
                if (c < limit && doc[c + 1] == '\n') {
                    row++;
                    lineStartCursor = c + 1;
                }
            }
            int newC = ensureReadable(c, 0);
            if (newC > lastReadableIndex) {
                cursor = newC;
                throw ParseException.formatError("need another quotation", this);
            }
            c = newC;
            if (docBytes[c] == '\n') {
                row++;
                lineStartCursor = c;
            }
        }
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
        boolean inCDATA = false;
        int c = cursor;
        for (; ; ) {
            byte[] doc = docBytes;
            int limit = lastReadableIndex;
            for (; c <= limit; c++) {
                byte currentCursor = doc[c];
                if (inCDATA) { // in CDATA block, then find out "]]>"
                    if (currentCursor == ']') {
                        if (c + 2 > limit) {
                            c = ensureReadable(c, 2);
                            doc = docBytes;
                            limit = lastReadableIndex;
                        }
                        if (c + 2 <= limit && doc[c + 1] == ']' && doc[c + 2] == '>') {
                            c += 2;
                            inCDATA = false;
                        }
                    }
                } else { // not in CDATA block
                    if (currentCursor == '<') {
                        if (c + 8 > limit) {
                            c = ensureReadable(c, 8);
                            doc = docBytes;
                            limit = lastReadableIndex;
                        }
                        if (c + 1 <= limit) {
                            byte nextByte = doc[c + 1];
                            if (nextByte == '!' && c + 8 <= limit && doc[c + 2] == '['
                                    && doc[c + 3] == 'C' && doc[c + 4] == 'D' && doc[c + 5] == 'A'
                                    && doc[c + 6] == 'T' && doc[c + 7] == 'A' && doc[c + 8] == '[') { // found CDATA block
                                c += 8;
                                inCDATA = true;
                            } else if (nextByte == '/') { // found end tag
                                currentBytesLength = c - currentIndex;
                                cursor = c + 2; // skip "</"
                                return END_TAG;
                            }
                        }
                    } else if (currentCursor == '&') { // text content contains entity reference
                        currentHasEntityReference = true;
                    }
                }
                if (c < limit && doc[c + 1] == '\n') {
                    row++;
                    lineStartCursor = c + 1;
                }
            }
            int newC = ensureReadable(c, 0);
            if (newC > lastReadableIndex) {
                cursor = newC;
                throw ParseException.documentEndUnexpected(this);
            }
            c = newC;
            if (docBytes[c] == '\n') {
                row++;
                lineStartCursor = c;
            }
        }
    }

    /**
     * skip useless chars, such as ' ', '\t', '\n', '\r', comment, DOCTYPE
     *
     * @return count of useless chars
     * @throws ParseException
     */
    private int skipUselessChar() throws ParseException {
        int beginIndex = cursor;
        int c = cursor;
        outer:
        for (; ; ) {
            byte[] doc = docBytes;
            int limit = lastReadableIndex;
            for (; c <= limit; c++) {
                byte cursorByte = doc[c];
                if (ByteUtils.isWhiteSpaceOrNewLine(cursorByte)) { // found useless character: ' ','\t','\r','\n'
                    if (c < limit && doc[c + 1] == '\n') {
                        row++;
                        lineStartCursor = c + 1;
                    }
                    continue;
                }
                if (cursorByte == '<') {
                    if (c + 1 > limit) {
                        int oldC = c;
                        c = ensureReadable(c, 1);
                        beginIndex += c - oldC;
                        doc = docBytes;
                        limit = lastReadableIndex;
                    }
                    if (c + 1 <= limit && doc[c + 1] == '!') {
                        cursor = c;
                        int oldCurrentIndex = currentIndex;
                        skipOtherUselessChar();
                        if (currentIndex == 0 && oldCurrentIndex > 0) {
                            beginIndex -= oldCurrentIndex;
                        }
                        moveCursor();
                        if (cursor == indexOfEOF) {
                            c = cursor;
                            break outer;
                        }
                        c = cursor;
                        continue outer;
                    }
                }
                // found valid char
                cursor = c;
                return c - beginIndex;
            }
            int oldC = c;
            int newC = ensureReadable(c, 0);
            beginIndex += newC - oldC;
            if (newC > lastReadableIndex) {
                cursor = newC;
                return newC - beginIndex;
            }
            c = newC;
            if (docBytes[c] == '\n') {
                row++;
                lineStartCursor = c;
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
        if (readAndCheck(cursor + 2, '-') && readAndCheck(cursor + 3, '-')) { // found comment
            moveCursor(4); // skip "<!--"
            skipComment();
            // continue
        } else if (readAndCheck(cursor + 2, 'D') && readAndCheck(cursor + 3, 'O') && readAndCheck(cursor + 4, 'C')
                && readAndCheck(cursor + 5, 'T') && readAndCheck(cursor + 6, 'Y') && readAndCheck(cursor + 7, 'P')
                && readAndCheck(cursor + 8, 'E')) { // found DTD DOCTYPE
            moveCursor(8); // skip "<!DOCTYPE"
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
        for (; notEnd(); moveCursor()) {
            if (!docTypeDefineInDoc && readAndCheck(cursor, '[')) { // DTD DOCTYPE defined in document
                docTypeDefineInDoc = true;
            } else if (docTypeDefineInDoc) {
                boolean foundEndBracket = false;
                for (; notEnd(); moveCursor()) {
                    if (!foundEndBracket && readAndCheck(cursor, ']')) {
                        foundEndBracket = true;
                    } else if (foundEndBracket && readAndCheck(cursor, '>')) { // doctype end
                        return;
                    }
                }
            } else if (readAndCheck(cursor, '>')) { // doctype end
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
        for (; notEnd(); moveCursor()) {
            if (readAndCheck(cursor, '-') && readAndCheck(cursor + 1, '-') && readAndCheck(cursor + 2, '>')) { // comment end
                moveCursor(2); // skip "-->"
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

    private int moveCursor() throws ParseException {
        cursor++;
        int b = read(cursor);
        if (b == '\n') {
            row++;
            lineStartCursor = cursor;
        }
        return b;
    }

    private int moveCursor(int count) throws ParseException {
        cursor += count;
        return read(cursor);
    }

    private boolean notEnd() {
        return cursor != indexOfEOF;
    }

    /**
     * check the byte is the same as b1 or b2
     *
     * @param index
     * @param b1
     * @param b2
     * @return
     * @throws ParseException
     */
    private boolean readAndCheck(int index, int b1, int b2) throws ParseException {
        return readAndCheck(index, b1) || readAndCheck(index, b2);
    }

    /**
     * check the byte of specific index is the same as the specific byte
     *
     * @param index
     * @param b
     * @return
     * @throws ParseException
     */
    private boolean readAndCheck(int index, int b) throws ParseException {
        return b == read(index);
    }

    /**
     * get the byte of specific index
     *
     * @param index
     * @return
     * @throws ParseException
     */
    private int read(int index) throws ParseException {
        // for multiple branch checking, if checking failed in the first branch which has read a byte from IO,
        // then second branch checking has no need to read byte from IO, just check it in buffer
        if (index > lastReadableIndex) {
            return read();
        } else {
            return docBytes[index];
        }
    }

    /**
     * ensure bytes up to index + ahead are readable, compacting or growing the buffer if necessary.
     *
     * @return the current byte index, which may be shifted after buffer reset
     * @throws ParseException
     */
    private int ensureReadable(int index, int ahead) throws ParseException {
        if (index + ahead <= lastReadableIndex) {
            return index;
        }
        if (indexOfEOF < 0) {
            cursor = index;
            while (index + ahead > lastReadableIndex && indexOfEOF < 0) {
                read();
                index = cursor;
            }
        }
        return index;
    }

    /**
     * read a byte from IO, and adjust buffer if buffer is full
     *
     * @return the byte from IO
     * @throws ParseException
     */
    private int read() throws ParseException {
        if (indexOfEOF >= 0) {
            return -1;
        }
        try {
            // buffer is full, so need to adjust buffer to fill any more bytes
            if (lastReadableIndex == this.bufferEnd) {
                if (lastReadableIndex - currentIndex + 1 > currentIndex) {
                    // current token is longer than half of the buffer, then need to grow buffer
                    growBuffer();
                } else {
                    // current token is not longer than half of the buffer, then reset buffer may be better
                    resetBuffer();
                }
            }
            int leftLength = bufferEnd - lastReadableIndex;
            int count = is.read(docBytes, lastReadableIndex + 1, leftLength);
            if (count <= 0) {
                indexOfEOF = lastReadableIndex + 1;
                return -1;
            }
            int b = docBytes[lastReadableIndex + 1];
            lastReadableIndex = lastReadableIndex + count;
            if (count < leftLength) {
                indexOfEOF = lastReadableIndex + 1;
            }
            return b;
        } catch (IOException e) {
            throw ParseException.ioException(e);
        }
    }

    /**
     * current line number: starting from 1
     *
     * @return
     */
    public int getRow() {
        return this.row;
    }

    /**
     * current column number: starting from 1
     *
     * @return
     */
    public int getColumn() {
        return this.cursor - this.lineStartCursor;
    }

    /**
     * reset buffer for reusing
     */
    private void resetBuffer() {
        System.arraycopy(docBytes, currentIndex, docBytes, 0, lastReadableIndex - currentIndex + 1);
        this.lastReadableIndex = lastReadableIndex - currentIndex;
        if (indexOfEOF >= 0) {
            indexOfEOF = this.lastReadableIndex + 1;
        }
        this.cursor = this.cursor - currentIndex;
        this.lineStartCursor = this.lineStartCursor - currentIndex;
        this.currentIndex = 0;
        //System.out.println("resetBuffer: " + docBytes.length);
    }

    /**
     * grow buffer, when find an element longer than current buffer
     */
    private void growBuffer() {
        byte[] oldBuffer = this.docBytes;
        int bufferLength = oldBuffer.length;
        this.docBytes = new byte[(int) (oldBuffer.length * 1.75)];
        System.arraycopy(oldBuffer, 0, this.docBytes, 0, bufferLength);
        bufferLength = this.docBytes.length;
        this.bufferEnd = bufferLength - 1;
        //System.out.println("growBuffer: " + docBytes.length);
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
