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

package com.oracle.truffle.api.bytecode.aot.cfg;

/**
 * An entry of the exception handler table, protecting the bci range {@code [startBci, endBci)}.
 */
public final class ExceptHandler {

    public final int tableIndex;
    public final int startBci;
    public final int endBci;
    public final int kind;
    public final int handlerBci;
    /** Stack height at handler entry; the exception is in slot {@code handlerSp - 1}. */
    public final int handlerSp;

    Block handlerBlock;

    ExceptHandler(int tableIndex, int startBci, int endBci, int kind, int handlerBci, int handlerSp) {
        this.tableIndex = tableIndex;
        this.startBci = startBci;
        this.endBci = endBci;
        this.kind = kind;
        this.handlerBci = handlerBci;
        this.handlerSp = handlerSp;
    }

    public boolean covers(int bci) {
        return bci >= startBci && bci < endBci;
    }

    /**
     * Returns the block at {@link #handlerBci}, or {@code null} if no reachable instruction throws
     * into it.
     */
    public Block handlerBlock() {
        return handlerBlock;
    }

    @Override
    public String toString() {
        return String.format("H%d[%04x,%04x)->%04x sp=%d", tableIndex, startBci, endBci, handlerBci, handlerSp);
    }
}
