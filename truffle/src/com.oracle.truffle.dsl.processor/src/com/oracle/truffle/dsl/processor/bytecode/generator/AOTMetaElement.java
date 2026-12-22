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

package com.oracle.truffle.dsl.processor.bytecode.generator;

import static javax.lang.model.element.Modifier.FINAL;
import static javax.lang.model.element.Modifier.PRIVATE;
import static javax.lang.model.element.Modifier.STATIC;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

import com.oracle.truffle.dsl.processor.bytecode.model.InstructionModel;
import com.oracle.truffle.dsl.processor.bytecode.model.InstructionModel.ImmediateKind;
import com.oracle.truffle.dsl.processor.bytecode.model.InstructionModel.InstructionImmediate;
import com.oracle.truffle.dsl.processor.bytecode.model.InstructionModel.InstructionKind;
import com.oracle.truffle.dsl.processor.bytecode.model.OperationModel.OperationKind;
import com.oracle.truffle.dsl.processor.bytecode.model.ShortCircuitInstructionModel;
import com.oracle.truffle.dsl.processor.generator.NodeState;
import com.oracle.truffle.dsl.processor.generator.NodeState.StateField;
import com.oracle.truffle.dsl.processor.java.ElementUtils;
import com.oracle.truffle.dsl.processor.java.model.CodeExecutableElement;
import com.oracle.truffle.dsl.processor.java.model.CodeTreeBuilder;
import com.oracle.truffle.dsl.processor.java.model.CodeTypeMirror.ArrayCodeTypeMirror;
import com.oracle.truffle.dsl.processor.java.model.CodeVariableElement;
import com.oracle.truffle.dsl.processor.model.CacheExpression;
import com.oracle.truffle.dsl.processor.model.SpecializationData;
import com.oracle.truffle.dsl.processor.parser.SpecializationGroup.TypeGuard;

/**
 * Generates {@code AOTMetaHolder}, a lazily initialized holder of the interpreter-level metadata
 * ({@code com.oracle.truffle.api.bytecode.aot.metadata.AOTMetaInfo}) that the bytecode AOT analysis
 * uses to decode bytecode. It contains data only: opcode layouts, control-flow roles, stack effects
 * and the specialization state layout of every custom operation.
 */
final class AOTMetaElement extends AbstractElement {

    /** Custom instructions (quickening roots with node data), in operation index order. */
    private final Map<InstructionModel, Integer> operationIndices = new LinkedHashMap<>();

    AOTMetaElement(BytecodeRootNodeElement parent) {
        super(parent, Set.of(PRIVATE, STATIC, FINAL), ElementKind.CLASS, null, "AOTMetaHolder");
    }

    void lazyInit() {
        for (InstructionModel instr : parent.model.getInstructions()) {
            if (instr.nodeData != null && instr.quickeningBase == null) {
                operationIndices.put(instr, operationIndices.size());
            }
        }
        CodeExecutableElement createOpcodes = this.add(createOpcodes());
        CodeExecutableElement createOperations = this.add(createOperations());

        CodeVariableElement meta = this.add(new CodeVariableElement(Set.of(STATIC, FINAL), types.AOTMetaInfo, "META"));
        CodeTreeBuilder b = meta.createInitBuilder();
        b.startNew(types.AOTMetaInfo);
        b.startCall(createOpcodes.getSimpleName().toString()).end();
        b.startCall(createOperations.getSimpleName().toString()).end();
        b.string("EXCEPTION_HANDLER_LENGTH");
        b.string("HANDLER_CUSTOM");
        b.string(parent.model.variadicStackLimitExpression != null ? "VARIADIC_STACK_LIMIT" : "-1");
        b.end();
    }

    /**
     * Creates the opcode table, indexed by the opcode constants of the generated
     * {@code Instructions} class.
     */
    private CodeExecutableElement createOpcodes() {
        ArrayType arrayType = new ArrayCodeTypeMirror(types.OpcodeInfo);
        CodeExecutableElement ex = new CodeExecutableElement(Set.of(PRIVATE, STATIC), arrayType, "createOpcodes");
        CodeTreeBuilder b = ex.createBuilder();
        Collection<InstructionModel> instructions = parent.model.getInstructions();
        // Opcodes are numbered contiguously from 1 (see InstructionsElement).
        b.declaration(arrayType, "opcodes", "new " + ElementUtils.getSimpleName(types.OpcodeInfo) + "[" + (instructions.size() + 1) + "]");
        for (InstructionModel instr : instructions) {
            b.startStatement().string("opcodes[").tree(parent.createInstructionConstant(instr)).string("] = ");
            emitOpcodeInfo(b, instr);
            b.end();
        }
        b.startReturn().string("opcodes").end();
        return ex;
    }

    private void emitOpcodeInfo(CodeTreeBuilder b, InstructionModel instr) {
        InstructionModel root = instr.getQuickeningRoot();
        String role = roleOf(instr);
        String stackEffect = "FIXED";
        int pops = 0;
        int pushes = 0;
        int takenPops = 0;
        int countImm = -1;
        if (instr.kind == InstructionKind.LOAD_VARIADIC) {
            stackEffect = "LOAD_VARIADIC";
            countImm = offsetOf(instr.findImmediate(ImmediateKind.SHORT, "count"));
        } else if (instr.kind == InstructionKind.CREATE_VARIADIC) {
            stackEffect = "CREATE_VARIADIC";
            countImm = offsetOf(instr.findImmediate(ImmediateKind.INTEGER, "count"));
        } else if (instr.kind == InstructionKind.CUSTOM_SHORT_CIRCUIT) {
            // Stack before: [value, convertedValue] or [convertedValue].
            ShortCircuitInstructionModel sc = instr.shortCircuitModel;
            pops = sc.producesBoolean() ? 1 : 2;
            takenPops = sc.producesBoolean() ? 0 : 1;
        } else if (instr.kind == InstructionKind.DUP) {
            // Modeled as a use of the top slot that defines it again plus a copy.
            pops = 1;
            pushes = 2;
        } else if (instr.kind != InstructionKind.INVALIDATE && instr.kind != InstructionKind.SUPERINSTRUCTION) {
            pops = instr.signature.dynamicOperandCount();
            pushes = instr.getStackEffect() + pops;
        }

        String localAccess = switch (instr.kind) {
            case LOAD_LOCAL -> "READ";
            case STORE_LOCAL -> "WRITE";
            case CLEAR_LOCAL -> "CLEAR";
            default -> "NONE";
        };
        int localImm = localAccess.equals("NONE") ? -1 : offsetOf(instr.getImmediate(ImmediateKind.FRAME_INDEX));
        int branchTargetImm = switch (role) {
            case "BRANCH", "BRANCH_BACKWARD", "BRANCH_FALSE", "SHORT_CIRCUIT" -> offsetOf(instr.findImmediate(ImmediateKind.BYTECODE_INDEX, "branch_target"));
            default -> -1;
        };
        Integer operation = operationIndices.get(root);

        b.startNew(types.OpcodeInfo);
        b.doubleQuote(instr.getName());
        b.string(instr.getInstructionLength());
        b.staticReference(types.OpcodeInfo_CFRole, role);
        b.staticReference(types.OpcodeInfo_StackEffect, stackEffect);
        b.string(pops);
        b.string(pushes);
        b.string(takenPops);
        b.string(branchTargetImm);
        b.string(countImm);
        b.string(localImm);
        b.staticReference(types.OpcodeInfo_LocalAccess, localAccess);
        b.string(offsetOf(instr.getImmediate(ImmediateKind.STACK_POINTER)));
        b.tree(parent.createInstructionConstant(root));
        b.string(operation == null ? -1 : operation);
        emitIntArray(b, operation == null ? new int[0] : stateImmediateOffsets(instr, root));
        b.string(offsetOf(instr.getImmediate(ImmediateKind.NODE_PROFILE)));
        b.end();
    }

    private static String roleOf(InstructionModel instr) {
        return switch (instr.kind) {
            case BRANCH -> "BRANCH";
            case BRANCH_BACKWARD -> "BRANCH_BACKWARD";
            case BRANCH_FALSE -> "BRANCH_FALSE";
            case CUSTOM_SHORT_CIRCUIT -> "SHORT_CIRCUIT";
            case RETURN -> "RETURN";
            case THROW -> "THROW";
            case YIELD -> "YIELD";
            case LOAD_EXCEPTION -> "LOAD_EXCEPTION";
            case TAG_ENTER, TAG_LEAVE, TAG_LEAVE_VOID, TAG_YIELD, TAG_YIELD_NULL, TAG_RESUME, TRACE_INSTRUCTION -> "INSTRUMENTATION";
            case INVALIDATE -> "INVALIDATE";
            case SUPERINSTRUCTION -> "UNSUPPORTED";
            case CUSTOM -> {
                if (instr.operation != null && instr.operation.kind == OperationKind.CUSTOM_RETURN) {
                    yield "CUSTOM_RETURN";
                } else if (instr.operation != null && instr.operation.kind == OperationKind.CUSTOM_YIELD) {
                    yield "CUSTOM_YIELD";
                }
                // TODO: BCAOT cfg; noreturn custom ops (e.g. operations that always throw)
                yield "PLAIN";
            }
            default -> "PLAIN";
        };
    }

    /**
     * Returns the offsets of the state immediates of {@code instr}, indexed by state word. The
     * state words are stored in the cached node instead if the state cannot be inlined.
     */
    private static int[] stateImmediateOffsets(InstructionModel instr, InstructionModel root) {
        if (!root.canInlineState()) {
            // TODO: BCAOT cfg; state words stored in cached node fields
            return new int[0];
        }
        List<StateField> layout = stateLayout(root);
        List<String> words = new ArrayList<>();
        for (StateField field : layout) {
            if (field.word() == words.size()) {
                words.add(field.wordName());
            }
        }
        int[] offsets = new int[words.size()];
        for (int i = 0; i < offsets.length; i++) {
            InstructionImmediate imm = instr.findImmediate(ImmediateKind.STATE_PROFILE, words.get(i));
            if (imm == null) {
                throw new AssertionError("Missing state immediate " + words.get(i) + " in " + instr);
            }
            offsets[i] = imm.offset();
        }
        return offsets;
    }

    private static List<StateField> stateLayout(InstructionModel root) {
        // Same width as the state immediates (BytecodeDSLModel) and the cached node fields.
        return NodeState.describeStateLayout(root.nodeData, root.canInlineState() ? ImmediateKind.STATE_PROFILE.width.byteSize * 8 : 32);
    }

    private CodeExecutableElement createOperations() {
        ArrayType arrayType = new ArrayCodeTypeMirror(types.OperationInfo);
        CodeExecutableElement ex = new CodeExecutableElement(Set.of(PRIVATE, STATIC), arrayType, "createOperations");
        CodeTreeBuilder b = ex.createBuilder();
        b.startReturn().startNewArray(arrayType, null);
        for (InstructionModel root : operationIndices.keySet()) {
            emitOperationInfo(b, root);
        }
        b.end().end();
        return ex;
    }

    private void emitOperationInfo(CodeTreeBuilder b, InstructionModel root) {
        List<StateField> layout = stateLayout(root);
        List<SpecializationData> specializations = root.nodeData.getReachableSpecializations();
        boolean customReturn = root.operation != null && root.operation.kind == OperationKind.CUSTOM_RETURN;
        boolean customYield = root.operation != null && root.operation.kind == OperationKind.CUSTOM_YIELD;

        int aotPreparedWord = -1;
        int aotPreparedMask = 0;
        for (StateField field : layout) {
            if (field.kind() == StateField.Kind.AOT_PREPARED) {
                aotPreparedWord = field.word();
                aotPreparedMask = mask(field);
            }
        }

        b.startNew(types.OperationInfo);
        b.doubleQuote(root.operation != null ? root.operation.name : root.getName());
        emitClassLiteral(b, root.nodeData.getTemplateType().asType());
        b.string(String.valueOf(customReturn));
        b.string(String.valueOf(customYield));
        b.string(root.signature.dynamicOperandCount());
        b.string(String.valueOf(!root.signature.isVoid() && !customReturn));
        b.string(String.valueOf(root.canInlineState()));

        ArrayType specArray = new ArrayCodeTypeMirror(types.OperationInfo_SpecInfo);
        b.startNewArray(specArray, null);
        for (SpecializationData s : specializations) {
            emitSpecInfo(b, s, specializations, layout);
        }
        b.end();

        ArrayType castArray = new ArrayCodeTypeMirror(types.OperationInfo_ImplicitCastInfo);
        b.startNewArray(castArray, null);
        for (StateField field : layout) {
            if (field.kind() == StateField.Kind.IMPLICIT_CAST) {
                emitImplicitCastInfo(b, field);
            }
        }
        b.end();

        b.string(aotPreparedWord);
        b.string(formatMask(aotPreparedMask));
        b.end();
    }

    private void emitSpecInfo(CodeTreeBuilder b, SpecializationData s, List<SpecializationData> specializations, List<StateField> layout) {
        int word = -1;
        int activeMask = 0;
        for (StateField field : layout) {
            if (field.kind() == StateField.Kind.SPECIALIZATION_ACTIVE && field.key() == s) {
                word = field.word();
                activeMask = mask(field);
            }
        }
        long replacesMask = 0;
        long excludedByMask = 0;
        for (int i = 0; i < specializations.size(); i++) {
            SpecializationData other = specializations.get(i);
            if (s.getReplaces().contains(other)) {
                replacesMask |= 1L << i;
            }
            if (other.getReplaces().contains(s)) {
                excludedByMask |= 1L << i;
            }
        }
        boolean hasCachedState = false;
        for (CacheExpression cache : s.getCaches()) {
            if (!cache.isBind()) {
                hasCachedState = true;
            }
        }

        b.startNew(types.OperationInfo_SpecInfo);
        b.doubleQuote(s.getMethodName());
        b.string(word);
        b.string(formatMask(activeMask));
        b.string(String.valueOf(hasCachedState));
        b.string(String.valueOf(s.isFallback()));
        b.string(String.valueOf(s.getMethod() != null && s.isPrepareForAOT()));
        b.string(replacesMask + "L");
        b.string(excludedByMask + "L");
        b.end();
    }

    private void emitImplicitCastInfo(CodeTreeBuilder b, StateField field) {
        TypeGuard guard = (TypeGuard) field.key();
        Collection<TypeMirror> sourceTypes = guard.getTypeSystem().lookupSourceTypes(guard.getType());
        if (sourceTypes.size() != field.width()) {
            throw new AssertionError("Implicit cast width mismatch for " + guard.getType());
        }
        b.startNew(types.OperationInfo_ImplicitCastInfo);
        b.string(guard.getSignatureIndex());
        b.string(field.word());
        b.string(field.shift());
        b.string(field.width());
        emitClassLiteral(b, guard.getType());
        b.startNewArray(new ArrayCodeTypeMirror(context.getDeclaredType(Class.class)), null);
        for (TypeMirror sourceType : sourceTypes) {
            emitClassLiteral(b, sourceType);
        }
        b.end();
        b.end();
    }

    /**
     * Emits a class literal, or {@code null} if the type is not accessible from the generated code.
     */
    private void emitClassLiteral(CodeTreeBuilder b, TypeMirror type) {
        if (isAccessible(type)) {
            b.typeLiteral(ElementUtils.eraseGenericTypes(type));
        } else {
            b.string("null");
        }
    }

    private boolean isAccessible(TypeMirror type) {
        if (type.getKind().isPrimitive()) {
            return true;
        } else if (type.getKind() == TypeKind.ARRAY) {
            return isAccessible(((ArrayType) type).getComponentType());
        } else if (type.getKind() != TypeKind.DECLARED) {
            return false;
        }
        TypeElement accessing = parent.model.getTemplateType();
        for (Element e = ((DeclaredType) type).asElement(); e instanceof TypeElement; e = e.getEnclosingElement()) {
            if (!ElementUtils.isVisible(accessing, e)) {
                return false;
            }
        }
        return true;
    }

    private static void emitIntArray(CodeTreeBuilder b, int[] values) {
        b.startGroup().string("new int[]{");
        for (int i = 0; i < values.length; i++) {
            b.string(i == 0 ? "" : ", ").string(values[i]);
        }
        b.string("}").end();
    }

    private static int offsetOf(InstructionImmediate imm) {
        return imm == null || !imm.isEncoded() ? -1 : imm.offset();
    }

    private static int mask(StateField field) {
        return ((1 << field.width()) - 1) << field.shift();
    }

    private static String formatMask(int mask) {
        return "0b" + Integer.toBinaryString(mask);
    }
}
