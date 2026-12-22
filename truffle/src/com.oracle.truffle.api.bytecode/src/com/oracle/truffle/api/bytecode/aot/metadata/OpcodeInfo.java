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

package com.oracle.truffle.api.bytecode.aot.metadata;

/**
 * Describes one opcode. The {@code *Imm} components are byte offsets of immediates from the start
 * of the instruction, or -1 if the opcode has no such immediate. If {@link #stackEffect} is not
 * {@link StackEffect#FIXED}, {@link #pops} and {@link #pushes} are 0 and the actual counts depend
 * on the count immediate.
 *
 * @param name instruction name, e.g. {@code "c.LessThan"} or {@code "branch.false"}
 * @param length in bytes
 * @param role control-flow role, from which the CFG builder derives successor edges
 * @param stackEffect how {@link #pops} and {@link #pushes} are interpreted
 * @param pops values popped on the fall-through edge
 * @param pushes values pushed on the fall-through edge
 * @param takenPops values popped on the taken edge of a {@link CFRole#SHORT_CIRCUIT}, else 0
 * @param branchTargetImm branch target bci
 * @param countImm value count of variadic instructions
 * @param localImm frame index of the accessed local
 * @param localAccess how the local at {@link #localImm} is accessed
 * @param stackPointerImm stack pointer, e.g. of {@code load.exception}
 * @param baseOpcode unquickened opcode
 * @param operationIdx index into {@link AOTMetaInfo#operations()}, -1 for builtins
 * @param stateImms offsets of the state words stored in the bytecode, indexed by state word
 * @param nodeImm index of the cached node
 */
public record OpcodeInfo(String name, int length, CFRole role, StackEffect stackEffect, int pops, int pushes, int takenPops,
                int branchTargetImm, int countImm, int localImm, LocalAccess localAccess, int stackPointerImm,
                int baseOpcode, int operationIdx, int[] stateImms, int nodeImm) {

    public enum CFRole {
        /** Falls through to the next instruction. */
        PLAIN,
        /** Unconditional forward jump. */
        BRANCH,
        /** Unconditional jump to a loop header. */
        BRANCH_BACKWARD,
        /** Pops a boolean; falls through if true, jumps if false. */
        BRANCH_FALSE,
        /** Short-circuit instruction; jumps or falls through with different stack effects. */
        SHORT_CIRCUIT,
        RETURN,
        /** Throws the value on top of the stack. */
        THROW,
        /** Suspends the root (builtin yield). */
        YIELD,
        /** Custom operation annotated with {@code @Return}. */
        CUSTOM_RETURN,
        /** Custom operation annotated with {@code @Yield}. */
        CUSTOM_YIELD,
        /** Pushes the exception caught by the enclosing handler. */
        LOAD_EXCEPTION,
        /** Instrumentation or tracing instruction that is transparent for control flow. */
        INSTRUMENTATION,
        /** Invalidated instruction; must not occur in an analysed bytecode array. */
        INVALIDATE,
        /** Instruction the analysis does not support yet (e.g. superinstructions). */
        UNSUPPORTED
    }

    public enum StackEffect {
        /** {@link OpcodeInfo#pops()} and {@link OpcodeInfo#pushes()} are exact. */
        FIXED,
        /** Pops the value of the count immediate, pushes nothing. */
        LOAD_VARIADIC,
        /** Pops {@code min(count, variadicStackLimit)} values, pushes one array. */
        CREATE_VARIADIC
    }

    public enum LocalAccess {
        NONE,
        READ,
        WRITE,
        CLEAR
    }
}
