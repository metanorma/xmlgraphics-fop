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
package org.apache.fop.layoutmgr.inline;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;

import javax.xml.transform.Result;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.sax.SAXResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Assert;
import org.junit.Test;

import org.apache.fop.apps.Fop;
import org.apache.fop.apps.FopFactory;
import org.apache.fop.apps.MimeConstants;

public class TextLayoutManagerTestCase {
    @Test
    public void testLetterSpaceAdjustArray() {
        Assert.assertNull(new TextLayoutManager(null, null).getLetterSpaceAdjustment(1));
    }

    @Test
    public void testLetterSpaceAtZeroWidthSpaceInPreservedInline() throws Exception {
        // the ellipsis and the zero-width space end one inline; the next inline
        // starts a new "word", so a letter space is added to the ellipsis box
        String fo = "<fo:root xmlns:fo=\"http://www.w3.org/1999/XSL/Format\""
                + " font-family=\"monospace\" font-size=\"11pt\">"
                + "<fo:layout-master-set><fo:simple-page-master master-name=\"page\">"
                + "<fo:region-body margin=\"2cm\"/></fo:simple-page-master>"
                + "</fo:layout-master-set>"
                + "<fo:page-sequence master-reference=\"page\">"
                + "<fo:flow flow-name=\"xsl-region-body\">"
                + "<fo:block white-space=\"pre\" wrap-option=\"wrap\" font-family=\"monospace\""
                + " font-size=\"9pt\"><fo:inline font-style=\"italic\">"
                + "<fo:inline color=\"rgb(0, 117, 117)\">\u2026\u200B</fo:inline> "
                + "<fo:inline color=\"rgb(0, 117, 117)\">Additional</fo:inline> "
                + "<fo:inline color=\"rgb(0, 117, 117)\">ranges</fo:inline> "
                + "<fo:inline>\u2026\u200B</fo:inline>"
                + "</fo:inline></fo:block>"
                + "</fo:flow></fo:page-sequence></fo:root>";
        FopFactory fopFactory = FopFactory.newInstance(new File(".").toURI());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Fop fop = fopFactory.newFop(MimeConstants.MIME_PDF, fopFactory.newFOUserAgent(), out);
        Transformer transformer = TransformerFactory.newInstance().newTransformer();
        Source src = new StreamSource(new ByteArrayInputStream(fo.getBytes("UTF-8")));
        Result res = new SAXResult(fop.getDefaultHandler());
        transformer.transform(src, res);
        Assert.assertTrue(out.size() > 0);
    }
}
