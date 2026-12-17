package org.jetbrains.skiko

import org.jetbrains.kotlin.DeprecatedForRemovalCompilerApi
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.isBoolean
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import kotlin.collections.plus

internal class ImportGeneratorTransformer(
    private val pluginContext: IrPluginContext,
    private val moduleName: String
) : IrElementTransformerVoid() {

    private val exportSymbols = mutableMapOf<String, MutableSet<String>>()
    fun getExportSymbols(): Map<String, Set<String>> = exportSymbols

    private val booleanExportSymbols = mutableSetOf<String>()
    fun getBooleanExportSymbols(): Set<String> = booleanExportSymbols

    @Suppress("UNCHECKED_CAST")
    private fun IrAnnotation.getStringValue(value: String): String =
        (argumentMapping[Name.identifier(value)] as IrConst).value as String

    @OptIn(UnsafeDuringIrConstructionAPI::class, DeprecatedForRemovalCompilerApi::class)
    private fun IrFunction.addWasmImportAnnotation(name: String, resolvedName: String) {
        val annotationClass = pluginContext.referenceClass(
            ClassId.fromString("kotlin/wasm/WasmImport")
        ) ?: return

        val ctor = annotationClass.owner.constructors.first()

        val annotationCall = IrAnnotationImpl.fromSymbolOwner(
            startOffset = startOffset,
            endOffset = endOffset,
            type = annotationClass.owner.defaultType,
            constructorSymbol = ctor.symbol,
        )

        val moduleImport = if (name.startsWith("org_jetbrains_skiko_tests_")) "./$moduleName-test.mjs" else "./$moduleName.mjs"

        annotationCall.arguments[0] = IrConstImpl.string(
            startOffset,
            endOffset,
            pluginContext.irBuiltIns.stringType,
            moduleImport
        )

        annotationCall.arguments[1] = IrConstImpl.string(
            startOffset,
            endOffset,
            pluginContext.irBuiltIns.stringType,
            resolvedName
        )

        annotations += annotationCall
    }

    @OptIn(UnsafeDuringIrConstructionAPI::class, DeprecatedForRemovalCompilerApi::class)
    private fun IrFunction.addJsNameAnnotation(name: String) {
        val annotationClass = pluginContext.referenceClass(
            ClassId.fromString("kotlin/js/JsName")
        ) ?: return

        val ctor = annotationClass.owner.constructors.first()

        val annotationCall = IrAnnotationImpl.fromSymbolOwner(
            startOffset = startOffset,
            endOffset = endOffset,
            type = annotationClass.owner.defaultType,
            constructorSymbol = ctor.symbol,
        )

        annotationCall.arguments[0] = IrConstImpl.string(
            startOffset,
            endOffset,
            pluginContext.irBuiltIns.stringType,
            name
        )

        annotations += annotationCall
    }

    private fun IrFunction.addJsQualifierAnnotation(value: String) {
        val annotationClass = pluginContext.referenceClass(
            ClassId.fromString("kotlin/js/JsQualifier")
        ) ?: return

        val ctor = annotationClass.owner.constructors.first()

        val annotationCall = IrAnnotationImpl.fromSymbolOwner(
            startOffset = startOffset,
            endOffset = endOffset,
            type = annotationClass.owner.defaultType,
            constructorSymbol = ctor.symbol,
        )

        annotationCall.arguments[0] = IrConstImpl.string(
            startOffset,
            endOffset,
            pluginContext.irBuiltIns.stringType,
            value
        )

        annotations += annotationCall
    }

    override fun visitFunction(declaration: IrFunction): IrStatement {
        return super.visitFunction(declaration).apply {
            if (this !is IrFunction) return@apply

            val webImportAnnotation = getAnnotation(FqName("org.jetbrains.skiko.WebImport"))
                ?: return@apply

            val name = webImportAnnotation.getStringValue("name")
            val resolvedName = '_' + name
            addJsNameAnnotation(resolvedName)
            addJsQualifierAnnotation("__SKIKO__")
            addWasmImportAnnotation(name, resolvedName)

            exportSymbols.getOrPut(moduleName) { mutableSetOf() }.add(resolvedName)
            if (returnType.isBoolean()) {
                booleanExportSymbols.add(resolvedName)
            }
        }
    }
}
