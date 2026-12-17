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
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.io.IOUtils;
import org.apache.fop.apps.io.InternalResourceResolver;
import org.apache.fop.apps.io.ResourceResolverFactory;
import org.apache.fop.fonts.CustomFont;
import org.apache.fop.fonts.EmbeddingMode;
import org.apache.fop.fonts.EncodingMode;
import org.apache.fop.fonts.MultiByteFont;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Tests CFF-flavoured faces in OpenType font collections.
 */
public class TTCFontFileTestCase {

    private static final String SOURCE_SANS = "test/resources/fonts/otf/SourceSansProBold.otf";
    private static final String ALEX_BRUSH = "test/resources/fonts/otf/AlexBrushRegular.otf";

    @Test
    public void extractsNamedCFFFaceFromCollection() throws Exception {
        byte[] sourceSans = readFile(SOURCE_SANS);
        byte[] alexBrush = readFile(ALEX_BRUSH);
        String sourceName = fullNameOf(sourceSans);
        String alexName = fullNameOf(alexBrush);
        byte[] collection = buildTTC(sourceSans, alexBrush);
        FontFileReader reader = new FontFileReader(new ByteArrayInputStream(collection));

        FontFileReader face = TTCFontFile.extractCFFFace(reader, alexName);
        assertNotNull(face);
        assertEquals("OTTO", OFFontLoader.readHeader(face));
        OTFFile loaded = new OTFFile();
        assertTrue(loaded.readFont(face, "OTTO", (String) null));
        assertEquals(alexName, loaded.getFullName());
        assertTrue(loaded.getFamilyNames().contains("Alex Brush"));
        assertEquals(fullNameOf(alexBrush), loaded.getFullName());

        FontFileReader sourceFace = TTCFontFile.extractCFFFace(reader, sourceName);
        assertNotNull(sourceFace);
        OTFFile loadedSource = new OTFFile();
        assertTrue(loadedSource.readFont(sourceFace, "OTTO", (String) null));
        assertEquals(sourceName, loadedSource.getFullName());
        assertTrue(loadedSource.getFamilyNames().contains("Source Sans Pro"));

        assertNull(TTCFontFile.extractCFFFace(reader, "No Such Face"));
        assertNull(TTCFontFile.extractCFFFace(new FontFileReader(
                new ByteArrayInputStream(alexBrush)), alexName));
    }

    @Test
    public void otfFileReadsCollectionFaceDirectly() throws Exception {
        byte[] sourceSans = readFile(SOURCE_SANS);
        byte[] alexBrush = readFile(ALEX_BRUSH);
        String sourceName = fullNameOf(sourceSans);
        String alexName = fullNameOf(alexBrush);
        byte[] collection = buildTTC(sourceSans, alexBrush);

        OTFFile sourceFile = new OTFFile();
        assertTrue(sourceFile.readFont(new FontFileReader(new ByteArrayInputStream(collection)),
                "ttcf", sourceName));
        OTFFile sourceStandalone = loadStandalone(sourceSans);
        assertEquals(sourceStandalone.numberOfGlyphs, sourceFile.numberOfGlyphs);
        assertEquals(sourceStandalone.getFullName(), sourceFile.getFullName());

        OTFFile alexFile = new OTFFile();
        assertTrue(alexFile.readFont(new FontFileReader(new ByteArrayInputStream(collection)),
                "ttcf", alexName));
        OTFFile alexStandalone = loadStandalone(alexBrush);
        assertEquals(alexStandalone.numberOfGlyphs, alexFile.numberOfGlyphs);
        assertEquals(alexStandalone.getFullName(), alexFile.getFullName());
    }

    @Test
    public void subsetReadsCollectionFace() throws Exception {
        byte[] sourceSans = readFile(SOURCE_SANS);
        String sourceName = fullNameOf(sourceSans);
        byte[] collection = buildTTC(sourceSans);

        Map<Integer, Integer> glyphs = new HashMap<Integer, Integer>();
        for (int i = 0; i < 256; i++) {
            glyphs.put(i, i);
        }
        OTFSubSetFile standalone = new OTFSubSetFile();
        standalone.readFont(new FontFileReader(new ByteArrayInputStream(sourceSans)),
                "SourceSansProBold", null, glyphs);

        MultiByteFont multiByteFont = new MultiByteFont(null, EmbeddingMode.SUBSET);
        multiByteFont.setTTCName(sourceName);
        OTFSubSetFile fromCollection = new OTFSubSetFile();
        fromCollection.readFont(new FontFileReader(new ByteArrayInputStream(collection)),
                "SourceSansProBold", multiByteFont, glyphs);
        assertArrayEquals(standalone.getFontSubset(), fromCollection.getFontSubset());
    }

    @Test
    public void fontLoaderReadsCollectionFace() throws Exception {
        byte[] sourceSans = readFile(SOURCE_SANS);
        String sourceName = fullNameOf(sourceSans);
        byte[] collection = buildTTC(sourceSans);

        File file = File.createTempFile("fop-ttc-cff", ".ttc");
        file.deleteOnExit();
        FileOutputStream out = new FileOutputStream(file);
        try {
            out.write(collection);
        } finally {
            out.close();
        }
        InternalResourceResolver resolver =
                ResourceResolverFactory.createDefaultInternalResourceResolver(new File(".").toURI());
        OFFontLoader loader = new OFFontLoader(file.toURI(), sourceName, false,
                EmbeddingMode.AUTO, EncodingMode.AUTO, false, false, resolver, false, false, true);
        CustomFont font = loader.getFont();
        assertNotNull(font);
        assertEquals(sourceName, font.getFullName());
        assertTrue(font.getFamilyNames().contains("Source Sans Pro"));
    }

    private static byte[] readFile(String path) throws IOException {
        InputStream in = new java.io.FileInputStream(path);
        try {
            return IOUtils.toByteArray(in);
        } finally {
            in.close();
        }
    }

    private static OTFFile loadStandalone(byte[] font) throws IOException {
        OTFFile otf = new OTFFile();
        assertTrue(otf.readFont(new FontFileReader(new ByteArrayInputStream(font)), "OTTO", (String) null));
        return otf;
    }

    private static String fullNameOf(byte[] font) throws IOException {
        return loadStandalone(font).getFullName();
    }

    private static final class TableRecord {
        private final byte[] tag;
        private final int checksum;
        private final int offset;
        private final int length;

        private TableRecord(byte[] tag, int checksum, int offset, int length) {
            this.tag = tag;
            this.checksum = checksum;
            this.offset = offset;
            this.length = length;
        }
    }

    private static List<TableRecord> readRecords(ByteBuffer buffer) {
        int numTables = buffer.getShort(4) & 0xFFFF;
        List<TableRecord> records = new ArrayList<TableRecord>(numTables);
        for (int i = 0; i < numTables; i++) {
            int p = 12 + i * 16;
            byte[] tag = new byte[4];
            buffer.position(p);
            buffer.get(tag);
            int checksum = buffer.getInt(p + 4);
            int offset = buffer.getInt(p + 8);
            int length = buffer.getInt(p + 12);
            records.add(new TableRecord(tag, checksum, offset, length));
        }
        return records;
    }

    private static int align4(int value) {
        return (value + 3) & ~3;
    }

    private static byte[] buildTTC(byte[]... fonts) throws IOException {
        int numFonts = fonts.length;
        int headerSize = 12 + 4 * numFonts;
        int[] dirOffsets = new int[numFonts];
        List<List<TableRecord>> allRecords = new ArrayList<List<TableRecord>>(numFonts);
        int position = headerSize;
        for (int i = 0; i < numFonts; i++) {
            dirOffsets[i] = position;
            List<TableRecord> records = readRecords(ByteBuffer.wrap(fonts[i]));
            allRecords.add(records);
            position = align4(position + 12 + 16 * records.size());
        }
        int[][] newOffsets = new int[numFonts][];
        for (int i = 0; i < numFonts; i++) {
            List<TableRecord> records = allRecords.get(i);
            newOffsets[i] = new int[records.size()];
            for (int t = 0; t < records.size(); t++) {
                newOffsets[i][t] = position;
                position = align4(position + records.get(t).length);
            }
        }
        byte[] out = new byte[position];
        ByteBuffer buffer = ByteBuffer.wrap(out);
        buffer.put("ttcf".getBytes(StandardCharsets.ISO_8859_1));
        buffer.putInt(0x00010000);
        buffer.putInt(numFonts);
        for (int i = 0; i < numFonts; i++) {
            buffer.putInt(dirOffsets[i]);
        }
        for (int i = 0; i < numFonts; i++) {
            byte[] font = fonts[i];
            List<TableRecord> records = allRecords.get(i);
            buffer.position(dirOffsets[i]);
            buffer.put(font, 0, 12);
            for (int t = 0; t < records.size(); t++) {
                TableRecord record = records.get(t);
                buffer.put(record.tag);
                buffer.putInt(record.checksum);
                buffer.putInt(newOffsets[i][t]);
                buffer.putInt(record.length);
            }
            for (int t = 0; t < records.size(); t++) {
                TableRecord record = records.get(t);
                buffer.position(newOffsets[i][t]);
                buffer.put(font, record.offset, record.length);
            }
        }
        return out;
    }
}
