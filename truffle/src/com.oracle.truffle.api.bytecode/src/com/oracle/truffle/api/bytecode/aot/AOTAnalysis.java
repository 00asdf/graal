/*
 * Copyright (c) 2026, Oracle and/or its affiliates. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * The Universal Permissive License (UPL), Version 1.0
 *
 * Subject to the condition set forth below, permission is hereby granted to any
 * person obtaining a copy of this software, associated documentation and/or
 * data (collectively the "Software"), free of charge and under any and all
 * copyright rights in the Software, and any and all patent rights owned or
 * freely licensable by each licensor hereunder covering either (i) the
 * unmodified Software as contributed to or provided by such licensor, or (ii)
 * the Larger Works (as defined below), to deal in both
 *
 * (a) the Software, and
 *
 * (b) any piece of software and/or hardware listed in the lrgrwrks.txt file if
 * one is included with the Software each a "Larger Work" to which the Software
 * is contributed by such licensors),
 *
 * without restriction, including without limitation the rights to copy, create
 * derivative works of, display, perform, and distribute the Software and make,
 * use, sell, offer for sale, import, export, have made, and have sold the
 * Software and the Larger Work(s), and to sublicense the foregoing rights on
 * either these or other terms.
 *
 * This license is subject to the following condition:
 *
 * The above copyright notice and either this complete permission notice or at a
 * minimum a reference to the UPL must be included in all copies or substantial
 * portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.oracle.truffle.api.bytecode.aot;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;

import com.oracle.truffle.api.bytecode.BytecodeNode;
import com.oracle.truffle.api.bytecode.aot.cfg.CFGBuilder;
import com.oracle.truffle.api.bytecode.aot.cfg.CFGDumper;
import com.oracle.truffle.api.bytecode.aot.cfg.CFGVerifier;
import com.oracle.truffle.api.bytecode.aot.cfg.TruffleCFG;
import com.oracle.truffle.api.bytecode.aot.metadata.AOTMetaInfo;
import com.oracle.truffle.api.nodes.Node;

/**
 * Entry point of the bytecode AOT analysis, called by the generated {@code prepareForAOT} before
 * any specialization is activated.
 *
 * @since 26.0
 */
public final class AOTAnalysis {

    /** System property naming a directory to dump each CFG into as a DOT file. */
    public static final String DUMP_CFG_PROPERTY = "truffle.bytecode.aot.DumpCFG";

    private AOTAnalysis() {
    }

    /**
     * Analyses the bytecode of one bytecode node. The caller holds the root node lock, so the
     * arrays do not change during the analysis.
     *
     * @param cachedNodes indexed by the node immediates
     * @param meta the generated metadata of the interpreter
     */
    public static void analyze(BytecodeNode node, byte[] bc, Node[] cachedNodes, int[] exceptHandlerTable, AOTMetaInfo meta) {
        TruffleCFG cfg = CFGBuilder.build(node, bc, cachedNodes, exceptHandlerTable, meta);
        CFGVerifier.verify(cfg);
        dump(cfg, System.getProperty(DUMP_CFG_PROPERTY));

        // TODO do analysis

        // TODO apply analysis result
    }

    private static void dump(TruffleCFG cfg, String dumpDir) {
        if (dumpDir == null) {
            return;
        }
        try {
            Path dot = CFGDumper.dump(cfg, Path.of(dumpDir));
            PrintStream err = System.err;
            err.printf("[bcaot] CFG %s: %d blocks, %d loops -> %s%n", CFGDumper.rootName(cfg), cfg.blocks().size(), cfg.loops().size(), dot);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot dump CFG to " + dumpDir, e);
        }
    }
}
