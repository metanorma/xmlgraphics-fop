/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/* $Id$ */

package org.apache.fop.fonts.truetype;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Utility for CFF-flavoured faces in OpenType font collections (.ttc).
 *
 * Fontbox's CFF parser works on a standalone OpenType font, not on a {@code ttcf}
 * file. This class resolves a face by its full name (name ID 4, using the same
 * platform/language choice as {@link TTFFile#readName()}) and rewrites that face's
 * table directory and tables into a standalone {@code OTTO} font, in memory.
 */
public final class TTCFontFile {

    private static final int TTC_TAG = 0x74746366; // 'ttcf'
    private static final int OTTO_TAG = 0x4F54544F; // 'OTTO'
    private static final int CFF_TAG = 0x43464620; // 'CFF '
    private static final int NAME_TAG = 0x6E616D65; // 'name'
    private static final int NAME_ID_FULL_NAME = 4;
    private static final int WINDOWS_PLATFORM = 3;
    private static final int MAC_PLATFORM = 1;
    private static final int ENGLISH_US = 1033;

    private TTCFontFile() {
    }

    /**
     * Returns a standalone reader for the CFF-flavoured collection face named
     * {@code fullName}, or {@code null} when the reader is not a collection, the
     * face is missing, or the face is not CFF-flavoured.
     *
     * @param reader a reader over the original font file
     * @param fullName the full name (name ID 4) of the face to select
     * @return a reader over the standalone OTF bytes, or null
     * @throws IOException if reading the font fails
     */
    public static FontFileReader extractCFFFace(FontFileReader reader, String fullName)
            throws IOException {
        if (reader == null || fullName == null) {
            return null;
        }
        byte[] face = extractCFFFace(reader.getAllBytes(), fullName);
        if (face == null) {
            return null;
        }
        return new FontFileReader(new ByteArrayInputStream(face));
    }

    /**
     * Returns the standalone OTF bytes for the CFF-flavoured collection face named
     * {@code fullName}, or {@code null} when the data is not a collection, the face
     * is missing, or the face is not CFF-flavoured.
     *
     * @param data the collection bytes
     * @param fullName the full name (name ID 4) of the face to select
     * @return the standalone OTF bytes, or null
     * @throws IOException if reading the font fails
     */
    public static byte[] extractCFFFace(byte[] data, String fullName) throws IOException {
        if (data == null || fullName == null || data.length < 12) {
            return null;
        }
        ByteBuffer buffer = ByteBuffer.wrap(data);
        if (buffer.getInt(0) != TTC_TAG) {
            return null;
        }
        int numFonts = buffer.getInt(8);
        if (numFonts <= 0 || numFonts > (data.length - 12) / 4) {
            return null;
        }
        List<TableRecord> selected = null;
        for (int i = 0; i < numFonts; i++) {
            long faceOffset = Integer.toUnsignedLong(buffer.getInt(12 + i * 4));
            List<TableRecord> tables = readFaceTables(buffer, faceOffset);
            if (tables == null) {
                continue;
            }
            TableRecord nameTable = null;
            boolean hasCFF = false;
            for (TableRecord table : tables) {
                if (table.tag == CFF_TAG) {
                    hasCFF = true;
                } else if (table.tag == NAME_TAG) {
                    nameTable = table;
                }
            }
            if (!hasCFF || nameTable == null) {
                continue;
            }
            String name = readFullName(buffer, nameTable);
            if (fullName.equals(name)) {
                selected = tables;
            }
        }
        return selected == null ? null : writeFace(data, selected);
    }

    private static List<TableRecord> readFaceTables(ByteBuffer buffer, long faceOffset)
            throws IOException {
        if (faceOffset < 0 || faceOffset + 12 > buffer.limit()) {
            return null;
        }
        int offset = (int) faceOffset;
        if (buffer.getInt(offset) != OTTO_TAG) {
            return null;
        }
        int numTables = buffer.getShort(offset + 4) & 0xFFFF;
        long dirEnd = faceOffset + 12L + 16L * numTables;
        if (dirEnd > buffer.limit()) {
            return null;
        }
        List<TableRecord> tables = new ArrayList<TableRecord>(numTables);
        for (int i = 0; i < numTables; i++) {
            int p = offset + 12 + i * 16;
            int tag = buffer.getInt(p);
            long checksum = Integer.toUnsignedLong(buffer.getInt(p + 4));
            long tableOffset = Integer.toUnsignedLong(buffer.getInt(p + 8));
            long length = Integer.toUnsignedLong(buffer.getInt(p + 12));
            if (tableOffset + length > buffer.limit()) {
                return null;
            }
            tables.add(new TableRecord(tag, checksum, tableOffset, length));
        }
        return tables;
    }

    private static String readFullName(ByteBuffer buffer, TableRecord nameTable)
            throws IOException {
        if (nameTable.length < 6 || nameTable.offset + nameTable.length > buffer.limit()) {
            return null;
        }
        int base = (int) nameTable.offset;
        int count = buffer.getShort(base + 2) & 0xFFFF;
        int stringOffset = buffer.getShort(base + 4) & 0xFFFF;
        String fullName = "";
        for (int i = 0; i < count; i++) {
            int p = base + 6 + i * 12;
            if (p + 12 > base + nameTable.length) {
                break;
            }
            int platformID = buffer.getShort(p) & 0xFFFF;
            int encodingID = buffer.getShort(p + 2) & 0xFFFF;
            int languageID = buffer.getShort(p + 4) & 0xFFFF;
            int nameID = buffer.getShort(p + 6) & 0xFFFF;
            int length = buffer.getShort(p + 8) & 0xFFFF;
            int offset = buffer.getShort(p + 10) & 0xFFFF;
            if (nameID != NAME_ID_FULL_NAME) {
                continue;
            }
            if (!((platformID == MAC_PLATFORM || platformID == WINDOWS_PLATFORM)
                    && (encodingID == 0 || encodingID == 1))) {
                continue;
            }
            long start = nameTable.offset + stringOffset + offset;
            if (start + length > nameTable.offset + nameTable.length
                    || start + length > buffer.limit()) {
                continue;
            }
            byte[] bytes = new byte[length];
            ByteBuffer slice = buffer.duplicate();
            slice.position((int) start);
            slice.get(bytes);
            String text;
            if (platformID == WINDOWS_PLATFORM) {
                text = new String(bytes, StandardCharsets.UTF_16BE);
            } else if (bytes.length > 0 && bytes[0] == 0) {
                text = new String(bytes, StandardCharsets.UTF_16BE);
            } else {
                text = new String(bytes, StandardCharsets.ISO_8859_1);
            }
            if (fullName.length() == 0
                    || (platformID == WINDOWS_PLATFORM && languageID == ENGLISH_US)) {
                fullName = text;
            }
        }
        return fullName;
    }

    private static byte[] writeFace(byte[] data, List<TableRecord> faceTables) throws IOException {
        List<TableRecord> tables = new ArrayList<TableRecord>(faceTables);
        Collections.sort(tables, new Comparator<TableRecord>() {
            public int compare(TableRecord a, TableRecord b) {
                return Integer.compareUnsigned(a.tag, b.tag);
            }
        });
        int numTables = tables.size();
        int entrySelector = 31 - Integer.numberOfLeadingZeros(numTables);
        int searchRange = (1 << entrySelector) * 16;
        int rangeShift = numTables * 16 - searchRange;
        long dataStart = (12L + 16L * numTables + 3L) & ~3L;
        long[] newOffsets = new long[numTables];
        long position = dataStart;
        for (int i = 0; i < numTables; i++) {
            newOffsets[i] = position;
            position += (tables.get(i).length + 3L) & ~3L;
        }
        if (position > Integer.MAX_VALUE) {
            throw new IOException("Extracted CFF collection face is too large: " + position);
        }
        byte[] out = new byte[(int) position];
        ByteBuffer buffer = ByteBuffer.wrap(out);
        buffer.putInt(OTTO_TAG);
        buffer.putShort((short) numTables);
        buffer.putShort((short) searchRange);
        buffer.putShort((short) entrySelector);
        buffer.putShort((short) rangeShift);
        for (int i = 0; i < numTables; i++) {
            TableRecord table = tables.get(i);
            buffer.putInt(table.tag);
            buffer.putInt((int) table.checksum);
            buffer.putInt((int) newOffsets[i]);
            buffer.putInt((int) table.length);
        }
        for (int i = 0; i < numTables; i++) {
            TableRecord table = tables.get(i);
            buffer.position((int) newOffsets[i]);
            buffer.put(data, (int) table.offset, (int) table.length);
            long aligned = newOffsets[i] + ((table.length + 3L) & ~3L);
            buffer.position((int) aligned);
        }
        return out;
    }

    private static final class TableRecord {
        private final int tag;
        private final long checksum;
        private final long offset;
        private final long length;

        private TableRecord(int tag, long checksum, long offset, long length) {
            this.tag = tag;
            this.checksum = checksum;
            this.offset = offset;
            this.length = length;
        }
    }
}
