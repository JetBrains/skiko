package org.jetbrains.skia

import org.jetbrains.skia.impl.*
import org.jetbrains.skia.impl.Library.Companion.staticLoad
import org.jetbrains.skia.impl.Managed
import org.jetbrains.skia.impl.NativePointer
import org.jetbrains.skia.impl.Stats
import org.jetbrains.skia.impl.interopScope
import org.jetbrains.skia.impl.reachabilityBarrier

class RuntimeShaderBuilder internal constructor(ptr: NativePointer) : Managed(ptr, _FinalizerHolder.PTR) {
    companion object {
        init {
            staticLoad()
        }
    }

    constructor(effect: RuntimeEffect) : this(_nMakeFromRuntimeEffect(effect._ptr)) {
        Stats.onNativeCall()
        reachabilityBarrier(effect)
    }

    private object _FinalizerHolder {
        val PTR = RuntimeShaderBuilder_nGetFinalizer()
    }

    fun uniform(name: String, value: Int) = setUniform(name) { builderPtr, uniformName ->
        _nUniformInt(builderPtr, uniformName, value)
    }

    fun uniform(name: String, value1: Int, value2: Int) = setUniform(name) { builderPtr, uniformName ->
        _nUniformInt2(builderPtr, uniformName, value1, value2)
    }

    fun uniform(name: String, value1: Int, value2: Int, value3: Int) = setUniform(name) { builderPtr, uniformName ->
        _nUniformInt3(builderPtr, uniformName, value1, value2, value3)
    }

    fun uniform(name: String, value1: Int, value2: Int, value3: Int, value4: Int) =
        setUniform(name) { builderPtr, uniformName ->
            _nUniformInt4(builderPtr, uniformName, value1, value2, value3, value4)
        }

    fun uniform(name: String, value: Float) = setUniform(name) { builderPtr, uniformName ->
        _nUniformFloat(builderPtr, uniformName, value)
    }

    fun uniform(name: String, value1: Float, value2: Float) = setUniform(name) { builderPtr, uniformName ->
        _nUniformFloat2(builderPtr, uniformName, value1, value2)
    }

    fun uniform(name: String, value1: Float, value2: Float, value3: Float) = setUniform(name) { builderPtr, uniformName ->
        _nUniformFloat3(builderPtr, uniformName, value1, value2, value3)
    }

    fun uniform(name: String, value1: Float, value2: Float, value3: Float, value4: Float) =
        setUniform(name) { builderPtr, uniformName ->
            _nUniformFloat4(builderPtr, uniformName, value1, value2, value3, value4)
        }

    fun uniform(name: String, value: FloatArray) = setUniform(name) { builderPtr, uniformName ->
        _nUniformFloatArray(builderPtr, uniformName, toInterop(value), value.size)
    }

    fun uniform(name: String, value: Matrix22) = setUniform(name) { builderPtr, uniformName ->
        _nUniformFloatMatrix22(builderPtr, uniformName, toInterop(value.mat))
    }

    fun uniform(name: String, value: Matrix33) = setUniform(name) { builderPtr, uniformName ->
        _nUniformFloatMatrix33(builderPtr, uniformName, toInterop(value.mat))
    }

    fun uniform(name: String, value: Matrix44) = setUniform(name) { builderPtr, uniformName ->
        _nUniformFloatMatrix44(builderPtr, uniformName, toInterop(value.mat))
    }

    private inline fun setUniform(name: String, set: InteropScope.(NativePointer, InteropPointer) -> Unit) {
        Stats.onNativeCall()
        try {
            interopScope {
                set(_ptr, toInterop(name))
            }
        } finally {
            reachabilityBarrier(this)
        }
    }

    fun child(name: String, shader: Shader) {
        Stats.onNativeCall()
        try {
            interopScope {
                _nChildShader(_ptr, toInterop(name), getPtr(shader))
            }
        } finally {
            reachabilityBarrier(this)
            reachabilityBarrier(shader)
        }
    }

    fun child(name: String, colorFilter: ColorFilter) {
        Stats.onNativeCall()
        try {
            interopScope {
                _nChildColorFilter(_ptr, toInterop(name), getPtr(colorFilter))
            }
        } finally {
            reachabilityBarrier(this)
            reachabilityBarrier(colorFilter)
        }
    }

    fun makeShader(localMatrix: Matrix33? = null): Shader {
        Stats.onNativeCall()
        return try {
            interopScope {
                Shader(_nMakeShader(_ptr, toInterop(localMatrix?.mat)))
            }
        } finally {
            reachabilityBarrier(this)
        }
    }
}

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nMakeFromRuntimeEffect")
// Needs ForceNativeThreadState: zero-fills storage for the shader program's uniform values and creates its child list;
// work grows with the declared uniform storage and child count.
// Native call path: SkRuntimeEffectBuilder -> SkData::MakeZeroInitialized
@ForceNativeThreadState
private external fun _nMakeFromRuntimeEffect(effectPtr: NativePointer): NativePointer

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nGetFinalizer")
// No ForceNativeThreadState: returns the address of the deletion function, so it is short and cannot block.
// Native call path: deleteRuntimeShaderBuilder
private external fun RuntimeShaderBuilder_nGetFinalizer(): NativePointer

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformInt")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformInt(builderPtr: NativePointer, uniformName: InteropPointer, uniformValue: Int)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformInt2")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformInt2(builderPtr: NativePointer, uniformName: InteropPointer, uniformValue1: Int, uniformValue2: Int)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformInt3")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformInt3(builderPtr: NativePointer, uniformName: InteropPointer, uniformValue1: Int, uniformValue2: Int, uniformValue3: Int)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformInt4")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformInt4(builderPtr: NativePointer, uniformName: InteropPointer, uniformValue1: Int, uniformValue2: Int, uniformValue3: Int, uniformValue4: Int)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformFloat")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformFloat(builderPtr: NativePointer, uniformName: InteropPointer, uniformValue: Float)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformFloat2")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformFloat2(builderPtr: NativePointer, uniformName: InteropPointer, uniformValue1: Float, uniformValue2: Float)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformFloat3")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformFloat3(builderPtr: NativePointer, uniformName: InteropPointer, uniformValue1: Float, uniformValue2: Float, uniformValue3: Float)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformFloat4")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformFloat4(builderPtr: NativePointer, uniformName: InteropPointer, uniformValue1: Float, uniformValue2: Float, uniformValue3: Float, uniformValue4: Float)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformFloatArray")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformFloatArray(builderPtr: NativePointer, uniformName: InteropPointer, uniformFloatArray: InteropPointer, length: Int)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformFloatMatrix22")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformFloatMatrix22(builderPtr: NativePointer, uniformName: InteropPointer, uniformMatrix22: InteropPointer)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformFloatMatrix33")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformFloatMatrix33(builderPtr: NativePointer, uniformName: InteropPointer, uniformMatrix33: InteropPointer)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nUniformFloatMatrix44")
// Needs ForceNativeThreadState: copies the uniform parameter's name and searches the declared parameters one by one;
// work grows with the name length and parameter count.
// Native call path: skString -> SkString
@ForceNativeThreadState
private external fun _nUniformFloatMatrix44(builderPtr: NativePointer, uniformName: InteropPointer, uniformMatrix44: InteropPointer)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nChildShader")
// Needs ForceNativeThreadState: replacing a child shader drops the old one, and its last reference can free a GPU image
// or typeface.
// Native call path: BuilderChild::operator= -> ~ChildPtr
@ForceNativeThreadState
private external fun _nChildShader(builderPtr: NativePointer, uniformName: InteropPointer, shaderPtr: NativePointer)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nChildColorFilter")
// Needs ForceNativeThreadState: replacing a child filter drops the old one, and its last reference can free a shader or
// GPU image.
// Native call path: BuilderChild::operator= -> ~ChildPtr
@ForceNativeThreadState
private external fun _nChildColorFilter(builderPtr: NativePointer, uniformName: InteropPointer, colorFilterPtr: NativePointer)

@ExternalSymbolName("org_jetbrains_skia_RuntimeShaderBuilder__1nMakeShader")
// Needs ForceNativeThreadState: scans every declared child and copies the child list, so its time grows with the number
// of children.
// Native call path: SkRuntimeEffectBuilder::makeShader -> verify_child_effects
@ForceNativeThreadState
private external fun _nMakeShader(builderPtr: NativePointer, localMatrix: InteropPointer): NativePointer
